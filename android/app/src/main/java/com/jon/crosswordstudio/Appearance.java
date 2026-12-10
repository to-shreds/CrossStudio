package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * App-level look of the grid, the typing keys and the clue and review views. Pure Java over a
 * snapshot of the "studio" SharedPreferences, so the views, the Appearance screen and the host
 * tests read the same keys through the same defaults, fallbacks and rules. Nothing here belongs
 * to a puzzle: it is never saved in a project, exported or printed.
 *
 * Storage. A color is a String "#RRGGBB" (exactly that form), a number an Integer. A stored
 * value of another type, or a color that does not parse, is ignored and the standard value
 * applies; a number outside its range is brought to the nearest bound. Removing a key returns
 * it to the standard value, so a reset removes keys. Colors that break a rule of {@link #RULES}
 * as a set (possible only when the preferences were written by something else) are ignored as a
 * set: the grid, or the clue views, then use the standard colors. The two grid sizes are a set of
 * the same kind: a clue number has to end above the letter ({@link #sizesFit}), so a larger number
 * needs a smaller letter, and a pair that collides is ignored for the standard sizes.
 *
 * Keys, with standard value, range and meaning:
 *
 *   Grid (the standard colors are the 1.0 palette)
 *   gridCanvas      color   #F4F5F1          The area around the grid.
 *   gridLight       color   #FFFFFF          Light squares.
 *   gridBlock       color   #192B2F          Black squares.
 *   gridLine        color   #29383B          Grid lines.
 *   gridEntered     color   #102A2D          Entered letters (typed, chosen or kept); drawn bold.
 *   gridSuggested   color   #6F8185          Suggested letters (the current fill); drawn regular.
 *   gridNumber      color   #283D3C          Clue numbers.
 *   gridSelected    color   #F2D384          The selected square.
 *   gridAnswer      color   #E0EFE8          The other squares of the selected answer.
 *   gridTrouble     color   #FFE5E0          Squares the fill search is stuck on, or that a preview changes.
 *   gridStrict      color   #FCD4EA          Answers in a strict repeat.
 *   gridAdvisory    color   #FFF3C4          Answers in an advisory (possible) repeat.
 *   gridLock        color   #345C8C          The padlock on locked squares, and the corner mark of a repair preview.
 *   gridLetterPct   number  100   75..110    Letter size, percent of the standard size.
 *   gridNumberPct   number  100   75..140    Clue number size, percent of the standard size. Above 110 only with smaller letters.
 *
 *   Keyboard (the standard values are the 1.0 keys)
 *   keyHeightDp     number  40    32..56     Height of a letter key in dp. The command row is 2 dp taller.
 *   keyGapDp        number  2     0..6       Space above and below each key in dp; half of it left and right.
 *   keyTextSp       number  17    12..24     Letter size on the keys in sp.
 *
 *   Clue and review views
 *   clueBackground  color   #F4F5F1          Background of the clue and review views.
 *   clueText        color   #132D32          Text of the clue and review views.
 *
 * The All clues list keeps its own keys in ClueAppearance (clueDensity, clueFontSp, clueRowPadDp,
 * clueRowHeightDp). The Appearance screen edits them by name; this class reads them with the same
 * rules, see {@link #clueDensity(Map)}.
 */
public final class Appearance {
    public static final int GRID = 0, KEYBOARD = 1, CLUES = 2;
    public static final String[] GROUPS = { "Grid", "Keyboard", "Clues" };

    /** One stored setting: its key, its view, its label and, for a number, its range, step and unit. */
    public static final class Item {
        public final String key, label, unit;
        public final int index, group, standard, low, high, step;
        public final boolean color;
        private Item(int index, String key, String label, int group, boolean color, int standard, int low, int high, int step, String unit) {
            this.index = index; this.key = key; this.label = label; this.group = group; this.color = color;
            this.standard = standard; this.low = low; this.high = high; this.step = step; this.unit = unit;
        }
    }

    private static final List<Item> LIST = new ArrayList<>();
    private static Item color(String key, String label, int group, int rgb) {
        Item item = new Item(LIST.size(), key, label, group, true, 0xff000000 | rgb, 0, 0, 0, ""); LIST.add(item); return item;
    }
    private static Item number(String key, String label, int group, int standard, int low, int high, int step, String unit) {
        Item item = new Item(LIST.size(), key, label, group, false, standard, low, high, step, unit); LIST.add(item); return item;
    }

    public static final Item
        CANVAS = color("gridCanvas", "Canvas", GRID, 0xf4f5f1),
        LIGHT = color("gridLight", "Squares", GRID, 0xffffff),
        BLOCK = color("gridBlock", "Blocks", GRID, 0x192b2f),
        LINE = color("gridLine", "Lines", GRID, 0x29383b),
        ENTERED = color("gridEntered", "Entered", GRID, 0x102a2d),
        SUGGESTED = color("gridSuggested", "Suggested", GRID, 0x6f8185),
        NUMBER = color("gridNumber", "Numbers", GRID, 0x283d3c),
        SELECTED = color("gridSelected", "Cursor", GRID, 0xf2d384),
        ANSWER = color("gridAnswer", "Answer", GRID, 0xe0efe8),
        TROUBLE = color("gridTrouble", "Trouble", GRID, 0xffe5e0),
        STRICT = color("gridStrict", "Repeat", GRID, 0xfcd4ea),
        ADVISORY = color("gridAdvisory", "Advisory", GRID, 0xfff3c4),
        LOCK = color("gridLock", "Lock", GRID, 0x345c8c),
        LETTER_PCT = number("gridLetterPct", "Letter size", GRID, 100, 75, 110, 5, "%"),
        NUMBER_PCT = number("gridNumberPct", "Number size", GRID, 100, 75, 140, 5, "%"),
        KEY_HEIGHT_DP = number("keyHeightDp", "Key height", KEYBOARD, 40, 32, 56, 2, " dp"),
        KEY_GAP_DP = number("keyGapDp", "Spacing", KEYBOARD, 2, 0, 6, 1, " dp"),
        KEY_TEXT_SP = number("keyTextSp", "Letter size", KEYBOARD, 17, 12, 24, 1, " sp"),
        CLUE_BACKGROUND = color("clueBackground", "Background", CLUES, 0xf4f5f1),
        CLUE_TEXT = color("clueText", "Text", CLUES, 0x132d32);
    public static final Item[] ITEMS = LIST.toArray(new Item[0]);

    /** The squares a letter can sit on, in the order their fills take precedence after the cursor. */
    private static final Item[] FILLS = { LIGHT, ANSWER, SELECTED, TROUBLE, STRICT, ADVISORY };

    // ----- The All clues list keys of ClueAppearance, edited by name -----

    public static final String CLUE_DENSITY = "clueDensity", CLUE_FONT_SP = "clueFontSp", CLUE_ROW_PAD_DP = "clueRowPadDp", CLUE_ROW_HEIGHT_DP = "clueRowHeightDp";
    /** 1.0 stored one boolean; ClueAppearance still reads it while clueDensity is absent. Never written or reset here. */
    public static final String CLUE_LEGACY_COMPACT = "clueListCompact";
    public static final String DENSE = "dense", NORMAL = "normal", ROOMY = "roomy";
    public static final String[] DENSITIES = { DENSE, NORMAL, ROOMY };
    public static final int CLUE_FONT_MIN = ClueAppearance.FONT_MIN, CLUE_FONT_MAX = ClueAppearance.FONT_MAX, CLUE_PAD_MIN = ClueAppearance.PAD_MIN, CLUE_PAD_MAX = ClueAppearance.PAD_MAX, CLUE_HEIGHT_MIN = ClueAppearance.HEIGHT_MIN, CLUE_HEIGHT_MAX = ClueAppearance.HEIGHT_MAX;
    private static final String[] CLUE_KEYS = { CLUE_DENSITY, CLUE_FONT_SP, CLUE_ROW_PAD_DP, CLUE_ROW_HEIGHT_DP };

    // ----- Rules -----

    /** Least WCAG contrast of entered letters, and of clue text, against what they sit on. */
    public static final double READ_ENTERED = 4.5;
    /** Least contrast of suggested letters and clue numbers on a light square, and on any other fill. */
    public static final double READ_SOFT = 3.0, READ_SOFT_TINTED = 2.5;
    /** Least contrast of the padlock, and of every derived marker, against every fill. */
    public static final double READ_MARK = 3.0;
    /** Least contrast between blocks and light squares, entered and suggested letters, lines and squares. */
    public static final double APART_BLOCK = 3.0, APART_LETTERS = 2.0, READ_LINE = 1.5;
    /** Least color difference (CIE76, in Lab) between two fills. The standard palette's closest pair is 9.4 apart. */
    public static final double APART_FILLS = 8.0;

    /** One rule between two colors: a contrast or a color difference that must reach a least value. */
    public static final class Rule {
        public final Item a, b;
        /** True for a color difference (two fills), false for a WCAG contrast ratio. */
        public final boolean difference;
        public final double least;
        private final String verb;
        private Rule(Item a, Item b, boolean difference, double least, String verb) { this.a = a; this.b = b; this.difference = difference; this.least = least; this.verb = verb; }
        public double measure(int colorA, int colorB) { return difference ? Appearance.difference(colorA, colorB) : contrast(colorA, colorB); }
        public String reason() { return a.label + verb + b.label; }
    }

    public static final List<Rule> RULES = rules();

    /** The one rule between sizes, and its reason: a clue number has to end above the letter. */
    public static final String SIZE_REASON = "Numbers too large for these letters";
    public static boolean sizesFit(int letterPct, int numberPct) { return GridLook.sizesFit(letterPct / 100f, numberPct / 100f); }

    private static List<Rule> rules() {
        final String faint = " too faint on ", close = " too close to ";
        List<Rule> out = new ArrayList<>();
        out.add(new Rule(BLOCK, LIGHT, false, APART_BLOCK, close));
        for (Item fill : FILLS) out.add(new Rule(ENTERED, fill, false, READ_ENTERED, faint));
        for (Item fill : FILLS) out.add(new Rule(SUGGESTED, fill, false, fill == LIGHT ? READ_SOFT : READ_SOFT_TINTED, faint));
        for (Item fill : FILLS) out.add(new Rule(NUMBER, fill, false, fill == LIGHT ? READ_SOFT : READ_SOFT_TINTED, faint));
        out.add(new Rule(SUGGESTED, ENTERED, false, APART_LETTERS, close));
        out.add(new Rule(LINE, LIGHT, false, READ_LINE, faint));
        for (Item fill : FILLS) out.add(new Rule(LOCK, fill, false, READ_MARK, faint));
        for (int i = 0; i < FILLS.length; i++) for (int j = i + 1; j < FILLS.length; j++) out.add(new Rule(FILLS[j], FILLS[i], true, APART_FILLS, close));
        out.add(new Rule(CLUE_TEXT, CLUE_BACKGROUND, false, READ_ENTERED, faint));
        return java.util.Collections.unmodifiableList(out);
    }

    // ----- Values -----

    private final int[] values;
    public final int canvas, light, block, line, entered, suggested, number, selected, answer, trouble, strict, advisory, lock;
    /** Derived from the colors above. Each keeps the offset it has in the standard palette, so the standard values are the 1.0 constants. */
    public final int cursor, selectedBlock, ring, protectedTint, protectedMark;
    /** Marker colors: the hue of each warning tint, strong enough to stand at {@link #READ_MARK} on every fill. */
    public final int troubleMark, strictMark, advisoryMark;
    public final float letterScale, numberScale;
    public final int keyHeightDp, keyGapDp, keyTextSp;
    public final int clueBackground, clueText;
    /** The All clues list as ClueAppearance reads it. */
    public final String clueDensity;
    public final int clueFontSp, clueRowPadDp, clueRowHeightDp;

    // The 1.0 constants the derived colors are anchored to.
    private static final int CURSOR_1_0 = 0xffaf7a16, SELECTED_BLOCK_1_0 = 0xff5b5531, RING_1_0 = 0xff5a6463, PROTECTED_TINT_1_0 = 0xffe2ecf8;

    private Appearance(int[] values, Map<String, ?> prefs) {
        this.values = values;
        canvas = values[CANVAS.index]; light = values[LIGHT.index]; block = values[BLOCK.index]; line = values[LINE.index];
        entered = values[ENTERED.index]; suggested = values[SUGGESTED.index]; number = values[NUMBER.index];
        selected = values[SELECTED.index]; answer = values[ANSWER.index];
        trouble = values[TROUBLE.index]; strict = values[STRICT.index]; advisory = values[ADVISORY.index]; lock = values[LOCK.index];
        cursor = shift(selected, SELECTED.standard, CURSOR_1_0);
        selectedBlock = shift(block, BLOCK.standard, SELECTED_BLOCK_1_0);
        ring = shift(number, NUMBER.standard, RING_1_0);
        protectedTint = shift(light, LIGHT.standard, PROTECTED_TINT_1_0);
        protectedMark = lock;
        troubleMark = marker(trouble); strictMark = marker(strict); advisoryMark = marker(advisory);
        letterScale = values[LETTER_PCT.index] / 100f; numberScale = values[NUMBER_PCT.index] / 100f;
        keyHeightDp = values[KEY_HEIGHT_DP.index]; keyGapDp = values[KEY_GAP_DP.index]; keyTextSp = values[KEY_TEXT_SP.index];
        clueBackground = values[CLUE_BACKGROUND.index]; clueText = values[CLUE_TEXT.index];
        clueDensity = clueDensity(prefs);
        int[] preset = cluePreset(clueDensity);
        clueFontSp = clueNumber(prefs, CLUE_FONT_SP, preset[0], CLUE_FONT_MIN, CLUE_FONT_MAX);
        clueRowPadDp = clueNumber(prefs, CLUE_ROW_PAD_DP, preset[1], CLUE_PAD_MIN, CLUE_PAD_MAX);
        clueRowHeightDp = clueNumber(prefs, CLUE_ROW_HEIGHT_DP, preset[2], CLUE_HEIGHT_MIN, CLUE_HEIGHT_MAX);
    }

    /** The look these preferences ask for. Always usable: see the class comment for the fallbacks. */
    public static Appearance from(Map<String, ?> prefs) {
        int[] values = read(prefs); boolean[] held = held(values);
        for (Item item : ITEMS) if (held[item.index]) values[item.index] = item.standard;
        return new Appearance(values, prefs);
    }

    /** The stored values that are not in use because their set breaks a rule, by item index: the colors of the grid
     * or of the clue views, and the two grid sizes. {@link #from} gives these their standard values, and the
     * Appearance screen holds them back until the set passes. */
    public static boolean[] held(Map<String, ?> prefs) { return held(read(prefs)); }

    private static boolean[] held(int[] values) {
        boolean grid = false, clues = false;
        for (Rule rule : RULES) if (rule.measure(values[rule.a.index], values[rule.b.index]) < rule.least) { if (rule.a.group == GRID) grid = true; else clues = true; }
        final boolean sizes = !sizesFit(values[LETTER_PCT.index], values[NUMBER_PCT.index]);
        boolean[] out = new boolean[ITEMS.length];
        for (Item item : ITEMS) out[item.index] = item.color ? (item.group == GRID ? grid : clues) : sizes && (item == LETTER_PCT || item == NUMBER_PCT);
        return out;
    }

    public static Appearance standard() { return from(null); }

    /** The look exactly as stored, without the fallback for colors that break a rule. Only the preview of the
     * Appearance screen uses it, to show a choice it holds back; every other view reads {@link #from}. */
    public static Appearance unchecked(Map<String, ?> prefs) { return new Appearance(read(prefs), prefs); }

    /** The value of one setting: a color as 0xffRRGGBB, a number as stored. */
    public int value(Item item) { return values[item.index]; }

    /** Height of the command row under the letter keys: 2 dp taller than a key, as in 1.0. */
    public int commandRowDp() { return keyHeightDp + 2; }
    /** Margin left and right of each key in dp: half the gap, as in 1.0 (1 dp at the standard gap of 2). */
    public float keySideGapDp() { return keyGapDp / 2f; }

    private static int[] read(Map<String, ?> prefs) {
        int[] values = new int[ITEMS.length];
        for (Item item : ITEMS) {
            Object stored = prefs == null ? null : prefs.get(item.key);
            if (item.color) { Integer parsed = stored instanceof String ? parse((String) stored) : null; values[item.index] = parsed == null ? item.standard : parsed; }
            else values[item.index] = stored instanceof Integer ? Math.max(item.low, Math.min(item.high, (Integer) stored)) : item.standard;
        }
        return values;
    }

    // ----- Storing, presets and resets -----

    /** What the preferences hold for a value of this setting: "#RRGGBB" for a color, an Integer for a number. */
    public static Object stored(Item item, int value) { return item.color ? hex(value) : (Object) Integer.valueOf(value); }

    /** A change to the preferences: key to new value, where null removes the key. */
    public static Map<String, Object> change(Item item, int value) {
        Map<String, Object> out = new LinkedHashMap<>(); out.put(item.key, stored(item, item.color ? value : Math.max(item.low, Math.min(item.high, value)))); return out;
    }

    /** The preferences after a change, as a new snapshot. */
    public static Map<String, Object> applied(Map<String, ?> prefs, Map<String, Object> changes) {
        Map<String, Object> out = new HashMap<>();
        if (prefs != null) out.putAll(prefs);
        for (Map.Entry<String, Object> change : changes.entrySet()) { if (change.getValue() == null) out.remove(change.getKey()); else out.put(change.getKey(), change.getValue()); }
        return out;
    }

    public static final String STANDARD = "standard", HIGH_CONTRAST = "contrast";
    public static final String[] PRESETS = { STANDARD, HIGH_CONTRAST };
    public static String presetLabel(String preset) { return HIGH_CONTRAST.equals(preset) ? "High contrast" : "Standard"; }

    /** The high-contrast colors: black on white, saturated tints, one hue per state. */
    private static final int[][] CONTRAST_COLORS = {
        { CANVAS.index, 0xffffff }, { LIGHT.index, 0xffffff }, { BLOCK.index, 0x000000 }, { LINE.index, 0x000000 },
        { ENTERED.index, 0x000000 }, { SUGGESTED.index, 0x595959 }, { NUMBER.index, 0x000000 },
        { SELECTED.index, 0xffd400 }, { ANSWER.index, 0xb3e5fc }, { TROUBLE.index, 0xffc4b8 }, { STRICT.index, 0xf3b6e6 }, { ADVISORY.index, 0xfff59d },
        { LOCK.index, 0x0d47a1 }, { CLUE_BACKGROUND.index, 0xffffff }, { CLUE_TEXT.index, 0x000000 } };

    /** Every color of a preset, as 0xffRRGGBB by item index (sizes are not part of a preset). */
    public static int[] presetColors(String preset) {
        int[] out = new int[ITEMS.length];
        for (Item item : ITEMS) out[item.index] = item.standard;
        if (HIGH_CONTRAST.equals(preset)) for (int[] pair : CONTRAST_COLORS) out[pair[0]] = 0xff000000 | pair[1];
        return out;
    }

    /** Choosing a preset sets every color and leaves the sizes alone. The standard preset removes the color keys. */
    public static Map<String, Object> presetChange(String preset) {
        Map<String, Object> out = new LinkedHashMap<>(); int[] colors = presetColors(preset);
        for (Item item : ITEMS) if (item.color) out.put(item.key, STANDARD.equals(preset) ? null : hex(colors[item.index]));
        return out;
    }

    /** The preset whose colors are all in use, or null when the colors are a custom mix. */
    public String preset() {
        for (String name : PRESETS) {
            int[] colors = presetColors(name); boolean same = true;
            for (Item item : ITEMS) if (item.color && colors[item.index] != values[item.index]) same = false;
            if (same) return name;
        }
        return null;
    }

    /** Reset one view: removes its keys. For the clue views that includes the All clues list keys. */
    public static Map<String, Object> resetChange(int group) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Item item : ITEMS) if (item.group == group) out.put(item.key, null);
        if (group == CLUES) for (String key : CLUE_KEYS) out.put(key, null);
        return out;
    }

    public static Map<String, Object> resetAllChange() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int group = 0; group < GROUPS.length; group++) out.putAll(resetChange(group));
        return out;
    }

    /** True when a view has nothing stored, so its reset would change nothing. */
    public static boolean untouched(Map<String, ?> prefs, int group) {
        if (prefs == null) return true;
        for (String key : resetChange(group).keySet()) if (prefs.containsKey(key)) return false;
        return true;
    }

    // ----- Validation -----

    /** Every rule the stored colors and sizes break, as short reasons; empty when they are usable. A stored
     * value that is ignored (wrong type, malformed) counts as the standard value. */
    public static List<String> problems(Map<String, ?> prefs) {
        int[] values = read(prefs); List<String> out = new ArrayList<>();
        for (Rule rule : RULES) if (rule.measure(values[rule.a.index], values[rule.b.index]) < rule.least) out.add(rule.reason());
        if (!sizesFit(values[LETTER_PCT.index], values[NUMBER_PCT.index])) out.add(SIZE_REASON);
        return out;
    }

    /** The first broken rule as a short reason, or null. The Appearance screen refuses a change with it. */
    public static String problem(Map<String, ?> prefs) { List<String> all = problems(prefs); return all.isEmpty() ? null : all.get(0); }


    // ----- The All clues list, read as ClueAppearance reads it -----

    /** The stored density; else the 1.0 Compact switch (on is Dense, off is Normal); else Dense. */
    public static String clueDensity(Map<String, ?> prefs) {
        if (prefs == null) return DENSE;
        Object stored = prefs.get(CLUE_DENSITY);
        if (stored instanceof String) for (String known : DENSITIES) if (known.equals(stored)) return known;
        Object compact = prefs.get(CLUE_LEGACY_COMPACT);
        if (compact instanceof Boolean) return (Boolean) compact ? DENSE : NORMAL;
        return DENSE;
    }

    /** Text size in sp, padding above and below the text in dp, and least one-line row height in dp. */
    public static int[] cluePreset(String density) { return ClueAppearance.preset(density); }

    public static String densityLabel(String density) { return ROOMY.equals(density) ? "Roomy" : NORMAL.equals(density) ? "Normal" : "Dense"; }

    private static int clueNumber(Map<String, ?> prefs, String key, int preset, int low, int high) {
        Object value = prefs == null ? null : prefs.get(key);
        if (!(value instanceof Number)) return preset;
        double v = ((Number) value).doubleValue();
        if (Double.isNaN(v)) return preset;
        return (int) Math.max(low, Math.min(high, Math.round(v)));
    }

    /** Choosing a density writes it and removes the custom spacing, so the choice always shows; a custom text size stays. */
    public static Map<String, Object> densityChange(String density) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(CLUE_DENSITY, ROOMY.equals(density) ? ROOMY : NORMAL.equals(density) ? NORMAL : DENSE); out.put(CLUE_ROW_PAD_DP, null); out.put(CLUE_ROW_HEIGHT_DP, null);
        return out;
    }

    /** A custom text size, padding or row height of the All clues list, kept inside the range of its key. */
    public static Map<String, Object> clueChange(String key, int value) {
        int low = CLUE_FONT_SP.equals(key) ? CLUE_FONT_MIN : CLUE_ROW_PAD_DP.equals(key) ? CLUE_PAD_MIN : CLUE_HEIGHT_MIN;
        int high = CLUE_FONT_SP.equals(key) ? CLUE_FONT_MAX : CLUE_ROW_PAD_DP.equals(key) ? CLUE_PAD_MAX : CLUE_HEIGHT_MAX;
        if (!CLUE_FONT_SP.equals(key) && !CLUE_ROW_PAD_DP.equals(key) && !CLUE_ROW_HEIGHT_DP.equals(key)) throw new IllegalArgumentException("Not a clue list size: " + key);
        Map<String, Object> out = new LinkedHashMap<>(); out.put(key, Integer.valueOf(Math.max(low, Math.min(high, value)))); return out;
    }

    // ----- Color arithmetic -----

    /** "#RRGGBB" exactly: a number sign and six hexadecimal digits. Null for anything else. */
    public static Integer parse(String text) {
        if (text == null || text.length() != 7 || text.charAt(0) != '#') return null;
        int value = 0;
        for (int i = 1; i < 7; i++) {
            char c = text.charAt(i);
            int digit = c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
            if (digit < 0) return null;
            value = value << 4 | digit;
        }
        return 0xff000000 | value;
    }

    public static String hex(int color) {
        String digits = Integer.toHexString(color & 0xffffff).toUpperCase(java.util.Locale.ROOT);
        return "#000000".substring(0, 7 - digits.length()) + digits;
    }

    public static int red(int color) { return color >> 16 & 255; }
    public static int green(int color) { return color >> 8 & 255; }
    public static int blue(int color) { return color & 255; }
    public static int rgb(int red, int green, int blue) { return 0xff000000 | clamp(red) << 16 | clamp(green) << 8 | clamp(blue); }
    private static int clamp(int channel) { return Math.max(0, Math.min(255, channel)); }

    private static double linear(int channel) { double v = channel / 255.0; return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    /** WCAG 2 relative luminance, 0 (black) to 1 (white). */
    public static double luminance(int color) { return 0.2126 * linear(red(color)) + 0.7152 * linear(green(color)) + 0.0722 * linear(blue(color)); }

    /** WCAG 2 contrast ratio, 1 (the same) to 21 (black on white). */
    public static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double labCurve(double t) { return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116; }

    /** CIE76 color difference in L*a*b* (D65): about 2 is just noticeable, 100 is black against white. Two pale tints of
     * different hue have a contrast ratio near 1, so fills are told apart with this instead. */
    public static double difference(int a, int b) {
        double[] p = lab(a), q = lab(b);
        return Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
    }

    private static double[] lab(int color) {
        double r = linear(red(color)), g = linear(green(color)), b = linear(blue(color));
        double x = labCurve((0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047), y = labCurve(0.2126729 * r + 0.7151522 * g + 0.0721750 * b), z = labCurve((0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883);
        return new double[] { 116 * y - 16, 500 * (x - y), 200 * (y - z) };
    }

    /** The color that stands to this one as toStandard stands to fromStandard: the same offset per channel. */
    static int shift(int color, int fromStandard, int toStandard) {
        return rgb(red(color) + red(toStandard) - red(fromStandard), green(color) + green(toStandard) - green(fromStandard), blue(color) + blue(toStandard) - blue(fromStandard));
    }

    static int blend(int from, int to, float amount) {
        return rgb(Math.round(red(from) + (red(to) - red(from)) * amount), Math.round(green(from) + (green(to) - green(from)) * amount), Math.round(blue(from) + (blue(to) - blue(from)) * amount));
    }

    private static final float SHADE_SATURATION = .85f, SHADE_VALUE = .75f;

    /** A tint's hue as a strong shade (saturation .85, value .75). A gray tint gives a gray. */
    static int shade(int tint) {
        int r = red(tint), g = green(tint), b = blue(tint), max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float top = SHADE_VALUE * 255f;
        if (max - min < 3) return rgb(Math.round(top), Math.round(top), Math.round(top));
        float span = max - min, hue = max == r ? ((g - b) / span + 6) % 6 : max == g ? (b - r) / span + 2 : (r - g) / span + 4;
        float low = top * (1 - SHADE_SATURATION), mid = low + (top - low) * (1 - Math.abs(hue % 2 - 1));
        int t = Math.round(top), l = Math.round(low), m = Math.round(mid);
        switch ((int) hue) {
            case 0: return rgb(t, m, l);
            case 1: return rgb(m, t, l);
            case 2: return rgb(l, t, m);
            case 3: return rgb(l, m, t);
            case 4: return rgb(m, l, t);
            default: return rgb(t, l, m);
        }
    }

    /** The color of a warning marker: the tint's strong shade, moved toward the entered-letter color only as far
     * as it takes to stand at {@link #READ_MARK} on every fill. The entered-letter color itself always does. */
    private int marker(int tint) {
        int strong = shade(tint);
        for (int step = 0; step < 10; step++) {
            int candidate = blend(strong, entered, step / 10f);
            if (leastContrast(candidate) >= READ_MARK) return candidate;
        }
        return entered;
    }

    /** A status or accent color of the clue and review views, readable on the chosen background: the color itself
     * where it is as readable as it is on the standard background (4.5 to 1 is always enough), else moved toward
     * the text color as far as that takes. With the standard colors every color comes back unchanged. */
    public int clueTint(int color) {
        final double least = Math.min(READ_ENTERED, contrast(color, CLUE_BACKGROUND.standard));
        for (int step = 0; step < 10; step++) {
            int candidate = blend(color, clueText, step / 10f);
            if (contrast(candidate, clueBackground) >= least) return candidate;
        }
        return clueText;
    }

    /** A surface of the clue and review views (a card, a chip, a divider) for the chosen background: it keeps the
     * offset the standard surface has from the standard background, so the standard look comes back unchanged. */
    public int clueSurface(int standard) { return shift(clueBackground, 0xff000000 | CLUE_BACKGROUND.standard, standard); }

    /** A translucent wash of a clue view color (a hairline, a hint, the marked row): the color at this alpha. */
    public static int wash(int color, int alpha) { return (color & 0x00ffffff) | alpha << 24; }

    /** The look saved in the app's preferences. */
    public static Appearance of(android.content.Context context) { return from(context.getSharedPreferences("studio", 0).getAll()); }

    /** The lowest contrast of a color against every fill a square can have. */
    public double leastContrast(int color) {
        double least = contrast(color, light);
        for (int fill : new int[] { answer, selected, trouble, strict, advisory, protectedTint }) least = Math.min(least, contrast(color, fill));
        return least;
    }
}
