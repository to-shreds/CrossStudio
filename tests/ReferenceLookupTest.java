package com.jon.crosswordstudio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Historical clue lookups without a network: the clock, the transport and the connection are
 * stand-ins, so every address the app would ask for is recorded here and nothing leaves the host.
 * The clue wordings are synthetic. Covers the request itself (the privacy check: the answer and
 * nothing else), opt-out, incomplete answers, debounce, deduplication, the limit of two requests
 * at a time, the cache bounds, stale responses, failures and offline, the response parser with the
 * NYT filter, the top-five order, the year, and the few words the views show for each state.
 */
public final class ReferenceLookupTest {
    private static int checks;
    private static void check(boolean valid, String message) { checks++; if (!valid) throw new AssertionError(message); }
    private static void same(Object expected, Object actual, String message) {
        checks++;
        if (!(expected == null ? actual == null : expected.equals(actual))) throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
    }
    private interface Checked { void run() throws Exception; }
    private static void rejects(Checked action, String message) throws Exception { boolean rejected = false; try { action.run(); } catch (IllegalArgumentException expected) { rejected = true; } check(rejected, message); }

    private static final String BASE = "https://crosshare.org/api/clues/";
    private static final String WORKSHOP = ReferenceTools.WORKSHOP, ROWS = ReferenceTools.ROWS, WINDOW = ReferenceTools.WINDOW;

    static final class Clock implements ReferenceLookup.Clock { long now = 1000; @Override public long now() { return now; } }

    /** One request the lookup handed to the transport. */
    static final class Call {
        final String url; final ReferenceLookup.Receiver receiver; boolean done, canceled;
        Call(String url, ReferenceLookup.Receiver receiver) { this.url = url; this.receiver = receiver; }
    }

    /**
     * Stands in for the network. It records every address and answers when the test says so. Like
     * the app's transport it never reports a request that was canceled.
     */
    static final class Net implements ReferenceLookup.Transport {
        final List<String> urls = new ArrayList<>();
        final List<Call> calls = new ArrayList<>();
        int open, maxOpen, canceled;
        /** When set, every request is answered before fetch returns: rows, or a failure with this status. */
        List<ReferenceTools.ClueRow> immediateRows; int immediateStatus = -1;
        @Override public ReferenceLookup.Cancelable fetch(String url, ReferenceLookup.Receiver receiver) {
            urls.add(url); final Call call = new Call(url, receiver); calls.add(call); open++; maxOpen = Math.max(maxOpen, open);
            if (immediateRows != null) { call.done = true; open--; receiver.rows(immediateRows); }
            else if (immediateStatus >= 0) { call.done = true; open--; receiver.failed(immediateStatus, 0); }
            return new ReferenceLookup.Cancelable() { @Override public void cancel() { if (!call.done) { call.done = true; call.canceled = true; open--; canceled++; } } };
        }
        Call pending(String answer) {
            for (Call call : calls) if (!call.done && call.url.equals(BASE + answer)) return call;
            throw new AssertionError("No request under way for " + answer + "; requested so far: " + urls);
        }
        boolean waiting(String answer) { for (Call call : calls) if (!call.done && call.url.equals(BASE + answer)) return true; return false; }
        void answer(String answer, List<ReferenceTools.ClueRow> rows) { Call call = pending(answer); call.done = true; open--; call.receiver.rows(rows); }
        void fail(String answer, int status, long retryAfterMs) { Call call = pending(answer); call.done = true; open--; call.receiver.failed(status, retryAfterMs); }
    }

    /** What one view heard from the lookup. */
    static final class Ear implements ReferenceLookup.Listener {
        final List<ReferenceLookup.Result> heard = new ArrayList<>();
        @Override public void update(ReferenceLookup.Result result) { heard.add(result); }
        ReferenceLookup.Result last() { return heard.get(heard.size() - 1); }
    }

    /** A lookup with its stand-ins. Both automatic settings start switched on unless the test says otherwise. */
    static final class Bench {
        final Clock clock = new Clock(); final Net net = new Net(); final Set<String> on = new HashSet<>(Arrays.asList(WORKSHOP, ROWS));
        final List<Long> wakes = new ArrayList<>();
        final ReferenceLookup lookup;
        Bench() { this(ReferenceLookup.CACHE_ANSWERS, ReferenceLookup.CACHE_ROWS); }
        Bench(int answers, int rows) {
            lookup = new ReferenceLookup(clock, net, new ReferenceLookup.Gate() { @Override public boolean allowed(String channel) { return on.contains(channel); } }, answers, rows);
            lookup.setWaker(new ReferenceLookup.Waker() { @Override public void wakeIn(long delayMs) { wakes.add(delayMs); } });
        }
        /** Time passes, and the owner pumps as the waker asked. */
        void advance(long ms) { clock.now += ms; lookup.pump(); }
        ReferenceLookup.State auto(String channel, String answer, Ear ear) { return lookup.request(channel, answer, true, ear).state; }
        ReferenceLookup.State explicit(String channel, String answer, Ear ear) { return lookup.request(channel, answer, false, ear).state; }
        /** An explicit lookup answered at once, to put an answer in the cache. */
        void fill(String answer, int rows) { explicit("fill", answer, null); net.answer(answer, rows(answer, rows, 0)); }
    }

    private static List<ReferenceTools.ClueRow> rows(String tag, int nyt, int other) {
        List<ReferenceTools.ClueRow> list = new ArrayList<>();
        for (int i = 0; i < nyt; i++) list.add(new ReferenceTools.ClueRow("Synthetic " + tag + " clue " + i, true, 2000 + i % 20, 1 + i));
        for (int i = 0; i < other; i++) list.add(new ReferenceTools.ClueRow("Synthetic " + tag + " other " + i, false, 1990 + i % 30, 1 + i));
        return list;
    }

    private static final ReferenceLookup.State OFF = ReferenceLookup.State.OFF, INCOMPLETE = ReferenceLookup.State.INCOMPLETE, LOADING = ReferenceLookup.State.LOADING,
        READY = ReferenceLookup.State.READY, UNAVAILABLE = ReferenceLookup.State.UNAVAILABLE;

    public static void main(String[] args) throws Exception {
        addresses();
        optOut();
        incompleteAnswers();
        debounce();
        deduplication();
        concurrency();
        cacheBounds();
        staleResponses();
        offline();
        serviceLimits();
        answerFailures();
        immediateTransport();
        parsing();
        words();
        connection();
        endToEnd();
        randomized();
        sources(Paths.get(args.length > 0 ? args[0] : "."));
        System.out.println("PASS: " + checks + " clue reference lookup checks (no network).");
    }

    /**
     * What 1.1 removed stays removed. 1.0 printed a sentence about what is sent under every
     * answer's results and a hint under the clue field; now the disclosure is asked once, when a
     * setting is switched on, and the details are shown on request, both from ReferenceTools. No
     * clue view carries such a sentence, and no other file names the service's host, so no other
     * code can build an address for it.
     */
    private static void sources(Path root) throws Exception {
        Path dir = root.resolve("android/app/src/main/java/com/jon/crosswordstudio");
        check(Files.isDirectory(dir), "The app sources are where this suite expects them: " + dir);
        int files = 0; Set<String> views = new HashSet<>(Arrays.asList("ClueEditorView.java", "ClueListView.java", "ReferencePanel.java", "ReferenceText.java")), seen = new HashSet<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.java")) {
            for (Path file : stream) {
                files++;
                String name = file.getFileName().toString(), code = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                check(!code.contains("Only this answer is sent"), "The 1.0 sentence under each answer's results is gone: " + name);
                check(!code.contains("not a guarantee of original wording"), "The 1.0 hint under the clue field is gone: " + name);
                check(name.equals("ReferenceTools.java") || name.equals("ReferenceLookup.java") || !code.toLowerCase(java.util.Locale.ROOT).contains("crosshare.org"), "No other file names the clue service's host: " + name);
                if (views.contains(name)) {
                    seen.add(name);
                    check(!java.util.regex.Pattern.compile("\\b(sent|sends|send)\\b", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(code).find(), "No clue view says what a lookup sends; that is asked once, at opt-in: " + name);
                }
            }
        }
        check(files > 10, "The app sources were read"); same(views, seen, "Every clue view was read");
    }

