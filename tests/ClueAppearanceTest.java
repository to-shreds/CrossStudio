package com.jon.crosswordstudio;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The look of the All clues list: the preference keys other screens read by name, the defaults, the
 * 1.0 fallback, the bounds, and the row arithmetic behind the density numbers reported for 1.1.
 *
 * Every number here is computed. The 1.1 rows come from the dimensions the list lays out with
 * (ClueAppearance, and this suite checks that ClueListView uses them). The 1.0 rows come from the
 * dimensions in the v1.0.0 source of ClueListView.java, the platform's Material text field and
 * Roboto's line metrics. Nothing is measured on a screen.
 */
public final class ClueAppearanceTest {
    private static int checks;
    private static void check(boolean valid, String message) { checks++; if (!valid) throw new AssertionError(message); }
    private static void same(Object expected, Object actual, String message) {
        checks++;
        if (!(expected == null ? actual == null : expected.equals(actual))) throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
    }
    private static void near(double expected, double actual, double within, String message) {
        checks++;
        if (!(Math.abs(expected - actual) <= within)) throw new AssertionError(message + ": expected " + expected + " within " + within + " but was " + actual);
    }

    /** The viewport of the brief: 412 x 915 dp at 2.625 pixels per dp, and a 300 dp keyboard. */
    private static final double VIEW = 915, KEYBOARD = 300;
    private static final float SCREEN = 2.625f;
    /** The hairline between rows is one pixel. */
    private static final double DIVIDER = 1 / 2.625;

    /**
     * The 1.0 All clues list. Lengths in dp and text sizes in sp, from
     * git show v1.0.0:android/app/src/main/java/com/jon/crosswordstudio/ClueListView.java
     * (the line numbers below are that file's).
     */
    static final class OneOh {
        /**
         * Roboto, 2048 units per em. 1.0 left font padding on, so a single line is as tall as the
         * font's highest and lowest points (2163 + 555) and each further line adds ascent plus
         * descent (1900 + 500). The monospace answer font has the same four numbers.
         */
        static final double PADDED_LINE = (2163 + 555) / 2048.0, LINE = (1900 + 500) / 2048.0;
        /**
         * The clue field kept the platform's Material text field background: an inset of 10 dp
         * above and 7 dp below a nine-patch whose own content padding is 4 dp below. A view takes
         * its padding from its background, and 1.0 never set another.
         */
        static final double FIELD_PAD = 10 + 7 + 4;
        /** Header (line 57): padding 4 + 4 around 48 dp buttons. Tools (70 to 77): 46. Navigation (80 to 83): 46 with padding 2 + 4. */
        static final double HEADER = 4 + 48 + 4, TOOLS = 46, NAV = 2 + 46 + 4;
        /** The counts line under the header (line 62): 13 sp with padding 6 + 2, taken as one line, the best case for 1.0. */
        static double counts(double fontScale) { return 13 * fontScale * PADDED_LINE + 6 + 2; }
        static double chrome(double fontScale) { return HEADER + counts(fontScale) + TOOLS + NAV; }
        /** Across and Down headings (line 94): 15 sp with padding 10 + 2. */
        static double section(double fontScale) { return 15 * fontScale * PADDED_LINE + 10 + 2; }
        /**
         * A row (lines 141 and 142): padding 1 + 1 around a 14 sp field of one line in Compact;
         * padding 4 + 4 around a 16 sp field of at least two lines in Roomy. The status line under
         * it is empty for a row with nothing to report and takes no height. 1.0 had no dividers.
         */
        static double row(boolean compact, double fontScale) {
            double size = (compact ? 14 : 16) * fontScale; int lines = compact ? 1 : 2;
            return 2 * (compact ? 1 : 4) + FIELD_PAD + size * (PADDED_LINE + (lines - 1) * LINE);
        }
        static int visible(boolean compact, double viewDp, double fontScale) {
            return (int) Math.max(0, Math.floor((viewDp - chrome(fontScale) - section(fontScale)) / row(compact, fontScale)));
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args.length > 0 ? args[0] : ".");
        keys(); defaults(); legacySwitch(); bounds(); rows(); pixels(); visibleRows(); oneOh(); tighter(); longText(); source(root);
        table();
        System.out.println("PASS: " + checks + " clue list appearance checks (computed, not measured on a screen).");
    }

