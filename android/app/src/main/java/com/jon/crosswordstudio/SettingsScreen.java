package com.jon.crosswordstudio;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

/**
 * Settings: a fixed bar and one scrolling list of rows, grouped by subject. A row is a name with
 * its control beside it. A tinted row is this puzzle's own choice; directly under a setting for
 * all puzzles it is that setting's override. Changes save at once; the grid refills with the new
 * choices when the constructor returns to it. What the settings mean is in Help, not here.
 */
public final class SettingsScreen extends LinearLayout {
    public interface Host {
        Puzzle puzzle();
        SharedPreferences prefs();
        /** A setting for this puzzle changed; remember it for Undo and autosave it. */
        void puzzleChanged(Runnable change);
        void back();
        void appearance();
        void buttonLayouts();
        void wordRatings();
        void protectedAnswers();
        void history();
        void aiSettings();
        void help();
        void credits();
        void allowedRepeats();
        void resetVocabulary();
    }
    private static final int INK = Color.rgb(19,45,50), TEAL = Color.rgb(22,115,107), MUTED = Color.rgb(84,101,105), PAPER = Color.rgb(244,245,241);
    /** The first option of every override row: this puzzle uses the setting for all puzzles. */
    static final String SAME = "Same as all puzzles";
    private final Host host;
    private final LinearLayout body;
    static final class State { String open = ""; boolean overrides; int scroll; }
    private final State state;
    private final ScrollView scroll;
    private String effective = "";

    public SettingsScreen(Context context, Host host) {
        this(context, host, new State());
    }
    SettingsScreen(Context context, Host host, State state) {
        super(context); this.host = host; this.state = state;
        // The bars' insets become this view's padding, so nothing starts under the status bar.
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(INK);
        Button back = button("‹ Grid", () -> host.back()); back.setContentDescription("Back to the grid"); back.setTextColor(Color.WHITE); back.setBackgroundColor(Color.TRANSPARENT);
        header.addView(back, new LayoutParams(dp(80), dp(48)));
        TextView title = text("Settings", 20, Color.WHITE); title.setTypeface(null, Typeface.BOLD); title.setAccessibilityHeading(true);
        header.addView(title, new LayoutParams(0, -2, 1));
        addView(header);
        scroll = new ScrollView(context);
        body = new LinearLayout(context); body.setOrientation(VERTICAL); body.setPadding(dp(10), dp(2), dp(10), dp(16));
        scroll.addView(body); addView(scroll, new LayoutParams(-1, 0, 1));
        render();
        scroll.post(() -> scroll.scrollTo(0, state.scroll));
        scroll.setOnScrollChangeListener((v,x,y,ox,oy) -> state.scroll = y);
    }

