package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Queue and cache for single-answer historical clue lookups. Pure Java: the clock, the transport
 * and the opt-in gate are injected, so host tests run all of it without Android or a network.
 *
 * What it guarantees:
 *   - One request is one answer: {@link #url(String)} is the whole request, and only a complete
 *     answer of letters A to Z produces one. Draft clues and the grid never reach this class.
 *   - Cache: answers already fetched are answered from memory, least recently used dropped first,
 *     bounded both by answers and by total rows. Nothing is written to storage.
 *   - No duplicates: one request per answer however many views ask for it.
 *   - Debounce: an automatic lookup waits {@link #DEBOUNCE_MS}; moving on within that time means
 *     the earlier answer is never requested. An explicit lookup goes at once.
 *   - Ordinary views admit at most {@link #MAX_IN_FLIGHT} requests; a deliberate Autoclue batch
 *     admits at most {@link #MAX_BATCH_IN_FLIGHT} total requests. A request nobody is waiting for any more
 *     gives up its place when a wanted one needs it.
 *   - Stale responses are not shown: a result reaches a view only while that view still wants
 *     that answer. It is kept in the cache, so going back costs no second request.
 *   - Opt-out: the gate is read when a lookup is asked for, again when it is about to be sent and
 *     again when its result arrives; {@link #optOut} also abandons requests already under way.
 *   - Failures. No response at all (offline, a timeout) or a response that says the service is
 *     busy (429, 503, Retry-After) pauses automatic lookups: 15 s, then 60 s, then 5 minutes, and
 *     for as long as the service asked. So being offline costs a request now and then, not one
 *     per answer. Any other unusable response counts against that answer only, which is not asked
 *     for again automatically for {@link #ANSWER_RETRY_MS}; {@link #ANSWER_FAILURES} of those in a
 *     row pause everything as well. An explicit lookup always tries.
 *
 * Use one instance from one thread. The app uses the main thread, and its transport reports there.
 */
public final class ReferenceLookup {
    public static final String BASE = "https://crosshare.org/api/clues/";
    public static final int MAX_IN_FLIGHT = 2, MAX_BATCH_IN_FLIGHT = 10, CACHE_ANSWERS = 150, CACHE_ROWS = 30000, TOP = 5;
    public static final long DEBOUNCE_MS = 400, RETRY_AFTER_MAX_MS = 3600000L, TOO_MANY_MS = 300000L, ANSWER_RETRY_MS = 300000L;
    public static final int ANSWER_FAILURES = 3;
    private static final long[] PAUSE_MS = { 15000L, 60000L, 300000L };
    private static final int FAILED_ANSWERS = 200;

    public interface Clock { long now(); }
    public interface Cancelable { void cancel(); }
    /** The transport calls exactly one of these, once, on the thread that owns the lookup. */
    public interface Receiver {
        void rows(List<ReferenceTools.ClueRow> rows);
        /**
         * status is the HTTP status of a response that could not be used, or 0 when there was no
         * response at all (offline, no route, a timeout). retryAfterMs is how long the service
         * asked callers to wait, or 0 when it did not say.
         */
        void failed(int status, long retryAfterMs);
    }
    public interface Transport { Cancelable fetch(String url, Receiver receiver); }
    /** Whether automatic lookups are switched on for this channel right now. */
    public interface Gate { boolean allowed(String channel); }
    /** Asks the owner to call {@link #pump()} again after this many milliseconds. */
    public interface Waker { void wakeIn(long delayMs); }
    public interface Listener { void update(Result result); }

    public enum State { OFF, INCOMPLETE, LOADING, READY, UNAVAILABLE }

    public static final class Result {
        public final State state;
        public final String answer;
        /** The rows as returned; empty unless the state is READY. Never modified. */
        public final List<ReferenceTools.ClueRow> rows;
        final int status;
        final long retryAfterMs;
        Result(State state, String answer, List<ReferenceTools.ClueRow> rows) { this(state,answer,rows,-1,0); }
        Result(State state, String answer, List<ReferenceTools.ClueRow> rows,int status) { this(state,answer,rows,status,0); }
        Result(State state, String answer, List<ReferenceTools.ClueRow> rows,int status,long retryAfterMs) {
            this.status=status; this.retryAfterMs=Math.max(0,retryAfterMs);
            this.state = state; this.answer = answer == null ? "" : answer;
            this.rows = rows == null ? Collections.<ReferenceTools.ClueRow>emptyList() : rows;
        }
        public int nytCount() { int n = 0; for (ReferenceTools.ClueRow row : rows) if (row.nyt) n++; return n; }
        /** The latest year among the returned rows: what this response covers, not what the archive covers. */
        public int latestYear(boolean nytOnly) { int year = 0; for (ReferenceTools.ClueRow row : rows) if (!nytOnly || row.nyt) year = Math.max(year, row.year); return year; }
        public List<ReferenceTools.ClueRow> top(boolean nytOnly, int limit) { return ReferenceLookup.top(rows, nytOnly, limit); }
    }

    private static final class Want {
        final String answer; final boolean automatic, batch; final Listener listener;
        Want(String answer, boolean automatic, boolean batch, Listener listener) { this.answer = answer; this.automatic = automatic; this.batch=batch; this.listener = listener; }
    }
    private static final class Job {
        final String answer; long due; boolean started, finished; Cancelable handle;
        Job(String answer, long due) { this.answer = answer; this.due = due; }
    }

    private final Clock clock;
    private final Transport transport;
    private final Gate gate;
    private final int cacheAnswers, cacheRows;
    final boolean permitsPuzzleRequests;
    private final Map<String, Want> wants = new LinkedHashMap<>();
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final LinkedHashMap<String, List<ReferenceTools.ClueRow>> cache = new LinkedHashMap<>(64, .75f, true);
    /** Answers whose own response could not be used, with the time until which they are not asked for again automatically. */
    private final LinkedHashMap<String, Long> failed = new LinkedHashMap<String, Long>() {
        private static final long serialVersionUID = 1L;
        @Override protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) { return size() > FAILED_ANSWERS; }
    };
    private Waker waker;
    private int cachedRows, inFlight, failures, pauses;
    private long pausedUntil, askedUntil, sourceRetryUntil;
    private boolean pumping, pumpAgain;

    public ReferenceLookup(Clock clock, Transport transport, Gate gate) { this(clock, transport, gate, CACHE_ANSWERS, CACHE_ROWS); }

    public ReferenceLookup(Clock clock, Transport transport, Gate gate, int cacheAnswers, int cacheRows) {
        this(clock, transport, gate, cacheAnswers, cacheRows, true);
    }

    public ReferenceLookup(Clock clock, Transport transport, Gate gate, int cacheAnswers, int cacheRows, boolean permitsPuzzleRequests) {
        this.permitsPuzzleRequests = permitsPuzzleRequests;
        if (clock == null || transport == null || gate == null) throw new IllegalArgumentException("Clock, transport and gate are required");
        this.clock = clock; this.transport = transport; this.gate = gate;
        this.cacheAnswers = Math.max(1, cacheAnswers); this.cacheRows = Math.max(1, cacheRows);
    }

    public void setWaker(Waker waker) { this.waker = waker; }

    /** A complete answer: letters A to Z only, all letters of rebus squares included. */
    public static boolean valid(String answer) {
        if (answer == null || answer.length() < 2 || answer.length() > 100) return false;
        for (int i = 0; i < answer.length(); i++) { char c = answer.charAt(i); if (c < 'A' || c > 'Z') return false; }
        return true;
    }

    /** The whole request for one answer. Nothing else from the puzzle is ever part of it. */
    public static String url(String answer) {
        if (!valid(answer)) throw new IllegalArgumentException("Invalid answer");
        return BASE + answer;
    }

    /** The answer a request address asks for. Anything but {@link #BASE} followed by a complete answer is refused, so the transport can send nothing else. */
    public static String answerOf(String url) {
        if (url == null || !url.startsWith(BASE) || !valid(url.substring(BASE.length()))) throw new IllegalArgumentException("Invalid answer");
        return url.substring(BASE.length());
    }

    /**
     * The most used clues first; equal counts by latest year, then by wording, so the order is
     * stable. With nytOnly only rows the source marks as having appeared in the NYT are ranked.
     * The count is the source's use count for that wording, whichever publications used it.
     */
    public static List<ReferenceTools.ClueRow> top(List<ReferenceTools.ClueRow> rows, boolean nytOnly, int limit) {
        List<ReferenceTools.ClueRow> ranked = new ArrayList<>();
        if (rows != null) for (ReferenceTools.ClueRow row : rows) if (row != null && (!nytOnly || row.nyt)) ranked.add(row);
        Collections.sort(ranked, new Comparator<ReferenceTools.ClueRow>() {
            @Override public int compare(ReferenceTools.ClueRow a, ReferenceTools.ClueRow b) {
                if (a.uses != b.uses) return a.uses > b.uses ? -1 : 1;
                if (a.year != b.year) return a.year > b.year ? -1 : 1;
                int text = a.text.compareToIgnoreCase(b.text);
                return text != 0 ? text : a.text.compareTo(b.text);
            }
        });
        return limit >= 0 && ranked.size() > limit ? new ArrayList<>(ranked.subList(0, limit)) : ranked;
    }

    /**
     * Asks for one answer on behalf of one channel (a view). The returned result is the state now:
     * READY from the cache, LOADING when a request is queued or under way (the listener then hears
     * the outcome, unless the channel asks for something else first), UNAVAILABLE while automatic
     * lookups are paused or this answer failed a short while ago, OFF when automatic lookups are
     * switched off, INCOMPLETE when the answer is not a complete word. Asking again replaces the
     * channel's earlier request.
     */
    public Result request(String channel, String answer, boolean automatic, Listener listener) {
        return request(channel,answer,automatic,false,listener);
    }

    private Result request(String channel, String answer, boolean automatic, boolean batch, Listener listener) {
        forget(channel, null, false);
        if (!valid(answer)) { pump(); return new Result(State.INCOMPLETE, answer, null); }
        if (automatic && !gate.allowed(channel)) { pump(); return new Result(State.OFF, answer, null); }
        List<ReferenceTools.ClueRow> hit = cache.get(answer);
        if (hit != null) { pump(); return new Result(State.READY, answer, hit); }
        long now = clock.now();
        Job job = jobs.get(answer);
        if (automatic && job == null && (paused(now) || failedLately(answer, now))) { pump(); return new Result(State.UNAVAILABLE, answer, null); }
        if (batch && job == null && providerPausedFor() > 0) { pump(); return new Result(State.UNAVAILABLE,answer,null,429,providerPausedFor()); }
        Want want = new Want(answer, automatic, batch, listener);
        wants.put(channel, want);
        if (job == null) jobs.put(answer, new Job(answer, now + (automatic ? DEBOUNCE_MS : 0)));
        else if (!job.started && !automatic) job.due = now;
        pump();
        if (wants.get(channel) == want) return new Result(State.LOADING, answer, null);
        // A transport that answers at once has already told the listener; say the same thing here.
        hit = cache.get(answer);
        return hit != null ? new Result(State.READY, answer, hit) : new Result(State.UNAVAILABLE, answer, null);
    }

    /** Explicit user-requested Autoclue. The caller owns the batch and its adaptive retry policy.
     * Normal background/individual lookups retain their original two-request admission limit.
     * All callers share the cache, deduplication and the provider's actual Retry-After hold. */
    Result requestBatch(String channel, String answer, Listener listener) {
        return request(channel,answer,false,true,listener);
    }

    long now() { return clock.now(); }
    long providerPausedFor() { return Math.max(0, sourceRetryUntil-clock.now()); }

    /** The answer from the cache, or null. Never causes a request. */
    public Result cached(String answer) {
        List<ReferenceTools.ClueRow> hit = answer == null ? null : cache.get(answer);
        return hit == null ? null : new Result(State.READY, answer, hit);
    }

    /**
     * The channel no longer wants its answer (the view moved on or closed). A request not yet sent
     * is dropped; one under way finishes into the cache and is shown to nobody. With an owner, only
     * that owner's request is released, so a view that is closing cannot release its successor's.
     */
    public void release(String channel, Listener owner) { forget(channel, owner, false); pump(); }

    /** Automatic lookups were switched off for this channel: as release, and requests under way that nobody else wants are abandoned. */
    public void optOut(String channel) { forget(channel, null, true); pump(); }

    public int cachedAnswers() { return cache.size(); }
    public int cachedRows() { return cachedRows; }
    public int inFlight() { return inFlight; }
    /** Milliseconds for which automatic lookups stay paused after failures; 0 when they are not. */
    public long pausedFor() { return Math.max(0, Math.max(pausedUntil, askedUntil) - clock.now()); }

    long pacedPausedFor() { return Math.max(pausedFor(), sourceRetryUntil - clock.now()); }

    /**
     * Sends what is due, wanted and allowed, within the limit. Returns the time in milliseconds
     * until the next queued request is due, or -1 when nothing is waiting on the clock (the waker,
     * when set, is asked for the same delay).
     */
    public long pump() {
        if (pumping) { pumpAgain = true; return -1; }
        pumping = true;
        long next;
        try {
            do {
                pumpAgain = false; next = -1;
                long now = clock.now();
                for (Job job : new ArrayList<>(jobs.values())) {
                    if (job.started || jobs.get(job.answer) != job) continue;
                    if (!wanted(job, true)) { jobs.remove(job.answer); continue; }
                    if (job.due > now) { next = next < 0 ? job.due - now : Math.min(next, job.due - now); continue; }
                    // Queued before a failure started the pause: an automatic lookup is not sent during it.
                    if (paused(now) && !explicit(job)) { jobs.remove(job.answer); deliver(job.answer, new Result(State.UNAVAILABLE, job.answer, null)); continue; }
                    boolean batch = batchRequested(job);
                    if (batch && providerPausedFor()>0) {
                        jobs.remove(job.answer);
                        deliver(job.answer,new Result(State.UNAVAILABLE,job.answer,null,429,providerPausedFor()));
                        continue;
                    }
                    int limit=batch?MAX_BATCH_IN_FLIGHT:MAX_IN_FLIGHT;
                    if (inFlight >= limit && (!yieldSlot() || inFlight >= limit)) continue;
                    start(job);
                }
            } while (pumpAgain);
        } finally { pumping = false; }
        if (next >= 0 && waker != null) waker.wakeIn(next);
        return next;
    }

    private boolean paused(long now) { return now < pausedUntil || now < askedUntil; }

    private boolean failedLately(String answer, long now) {
        Long until = failed.get(answer);
        if (until == null) return false;
        if (now < until) return true;
        failed.remove(answer); return false;
    }

    private void start(final Job job) {
        job.started = true; inFlight++;
        Cancelable handle = transport.fetch(url(job.answer), new Receiver() {
            @Override public void rows(List<ReferenceTools.ClueRow> rows) { finish(job, rows == null ? Collections.<ReferenceTools.ClueRow>emptyList() : rows, true, 200, 0); }
            @Override public void failed(int status, long retryAfterMs) { finish(job, null, false, status, retryAfterMs); }
        });
        if (!job.finished) job.handle = handle;
    }

    private void finish(Job job, List<ReferenceTools.ClueRow> rows, boolean ok, int status, long retryAfterMs) {
        if (job.finished) return;
        job.finished = true; inFlight--;
        if (jobs.get(job.answer) == job) jobs.remove(job.answer);
        long now = clock.now();
        if (ok) {
            // The service's own request to wait (askedUntil) outlasts a success; the back-off does not.
            failures = 0; pauses = 0; pausedUntil = 0; failed.remove(job.answer); store(job.answer, rows);
        } else {
            failures++;
            if (retryAfterMs > 0) sourceRetryUntil = Math.max(sourceRetryUntil, now + Math.min(retryAfterMs, Long.MAX_VALUE - now));
            long asked = Math.min(Math.max(0, retryAfterMs), RETRY_AFTER_MAX_MS);
            if (status == 429) asked = Math.max(asked, TOO_MANY_MS);
            if (asked > 0) askedUntil = Math.max(askedUntil, now + asked);
            boolean service = status == 0 || status == 429 || status == 503 || asked > 0;
            if (!service) { failed.remove(job.answer); failed.put(job.answer, now + ANSWER_RETRY_MS); }
            if (service || failures >= ANSWER_FAILURES) {
                pauses++;
                pausedUntil = Math.max(pausedUntil, now + PAUSE_MS[Math.min(pauses, PAUSE_MS.length) - 1]);
            }
        }
        deliver(job.answer, ok ? new Result(State.READY, job.answer, cache.get(job.answer)) : new Result(State.UNAVAILABLE, job.answer, null,status,retryAfterMs));
        pump();
    }

    /** Tells every channel still waiting for this answer, and stops their waiting. An automatic wait whose gate has closed hears nothing. */
    private void deliver(String answer, Result result) {
        List<Listener> waiting = new ArrayList<>();
        for (Iterator<Map.Entry<String, Want>> it = wants.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String, Want> entry = it.next(); Want want = entry.getValue();
            if (!want.answer.equals(answer)) continue;
            it.remove();
            if (want.automatic && !gate.allowed(entry.getKey())) continue;
            if (want.listener != null) waiting.add(want.listener);
        }
        for (Listener listener : waiting) listener.update(result);
    }

    private boolean batchRequested(Job job) {
        for (Want want : wants.values()) if (want.batch && want.answer.equals(job.answer)) return true;
        return false;
    }

    /** True when some channel asked for this job's answer explicitly, not through an automatic lookup. */
    private boolean explicit(Job job) {
        for (Want want : wants.values()) if (!want.automatic && want.answer.equals(job.answer)) return true;
        return false;
    }

    /** True when a channel still wants this job's answer. With enforce, automatic wants whose gate has closed are dropped first. */
    private boolean wanted(Job job, boolean enforce) {
        boolean any = false;
        for (Iterator<Map.Entry<String, Want>> it = wants.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String, Want> entry = it.next(); Want want = entry.getValue();
            if (!want.answer.equals(job.answer)) continue;
            if (enforce && want.automatic && !gate.allowed(entry.getKey())) { it.remove(); continue; }
            any = true;
        }
        return any;
    }

    /** Frees a place by abandoning the oldest request under way that no channel wants any more. */
    private boolean yieldSlot() {
        for (Job job : new ArrayList<>(jobs.values())) if (job.started && !wanted(job, false)) { abandon(job); return true; }
        return false;
    }

    private void abandon(Job job) {
        if (jobs.get(job.answer) == job) jobs.remove(job.answer);
        if (job.finished) return;
        job.finished = true;
        if (job.started) { inFlight--; if (job.handle != null) job.handle.cancel(); }
    }

    private void forget(String channel, Listener owner, boolean abandonUnwanted) {
        Want want = wants.get(channel);
        if (want != null && (owner == null || want.listener == owner)) wants.remove(channel);
        for (Job job : new ArrayList<>(jobs.values())) {
            if (wanted(job, false)) continue;
            if (!job.started) jobs.remove(job.answer);
            else if (abandonUnwanted) abandon(job);
        }
    }

    private void store(String answer, List<ReferenceTools.ClueRow> rows) {
        List<ReferenceTools.ClueRow> kept = Collections.unmodifiableList(new ArrayList<>(rows));
        List<ReferenceTools.ClueRow> old = cache.put(answer, kept);
        if (old != null) cachedRows -= old.size();
        cachedRows += kept.size();
        Iterator<Map.Entry<String, List<ReferenceTools.ClueRow>>> eldest = cache.entrySet().iterator();
        while ((cache.size() > cacheAnswers || cachedRows > cacheRows) && cache.size() > 1 && eldest.hasNext()) {
            Map.Entry<String, List<ReferenceTools.ClueRow>> entry = eldest.next();
            cachedRows -= entry.getValue().size(); eldest.remove();
        }
    }
}