    private static Map<String, Object> prefs(Object... pairs) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
    private static ClueAppearance look(String density) { return ClueAppearance.from(prefs(ClueAppearance.DENSITY, density)); }

    /** The Appearance screen and the list address these preferences by name, so the names and ranges are part of the contract. */
    private static void keys() {
        same("clueDensity", ClueAppearance.DENSITY, "Density key");
        same("clueFontSp", ClueAppearance.FONT_SP, "Text size key");
        same("clueRowPadDp", ClueAppearance.ROW_PAD_DP, "Row padding key");
        same("clueRowHeightDp", ClueAppearance.ROW_HEIGHT_DP, "Row height key");
        same("clueListCompact", ClueAppearance.LEGACY_COMPACT, "The 1.0 key");
        same(Arrays.asList("clueDensity", "clueFontSp", "clueRowPadDp", "clueRowHeightDp"), Arrays.asList(ClueAppearance.KEYS), "Keys a reset removes");
        same(Arrays.asList("clueRowPadDp", "clueRowHeightDp"), Arrays.asList(ClueAppearance.SPACING_KEYS), "Keys a newly chosen density replaces");
        check(!Arrays.asList(ClueAppearance.KEYS).contains(ClueAppearance.LEGACY_COMPACT), "A reset leaves the 1.0 key alone");
        same(Arrays.asList("dense", "normal", "roomy"), Arrays.asList(ClueAppearance.DENSITIES), "Densities, tightest first");
        same("Dense", ClueAppearance.label("dense"), "Label"); same("Normal", ClueAppearance.label("normal"), "Label"); same("Roomy", ClueAppearance.label("roomy"), "Label");
        same(11, ClueAppearance.FONT_MIN, "Smallest text"); same(24, ClueAppearance.FONT_MAX, "Largest text");
        same(0, ClueAppearance.PAD_MIN, "Least padding"); same(16, ClueAppearance.PAD_MAX, "Most padding");
        same(20, ClueAppearance.HEIGHT_MIN, "Least row height"); same(72, ClueAppearance.HEIGHT_MAX, "Most row height");
    }

    private static void defaults() {
        for (Map<String, Object> none : Arrays.asList(null, new HashMap<String, Object>())) {
            ClueAppearance look = ClueAppearance.from(none);
            same("dense", look.density, "Dense is the default"); same(14, look.fontSp, "Default text size"); same(3, look.rowPadDp, "Default padding"); same(24, look.rowHeightDp, "Default row height");
        }
        same(Arrays.asList(14, 3, 24), Arrays.asList(look("dense").fontSp, look("dense").rowPadDp, look("dense").rowHeightDp), "Dense preset");
        same(Arrays.asList(15, 8, 34), Arrays.asList(look("normal").fontSp, look("normal").rowPadDp, look("normal").rowHeightDp), "Normal preset");
        same(Arrays.asList(16, 12, 48), Arrays.asList(look("roomy").fontSp, look("roomy").rowPadDp, look("roomy").rowHeightDp), "Roomy preset");
        for (String density : ClueAppearance.DENSITIES) {
            int[] preset = ClueAppearance.preset(density);
            check(preset[0] >= ClueAppearance.FONT_MIN && preset[0] <= ClueAppearance.FONT_MAX && preset[1] >= ClueAppearance.PAD_MIN && preset[1] <= ClueAppearance.PAD_MAX
                && preset[2] >= ClueAppearance.HEIGHT_MIN && preset[2] <= ClueAppearance.HEIGHT_MAX, "Every preset is inside the ranges a user can set: " + density);
        }
        for (Object unknown : new Object[] { "compact", "DENSE", "", 3, Boolean.TRUE }) same("dense", ClueAppearance.density(prefs(ClueAppearance.DENSITY, unknown)), "An unknown density opens Dense: " + unknown);
        // Each density is tighter than the next in every respect.
        for (int i = 1; i < ClueAppearance.DENSITIES.length; i++) {
            int[] tight = ClueAppearance.preset(ClueAppearance.DENSITIES[i - 1]), loose = ClueAppearance.preset(ClueAppearance.DENSITIES[i]);
            check(tight[0] <= loose[0] && tight[1] < loose[1] && tight[2] < loose[2], "Presets in order: " + ClueAppearance.DENSITIES[i]);
        }
    }

