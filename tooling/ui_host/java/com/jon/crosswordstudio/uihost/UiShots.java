package com.jon.crosswordstudio.uihost;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

/**
 * One Robolectric test per requested "scenario@device". Robolectric gives every test a fresh
 * application (empty files and preferences), so scenarios cannot affect each other, while the
 * instrumented Android runtime is loaded only once for the whole run.
 *
 * SDK 36 is pinned because that is the android-all jar this repository already downloads for its
 * host compile. The app targets 35; nothing the app does differs between the two for these screens.
 */
@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 36)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public final class UiShots {
    private final String spec;

    public UiShots(String spec) { this.spec = spec; }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static List<Object[]> runs() {
        List<Object[]> runs = new ArrayList<>();
        for (String spec : System.getProperty("uihost.scenarios", "").split(",")) if (!spec.trim().isEmpty()) runs.add(new Object[] { spec.trim() });
        return runs;
    }

    @Test public void render() throws Exception {
        Scenarios.run(spec, new File(System.getProperty("uihost.out", "build/ui-shots")));
    }
}