    /** The request is the fixed address plus the answer. Nothing else can be put into it. */
    private static void addresses() throws Exception {
        same(BASE, ReferenceLookup.BASE, "The service address is the one 1.0 used");
        same("https://crosshare.org/api/clues/ALABAMA", ReferenceLookup.url("ALABAMA"), "The whole request address for one answer");
        same("ALABAMA", ReferenceLookup.answerOf("https://crosshare.org/api/clues/ALABAMA"), "The transport reads the answer back from the address");
        StringBuilder longest = new StringBuilder(); for (int i = 0; i < 100; i++) longest.append('Z');
        for (String good : new String[] { "AB", "OREO", "STAR", longest.toString() }) check(ReferenceLookup.valid(good), "A complete answer is accepted: " + good.length() + " letters");
        String[] bad = { null, "", "A", "alabama", "Alabama", "ALA AMA", " ALABAMA", "ALABAMA ", "ALABAMA\n", "AL·BAMA", "ALABAMA1", "ÉCLAIR", "ALA-BAMA", "A/B", "AB?C=D", "AB#C", "AB%20CD", "AB&CD", "../ADMIN", longest + "Z" };
        for (final String answer : bad) {
            check(!ReferenceLookup.valid(answer), "Not a complete answer: " + answer);
            rejects(() -> ReferenceLookup.url(answer), "No address is built for: " + answer);
        }
        String[] refused = { null, "", "http://crosshare.org/api/clues/ALABAMA", "https://crosshare.org/api/clues/", "https://crosshare.org/api/clues/alabama", "https://crosshare.org/api/clues/ALABAMA/",
            "https://crosshare.org/api/clues/ALABAMA?clue=Draft", "https://crosshare.org/api/clues/ALABAMA#x", "https://crosshare.org/api/clues/ALA%20BAMA", "https://crosshare.org.example.test/api/clues/ALABAMA",
            "https://example.test/api/clues/ALABAMA", "https://crosshare.org/api/other/ALABAMA", "https://user@crosshare.org/api/clues/ALABAMA", " https://crosshare.org/api/clues/ALABAMA" };
        for (final String url : refused) rejects(() -> ReferenceLookup.answerOf(url), "The transport refuses the address: " + url);
        same(ReferenceTools.AUTO, ReferenceTools.settingFor(WORKSHOP), "The clue workshop's automatic lookups follow their own setting");
        same(ReferenceTools.LIST, ReferenceTools.settingFor(ROWS), "The All clues reference line follows a separate setting");
        same(null, ReferenceTools.settingFor(WINDOW), "The history window never looks up automatically");
        check(!ReferenceTools.AUTO.equals(ReferenceTools.LIST), "Two separate opt-in settings");
    }

    /** Nothing is requested while the setting is off, and switching it off stops what was started. */
    private static void optOut() {
        Bench b = new Bench(); b.on.clear(); Ear ear = new Ear();
        same(OFF, b.auto(WORKSHOP, "ALABAMA", ear), "Opted out: an automatic lookup reports OFF");
        same(OFF, b.auto(ROWS, "ALABAMA", ear), "Opted out: the All clues line reports OFF");
        b.advance(60000);
        check(b.net.urls.isEmpty() && ear.heard.isEmpty() && b.wakes.isEmpty(), "Opted out: nothing is requested, scheduled or reported");
        same(0, b.lookup.inFlight(), "Opted out: nothing under way");

        // The two settings are independent: the workshop's does not switch the list's on.
        b.on.add(WORKSHOP);
        same(OFF, b.auto(ROWS, "OREGON", ear), "The list stays off while only the workshop setting is on");
        same(LOADING, b.auto(WORKSHOP, "OREGON", ear), "The workshop setting allows the workshop's lookup");
        b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(Arrays.asList(BASE + "OREGON"), b.net.urls, "One request, for the workshop's answer");
        // A channel that has no setting (the history window) is never automatic.
        same(OFF, b.auto(WINDOW, "NEVADA", ear), "A channel without a setting cannot look up automatically");

        // Switched off while the lookup waits out the debounce: it is never sent.
        b = new Bench(); ear = new Ear();
        same(LOADING, b.auto(WORKSHOP, "ALABAMA", ear), "Opted in: the lookup is queued");
        b.on.remove(WORKSHOP); b.advance(ReferenceLookup.DEBOUNCE_MS * 3);
        check(b.net.urls.isEmpty() && ear.heard.isEmpty(), "Switched off during the debounce: nothing is sent");

        // Switched off while the request is under way: it is abandoned and nothing is shown.
        b = new Bench(); ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(1, b.net.open, "The request is under way");
        b.on.remove(WORKSHOP); b.lookup.optOut(WORKSHOP);
        check(b.net.canceled == 1 && b.net.open == 0 && b.lookup.inFlight() == 0, "Opting out abandons the request under way");
        check(ear.heard.isEmpty() && b.lookup.cachedAnswers() == 0, "Nothing is shown or kept from an abandoned request");

        // The setting flips elsewhere (Settings) while a request is under way: its result is not shown.
        b = new Bench(); ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.on.remove(WORKSHOP); b.net.answer("ALABAMA", rows("a", 3, 1));
        check(ear.heard.isEmpty(), "A result that arrives after opting out is not shown");
        same(OFF, b.auto(WORKSHOP, "ALABAMA", ear), "Opted out: OFF even for an answer already fetched");

        // Opting out of one channel leaves a request another view still wants.
        b = new Bench(); ear = new Ear(); Ear list = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.auto(ROWS, "ALABAMA", list); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.on.remove(WORKSHOP); b.lookup.optOut(WORKSHOP);
        check(b.net.canceled == 0 && b.net.open == 1, "A request another view still wants is not abandoned");
        b.net.answer("ALABAMA", rows("a", 2, 0));
        check(ear.heard.isEmpty() && list.heard.size() == 1 && list.last().state == READY, "Only the view that is still opted in hears the result");

        // The manual lookup stays: an explicit request goes whatever the settings say.
        b = new Bench(); b.on.clear(); ear = new Ear();
        same(LOADING, b.explicit(WINDOW, "ALABAMA", ear), "The manual lookup works with both settings off");
        same(Arrays.asList(BASE + "ALABAMA"), b.net.urls, "The manual lookup sends the one answer, at once");
        b.net.answer("ALABAMA", rows("a", 1, 0));
        same(READY, ear.last().state, "The manual lookup shows its result");
    }

    /** An incomplete answer is never sent. */
    private static void incompleteAnswers() {
        Bench b = new Bench(); Ear ear = new Ear();
        for (String answer : new String[] { "ALA AMA", "A  ", "", null, "A", "alabama", "ALABAMA?", "ÉCLAIR" }) {
            same(INCOMPLETE, b.auto(WORKSHOP, answer, ear), "Automatic lookup of an incomplete answer: " + answer);
            same(INCOMPLETE, b.explicit(WINDOW, answer, ear), "Manual lookup of an incomplete answer: " + answer);
        }
        b.advance(60000);
        check(b.net.urls.isEmpty() && ear.heard.isEmpty(), "Nothing is sent for an incomplete answer");
        same("", b.lookup.request(WORKSHOP, null, true, ear).answer, "A missing answer is reported as empty, not null");
    }

    /** An automatic lookup waits; moving on inside that time means the earlier answer is never requested. */
    private static void debounce() {
        Bench b = new Bench(); Ear ear = new Ear();
        same(400L, ReferenceLookup.DEBOUNCE_MS, "The debounce is 400 ms");
        same(LOADING, b.auto(WORKSHOP, "ALABAMA", ear), "An automatic lookup starts as LOADING");
        check(b.net.urls.isEmpty(), "Nothing is sent at once");
        same(Arrays.asList(400L), b.wakes, "The owner is asked to come back when the debounce ends");
        b.clock.now += 399; same(1L, b.lookup.pump(), "One millisecond short: still waiting");
        check(b.net.urls.isEmpty(), "Nothing is sent before the debounce ends");
        b.advance(1);
        same(Arrays.asList(BASE + "ALABAMA"), b.net.urls, "Sent when the debounce ends");
        same(-1L, b.lookup.pump(), "Nothing left waiting on the clock");

        // Moving through answers: only the one the constructor stops on is requested.
        b = new Bench(); ear = new Ear();
        String[] passed = { "ALABAMA", "ALASKA", "ARIZONA", "ARKANSAS", "COLORADO", "DELAWARE", "FLORIDA" };
        for (String answer : passed) { same(LOADING, b.auto(WORKSHOP, answer, ear), "Passing " + answer); b.advance(120); }
        check(b.net.urls.isEmpty(), "Answers passed inside the debounce are never requested");
        b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(Arrays.asList(BASE + "FLORIDA"), b.net.urls, "Only the answer the constructor stopped on is requested");
        b.net.answer("FLORIDA", rows("f", 2, 2));
        check(ear.heard.size() == 1 && ear.last().answer.equals("FLORIDA"), "Only that answer is reported");

        // The same answer asked again while it waits restarts the wait; it is still one request.
        b = new Bench(); ear = new Ear();
        b.auto(ROWS, "OHIO", ear); b.advance(300); b.auto(ROWS, "OHIO", ear); b.advance(300);
        check(b.net.urls.isEmpty(), "Asking again restarts the debounce");
        b.advance(100);
        same(Arrays.asList(BASE + "OHIO"), b.net.urls, "One request after the restarted debounce");

        // A manual lookup does not wait, and takes over an automatic one that is still waiting.
        b = new Bench(); ear = new Ear(); Ear window = new Ear();
        b.auto(WORKSHOP, "IDAHO", ear); b.advance(100);
        same(LOADING, b.explicit(WINDOW, "IDAHO", window), "A manual lookup of the same answer");
        same(Arrays.asList(BASE + "IDAHO"), b.net.urls, "The manual lookup sends at once, as one request for both views");
        b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(1, b.net.urls.size(), "The automatic lookup does not send a second request");
        b.net.answer("IDAHO", rows("i", 1, 0));
        check(ear.heard.size() == 1 && window.heard.size() == 1, "Both views hear the one result");

        // Released before it was sent: never sent.
        b = new Bench(); ear = new Ear();
        b.auto(WORKSHOP, "IOWA", ear); b.advance(200); b.lookup.release(WORKSHOP, ear); b.advance(1000);
        check(b.net.urls.isEmpty() && ear.heard.isEmpty(), "A lookup released during the debounce is never sent");
    }

