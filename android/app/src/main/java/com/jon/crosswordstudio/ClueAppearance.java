package com.jon.crosswordstudio;

import java.util.Map;

/**
 * App-level look of the All clues list: density, text size, row padding and row height. Pure Java
 * over a snapshot of the "studio" SharedPreferences, so the list, the Appearance settings and the
 * host tests all read the same keys through the same defaults, fallback and bounds.
 *
 * Keys (all optional):
 *   clueDensity      "dense" (default), "normal" or "roomy". Chooses the preset below.
 *   clueFontSp       Integer 11 to 24. Clue and answer text size; absent follows the preset.
 *   clueRowPadDp     Integer 0 to 16. Space above and below the text; absent follows the preset.
 *   clueRowHeightDp  Integer 20 to 72. Least height of a one-line row; absent follows the preset.
 * A stored number outside its range is brought to the nearest bound; a value of the wrong type is
 * ignored. Removing a key returns that part to the preset, so "reset" is removing the keys in
 * {@link #KEYS}. Choosing a density in the list itself writes clueDensity and removes the two
 * spacing keys in {@link #SPACING_KEYS}, so the choice always shows; a custom text size stays.
 *
 * 1.0 stored one boolean, clueListCompact. It is still read, but only while clueDensity is absent:
 * true (Compact) opens Dense and false opens Normal. This class never writes it.
 */
public final class ClueAppearance {
    public static final String DENSITY = "clueDensity", FONT_SP = "clueFontSp", ROW_PAD_DP = "clueRowPadDp", ROW_HEIGHT_DP = "clueRowHeightDp";
    /** Every key this view owns, for a reset to defaults. The 1.0 key is not among them. */
    public static final String[] KEYS = { DENSITY, FONT_SP, ROW_PAD_DP, ROW_HEIGHT_DP };
    /** The custom spacing a newly chosen density replaces. */
    public static final String[] SPACING_KEYS = { ROW_PAD_DP, ROW_HEIGHT_DP };
    public static final String LEGACY_COMPACT = "clueListCompact";
    public static final String DENSE = "dense", NORMAL = "normal", ROOMY = "roomy";
    public static final String[] DENSITIES = { DENSE, NORMAL, ROOMY };
    public static final int FONT_MIN = 11, FONT_MAX = 24, PAD_MIN = 0, PAD_MAX = 16, HEIGHT_MIN = 20, HEIGHT_MAX = 72;

    /** Chrome of the All clues screen in dp: header, tools row and navigation row. ClueListView lays out with these. */
    public static final int HEADER_DP = 48, TOOLS_DP = 40, NAV_DP = 44;
    /** Section heading (Across, Down): text size in sp and the space above and below it in dp. */
    public static final int SECTION_SP = 13, SECTION_PAD_TOP_DP = 6, SECTION_PAD_BOTTOM_DP = 2;
    /** Roboto's ascent plus descent per unit of text size: one text line with font padding off. */
    public static final double LINE = 1.172;

    public final String density;
    public final int fontSp, rowPadDp, rowHeightDp;

    private ClueAppearance(String density, int fontSp, int rowPadDp, int rowHeightDp) {
        this.density = density; this.fontSp = fontSp; this.rowPadDp = rowPadDp; this.rowHeightDp = rowHeightDp;
    }

    public static ClueAppearance from(Map<String, ?> prefs) {
        String density = density(prefs);
        int[] preset = preset(density);
        return new ClueAppearance(density,
            number(prefs, FONT_SP, preset[0], FONT_MIN, FONT_MAX),
            number(prefs, ROW_PAD_DP, preset[1], PAD_MIN, PAD_MAX),
            number(prefs, ROW_HEIGHT_DP, preset[2], HEIGHT_MIN, HEIGHT_MAX));
    }

    /** The stored density; else the 1.0 Compact switch (on is Dense, off is Normal); else Dense. */
    public static String density(Map<String, ?> prefs) {
        if (prefs == null) return DENSE;
        Object stored = prefs.get(DENSITY);
        if (stored instanceof String) for (String known : DENSITIES) if (known.equals(stored)) return known;
        Object compact = prefs.get(LEGACY_COMPACT);
        if (compact instanceof Boolean) return (Boolean) compact ? DENSE : NORMAL;
        return DENSE;
    }

    /** Text size in sp, padding above and below the text in dp, and least one-line row height in dp. */
    public static int[] preset(String density) {
        if (ROOMY.equals(density)) return new int[] { 16, 12, 48 };
        if (NORMAL.equals(density)) return new int[] { 15, 8, 34 };
        return new int[] { 14, 3, 24 };
    }

    public static String label(String density) { return ROOMY.equals(density) ? "Roomy" : NORMAL.equals(density) ? "Normal" : "Dense"; }

    private static int number(Map<String, ?> prefs, String key, int preset, int low, int high) {
        Object value = prefs == null ? null : prefs.get(key);
        if (!(value instanceof Number)) return preset;
        double v = ((Number) value).doubleValue();
        if (Double.isNaN(v)) return preset;
        return (int) Math.max(low, Math.min(high, Math.round(v)));
    }

    /**
     * Height in dp of a row whose clue takes this many lines, at this font scale. The text is
     * centered in a one-line row: the space above and below it is the padding, or more when the
     * least row height asks for it. The list computes the same thing in pixels from the real font.
     */
    public double rowDp(int lines, double fontScale) {
        double line = fontSp * fontScale * LINE;
        double space = Math.max(rowPadDp, (rowHeightDp - line) / 2);
        return Math.max(1, lines) * line + 2 * space;
    }

    /** Height in dp of an Across or Down heading. */
    public static double sectionDp(double fontScale) { return SECTION_SP * fontScale * LINE + SECTION_PAD_TOP_DP + SECTION_PAD_BOTTOM_DP; }

    /**
     * Whole one-line rows visible at the top of the list, under one section heading, in a view this
     * tall (the keyboard already subtracted). A hairline of dividerDp separates rows.
     */
    public int visibleRows(double viewDp, double fontScale, double dividerDp) {
        double list = viewDp - HEADER_DP - TOOLS_DP - NAV_DP - sectionDp(fontScale);
        return (int) Math.max(0, Math.floor(list / (rowDp(1, fontScale) + dividerDp)));
    }
}
