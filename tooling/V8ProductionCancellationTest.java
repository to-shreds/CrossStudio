import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.exceptions.JavetTerminatedException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Interrupts the real production search, then verifies a newer request in the same context. */
public final class V8ProductionCancellationTest {
    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
        CountDownLatch searching = new CountDownLatch(1);
        AtomicReference<V8Runtime> current = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<String> evidence = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
                current.set(runtime);
                runtime.getExecutor(read("engine/dist/crossword-engine.js")).executeVoid();
                runtime.getGlobalObject().set("dictionaryText", read("data/wordlist.txt"));
                runtime.getGlobalObject().set("bansText", read("data/default-exclusions.txt"));
                runtime.getGlobalObject().set("familiarTokensText", read("data/familiar-tokens.txt"));
                runtime.getGlobalObject().set("familiarExceptionsText", read("data/familiar-exceptions.txt"));
                runtime.getGlobalObject().set("fixtureText", read("fixtures/benchmarks/open-15-2.json"));
                runtime.getGlobalObject().set("largeFixtureText", read("fixtures/patterns/original-21-4.json"));
                runtime.getExecutor(
                    "var call=function(x){return JSON.parse(CrosswordEngine.command(JSON.stringify(x)));};" +
                    "var bans=bansText.split(/\\r?\\n/).map(function(x){return x.trim();}).filter(function(x){return /^[A-Z]+$/.test(x);});" +
                    "var loaded=call({op:'loadDictionary',text:dictionaryText,minScore:50,banned:bans,familiarTokens:familiarTokensText,familiarExceptions:familiarExceptionsText,familiarOnly:true});if(!loaded.ok)throw Error('Dictionary load failed');" +
                    "var f=JSON.parse(fixtureText);var s=call({op:'start',revision:1,width:f.width,height:f.height,cells:f.cells,minScore:50,banned:bans,seed:1,familiarOnly:true});" +
                    "var limit=Date.now()+10000;while(!s.solution&&s.searching&&Date.now()<limit)s=call({op:'step',revision:1,budgetMs:20});" +
                    "if(!s.solution||!s.validation.valid)throw Error('Initial witness unavailable');var witness=s.solution;" +
                    "var large=JSON.parse(largeFixtureText);call({op:'start',revision:2,width:large.width,height:large.height,cells:large.cells,minScore:50,banned:bans,seed:2,familiarOnly:true});"
                ).executeVoid();
                searching.countDown();
                boolean interrupted = false;
                try {
                    runtime.getExecutor("while(true){call({op:'step',revision:2,budgetMs:50});}").executeVoid();
                } catch (JavetTerminatedException expected) {
                    interrupted = true;
                }
                if (!interrupted) throw new AssertionError("Production search did not terminate");
                String result = runtime.getExecutor(
                    "(function(){var cells=f.cells.slice();var fixed=cells.findIndex(function(x){return x!=='.';});cells[fixed]=witness[fixed];" +
                    "var next=call({op:'start',revision:3,width:f.width,height:f.height,cells:cells,minScore:50,banned:bans,seed:3,warmSolution:witness,familiarOnly:true});" +
                    "if(!next.solution||!next.validation.valid||next.solution[fixed]!==cells[fixed])throw Error('New request failed after interruption: '+JSON.stringify(next));" +
                    "var stale=call({op:'step',revision:2,budgetMs:20});if(!stale.stale||stale.revision!==3)throw Error('Canceled revision revived');" +
                    "return JSON.stringify({passed:true,productionSearchInterrupted:true,sameContextReused:true,newRevision:next.revision,manualPreserved:true,staleRejected:true,banned:bans.length,familiarOnly:true,validation:next.validation});})()"
                ).executeString();
                evidence.set(result);
            } catch (Throwable error) {
                failure.set(error);
                searching.countDown();
            }
        }, "Production V8 cancellation test");
        worker.start();
        if (!searching.await(30, TimeUnit.SECONDS)) throw new AssertionError("Production search did not start");
        if (failure.get() != null) throw new AssertionError(failure.get());
        Thread.sleep(30);
        long began = System.nanoTime();
        current.get().terminateExecution();
        worker.join(10000);
        if (worker.isAlive()) throw new AssertionError("Worker did not recover after termination");
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println(evidence.get());
        System.out.println("Termination and verified newer request completed in " + ((System.nanoTime() - began) / 1000000) + " ms");
    }
}