    /** One request per answer, however many views ask and however often. */
    private static void deduplication() {
        Bench b = new Bench(); Ear workshop = new Ear(), list = new Ear(), window = new Ear();
        b.auto(WORKSHOP, "UTAH", workshop); b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(LOADING, b.auto(ROWS, "UTAH", list), "A second view asks for the answer under way");
        same(LOADING, b.explicit(WINDOW, "UTAH", window), "A third view asks for it explicitly");
        same(LOADING, b.auto(WORKSHOP, "UTAH", workshop), "The first view asks again");
        b.advance(5000);
        same(Arrays.asList(BASE + "UTAH"), b.net.urls, "One request for one answer");
        List<ReferenceTools.ClueRow> rows = rows("u", 4, 3);
        b.net.answer("UTAH", rows);
        check(workshop.heard.size() == 1 && list.heard.size() == 1 && window.heard.size() == 1, "Each view hears the result once");
        same(7, workshop.last().rows.size(), "The rows reach the view");
        ReferenceLookup.Result again = b.lookup.request(WORKSHOP, "UTAH", true, workshop);
        check(again.state == READY && again.rows.size() == 7, "Asked again: answered from memory");
        same(READY, b.explicit(WINDOW, "UTAH", window), "A manual lookup of a cached answer is answered from memory too");
        b.advance(5000);
        same(1, b.net.urls.size(), "No second request for a cached answer");
        check(workshop.heard.size() == 1, "A cached answer is returned, not reported a second time");
        boolean frozen = false; try { again.rows.add(rows.get(0)); } catch (UnsupportedOperationException expected) { frozen = true; }
        check(frozen, "Cached rows cannot be modified by a view");
        check(b.lookup.cached("UTAH") != null && b.lookup.cached("TEXAS") == null && b.lookup.cached(null) == null, "cached() reads the cache and never asks");
        same(1, b.net.urls.size(), "cached() caused no request");
    }