    /** 1.0 stored one boolean. It is read only until a density has been chosen in 1.1. */
    private static void legacySwitch() {
        same("dense", ClueAppearance.density(prefs("clueListCompact", true)), "1.0 Compact opens Dense");
        same("normal", ClueAppearance.density(prefs("clueListCompact", false)), "1.0 Roomy opens Normal");
        same("dense", ClueAppearance.density(prefs("clueListCompact", "true")), "A 1.0 key of the wrong type is ignored");
        same("roomy", ClueAppearance.density(prefs("clueListCompact", true, "clueDensity", "roomy")), "A chosen density wins over the 1.0 key");
        same("dense", ClueAppearance.density(prefs("clueListCompact", false, "clueDensity", "dense")), "A chosen density wins over the 1.0 key");
        same("normal", ClueAppearance.density(prefs("clueListCompact", false, "clueDensity", "tiny")), "An unknown density falls back to the 1.0 key");
        ClueAppearance old = ClueAppearance.from(prefs("clueListCompact", false));
        same(Arrays.asList(15, 8, 34), Arrays.asList(old.fontSp, old.rowPadDp, old.rowHeightDp), "The 1.0 key chooses the whole preset");
    }

    private static void bounds() {
        ClueAppearance custom = ClueAppearance.from(prefs("clueDensity", "normal", "clueFontSp", 18, "clueRowPadDp", 0, "clueRowHeightDp", 40));
        same(Arrays.asList("normal", 18, 0, 40), Arrays.asList((Object) custom.density, custom.fontSp, custom.rowPadDp, custom.rowHeightDp), "Stored numbers replace the preset");
        ClueAppearance low = ClueAppearance.from(prefs("clueFontSp", 2, "clueRowPadDp", -5, "clueRowHeightDp", 0));
        same(Arrays.asList(11, 0, 20), Arrays.asList(low.fontSp, low.rowPadDp, low.rowHeightDp), "Numbers below the range come up to it");
        ClueAppearance high = ClueAppearance.from(prefs("clueFontSp", 400, "clueRowPadDp", 99, "clueRowHeightDp", 1000000));
        same(Arrays.asList(24, 16, 72), Arrays.asList(high.fontSp, high.rowPadDp, high.rowHeightDp), "Numbers above the range come down to it");
        ClueAppearance odd = ClueAppearance.from(prefs("clueFontSp", "18", "clueRowPadDp", Boolean.TRUE, "clueRowHeightDp", Double.NaN));
        same(Arrays.asList(14, 3, 24), Arrays.asList(odd.fontSp, odd.rowPadDp, odd.rowHeightDp), "Values of the wrong type are ignored");
        ClueAppearance mixed = ClueAppearance.from(prefs("clueFontSp", 15.6f, "clueRowPadDp", 5L, "clueRowHeightDp", 29.4));
        same(Arrays.asList(16, 5, 29), Arrays.asList(mixed.fontSp, mixed.rowPadDp, mixed.rowHeightDp), "Other number types are rounded");
        ClueAppearance huge = ClueAppearance.from(prefs("clueFontSp", Double.POSITIVE_INFINITY, "clueRowPadDp", Long.MIN_VALUE, "clueRowHeightDp", 1e300));
        same(Arrays.asList(24, 0, 72), Arrays.asList(huge.fontSp, huge.rowPadDp, huge.rowHeightDp), "Extreme numbers land on a bound");
        // A custom text size survives a change of density; spacing follows the new density once its keys are removed.
        Map<String, Object> stored = prefs("clueDensity", "roomy", "clueFontSp", 20, "clueRowPadDp", 1, "clueRowHeightDp", 21);
        stored.put("clueDensity", "dense"); for (String key : ClueAppearance.SPACING_KEYS) stored.remove(key);
        ClueAppearance chosen = ClueAppearance.from(stored);
        same(Arrays.asList(20, 3, 24), Arrays.asList(chosen.fontSp, chosen.rowPadDp, chosen.rowHeightDp), "Choosing a density keeps the text size and takes the density's spacing");
        for (String key : ClueAppearance.KEYS) stored.remove(key);
        same(Arrays.asList(14, 3, 24), Arrays.asList(ClueAppearance.from(stored).fontSp, ClueAppearance.from(stored).rowPadDp, ClueAppearance.from(stored).rowHeightDp), "Removing every key is a reset");
    }

