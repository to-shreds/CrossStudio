// Stand-in for androidx.test:monitor (see tooling/ui_host/standins/README.txt). Not the real library.
package androidx.test.runner.intent;

import android.content.Intent;

public interface IntentCallback {
    void onIntentSent(Intent intent);
}