    /** Never more than two requests at a time. */
    private static void concurrency() {
        same(2, ReferenceLookup.MAX_IN_FLIGHT, "The limit is two requests at a time");
        Bench b = new Bench(); Ear one = new Ear(), two = new Ear(), three = new Ear(), four = new Ear();
        b.explicit("one", "MAINE", one); b.explicit("two", "MONTANA", two); b.explicit("three", "NEVADA", three); b.explicit("four", "OHIO", four);
        same(Arrays.asList(BASE + "MAINE", BASE + "MONTANA"), b.net.urls, "Two requests go; the others wait their turn");
        check(b.net.open == 2 && b.lookup.inFlight() == 2, "Two under way");
        b.advance(60000);
        same(2, b.net.urls.size(), "Waiting does not start a third request");
        b.net.answer("MAINE", rows("m", 1, 0));
        same(Arrays.asList(BASE + "MAINE", BASE + "MONTANA", BASE + "NEVADA"), b.net.urls, "A finished request frees a place for the next in line");
        b.net.fail("MONTANA", 500, 0);
        same(4, b.net.urls.size(), "A failed request frees a place as well");
        b.net.answer("NEVADA", rows("n", 1, 0)); b.net.answer("OHIO", rows("o", 1, 0));
        check(b.net.maxOpen == 2 && b.net.open == 0 && b.lookup.inFlight() == 0, "Never more than two at a time");
        check(one.last().state == READY && two.last().state == UNAVAILABLE && three.last().state == READY && four.last().state == READY, "Every waiting view hears its own outcome");

        // A request nobody waits for any more gives up its place to one that is wanted.
        b = new Bench(); Ear ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.auto(WORKSHOP, "ALASKA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        check(b.net.open == 2 && b.net.canceled == 0, "The answer left behind stays under way while there is room");
        b.auto(WORKSHOP, "ARIZONA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(Arrays.asList(BASE + "ALABAMA", BASE + "ALASKA", BASE + "ARIZONA"), b.net.urls, "The third answer is requested");
        check(b.net.canceled == 1 && !b.net.waiting("ALABAMA"), "The oldest request nobody wants gave up its place");
        check(b.net.open == 2 && b.net.maxOpen == 2 && b.lookup.inFlight() == 2, "Still never more than two");
        b.net.answer("ARIZONA", rows("z", 1, 0));
        check(ear.heard.size() == 1 && ear.last().answer.equals("ARIZONA"), "The view hears the answer it is on");
        // Two wanted requests are never pushed out.
        b = new Bench(); Ear a = new Ear(), c = new Ear(), d = new Ear();
        b.explicit("one", "MAINE", a); b.explicit("two", "MONTANA", c); b.explicit("three", "NEVADA", d);
        check(b.net.canceled == 0 && b.net.urls.size() == 2, "Wanted requests are not abandoned to make room");
    }

    /** The cache is bounded by answers and by rows, and drops the least recently used. */
    private static void cacheBounds() {
        Bench b = new Bench(3, 1000);
        b.fill("AAA", 2); b.fill("BBB", 2); b.fill("CCC", 2);
        check(b.lookup.cachedAnswers() == 3 && b.lookup.cachedRows() == 6, "Three answers cached");
        same(READY, b.auto(WORKSHOP, "AAA", null), "Using the oldest answer makes it the most recent");
        b.fill("DDD", 2);
        same(3, b.lookup.cachedAnswers(), "The cache holds no more answers than its bound");
        check(b.lookup.cached("BBB") == null, "The least recently used answer was dropped");
        check(b.lookup.cached("AAA") != null && b.lookup.cached("CCC") != null && b.lookup.cached("DDD") != null, "The others stay");
        same(6, b.lookup.cachedRows(), "The row count follows the eviction");
        int sent = b.net.urls.size();
        same(LOADING, b.explicit(WINDOW, "BBB", null), "A dropped answer is looked up again when asked for");
        same(sent + 1, b.net.urls.size(), "which costs one request");

        // Bounded by rows too.
        b = new Bench(10, 10);
        b.fill("AAA", 6); b.fill("BBB", 6);
        check(b.lookup.cachedAnswers() == 1 && b.lookup.cachedRows() == 6 && b.lookup.cached("AAA") == null, "Rows over the bound drop the older answer");
        b.fill("CCC", 25);
        check(b.lookup.cachedAnswers() == 1 && b.lookup.cachedRows() == 25 && b.lookup.cached("CCC") != null, "The newest answer is kept even when it alone is over the bound");
        b.fill("DDD", 1);
        check(b.lookup.cachedAnswers() == 1 && b.lookup.cachedRows() == 1 && b.lookup.cached("CCC") == null, "and is dropped as soon as another arrives");

        // The app's own bounds.
        check(ReferenceLookup.CACHE_ANSWERS == 150 && ReferenceLookup.CACHE_ROWS == 30000 && ReferenceTools.MAX_ROWS == 5000, "The app's cache bounds");
        b = new Bench();
        List<String> names = new ArrayList<>();
        for (char x = 'A'; x <= 'G'; x++) for (char y = 'A'; y <= 'Z'; y++) names.add("Q" + x + y);
        for (int i = 0; i <= ReferenceLookup.CACHE_ANSWERS; i++) b.fill(names.get(i), 1);
        same(ReferenceLookup.CACHE_ANSWERS, b.lookup.cachedAnswers(), "The default cache holds 150 answers");
        check(b.lookup.cached(names.get(0)) == null && b.lookup.cached(names.get(1)) != null, "The first of 151 answers was dropped");
        b = new Bench(1000, ReferenceLookup.CACHE_ROWS);
        for (int i = 0; i < 8; i++) b.fill(names.get(i), 5000);
        check(b.lookup.cachedRows() <= ReferenceLookup.CACHE_ROWS && b.lookup.cachedAnswers() == 6, "The default cache holds at most 30,000 rows");
    }

    /** A response for an answer the view has left is not shown. */
    private static void staleResponses() {
        Bench b = new Bench(); Ear ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.auto(WORKSHOP, "ALASKA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(2, b.net.open, "Both requests are under way");
        b.net.answer("ALABAMA", rows("old", 3, 0));
        check(ear.heard.isEmpty(), "The response for the answer left behind is not shown");
        b.net.answer("ALASKA", rows("new", 2, 0));
        check(ear.heard.size() == 1 && ear.last().answer.equals("ALASKA") && ear.last().rows.size() == 2, "The response for the answer on screen is shown");
        // Going back costs nothing: the late response was kept.
        ReferenceLookup.Result back = b.lookup.request(WORKSHOP, "ALABAMA", true, ear);
        check(back.state == READY && back.rows.size() == 3 && b.net.urls.size() == 2, "Going back is answered from memory, without a second request");

        // Responses in the other order, and a failure for the answer left behind.
        b = new Bench(); ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.auto(WORKSHOP, "ALASKA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.net.answer("ALASKA", rows("new", 2, 0));
        b.net.fail("ALABAMA", 500, 0);
        check(ear.heard.size() == 1 && ear.last().state == READY && ear.last().answer.equals("ALASKA"), "A late failure for another answer does not replace what is shown");

        // A view that closed hears nothing; its successor on the same channel is not released by it.
        b = new Bench(); Ear closing = new Ear(), successor = new Ear();
        b.explicit(WORKSHOP, "ALABAMA", closing);
        b.explicit(WORKSHOP, "ALASKA", successor);
        b.lookup.release(WORKSHOP, closing);
        b.net.answer("ALASKA", rows("s", 1, 0));
        check(successor.heard.size() == 1, "A closing view cannot release its successor's lookup");
        b.net.answer("ALABAMA", rows("c", 1, 0));
        check(closing.heard.isEmpty(), "The closed view hears nothing");
        b.explicit(WORKSHOP, "ARIZONA", successor); b.lookup.release(WORKSHOP, successor);
        b.net.answer("ARIZONA", rows("z", 4, 0));
        check(successor.heard.size() == 1 && b.lookup.cached("ARIZONA") != null, "After release the result is kept but shown to nobody");
    }

    /** Offline costs a request now and then, not one per answer. */
    private static void offline() {
        Bench b = new Bench(); Ear ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.net.fail("ALABAMA", 0, 0);
        check(ear.heard.size() == 1 && ear.last().state == UNAVAILABLE && ear.last().rows.isEmpty(), "No response: the view hears UNAVAILABLE");
        same(15000L, b.lookup.pausedFor(), "Automatic lookups pause for 15 s");
        for (String answer : new String[] { "ALASKA", "ARIZONA", "ARKANSAS" }) { same(UNAVAILABLE, b.auto(WORKSHOP, answer, ear), "During the pause: " + answer); b.advance(1000); }
        same(1, b.net.urls.size(), "No request per answer while offline");
        same(1, ear.heard.size(), "The pause is returned as the state, not reported again");
        b.advance(11999);
        same(UNAVAILABLE, b.auto(WORKSHOP, "COLORADO", ear), "One millisecond before the pause ends");
        b.advance(1);
        same(LOADING, b.auto(WORKSHOP, "COLORADO", ear), "The pause is over: the next answer is tried");
        b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(2, b.net.urls.size(), "One more request");
        b.net.fail("COLORADO", 0, 0);
        same(60000L, b.lookup.pausedFor(), "Still offline: the pause grows to 60 s");
        b.advance(60000); b.auto(WORKSHOP, "DELAWARE", ear); b.advance(ReferenceLookup.DEBOUNCE_MS); b.net.fail("DELAWARE", 0, 0);
        same(300000L, b.lookup.pausedFor(), "Then to 5 minutes");
        b.advance(300000); b.auto(WORKSHOP, "FLORIDA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS); b.net.fail("FLORIDA", 0, 0);
        same(300000L, b.lookup.pausedFor(), "And stays at 5 minutes");
        same(4, b.net.urls.size(), "Four requests in over six minutes offline");

        // A manual lookup always tries, also during a pause.
        Ear window = new Ear();
        same(LOADING, b.explicit(WINDOW, "GEORGIA", window), "A manual lookup during the pause");
        same(5, b.net.urls.size(), "is sent at once");
        b.net.answer("GEORGIA", rows("g", 2, 0));
        check(window.last().state == READY, "Back online: the manual lookup shows its result");
        same(0L, b.lookup.pausedFor(), "A success ends the pause");
        same(LOADING, b.auto(WORKSHOP, "ALABAMA", ear), "An answer that failed while offline is tried again");
        b.advance(ReferenceLookup.DEBOUNCE_MS); b.net.fail("ALABAMA", 0, 0);
        same(15000L, b.lookup.pausedFor(), "After a success the pause starts again at 15 s");

        // A lookup that was waiting when the pause began is not sent.
        b = new Bench(); ear = new Ear(); Ear list = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.auto(ROWS, "ALASKA", list); b.advance(100);
        b.net.fail("ALABAMA", 0, 0);
        b.advance(ReferenceLookup.DEBOUNCE_MS);
        same(1, b.net.urls.size(), "The waiting automatic lookup is not sent during the pause");
        check(list.heard.size() == 1 && list.last().state == UNAVAILABLE && list.last().answer.equals("ALASKA"), "Its view hears UNAVAILABLE");
        // A manual lookup that was waiting for a place is still sent.
        b = new Bench(); Ear one = new Ear(), two = new Ear(), three = new Ear();
        b.explicit("one", "MAINE", one); b.explicit("two", "MONTANA", two); b.explicit("three", "NEVADA", three);
        b.net.fail("MAINE", 0, 0);
        check(b.net.waiting("NEVADA"), "A manual lookup waiting for a place is sent although a pause began");
    }

    /** The service's own request to wait is honored, and outlasts a success. */
    private static void serviceLimits() {
        Bench b = new Bench(); Ear ear = new Ear();
        b.auto(WORKSHOP, "ALABAMA", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.net.fail("ALABAMA", 429, 120000);
        same(300000L, b.lookup.pausedFor(), "Too many requests: at least five minutes, even when the service asks for less");
        same(UNAVAILABLE, b.auto(WORKSHOP, "ALASKA", ear), "Automatic lookups stop");
        Ear window = new Ear();
        b.advance(60000); b.explicit(WINDOW, "ARIZONA", window); b.net.answer("ARIZONA", rows("z", 1, 0));
        same(240000L, b.lookup.pausedFor(), "A manual success does not shorten the wait the service asked for");
        same(UNAVAILABLE, b.auto(WORKSHOP, "ALASKA", ear), "Automatic lookups stay stopped");
        b.advance(239999); same(UNAVAILABLE, b.auto(WORKSHOP, "ALASKA", ear), "Until the wait is over");
        b.advance(1); same(LOADING, b.auto(WORKSHOP, "ALASKA", ear), "Then they resume");
        same(2, b.net.urls.size(), "Two requests in those five minutes: the refused one and the manual one");

        b = new Bench(); b.explicit(WINDOW, "ALABAMA", null); b.net.fail("ALABAMA", 503, 1800000);
        same(1800000L, b.lookup.pausedFor(), "Retry-After of 30 minutes is honored");
        b = new Bench(); b.explicit(WINDOW, "ALABAMA", null); b.net.fail("ALABAMA", 503, 86400000L);
        same(ReferenceLookup.RETRY_AFTER_MAX_MS, b.lookup.pausedFor(), "A very long Retry-After is capped at one hour");
        b = new Bench(); b.explicit(WINDOW, "ALABAMA", null); b.net.fail("ALABAMA", 503, 0);
        same(15000L, b.lookup.pausedFor(), "Service unavailable without Retry-After: the ordinary pause");
        b = new Bench(); b.explicit(WINDOW, "ALABAMA", null); b.net.fail("ALABAMA", 500, 45000);
        same(45000L, b.lookup.pausedFor(), "Any response with Retry-After pauses for that long");
        b = new Bench(); b.explicit(WINDOW, "ALABAMA", null); b.net.fail("ALABAMA", 503, -5);
        same(15000L, b.lookup.pausedFor(), "A negative wait is ignored");
        // A later, shorter pause never shortens a longer one.
        b = new Bench(); b.explicit(WINDOW, "ALABAMA", null); b.net.fail("ALABAMA", 429, 600000);
        b.explicit(WINDOW, "ALASKA", null); b.net.fail("ALASKA", 0, 0);
        same(600000L, b.lookup.pausedFor(), "A later failure does not shorten the wait the service asked for");

        same(120000L, ReferenceTools.retryAfterMs("120"), "Retry-After in seconds");
        same(30000L, ReferenceTools.retryAfterMs(" 30 "), "Retry-After with spaces");
        same(60000L, ReferenceTools.retryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT",java.time.Instant.parse("2026-10-21T07:27:00Z").toEpochMilli()),"HTTP-date Retry-After");
        same(99999999000L, ReferenceTools.retryAfterMs("99999999"),"A long Retry-After is preserved for paced retrieval");
        for (String header : new String[] { null, "", "soon", "-5", "1.5" }) same(0L, ReferenceTools.retryAfterMs(header), "Retry-After that is not a plain number of seconds: " + header);
    }

    /** A response that is unusable for one answer does not stop the others. */
    private static void answerFailures() {
        Bench b = new Bench(); Ear ear = new Ear();
        b.auto(WORKSHOP, "QWERTYISH", ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
        b.net.fail("QWERTYISH", 500, 0);
        check(ear.last().state == UNAVAILABLE, "The view hears UNAVAILABLE");
        same(0L, b.lookup.pausedFor(), "One answer's failure does not pause the others");
        same(LOADING, b.auto(WORKSHOP, "ALABAMA", ear), "The next answer is looked up");
        b.advance(ReferenceLookup.DEBOUNCE_MS); b.net.answer("ALABAMA", rows("a", 1, 0));
        same(READY, ear.last().state, "and shown");
        // The answer that failed is not asked for again automatically for five minutes.
        same(UNAVAILABLE, b.auto(WORKSHOP, "QWERTYISH", ear), "Back on the answer that failed");
        b.advance(ReferenceLookup.ANSWER_RETRY_MS - ReferenceLookup.DEBOUNCE_MS - 1);
        same(UNAVAILABLE, b.auto(WORKSHOP, "QWERTYISH", ear), "Still within five minutes of its failure");
        same(2, b.net.urls.size(), "No repeated request for it");
        // Retry is a manual lookup: it goes at once.
        same(LOADING, b.explicit(WORKSHOP, "QWERTYISH", ear), "Retry");
        same(3, b.net.urls.size(), "Retry sends");
        b.net.fail("QWERTYISH", 404, 0);
        same(UNAVAILABLE, b.auto(WORKSHOP, "QWERTYISH", ear), "Failed again: remembered again");
        b.advance(ReferenceLookup.ANSWER_RETRY_MS);
        same(LOADING, b.auto(WORKSHOP, "QWERTYISH", ear), "After five minutes it is tried again");
        b.advance(ReferenceLookup.DEBOUNCE_MS); b.net.answer("QWERTYISH", new ArrayList<ReferenceTools.ClueRow>());
        check(ear.last().state == READY && ear.last().rows.isEmpty(), "An empty list is a result, not a failure");
        same(READY, b.auto(WORKSHOP, "QWERTYISH", ear), "and is cached like any other");

        // Three unusable responses in a row are the service's problem: everything pauses.
        b = new Bench(); ear = new Ear();
        int[] statuses = { 500, 404, 200 };
        String[] answers = { "ALABAMA", "ALASKA", "ARIZONA" };
        for (int i = 0; i < 3; i++) {
            same(0L, b.lookup.pausedFor(), "Not paused before failure " + (i + 1));
            b.auto(WORKSHOP, answers[i], ear); b.advance(ReferenceLookup.DEBOUNCE_MS); b.net.fail(answers[i], statuses[i], 0);
        }
        same(3, ReferenceLookup.ANSWER_FAILURES, "Three in a row");
        same(15000L, b.lookup.pausedFor(), "Three unusable responses in a row pause automatic lookups");
        same(UNAVAILABLE, b.auto(WORKSHOP, "ARKANSAS", ear), "Paused");
        // A success in between starts the count again.
        b = new Bench(); ear = new Ear();
        String[] mixed = { "ALABAMA", "ALASKA", "ARIZONA", "ARKANSAS", "COLORADO" };
        for (int i = 0; i < mixed.length; i++) {
            b.auto(WORKSHOP, mixed[i], ear); b.advance(ReferenceLookup.DEBOUNCE_MS);
            if (i == 2) b.net.answer(mixed[i], rows("ok", 1, 0)); else b.net.fail(mixed[i], 500, 0);
        }
        same(0L, b.lookup.pausedFor(), "Two failures, a success, two failures: no pause");
        same(5, b.net.urls.size(), "Every answer was tried");
    }

    /** A transport may answer before fetch returns. */
    private static void immediateTransport() {
        Bench b = new Bench(); Ear ear = new Ear();
        b.net.immediateRows = rows("now", 2, 1);
        ReferenceLookup.Result result = b.lookup.request(WINDOW, "ALABAMA", false, ear);
        check(result.state == READY && result.rows.size() == 3, "An immediate answer is returned as READY");
        check(ear.heard.size() == 1 && ear.last().state == READY, "and reported once");
        check(b.lookup.inFlight() == 0 && b.net.open == 0, "Nothing is left under way");
        b = new Bench(); ear = new Ear(); b.net.immediateStatus = 0;
        same(UNAVAILABLE, b.explicit(WINDOW, "ALABAMA", ear), "An immediate failure is returned as UNAVAILABLE");
        check(ear.heard.size() == 1 && b.lookup.inFlight() == 0, "and reported once");
        boolean refused = false; try { new ReferenceLookup(null, b.net, null); } catch (IllegalArgumentException expected) { refused = true; }
        check(refused, "A lookup needs its clock, transport and gate");
    }

    /** A realistic response body in the source's format (index, clue, NYT mark, year, uses, difficulty, traps), with synthetic wording. */
    static final String BODY = "["
        + "{\"i\":101,\"c\":\"Synthetic clue one\",\"n\":true,\"y\":2019,\"f\":12,\"d\":2.31,\"t\":[5,9]},"
        + "{\"i\":102,\"c\":\"Synthetic clue two\",\"n\":true,\"y\":2021,\"f\":12,\"d\":3,\"t\":[]},"
        + "{\"i\":103,\"c\":\"Synthetic clue three\",\"n\":false,\"y\":2022,\"f\":40,\"d\":1.5,\"t\":[7]},"
        + "{\"i\":104,\"c\":\"Synthetic clue four\",\"n\":true,\"y\":2005,\"f\":30,\"d\":2,\"t\":[]},"
        + "{\"i\":105,\"c\":\"synthetic clue five\",\"n\":true,\"y\":2010,\"f\":7,\"d\":2,\"t\":[]},"
        + "{\"i\":106,\"c\":\"Synthetic clue six\",\"n\":true,\"y\":2010,\"f\":7,\"d\":2,\"t\":[]},"
        + "{\"i\":107,\"c\":\"Synthetic clue seven\",\"n\":true,\"y\":1998,\"f\":3,\"d\":4,\"t\":[]},"
        + "{\"i\":108,\"c\":\"  Synthetic clue eight  \",\"n\":true,\"y\":2016,\"f\":1,\"d\":4.5,\"t\":[]},"
        + "{\"i\":109,\"c\":\"Synthetic clue nine\",\"n\":false,\"y\":2020,\"f\":2,\"d\":2.5,\"t\":[]},"
        + "{\"i\":110,\"c\":\"Synthetic clue one\",\"n\":true,\"y\":2019,\"f\":12,\"d\":2.31,\"t\":[5,9]},"
        + "{\"i\":111,\"c\":\"   \",\"n\":true,\"y\":2019,\"f\":1,\"d\":1,\"t\":[]},"
        + "{\"i\":112,\"c\":\"No mark\",\"y\":2019,\"f\":1,\"d\":1,\"t\":[]},"
        + "{\"i\":113,\"c\":\"Mark as text\",\"n\":\"true\",\"y\":2019,\"f\":1},"
        + "{\"i\":114,\"c\":\"Year zero\",\"n\":true,\"y\":0,\"f\":1},"
        + "{\"i\":115,\"c\":\"Negative uses\",\"n\":true,\"y\":2001,\"f\":-4},"
        + "{\"i\":116,\"c\":17,\"n\":true,\"y\":2001,\"f\":4},"
        + "\"not a row\",null,"
        + "{\"i\":117,\"c\":\"Synthetic clue ten\",\"n\":true,\"y\":2023,\"f\":0,\"d\":0,\"t\":[]}"
        + "]";

    private static List<String> texts(List<ReferenceTools.ClueRow> rows) { List<String> out = new ArrayList<>(); for (ReferenceTools.ClueRow row : rows) out.add(row.text); return out; }

    private static void parsing() throws Exception {
        List<ReferenceTools.ClueRow> rows = ReferenceTools.parse(BODY);
        same(10, rows.size(), "Usable rows: malformed, blank and duplicate rows are skipped");
        ReferenceLookup.Result result = new ReferenceLookup.Result(READY, "ALABAMA", rows);
        same(8, result.nytCount(), "Rows the source marks NYT");
        same("Synthetic clue eight", rows.get(7).text, "Wording is trimmed");
        // The NYT filter and the order: most used first, then the later year, then the wording.
        same(Arrays.asList("Synthetic clue four", "Synthetic clue two", "Synthetic clue one", "synthetic clue five", "Synthetic clue six"), texts(result.top(true, ReferenceLookup.TOP)), "The five most used NYT-marked clues, in order");
        same(5, ReferenceLookup.TOP, "Up to five inline");
        for (ReferenceTools.ClueRow row : result.top(true, -1)) check(row.nyt, "The NYT filter lists only rows the source marks NYT");
        same(8, result.top(true, -1).size(), "The full NYT history");
        same(Arrays.asList("Synthetic clue three", "Synthetic clue four", "Synthetic clue two", "Synthetic clue one", "synthetic clue five", "Synthetic clue six", "Synthetic clue seven", "Synthetic clue nine", "Synthetic clue eight", "Synthetic clue ten"),
            texts(result.top(false, -1)), "The full history, every source, most used first");
        same(3, result.top(false, 3).size(), "A limit cuts the list");
        same(0, result.top(true, 0).size(), "A limit of zero lists nothing");
        ReferenceTools.ClueRow four = result.top(true, 1).get(0);
        check(four.year == 2005 && four.uses == 30 && four.nyt, "A row keeps its year, its use count and its mark");
        same(2023, result.latestYear(true), "The latest year among the NYT rows returned");
        same(2023, result.latestYear(false), "The latest year among all rows returned");
        ReferenceLookup.Result older = new ReferenceLookup.Result(READY, "X", ReferenceTools.parse("[{\"c\":\"A\",\"n\":true,\"y\":1999,\"f\":1},{\"c\":\"B\",\"n\":false,\"y\":2022,\"f\":1}]"));
        check(older.latestYear(true) == 1999 && older.latestYear(false) == 2022, "The year follows the filter");
        same(0, new ReferenceLookup.Result(READY, "X", null).latestYear(true), "No rows: no year");
        check(ReferenceLookup.top(null, true, 5).isEmpty(), "No rows: nothing ranked");
        same(0, ReferenceTools.parse("[]").size(), "An empty list is a valid response");
        for (final String wrong : new String[] { "{\"clues\":[]}", "", "<html>Sign in</html>", "null", "42" }) {
            boolean thrown = false; try { ReferenceTools.parse(wrong); } catch (Exception expected) { thrown = true; }
            check(thrown, "Not a list of rows: " + wrong);
        }
        // A very common answer: only the most used rows are kept.
        StringBuilder big = new StringBuilder("[");
        for (int i = 0; i < ReferenceTools.MAX_ROWS + 3; i++) big.append(i > 0 ? "," : "").append("{\"c\":\"Synthetic ").append(i).append("\",\"n\":").append(i % 2 == 0).append(",\"y\":2000,\"f\":").append(i).append("}");
        List<ReferenceTools.ClueRow> cut = ReferenceTools.parse(big.append("]").toString());
        same(ReferenceTools.MAX_ROWS, cut.size(), "A response over the row bound keeps its most used rows");
        check(cut.get(0).uses == ReferenceTools.MAX_ROWS + 2 && cut.get(cut.size() - 1).uses == 3, "The least used rows are the ones dropped");
    }

    /** The few words the views show: concise, with source and year, and no claim about the archive or originality. */
    private static void words() throws Exception {
        List<ReferenceTools.ClueRow> rows = ReferenceTools.parse(BODY);
        ReferenceLookup.Result ready = new ReferenceLookup.Result(READY, "ALABAMA", rows);
        ReferenceLookup.Result loading = new ReferenceLookup.Result(LOADING, "ALABAMA", null), unavailable = new ReferenceLookup.Result(UNAVAILABLE, "ALABAMA", null);
        ReferenceLookup.Result none = new ReferenceLookup.Result(READY, "ALABAMA", new ArrayList<ReferenceTools.ClueRow>());
        ReferenceLookup.Result noNyt = new ReferenceLookup.Result(READY, "ALABAMA", rows("x", 0, 3)), oneNyt = new ReferenceLookup.Result(READY, "ALABAMA", rows("x", 1, 0));
        ReferenceLookup.Result off = new ReferenceLookup.Result(OFF, "ALABAMA", null), incomplete = new ReferenceLookup.Result(INCOMPLETE, "AL BAMA", null);
        same("Looking up…", ReferenceText.headline(loading, true), "Loading");
        same("Clue history unavailable", ReferenceText.headline(unavailable, true), "Unavailable");
        same("No results · Crosshare", ReferenceText.headline(none, true), "No results");
        same("No results · Crosshare", ReferenceText.headline(none, false), "No results, every source");
        same("No NYT results · 3 other · Crosshare", ReferenceText.headline(noNyt, true), "No NYT results");
        same("8 NYT clues · latest 2023 · Crosshare", ReferenceText.headline(ready, true), "NYT results with source and year");
        same("1 NYT clue · latest 2000 · Crosshare", ReferenceText.headline(oneNyt, true), "One NYT result");
        same("10 clues · 8 NYT · latest 2023 · Crosshare", ReferenceText.headline(ready, false), "Every source");
        same("", ReferenceText.headline(off, true), "Off shows nothing");
        same("", ReferenceText.headline(incomplete, true), "An incomplete answer shows nothing");
        same("", ReferenceText.headline(null, true), "No lookup shows nothing");

        same("All 8 ▾", ReferenceText.more(ready), "More NYT rows than the five shown: the full NYT history on demand");
        same("All 3 ▾", ReferenceText.more(noNyt), "No NYT rows: the other sources on demand");
        same(null, ReferenceText.more(oneNyt), "Everything returned is already shown");
        same("All 6 ▾", ReferenceText.more(new ReferenceLookup.Result(READY, "X", rows("x", 2, 4))), "Few NYT rows: every source on demand");
        same(null, ReferenceText.more(none), "Nothing returned: nothing more");
        same(null, ReferenceText.more(loading), "Loading: nothing more");

        ReferenceTools.ClueRow four = ready.top(true, 1).get(0), three = ready.top(false, 1).get(0);
        same("2005 · ×30", ReferenceText.meta(four, false, 0), "Year and use count beside an NYT row");
        same("NYT · 2005 · ×30", ReferenceText.meta(four, true, 0), "With the source's mark where both kinds are listed");
        same("Other · 2022 · ×40", ReferenceText.meta(three, true, 0), "A row the source does not mark NYT");
        same("SAME · 2005 · ×30", ReferenceText.meta(four, false, 2), "Same wording as the draft");
        same("SIMILAR · NYT · 2005 · ×30", ReferenceText.meta(four, true, 1), "Similar wording to the draft");
        same("Marked NYT, last seen 2005, 30 uses", ReferenceText.spoken(four, 0), "The same facts for a screen reader");
        same("Same wording as your draft. Other source, last seen 2022, 40 uses", ReferenceText.spoken(three, 2), "Spoken with the comparison");
        same("Marked NYT, last seen 2000, 1 use", ReferenceText.spoken(oneNyt.rows.get(0), 0), "One use");

        same("Same wording: 1", ReferenceText.wording(1, 0, true, false, true), "Same wording");
        same("Same wording: 1 · Similar wording: 2", ReferenceText.wording(1, 2, true, true, true), "Same and similar wording");
        same("Similar wording: 2", ReferenceText.wording(0, 2, true, false, true), "Similar wording");
        same("No matching wording in these results.", ReferenceText.wording(0, 0, true, true, true), "Nothing alike, in the full list, with a draft");
        same("", ReferenceText.wording(0, 0, true, false, true), "The short list says nothing when nothing matches");
        same("", ReferenceText.wording(0, 0, false, true, true), "No draft: nothing to compare");
        same("", ReferenceText.wording(0, 0, true, true, false), "No rows listed: nothing to compare");

        same("12A · NYT 8: Synthetic clue four (2005 ×30) · Synthetic clue two (2021 ×12) · Synthetic clue one (2019 ×12)", ReferenceText.line("12A", ready), "The All clues reference line: three most used NYT clues");
        same("12A · looking up…", ReferenceText.line("12A", loading), "The line while loading");
        same("12A · clue history unavailable · tap to retry", ReferenceText.line("12A", unavailable), "The line when unavailable");
        same("12A · answer incomplete", ReferenceText.line("12A", incomplete), "The line for an incomplete answer");
        same("12A · no results", ReferenceText.line("12A", none), "The line with no results");
        same("12A · no NYT results · 3 other", ReferenceText.line("12A", noNyt), "The line with no NYT results");
        same("", ReferenceText.line("12A", off), "The line when off");
        same("", ReferenceText.line("12A", null), "The line with no lookup");

        // A response cut to its most used rows says so with a plus.
        List<ReferenceTools.ClueRow> many = new ArrayList<>();
        for (int i = 0; i < ReferenceTools.MAX_ROWS; i++) many.add(new ReferenceTools.ClueRow("Synthetic " + i, i < 40, 2001, i));
        ReferenceLookup.Result cut = new ReferenceLookup.Result(READY, "ERA", many);
        same("40+ NYT clues · latest 2001 · Crosshare", ReferenceText.headline(cut, true), "A cut response counts with a plus");
        same("5000+ clues · 40+ NYT · latest 2001 · Crosshare", ReferenceText.headline(cut, false), "A cut response, every source");
        same("All 40+ ▾", ReferenceText.more(cut), "A cut response, more");

        // No state claims the archive is complete or that a clue is new, and nothing here is a paragraph.
        List<String> all = new ArrayList<>();
        for (ReferenceLookup.Result r : new ReferenceLookup.Result[] { ready, loading, unavailable, none, noNyt, oneNyt, cut }) {
            all.add(ReferenceText.headline(r, true)); all.add(ReferenceText.headline(r, false)); all.add(ReferenceText.line("1D", r));
        }
        all.add(ReferenceText.wording(0, 0, true, true, true));
        for (String text : all) {
            String lower = text.toLowerCase(java.util.Locale.ROOT);
            for (String claim : new String[] { "original", "unique", "never", "new clue", "not been used", "unused", "every nyt", "complete history", "all nyt clues ever" }) check(!lower.contains(claim), "No claim of originality or completeness in: " + text);
            check(text.indexOf('\u2014') < 0, "No em dash in: " + text);
            if (!text.startsWith("1D · NYT")) check(text.length() <= 60, "A state is a few words, not a paragraph: " + text);
        }
        // The one disclosure, shown at the moment of opting in: what is sent, where, and what is not.
        for (String key : new String[] { ReferenceTools.AUTO, ReferenceTools.LIST }) {
            String text = ReferenceTools.disclosure(key);
            check(text.contains("crosshare.org") && text.contains("answer") && text.contains("HTTPS") && text.contains("Draft clues and the grid are not sent"), "The disclosure says what is sent, where, and what is not: " + key);
            check(text.length() <= 220 && text.indexOf('\u2014') < 0 && !ReferenceTools.disclosureTitle(key).isEmpty(), "The disclosure is concise: " + key);
        }
        check(ReferenceTools.disclosure(ReferenceTools.LIST).contains("row you select") && ReferenceTools.disclosure(ReferenceTools.AUTO).contains("Each complete answer you open"), "Each setting discloses its own scope");
    }

    /** Stands in for the platform's connection: records what the app set on it and serves a canned response. */
    static final class FakeConnection extends HttpURLConnection {
        final int status; final byte[] body; final String retryAfter; final IOException error; final boolean breakBody;
        int disconnects; boolean streamOpened;
        FakeConnection(URL url, int status, byte[] body, String retryAfter, IOException error, boolean breakBody) {
            super(url); this.status = status; this.body = body; this.retryAfter = retryAfter; this.error = error; this.breakBody = breakBody;
        }
        @Override public void disconnect() { disconnects++; }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() throws IOException { if (error != null) throw error; }
        @Override public int getResponseCode() throws IOException { if (error != null) throw error; return status; }
        @Override public String getHeaderField(String name) { return "Retry-After".equalsIgnoreCase(name) ? retryAfter : null; }
        @Override public InputStream getInputStream() throws IOException {
            streamOpened = true;
            if (breakBody) return new InputStream() { @Override public int read() throws IOException { throw new IOException("connection reset"); } };
            return new ByteArrayInputStream(body == null ? new byte[0] : body);
        }
    }

    /** Hands out fake connections and records every address the app opened. */
    static final class FakeOpener implements ReferenceTools.Opener {
        final List<String> opened = new ArrayList<>(); final List<FakeConnection> connections = new ArrayList<>();
        int status = 200; byte[] body = BODY.getBytes(StandardCharsets.UTF_8); String retryAfter; IOException error, openError; boolean breakBody;
        @Override public HttpURLConnection open(URL url) throws IOException {
            opened.add(url.toExternalForm());
            if (openError != null) throw openError;
            FakeConnection connection = new FakeConnection(url, status, body, retryAfter, error, breakBody); connections.add(connection); return connection;
        }
        FakeConnection last() { return connections.get(connections.size() - 1); }
    }

    /** The request as the platform would send it: a GET of the address, two fixed headers, nothing else. */
    private static void connection() throws Exception {
        FakeOpener opener = new FakeOpener(); AtomicReference<HttpURLConnection> open = new AtomicReference<>();
        ReferenceTools.Outcome outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, open);
        check(outcome.rows != null && outcome.rows.size() == 10 && outcome.status == 200, "A good response is parsed");
        same(Arrays.asList("https://crosshare.org/api/clues/ALABAMA"), opener.opened, "Exactly one address is opened: the answer's");
        FakeConnection c = opener.last(); URL url = c.getURL();
        check("https".equals(url.getProtocol()) && "crosshare.org".equals(url.getHost()) && url.getPort() == -1, "HTTPS to the service, default port");
        check(url.getQuery() == null && url.getRef() == null && url.getUserInfo() == null && "/api/clues/ALABAMA".equals(url.getPath()), "No query, fragment or user info: the path ends in the answer");
        same("GET", c.getRequestMethod(), "A GET");
        check(!c.getDoOutput(), "No request body");
        check(!c.getInstanceFollowRedirects(), "Redirects are not followed");
        check(c.getConnectTimeout() == 10000 && c.getReadTimeout() == 15000, "Bounded connect and read times");
        Map<String, List<String>> headers = c.getRequestProperties();
        same(new TreeSet<>(Arrays.asList("Accept", "User-Agent")), new TreeSet<>(headers.keySet()), "Exactly two headers are set by the app");
        same(Arrays.asList("application/json"), headers.get("Accept"), "Accept");
        same(Arrays.asList("CrosswordStudio/1.1 (single-answer clue reference)"), headers.get("User-Agent"), "A fixed User-Agent that names only the app");
        same(ReferenceTools.USER_AGENT, headers.get("User-Agent").get(0), "The User-Agent is a constant");
        check(c.disconnects == 1 && open.get() == null, "The connection is closed and released");

        opener = new FakeOpener(); opener.status = 404;
        outcome = ReferenceTools.attempt(BASE + "QWERTYISH", opener, null);
        check(outcome.rows == null && outcome.status == 404 && outcome.retryAfterMs == 0 && !opener.last().streamOpened && opener.last().disconnects == 1, "Not found: a failure with its status, body not read");
        opener = new FakeOpener(); opener.status = 429; opener.retryAfter = "120";
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 429 && outcome.retryAfterMs == 120000, "Too many requests: the service's wait is passed on");
        opener = new FakeOpener(); opener.status = 301;
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 301 && opener.opened.size() == 1, "A redirect is a failure; no second address is opened");
        opener = new FakeOpener(); opener.error = new UnknownHostException("crosshare.org");
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 0 && opener.last().disconnects == 1, "Offline: a failure without a status");
        opener = new FakeOpener(); opener.openError = new IOException("no network");
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 0, "No connection at all: a failure without a status");
        opener = new FakeOpener(); opener.breakBody = true;
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 0, "A response that breaks off is a network failure");
        opener = new FakeOpener(); opener.body = "<html>Sign in to the network</html>".getBytes(StandardCharsets.UTF_8);
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 200, "A page that is not the list (a sign-in page) is unusable, not a result");
        // A list that would parse, one byte over the bound and then exactly at it: only the bound tells them apart.
        opener = new FakeOpener(); opener.body = new byte[2000001]; Arrays.fill(opener.body, (byte) ' '); opener.body[0] = '['; opener.body[opener.body.length - 1] = ']';
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows == null && outcome.status == 200 && opener.last().disconnects == 1, "A response over two million bytes is refused");
        opener = new FakeOpener(); opener.body = new byte[2000000]; Arrays.fill(opener.body, (byte) ' '); opener.body[0] = '['; opener.body[opener.body.length - 1] = ']';
        outcome = ReferenceTools.attempt(BASE + "ALABAMA", opener, null);
        check(outcome.rows != null && outcome.rows.isEmpty(), "A response of exactly two million bytes is read");
        opener = new FakeOpener(); opener.body = "[]".getBytes(StandardCharsets.UTF_8);
        outcome = ReferenceTools.attempt(BASE + "QWERTYISH", opener, null);
        check(outcome.rows != null && outcome.rows.isEmpty(), "An empty list is a result");

        // Anything but one answer's address is refused before a connection is opened.
        opener = new FakeOpener();
        for (String bad : new String[] { BASE + "ALABAMA?clue=My+draft+clue", BASE + "ALA BAMA", BASE, "https://example.test/api/clues/ALABAMA", "http://crosshare.org/api/clues/ALABAMA", BASE + "ALABAMA/../x", null }) {
            outcome = ReferenceTools.attempt(bad, opener, null);
            check(outcome.rows == null, "Refused: " + bad);
        }
        check(opener.opened.isEmpty(), "A refused address opens nothing");
    }

