package com.jon.crosswordstudio;

import java.util.HashSet;
import java.util.Set;

/** Drives a single user-requested preview. Only the shared single-answer transport sees answers. */
final class AutoclueRetrieval {
    private static int sequence;
    private final String channel = "autoclue-" + (++sequence);
    private final Autoclue.Draft draft;
    private final ReferenceLookup lookup;
    private final boolean fetchMissing;
    private final Set<String> failed = new HashSet<>();
    private String waiting;
    private ReferenceLookup.Result received;
    boolean sourceStopped;

    AutoclueRetrieval(Autoclue.Draft draft, ReferenceLookup lookup) {
        this.draft = draft;
        this.lookup = lookup;
        this.fetchMissing = draft.single || lookup.permitsPuzzleRequests;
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
                    long delay = lookup.previewDelay(answer);
                    if (delay > 0) return Math.min(250, delay);
                    waiting = answer;
                    result = lookup.requestPaced(channel, answer, response -> {
                        if (response.answer.equals(waiting) && !draft.cancelled) received = response;
                    });
                    if (result.state == ReferenceLookup.State.LOADING) return 100;
                }
            }
            if (result != null && result.state == ReferenceLookup.State.UNAVAILABLE) {
                failed.add(answer);
                draft.sourceFailures++;
                // A failed connection or a service refusal ends this run. Cached answers still work.
                sourceStopped = true;
            }
            if (sourceStopped) draft.lookupPaused = true;
            final ReferenceLookup.Result resolved = result;
            draft.step(a -> resolved == null || resolved.state != ReferenceLookup.State.READY ? null : resolved.rows);
            waiting = null;
            received = null;
        }
        return -1;
    }
}