    private void render() {
        body.removeAllViews();
        Puzzle p = host.puzzle();
        SharedPreferences prefs = host.prefs();
        FillSettings s = FillSettings.from(prefs.getAll());

        if (section("Fill & search")) {
            choice("Word scoring", new String[] { "Advanced", "Standard" }, s.advanced ? 0 : 1, i -> prefs.edit().putBoolean("advancedFill", i == 0).commit());
            String[] fillModes = { "default", "standard", "advanced" };
            override("Word scoring", new String[] { SAME, "Standard", "Advanced" }, index(fillModes, p.fillMode), i -> p.fillMode = fillModes[i]);
            String[] intensities = { FillSettings.QUICK, FillSettings.BALANCED, FillSettings.BEST };
            String[] intensityNames = { "Quick", "Balanced", "Best quality" };
            choice("Search intensity", intensityNames, index(intensities, s.intensity), i -> prefs.edit().putString("searchIntensity", intensities[i]).commit());
            override("Search intensity", withSame(intensityNames), index(withDefault(intensities), p.intensityMode), i -> p.intensityMode = withDefault(intensities)[i]);
            Integer[] seconds = { 10, 20, 30, 45, 60, 90, 120 };
            String[] secondNames = new String[seconds.length]; for (int i = 0; i < seconds.length; i++) secondNames[i] = seconds[i] + " seconds";
            choice("Quick allowance", secondNames, indexOf(seconds, s.quickSeconds), i -> prefs.edit().putInt("quickSeconds", seconds[i]).commit());
            choice("Balanced allowance", secondNames, indexOf(seconds, s.balancedSeconds), i -> prefs.edit().putInt("balancedSeconds", seconds[i]).commit());
            choice("Best quality allowance", secondNames, indexOf(seconds, s.bestSeconds), i -> prefs.edit().putInt("bestSeconds", seconds[i]).commit());
            overrides();
        }
        if (section("Word lists & ratings")) {
            // The word list is this puzzle's own choice; a new puzzle starts with the one of the puzzle it was created from.
            String[] profiles = { Puzzle.CURATED, Puzzle.FAMILIAR, Puzzle.CLEAN, Puzzle.BROADER };
            String[] profileNames = new String[profiles.length]; for (int i = 0; i < profiles.length; i++) profileNames[i] = Puzzle.profileName(profiles[i]);
            puzzleChoice("Word list, this puzzle", profileNames, index(profiles, p.profile()), i -> p.setProfile(profiles[i]));
            action("Word ratings", "", () -> host.wordRatings(), false);
            toggle("Track filler reuse across my saved puzzles", s.vocabularyTracking, on -> prefs.edit().putBoolean("vocabularyTracking", on).commit(), false);
            Integer[] thresholds = { 2, 3, 4, 5 };
            choice("Treat as overused after", new String[] { "2 puzzles", "3 puzzles", "4 puzzles", "5 puzzles" }, Math.max(0, indexOf(thresholds, s.vocabularyThreshold)), i -> prefs.edit().putInt("vocabularyThreshold", thresholds[i]).commit());
            toggle("Leave this puzzle out of tracking", p.vocabularyOptOut, on -> host.puzzleChanged(() -> p.vocabularyOptOut = on), true);
            action("Clear vocabulary tracking", "", () -> host.resetVocabulary(), false);
        }
        if (section("Pangram & repeats")) {
            String[] levels = { FillSettings.OFF, FillSettings.PREFER, FillSettings.REQUIRE };
            String[] levelNames = { "Off", "Prefer", "Require" };
            choice("Pangram", levelNames, index(levels, s.pangram), i -> prefs.edit().putString("pangramPolicy", levels[i]).commit());
            override("Pangram", withSame(levelNames), index(withDefault(levels), p.pangramMode), i -> p.pangramMode = withDefault(levels)[i]);
            choice("Repeated words", levelNames, index(levels, s.duplication), i -> prefs.edit().putString("duplicationPolicy", levels[i]).commit());
            override("Repeated words", withSame(levelNames), index(withDefault(levels), p.duplicationMode), i -> p.duplicationMode = withDefault(levels)[i]);
            action("Allowed repeats, this puzzle", p.allowedRepeats.isEmpty() ? "None" : android.text.TextUtils.join(", ", p.allowedRepeats), () -> host.allowedRepeats(), true);
            String[] rareSets = { "JKQVXZ", "JQXZ", "FJKQVWXYZ" };
            choice("Rare letters", new String[] { "J K Q V X Z", "J Q X Z", "F J K Q V W X Y Z" }, Math.max(0, index(rareSets, s.rareLetters)), i -> prefs.edit().putString("rareLetters", rareSets[i]).commit());
            choice("Of each rare letter", new String[] { "At least 1", "Prefer 2", "Prefer 3" }, s.rareTarget - 1, i -> prefs.edit().putInt("rareTarget", i + 1).commit());
            toggle("Require a double pangram", s.doublePangram, on -> prefs.edit().putBoolean("doublePangram", on).commit(), false);
            LinearLayout presets = new LinearLayout(getContext());
            presets.addView(button("Recommended defaults", () -> {
                prefs.edit().putBoolean("advancedFill", true).putString("pangramPolicy", FillSettings.REQUIRE).putString("duplicationPolicy", FillSettings.REQUIRE).putString("searchIntensity", FillSettings.BALANCED).commit();
                render();
            }), new LayoutParams(0, -1, 1));
            Button legacy = button("Legacy / fast", () -> {
                prefs.edit().putBoolean("advancedFill", false).putString("pangramPolicy", FillSettings.OFF).putString("duplicationPolicy", FillSettings.OFF).putString("searchIntensity", FillSettings.BALANCED).commit();
                render();
            });
            legacy.setContentDescription("Legacy / fast: Standard scoring, no pangram or repeat requirement, Balanced search");
            LayoutParams legacyLp = new LayoutParams(0, -1, 1); legacyLp.setMargins(dp(6), 0, 0, 0); presets.addView(legacy, legacyLp);
            LayoutParams presetsLp = new LayoutParams(-1, -2); presetsLp.setMargins(0, dp(4), 0, 0); body.addView(presets, presetsLp);
            overrides();
        }
        if (section("Repair & locks")) {
            Integer[] budgets = { 10, 20, 40 };
            choice("Repair search allowance", new String[] { "10 seconds", "20 seconds", "40 seconds" }, Math.max(0, indexOf(budgets, RepairPlan.Settings.budget(prefs.getInt("repairBudget", 20)))), i -> prefs.edit().putInt("repairBudget", budgets[i]).commit());
            choice("Changes per repair", new String[] { "One answer", "Up to two answers" }, RepairPlan.Settings.changes(prefs.getInt("repairMaxChanges", 2)) - 1, i -> prefs.edit().putInt("repairMaxChanges", i + 1).commit());
            action("Locked answers, this puzzle", "", () -> host.protectedAnswers(), true);
        }
        if (section("Appearance & button layouts")) {
            action("Appearance", "", () -> host.appearance(), false);
            action("Button layout", "", () -> host.buttonLayouts(), false);
        }
        if (section("Keyboard & navigation")) {
            toggle("Show the typing keys when the grid opens", s.keyboardAtStart, on -> prefs.edit().putBoolean("keyboardAtStart", on).commit(), false);
        }
        if (section("Clues & references")) {
            toggle("Automatic NYT clue references in the clue workshop", prefs.getBoolean(ReferenceTools.AUTO, false), on -> ReferenceTools.setAutomatic(getContext(), ReferenceTools.AUTO, on, () -> post(() -> render())), false);
            toggle("NYT reference line for the selected row in All clues", prefs.getBoolean(ReferenceTools.LIST, false), on -> ReferenceTools.setAutomatic(getContext(), ReferenceTools.LIST, on, () -> post(() -> render())), false);
            action("Clue reference source and privacy", "", () -> ReferenceTools.about(getContext()), false);
        }
        if (section("History & autosave")) {
            int minutes = prefs.getInt("historyMinutes", 5);
            action("History", minutes == 0 ? "Off" : "Every " + minutes + " min, keep " + prefs.getInt("historyLimit", 100), () -> host.history(), false);
        }
        if (section("AI & connections")) {
            action("Theme AI connection", ThemeAssistant.connectionLabel(getContext()), () -> host.aiSettings(), false);
        }
        if (section("Help & credits")) {
            action("How to use", "", () -> host.help(), false);
            action("About / credits", "", () -> host.credits(), false);
        }
    }