    /** From a view's request down to the connection: the answer is the only thing that travels. */
    private static void endToEnd() {
        final FakeOpener opener = new FakeOpener(); final Clock clock = new Clock(); final Set<String> on = new HashSet<>();
        ReferenceLookup lookup = new ReferenceLookup(clock, new ReferenceLookup.Transport() {
            @Override public ReferenceLookup.Cancelable fetch(String url, ReferenceLookup.Receiver receiver) {
                ReferenceTools.Outcome outcome = ReferenceTools.attempt(url, opener, null);
                if (outcome.rows != null) receiver.rows(outcome.rows); else receiver.failed(outcome.status, outcome.retryAfterMs);
                return new ReferenceLookup.Cancelable() { @Override public void cancel() { } };
            }
        }, new ReferenceLookup.Gate() { @Override public boolean allowed(String channel) { return on.contains(channel); } });
        Ear ear = new Ear();
        // A puzzle with a private title, a draft clue and other answers: none of it can reach the request.
        Puzzle p = new Puzzle(15); p.title = "Private title"; Puzzle.Entry entry = p.entries().get(0);
        String word = "ALABAMAXYZQRSTU".substring(0, entry.cells.length);
        for (int i = 0; i < entry.cells.length; i++) p.setManualToken(entry.cells[i], word.substring(i, i + 1));
        p.setClue(entry, "My unpublished draft clue", p.displayedWord(entry));
        same(OFF, lookup.request(WORKSHOP, p.displayedWord(entry), true, ear).state, "Off by default: opening an answer sends nothing");
        clock.now += 60000; lookup.pump();
        check(opener.opened.isEmpty(), "Nothing was opened while opted out");
        on.add(WORKSHOP);
        same(LOADING, lookup.request(WORKSHOP, p.displayedWord(entry), true, ear).state, "Opted in: the complete answer is looked up");
        clock.now += ReferenceLookup.DEBOUNCE_MS; lookup.pump();
        same(Arrays.asList(BASE + word), opener.opened, "The one address opened is the service's plus the answer");
        for (String sent : opener.opened) check(!sent.contains("draft") && !sent.contains("Private") && !sent.contains("clue=") && sent.length() == BASE.length() + word.length(), "No clue text, title or anything else in the address");
        check(opener.last().getRequestProperties().size() == 2 && !opener.last().getDoOutput(), "Two fixed headers and no body");
        check(ear.heard.size() == 1 && ear.last().state == READY && ear.last().top(true, 5).size() == 5, "Up to five most used NYT clues reach the view");
        // An incomplete answer in the same puzzle sends nothing.
        Puzzle.Entry second = p.entries().get(1);
        same(INCOMPLETE, lookup.request(WORKSHOP, p.displayedWord(second), true, ear).state, "An incomplete answer is not looked up");
        clock.now += 60000; lookup.pump();
        same(1, opener.opened.size(), "Still one request");
    }

