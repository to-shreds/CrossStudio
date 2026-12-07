import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Verifies hard cancellation and reuse of one native V8 context. */
public final class V8CancellationTest {
    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new java.io.File(".build-tools/javet-host").getAbsolutePath());
        CountDownLatch started = new CountDownLatch(1);
        AtomicReference<V8Runtime> current = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<String> evidence = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime()) {
                current.set(runtime);
                runtime.getExecutor("var beforeCancellation = 41;").executeVoid();
                started.countDown();
                boolean interrupted = false;
                String exceptionType = "";
                try {
                    runtime.getExecutor("while (true) { beforeCancellation = 41; }").executeVoid();
                } catch (Exception expected) {
                    interrupted = true;
                    exceptionType = expected.getClass().getSimpleName();
                }
                if (!interrupted) throw new AssertionError("Infinite search did not terminate");
                String result = runtime.getExecutor("JSON.stringify({answer:beforeCancellation + 1,reusable:true})").executeString();
                if (!result.equals("{\"answer\":42,\"reusable\":true}")) throw new AssertionError(result);
                evidence.set("{\"passed\":true,\"terminatedException\":\"" + exceptionType + "\",\"sameContextReused\":true}");
            } catch (Throwable error) {
                failure.set(error);
                started.countDown();
            }
        }, "V8 cancellation test");
        worker.start();
        if (!started.await(10, TimeUnit.SECONDS)) throw new AssertionError("Runtime did not start");
        if (failure.get() != null) throw new AssertionError(failure.get());
        Thread.sleep(100);
        long begin = System.nanoTime();
        current.get().terminateExecution();
        worker.join(10000);
        if (worker.isAlive()) throw new AssertionError("Worker did not recover after termination");
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println(evidence.get());
        System.out.println("Cancellation and subsequent context reuse completed in " + ((System.nanoTime() - begin) / 1000000) + " ms");
    }
}