    private static void rows() {
        near(2400 / 2048.0, ClueAppearance.LINE, 1e-12, "One line is Roboto's ascent plus descent");
        near(24, look("dense").rowDp(1, 1), 1e-9, "Dense row");
        near(34, look("normal").rowDp(1, 1), 1e-9, "Normal row");
        near(48, look("roomy").rowDp(1, 1), 1e-9, "Roomy row");
        for (String density : ClueAppearance.DENSITIES) {
            ClueAppearance look = look(density); double line = look.fontSp * ClueAppearance.LINE;
            for (int lines = 2; lines <= 6; lines++) near(look.rowDp(1, 1) + (lines - 1) * line, look.rowDp(lines, 1), 1e-9, "Each further line of a long clue adds one line of text: " + density);
            near(look.rowDp(1, 1), look.rowDp(0, 1), 1e-9, "An empty clue is one line");
            check(look.rowDp(1, 1.3) > look.rowDp(1, 1), "Larger text makes a taller row once it outgrows the least height: " + density);
        }
        // The least height holds until the text and padding need more; then the padding rules.
        ClueAppearance padded = ClueAppearance.from(prefs("clueFontSp", 14, "clueRowPadDp", 10, "clueRowHeightDp", 20));
        near(14 * ClueAppearance.LINE + 20, padded.rowDp(1, 1), 1e-9, "Padding is never less than asked");
        ClueAppearance tall = ClueAppearance.from(prefs("clueFontSp", 11, "clueRowPadDp", 0, "clueRowHeightDp", 72));
        near(72, tall.rowDp(1, 1), 1e-9, "The least height is met");
        ClueAppearance tightest = ClueAppearance.from(prefs("clueFontSp", 11, "clueRowPadDp", 0, "clueRowHeightDp", 20));
        near(20, tightest.rowDp(1, 1), 1e-9, "The tightest row a user can set");
        near(13 * ClueAppearance.LINE + 8, ClueAppearance.sectionDp(1), 1e-9, "Across and Down headings");
    }

    /** Roboto's whole-pixel line height for this text size, as Paint.getFontMetricsInt reports it (descent minus ascent). */
    private static int linePx(double sp, float density, double fontScale) {
        double size = sp * fontScale * density;
        return (int) (Math.round(size * 1900 / 2048) + Math.round(size * 500 / 2048));
    }

    /** The list pads in whole pixels; that must agree with the dp arithmetic the reported numbers use. */
    private static void pixels() {
        same(63, ClueAppearance.px(24, SCREEN), "24 dp in pixels"); same(8, ClueAppearance.px(3, SCREEN), "3 dp in pixels"); same(0, ClueAppearance.px(0, SCREEN), "0 dp");
        ClueAppearance dense = look("dense"); int line = linePx(dense.fontSp, SCREEN, 1);
        same(43, line, "A 14 sp line on the reference screen"); same(10, dense.spacePx(SCREEN, line), "Dense space above and below");
        same(63, line + 2 * dense.spacePx(SCREEN, line), "A Dense row is 63 pixels, which is 24 dp, on the reference screen");
        for (float density : new float[] { 1f, 1.5f, 2f, 2.625f, 3f, 3.5f, 4f }) for (double scale : new double[] { 0.85, 1, 1.15, 1.3, 2 })
            for (int font = ClueAppearance.FONT_MIN; font <= ClueAppearance.FONT_MAX; font++) for (int pad = ClueAppearance.PAD_MIN; pad <= ClueAppearance.PAD_MAX; pad += 4)
                for (int height = ClueAppearance.HEIGHT_MIN; height <= ClueAppearance.HEIGHT_MAX; height += 13) {
                    ClueAppearance look = ClueAppearance.from(prefs("clueFontSp", font, "clueRowPadDp", pad, "clueRowHeightDp", height));
                    int text = linePx(font, density, scale), space = look.spacePx(density, text), row = text + 2 * space;
                    check(space >= ClueAppearance.px(pad, density), "Never less than the padding");
                    check(row >= ClueAppearance.px(height, density), "Never less than the least row height");
                    check(row == text + 2 * ClueAppearance.px(pad, density) || row <= ClueAppearance.px(height, density) + 1, "No more than the padding or the least height asks for");
                    // Whole pixels differ from the dp arithmetic by rounding only: at most two pixels a row.
                    near(look.rowDp(1, scale) * density, row, 2.0, "Pixels agree with dp at density " + density + ", scale " + scale + ", " + font + " sp, pad " + pad + ", height " + height);
                }
    }

