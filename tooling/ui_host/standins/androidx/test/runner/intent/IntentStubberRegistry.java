// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.runner.intent;

import java.util.concurrent.atomic.AtomicReference;

public final class IntentStubberRegistry {
    private static final AtomicReference<IntentStubber> STUBBER = new AtomicReference<>();

    private IntentStubberRegistry() { }

    public static void load(IntentStubber stubber) {
        if (stubber == null) throw new NullPointerException("IntentStubber cannot be null!");
        if (!STUBBER.compareAndSet(null, stubber)) throw new IllegalStateException("An intent stubber is already registered; only one is allowed.");
    }

    public static boolean isLoaded() { return STUBBER.get() != null; }

    public static IntentStubber getInstance() {
        IntentStubber instance = STUBBER.get();
        if (instance == null) throw new IllegalStateException("No intent stubber has been loaded.");
        return instance;
    }

    public static synchronized void reset() { STUBBER.set(null); }
}