    /** Random use, checked after every step: the limit, the addresses, the cache bound, and no stale or unwanted report. */
    private static void randomized() {
        final String[] pool = { "ALABAMA", "ALASKA", "ARIZONA", "ARKANSAS", "COLORADO", "DELAWARE", "FLORIDA", "GEORGIA", "HAWAII", "IDAHO", "ILLINOIS", "INDIANA", "IOWA", "KANSAS" };
        final String[] channels = { WORKSHOP, ROWS, WINDOW };
        for (int run = 1; run <= 40; run++) {
            final int seed = run; final Random random = new Random(seed);
            final Bench b = new Bench(5, 60);
            final Map<String, String> wants = new HashMap<>(); final Map<String, Boolean> automatic = new HashMap<>();
            final int[] heard = { 0 };
            final Map<String, ReferenceLookup.Listener> ears = new HashMap<>();
            for (final String channel : channels) ears.put(channel, new ReferenceLookup.Listener() {
                @Override public void update(ReferenceLookup.Result result) {
                    heard[0]++;
                    if (!result.answer.equals(wants.get(channel))) throw new AssertionError("Seed " + seed + ": " + channel + " heard " + result.answer + " while on " + wants.get(channel));
                    if (Boolean.TRUE.equals(automatic.get(channel)) && !b.on.contains(channel)) throw new AssertionError(channel + " heard an automatic result while opted out");
                    if (result.state != READY && result.state != UNAVAILABLE) throw new AssertionError("Only outcomes are reported, not " + result.state);
                    wants.remove(channel);
                }
            });
            int sentWhileAllowed = 0;
            for (int step = 0; step < 400; step++) {
                int action = random.nextInt(100);
                String channel = channels[random.nextInt(channels.length)];
                if (action < 45) {
                    String answer = random.nextInt(12) == 0 ? "IN COMPLETE" : pool[random.nextInt(pool.length)];
                    boolean auto = !channel.equals(WINDOW) && random.nextInt(5) > 0;
                    wants.put(channel, answer); automatic.put(channel, auto);
                    ReferenceLookup.Result result = b.lookup.request(channel, answer, auto, ears.get(channel));
                    if (result.state != LOADING) wants.remove(channel);
                    // (Asking also sends what other views had waiting, so the count of addresses is checked at the end, not here.)
                    if (auto && !b.on.contains(channel)) check(result.state == OFF || result.state == INCOMPLETE, "Opted out: OFF");
                    if (!ReferenceLookup.valid(answer)) check(result.state == INCOMPLETE, "Incomplete");
                } else if (action < 65) b.advance(random.nextInt(20) == 0 ? 400000 : random.nextInt(600));
                else if (action < 85) {
                    List<Call> open = new ArrayList<>(); for (Call call : b.net.calls) if (!call.done) open.add(call);
                    if (!open.isEmpty()) {
                        Call call = open.get(random.nextInt(open.size())); String answer = call.url.substring(BASE.length());
                        int kind = random.nextInt(10);
                        if (kind < 7) b.net.answer(answer, rows(answer, random.nextInt(20), random.nextInt(20)));
                        else b.net.fail(answer, kind == 7 ? 0 : kind == 8 ? 500 : 429, kind == 9 ? 2000 : 0);
                    }
                } else if (action < 90) { wants.remove(channel); b.lookup.release(channel, ears.get(channel)); }
                else if (action < 95) { if (!channel.equals(WINDOW)) { b.on.remove(channel); wants.remove(channel); b.lookup.optOut(channel); } }
                else if (!channel.equals(WINDOW)) b.on.add(channel);

                check(b.net.open <= ReferenceLookup.MAX_IN_FLIGHT && b.net.maxOpen <= ReferenceLookup.MAX_IN_FLIGHT, "Seed " + seed + " step " + step + ": never more than two requests at a time");
                same(b.net.open, b.lookup.inFlight(), "Seed " + seed + " step " + step + ": the lookup's count matches the transport's");
                check(b.lookup.cachedAnswers() <= 5, "Seed " + seed + ": the cache stays within its answer bound");
                check(b.lookup.cachedRows() <= 60 || b.lookup.cachedAnswers() == 1, "Seed " + seed + ": the cache stays within its row bound");
            }
            Set<String> allowed = new HashSet<>(); for (String answer : pool) allowed.add(BASE + answer);
            for (String url : b.net.urls) check(allowed.contains(url), "Seed " + seed + ": every address is the service's plus one complete answer: " + url);
            sentWhileAllowed += b.net.urls.size();
            check(sentWhileAllowed > 0 && heard[0] > 0, "Seed " + seed + ": the run exercised requests and reports");
            // With both settings off and only automatic lookups, nothing more is sent however long it runs.
            b.on.clear(); b.lookup.optOut(WORKSHOP); b.lookup.optOut(ROWS);
            for (Call call : new ArrayList<>(b.net.calls)) if (!call.done) b.net.fail(call.url.substring(BASE.length()), 0, 0);
            int before = b.net.urls.size();
            for (int step = 0; step < 100; step++) { b.lookup.request(channels[random.nextInt(2)], pool[random.nextInt(pool.length)], true, null); b.advance(random.nextInt(900)); }
            same(before, b.net.urls.size(), "Seed " + seed + ": opted out, nothing is sent");
        }
    }
}