    private interface Choice { void chosen(int index); }
    private interface Toggle { void set(boolean on); }

    private boolean section(String name) {
        boolean expanded = name.equals(state.open);
        Button heading = button(name + (expanded ? "  ▴" : "  ▾"), () -> {
            state.open = expanded ? "" : name; state.overrides = false; render();
            if (!expanded) scroll.post(() -> {
                View h = body.findViewWithTag(name);
                if (h != null && (h.getTop() < scroll.getScrollY() || h.getBottom() > scroll.getScrollY() + scroll.getHeight())) scroll.scrollTo(0, h.getTop());
            });
        });
        heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(12), 0, dp(8), 0);
        heading.setAccessibilityHeading(true); heading.setTag(name);
        heading.setContentDescription(name + (expanded ? ", expanded" : ", collapsed"));
        LayoutParams lp = new LayoutParams(-1, -2); lp.setMargins(0, dp(2), 0, 0); body.addView(heading, lp);
        return expanded;
    }

    private void overrides() {
        action(state.overrides ? "Hide inherited puzzle settings" : "Show inherited puzzle settings", "", () -> {
            state.overrides = !state.overrides; render();
        }, false);
    }

    /** A setting for all puzzles. */
    private void choice(String label, String[] options, int selected, Choice choice) { effective = options[Math.max(0, selected)]; spinner(label + " · all puzzles", label, options, selected, choice, false); }
    /** This puzzle's override of the setting above it: a tinted, indented row named "This puzzle". */
    private void override(String setting, String[] options, int selected, Choice choice) {
        if (selected == 0 && !state.overrides) return;
        String[] shown = options.clone(); shown[0] = "Inherit · " + effective;
        spinner("This puzzle", setting + ", this puzzle", shown, selected, i -> host.puzzleChanged(() -> choice.chosen(i)), true);
    }
    /** A setting that only this puzzle has. */
    private void puzzleChoice(String label, String[] options, int selected, Choice choice) { spinner(label, label, options, selected, i -> host.puzzleChanged(() -> choice.chosen(i)), true); }

    /** A name with its drop-down beside it. The drop-down is as wide as its widest option, so no option is cut; a long name wraps. */
    private void spinner(String label, String spoken, String[] options, int selected, Choice choice, boolean puzzle) {
        LinearLayout row = row(puzzle);
        TextView l = text(label, 15, INK); if (label.equals("This puzzle")) l.setPadding(dp(12), 0, 0, 0);
        row.addView(l, new LayoutParams(0, -2, 1));
        Spinner spinner = new Spinner(getContext());
        // The chosen value sits against the arrow, so the values of a group line up on the right.
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(getContext(), android.R.layout.simple_spinner_item, options) {
            @Override public View getView(int position, View convert, android.view.ViewGroup parent) {
                View chosen = super.getView(position, convert, parent);
                if (chosen instanceof TextView) {
                    TextView value = (TextView) chosen; float widest = 0;
                    for (String option : options) widest = Math.max(widest, value.getPaint().measureText(option));
                    value.setMinWidth((int) Math.ceil(widest) + value.getPaddingLeft() + value.getPaddingRight()); value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                }
                return chosen;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter); spinner.setSelection(Math.max(0, Math.min(options.length - 1, selected)), false);
        spinner.setContentDescription(spoken);
        final int[] current = { spinner.getSelectedItemPosition() };
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == current[0]) return;
                current[0] = position; choice.chosen(position); post(() -> render());
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        row.addView(spinner, new LayoutParams(-2, dp(44)));
    }

    private void toggle(String label, boolean checked, Toggle toggle, boolean puzzle) {
        LinearLayout row = row(puzzle);
        CheckBox check = new CheckBox(getContext()); check.setText(label); check.setTextSize(15); check.setTextColor(INK); check.setChecked(checked);
        check.setMinHeight(dp(44));
        check.setOnCheckedChangeListener((v, on) -> toggle.set(on));
        row.addView(check, new LayoutParams(0, -2, 1));
    }

    /** A row that opens something: its name, the current state when there is one, and a mark where the drop-downs have their arrow. */
    private void action(String label, String value, Runnable run, boolean puzzle) {
        LinearLayout row = row(puzzle);
        row.addView(text(label, 15, INK), new LayoutParams(0, -2, 1));
        if (!value.isEmpty()) {
            TextView state = text(value, 15, MUTED); state.setGravity(Gravity.END); state.setMaxWidth(dp(190)); state.setPadding(dp(8), dp(6), 0, dp(6));
            row.addView(state, new LayoutParams(-2, -2));
        }
        TextView mark = text("›", 18, MUTED); mark.setGravity(Gravity.CENTER); row.addView(mark, new LayoutParams(dp(40), dp(44)));
        row.setClickable(true); row.setFocusable(true); row.setContentDescription(value.isEmpty() ? label : label + ": " + value); row.setOnClickListener(v -> run.run());
    }

    /** One row of the list: white for a setting of all puzzles, tinted for this puzzle's own. */
    private LinearLayout row(boolean puzzle) {
        LinearLayout row = new LinearLayout(getContext()); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(10), 0, dp(4), 0); row.setMinimumHeight(dp(46));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(puzzle ? Color.rgb(226,238,233) : Color.WHITE); bg.setCornerRadius(dp(6));
        row.setBackground(bg);
        LayoutParams lp = new LayoutParams(-1, -2); lp.setMargins(0, dp(1), 0, dp(1)); body.addView(row, lp);
        return row;
    }

    private static int index(String[] values, String value) { for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i; return 0; }
    private static int indexOf(Integer[] values, int value) { for (int i = 0; i < values.length; i++) if (values[i] == value) return i; return -1; }
    private static String[] withDefault(String[] values) { String[] out = new String[values.length + 1]; out[0] = "default"; System.arraycopy(values, 0, out, 1, values.length); return out; }
    private static String[] withSame(String[] names) { String[] out = new String[names.length + 1]; out[0] = SAME; System.arraycopy(names, 0, out, 1, names.length); return out; }

    private TextView text(String s, int size, int color) { TextView t = new TextView(getContext()); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String label, Runnable action) {
        Button b = new Button(getContext()); b.setText(label); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(INK);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(dp(44)); b.setMinimumHeight(dp(44)); b.setPadding(dp(6), 0, dp(6), 0);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.rgb(235,240,235)); bg.setCornerRadius(dp(6)); b.setBackground(bg);
        b.setOnClickListener(v -> action.run()); return b;
    }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