    private static void visibleRows() {
        same(132, ClueAppearance.HEADER_DP + ClueAppearance.TOOLS_DP + ClueAppearance.NAV_DP, "Header, tools and navigation");
        same(28, ClueAppearance.REFERENCE_DP, "Reference bar");
        ClueAppearance dense = look("dense"), normal = look("normal"), roomy = look("roomy");
        same(31, dense.visibleRows(VIEW, 1, DIVIDER), "Dense rows in 915 dp"); same(18, dense.visibleRows(VIEW - KEYBOARD, 1, DIVIDER), "Dense rows above a 300 dp keyboard");
        same(22, normal.visibleRows(VIEW, 1, DIVIDER), "Normal rows in 915 dp"); same(13, normal.visibleRows(VIEW - KEYBOARD, 1, DIVIDER), "Normal rows above a 300 dp keyboard");
        same(15, roomy.visibleRows(VIEW, 1, DIVIDER), "Roomy rows in 915 dp"); same(9, roomy.visibleRows(VIEW - KEYBOARD, 1, DIVIDER), "Roomy rows above a 300 dp keyboard");
        same(30, dense.visibleRows(VIEW, 1, DIVIDER, true), "Dense rows with the reference bar"); same(17, dense.visibleRows(VIEW - KEYBOARD, 1, DIVIDER, true), "Dense rows with the reference bar and the keyboard");
        same(dense.visibleRows(VIEW, 1, DIVIDER), dense.visibleRows(VIEW, 1, DIVIDER, false), "Without the reference bar");
        same(0, dense.visibleRows(100, 1, DIVIDER), "No room, no rows"); same(0, dense.visibleRows(-5, 1, DIVIDER), "Never negative");
        // The same count from whole pixels on the reference screen: 915 dp is 2402 pixels.
        int line = linePx(dense.fontSp, SCREEN, 1), row = line + 2 * dense.spacePx(SCREEN, line) + 1;
        int heading = linePx(ClueAppearance.SECTION_SP, SCREEN, 1) + ClueAppearance.px(ClueAppearance.SECTION_PAD_TOP_DP, SCREEN) + ClueAppearance.px(ClueAppearance.SECTION_PAD_BOTTOM_DP, SCREEN);
        int chrome = ClueAppearance.px(ClueAppearance.HEADER_DP, SCREEN) + ClueAppearance.px(ClueAppearance.TOOLS_DP, SCREEN) + ClueAppearance.px(ClueAppearance.NAV_DP, SCREEN);
        same(31, (int) Math.floor((Math.round(VIEW * SCREEN) - chrome - heading) / (double) row), "Dense rows counted in pixels");
        same(18, (int) Math.floor((Math.round((VIEW - KEYBOARD) * SCREEN) - chrome - heading) / (double) row), "Dense rows above the keyboard counted in pixels");
        // More text or more spacing never shows more rows.
        for (double view : new double[] { VIEW, VIEW - KEYBOARD, 640, 360 }) {
            check(dense.visibleRows(view, 1, DIVIDER) >= normal.visibleRows(view, 1, DIVIDER) && normal.visibleRows(view, 1, DIVIDER) >= roomy.visibleRows(view, 1, DIVIDER), "Tighter densities show at least as many rows in " + view + " dp");
            for (String density : ClueAppearance.DENSITIES) check(look(density).visibleRows(view, 1.3, DIVIDER) <= look(density).visibleRows(view, 1, DIVIDER), "Larger text never shows more rows");
        }
    }

