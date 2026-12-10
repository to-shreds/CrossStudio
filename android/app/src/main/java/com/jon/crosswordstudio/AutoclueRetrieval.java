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
    private int retries;
    private boolean retryPending;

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
                if (retryPending && lookup.pacedPausedFor()>0 && lookup.pacedPausedFor()<=30000)
                    return Math.min(250,lookup.pacedPausedFor());
                if (lookup.pacedPausedFor() > 0) sourceStopped = true;
                else {
                    long delay = lookup.previewDelay(answer);
                    if (delay > 0) return Math.min(250, delay);
                    waiting = answer; retryPending=false;
                    result = lookup.requestPaced(channel, answer, response -> {
                        if (response.answer.equals(waiting) && !draft.cancelled) received = response;
                    });
                    if (result.state == ReferenceLookup.State.LOADING) return 100;
                    if (received!=null) result=received;
                }
            }
            if (result != null && result.state == ReferenceLookup.State.UNAVAILABLE) {
                // Retry an interrupted connection or temporary source outage after its shared backoff.
                // A refusal or a long Retry-After ends new requests but still allows cached selections.
                if ((result.status==0 || result.status==503) && retries<2 && lookup.pacedPausedFor()<=30000) {
                    retries++; retryPending=true; waiting=null; received=null;
                    return Math.max(100,Math.min(250,lookup.pacedPausedFor()));
                }
                failed.add(answer);
                draft.sourceFailures++;
                // A failed connection or a service refusal ends this run. Cached answers still work.
                sourceStopped = true;
            }
            if (sourceStopped) draft.lookupPaused = true;
            final ReferenceLookup.Result resolved = result;
            draft.step(a -> resolved == null || resolved.state != ReferenceLookup.State.READY ? null : resolved.rows);
            waiting = null;
            received = null; retries=0; retryPending=false;
        }
        return -1;
    }
}
