package com.jon.crosswordstudio;

import java.util.*;

/** One deliberate Autoclue run. Transport receives individual answers only.
 * Batches finish before new requests start; selection order remains the grid's order.
 * All state and transport callbacks are confined to the lookup's owner (main) thread. */
final class AutoclueRetrieval {
    private static final long MAX_WAIT_MS=30000, SLOWED_BATCH_MS=700;
    private static final long[] RETRY_MS={1000,3000};
    private static int sequence;
    private final String channel="autoclue-"+(++sequence)+"-";
    private final Autoclue.Draft draft;
    private final ReferenceLookup lookup;
    private final boolean fetchMissing;
    private final LinkedHashSet<String> pending=new LinkedHashSet<>();
    private final Set<String> attempted=new HashSet<>(), failed=new HashSet<>();
    private final Map<String,List<ReferenceTools.ClueRow>> histories=new HashMap<>();
    private final List<String> batch=new ArrayList<>();
    private final Map<String,ReferenceLookup.Result> responses=new HashMap<>();
    private boolean initialized, slowed;
    boolean sourceStopped;
    private int concurrency, retries;
    private long notBefore;

    AutoclueRetrieval(Autoclue.Draft draft,ReferenceLookup lookup) {
        this.draft=draft; this.lookup=lookup;
        fetchMissing=draft.single||lookup.permitsPuzzleRequests;
        concurrency=draft.single?1:ReferenceLookup.MAX_BATCH_IN_FLIGHT;
    }

    void cancel() {
        draft.cancel();
        for(String answer:new ArrayList<>(batch)) lookup.optOut(channel+answer);
        batch.clear(); responses.clear(); pending.clear(); histories.clear();
    }

    private void stop() {
        sourceStopped=true; draft.lookupPaused=true;
        for(String answer:attempted) if(!histories.containsKey(answer)) failed.add(answer);
        pending.clear();
    }

    private void drain() {
        while(!draft.cancelled && draft.index<draft.entries.size()) {
            String answer=draft.nextAnswer();
            if(answer!=null && !histories.containsKey(answer) && !draft.seen.containsKey(answer)
                    && fetchMissing && !sourceStopped) return;
            if(answer!=null && failed.contains(answer)) draft.sourceFailures++;
            draft.step(histories::get);
        }
    }

    private static boolean denied(ReferenceLookup.Result result) {
        return result.status==400||result.status==401||result.status==403||result.status==404;
    }

    private void finishBatch() {
        List<String> misses=new ArrayList<>();
        long requestedWait=0;
        boolean forbidden=false;
        for(String answer:batch) {
            ReferenceLookup.Result result=responses.get(answer);
            if(result.state==ReferenceLookup.State.READY) histories.put(answer,result.rows);
            else {
                misses.add(answer);
                requestedWait=Math.max(requestedWait,result.retryAfterMs);
                forbidden|=denied(result);
            }
        }
        batch.clear(); responses.clear();
        if(misses.isEmpty()) {
            if(slowed) notBefore=lookup.now()+SLOWED_BATCH_MS;
            return;
        }
        concurrency=Math.max(1,concurrency/2); slowed=true;
        requestedWait=Math.max(requestedWait,lookup.providerPausedFor());
        if(forbidden || requestedWait>MAX_WAIT_MS || retries>=RETRY_MS.length) {
            stop(); return;
        }
        // Failed answers go first, then previously unattempted answers; successful rows stay local.
        List<String> rest=new ArrayList<>(pending);
        pending.clear(); pending.addAll(misses); pending.addAll(rest);
        notBefore=lookup.now()+Math.max(RETRY_MS[retries++],requestedWait);
    }

    /** Return milliseconds until the next UI tick, or -1 once all selections are ready. */
    long advance() {
        if(draft.cancelled) return -1;
        if(!initialized) {
            initialized=true;
            // Copy hits before later requests can evict them from the shared bounded cache.
            for(String answer:draft.neededAnswers()) {
                ReferenceLookup.Result hit=lookup.cached(answer);
                if(hit!=null) histories.put(answer,hit.rows);
                else if(fetchMissing) pending.add(answer);
            }
            if(!pending.isEmpty()) {
                long hold=lookup.pacedPausedFor();
                if(hold>MAX_WAIT_MS) stop();
                else notBefore=lookup.now()+hold;
            }
        }
        if(!batch.isEmpty()) {
            if(responses.size()<batch.size()) return 100;
            finishBatch();
        }
        drain();
        if(draft.index>=draft.entries.size()||draft.cancelled) return -1;
        if(sourceStopped||!fetchMissing) return -1;
        long hold=lookup.providerPausedFor();
        if(hold>MAX_WAIT_MS) { stop(); drain(); return -1; }
        long delay=Math.max(hold,notBefore-lookup.now());
        if(delay>0) return Math.min(250,delay);
        int slots=Math.min(concurrency,ReferenceLookup.MAX_BATCH_IN_FLIGHT-lookup.inFlight());
        if(slots<=0) return 100;
        if(pending.isEmpty()) { stop(); drain(); return -1; }
        Iterator<String> next=pending.iterator();
        while(slots-->0 && next.hasNext()) {
            if(lookup.providerPausedFor()>0) break;
            String answer=next.next(); next.remove();
            ReferenceLookup.Result hit=lookup.cached(answer);
            if(hit!=null) { histories.put(answer,hit.rows); continue; }
            batch.add(answer); attempted.add(answer);
            ReferenceLookup.Result result=lookup.requestBatch(channel+answer,answer,response->{
                if(!draft.cancelled && batch.contains(answer)) responses.put(answer,response);
            });
            if(result.state!=ReferenceLookup.State.LOADING && !responses.containsKey(answer)) responses.put(answer,result);
            ReferenceLookup.Result immediate=responses.get(answer);
            if(immediate!=null && immediate.state!=ReferenceLookup.State.READY) break;
        }
        return 100;
    }
}
