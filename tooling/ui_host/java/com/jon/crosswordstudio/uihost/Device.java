package com.jon.crosswordstudio.uihost;

import android.util.DisplayMetrics;
import java.util.Locale;

/**
 * The simulated device: screen size in dp, density, orientation, font scale and system bars.
 *
 * A device is written as words joined by "+", in any order:
 *   phone    412 x 915 dp at 420 dpi (density 2.625), the default
 *   narrow   360 x 640 dp at 320 dpi (density 2.0)
 *   land     the same screen turned to landscape
 *   bigfont  system font scale 1.3
 *   nobars   no status bar and no navigation bar insets (by default a 24 dp status bar and a
 *            24 dp gesture navigation bar are reserved, as on a current phone)
 * Examples: "phone", "narrow+bigfont", "land".
 */
public final class Device {
    public final String name;
    public final int widthDp, heightDp, dpi;
    public final boolean landscape, systemBars;
    public final float fontScale;

    private Device(String name, int widthDp, int heightDp, int dpi, boolean landscape, float fontScale, boolean systemBars) {
        this.name = name; this.widthDp = widthDp; this.heightDp = heightDp; this.dpi = dpi; this.landscape = landscape; this.fontScale = fontScale; this.systemBars = systemBars;
    }

    public static Device parse(String spec) {
        int width = 412, height = 915, dpi = 420; boolean landscape = false, bars = true, narrow = false, big = false; float font = 1f;
        for (String word : spec.trim().toLowerCase(Locale.ROOT).split("\\+")) {
            switch (word) {
                case "": case "phone": break;
                case "narrow": width = 360; height = 640; dpi = 320; narrow = true; break;
                case "land": landscape = true; break;
                case "bigfont": font = 1.3f; big = true; break;
                case "nobars": bars = false; break;
                default: throw new IllegalArgumentException("Unknown device word \"" + word + "\". Use phone, narrow, land, bigfont or nobars, joined by +.");
            }
        }
        // One spelling per device, so snapshot names do not depend on the order the words were given.
        StringBuilder name = new StringBuilder(narrow ? "narrow" : "phone");
        if (landscape) name.append("+land");
        if (big) name.append("+bigfont");
        if (!bars) name.append("+nobars");
        return new Device(name.toString(), width, height, dpi, landscape, font, bars);
    }

    public boolean isDefault() { return name.equals("phone"); }

    /** Robolectric resource qualifiers for this screen. */
    public String qualifiers() {
        int w = landscape ? heightDp : widthDp, h = landscape ? widthDp : heightDp;
        return "w" + w + "dp-h" + h + "dp-" + (landscape ? "land" : "port") + "-" + dpi + "dpi";
    }

    String describe(DisplayMetrics metrics, float actualFontScale) {
        return name + ": " + Math.round(metrics.widthPixels / metrics.density) + "x" + Math.round(metrics.heightPixels / metrics.density) + " dp ("
            + metrics.widthPixels + "x" + metrics.heightPixels + " px), density " + metrics.density + ", font scale " + actualFontScale
            + (systemBars ? ", 24 dp status bar and 24 dp gesture bar reserved (not drawn)" : ", no system bars");
    }
}
