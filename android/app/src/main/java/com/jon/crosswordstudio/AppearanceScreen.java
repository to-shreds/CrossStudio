package com.jon.crosswordstudio;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Appearance for all puzzles: the colors and sizes of the grid, the typing keys and the clue
 * views. A sample drawn by the real {@link GridView} stays in view while the choices scroll, with
 * a few keys and two clue rows beside it. A choice shows in the sample at once and is stored at
 * once, with one exception: colors that break a rule of {@link Appearance#RULES}, and a number
 * size that reaches the letters, show in the sample with the reason and are held back until they
 * pass, so no view ever gets an unreadable set. Holding a set back, rather than refusing each
 * step, is what lets a dark grid be reached from a light one: its squares and its letters have
 * to change together.
 */
public final class AppearanceScreen extends LinearLayout {
    private static final int INK = Color.rgb(19,45,50), PAPER = Color.rgb(244,245,241), TEAL = Color.rgb(22,115,107), MUTED = Color.rgb(84,101,105), WARN = Color.rgb(156,48,28);
    private static final int PLATE = Color.rgb(235,240,235), HAIRLINE = Color.rgb(214,220,216), KEY_PANEL = Color.rgb(222,228,225);

    // ----- The sample -----

    /** The sample is the top left corner of a 15 by 15 grid. Every square outside the part shown is a block, so its clue numbers run from 1. */
    private static final int SIZE = 15, COLUMNS = 7;
    /** Its squares: '#' is a block and '*' the rebus square. */
    private static final String[] LETTERS = { "TAG#PAL", "EPITOME", "ENR*LED", "TELLING", "HAS#ODE" };
    private static final String REBUS = "OL";
    /** How each square is filled: E entered, s suggested, a space empty. */
    private static final String[] FILLED = { "EEE#EEE", "EEEEEEE", "EEEEEEE", "sssssss", "sss#   " };
    /** 7 Across is locked; the cursor starts in 9 Across; the circle is in 4 Across. */
    private static final int LOCKED_ROW = 1, CURSOR = 2 * SIZE + 1, CIRCLE = 5;
    /** Row, first column and length of the answer in a strict repeat, of the one in an advisory repeat, and of the squares in trouble. */
    private static final int[] STRICT = { 0, 0, 3 }, ADVISORY = { 4, 0, 3 }, TROUBLE = { 4, 4, 3 };
    private static final String[][] CLUES = { { "1A TAG", "Label" }, { "4A PAL", "Buddy" } };
    private static final String[] KEYS = { "Q", "W", "E" };

    // ----- Sizes in dp -----

    /** The sample grid; its squares come out near the size of a 15 by 15 grid on a phone. */
    private static final int GRID_WIDTH_DP = 188, GRID_HEIGHT_DP = 152;
    /** The room one key has on a phone 360 dp wide: a tenth of the row inside the key panel. */
    private static final float KEY_SLOT_DP = 35.4f;
    /** Width of the sample beside the choices when the screen is wider than tall. */
    private static final int SIDE_DP = 328;
    private static final int CHIP_COLUMNS = 3;
    /** A label that does not fit its button is drawn smaller, down to this size in sp, before it is cut. */
    private static final int LEAST_LABEL_SP = 9, LABEL_SP = 13;

    private interface Value { int now(); }
    private interface Change { Map<String, Object> to(int value); }

    private final SharedPreferences prefs;
    private final List<Runnable> syncs = new ArrayList<>();
    private final Puzzle sample = sample();
    private final Button[] chips = new Button[Appearance.ITEMS.length];
    private final float[] hsv = new float[3];
    /** The choices on screen. They are the stored choices, except for a set that is held back. */
    private Map<String, Object> draft;
    /** What the last preset or reset replaced, on screen and in the preferences; null after any other choice. */
    private Map<String, Object> undo, undoStored;
    private Appearance look;
    /** The color in the editor, or null when it is closed. */
    private Appearance.Item open;
    private String entryProblem;
    private boolean loading, sliding;
    private GridView grid;
    private LinearLayout split, top, controls, body, editor;
    private ScrollView scroll;
    private TextView status, editorName;
    private EditText hexField;
    private SeekBar hue, saturation, brightness;
    private GradientDrawable editorSwatch;

    public AppearanceScreen(Context context, SharedPreferences prefs, Runnable back) {
        this(context, prefs, back, null);
    }
    public AppearanceScreen(Context context, SharedPreferences prefs, Runnable back, Runnable layouts) {
        super(context); this.prefs = prefs;
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        draft = new HashMap<>(prefs.getAll());

        LinearLayout header = row(); header.setPadding(dp(8), 0, dp(8), 0);
        Button leave = fit(button("‹ Settings", back)); leave.setContentDescription("Back to Settings");
        header.addView(leave, new LayoutParams(dp(80), dp(40)));
        TextView title = text("Appearance", 18, INK); title.setTypeface(null, Typeface.BOLD); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(10), 0, dp(4), 0); title.setAccessibilityHeading(true);
        header.addView(title, new LayoutParams(0, -2, 1));
        Button undoButton = fit(button("Undo", this::undo));
        header.addView(undoButton, new LayoutParams(dp(56), dp(40)));
        Button resetAll = fit(button("Reset all", () -> bulk(Appearance.resetAllChange())));
        LayoutParams resetLp = new LayoutParams(dp(76), dp(40)); resetLp.setMargins(dp(6), 0, 0, 0); header.addView(resetAll, resetLp);
        syncs.add(() -> {
            undoButton.setVisibility(undo == null ? INVISIBLE : VISIBLE);
            boolean touched = false;
            for (int group = 0; group < Appearance.GROUPS.length; group++) touched |= !Appearance.untouched(draft, group);
            enable(resetAll, touched);
        });
        addView(header, new LayoutParams(-1, dp(48)));

        top = new LinearLayout(context); top.setOrientation(VERTICAL);
        top.addView(preview(), new LayoutParams(-1, -2));
        status = text("", 12, WARN); status.setSingleLine(true); status.setEllipsize(TextUtils.TruncateAt.END); status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(dp(10), 0, dp(10), 0); status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        top.addView(status, new LayoutParams(-1, dp(20)));

        controls = new LinearLayout(context); controls.setOrientation(VERTICAL);
        View line = new View(context); line.setBackgroundColor(HAIRLINE); controls.addView(line, new LayoutParams(-1, dp(1)));
        scroll = new ScrollView(context) {
            @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                // The color editor took room at the bottom: keep the chip it edits in view.
                if (h < oldh && open != null) { final View chip = chips[open.index]; post(() -> chip.requestRectangleOnScreen(new Rect(0, 0, chip.getWidth(), chip.getHeight()), false)); }
            }
        };
        body = new LinearLayout(context); body.setOrientation(VERTICAL); body.setPadding(dp(12), dp(4), dp(12), dp(24));
        scroll.addView(body); controls.addView(scroll, new LayoutParams(-1, 0, 1));
        if (layouts != null) body.addView(button("Button layout", layouts), new LayoutParams(-1, dp(44)));
        choices();
        editor = editor(); controls.addView(editor, new LayoutParams(-1, -2));

        split = new LinearLayout(context); split.addView(top); split.addView(controls);
        addView(split, new LayoutParams(-1, 0, 1));
        arrange(); refresh(false);
    }

    /** Upright: the sample above the choices. Wider than tall: the sample beside them, so the choices keep their height. */
    private void arrange() {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        split.setOrientation(wide ? HORIZONTAL : VERTICAL);
        top.setLayoutParams(wide ? new LayoutParams(dp(SIDE_DP), -1) : new LayoutParams(-1, -2));
        controls.setLayoutParams(wide ? new LayoutParams(0, -1, 1) : new LayoutParams(-1, 0, 1));
    }

    @Override protected void onConfigurationChanged(Configuration configuration) { super.onConfigurationChanged(configuration); arrange(); }

    // ----- The sample -----

    private static Puzzle sample() {
        Puzzle p = new Puzzle(SIZE);
        java.util.Arrays.fill(p.blocks, true);
        p.suggestion = new char[SIZE * SIZE]; java.util.Arrays.fill(p.suggestion, ' ');
        for (int row = 0; row < LETTERS.length; row++) for (int column = 0; column < COLUMNS; column++) {
            final int cell = row * SIZE + column; final char letter = LETTERS[row].charAt(column), filled = FILLED[row].charAt(column);
            if (letter == '#') continue;
            p.blocks[cell] = false;
            if (filled == 'E') p.setManualToken(cell, letter == '*' ? REBUS : String.valueOf(letter));
            else if (filled == 's') p.suggestion[cell] = letter;
        }
        p.lock(p.entryAt(LOCKED_ROW * SIZE, true));
        p.circles[CIRCLE] = true; p.selected = CURSOR; p.across = true;
        return p;
    }

    private static Set<Integer> squares(int[] run) {
        Set<Integer> out = new HashSet<>();
        for (int k = 0; k < run[2]; k++) out.add(run[0] * SIZE + run[1] + k);
        return out;
    }

    /** The sample grid with two clue rows and a few keys beside it. Tapping a square moves the cursor, as on the grid. */
    private View preview() {
        Context context = getContext();
        LinearLayout panel = new LinearLayout(context); panel.setOrientation(HORIZONTAL); panel.setBaselineAligned(false); panel.setPadding(dp(8), dp(2), dp(8), 0);
        grid = new GridView(context, (cell, repeat) -> {
            if (repeat && !sample.blocks[cell]) sample.across = !sample.across;
            sample.selected = cell; grid.bind(sample);
        });
        grid.bind(sample); grid.showWindow(0, 0, COLUMNS, LETTERS.length);
        grid.showRepeats(squares(STRICT), squares(ADVISORY)); grid.showTrouble(squares(TROUBLE));
        panel.addView(grid, new LayoutParams(dp(GRID_WIDTH_DP), dp(GRID_HEIGHT_DP)));

        LinearLayout side = new LinearLayout(context); side.setOrientation(VERTICAL); side.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout rows = new LinearLayout(context); rows.setOrientation(VERTICAL);
        syncs.add(() -> rows.setBackgroundColor(look.clueBackground));
        for (String[] sampleClue : CLUES) {
            LinearLayout row = new LinearLayout(context); row.setOrientation(HORIZONTAL);
            TextView answer = text(sampleClue[0], 14, INK); answer.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); answer.setIncludeFontPadding(false); answer.setSingleLine(true);
            TextView clue = text(sampleClue[1], 14, INK); clue.setIncludeFontPadding(false); clue.setSingleLine(true); clue.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(answer, new LayoutParams(-2, -2)); row.addView(clue, new LayoutParams(0, -2, 1)); rows.addView(row);
            syncs.add(() -> {
                answer.setTextColor(look.clueText); clue.setTextColor(look.clueText);
                answer.setTextSize(look.clueFontSp); clue.setTextSize(look.clueFontSp);
                // As the All clues list lays a row out: one line of text centered in the least row height, never less than the padding.
                Paint.FontMetricsInt metrics = clue.getPaint().getFontMetricsInt();
                int space = Math.max(dp(look.clueRowPadDp), (dp(look.clueRowHeightDp) - (metrics.descent - metrics.ascent) + 1) / 2);
                answer.setPadding(dp(4), space, dp(4), space); clue.setPadding(dp(4), space, dp(6), space);
            });
        }
        side.addView(rows, new LayoutParams(-1, -2));

        // The keys of the grid screen: white, bold, on the gray key panel.
        LinearLayout keys = row(); keys.setBackgroundColor(KEY_PANEL); keys.setPadding(dp(3), dp(3), dp(3), dp(4));
        for (String letter : KEYS) {
            Button key = button(letter, () -> { }); key.setTypeface(null, Typeface.BOLD); key.setPadding(0, 0, 0, 0); key.setClickable(false); key.setFocusable(false);
            GradientDrawable face = new GradientDrawable(); face.setColor(Color.WHITE); face.setCornerRadius(dp(5)); key.setBackground(face);
            keys.addView(key);
            syncs.add(() -> {
                final int gap = dp(look.keyGapDp), sideGap = dp(look.keySideGapDp()), width = dp(KEY_SLOT_DP) - 2 * sideGap, height = dp(look.keyHeightDp);
                LayoutParams now = (LayoutParams) key.getLayoutParams();
                if (now.width != width || now.height != height || now.topMargin != gap || now.leftMargin != sideGap) {
                    LayoutParams next = new LayoutParams(width, height); next.setMargins(sideGap, gap, sideGap, gap); key.setLayoutParams(next);
                }
                key.setTextSize(look.keyTextSp);
            });
        }
        LayoutParams keysLp = new LayoutParams(-2, -2); keysLp.setMargins(0, dp(4), 0, 0); side.addView(keys, keysLp);
        LayoutParams sideLp = new LayoutParams(0, -2, 1); sideLp.setMargins(dp(8), 0, 0, 0); panel.addView(side, sideLp);
        return panel;
    }

    // ----- The choices -----

    private void choices() {
        LinearLayout presets = row();
        for (String name : Appearance.PRESETS) {
            Button choice = fit(button(Appearance.presetLabel(name), () -> bulk(Appearance.presetChange(name))));
            choice.setContentDescription(Appearance.presetLabel(name) + " colors");
            presets.addView(choice, cell());
            syncs.add(() -> mark(choice, name.equals(look.preset())));
        }
        body.addView(presets);

        heading(Appearance.GRID);
        chips(Appearance.GRID);
        stepper(Appearance.LETTER_PCT); stepper(Appearance.NUMBER_PCT);

        heading(Appearance.KEYBOARD);
        stepper(Appearance.KEY_HEIGHT_DP); stepper(Appearance.KEY_GAP_DP); stepper(Appearance.KEY_TEXT_SP);

        // The All clues list keeps its own keys; they are edited here by name.
        heading(Appearance.CLUES);
        LinearLayout densities = row();
        for (String name : Appearance.DENSITIES) {
            Button choice = fit(button(Appearance.densityLabel(name), () -> edit(Appearance.densityChange(name))));
            choice.setContentDescription(Appearance.densityLabel(name) + " rows");
            densities.addView(choice, cell());
            syncs.add(() -> mark(choice, name.equals(look.clueDensity)));
        }
        body.addView(densities);
        stepper("Text size", "Clues text size", " sp", Appearance.CLUE_FONT_MIN, Appearance.CLUE_FONT_MAX, 1, () -> look.clueFontSp, value -> Appearance.clueChange(Appearance.CLUE_FONT_SP, value));
        stepper("Padding", "Clues padding", " dp", Appearance.CLUE_PAD_MIN, Appearance.CLUE_PAD_MAX, 1, () -> look.clueRowPadDp, value -> Appearance.clueChange(Appearance.CLUE_ROW_PAD_DP, value));
        stepper("Row height", "Clues row height", " dp", Appearance.CLUE_HEIGHT_MIN, Appearance.CLUE_HEIGHT_MAX, 2, () -> look.clueRowHeightDp, value -> Appearance.clueChange(Appearance.CLUE_ROW_HEIGHT_DP, value));
        chips(Appearance.CLUES);
    }

    private static String spoken(Appearance.Item item) { return Appearance.GROUPS[item.group] + " " + item.label.toLowerCase(java.util.Locale.ROOT); }

    /** The name of a view with its reset. */
    private void heading(int group) {
        LinearLayout row = row(); row.setPadding(dp(2), dp(10), dp(2), dp(2));
        TextView name = text(Appearance.GROUPS[group], 16, TEAL); name.setTypeface(null, Typeface.BOLD); name.setAccessibilityHeading(true);
        row.addView(name, new LayoutParams(0, -2, 1));
        Button reset = fit(button("Reset", () -> bulk(Appearance.resetChange(group)))); reset.setContentDescription("Reset " + Appearance.GROUPS[group]);
        row.addView(reset, new LayoutParams(dp(72), dp(36)));
        syncs.add(() -> enable(reset, !Appearance.untouched(draft, group)));
        body.addView(row);
    }

    private LayoutParams cell() { LayoutParams lp = new LayoutParams(0, dp(40), 1); lp.setMargins(dp(2), dp(2), dp(2), dp(2)); return lp; }

    /** The colors of a view, three to a row. Tapping one opens it in the editor; tapping it again closes the editor. */
    private void chips(int group) {
        LinearLayout row = null; int count = 0;
        for (Appearance.Item item : Appearance.ITEMS) {
            if (item.group != group || !item.color) continue;
            if (count++ % CHIP_COLUMNS == 0) { row = row(); body.addView(row); }
            row.addView(chip(item), cell());
        }
        // Blank cells keep the chips of a short last row at the width of the others.
        for (; count % CHIP_COLUMNS != 0; count++) row.addView(new View(getContext()), cell());
    }

    private Button chip(Appearance.Item item) {
        GradientDrawable swatch = new GradientDrawable(); swatch.setSize(dp(20), dp(20)); swatch.setCornerRadius(dp(4)); swatch.setStroke(dp(1), MUTED);
        Button chip = fit(button(item.label, () -> open(open == item ? null : item)));
        chip.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); chip.setPadding(dp(8), 0, dp(4), 0);
        chip.setCompoundDrawablesRelativeWithIntrinsicBounds(swatch, null, null, null); chip.setCompoundDrawablePadding(dp(6));
        chips[item.index] = chip;
        syncs.add(() -> { final int color = look.value(item); swatch.setColor(color); mark(chip, open == item); describe(chip, spoken(item) + ", " + Appearance.hex(color)); });
        return chip;
    }

    private void stepper(Appearance.Item item) {
        stepper(item.label, spoken(item), item.unit, item.low, item.high, item.step, () -> look.value(item), value -> Appearance.change(item, value));
    }

    /** A number between a minus and a plus button. */
    private void stepper(String label, String spoken, String unit, int low, int high, int step, Value value, Change change) {
        LinearLayout row = row(); row.setPadding(dp(2), 0, dp(2), 0);
        row.addView(text(label, 14, INK), new LayoutParams(0, -2, 1));
        Button less = button("−", () -> edit(change.to(Math.max(low, value.now() - step)))); less.setTextSize(18); less.setContentDescription(spoken + ", less");
        TextView shown = text("", 14, INK); shown.setGravity(Gravity.CENTER); shown.setSingleLine(true);
        Button more = button("+", () -> edit(change.to(Math.min(high, value.now() + step)))); more.setTextSize(18); more.setContentDescription(spoken + ", more");
        row.addView(less, new LayoutParams(dp(48), dp(36))); row.addView(shown, new LayoutParams(dp(64), -2)); row.addView(more, new LayoutParams(dp(48), dp(36)));
        syncs.add(() -> { final int now = value.now(); set(shown, now + unit); describe(shown, spoken + " " + now + unit); enable(less, now > low); enable(more, now < high); });
        body.addView(row, new LayoutParams(-1, dp(42)));
    }

    // ----- The color editor, docked under the choices -----

    private LinearLayout editor() {
        Context context = getContext();
        LinearLayout box = new LinearLayout(context); box.setOrientation(VERTICAL); box.setBackgroundColor(Color.WHITE); box.setPadding(dp(10), dp(4), dp(10), dp(6)); box.setVisibility(GONE);
        LinearLayout first = row();
        editorSwatch = new GradientDrawable(); editorSwatch.setCornerRadius(dp(4)); editorSwatch.setStroke(dp(1), MUTED);
        View swatch = new View(context); swatch.setBackground(editorSwatch); first.addView(swatch, new LayoutParams(dp(28), dp(28)));
        editorName = text("", 15, INK); editorName.setTypeface(null, Typeface.BOLD); editorName.setSingleLine(true); editorName.setEllipsize(TextUtils.TruncateAt.END); editorName.setPadding(dp(8), 0, dp(4), 0);
        first.addView(editorName, new LayoutParams(0, -2, 1));
        hexField = new EditText(context); hexField.setTextSize(15); hexField.setTextColor(INK); hexField.setHint("#RRGGBB"); hexField.setSingleLine(true);
        hexField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexField.setTypeface(Typeface.MONOSPACE); hexField.setFilters(new InputFilter[] { new InputFilter.LengthFilter(7) }); hexField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        hexField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) { if (!loading && open != null) typed(text.toString().trim()); }
        });
        // Leaving the field with half a color in it puts the color in use back.
        hexField.setOnFocusChangeListener((view, focused) -> { if (!focused && open != null) { entryProblem = null; refresh(false); } });
        first.addView(hexField, new LayoutParams(dp(96), dp(44)));
        Button standard = fit(button("Reset", () -> { if (open != null) edit(Collections.<String, Object>singletonMap(open.key, null)); }));
        standard.setContentDescription("Reset this color");
        syncs.add(() -> enable(standard, open != null && draft.containsKey(open.key)));
        LayoutParams standardLp = new LayoutParams(dp(60), dp(36)); standardLp.setMargins(dp(6), 0, dp(6), 0); first.addView(standard, standardLp);
        Button close = button("✕", () -> open(null)); close.setContentDescription("Close the color editor");
        first.addView(close, new LayoutParams(dp(44), dp(36)));
        syncs.add(() -> { if (open != null) editorSwatch.setColor(look.value(open)); });
        box.addView(first, new LayoutParams(-1, dp(46)));
        hue = slider(box, "Hue", 359, 0, 1f); saturation = slider(box, "Saturation", 100, 1, 100f); brightness = slider(box, "Brightness", 100, 2, 100f);
        return box;
    }

    /** One of the three sliders: it moves only its own part of the color, so the other two keep their exact values. */
    private SeekBar slider(LinearLayout box, String label, int most, int part, float scale) {
        LinearLayout row = row();
        row.addView(text(label, 13, MUTED), new LayoutParams(dp(84), -2));
        SeekBar bar = new SeekBar(getContext()); bar.setMax(most); bar.setContentDescription(label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) { if (fromUser && open != null) { hsv[part] = progress / scale; slide(); } }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { sliding = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { sliding = false; store(); }
        });
        row.addView(bar, new LayoutParams(0, dp(36), 1)); box.addView(row);
        return bar;
    }

    private void open(Appearance.Item item) {
        if (item == null) {
            hexField.clearFocus();
            InputMethodManager input = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (input != null) input.hideSoftInputFromWindow(getWindowToken(), 0);
        }
        open = item; entryProblem = null; editor.setVisibility(item == null ? GONE : VISIBLE);
        refresh(false);
    }

    /** Shows the open color in the editor: its name, its #RRGGBB form and its place on the three sliders. */
    private void load() {
        final int color = look.value(open); final String hex = Appearance.hex(color);
        loading = true;
        set(editorName, open.label);
        if (!hex.contentEquals(hexField.getText())) hexField.setText(hex);
        Color.colorToHSV(color, hsv); place();
        loading = false;
    }

    private void place() { hue.setProgress(Math.round(hsv[0])); saturation.setProgress(Math.round(hsv[1] * 100)); brightness.setProgress(Math.round(hsv[2] * 100)); }

    /** A slider moved: the sample follows at once, and the color is stored when the finger lifts. */
    private void slide() {
        final int color = Color.HSVToColor(hsv);
        undo = undoStored = null; entryProblem = null; draft = Appearance.applied(draft, Appearance.change(open, color));
        loading = true; hexField.setText(Appearance.hex(color)); loading = false;
        if (!sliding) store();
        refresh(true);
    }

    /** Text in the field: a color is taken as soon as it is whole, with or without the number sign. */
    private void typed(String text) {
        if (text.length() == 6 && text.charAt(0) != '#') text = "#" + text;
        final Integer color = Appearance.parse(text);
        entryProblem = color == null && text.length() >= 7 ? "Use #RRGGBB" : null;
        if (color != null) {
            Color.colorToHSV(color, hsv); place();
            undo = undoStored = null; draft = Appearance.applied(draft, Appearance.change(open, color)); store();
        }
        refresh(true);
    }

    // ----- Choosing, storing and showing -----

    /** One choice. */
    private void edit(Map<String, Object> change) {
        undo = undoStored = null; entryProblem = null; draft = Appearance.applied(draft, change);
        store(); refresh(false);
    }

    /** A preset or a reset: many choices at once, which Undo takes back. */
    private void bulk(Map<String, Object> change) {
        final Map<String, ?> stored = prefs.getAll();
        final Map<String, Object> before = new LinkedHashMap<>(), storedBefore = new LinkedHashMap<>();
        for (String key : change.keySet()) { before.put(key, draft.get(key)); storedBefore.put(key, stored.get(key)); }
        draft = Appearance.applied(draft, change); undo = before; undoStored = storedBefore; entryProblem = null;
        store(); refresh(false);
    }

    private void undo() {
        if (undo == null) return;
        SharedPreferences.Editor edit = prefs.edit();
        for (Map.Entry<String, Object> held : undoStored.entrySet()) put(edit, held.getKey(), held.getValue());
        edit.apply();
        draft = Appearance.applied(draft, undo); undo = undoStored = null; entryProblem = null;
        store(); refresh(false);
    }

    /** Stores the choices on screen. A set that breaks a rule (the colors of a view, or the two grid sizes)
     * is held back, so the preferences keep the last set that passed; everything else is stored all the same. */
    private void store() {
        final boolean[] held = Appearance.held(draft);
        SharedPreferences.Editor edit = prefs.edit();
        for (Appearance.Item item : Appearance.ITEMS) if (!held[item.index]) put(edit, item.key, draft.get(item.key));
        for (String key : new String[] { Appearance.CLUE_DENSITY, Appearance.CLUE_FONT_SP, Appearance.CLUE_ROW_PAD_DP, Appearance.CLUE_ROW_HEIGHT_DP }) put(edit, key, draft.get(key));
        edit.apply();
    }

    /** A value of another type was not written by this screen and is left alone. */
    private static void put(SharedPreferences.Editor edit, String key, Object value) {
        if (value == null) edit.remove(key);
        else if (value instanceof String) edit.putString(key, (String) value);
        else if (value instanceof Integer) edit.putInt(key, (Integer) value);
    }

    /** Brings the sample and every control in line with the choices. The editor keeps what is being typed or dragged in it. */
    private void refresh(boolean fromEditor) {
        look = Appearance.unchecked(draft);
        grid.setAppearance(look);
        if (open != null && !fromEditor) load();
        for (Runnable sync : syncs) sync.run();
        final String held = Appearance.problem(draft);
        set(status, entryProblem != null ? entryProblem : held != null ? "Not applied: " + held : "");
    }

    // ----- Small parts -----

    /** The chosen one of a set of buttons: bold with an outline, and selected for a screen reader. */
    private void mark(Button button, boolean on) {
        if (button.isSelected() == on) return;
        button.setSelected(on); button.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        ((GradientDrawable) button.getBackground()).setStroke(on ? dp(2) : 0, TEAL);
    }

    private static void enable(View view, boolean on) { if (view.isEnabled() != on) { view.setEnabled(on); view.setAlpha(on ? 1f : .4f); } }
    private static void set(TextView view, String value) { if (!value.contentEquals(view.getText())) view.setText(value); }
    private static void describe(View view, String value) { CharSequence now = view.getContentDescription(); if (now == null || !value.contentEquals(now)) view.setContentDescription(value); }

    private LinearLayout row() { LinearLayout row = new LinearLayout(getContext()); row.setOrientation(HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setBaselineAligned(false); return row; }
    private TextView text(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String label, Runnable action) {
        Button b = new Button(getContext()); b.setText(label); b.setAllCaps(false); b.setTextSize(LABEL_SP); b.setTextColor(INK);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(4), 0, dp(4), 0);
        GradientDrawable plate = new GradientDrawable(); plate.setColor(PLATE); plate.setCornerRadius(dp(6)); b.setBackground(plate);
        b.setOnClickListener(view -> action.run()); return b;
    }
    /** Keeps a label on one line inside its button at any width and font scale: smaller before it is cut. */
    private static Button fit(Button button) {
        button.setMaxLines(1); button.setEllipsize(TextUtils.TruncateAt.END);
        button.setAutoSizeTextTypeUniformWithConfiguration(LEAST_LABEL_SP, LABEL_SP, 1, TypedValue.COMPLEX_UNIT_SP);
        return button;
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
