package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Appearance settings and the grid's cell-state table: the standard values equal the 1.0 constants,
 * values survive the preferences, bad stored values fall back, every validation rule refuses and
 * accepts at its threshold, the rule between letter size and number size, presets and resets, and
 * what every combination of square states shows and where.
 * Pure Java: no view is created and no Android method is called.
 */
public final class AppearanceTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static int rgb(int r, int g, int b) { return 0xff000000 | r << 16 | g << 8 | b; }
    private static boolean near(double a, double b, double tolerance) { return Math.abs(a - b) <= tolerance; }
    private static Map<String, Object> map(Object... pairs) { Map<String, Object> m = new HashMap<>(); for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]); return m; }
    /** The preferences one setting is tried in. The largest clue numbers need the smallest letters, so the number size is tried with those. */
    private static Map<String, Object> room(Appearance.Item item) { return item == Appearance.NUMBER_PCT ? map(Appearance.LETTER_PCT.key, Appearance.LETTER_PCT.low) : new HashMap<String, Object>(); }
    private static Map<String, Object> with(Appearance.Item item, Object value) { Map<String, Object> m = room(item); m.put(item.key, value); return m; }

    public static void main(String[] args) {
        standardValues();
        colorArithmetic();
        storage();
        badValues();
        rules();
        sizes();
        presets();
        resets();
        clueList();
        clueTints();
        cellTable();
        geometry();
        descriptions();
        System.out.println("PASS AppearanceTest: " + assertions + " assertions");
    }

    // ----- The standard look is the 1.0 look -----

    private static void standardValues() {
        Appearance a = Appearance.standard();
        // GridView.onDraw at 1.0.0 (source c979d6e): every Color.rgb literal, by the state it painted.
        check(a.light == rgb(255, 255, 255), "Light squares are white");
        check(a.block == rgb(25, 43, 47), "Blocks keep the 1.0 color");
        check(a.trouble == rgb(255, 229, 224), "Trouble keeps the 1.0 tint");
        check(a.protectedTint == rgb(226, 236, 248), "The repair preview keeps the 1.0 tint");
        check(a.answer == rgb(224, 239, 232), "The selected answer keeps the 1.0 tint");
        check(a.selectedBlock == rgb(91, 85, 49), "A selected block keeps the 1.0 color");
        check(a.selected == rgb(242, 211, 132), "The selected square keeps the 1.0 color");
        check(a.number == rgb(40, 61, 60), "Clue numbers keep the 1.0 color");
        check(a.entered == rgb(16, 42, 45), "Entered letters keep the 1.0 color");
        check(a.suggested == rgb(111, 129, 133), "Suggested letters keep the 1.0 color");
        check(a.protectedMark == rgb(52, 92, 140), "The repair preview mark keeps the 1.0 color");
        check(a.ring == rgb(90, 100, 99), "Circles keep the 1.0 color");
        check(a.line == rgb(41, 56, 59), "Grid lines keep the 1.0 color");
        check(a.cursor == rgb(175, 122, 22), "The selection outline keeps the 1.0 color");
        // The grid had no background of its own: it showed MainActivity's PAPER.
        check(a.canvas == rgb(244, 245, 241), "The canvas is the 1.0 screen background");
        check(a.letterScale == 1f && a.numberScale == 1f, "Letters and numbers have the 1.0 size");
        // The 1.0 geometry factors of GridView.onDraw.
        check(GridLook.NUMBER_SIZE == .26f && GridLook.NUMBER_LEFT == .06f && GridLook.NUMBER_BASELINE == .28f && GridLook.NUMBER_MIN_PX == 7f, "Clue number geometry is 1.0's");
        check(GridLook.LETTER_SIZE == .61f && GridLook.REBUS_SIZE == .35f && GridLook.LONG_SIZE == .25f && GridLook.LETTER_BASELINE == .78f && GridLook.LETTER_FIT == .9f, "Letter geometry is 1.0's");
        check(GridLook.REBUS_SHORT == 3 && GridLook.ONE_LINE == 4 && GridLook.ROWS == 3 && GridLook.ROW_BASELINE == .43f && GridLook.ROW_PITCH == .24f, "Rebus rows are 1.0's");
        check(GridLook.RING_INSET == .06f && GridLook.RING_STROKE == .025f && GridLook.RING_MIN_PX == 1f, "Circle geometry is 1.0's");
        check(GridLook.PROTECTED_SIZE == .22f && GridLook.PROTECTED_INSET == .05f, "Repair preview mark geometry is 1.0's");
        check(GridLook.CURSOR_STROKE == .065f && GridLook.CURSOR_MIN_PX == 2f && GridLook.CURSOR_INSET_PX == 1f, "Selection outline geometry is 1.0's");
        check(GridLook.LINE_DIVISOR == 40f && GridLook.LINE_MIN_PX == 1f && GridLook.MARGIN_PX == 8f, "Grid lines and margin are 1.0's");
        // A standard-size letter and number sit exactly where 1.0 drew them: the size terms vanish at 100 percent.
        check(GridLook.LETTER_SIZE * GridLook.CAP * (a.letterScale - 1) / 2 == 0f && GridLook.NUMBER_SIZE * GridLook.CAP * (a.numberScale - 1) == 0f, "Standard sizes do not move a baseline");
        // MainActivity.buildUi at 1.0.0: key LayoutParams(0, dp(40), 1), margins (dp(1), dp(2), dp(1), dp(2)), setTextSize(17), command row dp(42).
        check(a.keyHeightDp == 40 && a.keyTextSp == 17 && a.keyGapDp == 2 && a.keySideGapDp() == 1f && a.commandRowDp() == 42, "The keys have the 1.0 size and spacing");
        // ClueListView, ClueEditorView and QualityScreen at 1.0.0: PAPER 0xfff4f5f1 and INK 0xff132d32.
        check(a.clueBackground == 0xfff4f5f1 && a.clueText == 0xff132d32, "Clue and review views keep the 1.0 colors");
        check(Appearance.STANDARD.equals(a.preset()), "Nothing stored is the standard preset");
        check(Appearance.problems(null).isEmpty() && Appearance.problems(new HashMap<String, Object>()).isEmpty() && Appearance.problem(null) == null, "The standard colors pass every rule");
        for (Appearance.Item item : Appearance.ITEMS) {
            check(a.value(item) == item.standard, "Standard value of " + item.key);
            check(item.color || item.low <= item.standard && item.standard <= item.high && item.step > 0, "Range of " + item.key);
            check(Appearance.ITEMS[item.index] == item, "Index of " + item.key);
        }
        check(Appearance.ITEMS.length == 20, "Thirteen grid colors, two grid sizes, three key sizes and two clue colors");
    }

    // ----- Contrast and color difference -----

    private static void colorArithmetic() {
        int white = rgb(255, 255, 255), black = rgb(0, 0, 0);
        check(Appearance.luminance(white) == 1.0 && Appearance.luminance(black) == 0.0, "Luminance runs from 0 to 1");
        check(near(Appearance.contrast(white, black), 21.0, 1e-9) && Appearance.contrast(black, white) == Appearance.contrast(white, black), "Black on white is 21 to 1, either way round");
        check(Appearance.contrast(rgb(10, 200, 30), rgb(10, 200, 30)) == 1.0, "A color has no contrast with itself");
        // The well-known WCAG boundary: #767676 on white passes 4.5 to 1 and #777777 does not.
        check(Appearance.contrast(rgb(0x76, 0x76, 0x76), white) >= 4.5 && Appearance.contrast(rgb(0x77, 0x77, 0x77), white) < 4.5, "The WCAG 4.5 boundary gray");
        check(near(Appearance.contrast(rgb(0x76, 0x76, 0x76), white), 4.54, 0.01), "#767676 on white is 4.54 to 1");
        check(near(Appearance.difference(white, black), 100.0, 1e-3) && Appearance.difference(white, white) == 0.0, "Color difference runs from 0 to 100 on grays");
        check(near(Appearance.difference(rgb(119, 119, 119), black), 50.03, 0.05), "Middle gray has lightness 50");
        check(near(Appearance.difference(rgb(255, 0, 0), black), 117.3, 0.2), "Pure red is L 53.2, a 80.1, b 67.2");
        // Two pale tints of different hue: nearly no contrast, clearly different. This is why fills use the difference.
        Appearance a = Appearance.standard();
        check(Appearance.contrast(a.trouble, a.answer) < 1.05 && Appearance.difference(a.trouble, a.answer) > 14, "Trouble and the selected answer differ in hue, not lightness");
        check(Appearance.red(0xff123456) == 0x12 && Appearance.green(0xff123456) == 0x34 && Appearance.blue(0xff123456) == 0x56 && Appearance.rgb(0x12, 0x34, 0x56) == 0xff123456, "Channels");
        check(Appearance.rgb(-5, 300, 128) == rgb(0, 255, 128), "Channels are kept in range");
        check(Appearance.shift(rgb(10, 20, 30), rgb(100, 100, 100), rgb(90, 120, 100)) == rgb(0, 40, 30), "A derived color keeps its offset");
        check(Appearance.blend(black, white, 0f) == black && Appearance.blend(black, white, 1f) == white && Appearance.blend(black, white, .5f) == rgb(128, 128, 128), "Blend");
        check(Appearance.shade(rgb(200, 200, 200)) == rgb(191, 191, 191), "A gray tint gives a gray shade");
        check(Appearance.shade(rgb(255, 229, 224)) == rgb(191, 55, 29), "The 1.0 trouble tint gives a brick red");
        int[][] hues = { { 255, 200, 200 }, { 255, 255, 200 }, { 200, 255, 200 }, { 200, 255, 255 }, { 200, 200, 255 }, { 255, 200, 255 } };
        int[][] strong = { { 191, 29, 29 }, { 191, 191, 29 }, { 29, 191, 29 }, { 29, 191, 191 }, { 29, 29, 191 }, { 191, 29, 191 } };
        for (int k = 0; k < hues.length; k++) check(Appearance.shade(rgb(hues[k][0], hues[k][1], hues[k][2])) == rgb(strong[k][0], strong[k][1], strong[k][2]), "Shade keeps the hue, sector " + k);
    }

    // ----- Storing and reading back -----

    private static void storage() {
        String[] good = { "#000000", "#ffffff", "#FFFFFF", "#1a2B3c", "#09AFaf" };
        int[] parsed = { rgb(0, 0, 0), rgb(255, 255, 255), rgb(255, 255, 255), rgb(0x1a, 0x2b, 0x3c), rgb(0x09, 0xaf, 0xaf) };
        for (int k = 0; k < good.length; k++) check(Appearance.parse(good[k]) != null && Appearance.parse(good[k]) == parsed[k], "Parses " + good[k]);
        String[] bad = { null, "", "#", "#12345", "#1234567", "123456", "1234567", "#12345G", " #123456", "#123456 ", "#12 456", "0x123456", "#-12345", "#+12345", "#１２３４５６", "red", "#FFF", "#ff00ff00", "ff0000" };
        for (String text : bad) check(Appearance.parse(text) == null, "Refuses " + text);
        check(Appearance.hex(rgb(0, 0, 0)).equals("#000000") && Appearance.hex(rgb(0, 0, 10)).equals("#00000A") && Appearance.hex(rgb(255, 229, 224)).equals("#FFE5E0") && Appearance.hex(0x00abcdef).equals("#ABCDEF"), "Colors are written as #RRGGBB");
        for (int color : new int[] { rgb(0, 0, 0), rgb(1, 2, 3), rgb(255, 255, 255), rgb(16, 42, 45), rgb(0, 255, 0) }) check(Appearance.parse(Appearance.hex(color)) == color, "Color text round trip");

        // Every setting, one at a time: written the way the screen writes it, read back unchanged.
        for (Appearance.Item item : Appearance.ITEMS) {
            if (item.color) {
                // A small move keeps every rule satisfied, so the value is used as stored.
                int moved = rgb(Appearance.red(item.standard), Appearance.green(item.standard) > 128 ? Appearance.green(item.standard) - 2 : Appearance.green(item.standard) + 2, Appearance.blue(item.standard));
                Object stored = Appearance.stored(item, moved);
                check(stored instanceof String && ((String) stored).matches("#[0-9A-F]{6}"), "A color is stored as text: " + item.key);
                Map<String, Object> prefs = Appearance.applied(null, Appearance.change(item, moved));
                check(prefs.size() == 1 && stored.equals(prefs.get(item.key)), "One key is written: " + item.key);
                check(Appearance.problems(prefs).isEmpty(), "A small move passes the rules: " + item.key);
                Appearance a = Appearance.from(prefs);
                check(a.value(item) == moved, "Round trip of " + item.key);
                for (Appearance.Item other : Appearance.ITEMS) check(other == item || a.value(other) == other.standard, "Nothing else moves with " + item.key);
                check(a.preset() == null, "A moved color is a custom mix: " + item.key);
            } else {
                for (int value : new int[] { item.low, item.standard, item.high, (item.low + item.high) / 2 }) {
                    Object stored = Appearance.stored(item, value);
                    check(stored instanceof Integer, "A number is stored as an Integer: " + item.key);
                    Map<String, Object> prefs = Appearance.applied(room(item), Appearance.change(item, value));
                    check(Appearance.problems(prefs).isEmpty() && Appearance.from(prefs).value(item) == value, "Round trip of " + item.key + " at " + value);
                    check(Appearance.STANDARD.equals(Appearance.from(prefs).preset()), "A size is not part of a preset: " + item.key);
                }
                // A change is kept inside the range when it is made, and again when it is read.
                check(Integer.valueOf(item.low).equals(Appearance.change(item, item.low - 50).get(item.key)) && Integer.valueOf(item.high).equals(Appearance.change(item, item.high + 50).get(item.key)), "A change stays in range: " + item.key);
                check(Appearance.from(with(item, item.low - 1)).value(item) == item.low && Appearance.from(with(item, Integer.MIN_VALUE)).value(item) == item.low, "Below the range is the lower bound: " + item.key);
                check(Appearance.from(with(item, item.high + 1)).value(item) == item.high && Appearance.from(with(item, Integer.MAX_VALUE)).value(item) == item.high, "Above the range is the upper bound: " + item.key);
                check((item.high - item.low) % item.step == 0 && (item.standard - item.low) % item.step == 0, "The steps of " + item.key + " reach both ends and the standard value");
            }
        }
        Appearance sized = Appearance.from(map("gridLetterPct", 110, "gridNumberPct", 75, "keyHeightDp", 48, "keyGapDp", 3, "keyTextSp", 20));
        check(sized.letterScale == 1.1f && sized.numberScale == .75f && sized.keyHeightDp == 48 && sized.commandRowDp() == 50 && sized.keyGapDp == 3 && sized.keySideGapDp() == 1.5f && sized.keyTextSp == 20, "Sizes reach the fields the views read");
        // applied() never changes the snapshot it was given.
        Map<String, Object> before = map("gridLight", "#FFFFFF", "other", 7);
        Map<String, Object> after = Appearance.applied(before, Appearance.resetChange(Appearance.GRID));
        check(before.size() == 2 && after.size() == 1 && Integer.valueOf(7).equals(after.get("other")), "A change gives a new snapshot");
    }

    // ----- Stored values of the wrong type, malformed or out of range -----

    private static void badValues() {
        Object[] wrongColor = { 0xff112233, 0x112233L, 1.5f, true, "112233", "#12345", "#GGGGGG", "", "blue", new Object() };
        Object[] wrongNumber = { "40", "#000000", 40L, 40.0f, 40.0, true, new Object() };
        for (Appearance.Item item : Appearance.ITEMS) {
            for (Object wrong : item.color ? wrongColor : wrongNumber) {
                Map<String, Object> prefs = map(item.key, wrong);
                check(Appearance.from(prefs).value(item) == item.standard, "A bad stored value falls back: " + item.key + " = " + wrong);
                check(Appearance.problems(prefs).isEmpty(), "An ignored value breaks no rule: " + item.key);
            }
            Map<String, Object> nothing = new HashMap<>(); nothing.put(item.key, null);
            check(Appearance.from(nothing).value(item) == item.standard, "A null stored value falls back: " + item.key);
        }
        // Unknown keys and the other settings of the app are ignored.
        check(Appearance.STANDARD.equals(Appearance.from(map("advancedFill", true, "gridUnknown", "#000000", "banned", new java.util.HashSet<String>())).preset()), "Other keys do not matter");

        // Colors that break a rule as a set are ignored as a set; sizes and the other views are kept.
        Map<String, Object> unreadable = map("gridEntered", "#FFFFFF", "gridAnswer", "#DDEEFF", "gridLetterPct", 110, "keyHeightDp", 44, "clueText", "#000000");
        check(!Appearance.problems(unreadable).isEmpty() && Appearance.problem(unreadable).equals("Entered too faint on Squares"), "White letters on white squares are refused");
        Appearance safe = Appearance.from(unreadable);
        check(safe.entered == Appearance.ENTERED.standard && safe.answer == Appearance.ANSWER.standard, "An unreadable grid falls back to the standard grid colors");
        check(safe.letterScale == 1.1f && safe.keyHeightDp == 44 && safe.clueText == rgb(0, 0, 0), "Sizes and the clue colors are kept");
        Map<String, Object> clueless = map("clueText", "#F4F5F1", "gridAnswer", "#DDEEFF");
        check(Appearance.problem(clueless).equals("Text too faint on Background"), "Clue text in the background color is refused");
        Appearance kept = Appearance.from(clueless);
        check(kept.clueText == Appearance.CLUE_TEXT.standard && kept.clueBackground == Appearance.CLUE_BACKGROUND.standard && kept.answer == rgb(0xdd, 0xee, 0xff), "Unreadable clue colors fall back; the grid colors are kept");
        for (Appearance bad : new Appearance[] { safe, kept }) for (Appearance.Rule rule : Appearance.RULES) check(rule.measure(bad.value(rule.a), bad.value(rule.b)) >= rule.least, "The look in use always passes " + rule.reason());

        // The Appearance screen holds back the colors of the view that breaks a rule, and only those.
        boolean[] gridHeld = Appearance.held(unreadable), clueHeld = Appearance.held(clueless), noneHeld = Appearance.held(null), emptyHeld = Appearance.held(new HashMap<String, Object>());
        for (Appearance.Item item : Appearance.ITEMS) {
            check(gridHeld[item.index] == (item.color && item.group == Appearance.GRID), "Only the grid colors are held back: " + item.key);
            check(clueHeld[item.index] == (item.color && item.group == Appearance.CLUES), "Only the clue colors are held back: " + item.key);
            check(!noneHeld[item.index] && !emptyHeld[item.index], "A standard value is never held back: " + item.key);
        }
        check(gridHeld.length == Appearance.ITEMS.length, "One answer per setting");
        for (Appearance.Rule rule : Appearance.RULES) check(rule.a.group == rule.b.group && rule.a.group != Appearance.KEYBOARD, "A rule stays inside one view: " + rule.reason());
        // Its preview shows the refused choice as it is; nothing else reads the unchecked look.
        Appearance shown = Appearance.unchecked(unreadable);
        check(shown.entered == rgb(255, 255, 255) && shown.answer == rgb(0xdd, 0xee, 0xff) && shown.letterScale == 1.1f && shown.keyHeightDp == 44, "The unchecked look keeps a refused color");
        check(Appearance.unchecked(clueless).clueText == rgb(0xf4, 0xf5, 0xf1), "The unchecked look keeps a refused clue color");
        for (Appearance.Item item : Appearance.ITEMS) {
            check(Appearance.unchecked(null).value(item) == item.standard, "Unchecked standard value of " + item.key);
            for (Object wrong : item.color ? wrongColor : wrongNumber) check(Appearance.unchecked(map(item.key, wrong)).value(item) == item.standard, "The unchecked look still ignores a bad stored value: " + item.key);
        }
        Map<String, Object> custom = map("gridSelected", "#FFE08A", "gridLetterPct", 500, "clueDensity", "roomy");
        Appearance checked = Appearance.from(custom), free = Appearance.unchecked(custom);
        for (Appearance.Item item : Appearance.ITEMS) check(checked.value(item) == free.value(item), "A usable choice reads the same both ways: " + item.key);
        check(free.cursor == checked.cursor && free.troubleMark == checked.troubleMark && free.clueDensity.equals("roomy") && free.clueRowHeightDp == 48 && free.letterScale == 1.1f, "Derived values and the clue list read the same both ways");
    }

    // ----- Every validation rule, both ways -----

    private static Appearance.Rule rule(Appearance.Item a, Appearance.Item b) {
        Appearance.Rule found = null;
        for (Appearance.Rule rule : Appearance.RULES) if (rule.a == a && rule.b == b) { check(found == null, "One rule per pair: " + rule.reason()); found = rule; }
        check(found != null, "There is a rule for " + a.label + " and " + b.label);
        return found;
    }

    private static void rules() {
        Appearance.Item[] fills = { Appearance.LIGHT, Appearance.ANSWER, Appearance.SELECTED, Appearance.TROUBLE, Appearance.STRICT, Appearance.ADVISORY };
        // The rules the assignment names, with their thresholds.
        check(!rule(Appearance.ENTERED, Appearance.LIGHT).difference && rule(Appearance.ENTERED, Appearance.LIGHT).least == 4.5, "Entered letters on light squares: 4.5 to 1");
        check(rule(Appearance.SUGGESTED, Appearance.LIGHT).least == 3.0 && rule(Appearance.NUMBER, Appearance.LIGHT).least == 3.0, "Suggested letters and numbers on light squares: 3 to 1");
        check(rule(Appearance.BLOCK, Appearance.LIGHT).least == 3.0 && !rule(Appearance.BLOCK, Appearance.LIGHT).difference, "Blocks against light squares: 3 to 1");
        check(rule(Appearance.CLUE_TEXT, Appearance.CLUE_BACKGROUND).least == 4.5, "Clue text: 4.5 to 1");
        check(rule(Appearance.SUGGESTED, Appearance.ENTERED).least == 2.0 && rule(Appearance.LINE, Appearance.LIGHT).least == 1.5, "Suggested against entered letters, and lines on squares");
        int pairs = 0;
        for (Appearance.Item fill : fills) {
            // Letters, numbers and the padlock must be readable on every fill they can sit on, not only on a plain square.
            check(rule(Appearance.ENTERED, fill).least == 4.5, "Entered letters on " + fill.label);
            check(rule(Appearance.SUGGESTED, fill).least == (fill == Appearance.LIGHT ? 3.0 : 2.5) && rule(Appearance.NUMBER, fill).least == (fill == Appearance.LIGHT ? 3.0 : 2.5), "Suggested letters and numbers on " + fill.label);
            check(rule(Appearance.LOCK, fill).least == 3.0, "The padlock on " + fill.label);
        }
        // Selection, trouble and repeat fills are told apart from the plain square and from each other.
        for (int i = 0; i < fills.length; i++) for (int j = i + 1; j < fills.length; j++) { Appearance.Rule r = rule(fills[j], fills[i]); check(r.difference && r.least == 8.0, "Fills apart: " + r.reason()); pairs++; }
        check(pairs == 15 && Appearance.RULES.size() == 1 + 6 * 4 + 2 + 15 + 1, "Every rule is accounted for: " + Appearance.RULES.size());

        for (Appearance.Rule r : Appearance.RULES) {
            String reason = r.reason();
            check(reason.equals(r.a.label + (r.difference || r.a == Appearance.BLOCK || r.b == Appearance.ENTERED ? " too close to " : " too faint on ") + r.b.label), "Reason wording: " + reason);
            check(reason.length() <= 36 && reason.indexOf('.') < 0 && reason.indexOf('\n') < 0, "A reason is short: " + reason);
            int from = r.b.standard, to = Appearance.contrast(from, rgb(0, 0, 0)) > Appearance.contrast(from, rgb(255, 255, 255)) ? rgb(0, 0, 0) : rgb(255, 255, 255);
            // Refused: the first color made equal to the second.
            Map<String, Object> same = map(r.a.key, Appearance.hex(from));
            check(r.measure(from, from) < r.least && Appearance.problems(same).contains(reason), "Refused when equal: " + reason);
            check(Appearance.problem(same) != null && Appearance.problem(same).equals(Appearance.problems(same).get(0)), "The first broken rule is the one reported: " + reason);
            // Walk the first color away from the second until the rule is met: the step before is refused, this step is accepted.
            int accepted = -1;
            for (int step = 1; step <= 255 && accepted < 0; step++) if (r.measure(Appearance.blend(from, to, step / 255f), from) >= r.least) accepted = step;
            check(accepted > 1, "The rule can be met and is not trivial: " + reason);
            int justEnough = Appearance.blend(from, to, accepted / 255f), notEnough = Appearance.blend(from, to, (accepted - 1) / 255f);
            check(!Appearance.problems(map(r.a.key, Appearance.hex(justEnough))).contains(reason), "Accepted at the threshold: " + reason);
            check(Appearance.problems(map(r.a.key, Appearance.hex(notEnough))).contains(reason), "Refused just under the threshold: " + reason);
            // The measure does not depend on which color is named first.
            check(r.measure(justEnough, from) == r.measure(from, justEnough), "Symmetric: " + reason);
        }
        // What the screen does with a refusal: the candidate is checked as a whole before anything is written.
        Map<String, Object> stored = Appearance.applied(null, Appearance.presetChange(Appearance.HIGH_CONTRAST));
        Map<String, Object> candidate = Appearance.applied(stored, Appearance.change(Appearance.SUGGESTED, rgb(0xee, 0xee, 0xee)));
        check("Suggested too faint on Squares".equals(Appearance.problem(candidate)) && Appearance.problem(stored) == null, "A change is judged against the colors already chosen");
    }

    // ----- The one rule between sizes: a clue number ends above the letter -----

    private static void sizes() {
        final Appearance.Item letters = Appearance.LETTER_PCT, numbers = Appearance.NUMBER_PCT;
        // The largest clue number each letter size leaves room for, in percent. A larger number needs a smaller letter.
        int[][] largest = { { 75, 140 }, { 80, 135 }, { 85, 130 }, { 90, 125 }, { 95, 120 }, { 100, 110 }, { 105, 105 }, { 110, 100 } };
        check(largest.length == (letters.high - letters.low) / letters.step + 1 && largest[0][0] == letters.low && largest[largest.length - 1][0] == letters.high, "One row per letter size");
        // Where a number ends and a capital begins, from the 1.0 factors: the number keeps its top, the letter its middle.
        final double numberTop = GridLook.NUMBER_BASELINE - (double) GridLook.NUMBER_SIZE * GridLook.CAP, letterMiddle = GridLook.LETTER_BASELINE - (double) GridLook.LETTER_SIZE * GridLook.CAP / 2;
        for (int row = 0; row < largest.length; row++) {
            final int letter = letters.low + row * letters.step;
            check(largest[row][0] == letter && (row == 0 || largest[row][1] < largest[row - 1][1]), "Larger letters leave room for smaller numbers only: " + letter);
            for (int number = numbers.low; number <= numbers.high; number += numbers.step) {
                final boolean fits = Appearance.sizesFit(letter, number);
                check(fits == (number <= largest[row][1]), "Letters at " + letter + " with numbers at " + number);
                final double numberBottom = numberTop + (double) GridLook.NUMBER_SIZE * GridLook.CAP * number / 100, letterTop = letterMiddle - (double) GridLook.LETTER_SIZE * GridLook.CAP * letter / 200;
                check(fits == (numberBottom + GridLook.SIZE_GAP <= letterTop) && Math.abs(letterTop - numberBottom - GridLook.SIZE_GAP) > 5e-5, "The rule is the gap between the number and the letter: " + letter + " and " + number);
                check(near(GridLook.numberBaseline(number / 100f), numberBottom, 1e-6) && near(GridLook.letterTop(letter / 100f), letterTop, 1e-6), "Where the grid draws them: " + letter + " and " + number);
                // What the preferences do with the pair: used as stored when it fits, both sizes standard when it does not.
                Map<String, Object> prefs = map(letters.key, letter, numbers.key, number, "gridAnswer", "#DDEEFF", "keyHeightDp", 44);
                Appearance a = Appearance.from(prefs), shown = Appearance.unchecked(prefs);
                check(shown.letterScale == letter / 100f && shown.numberScale == number / 100f, "The preview shows the pair as chosen: " + letter + " and " + number);
                check(fits ? a.letterScale == letter / 100f && a.numberScale == number / 100f : a.letterScale == 1f && a.numberScale == 1f, "A pair that collides gives the standard sizes: " + letter + " and " + number);
                check(a.answer == rgb(0xdd, 0xee, 0xff) && a.keyHeightDp == 44, "Colors and keys do not depend on the grid sizes");
                check(GridLook.sizesFit(a.letterScale, a.numberScale), "The look in use always has room for its numbers");
                check(fits ? Appearance.problems(prefs).isEmpty() : Appearance.problems(prefs).size() == 1 && Appearance.SIZE_REASON.equals(Appearance.problem(prefs)), "The reason for " + letter + " and " + number);
                boolean[] held = Appearance.held(prefs);
                for (Appearance.Item item : Appearance.ITEMS) check(held[item.index] == (!fits && (item == letters || item == numbers)), "Only the two sizes are held back: " + item.key);
            }
        }
        // Either size alone can use its whole range next to the standard value of the other, up to the rule.
        check(Appearance.sizesFit(letters.standard, numbers.standard) && Appearance.sizesFit(letters.high, numbers.standard) && Appearance.sizesFit(letters.low, numbers.high), "The standard pair, the largest letters and the largest numbers all have a place");
        check(Appearance.sizesFit(letters.standard, 110) && !Appearance.sizesFit(letters.standard, 115) && !Appearance.sizesFit(letters.high, 105), "Standard letters take numbers up to 110 percent; the largest letters take standard numbers");
        // The gap the rule keeps is 2 px where squares are smallest: 21 x 21 on a phone 1080 px wide. The standard sizes have more.
        check(GridLook.SIZE_GAP * (1080 - 2 * GridLook.MARGIN_PX) / 21f >= 2f && GridLook.letterTop(1f) - GridLook.numberBaseline(1f) > GridLook.SIZE_GAP + .02f, "The least gap is 2 px at 21 x 21");
        check(Appearance.SIZE_REASON.length() <= 36 && Appearance.SIZE_REASON.indexOf('.') < 0, "The reason is short");
        // Colors and sizes are judged separately: an unreadable color does not hold back a size, and the other way round.
        Map<String, Object> both = map("gridEntered", "#FFFFFF", letters.key, 110, numbers.key, 130);
        List<String> reasons = Appearance.problems(both);
        check(reasons.size() > 1 && reasons.get(0).equals("Entered too faint on Squares") && reasons.get(reasons.size() - 1).equals(Appearance.SIZE_REASON) && reasons.indexOf(Appearance.SIZE_REASON) == reasons.size() - 1, "Color reasons first, the size reason last");
        boolean[] held = Appearance.held(both);
        for (Appearance.Item item : Appearance.ITEMS) check(held[item.index] == (item.group == Appearance.GRID), "Colors and sizes of the grid are both held back: " + item.key);
        Map<String, Object> fixed = Appearance.applied(both, Appearance.change(numbers, 100));
        held = Appearance.held(fixed);
        check(!held[letters.index] && !held[numbers.index] && held[Appearance.ENTERED.index] && Appearance.from(fixed).letterScale == 1.1f && Appearance.from(fixed).numberScale == 1f, "Sizes that fit are used while the colors are still held back");
    }

    // ----- Presets -----

    private static void presets() {
        check(Appearance.PRESETS.length >= 2 && Appearance.PRESETS[0].equals(Appearance.STANDARD) && Appearance.PRESETS[1].equals(Appearance.HIGH_CONTRAST), "Standard and high contrast");
        check(Appearance.presetLabel(Appearance.STANDARD).equals("Standard") && Appearance.presetLabel(Appearance.HIGH_CONTRAST).equals("High contrast"), "Preset labels");
        Map<String, Object> custom = map("gridLetterPct", 110, "keyHeightDp", 50, "clueDensity", "roomy", "advancedFill", false);
        for (String name : Appearance.PRESETS) {
            Map<String, Object> prefs = Appearance.applied(custom, Appearance.presetChange(name));
            check(Appearance.problems(prefs).isEmpty(), "Preset passes every rule: " + name + " " + Appearance.problems(prefs));
            Appearance a = Appearance.from(prefs);
            int[] colors = Appearance.presetColors(name);
            for (Appearance.Item item : Appearance.ITEMS) check(a.value(item) == (item.color ? colors[item.index] : a.value(item)), "Preset color " + item.key + " in " + name);
            check(name.equals(a.preset()), "The preset in use is recognized: " + name);
            check(a.letterScale == 1.1f && a.keyHeightDp == 50 && a.clueDensity.equals("roomy") && Boolean.FALSE.equals(prefs.get("advancedFill")), "A preset leaves sizes and other settings alone: " + name);
            markersStand(a, name);
            // Derived colors stay apart from the colors they are drawn on or next to.
            check(Appearance.difference(a.cursor, a.selected) >= 20 && Appearance.difference(a.selectedBlock, a.block) >= 8 && Appearance.contrast(a.ring, a.light) >= 3, "Derived colors are visible: " + name);
            for (int fill : new int[] { a.light, a.answer, a.selected, a.trouble, a.strict, a.advisory }) check(a.protectedTint == fill || Appearance.difference(a.protectedTint, fill) >= Appearance.APART_FILLS, "The repair preview tint is apart from the other fills: " + name);
            check(a.protectedTint != a.light && a.protectedMark == a.lock, "The repair preview follows the squares and the padlock: " + name);
        }
        // Standard removes the color keys; high contrast writes every one.
        Map<String, Object> contrast = Appearance.applied(null, Appearance.presetChange(Appearance.HIGH_CONTRAST));
        int colors = 0; for (Appearance.Item item : Appearance.ITEMS) if (item.color) { colors++; check(contrast.get(item.key) instanceof String, "High contrast stores " + item.key); }
        check(contrast.size() == colors && colors == 15, "High contrast stores exactly the colors");
        check(Appearance.applied(contrast, Appearance.presetChange(Appearance.STANDARD)).isEmpty(), "Standard removes every color key");
        Appearance hc = Appearance.from(contrast), standard = Appearance.standard();
        check(Appearance.contrast(hc.entered, hc.light) == 21.0 && Appearance.contrast(hc.block, hc.light) == 21.0 && Appearance.contrast(hc.clueText, hc.clueBackground) == 21.0, "High contrast is black on white");
        check(Appearance.contrast(hc.suggested, hc.light) > Appearance.contrast(standard.suggested, standard.light) && Appearance.contrast(hc.suggested, hc.entered) >= 2.5, "High contrast suggested letters are darker and still lighter than entered ones");
        for (Appearance.Rule r : Appearance.RULES) if (r.difference) check(r.measure(hc.value(r.a), hc.value(r.b)) > r.measure(standard.value(r.a), standard.value(r.b)) || r.measure(hc.value(r.a), hc.value(r.b)) >= 20, "High contrast fills are further apart: " + r.reason());
        // One changed color makes it a custom mix; the same color again does not.
        check(Appearance.from(Appearance.applied(contrast, Appearance.change(Appearance.ANSWER, rgb(200, 230, 255)))).preset() == null, "A changed preset is custom");
        check(Appearance.HIGH_CONTRAST.equals(Appearance.from(Appearance.applied(contrast, Appearance.change(Appearance.ANSWER, hc.answer))).preset()), "The same color again is still the preset");
        check(Appearance.STANDARD.equals(Appearance.from(Appearance.applied(null, Appearance.change(Appearance.ANSWER, Appearance.ANSWER.standard))).preset()), "Standard colors stored explicitly are still Standard");

        // Marker colors are derived; whatever valid colors are chosen they stand out on every fill.
        Random random = new Random(20261209); int valid = 0;
        for (int trial = 0; trial < 4000; trial++) {
            int[] base = Appearance.presetColors(Appearance.PRESETS[trial % Appearance.PRESETS.length]);
            Map<String, Object> prefs = new HashMap<>();
            for (Appearance.Item item : Appearance.ITEMS) if (item.color) prefs.put(item.key, Appearance.hex(rgb(jitter(random, Appearance.red(base[item.index])), jitter(random, Appearance.green(base[item.index])), jitter(random, Appearance.blue(base[item.index])))));
            if (!Appearance.problems(prefs).isEmpty()) continue;
            valid++; markersStand(Appearance.from(prefs), "trial " + trial);
        }
        check(valid >= 200, "Enough valid random palettes were tried: " + valid);
        // A palette whose tints leave no room for a colored marker falls back to the entered-letter color.
        Map<String, Object> dark = map("gridLight", "#3A3A3A", "gridBlock", "#D0D0D0", "gridLine", "#000000", "gridEntered", "#FFFFFF", "gridSuggested", "#9A9A9A", "gridNumber", "#E0E0E0",
            "gridSelected", "#5A4A00", "gridAnswer", "#234A3C", "gridTrouble", "#5C2A22", "gridStrict", "#572A50", "gridAdvisory", "#4F4A1E", "gridLock", "#C8DCFF");
        check(Appearance.problems(dark).isEmpty(), "A dark grid with light blocks is allowed: " + Appearance.problems(dark));
        markersStand(Appearance.from(dark), "dark");
    }

    private static int jitter(Random random, int channel) { return Math.max(0, Math.min(255, channel + random.nextInt(61) - 30)); }

    private static void markersStand(Appearance a, String name) {
        int[] fills = { a.light, a.answer, a.selected, a.trouble, a.protectedTint, a.strict, a.advisory };
        int[] marks = { a.troubleMark, a.strictMark, a.advisoryMark, a.lock };
        String[] names = { "trouble flag", "strict bar", "advisory bar", "padlock" };
        for (int m = 0; m < marks.length; m++) {
            if (m < 3) check(a.leastContrast(marks[m]) >= Appearance.READ_MARK, "The " + names[m] + " stands out on every fill: " + name);
            for (int f = 0; f < fills.length; f++) if (m < 3 || f != 4) check(Appearance.contrast(marks[m], fills[f]) >= Appearance.READ_MARK, "The " + names[m] + " on fill " + f + ": " + name);
        }
        check(Appearance.contrast(a.entered, a.protectedTint) >= 4.0, "Entered letters stay readable on the repair preview tint: " + name);
    }

    // ----- Reset per view and reset all -----

    private static Map<String, Object> everything() {
        Map<String, Object> prefs = Appearance.applied(null, Appearance.presetChange(Appearance.HIGH_CONTRAST));
        prefs.putAll(map("gridLetterPct", 90, "gridNumberPct", 125, "keyHeightDp", 48, "keyGapDp", 4, "keyTextSp", 20,
            "clueDensity", "roomy", "clueFontSp", 18, "clueRowPadDp", 5, "clueRowHeightDp", 40,
            "clueListCompact", false, "clueView", "all", "clueListFilter", 2, "advancedFill", false, "keyboardAtStart", false, "pangramPolicy", "prefer"));
        return prefs;
    }

    private static void resets() {
        String[] others = { "clueListCompact", "clueView", "clueListFilter", "advancedFill", "keyboardAtStart", "pangramPolicy" };
        Appearance custom = Appearance.from(everything());
        check(custom.light == rgb(255, 255, 255) && custom.block == rgb(0, 0, 0) && custom.letterScale == .9f && custom.numberScale == 1.25f && custom.keyHeightDp == 48 && custom.clueText == rgb(0, 0, 0) && custom.clueDensity.equals("roomy") && custom.clueFontSp == 18, "The starting point is fully customized");
        for (int group = 0; group < Appearance.GROUPS.length; group++) {
            check(!Appearance.untouched(everything(), group), "Customized view: " + Appearance.GROUPS[group]);
            Map<String, Object> prefs = Appearance.applied(everything(), Appearance.resetChange(group));
            check(Appearance.untouched(prefs, group), "Reset leaves nothing stored for " + Appearance.GROUPS[group]);
            Appearance a = Appearance.from(prefs);
            for (Appearance.Item item : Appearance.ITEMS) check(a.value(item) == (item.group == group ? item.standard : custom.value(item)), "Reset " + Appearance.GROUPS[group] + " and " + item.key);
            boolean clues = group == Appearance.CLUES;
            check(a.clueDensity.equals(clues ? "normal" : "roomy") && a.clueFontSp == (clues ? 15 : 18) && a.clueRowPadDp == (clues ? 8 : 5) && a.clueRowHeightDp == (clues ? 34 : 40), "The clue list follows the Clues reset only: " + Appearance.GROUPS[group]);
            for (String key : others) check(prefs.containsKey(key), "Reset " + Appearance.GROUPS[group] + " keeps " + key);
            check(Appearance.problems(prefs).isEmpty(), "A reset view still passes the rules with the other views' colors");
        }
        Map<String, Object> all = Appearance.applied(everything(), Appearance.resetAllChange());
        check(all.size() == others.length, "Reset all removes exactly the appearance keys");
        for (String key : others) check(all.containsKey(key), "Reset all keeps " + key);
        Appearance a = Appearance.from(all);
        for (Appearance.Item item : Appearance.ITEMS) check(a.value(item) == item.standard, "Reset all: " + item.key);
        for (int group = 0; group < Appearance.GROUPS.length; group++) check(Appearance.untouched(all, group) && Appearance.untouched(null, group), "Nothing stored after reset all");
        // With the 1.0 Compact switch off and no density stored, the list is Normal: a reset does not touch the 1.0 key.
        check(a.clueDensity.equals("normal"), "The 1.0 Compact choice still decides the density after a reset");
        all.remove("clueListCompact");
        check(Appearance.from(all).clueDensity.equals("dense") && Appearance.STANDARD.equals(Appearance.from(all).preset()), "Dense is the standard density");
        check(Appearance.GROUPS.length == 3 && Appearance.GROUPS[Appearance.GRID].equals("Grid") && Appearance.GROUPS[Appearance.KEYBOARD].equals("Keyboard") && Appearance.GROUPS[Appearance.CLUES].equals("Clues"), "Grouped by view");
    }

    // ----- The All clues list keys, read as ClueAppearance reads them -----

    private static void clueList() {
        Appearance a = Appearance.standard();
        check(a.clueDensity.equals("dense") && a.clueFontSp == 14 && a.clueRowPadDp == 3 && a.clueRowHeightDp == 24, "Dense by default: 14 sp, 3 dp, 24 dp");
        Appearance normal = Appearance.from(map("clueDensity", "normal")), roomy = Appearance.from(map("clueDensity", "roomy"));
        check(normal.clueFontSp == 15 && normal.clueRowPadDp == 8 && normal.clueRowHeightDp == 34 && roomy.clueFontSp == 16 && roomy.clueRowPadDp == 12 && roomy.clueRowHeightDp == 48, "Normal and Roomy presets");
        check(Appearance.from(map("clueListCompact", true)).clueDensity.equals("dense") && Appearance.from(map("clueListCompact", false)).clueDensity.equals("normal"), "The 1.0 Compact switch is read while no density is stored");
        check(Appearance.from(map("clueListCompact", false, "clueDensity", "roomy")).clueDensity.equals("roomy") && Appearance.from(map("clueListCompact", false, "clueDensity", "huge")).clueDensity.equals("normal") && Appearance.from(map("clueDensity", 3)).clueDensity.equals("dense"), "A stored density wins; an unknown one does not");
        Appearance sized = Appearance.from(map("clueDensity", "normal", "clueFontSp", 20, "clueRowPadDp", 2, "clueRowHeightDp", 30));
        check(sized.clueFontSp == 20 && sized.clueRowPadDp == 2 && sized.clueRowHeightDp == 30, "Custom sizes override the preset");
        Appearance clamped = Appearance.from(map("clueFontSp", 99, "clueRowPadDp", -4, "clueRowHeightDp", 5));
        check(clamped.clueFontSp == 24 && clamped.clueRowPadDp == 0 && clamped.clueRowHeightDp == 20, "Sizes outside the range take the nearest bound");
        Appearance odd = Appearance.from(map("clueFontSp", 15.6f, "clueRowPadDp", "4", "clueRowHeightDp", Float.NaN));
        check(odd.clueFontSp == 16 && odd.clueRowPadDp == 3 && odd.clueRowHeightDp == 24, "A number of another type is rounded; text and NaN are ignored");
        // Choosing a density removes the custom spacing so the choice shows; a custom text size stays.
        Map<String, Object> chosen = Appearance.applied(map("clueDensity", "normal", "clueFontSp", 20, "clueRowPadDp", 2, "clueRowHeightDp", 30), Appearance.densityChange("roomy"));
        Appearance after = Appearance.from(chosen);
        check(after.clueDensity.equals("roomy") && after.clueFontSp == 20 && after.clueRowPadDp == 12 && after.clueRowHeightDp == 48 && !chosen.containsKey("clueRowPadDp") && !chosen.containsKey("clueRowHeightDp"), "A density choice replaces custom spacing");
        check("dense".equals(Appearance.densityChange("anything").get("clueDensity")), "An unknown density is stored as Dense");
        check(Integer.valueOf(24).equals(Appearance.clueChange("clueFontSp", 30).get("clueFontSp")) && Integer.valueOf(11).equals(Appearance.clueChange("clueFontSp", 1).get("clueFontSp"))
            && Integer.valueOf(16).equals(Appearance.clueChange("clueRowPadDp", 17).get("clueRowPadDp")) && Integer.valueOf(72).equals(Appearance.clueChange("clueRowHeightDp", 500).get("clueRowHeightDp"))
            && Integer.valueOf(13).equals(Appearance.clueChange("clueFontSp", 13).get("clueFontSp")), "Clue list sizes are stored inside their ranges");
        boolean refused = false; try { Appearance.clueChange("clueDensity", 1); } catch (IllegalArgumentException expected) { refused = true; }
        check(refused, "Only the three size keys take a number");
        check(Appearance.densityLabel("dense").equals("Dense") && Appearance.densityLabel("normal").equals("Normal") && Appearance.densityLabel("roomy").equals("Roomy") && Appearance.DENSITIES.length == 3, "Density labels");
    }

    // ----- Status colors of the clue and review views on a chosen background -----

    private static void clueTints() {
        // ClueListView, ClueEditorView and QualityScreen at 1.0.0: TEAL, MUTED, AMBER and RED, drawn on PAPER.
        final int[] accents = { 0xff16736b, 0xff546569, 0xff855b14, 0xff9b2c1f };
        final int paper = Appearance.CLUE_BACKGROUND.standard;
        Appearance standard = Appearance.standard();
        for (int accent : accents) check(standard.clueTint(accent) == accent, "The standard look leaves " + Appearance.hex(accent) + " as it is");
        check(standard.clueTint(standard.clueText) == standard.clueText && standard.clueTint(paper) == paper, "Nothing moves on the standard background");
        String[][] looks = { { "#FFFFFF", "#000000" }, { "#000000", "#FFFFFF" }, { "#1E2428", "#E6ECEF" }, { "#FFF8E1", "#3E2723" }, { "#808080", "#000000" }, { "#16736B", "#FFFFFF" }, { "#F4F5F1", "#132D32" } };
        int moved = 0, kept = 0;
        for (String[] look : looks) {
            Map<String, Object> prefs = map("clueBackground", look[0], "clueText", look[1]);
            check(Appearance.problems(prefs).isEmpty(), "A usable pair of clue colors: " + look[0] + " and " + look[1]);
            Appearance a = Appearance.from(prefs);
            for (int accent : accents) {
                final int tint = a.clueTint(accent);
                final double asDesigned = Math.min(Appearance.READ_ENTERED, Appearance.contrast(accent, paper));
                check(Appearance.contrast(tint, a.clueBackground) >= asDesigned, Appearance.hex(accent) + " is as readable on " + look[0] + " as on the standard background");
                // A color that is readable already is not touched, so a light background keeps the 1.0 accents.
                if (Appearance.contrast(accent, a.clueBackground) >= asDesigned) { check(tint == accent, Appearance.hex(accent) + " stays on " + look[0]); kept++; }
                else { check(tint != accent && Appearance.contrast(tint, a.clueBackground) > Appearance.contrast(accent, a.clueBackground), Appearance.hex(accent) + " moves toward the text on " + look[0]); moved++; }
                check(a.clueTint(tint) == tint, "A tint is not moved twice");
            }
            check(a.clueTint(a.clueText) == a.clueText, "The text color is its own tint on " + look[0]);
        }
        check(moved >= 8 && kept >= 8, "Both cases were tried: " + moved + " moved, " + kept + " kept");
        // On the standard background each of the four is at least 4.5 to 1, so that is what a tint is held to.
        for (int accent : accents) check(Appearance.contrast(accent, paper) >= Appearance.READ_ENTERED, Appearance.hex(accent) + " on the standard background");
    }

    // ----- What every combination of square states shows -----

    /** The fill 1.0 painted, from GridView.onDraw at 1.0.0, in its own order. */
    private static int fill10(int state, Appearance a) {
        boolean block = (state & GridLook.BLOCK) != 0;
        int fill = a.light;
        if (block) fill = a.block;
        else if ((state & GridLook.TROUBLE) != 0) fill = a.trouble;
        else if ((state & GridLook.PROTECTED) != 0) fill = a.protectedTint;
        else if ((state & GridLook.ANSWER) != 0) fill = a.answer;
        if ((state & GridLook.CURSOR) != 0) fill = block ? a.selectedBlock : a.selected;
        return fill;
    }

    private static void cellTable() {
        final int B = GridLook.BLOCK, C = GridLook.CURSOR, A = GridLook.ANSWER, E = GridLook.ENTERED, L = GridLook.LOCKED, S = GridLook.STRICT, V = GridLook.ADVISORY, T = GridLook.TROUBLE, P = GridLook.PROTECTED, O = GridLook.CIRCLE;
        check((B | C | A | E | L | S | V | T | P | O) == GridLook.STATES - 1 && Integer.bitCount(GridLook.STATES - 1) == 10, "Ten independent states");
        int allMarks = GridLook.MARK_CURSOR | GridLook.MARK_LOCK | GridLook.MARK_STRICT | GridLook.MARK_ADVISORY | GridLook.MARK_TROUBLE | GridLook.MARK_PROTECTED | GridLook.MARK_CIRCLE;
        check(Integer.bitCount(allMarks) == 7 && GridLook.MARKS_BELOW == (GridLook.MARK_LOCK | GridLook.MARK_STRICT | GridLook.MARK_ADVISORY | GridLook.MARK_TROUBLE), "Seven marks; four sit under the letter");
        Appearance[] looks = { Appearance.standard(), Appearance.from(Appearance.applied(null, Appearance.presetChange(Appearance.HIGH_CONTRAST))) };
        for (Appearance a : looks) {
            // The order of precedence for fills, written out once more as a list.
            int[][] order = { { C, a.selected }, { A, a.answer }, { T, a.trouble }, { P, a.protectedTint }, { S, a.strict }, { V, a.advisory } };
            for (int state = 0; state < GridLook.STATES; state++) {
                int fill = GridLook.fill(state, a), marks = GridLook.marks(state);
                boolean block = (state & B) != 0;
                int expected = a.light;
                if (block) expected = (state & C) != 0 ? a.selectedBlock : a.block;
                else for (int k = order.length - 1; k >= 0; k--) if ((state & order[k][0]) != 0) expected = order[k][1];
                check(fill == expected, "Fill of state " + state);
                // Against 1.0: the same fill, except that the selected answer now shows through trouble and the repair preview.
                if ((state & (S | V)) == 0) {
                    boolean moved = !block && (state & C) == 0 && (state & A) != 0 && (state & (T | P)) != 0;
                    check(moved ? fill == a.answer && fill10(state, a) != a.answer : fill == fill10(state, a), "Fill against 1.0 in state " + state);
                }
                // Marks: one per state, each in its own place; a block shows only the cursor.
                check((marks & ~allMarks) == 0, "Known marks only");
                check(((marks & GridLook.MARK_CURSOR) != 0) == ((state & C) != 0), "The outline is on the selected square, block or not: " + state);
                if (block) { check((marks & ~GridLook.MARK_CURSOR) == 0, "A block carries no other mark: " + state); continue; }
                check(((marks & GridLook.MARK_LOCK) != 0) == ((state & L) != 0), "Padlock exactly on locked squares: " + state);
                check(((marks & GridLook.MARK_TROUBLE) != 0) == ((state & T) != 0), "Flag exactly on trouble squares: " + state);
                check(((marks & GridLook.MARK_PROTECTED) != 0) == ((state & P) != 0), "Corner mark exactly on protected squares: " + state);
                check(((marks & GridLook.MARK_CIRCLE) != 0) == ((state & O) != 0), "Ring exactly on circled squares: " + state);
                check(((marks & GridLook.MARK_STRICT) != 0) == ((state & S) != 0), "Solid bar exactly on strict repeats: " + state);
                check(((marks & GridLook.MARK_ADVISORY) != 0) == ((state & V) != 0 && (state & S) == 0), "Dashed bar on advisory repeats that are not strict: " + state);
                check((marks & GridLook.MARK_STRICT) == 0 || (marks & GridLook.MARK_ADVISORY) == 0, "A square in two families carries one bar: " + state);
                check(GridLook.bold(state) == ((state & E) != 0) && GridLook.ink(state, a) == ((state & E) != 0 ? a.entered : a.suggested), "Entered letters are bold and dark, suggested letters regular and gray: " + state);
                // No state hides another: taking any one state away changes what the square shows. Two exceptions, both
                // by definition: the selected square is always in the selected answer, and strict outranks advisory.
                for (int bit = C; bit < GridLook.STATES; bit <<= 1) {
                    if ((state & bit) == 0) continue;
                    int without = state & ~bit;
                    boolean same = GridLook.fill(without, a) == fill && GridLook.marks(without) == marks && GridLook.bold(without) == GridLook.bold(state) && GridLook.ink(without, a) == GridLook.ink(state, a);
                    boolean expectedSame = bit == A && (state & C) != 0 || bit == V && (state & S) != 0;
                    check(same == expectedSame, "State " + bit + " shows in " + state);
                }
            }
            // A block ignores everything but the cursor.
            for (int state = 0; state < GridLook.STATES; state++) if ((state & B) != 0) check(GridLook.fill(state, a) == GridLook.fill(state & (B | C), a) && GridLook.marks(state) == GridLook.marks(state & (B | C)), "Block " + state);
            // The states a constructor meets most: each fill is a different color.
            int[] winners = { 0, A, C | A, T, P, S, V, B, B | C };
            for (int i = 0; i < winners.length; i++) for (int j = i + 1; j < winners.length; j++) check(GridLook.fill(winners[i], a) != GridLook.fill(winners[j], a), "Fills " + winners[i] + " and " + winners[j] + " differ");
            // A locked, repeated, circled answer under the cursor: everything is still there.
            int busy = C | A | E | L | S | T | P | O;
            check(GridLook.fill(busy, a) == a.selected && GridLook.marks(busy) == (allMarks & ~GridLook.MARK_ADVISORY) && GridLook.bold(busy), "The busiest square");
        }
    }

    // ----- Where the marks sit -----

    private static boolean apart(float[] p, float[] q) { return p[2] <= q[0] || q[2] <= p[0] || p[3] <= q[1] || q[3] <= p[1]; }

    private static void geometry() {
        // The grid typeface, measured with android.graphics in the host renderer (sans-serif at 1000 px): a digit advances .563 em
        // (regular, as numbers are drawn), the widest capital .876 em in bold (M) and .888 em in regular (W), and flat capitals and
        // digits are .711 em tall. The widths used here are a little larger, so every box is on the safe side.
        final float digit = .565f, widest = .91f;
        check(GridLook.CAP == .711f, "Cap height of the grid typeface");
        float[] number = { GridLook.NUMBER_LEFT, GridLook.NUMBER_BASELINE - GridLook.NUMBER_SIZE * GridLook.CAP, GridLook.NUMBER_LEFT + 3 * digit * GridLook.NUMBER_SIZE, GridLook.NUMBER_BASELINE };
        float[] letter = { .5f - widest * GridLook.LETTER_SIZE / 2, GridLook.LETTER_BASELINE - GridLook.LETTER_SIZE * GridLook.CAP, .5f + widest * GridLook.LETTER_SIZE / 2, GridLook.LETTER_BASELINE };
        float[] guard = { 1 - GridLook.PROTECTED_INSET - GridLook.PROTECTED_SIZE, GridLook.PROTECTED_INSET, 1 - GridLook.PROTECTED_INSET, GridLook.PROTECTED_INSET + GridLook.PROTECTED_SIZE };
        float[] flag = { GridLook.FLAG_LEFT, GridLook.FLAG_TOP, GridLook.FLAG_RIGHT, GridLook.FLAG_BOTTOM };
        float[] lock = { GridLook.LOCK_LEFT, GridLook.LOCK_TOP, GridLook.LOCK_RIGHT, GridLook.LOCK_BOTTOM };
        float[] bar = { GridLook.REPEAT_LEFT, GridLook.REPEAT_TOP, GridLook.REPEAT_RIGHT, GridLook.REPEAT_BOTTOM };
        float[][] boxes = { number, letter, guard, flag, lock, bar };
        String[] names = { "clue number", "letter", "repair preview mark", "trouble flag", "padlock", "repeat bar" };
        // A three-digit number, the widest letter and every mark, all in one square: nothing touches anything else.
        // The two corner marks do not fill their boxes, so against the letter they are checked by their real shapes below.
        for (int i = 0; i < boxes.length; i++) for (int j = i + 1; j < boxes.length; j++) if (i != 1 || j != 3 && j != 4) check(apart(boxes[i], boxes[j]), "The " + names[i] + " and the " + names[j] + " do not overlap");
        // The padlock is a body under a narrower shackle: both parts clear the widest letter.
        float[] body = { GridLook.LOCK_LEFT, GridLook.LOCK_BODY_TOP, GridLook.LOCK_RIGHT, GridLook.LOCK_BOTTOM };
        float[] shackle = { GridLook.LOCK_LEFT + GridLook.LOCK_SHACKLE_INSET, GridLook.LOCK_TOP, GridLook.LOCK_RIGHT - GridLook.LOCK_SHACKLE_INSET, GridLook.LOCK_BODY_TOP };
        check(apart(letter, body) && apart(letter, shackle), "The padlock does not touch the widest letter");
        // The flag is a triangle with its right angle in the corner: at the letter's baseline it is this wide, and it ends there.
        float flagAtBaseline = GridLook.FLAG_LEFT + (GridLook.LETTER_BASELINE - GridLook.FLAG_TOP) * (GridLook.FLAG_RIGHT - GridLook.FLAG_LEFT) / (GridLook.FLAG_BOTTOM - GridLook.FLAG_TOP);
        check(flagAtBaseline < letter[0] - .1f, "The trouble flag does not touch the widest letter: " + flagAtBaseline);
        // A 21 x 21 grid on a phone 1080 px wide (360 dp at density 3): the smallest square the grid is normally shown at.
        final float cell = (1080 - 2 * GridLook.MARGIN_PX) / 21f;
        check(cell > 50 && cell < 51, "A 21 x 21 square on a phone is about 50 px");
        // The selection outline covers the edge of the square; every mark stays inside it, so it shows on a selected square.
        float outline = (GridLook.CURSOR_INSET_PX + Math.max(GridLook.CURSOR_MIN_PX, cell * GridLook.CURSOR_STROKE) / 2) / cell;
        check(outline < GridLook.MARK_INSET, "The outline ends before the marks begin: " + outline);
        for (int i = 3; i < boxes.length; i++) check(boxes[i][0] >= outline - 1e-6 && boxes[i][1] >= outline - 1e-6 && boxes[i][2] <= 1 - outline + 1e-6 && boxes[i][3] <= 1 - outline + 1e-6, "The " + names[i] + " is inside the selection outline");
        // The 1.0 repair preview mark starts .05 from the edge: the outline may cover a sliver of it, never more.
        check(outline - GridLook.PROTECTED_INSET < .01f && GridLook.PROTECTED_SIZE > 20 * (outline - GridLook.PROTECTED_INSET), "The repair preview mark shows inside the selection outline");
        // Big enough to see at that size, in px.
        check((GridLook.LOCK_RIGHT - GridLook.LOCK_LEFT) * cell >= 9 && (GridLook.LOCK_BOTTOM - GridLook.LOCK_TOP) * cell >= 9, "The padlock is at least 9 px");
        check((GridLook.FLAG_RIGHT - GridLook.FLAG_LEFT) * cell >= 9 && (GridLook.FLAG_BOTTOM - GridLook.FLAG_TOP) * cell >= 9, "The flag is at least 9 px");
        check((GridLook.REPEAT_RIGHT - GridLook.REPEAT_LEFT) * cell >= 18 && Math.max(GridLook.REPEAT_MIN_PX, (GridLook.REPEAT_BOTTOM - GridLook.REPEAT_TOP) * cell) >= 2.5f, "The repeat bar is at least 18 px long and 2.5 px thick");
        check(GridLook.REPEAT_DASH * cell >= 4.5f && GridLook.REPEAT_GAP * cell >= 2.5f && GridLook.REPEAT_DASHES == 3, "Three dashes of at least 4.5 px with gaps of at least 2.5 px");
        check(near(GridLook.REPEAT_DASHES * GridLook.REPEAT_DASH + (GridLook.REPEAT_DASHES - 1) * GridLook.REPEAT_GAP, GridLook.REPEAT_RIGHT - GridLook.REPEAT_LEFT, 1e-6), "The dashes span exactly the solid bar");
        check(GridLook.PROTECTED_SIZE * cell >= 9, "The repair preview mark is at least 9 px");
        // The padlock: a body below, a shackle above, both inside the box.
        check(GridLook.LOCK_BODY_TOP > GridLook.LOCK_TOP + GridLook.LOCK_SHACKLE_STROKE && GridLook.LOCK_BODY_TOP < GridLook.LOCK_BOTTOM - .08f, "The padlock has a shackle and a body");
        check(GridLook.LOCK_RIGHT - GridLook.LOCK_LEFT - 2 * GridLook.LOCK_SHACKLE_INSET >= 3 * GridLook.LOCK_SHACKLE_STROKE && Math.max(GridLook.LOCK_STROKE_MIN_PX, GridLook.LOCK_SHACKLE_STROKE * cell) >= 1.5f, "The shackle is an open loop narrower than the body");
        // Marks differ in place and in shape: flag left, bar middle, padlock right, repair mark top right, number top left.
        check(flag[2] < bar[0] && bar[2] < lock[0] && guard[3] < lock[1] && number[2] < guard[0] && number[3] < flag[1], "Each mark has its own place");
        // The repeat bar is under the letter's baseline and inside the circle, whose lowest point is 1 - RING_INSET.
        double ringAtBarEnd = .5 + Math.sqrt(Math.pow(.5 - GridLook.RING_INSET, 2) - Math.pow(GridLook.REPEAT_RIGHT - .5, 2));
        check(GridLook.REPEAT_TOP > GridLook.LETTER_BASELINE + .05f && GridLook.REPEAT_BOTTOM <= ringAtBarEnd, "The repeat bar sits between the letter and the circle");
        // Size settings. Measured the same way: the widest ink in the lowest part of a capital is the M's, .375 em either side of the
        // middle in bold (a W is wider, but only at the top), and only the Q goes below the baseline, by .127 em.
        final float foot = .375f, tail = .127f;
        final int otherMarks = GridLook.MARK_CURSOR | GridLook.MARK_STRICT | GridLook.MARK_ADVISORY | GridLook.MARK_PROTECTED | GridLook.MARK_CIRCLE;
        final float[] rebusSizes = { GridLook.REBUS_SIZE, GridLook.LONG_SIZE };
        for (int pct = Appearance.LETTER_PCT.low; pct <= Appearance.LETTER_PCT.high; pct += Appearance.LETTER_PCT.step) {
            final float scale = pct / 100f, size = GridLook.LETTER_SIZE * scale, bottom = GridLook.letterBaseline(GridLook.LETTER_SIZE, scale), top = GridLook.letterTop(scale);
            check(near((top + bottom) / 2, (letter[1] + letter[3]) / 2, 1e-6) && near(bottom - top, size * GridLook.CAP, 1e-6), "A letter grows and shrinks about its middle: " + pct);
            check(GridLook.lineBaseline(1, GridLook.LETTER_SIZE, scale, GridLook.MARKS_CORNER | otherMarks) == bottom, "A single letter stays where it is over any mark: " + pct);
            // Below: the capital ends above the repeat bar and the padlock's body, and its foot ends before the shackle and the flag begin.
            check(bottom <= GridLook.REPEAT_TOP - .02f && bottom <= GridLook.LOCK_BODY_TOP - .02f, "The letter ends above the bar and the padlock's body: " + pct);
            check(.5f + foot * size <= shackle[0] - .025f, "The foot of an M ends before the padlock: " + pct);
            float flagAtFoot = GridLook.FLAG_LEFT + (bottom - GridLook.FLAG_TOP) * (GridLook.FLAG_RIGHT - GridLook.FLAG_LEFT) / (GridLook.FLAG_BOTTOM - GridLook.FLAG_TOP);
            check(.5f - foot * size >= flagAtFoot + .05f, "The foot of an M ends before the flag: " + pct);
            check(widest * size <= GridLook.LETTER_FIT, "A single letter is never squeezed: " + pct);
            for (int numberPct = Appearance.NUMBER_PCT.low; numberPct <= Appearance.NUMBER_PCT.high; numberPct += Appearance.NUMBER_PCT.step) {
                if (!Appearance.sizesFit(pct, numberPct)) continue;
                final float numberBottom = GridLook.numberBaseline(numberPct / 100f);
                // Above: a number the rule allows ends above the capital, keeps its top edge, and three digits of it end before the repair preview mark.
                check(numberBottom + GridLook.SIZE_GAP <= top, "Numbers at " + numberPct + " end above letters at " + pct);
                check(near(numberBottom - GridLook.NUMBER_SIZE * numberPct / 100f * GridLook.CAP, number[1], 1e-6), "A number keeps its top edge: " + numberPct);
                check(GridLook.NUMBER_LEFT + 3 * digit * GridLook.NUMBER_SIZE * numberPct / 100f < guard[0], "Three digits end before the repair preview mark: " + numberPct);
                // A rebus on one line. Over a corner mark it sits higher: above the mark, and still under the number.
                for (float rebus : rebusSizes) for (int corner : new int[] { GridLook.MARK_LOCK, GridLook.MARK_TROUBLE, GridLook.MARKS_CORNER | otherMarks }) {
                    final float lifted = GridLook.lineBaseline(2, rebus, scale, corner);
                    check(lifted <= lock[1] - .02f + 1e-5f && lifted <= flag[1] - .02f + 1e-5f, "A rebus ends above the corner marks: " + pct);
                    check(numberBottom + GridLook.SIZE_GAP <= lifted - rebus * scale * GridLook.CAP, "A lifted rebus stays under numbers at " + numberPct + ": " + pct);
                }
            }
            for (float rebus : rebusSizes) for (int length = 2; length <= GridLook.ONE_LINE; length++)
                check(GridLook.lineBaseline(length, rebus, scale, 0) == GridLook.letterBaseline(rebus, scale) && GridLook.lineBaseline(length, rebus, scale, otherMarks) == GridLook.letterBaseline(rebus, scale), "A rebus without a corner mark sits where the letters sit: " + pct);
        }
        // At the standard size every baseline is the 1.0 baseline, whatever is drawn; only a rebus over a corner mark moves.
        for (float size : new float[] { GridLook.LETTER_SIZE, GridLook.REBUS_SIZE, GridLook.LONG_SIZE }) for (int length = 1; length <= GridLook.ONE_LINE; length++) {
            check(GridLook.lineBaseline(length, size, 1f, 0) == GridLook.LETTER_BASELINE && GridLook.lineBaseline(length, size, 1f, otherMarks) == GridLook.LETTER_BASELINE, "The 1.0 baseline");
            check(GridLook.lineBaseline(length, size, 1f, GridLook.MARK_LOCK) == (length == 1 ? GridLook.LETTER_BASELINE : GridLook.REBUS_CLEAR), "Only a rebus over a corner mark is lifted");
        }
        check(GridLook.numberBaseline(1f) == GridLook.NUMBER_BASELINE && GridLook.MARKS_CORNER == (GridLook.MARK_LOCK | GridLook.MARK_TROUBLE) && (GridLook.MARKS_BELOW & GridLook.MARKS_CORNER) == GridLook.MARKS_CORNER, "The 1.0 number baseline; the corner marks are two of the marks below");
        // Known limit, stated rather than hidden: at the standard size the tail of a Q reaches into the repeat bar, by less than half
        // the bar's thickness. The grid draws the letter over the bar, so the Q stays whole.
        final float tailAtStandard = GridLook.LETTER_BASELINE + tail * GridLook.LETTER_SIZE;
        check(tailAtStandard > GridLook.REPEAT_TOP && tailAtStandard - GridLook.REPEAT_TOP < (GridLook.REPEAT_BOTTOM - GridLook.REPEAT_TOP) / 2, "The tail of a Q touches the top of the repeat bar and no more: " + tailAtStandard);
        // A long rebus: 1.0's third row would run through the bar; the tighter rows end above it.
        check(GridLook.ROW_BASELINE + (GridLook.ROWS - 1) * GridLook.ROW_PITCH > GridLook.REPEAT_TOP && GridLook.ROW_BASELINE + (GridLook.ROWS - 1) * GridLook.ROW_PITCH_TIGHT < GridLook.REPEAT_TOP, "Tighter rebus rows clear the marks under the letter");
        check(GridLook.ROW_PITCH_TIGHT >= GridLook.LONG_SIZE * GridLook.CAP * 1.05f, "Tighter rebus rows do not overlap each other");
    }

    // ----- The content description -----

    private static void descriptions() {
        check(GridLook.describe(15, 0, true, 0, 0, null, 0).equals("Crossword grid, 15 by 15."), "Nothing selected");
        check(GridLook.describe(21, 0, false, 0, 0, null, GridLook.BLOCK).equals("Crossword grid, 21 by 21. Black square."), "A block");
        check(GridLook.describe(15, 12, true, 3, 7, "A", GridLook.ENTERED).equals("Crossword grid, 15 by 15. 12 Across, square 3 of 7, A."), "An entered letter");
        check(GridLook.describe(15, 4, false, 1, 5, "Q", 0).equals("Crossword grid, 15 by 15. 4 Down, square 1 of 5, Q suggested."), "A suggested letter");
        check(GridLook.describe(15, 4, false, 2, 5, " ", 0).equals("Crossword grid, 15 by 15. 4 Down, square 2 of 5, empty."), "An empty square");
        check(GridLook.describe(15, 4, false, 2, 5, null, GridLook.TROUBLE).equals("Crossword grid, 15 by 15. 4 Down, square 2 of 5, empty, problem."), "A stuck square");
        check(GridLook.describe(21, 30, true, 5, 9, "STAR", GridLook.ENTERED | GridLook.LOCKED | GridLook.STRICT | GridLook.ADVISORY | GridLook.CIRCLE).equals("Crossword grid, 21 by 21. 30 Across, square 5 of 9, STAR, locked, repeat, circled."), "A locked rebus in a strict repeat");
        check(GridLook.describe(15, 7, true, 1, 3, "E", GridLook.ENTERED | GridLook.ADVISORY | GridLook.PROTECTED).equals("Crossword grid, 15 by 15. 7 Across, square 1 of 3, E, possible repeat, protected."), "An advisory repeat in a repair preview");
        for (int state = 0; state < GridLook.STATES; state++) {
            String text = GridLook.describe(15, 1, true, 1, 3, "A", state);
            check(text.length() <= 120 && !text.contains("Tap") && !text.contains("tap") && !text.contains("Pinch"), "The description is short and gives no instructions: " + state);
        }
    }
}
