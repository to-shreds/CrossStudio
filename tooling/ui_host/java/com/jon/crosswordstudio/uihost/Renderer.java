package com.jon.crosswordstudio.uihost;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import java.lang.reflect.Method;

/**
 * Draws one window into a bitmap.
 *
 * "hardware" uses Robolectric's HardwareRenderingScreenshot: the window's own display lists go
 * through Android's real HWUI renderer (as a device does), so elevation shadows, hardware layers
 * and clipping appear. "software" calls View.draw on a bitmap canvas, which leaves those out.
 * The system property uihost.render chooses: "hardware" (the default; a failure falls back to
 * software and says so once) or "software".
 */
final class Renderer {
    private static Method hardware;
    private static boolean hardwareFailed;

    private Renderer() { }

    static String draw(View root, Bitmap into) {
        if (!"software".equals(System.getProperty("uihost.render", "hardware")) && !hardwareFailed) {
            try {
                if (hardware == null) {
                    // Package-private in the pinned Robolectric version, so it is reached by name.
                    Class<?> type = Class.forName("org.robolectric.shadows.HardwareRenderingScreenshot");
                    Method method = type.getDeclaredMethod("takeScreenshot", View.class, Bitmap.class);
                    method.setAccessible(true); hardware = method;
                }
                hardware.invoke(null, root, into);
                return "hardware";
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                hardwareFailed = true;
                Throwable cause = error.getCause() != null ? error.getCause() : error;
                System.out.println("  hardware rendering is unavailable, using software drawing instead: " + cause);
            }
        }
        into.eraseColor(0);
        root.draw(new Canvas(into));
        return "software";
    }
}
