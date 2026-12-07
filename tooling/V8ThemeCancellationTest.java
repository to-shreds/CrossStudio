import com.caoccao.javet.annotations.V8Function;
import com.caoccao.javet.exceptions.JavetTerminatedException;
import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;

/** Real native termination during themeStep, followed by ordinary rebus fill in the same V8 context. */
public final class V8ThemeCancellationTest {
    private static String read(String path) throws Exception { return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8); }
    private static String sha256(String path) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Paths.get(path))); StringBuilder value = new StringBuilder();
        for (byte b : hash) value.append(String.format("%02x", b & 255)); return value.toString();
    }
    public static final class ThemeCheckpoint {
        final CountDownLatch[] reached = {new CountDownLatch(1),new CountDownLatch(1)};
        final AtomicInteger phase = new AtomicInteger();
        @V8Function public void themeSearchCheckpoint() { reached[phase.get()].countDown(); }
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
        ThemeCheckpoint checkpoint = new ThemeCheckpoint(); AtomicReference<V8Runtime> activeRuntime = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>(); AtomicReference<String> evidence = new AtomicReference<>();
        AtomicLongArray terminationRequested = new AtomicLongArray(2), recoveryMillis = new AtomicLongArray(2);
        Thread worker = new Thread(() -> {
            try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
                activeRuntime.set(runtime); runtime.getGlobalObject().bind(checkpoint);
                runtime.getExecutor(read("engine/dist/crossword-engine.js")).executeVoid();
                runtime.getGlobalObject().set("dictionaryText", read("data/wordlist.txt"));
                runtime.getGlobalObject().set("bansText", read("data/default-exclusions.txt"));
                runtime.getGlobalObject().set("familiarTokensText", read("data/familiar-tokens.txt"));
                runtime.getGlobalObject().set("familiarExceptionsText", read("data/familiar-exceptions.txt"));
                runtime.getGlobalObject().set("largeText", read("fixtures/patterns/original-21-4.json"));
                runtime.getGlobalObject().set("rebus15Text", read("fixtures/phase2/rebus-15.json"));
                runtime.getGlobalObject().set("rebus21Text", read("fixtures/phase2/rebus-21.json"));
                runtime.getExecutor(
                    "var call=function(x){return JSON.parse(CrosswordEngine.command(JSON.stringify(x)));};" +
                    "var bans=bansText.split(/\\r?\\n/).map(x=>x.trim()).filter(x=>/^[A-Z]+$/.test(x));" +
                    "var loaded=call({op:'loadDictionary',text:dictionaryText,minScore:50,banned:bans,familiarTokens:familiarTokensText,familiarExceptions:familiarExceptionsText,familiarOnly:true});" +
                    "if(!loaded.ok)throw Error('Production dictionary load failed');" +
                    "var large=JSON.parse(largeText),fixtures=[JSON.parse(rebus15Text),JSON.parse(rebus21Text)],results=[];" +
                    "var realDateNow=Date.now,insideThemeStep=false,clockCalls=0,checkpointSent=false;" +
                    // Return the real clock unchanged; only expose a one-shot synchronization point.
                    "Date.now=function(){if(insideThemeStep&&!checkpointSent&&++clockCalls>=6){checkpointSent=true;themeSearchCheckpoint();}return realDateNow();};"
                ).executeVoid();
                for (int phase = 0; phase < 2; phase++) {
                    checkpoint.phase.set(phase); runtime.getGlobalObject().set("phaseIndex", phase);
                    runtime.getExecutor(
                        "var oldRevision=100+phaseIndex*2,newRevision=oldRevision+1;" +
                        "var themeState=call({op:'themeStart',revision:oldRevision,themeWords:[{answer:'ARTFORM'}],layouts:[large],acrossOnly:false,maxResults:8,maxAttempts:500,perAttemptMs:30000,maxTotalMs:120000,minScore:50,banned:bans,familiarOnly:true,seed:7});" +
                        "if(!themeState.ok||!themeState.searching)throw Error('Theme search did not start: '+JSON.stringify(themeState));" +
                        "clockCalls=0;checkpointSent=false;var completedThemeSteps=0;"
                    ).executeVoid();
                    boolean terminated = false;
                    try {
                        runtime.getExecutor(
                            "while(themeState.searching){insideThemeStep=true;themeState=call({op:'themeStep',revision:oldRevision,budgetMs:50});insideThemeStep=false;completedThemeSteps++;}" +
                            "throw Error('Theme search finished before native cancellation');"
                        ).executeVoid();
                    } catch (JavetTerminatedException expected) { terminated = true; }
                    if (!terminated) throw new AssertionError("Real theme search was not terminated");
                    runtime.getExecutor(
                        "if(!insideThemeStep||!checkpointSent||clockCalls<6)throw Error('Termination was not observed within a genuine themeStep');insideThemeStep=false;" +
                        "var fixture=fixtures[phaseIndex],cells=fixture.cells.slice(),manual=cells.findIndex((value,index)=>value===' '&&index!==fixture.rebusCell);" +
                        "if(manual<0)throw Error('No ordinary manual-cell fixture');cells[manual]=fixture.solution[manual];" +
                        "var fresh=call({op:'start',revision:newRevision,width:fixture.width,height:fixture.height,cells,minScore:50,banned:bans,familiarOnly:true,seed:11,warmSolution:fixture.solution});" +
                        "if(!fresh.ok||!fresh.solution||!fresh.validation||!fresh.validation.valid)throw Error('Ordinary recovery did not produce a verified witness: '+JSON.stringify(fresh));" +
                        "if(fresh.revision!==newRevision||fresh.mode==='theme')throw Error('Wrong recovered request');" +
                        "if(fresh.solution[fixture.rebusCell]!==fixture.rebusToken||fresh.solution[manual]!==cells[manual])throw Error('Fixed letter or rebus changed');" +
                        "if(cells.some((token,index)=>token!==' '&&token!=='.'&&token!==fresh.solution[index]))throw Error('Another fixed token changed');" +
                        "var staleTheme=call({op:'themeStep',revision:oldRevision,budgetMs:18}),staleSnapshot=call({op:'themeSnapshot',revision:oldRevision});" +
                        "if(staleTheme.ok!==false||staleSnapshot.ok!==false||staleTheme.revision!==newRevision||staleTheme.results||staleSnapshot.results)throw Error('Old theme plan revived');" +
                        "var staleFill=call({op:'step',revision:oldRevision,budgetMs:18}),after=call({op:'snapshot'});" +
                        "if(!staleFill.stale||staleFill.revision!==newRevision||after.revision!==newRevision||JSON.stringify(after.solution)!==JSON.stringify(fresh.solution))throw Error('Stale request changed ordinary completion');" +
                        "var independent=call({op:'validate',solution:fresh.solution});if(!independent.valid)throw Error('Recovered completion failed independent validation');" +
                        "results.push({size:fixture.width,themeRevision:oldRevision,newRevision,themeStepInterrupted:true,completedThemeStepsBeforeCancellation:completedThemeSteps,clockCallsAtCheckpoint:clockCalls,sameContextReused:true,manualPreserved:true,rebusPreserved:true,rebusToken:fixture.rebusToken,staleThemeRejected:true,staleFillRejected:true,validation:independent});"
                    ).executeVoid();
                    recoveryMillis.set(phase, (System.nanoTime() - terminationRequested.get(phase)) / 1000000);
                }
                runtime.getExecutor("Date.now=realDateNow;").executeVoid();
                evidence.set(runtime.getExecutor("JSON.stringify({passed:true,kind:'host-javet-native-not-android',familiarOnly:true,banned:bans.length,cases:results})").executeString());
                runtime.getGlobalObject().unbind(checkpoint);
                runtime.lowMemoryNotification();
            } catch (Throwable error) { failure.set(error); for (CountDownLatch latch : checkpoint.reached) latch.countDown(); }
        }, "Native theme cancellation integration");
        worker.setDaemon(true); worker.start();
        for (int phase = 0; phase < 2; phase++) {
            if (!checkpoint.reached[phase].await(30,TimeUnit.SECONDS)) throw new AssertionError("Theme search checkpoint did not occur");
            if (failure.get() != null) throw new AssertionError(failure.get());
            terminationRequested.set(phase,System.nanoTime()); activeRuntime.get().terminateExecution();
        }
        worker.join(10000);
        if (worker.isAlive()) throw new AssertionError("Worker did not recover after theme termination");
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println(evidence.get());
        System.out.println("{\"engineSha256\":\"" + sha256("engine/dist/crossword-engine.js") + "\",\"recovery15Ms\":" + recoveryMillis.get(0) + ",\"recovery21Ms\":" + recoveryMillis.get(1) + "}");
    }
}
