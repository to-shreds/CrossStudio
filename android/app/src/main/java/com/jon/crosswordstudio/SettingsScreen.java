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
 * One settings screen with real controls, grouped by subject. Each group separates the setting
 * for all puzzles from this puzzle's own choice. Changes save at once; the grid refills with
 * the new choices when the constructor returns to it.
 */
public final class SettingsScreen extends ScrollView {
    public interface Host {
        Puzzle puzzle();
        SharedPreferences prefs();
        /** A setting for this puzzle changed; remember it for Undo and autosave it. */
        void puzzleChanged(Runnable change);
        void back();
        void wordlist();
        void wordRatings();
        void protectedAnswers();
        void history();
        void aiSettings();
        void help();
        void credits();
        void allowedRepeats();
        void resetVocabulary();
    }
    private static final int INK = Color.rgb(19,45,50), TEAL = Color.rgb(22,115,107), MUTED = Color.rgb(84,101,105);
    private final Host host;
    private final LinearLayout body;

    public SettingsScreen(Context context, Host host) {
        super(context); this.host = host;
        setBackgroundColor(Color.rgb(244,245,241)); setFillViewport(true);
        body = new LinearLayout(context); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(14), dp(6), dp(14), dp(24));
        addView(body);
        render();
    }

    private void render() {
        body.removeAllViews();
        Puzzle p = host.puzzle();
        SharedPreferences prefs = host.prefs();
        FillSettings s = FillSettings.from(prefs.getAll());
        LinearLayout header = new LinearLayout(getContext()); header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = button("‹ Grid", () -> host.back()); back.setContentDescription("Back to the grid");
        header.addView(back, new LinearLayout.LayoutParams(dp(76), dp(48)));
        TextView title = text("Settings", 20, INK); title.setTypeface(null, Typeface.BOLD); title.setPadding(dp(10), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(header);
        body.addView(note("“All puzzles” is the default for every puzzle. “This puzzle” overrides it here only. Changes save at once; the grid searches again with them when you return."));

        section("Fill method and search");
        String[] scoring = { "Advanced · recommended", "Standard · original 0.3 scoring" };
        globalChoice("Word scoring, all puzzles", "Advanced scores answers with openly licensed word-quality data and tries the best first. Standard is the original scoring. Neither changes your wordlist.",
            scoring, s.advanced ? 0 : 1, i -> prefs.edit().putBoolean("advancedFill", i == 0).commit());
        String[] fillModes = { "default", "standard", "advanced" };
        puzzleChoice("Word scoring, this puzzle", new String[] { "Follow all puzzles (" + (s.advanced ? "Advanced" : "Standard") + ")", "Always Standard here", "Always Advanced here" },
            index(fillModes, p.fillMode), i -> p.fillMode = fillModes[i]);
        String[] intensities = { FillSettings.QUICK, FillSettings.BALANCED, FillSettings.BEST };
        String[] intensityNames = { "Quick · stop at the first fill that meets your requirements", "Balanced · then keep the best fill found briefly", "Best quality · search longer for a better fill" };
        globalChoice("Search intensity, all puzzles", "How long automatic fill keeps improving after it finds a checked fill. Every fill shown is checked first.",
            intensityNames, index(intensities, s.intensity), i -> prefs.edit().putString("searchIntensity", intensities[i]).commit());
        puzzleChoice("Search intensity, this puzzle", withFollow(new String[] { "Quick", "Balanced", "Best quality" }, FillSettings.intensityLabel(s.intensity)),
            index(withDefault(intensities), p.intensityMode), i -> p.intensityMode = withDefault(intensities)[i]);
        Integer[] seconds = { 10, 20, 30, 45, 60, 90, 120 };
        String[] secondNames = new String[seconds.length]; for (int i = 0; i < seconds.length; i++) secondNames[i] = seconds[i] + " seconds";
        globalChoice("Quick allowance", "Longest Quick search for a fill that meets your requirements.", secondNames, indexOf(seconds, s.quickSeconds), i -> prefs.edit().putInt("quickSeconds", seconds[i]).commit());
        globalChoice("Balanced allowance", "Balanced search time, including the first checked fill.", secondNames, indexOf(seconds, s.balancedSeconds), i -> prefs.edit().putInt("balancedSeconds", seconds[i]).commit());
        globalChoice("Best quality allowance", "Best quality search time. Search longer on the grid always adds two minutes.", secondNames, indexOf(seconds, s.bestSeconds), i -> prefs.edit().putInt("bestSeconds", seconds[i]).commit());
        action("Wordlist for this puzzle: " + (p.familiarOnly ? "Familiar" : p.minScore == 50 ? "Clean" : "Broader"), "Which source entries automatic fill may use. The app never broadens it by itself.", () -> host.wordlist());
        action("Word ratings", "Preferred, Discouraged and Excluded answers for automatic fill in every puzzle.", () -> host.wordRatings());

        section("Personal requirements");
        body.addView(note("These are your own construction standards, not publisher rules. A fill that misses one is still shown, clearly labeled, while the search keeps looking for one that meets it."));
        String[] levels = { FillSettings.OFF, FillSettings.PREFER, FillSettings.REQUIRE };
        String[] pangramNames = { "Off", "Prefer · favor fills with all 26 letters", "Require · keep searching until all 26 letters appear" };
        globalChoice("Pangram, all puzzles", "Require is the default: every letter A to Z appears in the grid. Letters are counted once per square; a rebus counts all its letters once.",
            pangramNames, index(levels, s.pangram), i -> prefs.edit().putString("pangramPolicy", levels[i]).commit());
        puzzleChoice("Pangram, this puzzle", withFollow(new String[] { "Off", "Prefer", "Require" }, FillSettings.levelLabel(s.pangram)),
            index(withDefault(levels), p.pangramMode), i -> p.pangramMode = withDefault(levels)[i]);
        String[] rareNames = { "At least 1 of each rare letter", "Prefer 2 of each rare letter", "Prefer 3 of each rare letter" };
        globalChoice("Rare letters " + s.rareLetters, "A preference among fills that meet your requirements. One of each is enough for a pangram.",
            rareNames, s.rareTarget - 1, i -> prefs.edit().putInt("rareTarget", i + 1).commit());
        String[] rareSets = { "JKQVXZ", "JQXZ", "FJKQVWXYZ" };
        String[] rareSetNames = { "J K Q V X Z", "J Q X Z", "F J K Q V W X Y Z" };
        globalChoice("Which letters count as rare", "Used for the rare-letter preference and the quality summary.", rareSetNames, Math.max(0, index(rareSets, s.rareLetters)), i -> prefs.edit().putString("rareLetters", rareSets[i]).commit());
        toggle("Require a double pangram (two of every letter)", "A stretch goal, off by default. Very few grids can meet it.", s.doublePangram, on -> prefs.edit().putBoolean("doublePangram", on).commit());
        String[] repeatNames = { "Off", "Prefer · avoid repeats when possible", "Require · never add a clear repeat automatically" };
        globalChoice("Repeated words, all puzzles", "Require is the default. Automatic fill avoids clear repeats such as LEGO SET with ART SET, SET with SETS, or ICE CREAM with ICE CUBE. SET with ASSET or CAT with CATCH is not a repeat. Answers you type are never removed.",
            repeatNames, index(levels, s.duplication), i -> prefs.edit().putString("duplicationPolicy", levels[i]).commit());
        puzzleChoice("Repeated words, this puzzle", withFollow(new String[] { "Off", "Prefer", "Require" }, FillSettings.levelLabel(s.duplication)),
            index(withDefault(levels), p.duplicationMode), i -> p.duplicationMode = withDefault(levels)[i]);
        action("Allowed repeats in this puzzle: " + (p.allowedRepeats.isEmpty() ? "none" : android.text.TextUtils.join(", ", p.allowedRepeats)), "For a theme built on a shared word. Tap to review or remove.", () -> host.allowedRepeats());
        LinearLayout presets = new LinearLayout(getContext());
        presets.addView(button("Recommended defaults", () -> {
            prefs.edit().putBoolean("advancedFill", true).putString("pangramPolicy", FillSettings.REQUIRE).putString("duplicationPolicy", FillSettings.REQUIRE).putString("searchIntensity", FillSettings.BALANCED).commit();
            render();
        }), new LinearLayout.LayoutParams(0, dp(48), 1));
        presets.addView(button("Legacy / fast", () -> {
            prefs.edit().putBoolean("advancedFill", false).putString("pangramPolicy", FillSettings.OFF).putString("duplicationPolicy", FillSettings.OFF).putString("searchIntensity", FillSettings.BALANCED).commit();
            render();
        }), new LinearLayout.LayoutParams(0, dp(48), 1));
        body.addView(presets);
        body.addView(note("Legacy / fast sets Standard scoring, no pangram or repeat requirement and Balanced search for all puzzles: automatic fill then works exactly as in 0.4.1. This puzzle's own choices above still apply."));

        section("Repair and protection");
        toggle("Highlight Repair when fill is stuck", "Marks the Repair button and adds a hint to the status line. It never opens a window or starts a search by itself.", s.repairHighlight, on -> prefs.edit().putBoolean("repairAutoOffer", on).commit());
        toggle("Protect answers I type", "Repair keeps complete typed answers unless you unprotect one.", prefs.getBoolean("repairProtectTyped", true), on -> prefs.edit().putBoolean("repairProtectTyped", on).commit());
        toggle("Protect theme answers", "Repair keeps answers from the theme list.", prefs.getBoolean("repairProtectThemes", true), on -> prefs.edit().putBoolean("repairProtectThemes", on).commit());
        Integer[] budgets = { 10, 20, 40 };
        globalChoice("Repair search allowance", "Longest repair search.", new String[] { "10 seconds", "20 seconds", "40 seconds" }, Math.max(0, indexOf(budgets, RepairPlan.Settings.budget(prefs.getInt("repairBudget", 20)))), i -> prefs.edit().putInt("repairBudget", budgets[i]).commit());
        globalChoice("Changes per repair", "Repair always tries one answer at a time before two together.", new String[] { "One answer", "Up to two answers" }, RepairPlan.Settings.changes(prefs.getInt("repairMaxChanges", 2)) - 1, i -> prefs.edit().putInt("repairMaxChanges", i + 1).commit());
        action("Protected answers in this puzzle", "Choose which typed answers repair may change.", () -> host.protectedAnswers());

        section("History");
        action("History interval and retention", "Every " + prefs.getInt("historyMinutes", 5) + " minutes, keeping " + prefs.getInt("historyLimit", 100) + " checkpoints. Autosave is always on.", () -> host.history());

        section("Display and keyboard");
        toggle("Show the typing keys when the grid opens", "Hide keys on the grid gives it more room for the rest of the session.", s.keyboardAtStart, on -> prefs.edit().putBoolean("keyboardAtStart", on).commit());

        section("Vocabulary tracking");
        toggle("Track filler reuse across my saved puzzles", "Off by default. Counts each answer once per saved puzzle (not per autosave) and gently favors other answers when one is used in several of your puzzles. Theme answers and answers you typed are never counted. Nothing leaves your device.", s.vocabularyTracking, on -> prefs.edit().putBoolean("vocabularyTracking", on).commit());
        Integer[] thresholds = { 2, 3, 4, 5 };
        globalChoice("Treat as overused after", "Distinct saved puzzles using the same automatically filled answer.", new String[] { "2 puzzles", "3 puzzles", "4 puzzles", "5 puzzles" }, Math.max(0, indexOf(thresholds, s.vocabularyThreshold)), i -> prefs.edit().putInt("vocabularyThreshold", thresholds[i]).commit());
        action("Clear vocabulary tracking", "Forgets the counts. Your puzzles and word ratings are not changed.", () -> host.resetVocabulary());
        toggle("Leave this puzzle out of tracking", "This puzzle neither adds to the counts nor gets the reuse preference.", p.vocabularyOptOut, on -> host.puzzleChanged(() -> p.vocabularyOptOut = on));

        section("Clue references");
        toggle("Automatic NYT clue references in the clue workshop", "", prefs.getBoolean(ReferenceTools.AUTO, false), on -> ReferenceTools.setAutomatic(getContext(), ReferenceTools.AUTO, on, () -> post(() -> render())));
        toggle("NYT reference line for the selected row in All clues", "", prefs.getBoolean(ReferenceTools.LIST, false), on -> ReferenceTools.setAutomatic(getContext(), ReferenceTools.LIST, on, () -> post(() -> render())));
        action("Clue reference source and privacy", "", () -> ReferenceTools.about(getContext()));

        section("Optional AI");
        action("Theme AI connection", "Uses your existing managed gateway only when you ask. " + ThemeAssistant.connectionLabel(getContext()), () -> host.aiSettings());

        section("Help and credits");
        action("How to use Crossword Studio", "", () -> host.help());
        action("About, credits and licenses", "", () -> host.credits());
    }

    private interface Choice { void chosen(int index); }
    private interface Toggle { void set(boolean on); }

    private void section(String name) {
        TextView t = text(name, 16, TEAL); t.setTypeface(null, Typeface.BOLD); t.setPadding(0, dp(18), 0, dp(4));
        t.setAccessibilityHeading(true); body.addView(t);
    }
    private TextView note(String s) { TextView t = text(s, 13, MUTED); t.setPadding(0, dp(2), 0, dp(6)); return t; }

    private void globalChoice(String label, String explanation, String[] options, int selected, Choice choice) { spinner(label, explanation, options, selected, i -> { choice.chosen(i); }, false); }
    private void puzzleChoice(String label, String[] options, int selected, Choice choice) {
        spinner(label, "", options, selected, i -> host.puzzleChanged(() -> choice.chosen(i)), true);
    }

    private void spinner(String label, String explanation, String[] options, int selected, Choice choice, boolean puzzle) {
        LinearLayout box = card(puzzle);
        TextView l = text(label, 15, INK); l.setTypeface(null, Typeface.BOLD); box.addView(l);
        if (!explanation.isEmpty()) box.addView(note(explanation));
        Spinner spinner = new Spinner(getContext());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter); spinner.setSelection(Math.max(0, Math.min(options.length - 1, selected)), false);
        spinner.setContentDescription(label);
        final int[] current = { spinner.getSelectedItemPosition() };
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == current[0]) return;
                current[0] = position; choice.chosen(position); post(() -> render());
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(spinner, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private void toggle(String label, String explanation, boolean checked, Toggle toggle) {
        LinearLayout box = card(false);
        CheckBox check = new CheckBox(getContext()); check.setText(label); check.setTextSize(15); check.setTextColor(INK); check.setChecked(checked);
        check.setMinHeight(dp(48));
        check.setOnCheckedChangeListener((v, on) -> toggle.set(on));
        box.addView(check);
        if (!explanation.isEmpty()) box.addView(note(explanation));
    }

    private void action(String label, String explanation, Runnable run) {
        LinearLayout box = card(false);
        Button b = button(label + "  ›", run); b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); b.setPadding(dp(10), 0, dp(10), 0);
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        b.setMinHeight(dp(48)); b.setMinimumHeight(dp(48));
        if (!explanation.isEmpty()) box.addView(note(explanation));
    }

    private LinearLayout card(boolean puzzle) {
        LinearLayout box = new LinearLayout(getContext()); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(10), dp(8), dp(10), dp(6));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(puzzle ? Color.rgb(230,240,236) : Color.WHITE); bg.setCornerRadius(dp(8));
        box.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(3), 0, dp(3)); body.addView(box, lp);
        if (puzzle) { TextView tag = text("THIS PUZZLE", 11, TEAL); tag.setTypeface(null, Typeface.BOLD); box.addView(tag); }
        return box;
    }

    private static int index(String[] values, String value) { for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i; return 0; }
    private static int indexOf(Integer[] values, int value) { for (int i = 0; i < values.length; i++) if (values[i] == value) return i; return -1; }
    private static String[] withDefault(String[] values) { String[] out = new String[values.length + 1]; out[0] = "default"; System.arraycopy(values, 0, out, 1, values.length); return out; }
    private static String[] withFollow(String[] names, String current) { String[] out = new String[names.length + 1]; out[0] = "Follow all puzzles (" + current + ")"; System.arraycopy(names, 0, out, 1, names.length); return out; }

    private TextView text(String s, int size, int color) { TextView t = new TextView(getContext()); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String label, Runnable action) {
        Button b = new Button(getContext()); b.setText(label); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(INK);
        b.setMinWidth(0); b.setMinimumWidth(0);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.rgb(235,240,235)); bg.setCornerRadius(dp(6)); b.setBackground(bg);
        b.setOnClickListener(v -> action.run()); return b;
    }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