    private static void oneOh() {
        near(1.3271484375, OneOh.PADDED_LINE, 1e-12, "A padded Roboto line"); near(1.171875, OneOh.LINE, 1e-12, "A Roboto line");
        near(41.58, OneOh.row(true, 1), 0.005, "1.0 Compact row"); near(68.98, OneOh.row(false, 1), 0.005, "1.0 Roomy row");
        near(179.25, OneOh.chrome(1), 0.005, "1.0 header, counts, tools and navigation"); near(31.91, OneOh.section(1), 0.005, "1.0 section heading");
        same(16, OneOh.visible(true, VIEW, 1), "1.0 Compact rows in 915 dp"); same(9, OneOh.visible(true, VIEW - KEYBOARD, 1), "1.0 Compact rows above a 300 dp keyboard");
        same(10, OneOh.visible(false, VIEW, 1), "1.0 Roomy rows in 915 dp"); same(5, OneOh.visible(false, VIEW - KEYBOARD, 1), "1.0 Roomy rows above a 300 dp keyboard");
    }

    /** The plan's requirement: Dense materially tighter than the 1.0 Compact, with and without the keyboard. */
    private static void tighter() {
        ClueAppearance dense = look("dense");
        check(dense.rowDp(1, 1) <= OneOh.row(true, 1) * 2 / 3, "A Dense row is at most two thirds of a 1.0 Compact row");
        for (double view : new double[] { VIEW, VIEW - KEYBOARD }) for (double scale : new double[] { 1, 1.3 })
            check(dense.visibleRows(view, scale, DIVIDER) * 2 >= OneOh.visible(true, view, scale) * 3, "Dense shows at least half again as many rows as 1.0 Compact in " + view + " dp at font scale " + scale);
        check(dense.visibleRows(VIEW, 1, DIVIDER, true) * 2 >= OneOh.visible(true, VIEW, 1) * 3, "Also with the reference bar showing");
        check(dense.visibleRows(VIEW - KEYBOARD, 1, DIVIDER, true) * 2 >= OneOh.visible(true, VIEW - KEYBOARD, 1) * 3, "Also with the reference bar and the keyboard");
        check(look("normal").rowDp(1, 1) < OneOh.row(true, 1), "Normal is tighter than 1.0 Compact too");
        check(look("roomy").rowDp(1, 1) < OneOh.row(false, 1), "Roomy is tighter than 1.0 Roomy");
        check(132 < OneOh.chrome(1), "Less of the screen goes to header, tools and navigation than in 1.0");
    }

    /** The longest clue the field shows before it scrolls (six lines) still fits above the keyboard with its heading and the reference bar. */
    private static void longText() {
        same(6, ClueListView.MAX_LINES, "Lines of a long clue shown before its field scrolls");
        double list = VIEW - KEYBOARD - 132 - ClueAppearance.REFERENCE_DP;
        for (String density : ClueAppearance.DENSITIES) for (double scale : new double[] { 1, 1.3 })
            check(look(density).rowDp(ClueListView.MAX_LINES, scale) + ClueAppearance.sectionDp(scale) <= list, "A clue of the most lines fits above the keyboard: " + density + " at font scale " + scale);
        ClueAppearance largest = ClueAppearance.from(prefs("clueFontSp", 24, "clueRowPadDp", 16, "clueRowHeightDp", 72));
        check(largest.rowDp(ClueListView.MAX_LINES, 1.3) <= list, "Also in the largest text a user can set");
    }

