// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.runner.lifecycle;

import java.util.concurrent.atomic.AtomicReference;

public final class ApplicationLifecycleMonitorRegistry {
    private static final AtomicReference<ApplicationLifecycleMonitor> MONITOR = new AtomicReference<>();

    private ApplicationLifecycleMonitorRegistry() { }

    public static ApplicationLifecycleMonitor getInstance() {
        ApplicationLifecycleMonitor instance = MONITOR.get();
        if (instance == null) throw new IllegalStateException("No lifecycle monitor registered! Are you running under an Instrumentation which registers lifecycle monitors?");
        return instance;
    }

    public static void registerInstance(ApplicationLifecycleMonitor monitor) { MONITOR.set(monitor); }
}
