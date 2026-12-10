// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.runner.lifecycle;

import java.util.concurrent.atomic.AtomicReference;

public final class ActivityLifecycleMonitorRegistry {
    private static final AtomicReference<ActivityLifecycleMonitor> MONITOR = new AtomicReference<>();

    private ActivityLifecycleMonitorRegistry() { }

    public static ActivityLifecycleMonitor getInstance() {
        ActivityLifecycleMonitor instance = MONITOR.get();
        if (instance == null) throw new IllegalStateException("No lifecycle monitor registered! Are you running under an Instrumentation which registers lifecycle monitors?");
        return instance;
    }

    public static void registerInstance(ActivityLifecycleMonitor monitor) { MONITOR.set(monitor); }
}
