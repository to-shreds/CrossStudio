// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.internal.runner.lifecycle;

import android.app.Activity;
import androidx.test.runner.lifecycle.ActivityLifecycleCallback;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitor;
import androidx.test.runner.lifecycle.Stage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Tracks the lifecycle stage of each live activity, as Robolectric's instrumentation reports it. */
public final class ActivityLifecycleMonitorImpl implements ActivityLifecycleMonitor {
    private final List<ActivityLifecycleCallback> callbacks = new CopyOnWriteArrayList<>();
    private final Map<Activity, Stage> stages = new IdentityHashMap<>();

    public ActivityLifecycleMonitorImpl() { }

    @Override public void addLifecycleCallback(ActivityLifecycleCallback callback) {
        if (callback == null) throw new NullPointerException();
        if (!callbacks.contains(callback)) callbacks.add(callback);
    }

    @Override public void removeLifecycleCallback(ActivityLifecycleCallback callback) {
        if (callback == null) throw new NullPointerException();
        callbacks.remove(callback);
    }

    @Override public synchronized Stage getLifecycleStageOf(Activity activity) {
        Stage stage = stages.get(activity);
        if (stage == null) throw new IllegalArgumentException("Unknown activity: " + activity);
        return stage;
    }

    @Override public synchronized Collection<Activity> getActivitiesInStage(Stage stage) {
        List<Activity> found = new ArrayList<>();
        for (Map.Entry<Activity, Stage> entry : stages.entrySet()) if (entry.getValue() == stage) found.add(entry.getKey());
        return found;
    }

    public void signalLifecycleChange(Stage stage, Activity activity) {
        synchronized (this) {
            if (stage == Stage.DESTROYED) stages.remove(activity); else stages.put(activity, stage);
        }
        for (ActivityLifecycleCallback callback : callbacks) callback.onActivityLifecycleChanged(activity, stage);
    }
}
