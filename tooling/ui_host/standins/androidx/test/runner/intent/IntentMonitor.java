// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.runner.intent;

public interface IntentMonitor {
    void addIntentCallback(IntentCallback callback);
    void removeIntentCallback(IntentCallback callback);
}
