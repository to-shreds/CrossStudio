package com.jon.crosswordstudio;

import java.util.HashSet;
import java.util.Set;

/** Drives a single user-requested preview. Only the shared single-answer transport sees answers. */
final class AutoclueRetrieval {
    static final long REQUEST_INTERVAL_MS = 1200;
    private static int sequence;
    private final String channel = "autoclue-" + (++sequence);
    private final Autoclue.Draft draft;
    private final ReferenceLookup lookup;
    private final boolean fetchMissing;
    private final Set<String> failed = new HashSet<>();
    private final ReferenceLookup.Clock clock;
    private String waiting;
    private ReferenceLookup.Result received;
    private long nextRequest;
    boolean sourceStopped;

    AutoclueRetrieval(Autoclue.Draft draft, ReferenceLookup lookup, ReferenceLookup.Clock clock) {
        this.draft = draft;
        this.lookup = lookup;
        this.fetchMissing = draft.single || lookup.permitsPuzzleRequests;
        this.clock = clock;
    }

    void cancel() {
        draft.cancel();
        waiting = null;
        received = null;
        lookup.optOut(channel);
    }

    /** Return the delay to the next progress tick, or -1 once the preview is ready. */
    long advance() {
        while (!draft.cancelled && draft.index < draft.entries.size()) {
            String answer = draft.nextAnswer();
            if (answer == null || draft.seen.containsKey(answer)) {
                if (failed.contains(answer)) draft.sourceFailures++;
                draft.step(a -> null);
                continue;
            }
            ReferenceLookup.Result result = received != null ? received : lookup.cached(answer);
            if (result == null && fetchMissing && !sourceStopped) {
                if (waiting != null) return 100;
                if (lookup.pacedPausedFor() > 0) sourceStopped = true;
                else {
                    long now = clock.now();
                    if (nextRequest > now) return Math.min(250, nextRequest - now);
                    nextRequest = now + REQUEST_INTERVAL_MS;
                    waiting = answer;
                    result = lookup.requestPaced(channel, answer, response -> {
                        if (response.answer.equals(waiting) && !draft.cancelled) received = response;
                    });
                    if (result.state == ReferenceLookup.State.LOADING) return 100;
                }
            }
            if (sourceStopped && result == null || result != null && result.state == ReferenceLookup.State.UNAVAILABLE) {
                failed.add(answer);
                draft.sourceFailures++;
                // A failed connection or a service refusal ends this run. Cached answers still work.
                sourceStopped = true;
            }
            final ReferenceLookup.Result resolved = result;
            draft.step(a -> resolved == null || resolved.state != ReferenceLookup.State.READY ? null : resolved.rows);
            waiting = null;
            received = null;
        }
        return -1;
    }
}