    /** The reported numbers describe the list only while the list lays out with the same constants. */
    private static void source(Path root) throws Exception {
        Path file = root.resolve("android/app/src/main/java/com/jon/crosswordstudio/ClueListView.java");
        check(Files.isRegularFile(file), "The list's source is where this suite expects it: " + file);
        String code = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        for (String used : new String[] { "ClueAppearance.from(prefs.getAll())", "header.setMinimumHeight(dp(ClueAppearance.HEADER_DP))", "dp(ClueAppearance.TOOLS_DP)", "dp(ClueAppearance.NAV_DP)",
            "dp(ClueAppearance.REFERENCE_DP)", "ClueAppearance.SECTION_SP", "dp(ClueAppearance.SECTION_PAD_TOP_DP)", "dp(ClueAppearance.SECTION_PAD_BOTTOM_DP)", "look.spacePx(", "setTextSize(look.fontSp)",
            "clue.setIncludeFontPadding(false)", "answer.setIncludeFontPadding(false)", "answer.setFallbackLineSpacing(false)", "clue.setBackground(null)", "hairline.setSize(1, 1)" })
            check(code.contains(used), "ClueListView lays out with the dimensions these numbers are computed from; missing: " + used);
        // Every part of the header, the tools row and the navigation row takes its height from the same constant.
        same(3, count(code, "dp(ClueAppearance.HEADER_DP)"), "Header: minimum height, back and Autoclue controls");
        same(1, count(code, "Math.round(ClueAppearance.HEADER_DP * density)"), "Header: the view switch");
        same(4, count(code, "dp(ClueAppearance.TOOLS_DP)"), "Tools: filter, search, drafts and density");
        same(3, count(code, "dp(ClueAppearance.NAV_DP)"), "Navigation: previous, next unfinished and next");
    }

    private static int count(String text, String part) { int n = 0; for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) n++; return n; }

    private static String cell(double value) { return String.format(Locale.ROOT, "%.2f", value); }

    private static void table() {
        System.out.println("All clues rows, computed from the layout dimensions (not measured on a screen). Viewport 412 x 915 dp, keyboard 300 dp, font scale 1.");
        System.out.println(String.format(Locale.ROOT, "  %-22s %8s %8s %9s %10s %14s", "", "row dp", "text sp", "chrome dp", "rows", "rows+keyboard"));
        for (String density : ClueAppearance.DENSITIES) {
            ClueAppearance look = look(density);
            System.out.println(String.format(Locale.ROOT, "  %-22s %8s %8d %9d %10d %14d", "1.1 " + ClueAppearance.label(density), cell(look.rowDp(1, 1)), look.fontSp, 132,
                look.visibleRows(VIEW, 1, DIVIDER), look.visibleRows(VIEW - KEYBOARD, 1, DIVIDER)));
        }
        ClueAppearance dense = look("dense");
        System.out.println(String.format(Locale.ROOT, "  %-22s %8s %8d %9d %10d %14d", "1.1 Dense + reference", cell(dense.rowDp(1, 1)), dense.fontSp, 132 + ClueAppearance.REFERENCE_DP,
            dense.visibleRows(VIEW, 1, DIVIDER, true), dense.visibleRows(VIEW - KEYBOARD, 1, DIVIDER, true)));
        System.out.println(String.format(Locale.ROOT, "  %-22s %8s %8d %9s %10d %14d", "1.0 Compact", cell(OneOh.row(true, 1)), 14, cell(OneOh.chrome(1)), OneOh.visible(true, VIEW, 1), OneOh.visible(true, VIEW - KEYBOARD, 1)));
        System.out.println(String.format(Locale.ROOT, "  %-22s %8s %8d %9s %10d %14d", "1.0 Roomy", cell(OneOh.row(false, 1)), 16, cell(OneOh.chrome(1)), OneOh.visible(false, VIEW, 1), OneOh.visible(false, VIEW - KEYBOARD, 1)));
        System.out.println("  Section heading: 1.1 " + cell(ClueAppearance.sectionDp(1)) + " dp, 1.0 " + cell(OneOh.section(1)) + " dp. Divider between 1.1 rows: 1 pixel (" + cell(DIVIDER) + " dp). A further line of a long Dense clue adds "
            + cell(dense.fontSp * ClueAppearance.LINE) + " dp.");
        System.out.println("  At font scale 1.3 (text scaled linearly): 1.1 Dense " + cell(dense.rowDp(1, 1.3)) + " dp, " + dense.visibleRows(VIEW, 1.3, DIVIDER) + " rows, " + dense.visibleRows(VIEW - KEYBOARD, 1.3, DIVIDER)
            + " above the keyboard; 1.0 Compact " + cell(OneOh.row(true, 1.3)) + " dp, " + OneOh.visible(true, VIEW, 1.3) + " rows, " + OneOh.visible(true, VIEW - KEYBOARD, 1.3) + " above the keyboard.");
    }
}
