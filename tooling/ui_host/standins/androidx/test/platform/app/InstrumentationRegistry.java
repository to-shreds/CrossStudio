// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.platform.app;

import android.app.Instrumentation;
import android.os.Bundle;
import java.util.concurrent.atomic.AtomicReference;

public final class InstrumentationRegistry {
    private static final AtomicReference<Instrumentation> INSTRUMENTATION = new AtomicReference<>();
    private static final AtomicReference<Bundle> ARGUMENTS = new AtomicReference<>();

    private InstrumentationRegistry() { }

    public static Instrumentation getInstrumentation() {
        Instrumentation instance = INSTRUMENTATION.get();
        if (instance == null) throw new IllegalStateException("No instrumentation registered! Must run under a registering instrumentation.");
        return instance;
    }

    public static Bundle getArguments() {
        Bundle bundle = ARGUMENTS.get();
        if (bundle == null) throw new IllegalStateException("No instrumentation arguments registered! Are you running under an Instrumentation which registers arguments?");
        return new Bundle(bundle);
    }

    public static void registerInstance(Instrumentation instrumentation, Bundle arguments) {
        INSTRUMENTATION.set(instrumentation);
        ARGUMENTS.set(new Bundle(arguments));
    }
}
