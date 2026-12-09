// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.runner.intent;

import java.util.concurrent.atomic.AtomicReference;

public final class IntentMonitorRegistry {
    private static final AtomicReference<IntentMonitor> MONITOR = new AtomicReference<>();

    private IntentMonitorRegistry() { }

    public static IntentMonitor getInstance() {
        IntentMonitor instance = MONITOR.get();
        if (instance == null) throw new IllegalStateException("No intent monitor registered! Are you running under an Instrumentation which registers intent monitors?");
        return instance;
    }

    public static void registerInstance(IntentMonitor monitor) { MONITOR.set(monitor); }
}
