package com.jon.crosswordstudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(19,45,50), PAPER = Color.rgb(244,245,241), TEAL = Color.rgb(22,115,107);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Puzzle> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Puzzle puzzle;
    private ProjectStore store;
    private PuzzleHistory history;
    private String scheduledPuzzle = "";
    private String saveError = "";
    private long historyDue;
    private EngineController engine;
    private WordRatings ratings = new WordRatings(null, null, null);
    private long revision;
    private long repairRevision = -1;
    private GridView grid;
    private TextView heading, statusTitle, statusDetail, entryLabel;
    private Button undoButton, redoButton, keepButton, directionButton, keyboardButton, repairButton;
    /** What the Repair button shows: fill, searching, stuck, impossible, invalid or error. */
    private String repairState = "", pendingRepairState = "";
    private final Runnable applyPendingRepairState = () -> showRepairState(pendingRepairState);
    private LinearLayout keyboardPanel;
    private boolean keyboardVisible = true;
    private String screen = "grid";
    private ThemePlannerView themeView;
    private int themeTargetSize, themeScope;
    private JSONArray layouts = new JSONArray();
    private byte[] exportBytes;
    private JSONArray templates = new JSONArray();
    private boolean destroyed, background;
    private String exportData, exportName;
    private final Runnable historyTick = () -> {
        if (background || destroyed) return;
        try { scheduleHistory(); }
        catch (Exception error) { reportSaveError("Could not write a history checkpoint. " + error.getMessage()); }
    };
    private final Runnable saveLater = () -> saveNow(false);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(INK); getWindow().setNavigationBarColor(PAPER);
        try {
            store = new ProjectStore(this);
            history = new PuzzleHistory(new java.io.File(getFilesDir(), "history"), System::currentTimeMillis);
            try (InputStream input = getAssets().open("templates.json")) {
                JSONObject data = new JSONObject(ProjectStore.read(input, 500000)); templates = data.getJSONArray("templates");
            }
            try (InputStream input = getAssets().open("layout-catalog.json")) { layouts = new JSONObject(ProjectStore.read(input, 2000000)).getJSONArray("templates"); }
            puzzle = store.current();
            if (puzzle == null) puzzle = createPuzzle(15, 0);
            initializeDefaultBans();
            ratings = loadRatings();
            keyboardVisible = fill().keyboardAtStart;
            opened(puzzle);
        } catch (Exception error) {
            puzzle = new Puzzle(15);
            showErrorLater("The saved puzzle could not be opened. It has not been overwritten. You can open another saved puzzle from the menu.");
        }
        buildUi();
        engine = new EngineController(this, (rev, result) -> receive(rev, result));
        requestFill(30000);
    }

    private void buildUi() {
        screen = "grid"; themeView = null;
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(PAPER);
        root.setFitsSystemWindows(true); setContentView(root);
        LinearLayout header = row(); header.setPadding(dp(12), dp(3), dp(8), dp(3)); header.setBackgroundColor(INK);
        LinearLayout brand = new LinearLayout(this); brand.setOrientation(LinearLayout.VERTICAL);
        TextView name = text("Crossword Studio", 20, Color.WHITE); name.setTypeface(null, Typeface.BOLD);
        heading = text("", 12, Color.rgb(191,213,208));
        heading.setSingleLine(true); heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        brand.addView(name); brand.addView(heading); header.addView(brand, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button menu = button("Menu", () -> showMenu()); menu.setTextColor(Color.WHITE); menu.setBackgroundColor(Color.TRANSPARENT);
        header.addView(menu, new LinearLayout.LayoutParams(dp(64), dp(48))); root.addView(header);

        LinearLayout toolbar = row(); toolbar.setPadding(dp(6), 0, dp(6), 0);
        addButton(toolbar, "Puzzles", () -> showProjects(), 1);
        undoButton = addButton(toolbar, "Undo", () -> restoreHistory(false), 1);
        redoButton = addButton(toolbar, "Redo", () -> restoreHistory(true), 1);
        addButton(toolbar, "Zoom", () -> grid.toggleZoom(), 1);
        keyboardButton = addButton(toolbar, "Keys", () -> toggleKeyboard(), 1);
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(44)));

        // The status line and the Repair button share one fixed-height row, so neither a status
        // change nor a Repair state change ever moves the grid or the keys.
        LinearLayout statusRow = row(); statusRow.setPadding(dp(14), dp(2), dp(8), dp(3));
        LinearLayout status = new LinearLayout(this); status.setOrientation(LinearLayout.VERTICAL);
        statusTitle = text("Loading offline wordlist…", 14, TEAL); statusTitle.setTypeface(null, Typeface.BOLD); statusTitle.setSingleLine(true);
        statusTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusDetail = text("Your letters stay fixed. Gray letters are suggestions.", 12, Color.rgb(84,101,105));
        statusDetail.setMaxLines(2); statusDetail.setEllipsize(android.text.TextUtils.TruncateAt.END); status.addView(statusTitle); status.addView(statusDetail);
        statusRow.addView(status, new LinearLayout.LayoutParams(0, -1, 1));
        repairButton = button("Repair", () -> repairWorkshop()); repairButton.setTextSize(13);
        LinearLayout.LayoutParams repairLp = new LinearLayout.LayoutParams(dp(84), dp(46)); repairLp.setMargins(dp(6), 0, 0, 0);
        statusRow.addView(repairButton, repairLp);
        root.addView(statusRow, new LinearLayout.LayoutParams(-1, dp(58)));
        repairState = ""; showRepairState(puzzle.suggestion != null ? "fill" : "searching");

        LinearLayout workspace = new LinearLayout(this); workspace.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
        grid = new GridView(this, new GridView.Listener() {
            public void selected(int cell, boolean repeat) {
                if (repeat && !puzzle.blocks[cell]) puzzle.across = !puzzle.across;
                puzzle.selected = cell; refreshSelection();
            }
            public void longPressed(int cell) {
                puzzle.selected = cell; refreshSelection();
                if (!puzzle.blocks[cell]) answerActions();
            }
        });
        grid.setAppearance(Appearance.from(getSharedPreferences("studio", 0).getAll()));
        workspace.addView(grid, wide ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout editor = new LinearLayout(this); editor.setOrientation(LinearLayout.VERTICAL);
        if (wide) {
            ScrollView editorScroll = new ScrollView(this); editorScroll.setFillViewport(true); editorScroll.addView(editor);
            workspace.addView(editorScroll, new LinearLayout.LayoutParams(dp(330), -1));
        } else workspace.addView(editor, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout entryRow = row(); entryRow.setPadding(dp(12), 0, dp(8), 0);
        entryLabel = text("", 14, INK); entryLabel.setTypeface(null, Typeface.BOLD); entryLabel.setSingleLine(true);
        entryRow.addView(entryLabel, new LinearLayout.LayoutParams(0, dp(40), 1)); entryLabel.setGravity(Gravity.CENTER_VERTICAL);
        directionButton = button("Across ⇄", () -> { puzzle.across = !puzzle.across; refreshSelection(); });
        entryRow.addView(directionButton, new LinearLayout.LayoutParams(dp(96), dp(40))); editor.addView(entryRow);

        LinearLayout actions = row(); actions.setPadding(dp(7), 0, dp(7), dp(3));
        addButton(actions, "Words", () -> showCandidates(), 1);
        addButton(actions, "Clues", () -> showClues(), 1);
        keepButton = addButton(actions, "Keep word", () -> keepWord(), 1);
        addButton(actions, "New fill", () -> { puzzle.suggestion = null; requestFill(30000, true); }, 1);
        editor.addView(actions, new LinearLayout.LayoutParams(-1, dp(43)));

        LinearLayout keyboard = new LinearLayout(this); keyboardPanel = keyboard; keyboard.setOrientation(LinearLayout.VERTICAL); keyboard.setPadding(dp(3), dp(3), dp(3), dp(4)); keyboard.setBackgroundColor(Color.rgb(222,228,225));
        for (String letters : new String[] { "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM" }) {
            LinearLayout keys = row();
            if (letters.length() < 10) { View gap = new View(this); keys.addView(gap, new LinearLayout.LayoutParams(0, 1, (10 - letters.length()) / 2f)); }
            for (int i = 0; i < letters.length(); i++) {
                final char letter = letters.charAt(i); Button key = button(Character.toString(letter), () -> enterLetter(letter));
                key.setTextSize(17); key.setTypeface(null, Typeface.BOLD); key.setPadding(0,0,0,0); key.setBackground(round(Color.WHITE, 5));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1); lp.setMargins(dp(1), dp(2), dp(1), dp(2)); keys.addView(key, lp);
            }
            if (letters.length() < 10) { View gap = new View(this); keys.addView(gap, new LinearLayout.LayoutParams(0, 1, (10 - letters.length()) / 2f)); }
            keyboard.addView(keys);
        }
        LinearLayout commands = row();
        addButton(commands, "‹ Entry", () -> { puzzle.nextEntry(-1); refreshSelection(); }, 1);
        addButton(commands, "■ / □", () -> toggleBlock(), 1).setContentDescription("Toggle black square with symmetry");
        addButton(commands, "⌫", () -> backspace(), 1).setContentDescription("Delete letter");
        addButton(commands, "Entry ›", () -> { puzzle.nextEntry(1); refreshSelection(); }, 1);
        keyboard.addView(commands, new LinearLayout.LayoutParams(-1, dp(42))); editor.addView(keyboard);
        keyboard.setVisibility(wide || keyboardVisible ? View.VISIBLE : View.GONE);
        keyboardButton.setContentDescription("Show or hide typing keys to give the grid more room");
        keyboardButton.setText(keyboard.getVisibility() == View.VISIBLE ? "Hide keys" : "Keys");
        keyboardButton.setTextSize(12);
        refreshSelection();
    }

    private void toggleKeyboard() {
        keyboardVisible = keyboardPanel.getVisibility() != View.VISIBLE;
        keyboardPanel.setVisibility(keyboardVisible ? View.VISIBLE : View.GONE);
        keyboardButton.setText(keyboardVisible ? "Hide keys" : "Keys");
    }

    /**
     * An edit that would change a locked answer runs only after an intentional unlock: a compact
     * confirmation names the answer, and a lock is never released silently. The edit calls
     * remember() and then release(locks), so the unlock and the edit are one Undo step.
     */
    private void unlockThen(List<Puzzle.Entry> locks, Runnable edit) {
        if (locks.isEmpty()) { edit.run(); return; }
        new AlertDialog.Builder(this).setTitle("Unlock " + Puzzle.names(locks) + "?").setNegativeButton("Cancel", null).setPositiveButton("Unlock", (d, w) -> edit.run()).show();
    }

    private void release(List<Puzzle.Entry> locks) { for (Puzzle.Entry lock : locks) puzzle.unlock(lock); }

    private void enterLetter(char letter) {
        final int cell = puzzle.selected; final String token = Character.toString(letter);
        // The same letter again changes nothing: move on without an Undo step or a new search.
        if (!puzzle.blocks[cell] && token.equals(puzzle.fixedToken(cell))) { puzzle.moveWithinEntry(1); refreshSelection(); return; }
        final List<Puzzle.Entry> locks = puzzle.blocks[cell] ? puzzle.locksBrokenByBlock(cell, false) : puzzle.locksAgainst(cell, token);
        unlockThen(locks, () -> {
            remember(); release(locks);
            if (puzzle.blocks[cell]) puzzle.setBlock(cell, false);
            puzzle.setManualToken(cell, token); puzzle.moveWithinEntry(1); changed();
        });
    }

    private void backspace() {
        if (puzzle.blocks[puzzle.selected]) return;
        if (puzzle.manual[puzzle.selected] == ' ') {
            puzzle.moveWithinEntry(-1);
            if (puzzle.manual[puzzle.selected] == ' ') { refreshSelection(); return; }
        }
        final int cell = puzzle.selected; final List<Puzzle.Entry> locks = puzzle.locksAgainst(cell, " ");
        unlockThen(locks, () -> { remember(); release(locks); puzzle.setManualToken(cell, " "); changed(); });
    }

    private void toggleBlock() {
        final int cell = puzzle.selected; final boolean block = !puzzle.blocks[cell];
        final List<Puzzle.Entry> locks = puzzle.locksBrokenByBlock(cell, block);
        unlockThen(locks, () -> { remember(); release(locks); puzzle.setBlock(cell, block); changed(); });
    }

    /** Keep word: the shown letters become entered letters. It never locks and never rates. */
    private void keepWord() {
        Puzzle.Entry entry = puzzle.selectedEntry();
        if (entry == null || puzzle.suggestion == null) return;
        remember();
        puzzle.keep(entry); changed();
    }

    private void remember() {
        undo.addLast(puzzle.copy()); while (undo.size() > 100) undo.removeFirst(); redo.clear();
    }

    private void restoreHistory(boolean forward) {
        ArrayDeque<Puzzle> source = forward ? redo : undo, target = forward ? undo : redo;
        if (source.isEmpty()) return;
        target.addLast(puzzle.copy()); Puzzle previous = source.removeLast(); previous.preserveAuthoringFrom(puzzle); puzzle = previous; opened(puzzle); changed();
    }

    private void changed() {
        puzzle.modified = System.currentTimeMillis();
        puzzle.suggestion = null; // Keep the warm hint private until the new revision is validated.
        handler.removeCallbacks(saveLater); handler.postDelayed(saveLater, 220);
        requestFill(30000);
    }

    private void requestFill(long budget) {
        requestFill(budget, false);
    }

    private void requestFill(long budget, boolean reroll) {
        if (engine == null || destroyed || background || !screen.equals("grid")) return;
        grid.showTrouble(new HashSet<>());
        String structural = puzzle.structuralIssue();
        if (structural != null) {
            engine.pause(); puzzle.suggestion = null;
            statusTitle.setText("Adjust the grid"); statusTitle.setTextColor(Color.rgb(145,91,22)); statusDetail.setText(structural);
            showRepairState("invalid"); refreshSelection(); return;
        }
        FillSettings settings = fill();
        FillSettings.Resolved resolved = settings.resolve(puzzle);
        try { refreshOverused(); } catch (Exception error) { puzzle.overused.clear(); }
        statusTitle.setText(puzzle.suggestion == null ? "Searching for a complete fill…" : "Complete fill available · checking alternatives"); statusTitle.setTextColor(TEAL);
        statusDetail.setText(vocabularyName() + " · " + resolved.summary() + " · Your entries stay fixed");
        try {
            JSONObject options = settings.engineOptions(puzzle, ratings);
            JSONObject policy = options.optJSONObject("policy");
            // A fill the constructor just chose stays as chosen instead of being searched again.
            if (settleNext && policy != null && puzzle.warmSolution != null) options.put("settle", true);
            settleNext = false;
            long limit = budget;
            if (policy != null) {
                // The engine keeps its own allowance for the new search modes; Search longer extends it.
                long allowance = budget > 30000 ? budget : policy.getLong("budgetMs");
                policy.put("budgetMs", allowance); limit = allowance + 3000;
            }
            revision = engine.submit(puzzle, options, limit, reroll);
        }
        catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); }
        setRepairStateSoon(puzzle.suggestion != null ? "fill" : "searching");
        refreshSelection();
    }

    private String vocabularyName() { return puzzle.familiarOnly ? "Familiar list" : puzzle.minScore == 50 ? "Clean list" : "Broader list"; }

    private void receive(long rev, JSONObject result) {
        if (destroyed || background || !screen.equals("grid") || rev != revision) return;
        String state = result.optString("state", "error");
        JSONArray solution = result.optJSONArray("solution");
        if (solution != null) {
            try {
                JSONObject checked = result.optJSONObject("validation");
                if (checked == null || !checked.optBoolean("valid")) {
                    statusTitle.setText("Fill could not be verified");
                    statusDetail.setText("Your fixed entries are safe. Try New fill to search again.");
                    return;
                }
                String[] cells = new String[solution.length()]; for (int i = 0; i < cells.length; i++) cells[i] = solution.getString(i);
                if (!puzzle.acceptsWitness(cells)) return;
                puzzle.setWitness(cells);
                handler.removeCallbacks(saveLater); handler.postDelayed(saveLater, 350);
            } catch (Exception error) { return; }
        }
        Set<Integer> cellsInTrouble = new HashSet<>();
        JSONArray diagnostics = result.optJSONArray("diagnostics");
        String diagnostic = "";
        if (diagnostics != null && diagnostics.length() > 0) {
            JSONObject first = diagnostics.optJSONObject(0); if (first != null) diagnostic = first.optString("message");
            for (int k = 0; k < diagnostics.length(); k++) {
                JSONObject d = diagnostics.optJSONObject(k); JSONArray cells = d == null ? null : d.optJSONArray("cells");
                if (cells != null) for (int i = 0; i < cells.length(); i++) cellsInTrouble.add(cells.optInt(i, -1));
            }
        }
        grid.showTrouble(cellsInTrouble);
        boolean paused = result.optBoolean("paused", false), searching = result.optBoolean("searching", false);
        boolean hint = fill().repairHighlight;
        lastPolicy = puzzle.suggestion != null ? result.optJSONObject("policy") : null;
        if (puzzle.suggestion != null && !state.equals("error")) {
            String policyState = result.optString("policyState", "");
            boolean qualifies = lastPolicy == null || lastPolicy.optBoolean("qualifies", true);
            if (qualifies) {
                statusTitle.setText(searching ? "Complete fill found · checking alternatives" : "Complete fill ready"); statusTitle.setTextColor(TEAL);
                // Answers the constructor typed are never flagged, whatever the wordlist says about them.
                statusDetail.setText("Every suggested word has been checked." + policyLine(lastPolicy, true) + " Keep any word you like, or edit a square.");
            } else {
                statusTitle.setText(searching ? "Checked fill · still looking for your requirements" : "Checked fill · misses your requirements"); statusTitle.setTextColor(Color.rgb(145,91,22));
                statusDetail.setText("Every suggested word has been checked." + policyLine(lastPolicy, false)
                    + ("impossible".equals(policyState) ? " No fill with these letters can meet it." : searching ? "" : " Search longer, revise the layout or open Quality."));
            }
            showRepairState("fill");
        } else if (state.equals("impossible")) {
            statusTitle.setText("No completion with these entries"); statusTitle.setTextColor(Color.rgb(164,65,47));
            statusDetail.setText((diagnostic.isEmpty() ? "Your fixed letters conflict with the selected wordlist. Try Undo or change an entry." : diagnostic) + (hint ? " Tap Repair for the smallest change." : ""));
            showRepairState("impossible");
        } else if (state.equals("invalid_grid")) {
            statusTitle.setText("Review the grid"); statusTitle.setTextColor(Color.rgb(145,91,22)); statusDetail.setText(diagnostic);
            showRepairState("invalid");
        } else if (paused || state.equals("no_completion_found")) {
            statusTitle.setText("No complete fill found yet"); statusTitle.setTextColor(Color.rgb(145,91,22));
            statusDetail.setText("Your entries are safe. This is not a proof of impossibility. Try New fill, Search longer or Undo" + (hint ? ", or tap Repair for the smallest change." : "."));
            showRepairState("stuck");
        } else if (state.equals("error")) {
            statusTitle.setText("Fill search unavailable"); statusTitle.setTextColor(Color.rgb(164,65,47)); statusDetail.setText(result.optString("message", result.optString("error", "Please reopen the app. Your saved entries are preserved.")));
            showRepairState("error");
        } else {
            statusTitle.setText("Searching for a complete fill…"); statusTitle.setTextColor(TEAL);
            statusDetail.setText("Testing actual completions using the " + vocabularyName().toLowerCase(java.util.Locale.ROOT) + (advanced() ? " with Advanced fill" : "") + ". You can keep editing.");
            setRepairStateSoon("searching");
        }
        refreshSelection();
    }

    private JSONObject lastPolicy;
    private boolean settleNext;
    private long improveRevision = -1;

    /** Alternative fills the current search has checked, best first; tap one to preview it. */
    private void alternativeFills() {
        if (engine == null || puzzle.suggestion == null || puzzle.warmSolution == null) { toast("Alternatives appear once a checked fill is on screen."); return; }
        if (fill().resolve(puzzle).legacy()) {
            new AlertDialog.Builder(this).setTitle("Alternative fills").setMessage("Alternatives are kept while a personal requirement (pangram or repeated words) or Quick or Best quality search is on. With every requirement off and Balanced search, CrossStudio uses the original 0.4 optimizer, which keeps only its best fill. Use Improve fill to compare proposals instead.")
                .setPositiveButton("Improve fill", (d, w) -> improveFill(null, "the whole grid")).setNegativeButton("Close", null).show();
            return;
        }
        final String[] base = puzzle.cells(), shown = puzzle.warmSolution.clone();
        try {
            engine.query(revision, new JSONObject().put("op", "alternatives"), (rev, result) -> {
                if (rev != revision) return;
                JSONArray list = result.optJSONArray("alternatives");
                if (list == null || list.length() < 2) { toast("No other checked fills yet. Try again after the search has run a little longer."); return; }
                showAlternatives(list, base, shown);
            });
        } catch (Exception error) { showError("Alternatives could not be read. " + error.getMessage()); }
    }

    private void showAlternatives(JSONArray list, String[] base, String[] shown) {
        String kind = advanced() ? "quality" : "score";
        String[] items = new String[list.length()];
        for (int i = 0; i < items.length; i++) {
            JSONObject a = list.optJSONObject(i);
            int changed = a.optJSONArray("changes") == null ? 0 : a.optJSONArray("changes").length();
            items[i] = (i + 1) + ". " + (a.optBoolean("current") ? "On screen · " : changed + (changed == 1 ? " answer differs · " : " answers differ · "))
                + PolicyText.summaryLine(a.optJSONObject("summary"), kind);
        }
        new AlertDialog.Builder(this).setTitle("Alternative fills (checked)").setItems(items, (d, w) -> {
            JSONObject a = list.optJSONObject(w);
            if (a.optBoolean("current")) { toast("That fill is already on screen."); return; }
            previewFill("Alternative " + (w + 1), a, base, shown, () -> showAlternatives(list, base, shown));
        }).setNegativeButton("Close", null).show();
    }

    /** Improve the checked fill on screen, everywhere or inside a region. Nothing changes until applied. */
    private void improveFill(List<Integer> region, String scope) {
        if (engine == null) return;
        if (puzzle.structuralIssue() != null) { toast("Adjust the grid before improving the fill."); return; }
        if (puzzle.suggestion == null || puzzle.warmSolution == null) { toast("Improve starts from a checked fill. Wait for one, or use New fill."); return; }
        final String[] base = puzzle.cells(), shown = puzzle.warmSolution.clone();
        JSONObject spec;
        try {
            FillSettings settings = fill(); FillSettings.Resolved r = settings.resolve(puzzle);
            spec = settings.engineOptions(puzzle, ratings);
            JSONObject policy = FillSettings.policy(puzzle, r);
            if (FillSettings.QUICK.equals(r.intensity)) policy.put("intensity", FillSettings.BALANCED);
            spec.put("policy", policy).put("width", puzzle.size).put("height", puzzle.size)
                .put("cells", new JSONArray(base)).put("solution", new JSONArray(shown)).put("seed", (int) (System.nanoTime() & 0x7fffffff));
            if (region != null) spec.put("region", new JSONArray(region));
        } catch (Exception error) { showError("Improve could not be prepared. " + error.getMessage()); return; }
        TextView progress = text("Starting…", 14, INK); progress.setPadding(dp(22), dp(8), dp(22), 0);
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Improving " + scope).setView(progress).setCancelable(false)
            .setNegativeButton("Stop", (d, w) -> { improveRevision = -1; engine.pause(); settleNext = true; requestFill(30000); toast("Improve stopped. Nothing changed."); }).show();
        final long[] mine = new long[1];
        mine[0] = improveRevision = engine.submitImprove(spec, (rev, result) -> {
            if (rev != improveRevision || rev != mine[0]) return;
            JSONArray found = result.optJSONArray("proposals");
            if (result.optBoolean("searching")) {
                int better = 0; for (int i = 0; found != null && i < found.length(); i++) if (found.optJSONObject(i).optBoolean("better")) better++;
                progress.setText("Better fills found so far: " + better + "\n" + Math.round(result.optLong("elapsedMs") / 1000.0) + " of " + Math.round(result.optLong("budgetMs") / 1000.0)
                    + " seconds\nOnly squares you have not typed can change" + (region != null ? ", and only inside the selected area." : "."));
                return;
            }
            improveRevision = -1; dialog.dismiss();
            settleNext = true; requestFill(30000);
            showImprovements(result, base, shown);
        });
    }

    private void improveAround() {
        Puzzle.Entry entry = puzzle.selectedEntry();
        if (entry == null || puzzle.selected < 0) { toast("Select a square first."); return; }
        String[] scopes = { "This answer and its crossing answers", "5 × 5 area around this square", "9 × 9 area around this square" };
        new AlertDialog.Builder(this).setTitle("Improve which area?").setItems(scopes, (d, w) -> {
            List<Integer> region = new ArrayList<>();
            if (w == 0) {
                java.util.TreeSet<Integer> own = new java.util.TreeSet<>(), cells = new java.util.TreeSet<>();
                for (int i : entry.cells) own.add(i);
                for (Puzzle.Entry e : puzzle.entries()) for (int i : e.cells) if (own.contains(i)) { for (int j : e.cells) cells.add(j); break; }
                region.addAll(cells);
            } else {
                int r = w == 1 ? 2 : 4, n = puzzle.size, cx = puzzle.selected % n, cy = puzzle.selected / n;
                for (int y = Math.max(0, cy - r); y <= Math.min(n - 1, cy + r); y++)
                    for (int x = Math.max(0, cx - r); x <= Math.min(n - 1, cx + r); x++) if (!puzzle.blocks[y * n + x]) region.add(y * n + x);
            }
            improveFill(region, w == 0 ? entry.label() + " and its crossings" : scopes[w].replace(" around this square", ""));
        }).setNegativeButton("Cancel", null).show();
    }

    private void showImprovements(JSONObject result, String[] base, String[] shown) {
        String state = result.optString("state"), note = "";
        JSONArray diagnostics = result.optJSONArray("diagnostics");
        if (diagnostics != null && diagnostics.length() > 0) note = diagnostics.optJSONObject(diagnostics.length() - 1).optString("message");
        if ("error".equals(state)) { showError(result.optString("error", "Improve failed. Nothing changed.")); return; }
        JSONArray list = result.optJSONArray("proposals");
        List<JSONObject> better = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i).optBoolean("better")) better.add(list.optJSONObject(i));
        if (better.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("No better fill found").setMessage((note.isEmpty() ? "No better fill was found within the allowance." : note) + "\n\nNothing changed.").setPositiveButton("OK", null).show();
            return;
        }
        String kind = advanced() ? "quality" : "score";
        JSONObject initial = result.optJSONObject("initial");
        String now = initial == null ? "" : "On screen now: " + PolicyText.summaryLine(initial.optJSONObject("summary"), kind);
        String[] items = new String[better.size()];
        for (int i = 0; i < items.length; i++) {
            JSONObject p = better.get(i); int changed = p.optJSONArray("changes") == null ? 0 : p.optJSONArray("changes").length();
            items[i] = (i + 1) + ". " + changed + (changed == 1 ? " answer changes · " : " answers change · ") + PolicyText.summaryLine(p.optJSONObject("summary"), kind);
        }
        final String header = now;
        new AlertDialog.Builder(this).setTitle("Better fills (checked)").setItems(items, (d, w) -> previewFill("Improvement " + (w + 1), better.get(w), base, shown, () -> showImprovements(result, base, shown)))
            .setNeutralButton("How these are ranked", (d, w) -> new AlertDialog.Builder(this).setTitle("Ranking").setMessage(header + "\n\n" + result.optString("ranking")).setPositiveButton("Back", (x, y) -> showImprovements(result, base, shown)).show())
            .setNegativeButton("Close", null).show();
    }

    /** Preview a checked fill against the one on screen; apply only on request, with Undo. */
    private void previewFill(String title, JSONObject candidate, String[] base, String[] shown, Runnable back) {
        JSONArray solution = candidate.optJSONArray("solution");
        JSONObject validation = candidate.optJSONObject("validation");
        if (solution == null || validation == null || !validation.optBoolean("valid")) { toast("That fill did not pass the check, so it is not offered."); return; }
        String[] cells = new String[solution.length()]; for (int i = 0; i < cells.length; i++) cells[i] = solution.optString(i);
        Puzzle preview = puzzle.copy(); preview.selected = -1;
        try { preview.setWitness(cells); } catch (Exception error) { toast("That fill no longer matches the grid."); return; }
        java.util.HashSet<Integer> changed = new java.util.HashSet<>();
        for (int i = 0; i < cells.length && i < shown.length; i++) if (!cells[i].equals(shown[i])) changed.add(i);
        List<String> lines = PolicyText.changes(candidate.optJSONArray("changes"));
        int clued = 0;
        JSONArray changes = candidate.optJSONArray("changes");
        for (int i = 0; changes != null && i < changes.length(); i++) {
            JSONObject c = changes.optJSONObject(i);
            for (Puzzle.Entry e : puzzle.entries()) if (e.number == c.optInt("number") && (e.across ? 0 : 1) == c.optInt("direction")) {
                Puzzle.Clue clue = puzzle.clue(e); if (clue != null && !clue.text.trim().isEmpty()) clued++;
            }
        }
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16), dp(4), dp(16), 0);
        body.addView(text(PolicyText.requirements(candidate.optJSONObject("policy")) + "\n" + PolicyText.coverage(candidate.optJSONObject("policy")), 13, INK));
        body.addView(text(android.text.TextUtils.join("\n", lines), 14, INK));
        if (clued > 0) body.addView(text(clued + (clued == 1 ? " changed answer has a clue you wrote. It stays saved and is marked for review." : " changed answers have clues you wrote. They stay saved and are marked for review."), 12, Color.rgb(145,91,22)));
        body.addView(text("Red squares change. Your typed letters never change here. Gray letters are suggestions you can still edit.", 12, Color.rgb(84,96,98)));
        GridView view = new GridView(this, (cell, repeat) -> { });
        view.bind(preview); view.showTrouble(changed);
        body.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        ScrollView scroll = new ScrollView(this); scroll.addView(body);
        new AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setNegativeButton("Back", (d, w) -> back.run())
            .setPositiveButton("Use this fill", (d, w) -> {
                if (!java.util.Arrays.equals(puzzle.cells(), base) || puzzle.warmSolution == null || !puzzle.acceptsWitness(cells)) {
                    new AlertDialog.Builder(this).setTitle("This fill is out of date").setMessage("The grid changed after this fill was found. Nothing was changed.").setPositiveButton("OK", null).show();
                    return;
                }
                remember();
                puzzle.setWitness(cells); puzzle.modified = System.currentTimeMillis();
                handler.removeCallbacks(saveLater); handler.postDelayed(saveLater, 220);
                settleNext = true; requestFill(30000);
                toast("Fill applied. Undo puts the previous fill back.");
            }).show();
    }

    /** One short phrase about the personal requirements, or nothing when they are off. */
    private String policyLine(JSONObject policy, boolean qualifies) {
        if (policy == null) return "";
        JSONObject pangram = policy.optJSONObject("pangram");
        StringBuilder out = new StringBuilder();
        if (pangram != null && !"off".equals(pangram.optString("mode"))) {
            JSONArray missing = pangram.optJSONArray("missing");
            if (missing == null || missing.length() == 0) out.append(" All 26 letters.");
            else { out.append(" Missing "); for (int i = 0; i < missing.length(); i++) out.append(i > 0 ? " " : "").append(missing.optString(i)); out.append("."); }
        }
        JSONObject dup = policy.optJSONObject("duplication");
        if (dup != null && !"off".equals(dup.optString("mode"))) {
            int strict = dup.optInt("strictConflicts"), advisory = dup.optInt("advisories");
            if (strict > 0) out.append(" ").append(strict).append(strict == 1 ? " repeat." : " repeats.");
            else if (advisory > 0) out.append(" ").append(advisory).append(advisory == 1 ? " possible repeat to review." : " possible repeats to review.");
            else if (qualifies) out.append(" No repeats.");
        }
        return out.toString();
    }

    /**
     * The Repair button never opens anything by itself. It is muted while a checked fill exists,
     * stays unobtrusive while a search runs, and becomes actionable when the fill is stuck. A
     * short search state is shown only if it lasts, so rapid typing does not make it flicker.
     */
    private void setRepairStateSoon(String state) {
        handler.removeCallbacks(applyPendingRepairState);
        pendingRepairState = state;
        if (state.equals(repairState)) return;
        if (repairState.isEmpty()) { showRepairState(state); return; }
        handler.postDelayed(applyPendingRepairState, 900);
    }

    private void showRepairState(String state) {
        handler.removeCallbacks(applyPendingRepairState);
        pendingRepairState = state;
        if (repairButton == null || state.equals(repairState)) return;
        repairState = state;
        String label = "Repair", description; int background = Color.rgb(235,240,235), color = Color.rgb(84,101,105); float alpha = 1f; boolean bold = false;
        switch (state) {
            case "stuck":
                label = "Repair ●"; background = Color.rgb(250,226,163); color = INK; bold = true;
                description = "Repair workshop. No complete fill has been found yet. Open it to look for the smallest change."; break;
            case "impossible":
                label = "Repair !"; background = Color.rgb(246,208,196); color = Color.rgb(120,40,24); bold = true;
                description = "Repair workshop. No completion exists with these letters and this wordlist. Open it to look for the smallest change."; break;
            case "searching":
                alpha = .75f; description = "Repair workshop. A fill search is running; open it any time."; break;
            case "invalid":
                alpha = .6f; description = "Repair workshop. The grid needs adjusting before repair can search."; break;
            case "error":
                alpha = .6f; description = "Repair workshop. The fill search is unavailable."; break;
            default:
                description = "Repair workshop. A checked fill is available; open it to protect answers or look for changes.";
        }
        repairButton.setText(label); repairButton.setTextColor(color); repairButton.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
        repairButton.setBackground(round(background, 6)); repairButton.setAlpha(alpha); repairButton.setContentDescription(description);
    }

    private void refreshSelection() {
        if (grid == null) return;
        grid.bind(puzzle);
        heading.setText(puzzle.title + " · " + puzzle.size + " × " + puzzle.size);
        Puzzle.Entry e = puzzle.selectedEntry();
        entryLabel.setText(e == null ? "Black square" : e.label() + " · " + e.cells.length + " squares");
        directionButton.setText(puzzle.across ? "Across ⇄" : "Down ⇄");
        keepButton.setEnabled(e != null && puzzle.suggestion != null);
        undoButton.setEnabled(!undo.isEmpty()); redoButton.setEnabled(!redo.isEmpty());
        keepButton.setAlpha(keepButton.isEnabled() ? 1f : .38f);
        undoButton.setAlpha(undoButton.isEnabled() ? 1f : .38f);
        redoButton.setAlpha(redoButton.isEnabled() ? 1f : .38f);
    }

    private void showCandidates() {
        Puzzle.Entry entry = puzzle.selectedEntry(); if (entry == null) { toast("Select a white square first."); return; }
        final long requested = revision; final int selected = puzzle.selected; final boolean across = puzzle.across;
        toast("Finding words…");
        engine.candidates(requested, selected, across, (rev, result) -> {
            if (rev != revision || selected != puzzle.selected || across != puzzle.across) return;
            JSONArray choices = result.optJSONArray("candidates");
            if (choices == null) { toast("The wordlist is still loading. Try again in a moment."); return; }
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < choices.length(); i++) {
                JSONObject item = choices.optJSONObject(i); if (item == null) continue;
                String rating = item.optString("rating", "");
                labels.add(item.optString("word") + (rating.equals("preferred") ? "  · Preferred" : rating.equals("discouraged") ? "  · Discouraged" : "") + (item.optBoolean("verified") ? "   ✓ complete fill checked" : ""));
            }
            if (labels.isEmpty()) {
                new AlertDialog.Builder(this).setTitle(entry.label()).setMessage("No eligible words match " + puzzle.pattern(entry) + ". Clear a crossing letter, change an earlier entry, or adjust your wordlist.").setPositiveButton("OK", null).show(); return;
            }
            LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16), dp(4), dp(16), 0);
            TextView explanation = text("Only a ✓ means a complete grid has been found using that word. Other words match the letters and will trigger a fresh fill when selected. Long-press a word to leave it out of this puzzle or to rate it.", 13, INK); body.addView(explanation);
            android.widget.ListView list = new android.widget.ListView(this);
            list.setAdapter(new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels));
            body.addView(list, new LinearLayout.LayoutParams(-1, dp(350)));
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle(entry.label() + " · " + puzzle.pattern(entry)).setView(body).setNegativeButton("Cancel", null).create();
            list.setOnItemClickListener((parent, view, position, id) -> {
                JSONObject item = choices.optJSONObject(position); if (item == null || requested != revision) { dialog.dismiss(); return; }
                String word = item.optString("word"); JSONArray tokens = item.optJSONArray("cellTokens");
                if (tokens == null && word.length() != entry.cells.length || tokens != null && tokens.length() != entry.cells.length) return;
                final String[] chosen = new String[entry.cells.length];
                for (int i = 0; i < chosen.length; i++) chosen[i] = tokens == null ? Character.toString(word.charAt(i)) : tokens.optString(i);
                final List<Puzzle.Entry> locks = puzzle.locksAgainst(entry, chosen);
                dialog.dismiss();
                unlockThen(locks, () -> {
                    remember(); release(locks);
                    for (int i = 0; i < chosen.length; i++) puzzle.setManualToken(entry.cells[i], chosen[i]);
                    changed();
                });
            });
            list.setOnItemLongClickListener((parent, view, position, id) -> {
                JSONObject item = choices.optJSONObject(position); if (item == null) return true;
                String word = item.optString("word"); dialog.dismiss(); wordActions(word); return true;
            });
            dialog.show();
        });
    }

    /**
     * One shallow menu: six groups on one scrolling sheet, one tap to any action. Daily actions
     * (grid, clues, words, keep, Undo/Redo, new fill, Repair, quality) stay on the main screen.
     */
    private void showMenu() {
        final AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(8), dp(2), dp(8), dp(8));
        menuGroup(body, dialog, "Puzzles", new String[] { "Saved puzzles", "New 15 × 15 puzzle", "New 21 × 21 puzzle", "Layout gallery", "Rename / save", "Puzzle history / checkpoints" });
        menuGroup(body, dialog, "Construction", new String[] { "Rebus / circle this square", "Symmetry: " + (puzzle.symmetry ? "on" : "off"), "Clear this entry", "Keep entire suggested fill", "Theme workshop / word placement" });
        menuGroup(body, dialog, "Fill & repair", new String[] { "Improve fill", "Improve around this square", "Alternative fills", "Repair workshop", "Search longer", "New fill", "Word ratings", "Protected answers" });
        menuGroup(body, dialog, "Review & submission", new String[] { "Puzzle quality", "Submission preview", "Test solve", "Submission suite / PDF / PUZ" });
        menuGroup(body, dialog, "Import & export", new String[] { "Export project", "Export IPUZ", "Import project / IPUZ / PUZ" });
        menuGroup(body, dialog, "Settings & help", new String[] { "Settings", "How to use", "About / credits" });
        ScrollView scroll = new ScrollView(this); scroll.addView(body);
        dialog[0] = new AlertDialog.Builder(this).setTitle("Your construction desk").setView(scroll).setNegativeButton("Close", null).create();
        dialog[0].show();
    }

    private void menuGroup(LinearLayout body, AlertDialog[] dialog, String title, String[] items) {
        TextView heading = text(title, 13, TEAL); heading.setTypeface(null, Typeface.BOLD); heading.setPadding(dp(8), dp(12), dp(8), dp(2));
        heading.setAccessibilityHeading(true); body.addView(heading);
        for (String item : items) {
            TextView row = text(item, 16, INK); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(14), 0, dp(8), 0); row.setMinHeight(dp(46));
            row.setBackground(round(Color.rgb(246,248,246), 4)); row.setClickable(true); row.setFocusable(true);
            row.setOnClickListener(v -> { if (dialog[0] != null) dialog[0].dismiss(); menuAction(item); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(1), 0, dp(1)); body.addView(row, lp);
        }
    }

    private void menuAction(String item) {
        if (item.startsWith("Symmetry")) { puzzle.symmetry = !puzzle.symmetry; saveNow(false); toast(puzzle.symmetry ? "Blocks now have rotational symmetry." : "Block symmetry is off."); return; }
        switch (item) {
            case "Saved puzzles": showProjects(); break;
            case "New 15 × 15 puzzle": newPuzzleMenu(15); break;
            case "New 21 × 21 puzzle": newPuzzleMenu(21); break;
            case "Layout gallery": showLayouts(puzzle.size); break;
            case "Rename / save": rename(); break;
            case "Puzzle history / checkpoints": openHistory(); break;
            case "Rebus / circle this square": rebusDialog(); break;
            case "Clear this entry": clearEntry(); break;
            case "Keep entire suggested fill": keepEntireFill(); break;
            case "Theme workshop / word placement": showThemes(); break;
            case "Repair workshop": repairWorkshop(); break;
            case "Improve fill": improveFill(null, "the whole grid"); break;
            case "Improve around this square": improveAround(); break;
            case "Alternative fills": alternativeFills(); break;
            case "Search longer": requestFill(120000); break;
            case "New fill": puzzle.suggestion = null; requestFill(30000, true); break;
            case "Word ratings": wordRatings(); break;
            case "Protected answers": protectedAnswers(); break;
            case "Submission suite / PDF / PUZ": showSubmission(); break;
            case "Puzzle quality": showQuality(); break;
            case "Submission preview": showPreview(); break;
            case "Test solve": showSolve(); break;
            case "Export project": export(false); break;
            case "Export IPUZ": export(true); break;
            case "Import project / IPUZ / PUZ":
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*"); startActivityForResult(intent, 71); break;
            case "Settings": showSettings(); break;
            case "How to use": help(); break;
            case "About / credits": credits(); break;
        }
    }

    private void clearEntry() {
        Puzzle.Entry entry = puzzle.selectedEntry(); if (entry == null) { toast("Select a white square first."); return; }
        final List<Puzzle.Entry> locks = new ArrayList<>(); if (puzzle.locked(entry)) locks.add(entry);
        unlockThen(locks, () -> {
            if (!beforeChange("Before clearing entry")) return;
            remember(); release(locks); puzzle.deleteWord(entry); changed();
        });
    }

    private void keepEntireFill() {
        if (puzzle.suggestion == null) { toast("Wait for a complete fill first."); return; }
        String unmet = unmetRequirements();
        String message = "All suggested letters will become your fixed entries. You can undo this.";
        if (!unmet.isEmpty()) message = "This fill does not meet your requirements: " + unmet + ". Keeping it records that you chose to waive them for this puzzle. The search can keep looking instead.\n\n" + message;
        new AlertDialog.Builder(this).setTitle(unmet.isEmpty() ? "Keep the entire fill?" : "Keep a fill that misses your requirements?").setMessage(message).setNegativeButton("Cancel", null)
            .setPositiveButton(unmet.isEmpty() ? "Keep fill" : "Keep anyway", (d,w) -> {
                if (!beforeChange("Before fixing entire fill")) return;
                remember();
                puzzle.keepAll();
                if (!unmet.isEmpty()) waiveUnmet();
                changed();
            }).show();
    }

    /** Requirements the displayed fill misses, in words, or an empty string. */
    private String unmetRequirements() {
        if (lastPolicy == null || lastPolicy.optBoolean("qualifies", true)) return "";
        List<String> parts = new ArrayList<>();
        JSONObject pangram = lastPolicy.optJSONObject("pangram");
        if (pangram != null && !pangram.optBoolean("satisfied", true)) {
            JSONArray missing = pangram.optJSONArray("missing"); StringBuilder m = new StringBuilder();
            if (missing != null) for (int i = 0; i < missing.length(); i++) m.append(missing.optString(i));
            parts.add(m.length() > 0 ? "pangram (missing " + m + ")" : "double pangram");
        }
        JSONObject dup = lastPolicy.optJSONObject("duplication");
        if (dup != null && !dup.optBoolean("satisfied", true)) parts.add(dup.optInt("strictConflicts") + " repeated word" + (dup.optInt("strictConflicts") == 1 ? "" : "s"));
        return android.text.TextUtils.join(" and ", parts);
    }

    private void waiveUnmet() {
        JSONObject pangram = lastPolicy == null ? null : lastPolicy.optJSONObject("pangram");
        JSONObject dup = lastPolicy == null ? null : lastPolicy.optJSONObject("duplication");
        if (pangram != null && !pangram.optBoolean("satisfied", true)) puzzle.waivers.add("pangram");
        if (dup != null && !dup.optBoolean("satisfied", true)) puzzle.waivers.add("duplication");
    }

    /** Long-press actions for the answer through the pressed square. */
    private void answerActions() {
        Puzzle.Entry entry = puzzle.selectedEntry();
        if (entry == null) return;
        String word = puzzle.displayedWord(entry);
        boolean complete = !word.contains(" ");
        String protection = RepairPlan.protection(puzzle, entry);
        boolean typedAny = false; for (int i : entry.cells) if (puzzle.manual[i] != ' ') typedAny = true;
        List<String> actions = new ArrayList<>();
        if (complete && puzzle.suggestion != null) actions.add("Keep this answer");
        if (protection != null) actions.add("Unlock answer"); else if (puzzle.lockable(entry)) actions.add("Lock answer");
        actions.add("Replace… (word suggestions)");
        actions.add("Clear this answer");
        if (complete && WordRatings.valid(word)) { actions.add("Leave " + word + " out of this puzzle"); actions.add("Rate " + word + " for every puzzle…"); }
        actions.add("Write or research the clue");
        String title = entry.label() + " · " + puzzle.pattern(entry) + (protection != null ? " · locked" : "");
        new AlertDialog.Builder(this).setTitle(title).setItems(actions.toArray(new String[0]), (d, w) -> {
            String a = actions.get(w);
            if (a.equals("Keep this answer")) keepWord();
            else if (a.equals("Lock answer") || a.equals("Unlock answer")) {
                remember(); if (protection == null) puzzle.lock(entry); else puzzle.unlock(entry);
                puzzle.modified = System.currentTimeMillis(); saveNow(false); refreshSelection();
            }
            else if (a.startsWith("Replace")) showCandidates();
            else if (a.equals("Clear this answer")) clearEntry();
            else if (a.startsWith("Leave ")) { remember(); puzzle.rejected.add(word); puzzle.suggestion = null; changed(); toast(word + " is left out of this puzzle only. Your word ratings are unchanged."); }
            else if (a.startsWith("Rate ")) chooseRating(word);
            else if (a.startsWith("Write or research")) showClues();
        }).setNegativeButton("Close", null).show();
    }

    private void showSettings() {
        leaveWorkspace(); screen = "settings"; themeView = null;
        setContentView(new SettingsScreen(this, new SettingsScreen.Host() {
            public Puzzle puzzle() { return puzzle; }
            public android.content.SharedPreferences prefs() { return getSharedPreferences("studio", 0); }
            public void puzzleChanged(Runnable change) { remember(); change.run(); puzzle.suggestion = null; metadataChanged(); }
            public void back() { showGrid(); }
            public void appearance() { showAppearance(); }
            public void wordlist() { settings(); }
            public void wordRatings() { MainActivity.this.wordRatings(); }
            public void protectedAnswers() { MainActivity.this.protectedAnswers(); }
            public void history() { openHistory(); }
            public void aiSettings() { ThemeAssistant.settings(MainActivity.this, () -> showSettings()); }
            public void help() { MainActivity.this.help(); }
            public void credits() { MainActivity.this.credits(); }
            public void allowedRepeats() { MainActivity.this.allowedRepeats(); }
            public void resetVocabulary() { MainActivity.this.resetVocabulary(); }
        }));
    }

    /** Appearance for all puzzles, opened from Settings and returning to it. The grid reads the stored choices when it is next built. */
    private void showAppearance() {
        leaveWorkspace(); screen = "appearance"; themeView = null;
        setContentView(new AppearanceScreen(this, getSharedPreferences("studio", 0), this::showSettings));
    }

    private void allowedRepeats() {
        List<String> keys = new ArrayList<>(puzzle.allowedRepeats);
        if (keys.isEmpty()) { new AlertDialog.Builder(this).setTitle("Allowed repeats").setMessage("No repeats are allowed in this puzzle. When Quality shows a repeated word you meant, such as a theme built on one word, choose Allow in this puzzle there.").setPositiveButton("OK", null).show(); return; }
        String[] labels = new String[keys.size()]; for (int i = 0; i < labels.length; i++) labels[i] = keys.get(i) + " · tap to stop allowing";
        new AlertDialog.Builder(this).setTitle("Allowed repeats in this puzzle").setItems(labels, (d, w) -> {
            remember(); puzzle.allowedRepeats.remove(keys.get(w)); puzzle.suggestion = null; metadataChanged(); if (screen.equals("settings")) showSettings();
        }).setNegativeButton("Done", null).show();
    }

    private void resetVocabulary() {
        new AlertDialog.Builder(this).setTitle("Clear vocabulary tracking?").setMessage("This forgets which answers your saved puzzles share. Your puzzles and word ratings are not changed.")
            .setNegativeButton("Cancel", null).setPositiveButton("Clear", (d, w) -> {
                VocabularyTracker t = vocabulary(); t.clear(); puzzle.overused.clear();
                // Stay indexed, so cleared counts are not rebuilt from older saves; new saves count again.
                getSharedPreferences("vocabulary", 0).edit().putString("index", t.toJson().toString()).putBoolean("indexed", true).apply();
                toast("Vocabulary tracking cleared.");
            }).show();
    }

    private VocabularyTracker vocabularyTracker;
    /** The local reuse index, loaded once. The first use with tracking on counts the puzzles already saved. */
    private VocabularyTracker vocabulary() {
        if (vocabularyTracker != null) return vocabularyTracker;
        android.content.SharedPreferences prefs = getSharedPreferences("vocabulary", 0);
        try { vocabularyTracker = VocabularyTracker.fromJson(new JSONObject(prefs.getString("index", "{}"))); }
        catch (Exception error) { vocabularyTracker = new VocabularyTracker(); }
        if (fill().vocabularyTracking && store != null) {
            List<String> ids = new ArrayList<>();
            List<Puzzle> saved = store.list();
            for (Puzzle p : saved) ids.add(p.id);
            if (!prefs.getBoolean("indexed", false)) { for (Puzzle p : saved) vocabularyTracker.record(p); prefs.edit().putBoolean("indexed", true).apply(); }
            vocabularyTracker.retain(ids); vocabularyTracker.record(puzzle);
            prefs.edit().putString("index", vocabularyTracker.toJson().toString()).apply();
        }
        return vocabularyTracker;
    }

    /** Called after each save: records this puzzle's automatic answers once (replacing its earlier record). */
    private void trackVocabulary() {
        FillSettings s = fill();
        if (!s.vocabularyTracking) { puzzle.overused.clear(); return; }
        VocabularyTracker t = vocabulary();
        String before = t.toJson().optString(puzzle.id, "");
        t.record(puzzle);
        if (!before.equals(t.toJson().optString(puzzle.id, ""))) getSharedPreferences("vocabulary", 0).edit().putString("index", t.toJson().toString()).apply();
    }

    private void refreshOverused() {
        FillSettings s = fill(); puzzle.overused.clear();
        if (s.vocabularyTracking) puzzle.overused.addAll(vocabulary().overused(puzzle, s.vocabularyThreshold));
    }

    private FillSettings fill() { return FillSettings.from(getSharedPreferences("studio", 0).getAll()); }

    private void newPuzzleMenu(int size) { showLayouts(size); }

    private void leaveWorkspace() {
        if (themeView != null) { themeTargetSize = themeView.targetSize(); themeScope = themeView.scopeSelection(); themeView.pauseSearch(); }
        if (engine != null) engine.pause();
        android.view.inputmethod.InputMethodManager input = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        View focus = getCurrentFocus(); if (input != null && focus != null) input.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        saveNow(false);
    }

    private void metadataChanged() {
        puzzle.modified = System.currentTimeMillis();
        handler.removeCallbacks(saveLater); handler.postDelayed(saveLater, 180);
    }

    private void showGrid() { leaveWorkspace(); buildUi(); requestFill(30000); }

    /** Opens the clue view used last: one at a time (the default) or the All clues list. */
    private void showClues() {
        if ("all".equals(getSharedPreferences("studio", 0).getString("clueView", "one"))) showAllClues(); else showClueWorkshop();
    }

    private void showAllClues() {
        leaveWorkspace(); screen = "clues"; themeView = null;
        android.content.SharedPreferences prefs = getSharedPreferences("studio", 0);
        prefs.edit().putString("clueView", "all").apply();
        final ClueListView[] view = new ClueListView[1];
        view[0] = new ClueListView(this, new ClueListView.Host() {
            public Puzzle getPuzzle() { return puzzle; }
            public void onClueChanged() { metadataChanged(); }
            public void onReturnToGrid() { saveClueListState(view[0]); showGrid(); }
            public void openEntry(Puzzle.Entry entry) {
                saveClueListState(view[0]);
                if (entry != null) { puzzle.selected = entry.cells[0]; puzzle.across = entry.across; }
                showClueWorkshop();
            }
        }, prefs.getInt("clueListFilter", 0), prefs.getBoolean("clueListCompact", false));
        setContentView(view[0]);
    }

    private void saveClueListState(ClueListView view) {
        if (view != null) getSharedPreferences("studio", 0).edit().putInt("clueListFilter", view.filter()).putBoolean("clueListCompact", view.compact()).apply();
    }

    private void showClueWorkshop() {
        leaveWorkspace(); screen = "clues"; themeView = null;
        getSharedPreferences("studio", 0).edit().putString("clueView", "one").apply();
        setContentView(new ClueEditorView(this, new ClueEditorView.Host() {
            public void onAllClues() { showAllClues(); }
            public Puzzle getPuzzle() { return puzzle; }
            public void onClueChanged() { metadataChanged(); }
            public void onReturnToGrid() { showGrid(); }
            public void onKeepAnswer(Puzzle.Entry entry) {
                if (puzzle.displayedWord(entry).contains(" ")) { toast("Finish this answer first."); return; }
                remember();
                for (int cell : entry.cells) puzzle.setManualToken(cell, puzzle.displayedToken(cell));
                metadataChanged();
            }
        }));
    }

    private void showLayouts(int size) {
        leaveWorkspace(); screen = "layouts"; themeView = null;
        setContentView(new LayoutPicker(this, layouts, size, new LayoutPicker.Host() {
            public void back() { showGrid(); }
            public void chosen(JSONObject template, LayoutFilter filter) {
                try {
                    Puzzle next = fromTemplate(template);
                    // The gallery's target choices travel with the new puzzle on purpose.
                    next.publicationProfile = filter.profileValue() != null ? filter.profileValue() : puzzle.publicationProfile;
                    if (filter.kind > 0) next.themeless = filter.kind == 2;
                    else next.themeless = "themeless".equals(LayoutFilter.kindOf(template));
                    if (filter.day > 0) next.targetDay = LayoutFilter.DAYS[filter.day];
                    openNewPuzzle(next);
                }
                catch (Exception error) { showError(error.getMessage()); }
            }
            public void blank(int n) { openNewPuzzle(new Puzzle(n)); }
        }));
    }

    private void openNewPuzzle(Puzzle next) {
        if (!saveNow(false)) return;
        next.minScore = puzzle.minScore; next.familiarOnly = puzzle.familiarOnly;
        opened(next); puzzle = next; themeTargetSize = next.size; themeScope = 0; undo.clear(); redo.clear();
        saveNow(false); buildUi(); changed();
    }

    private void showThemes() {
        leaveWorkspace(); screen = "themes";
        themeView = new ThemePlannerView(this, layouts, new ThemePlannerView.Host() {
            public Puzzle puzzle() { return MainActivity.this.puzzle; }
            public void saved() { metadataChanged(); }
            public void back() { showGrid(); }
            public void cancel() { if (engine != null) engine.pause(); }
            public void search(JSONObject request, EngineController.ThemeListener listener) {
                try {
                    JSONObject options = fill().engineOptions(puzzle, ratings);
                    java.util.Iterator<String> keys = options.keys(); while (keys.hasNext()) { String key = keys.next(); request.put(key, options.get(key)); }
                } catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); return; }
                engine.submitTheme(request, (rev, result) -> { if (!destroyed && !background && screen.equals("themes")) listener.update(rev, result); });
            }
            public void apply(JSONObject plan) { applyThemePlan(plan); }
            public void openLayout(int size, boolean[] blocks, String[] tokens) { openGeneratedLayout(size, blocks, tokens); }
        });
        if (themeTargetSize != 0) themeView.restoreOptions(themeTargetSize, themeScope);
        setContentView(themeView);
    }

    private void applyThemePlan(JSONObject plan) {
        try {
            JSONObject validation = plan.optJSONObject("validation");
            if (!plan.optBoolean("verified") || validation == null || !validation.optBoolean("valid")) throw new IllegalArgumentException("This plan has no verified complete fill.");
            int size = plan.getInt("width");
            if ((size != 15 && size != 21) || plan.getInt("height") != size) throw new IllegalArgumentException("Unsupported plan size.");
            boolean current = plan.optString("layoutId").equals("current");
            if (current && size != puzzle.size) throw new IllegalArgumentException("The current grid changed. Search again.");
            Puzzle next = current ? puzzle.copy() : themedPuzzle(size, plan.optString("name", "Theme puzzle"));
            JSONArray manual = plan.getJSONArray("manualCells"), solution = plan.getJSONArray("solution");
            if (manual.length() != size * size || solution.length() != manual.length()) throw new IllegalArgumentException("Incomplete plan data.");
            String[] witness = new String[manual.length()];
            for (int i = 0; i < manual.length(); i++) {
                String token = manual.getString(i); witness[i] = solution.getString(i);
                if (!token.equals(".") && !token.equals(" ") && !token.matches("[A-Z]{1,12}")) throw new IllegalArgumentException("Invalid square in theme plan.");
                if (current && (puzzle.blocks[i] != token.equals(".") || !puzzle.fixedToken(i).equals(" ") && !puzzle.fixedToken(i).equals(token))) throw new IllegalArgumentException("Your fixed entries changed. Search again before using this plan.");
                next.blocks[i] = token.equals("."); if (!next.blocks[i]) next.setManualToken(i, token);
            }
            if (!next.acceptsWitness(witness)) throw new IllegalArgumentException("The fill does not match the required entries.");
            next.setWitness(witness);
            Set<String> found = new HashSet<>();
            for (Puzzle.Entry entry : next.entries()) found.add(next.displayedWord(entry));
            for (Puzzle.ThemeWord word : next.themeWords) if (!found.contains(Puzzle.normalizeWord(word.answer))) throw new IllegalArgumentException("A required theme answer is missing from the plan.");
            if (!saveNow(false)) return;
            if (current && !beforeChange("Before applying theme plan")) return;
            if (current) remember(); else { undo.clear(); redo.clear(); }
            next.selectFirstOpen(); puzzle = next; metadataChanged(); saveNow(false); buildUi(); requestFill(30000);
        } catch (Exception error) { showError(error.getMessage() == null ? "The checked plan could not be applied." : error.getMessage()); }
    }

    /** A new puzzle that carries the current theme, contact details and fill settings, but no grid. */
    private Puzzle themedPuzzle(int size, String name) {
        Puzzle next = new Puzzle(size);
        next.title = puzzle.themeDescription.trim().isEmpty() ? name : puzzle.themeDescription.split("\n", 2)[0];
        next.author = puzzle.author; next.email = puzzle.email; next.phone = puzzle.phone; next.address = puzzle.address;
        next.copyright = puzzle.copyright; next.themeDescription = puzzle.themeDescription;
        next.publicationProfile = puzzle.publicationProfile; next.aiAssisted = puzzle.aiAssisted;
        next.minScore = puzzle.minScore; next.familiarOnly = puzzle.familiarOnly;
        next.revealerPosition = puzzle.revealerPosition; next.themesAcrossOnly = puzzle.themesAcrossOnly; next.themeSymmetry = puzzle.themeSymmetry;
        for (Puzzle.ThemeWord word : puzzle.themeWords) next.themeWords.add(new Puzzle.ThemeWord(word.answer, word.revealer));
        next.rejected.addAll(puzzle.rejected); next.fillMode = puzzle.fillMode;
        return next;
    }

    /** Opens a generated layout as a new puzzle: its black squares plus the theme answers typed in place. */
    private void openGeneratedLayout(int size, boolean[] blocks, String[] tokens) {
        try {
            if ((size != 15 && size != 21) || blocks.length != size * size || tokens.length != blocks.length) throw new IllegalArgumentException("Unsupported layout.");
            Puzzle next = themedPuzzle(size, "Theme puzzle");
            for (int i = 0; i < blocks.length; i++) {
                if (blocks[i] && tokens[i] != null) throw new IllegalArgumentException("A theme square is black in this layout.");
                if (tokens[i] != null && !tokens[i].matches("[A-Z]{1,12}")) throw new IllegalArgumentException("Invalid theme square.");
                next.blocks[i] = blocks[i];
            }
            String problem = next.structuralIssue();
            if (problem != null) throw new IllegalArgumentException(problem);
            for (int i = 0; i < tokens.length; i++) if (tokens[i] != null) next.setManualToken(i, tokens[i]);
            if (!saveNow(false)) return;
            undo.clear(); redo.clear();
            next.selectFirstOpen(); puzzle = next; metadataChanged(); saveNow(false); buildUi(); requestFill(30000);
        } catch (Exception error) { showError(error.getMessage() == null ? "The layout could not be opened." : error.getMessage()); }
    }

    /** The displayed complete fill (typed and suggested letters), or null while any square is open. */
    private String[] displayedSolution() {
        if (!puzzle.complete()) return null;
        String[] out = new String[puzzle.manual.length];
        for (int i = 0; i < out.length; i++) out[i] = puzzle.blocks[i] ? "." : puzzle.displayedToken(i);
        return out;
    }

    private void showQuality() {
        leaveWorkspace(); screen = "quality"; themeView = null;
        FillSettings.Resolved r = fill().resolve(puzzle);
        SubmissionProfiles.Publisher publisher = SubmissionProfiles.Publisher.from(puzzle.publicationProfile);
        SubmissionProfiles.Report report = null;
        try { report = SubmissionProfiles.preflight(SubmissionBridge.fromPuzzle(puzzle), publisher); } catch (Exception ignored) { }
        QualityScreen view = new QualityScreen(this, puzzle, r, publisher, report, new QualityScreen.Host() {
            public void back() { showGrid(); }
            public void showEntry(Puzzle.Entry e) { select(e); showGrid(); }
            public void openClue(Puzzle.Entry e) { select(e); showClueWorkshop(); }
            public void openAllClues() { showAllClues(); }
            public void improveAround(Puzzle.Entry e) { select(e); showGrid(); MainActivity.this.improveAround(); }
            public void improveFill() { showGrid(); MainActivity.this.improveFill(null, "the whole grid"); }
            public void allowRepeat(String key) { remember(); puzzle.allowedRepeats.add(key); metadataChanged(); toast("Allowed in this puzzle: " + key + ". Settings lists allowed repeats."); showQuality(); }
            public void dismiss(String key) { puzzle.dismissed.add(key); metadataChanged(); showQuality(); }
            public void undismissAll() { puzzle.dismissed.clear(); metadataChanged(); showQuality(); }
            public void submission() { showSubmission(); }
        });
        setContentView(view);
        String[] solution = displayedSolution();
        if (solution == null || engine == null) { view.show(null, false); return; }
        try {
            JSONObject command = new JSONObject().put("width", puzzle.size).put("height", puzzle.size).put("cells", new JSONArray(puzzle.cells()))
                .put("solution", new JSONArray(solution)).put("policy", FillSettings.policy(puzzle, r));
            engine.review(command, (rev, result) -> { if (!destroyed && screen.equals("quality")) view.show(result, result == null); });
        } catch (Exception error) { view.show(null, true); }
    }

    private void showPreview() {
        leaveWorkspace(); screen = "preview"; themeView = null;
        try { setContentView(new PreviewScreen(this, SubmissionBridge.fromPuzzle(puzzle), this::showGrid)); }
        catch (Exception error) { showGrid(); showError("The preview could not be prepared. " + error.getMessage()); }
    }

    private SolveScreen solveView;

    private void showSolve() {
        if (!SolveSession.ready(puzzle)) { toast("Complete every square before test-solving. The test solve uses the letters shown now."); return; }
        leaveWorkspace(); screen = "solve"; themeView = null;
        solveView = new SolveScreen(this, puzzle, () -> { solveView = null; showGrid(); });
        setContentView(solveView);
    }

    private void select(Puzzle.Entry e) { if (e != null) { puzzle.selected = e.cells[0]; puzzle.across = e.across; } }

    private void showSubmission() {
        leaveWorkspace(); screen = "submission"; themeView = null;
        setContentView(new SubmissionScreen(this, new SubmissionScreen.Host() {
            public Puzzle puzzle() { return MainActivity.this.puzzle; }
            public void saved() { metadataChanged(); }
            public void back() { showGrid(); }
            public void clues() { showClues(); }
            public void export(String name, String mime, byte[] bytes) { exportDocument(name, mime, bytes); }
        }));
    }

    private void rebusDialog() {
        int cell = puzzle.selected;
        if (puzzle.blocks[cell]) { toast("Choose a white square first."); return; }
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(18), 0, dp(18), 0);
        body.addView(text("Enter all letters for this one square. Both crossing answers use the complete token.", 14, INK));
        EditText token = new EditText(this); token.setSingleLine(true); token.setHint("For example, STAR");
        token.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        token.setFilters(new InputFilter[] { new InputFilter.LengthFilter(12) });
        token.setText(puzzle.fixedToken(cell).trim()); body.addView(token);
        android.widget.CheckBox circle = new android.widget.CheckBox(this); circle.setText("Circle this square"); circle.setChecked(puzzle.circles[cell]); body.addView(circle);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Rebus / circle").setView(body).setNegativeButton("Cancel", null).setPositiveButton("Apply", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = token.getText().toString().trim().toUpperCase(java.util.Locale.ROOT);
            if (!value.isEmpty() && !value.matches("[A-Z]{1,12}")) { token.setError("Use 1 to 12 letters, or leave blank to clear."); return; }
            final List<Puzzle.Entry> locks = puzzle.locksAgainst(cell, value); final boolean circled = circle.isChecked();
            dialog.dismiss();
            unlockThen(locks, () -> { remember(); release(locks); puzzle.setManualToken(cell, value); puzzle.circles[cell] = circled; changed(); });
        })); dialog.show();
    }

    private void exportDocument(String name, String mime, byte[] bytes) {
        if (destroyed || isFinishing()) return;
        exportName = name; exportBytes = bytes; exportData = null;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType(mime); intent.putExtra(Intent.EXTRA_TITLE, name); startActivityForResult(intent, 72);
    }

    private Puzzle createPuzzle(int size, int offset) throws Exception {
        int n = 0;
        for (int i = 0; i < templates.length(); i++) {
            JSONObject template = templates.getJSONObject(i);
            if (template.optInt("size") == size && n++ == offset) return fromTemplate(template);
        }
        return new Puzzle(size);
    }

    private Puzzle fromTemplate(JSONObject template) throws Exception {
        Puzzle p = new Puzzle(template.getInt("size")); p.title = template.optString("name", "New puzzle");
        JSONArray rows = template.getJSONArray("rows");
        if (rows.length() != p.size) throw new IllegalArgumentException("Invalid template height.");
        for (int y = 0; y < p.size; y++) {
            String row = rows.getString(y); if (row.length() != p.size) throw new IllegalArgumentException("Invalid template width.");
            for (int x = 0; x < p.size; x++) p.blocks[y * p.size + x] = row.charAt(x) == '#';
        }
        JSONArray witness = template.optJSONArray("referenceSolutionRows");
        if (witness != null && witness.length() == p.size) {
            List<String> values = new ArrayList<>();
            for (int y = 0; y < p.size; y++) {
                String row = witness.getString(y);
                for (int x = 0; x < row.length(); x++) values.add(row.charAt(x) == '#' ? "." : Character.toString(row.charAt(x)));
            }
            if (values.size() == p.size * p.size) p.warmSolution = values.toArray(new String[0]);
        }
        JSONArray manualRows = template.optJSONArray("manualRows");
        if (manualRows != null) {
            if (manualRows.length() != p.size) throw new IllegalArgumentException("Invalid demonstration grid height.");
            for (int y = 0; y < p.size; y++) {
                String row = manualRows.getString(y);
                if (row.length() != p.size) throw new IllegalArgumentException("Invalid demonstration grid width.");
                for (int x = 0; x < p.size; x++) { char letter = row.charAt(x); if (letter >= 'A' && letter <= 'Z' && !p.blocks[y * p.size + x]) p.manual[y * p.size + x] = letter; }
            }
        }
        p.selectFirstOpen(); return p;
    }

    private void showProjects() {
        if (!saveNow(false)) return;
        List<Puzzle> saved = store.list();
        List<String> labels = new ArrayList<>(); labels.add("＋ New 15 × 15"); labels.add("＋ New 21 × 21"); labels.add("History of this puzzle");
        for (Puzzle p : saved) labels.add(p.title + " · " + p.size + " × " + p.size + "\n" + p.manualCount() + " fixed letters · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(p.modified));
        new AlertDialog.Builder(this).setTitle("Saved puzzles").setItems(labels.toArray(new String[0]), (d, which) -> {
            if (which < 2) { newPuzzleMenu(which == 0 ? 15 : 21); return; }
            if (which == 2) { openHistory(); return; }
            puzzle = saved.get(which - 3); opened(puzzle); undo.clear(); redo.clear(); grid.resetZoom(); changed();
        }).show();
    }

    private void rename() {
        EditText input = new EditText(this); input.setSingleLine(true); input.setText(puzzle.title); input.setSelectAllOnFocus(true); input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(100) });
        new AlertDialog.Builder(this).setTitle("Puzzle name").setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", (d,w) -> {
            String name = input.getText().toString().trim(); if (!name.isEmpty()) puzzle.title = name; puzzle.modified = System.currentTimeMillis(); saveNow(true); refreshSelection();
        }).show();
    }

    private void settings() {
        String[] choices = { "Familiar fill · default", "Clean source list · more unusual entries", "Broader source list · includes weaker fill" };
        new AlertDialog.Builder(this).setTitle("Automatic fill vocabulary").setSingleChoiceItems(choices, puzzle.familiarOnly ? 0 : puzzle.minScore == 50 ? 1 : 2, (d,w) -> {
            remember(); puzzle.minScore = w == 2 ? 40 : 50; puzzle.familiarOnly = w == 0; puzzle.suggestion = null; d.dismiss(); changed();
        }).setNeutralButton("What this means", (d,w) -> new AlertDialog.Builder(this).setTitle("Wordlist quality").setMessage("Familiar fill uses clean source entries plus a conservative check for familiar words and phrases. It excludes much of the obscure vocabulary that still passes the source’s clean rating. It may also omit a good unusual answer.\n\nClean uses source ratings of at least 50. Broader allows 40 and above. Ratings and frequency checks are editorial aids, not guarantees of familiarity.\n\nThe app never lowers your choice automatically. Use Word ratings to exclude or discourage answers you do not want; ratings apply to automatic fill in every puzzle. Answers you type are always yours to keep and are never flagged.").setPositiveButton("OK",null).show()).setNegativeButton("Done", null).show();
    }

    /** Advanced is the 1.0 default; an explicit Standard choice saved by 0.4.x is kept. */
    private boolean advanced() { return fill().resolve(puzzle).advanced; }

    // Repair workshop. Searches run only when the constructor asks: the Repair button on the grid
    // or the menu opens it, and nothing opens by itself. Nothing in the puzzle changes until a
    // verified repair is approved and applied.
    private RepairPlan.Settings repairSettings() {
        android.content.SharedPreferences prefs = getSharedPreferences("studio", 0);
        RepairPlan.Settings s = new RepairPlan.Settings();
        // The 1.0 "repairProtectTyped" and "repairProtectThemes" preferences are ignored: only locks protect.
        s.autoOffer = prefs.getBoolean("repairAutoOffer", false);
        s.budgetSeconds = RepairPlan.Settings.budget(prefs.getInt("repairBudget", 20)); s.maxChanges = RepairPlan.Settings.changes(prefs.getInt("repairMaxChanges", 2));
        return s;
    }

    private void repairWorkshop() {
        if (puzzle.structuralIssue() != null) { toast("Adjust the grid before looking for repairs."); return; }
        RepairPlan.Settings s = repairSettings();
        int answers = 0; for (Puzzle.Entry e : puzzle.entries()) if (RepairPlan.protection(puzzle, e) != null) answers++;
        int squares = RepairPlan.protectedCells(puzzle).size(), open = RepairPlan.changeableCells(puzzle).size();
        String message = "Repair looks for the smallest changes to your typed letters that make a complete fill possible. It tries changing one answer at a time before any two together, and every repair it shows comes with a complete fill that has been checked."
            + "\n\nProtected: " + answers + (answers == 1 ? " answer, " : " answers, ") + squares + (squares == 1 ? " square" : " squares")
            + "\nRepair may change: " + open + (open == 1 ? " typed letter" : " typed letters")
            + "\nSearch: up to " + s.budgetSeconds + " seconds, " + (s.maxChanges == 1 ? "one answer at a time" : "up to two answers together")
            + "\n\nNothing changes until you choose a repair and apply it. Undo reverses it.";
        new AlertDialog.Builder(this).setTitle("Repair workshop").setMessage(message)
            .setPositiveButton("Find repairs", (d, w) -> findRepairs(false))
            .setNeutralButton("Protected answers", (d, w) -> protectedAnswers())
            .setNegativeButton("Repair settings", (d, w) -> showSettings()).show();
    }

    /** The lock manager: every locked answer and every complete answer that can be locked. */
    private void protectedAnswers() {
        List<Puzzle.Entry> list = RepairPlan.lockEntries(puzzle);
        if (list.isEmpty()) { toast("No complete answer to lock yet."); return; }
        String[] labels = new String[list.size()]; boolean[] checked = new boolean[list.size()];
        for (int i = 0; i < labels.length; i++) {
            Puzzle.Entry e = list.get(i); String why = RepairPlan.protection(puzzle, e);
            labels[i] = e.label() + "  " + puzzle.displayedWord(e) + ("theme".equals(why) ? "  · theme" : "");
            checked[i] = why != null;
        }
        boolean[] chosen = checked.clone();
        new AlertDialog.Builder(this).setTitle("Locked answers").setMultiChoiceItems(labels, chosen, (d, w, on) -> chosen[w] = on)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                boolean any = false; for (int i = 0; i < chosen.length; i++) any |= chosen[i] != checked[i];
                if (!any) return;
                remember();
                for (int i = 0; i < chosen.length; i++) if (chosen[i] != checked[i]) { if (chosen[i]) puzzle.lock(list.get(i)); else puzzle.unlock(list.get(i)); }
                puzzle.modified = System.currentTimeMillis(); saveNow(false); refreshSelection();
            }).show();
    }

    private void findRepairs(boolean knownImpossible) {
        if (engine == null) return;
        RepairPlan.Settings s = repairSettings();
        if (RepairPlan.changeableCells(puzzle).isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Nothing repair may change").setMessage("Every typed letter is protected. Choose Protected answers to let repair change an answer, then search again.")
                .setPositiveButton("Protected answers", (d, w) -> protectedAnswers()).setNegativeButton("Close", null).show();
            return;
        }
        final String[] base = puzzle.cells(); final TreeSet<Integer> baseProtected = RepairPlan.protectedCells(puzzle);
        JSONObject spec;
        try { spec = RepairPlan.request(puzzle, s, fill().engineOptions(puzzle, ratings), knownImpossible); }
        catch (Exception error) { showError("The repair search could not be prepared. " + error.getMessage()); return; }
        TextView progress = text("Starting…", 14, INK); progress.setPadding(dp(22), dp(8), dp(22), 0);
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Looking for repairs").setView(progress).setCancelable(false)
            .setNegativeButton("Cancel", (d, w) -> { repairRevision = -1; engine.pause(); toast("Repair search cancelled. Nothing changed."); requestFill(30000); }).show();
        final long[] mine = new long[1];
        mine[0] = repairRevision = engine.submitRepair(spec, (rev, result) -> {
            if (rev != repairRevision || rev != mine[0]) return;
            if (result.optBoolean("searching")) { progress.setText(repairProgress(result)); return; }
            repairRevision = -1; dialog.dismiss();
            showRepairs(result, base, baseProtected);
            requestFill(30000);
        });
    }

    private String repairProgress(JSONObject r) {
        JSONObject t = r.optJSONObject("tried"); if (t == null) return "Searching…";
        JSONArray found = r.optJSONArray("proposals"); int n = found == null ? 0 : found.length();
        int retries = t.optInt("retries");
        return "Tried " + t.optInt("singles") + " of " + t.optInt("totalSingles") + " single-answer changes"
            + (retries > 0 ? "\nRetried " + retries + (retries == 1 ? " change that needed more time" : " changes that needed more time") : "")
            + (t.optInt("pairs") > 0 ? "\nTried " + t.optInt("pairs") + " of " + t.optInt("totalPairs") + " pairs" : "")
            + "\nVerified repairs so far: " + n + "\n" + Math.round(r.optLong("elapsedMs") / 1000.0) + " of " + Math.round(r.optLong("budgetMs") / 1000.0) + " seconds";
    }

    private void showRepairs(JSONObject result, String[] base, TreeSet<Integer> baseProtected) {
        String state = result.optString("state"), note = "";
        JSONArray diagnostics = result.optJSONArray("diagnostics");
        if (diagnostics != null && diagnostics.length() > 0) note = diagnostics.optJSONObject(diagnostics.length() - 1).optString("message");
        if ("fillable_as_is".equals(state)) {
            JSONObject fill = result.optJSONObject("fillableAsIs"); JSONArray solution = fill == null ? null : fill.optJSONArray("solution");
            new AlertDialog.Builder(this).setTitle("No change needed").setMessage("A longer search found a complete fill that keeps every letter you typed.")
                .setNegativeButton("Close", null).setPositiveButton("Show the fill", (d, w) -> {
                    if (solution == null || !Arrays.equals(puzzle.cells(), base)) { toast("The grid changed after this search. Search again."); return; }
                    String[] cells = new String[solution.length()]; for (int i = 0; i < cells.length; i++) cells[i] = solution.optString(i);
                    if (!puzzle.acceptsWitness(cells)) { toast("That fill no longer matches the grid."); return; }
                    puzzle.warmSolution = cells; changed();
                }).show();
            return;
        }
        if ("error".equals(state)) { showError(result.optString("error", "The repair search failed. Nothing changed.")); return; }
        List<RepairPlan.Proposal> proposals = new ArrayList<>(); int rejected = 0;
        JSONArray list = result.optJSONArray("proposals");
        if (list != null) for (int i = 0; i < list.length(); i++) {
            try { proposals.add(new RepairPlan.Proposal(base, baseProtected, list.getJSONObject(i))); } catch (Exception error) { rejected++; }
        }
        if (proposals.isEmpty()) {
            String why = "invalid_grid".equals(state) || "nothing_to_change".equals(state) ? note : note.isEmpty() ? "No verified repair was found within this search." : note;
            new AlertDialog.Builder(this).setTitle("No repair found").setMessage(why + (rejected > 0 ? "\n\n" + rejected + " result(s) failed the app's own check and were discarded." : "") + "\n\nNothing changed.")
                .setNeutralButton("Protected answers", (d, w) -> protectedAnswers()).setPositiveButton("OK", null).show();
            return;
        }
        String[] items = new String[proposals.size()];
        for (int i = 0; i < items.length; i++) {
            RepairPlan.Proposal p = proposals.get(i);
            items[i] = (i + 1) + ". " + p.summary() + "\n" + android.text.TextUtils.join("\n", p.changes) + "\nKeeps " + p.baseProtected.size() + " protected squares · complete fill checked"
                + (p.requirements.isEmpty() ? "" : "\n" + p.requirements);
        }
        final String ranking = result.optString("ranking") + (note.isEmpty() ? "" : "\n\n" + note);
        new AlertDialog.Builder(this).setTitle("Choose a repair to preview").setItems(items, (d, w) -> previewRepair(proposals, w, result, base, baseProtected))
            .setNeutralButton("How these are ranked", (d, w) -> new AlertDialog.Builder(this).setTitle("Ranking").setMessage(ranking).setPositiveButton("Back", (x, y) -> showRepairs(result, base, baseProtected)).show())
            .setNegativeButton("Close", null).show();
    }

    private void previewRepair(List<RepairPlan.Proposal> proposals, int index, JSONObject result, String[] base, TreeSet<Integer> baseProtected) {
        RepairPlan.Proposal p = proposals.get(index);
        Puzzle preview = puzzle.copy(); preview.selected = -1;
        try { p.apply(preview); preview.setWitness(p.solution); }
        catch (Exception error) { toast("This repair no longer matches the grid. Search again."); return; }
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16), dp(4), dp(16), 0);
        body.addView(text(p.summary() + "\n" + android.text.TextUtils.join("\n", p.changes) + (p.requirements.isEmpty() ? "" : "\n" + p.requirements), 14, INK));
        body.addView(text("Red squares change. Blue squares are protected and stay exactly as they are. Gray letters are the checked fill, which you can still change later.", 12, Color.rgb(84,96,98)));
        GridView view = new GridView(this, (cell, repeat) -> { });
        view.bind(preview); view.showTrouble(new HashSet<>(p.changedCells)); view.showProtected(new HashSet<>(p.baseProtected));
        body.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        new AlertDialog.Builder(this).setTitle("Repair " + (index + 1) + " of " + proposals.size()).setView(body)
            .setNegativeButton("Back", (d, w) -> showRepairs(result, base, baseProtected))
            .setPositiveButton("Apply repair", (d, w) -> {
                if (p.stale(puzzle)) {
                    new AlertDialog.Builder(this).setTitle("This repair is out of date").setMessage("The grid or its protected answers changed after this repair was found. Nothing was changed. Search again for repairs that fit the current grid.")
                        .setPositiveButton("Search again", (x, y) -> findRepairs(false)).setNegativeButton("Close", null).show();
                    return;
                }
                if (!beforeChange("Before repair")) return;
                remember(); p.apply(puzzle); changed();
                toast("Repair applied. Undo puts your previous letters back.");
            }).show();
    }

    private void wordRatings() {
        List<String> rated = new ArrayList<>();
        for (String word : ratings.preferred()) rated.add(word);
        for (String word : ratings.discouraged()) rated.add(word);
        for (String word : ratings.excluded()) rated.add(word);
        List<String> options = new ArrayList<>(); options.add("＋ Rate a word or phrase");
        options.add("This puzzle only: " + puzzle.rejected.size() + (puzzle.rejected.size() == 1 ? " word left out" : " words left out"));
        for (String word : rated) options.add(word + " · " + WordRatings.label(ratings.rating(word)));
        new AlertDialog.Builder(this).setTitle("Word ratings for automatic fill").setItems(options.toArray(new String[0]), (d,w) -> {
            if (w == 0) {
                EditText input = new EditText(this); input.setSingleLine(true); input.setHint("Word or phrase");
                new AlertDialog.Builder(this).setTitle("Rate a word").setView(input).setNegativeButton("Cancel", null).setPositiveButton("Next", (x,y) -> chooseRating(input.getText().toString())).show();
            } else if (w == 1) puzzleRejections();
            else chooseRating(rated.get(w - 2));
        }).setNeutralButton("About ratings", (d,w) -> new AlertDialog.Builder(this).setTitle("Word ratings").setMessage("One list applies to automatic fill in every puzzle.\n\nPreferred answers are tried first. Discouraged answers are used only when the grid cannot be completed without them. Excluded answers are never filled automatically. Neutral removes a rating.\n\nLeaving a word out of one puzzle affects only that puzzle and never changes these ratings. Answers you type are always kept, whatever their rating.").setPositiveButton("OK", null).show()).setNegativeButton("Done", null).show();
    }

    private void chooseRating(String text) {
        String word = Puzzle.normalizeWord(text == null ? "" : text);
        if (!WordRatings.valid(word)) { toast("Enter a word or phrase with 3 to 21 letters."); return; }
        WordRatings.Rating[] values = { WordRatings.Rating.PREFERRED, WordRatings.Rating.NEUTRAL, WordRatings.Rating.DISCOURAGED, WordRatings.Rating.EXCLUDED };
        String[] names = { "Preferred · try first", "Neutral · no rating", "Discouraged · only when needed", "Excluded · never fill automatically" };
        int current = Arrays.asList(values).indexOf(ratings.rating(word));
        new AlertDialog.Builder(this).setTitle(word + " in every puzzle").setSingleChoiceItems(names, current, (d,w) -> {
            d.dismiss();
            if (values[w] == ratings.rating(word)) return;
            ratings.set(word, values[w]);
            if (!saveRatings()) return;
            puzzle.suggestion = null; changed();
            toast(word + " is " + WordRatings.label(values[w]).toLowerCase(java.util.Locale.ROOT) + " for automatic fill.");
        }).setNegativeButton("Cancel", null).show();
    }

    private void wordActions(String text) {
        String word = Puzzle.normalizeWord(text);
        if (!WordRatings.valid(word)) return;
        String[] actions = { "Leave out of this puzzle", "Rate for every puzzle…" };
        new AlertDialog.Builder(this).setTitle(word).setItems(actions, (d,w) -> {
            if (w == 0) {
                remember(); puzzle.rejected.add(word); puzzle.suggestion = null; changed();
                toast(word + " is left out of this puzzle only. Your word ratings are unchanged.");
            } else chooseRating(word);
        }).setNegativeButton("Cancel", null).show();
    }

    private void puzzleRejections() {
        List<String> words = new ArrayList<>(puzzle.rejected); java.util.Collections.sort(words);
        if (words.isEmpty()) { new AlertDialog.Builder(this).setTitle("This puzzle only").setMessage("No words are left out of this puzzle. Long-press a word in Words to leave it out here without rating it.").setPositiveButton("OK", null).show(); return; }
        List<String> options = new ArrayList<>(); for (String word : words) options.add(word + " · tap to allow here again");
        new AlertDialog.Builder(this).setTitle("Left out of this puzzle").setItems(options.toArray(new String[0]), (d,w) -> {
            remember(); puzzle.rejected.remove(words.get(w)); puzzle.suggestion = null; changed();
        }).setNegativeButton("Done", null).show();
    }

    /** Opening, restoring or creating a puzzle never touches the global ratings. */
    private void opened(Puzzle p) {
        p.legacyBans.clear();
        p.suggestion = null;
    }

    private WordRatings loadRatings() {
        android.content.SharedPreferences prefs = getSharedPreferences("studio", 0);
        // "banned" is the 0.3.0 global ban list; it is the Excluded rating unchanged.
        return new WordRatings(prefs.getStringSet("preferredWords", new HashSet<String>()), prefs.getStringSet("discouragedWords", new HashSet<String>()), prefs.getStringSet("banned", new HashSet<String>()));
    }

    private boolean saveRatings() {
        boolean saved = getSharedPreferences("studio",0).edit().putStringSet("preferredWords", ratings.preferred())
            .putStringSet("discouragedWords", ratings.discouraged()).putStringSet("banned", ratings.excluded()).commit();
        if (!saved) showError("Your word ratings could not be saved.");
        return saved;
    }

    private void initializeDefaultBans() throws Exception {
        if (getSharedPreferences("studio", 0).getBoolean("defaultBansAdded", false)) return;
        Set<String> bans = new LinkedHashSet<>();
        try (InputStream input = getAssets().open("default-exclusions.txt")) {
            for (String line : ProjectStore.read(input, 100000).split("\\r?\\n")) {
                line = line.trim(); if (line.isEmpty() || line.startsWith("#")) continue;
                String word = Puzzle.normalizeWord(line); if (word.length() >= 3 && word.length() <= 21) bans.add(word);
            }
        }
        getSharedPreferences("studio",0).edit().putStringSet("banned", bans).putBoolean("defaultBansAdded", true).apply();
    }

    private boolean saveNow(boolean announce) {
        handler.removeCallbacks(saveLater);
        if (store == null || puzzle == null) return false;
        try { store.save(puzzle); }
        catch (Exception error) {
            reportSaveError("Your latest changes could not be saved. Export the project before closing. " + error.getMessage());
            return false;
        }
        try { trackVocabulary(); } catch (Exception error) { android.util.Log.w("CrosswordStudio", "Vocabulary tracking skipped", error); }
        try {
            scheduleHistory();
            saveError = "";
        } catch (Exception error) {
            reportSaveError("Your current puzzle was saved, but its history could not be updated. " + error.getMessage());
        }
        if (announce) toast("Puzzle saved.");
        return true;
    }

    private void reportSaveError(String message) {
        if (!message.equals(saveError)) showError(message);
        saveError = message;
    }
    private int historyInterval() { return getSharedPreferences("studio",0).getInt("historyMinutes",5); }
    private int historyLimit() { return getSharedPreferences("studio",0).getInt("historyLimit",100); }
    private void scheduleHistory() throws Exception {
        handler.removeCallbacks(historyTick);
        if (history == null || historyInterval() == 0) return;
        long now = System.currentTimeMillis(), interval = historyInterval() * 60000L;
        if (!puzzle.id.equals(scheduledPuzzle) || historyDue <= now || historyDue - now > interval) {
            scheduledPuzzle = puzzle.id;
            historyDue = now + history.automatic(puzzle,historyInterval(),historyLimit());
        }
        if (!background && !destroyed) handler.postDelayed(historyTick, Math.max(1, historyDue - now));
    }
    private boolean beforeChange(String name) {
        if (historyInterval() == 0) return true;
        try { history.checkpoint(puzzle,name,false,false,historyLimit()); return true; }
        catch (Exception error) { reportSaveError("Could not save a checkpoint. " + error.getMessage()); return false; }
    }
    private void openHistory() {
        if (history == null || !saveNow(false)) return;
        new HistoryDialog(this,history,new HistoryDialog.Host() {
            public Puzzle puzzle() { return puzzle; }
            public long lastSave() { return store.lastSave(puzzle); }
            public int interval() { return historyInterval(); }
            public int limit() { return historyLimit(); }
            public void configure(int minutes,int keep) throws Exception {
                if (!getSharedPreferences("studio",0).edit().putInt("historyMinutes",minutes).putInt("historyLimit",keep).commit())
                    throw new java.io.IOException("Could not save history settings");
                history.trimAll(keep); scheduledPuzzle = ""; scheduleHistory();
            }
            public void restore(PuzzleHistory.Item item) throws Exception {
                Puzzle next = history.prepareRestore(puzzle,item,historyLimit());
                // Ratings are global and are never changed by a checkpoint. A pre-0.4.0
                // checkpoint's ban list was a copy of them, so only this puzzle's own rejections return.
                opened(next);
                next.modified = System.currentTimeMillis();
                store.save(next);
                engine.pause(); revision = -1; handler.removeCallbacks(saveLater);
                puzzle = next; scheduledPuzzle = ""; undo.clear(); redo.clear();
                buildUi(); requestFill(30000); scheduleHistory();
                toast("Checkpoint restored. Your previous puzzle is in history.");
            }
        }).show();
    }

    private void export(boolean ipuz) {
        try {
            exportData = (ipuz ? ProjectStore.ipuz(puzzle) : ProjectStore.encode(puzzle)).toString(2);
            exportBytes = exportData.getBytes(StandardCharsets.UTF_8);
            exportName = puzzle.title.replaceAll("[^A-Za-z0-9_-]+", "-") + (ipuz ? ".ipuz" : ".crossword.json");
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("application/json"); intent.putExtra(Intent.EXTRA_TITLE, exportName); startActivityForResult(intent, 72);
        } catch (Exception error) { showError(error.getMessage() == null ? "The project could not be prepared for export." : error.getMessage()); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (request == 72 && exportBytes != null) {
                try (OutputStream output = getContentResolver().openOutputStream(uri)) { if (output == null) throw new IllegalStateException(); output.write(exportBytes); }
                toast("Exported " + exportName + "."); exportData = null; exportBytes = null;
            } else if (request == 71) {
                Puzzle imported;
                try (InputStream input = getContentResolver().openInputStream(uri)) { if (input == null) throw new IllegalArgumentException("The file could not be opened."); byte[] raw = ProjectStore.readBytes(input, ProjectStore.FILE_LIMIT); if (raw.length >= 14 && "ACROSS&DOWN".equals(new String(raw, 2, 11, StandardCharsets.US_ASCII))) imported = SubmissionBridge.toPuzzle(PuzFormat.decode(raw)); else imported = ProjectStore.importFile(new JSONObject(new String(raw, StandardCharsets.UTF_8).replace("\ufeff", ""))); }
                if (!saveNow(false)) return;
                imported.id = UUID.randomUUID().toString();
                // A project's old ban list is honored for that puzzle only; it never changes the global ratings.
                for (String word : imported.legacyBans) if (ratings.rating(word) != WordRatings.Rating.EXCLUDED && WordRatings.valid(word)) imported.rejected.add(word);
                opened(imported);
                puzzle = imported; undo.clear(); redo.clear(); grid.resetZoom(); changed();
            }
        } catch (Exception error) { showError(error.getMessage() == null ? "The file operation could not be completed." : error.getMessage()); }
    }

    private void help() {
        String text = "The keyboard opens by default. Select a square and type. Hide keys gives the full grid more room. Dark letters are yours and remain fixed. Gray letters belong to a verified complete fill and can change whenever you edit. Tap the same square twice to switch direction. Long-press a square for answer actions: keep, protect or unprotect, replace, clear, leave out of this puzzle, rate for every puzzle, or write the clue.\n\n"
            + "Keep word fixes the selected suggestion. Words opens pattern matches; a check mark means that word occurs in an actual verified completion. Long-press a word in that list to leave it out of this puzzle or to give it a rating for every puzzle. New fill searches for another complete arrangement.\n\n"
            + "REPAIR. The Repair button beside the status line opens the repair workshop at any time. It stays muted while a checked fill exists and turns amber (Repair ●) when no fill has been found yet, or red (Repair !) when no completion exists with your letters. It never opens or searches by itself. The workshop looks for the smallest change to letters you have not protected, one answer at a time before two together, shows each repair with its checked complete fill and changes nothing until you apply one. Undo reverses it.\n\n"
            + "MENU. Menu has six groups: Puzzles, Construction, Fill & repair, Review & submission, Import & export, and Settings & help.\n\n"
            + "SETTINGS. Settings has real controls, grouped by subject, with the setting for all puzzles separate from this puzzle's own choice. Advanced fill is the default in 1.0; a Standard choice you saved earlier is kept, and Standard is always one tap away. Search intensity (Quick, Balanced, Best quality) and your personal requirements (pangram and repeated words, each Off, Prefer or Require) are separate controls. Legacy / fast restores the 0.4.1 behavior.\n\n"
            + "IMPROVE. Fill & repair also offers Improve fill (look for a better complete fill while keeping your letters), Improve around this square (only the nearby answers) and Alternative fills (compare other checked fills before choosing). The current fill stays until you accept another, and the best fill found so far never gets worse.\n\n"
            + "LAYOUTS. Puzzles > Layout gallery lists about 300 original layouts. Filters and sort narrow them by size, publisher, themed or themeless, target day, word and block counts, long-answer room and favorites. Publisher limits come from the same rules the submission desk uses; counts that need an editor's exception are hidden unless you include them.\n\n"
            + "THEMES. Construction > Theme workshop / word placement places your theme answers in preset layouts, in the current grid, or in new layouts built around them (both sizes, revealer in the middle or bottom right, Across or either direction, [STAR] for a rebus square). New layouts are tested with the real fill engine; only checked fills are offered, provisional ones say which requirement they miss, and a new layout opens as a new puzzle only when you choose it.\n\n"
            + "REVIEW. Review & submission has Puzzle quality (requirements, fill advisories, clue checks and publisher rules, each labeled as a fact, requirement or heuristic), Submission preview (solver and editor views) and Test solve. Test solve uses a separate copy: your letters, clues and history are never changed, and its progress is kept apart.\n\n"
            + "CLUES. Clues opens one answer at a time or All clues, a compact list where every clue can be edited in place, filtered and searched. Both views edit the same saved clues.\n\n"
            + "VOCABULARY. Optional tracking (Settings) counts how many of your saved puzzles use each automatically filled answer, so overused fill can be discouraged gently. It stays on this device, can be cleared at any time, and any puzzle can be left out.\n\n"
            + "Word ratings apply to automatic fill in every puzzle. Preferred answers are tried first, Discouraged answers are used only when the grid needs them, and Excluded answers are never filled automatically. Anything you type yourself is kept and never flagged.\n\n"
            + "Use ■ / □ to change blocks. Rotational symmetry starts on. Zoom magnifies the grid around your selection; drag to move and pinch to adjust. Both 15 × 15 and 21 × 21 puzzles are available from Puzzles.\n\n"
            + "Changes save automatically. Puzzle history lets you preview, pin and restore checkpoints. Undo and redo preserve your edits during this session. Project export preserves fixed letters and preferences. IPUZ can export the answer grid. Clues opens a separate autosaving workshop. If an answer changes, its old clue is kept for review. Publisher checks guide PUZ, text, and PDF exports.\n\n"
            + "A search that has not found a completion is reported honestly. The app never quietly switches to weaker vocabulary. Search longer gives a difficult grid more time.\n\n"
            + "This is the " + versionName() + " construction app. Phone performance must be tested on your device.\n\n"
            + "Filling works offline. Clue-history requests and optional managed AI use the internet only when requested. AI generates theme proposals; the exact solver checks their placement and fill. Credits and licenses are in About / credits.";
        ScrollView scroll = new ScrollView(this); TextView body = text(text, 14, INK); body.setPadding(dp(20),dp(8),dp(20),dp(12)); scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("How to use Crossword Studio").setView(scroll).setPositiveButton("Done", null).show();
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception error) { return "installed"; }
    }

    /** Every attribution the bundled code, data and runtime require, plus the full notices. */
    private void credits() {
        String text = "CROSSWORD STUDIO " + versionName() + "\nApplication code and modifications: GNU Affero General Public License 3.0. The source package includes the complete source and build instructions.\n\n"
            + "FILL ENGINE\nExact constraint search for complete fills, with Crosshare bitmap lookup and background optimization. Crosshare code copyright its contributors, GNU AGPL 3.0.\n\n"
            + "WORDLIST\nSpread the Word(list) by Brooke Husic and Enrique Henestroza Anguiano, used under CC BY-NC-SA 4.0, July 2026 snapshot. Its authors do not endorse Crossword Studio. The original long-phrase supplement and starter exclusions are dedicated to CC0 1.0.\n\n"
            + "FAMILIAR FILL\nA token model derived from wordfreq 3.1.1 by Robyn Speer, CC BY-SA 4.0, with original exceptions dedicated to CC0 1.0. wordfreq credits SUBTLEX word-frequency data by Marc Brysbaert and colleagues, Google Books Ngrams, the University of Leeds Internet Corpus, Wikipedia, ParaCrawl and OPUS OpenSubtitles 2018 (opensubtitles.org). The wordfreq software is Apache 2.0.\n\n"
            + "ADVANCED FILL\nWord-quality frequencies derived from wordfreq 3.1.1 by Robyn Speer, CC BY-SA 4.0, with the same source credits. Phrase word breaks from WordNet 3.0: WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved. Used under the WordNet 3.0 license, which disclaims all warranties. Score corrections restate selected Spread the Word(list) entries with a corrected score, CC BY-NC-SA 4.0; the selection itself is dedicated to CC0 1.0. These sources are combined only in memory on your device.\n\n"
            + "RUNTIME\nJavet, Apache 2.0. V8, copyright the V8 project authors, BSD 3-Clause.\n\n"
            + "Scores and frequencies are editorial aids, not guarantees of familiarity. Full Notices shows every bundled license and notice.";
        ScrollView scroll = new ScrollView(this); TextView body = text(text, 14, INK); body.setPadding(dp(20),dp(8),dp(20),dp(12)); scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("About / credits").setView(scroll).setNeutralButton("Full notices", (d,w) -> notices()).setPositiveButton("Done", null).show();
    }

    private void notices() {
        List<String> files = new ArrayList<>();
        try {
            for (String folder : new String[] { "licenses", "licenses/runtime" }) {
                String[] names = getAssets().list(folder);
                if (names != null) for (String name : names) if (name.contains(".")) files.add(folder + "/" + name);
            }
        } catch (Exception error) { showError("The bundled notices could not be listed."); return; }
        java.util.Collections.sort(files);
        String[] labels = new String[files.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = files.get(i).substring(files.get(i).lastIndexOf('/') + 1);
        new AlertDialog.Builder(this).setTitle("Bundled notices").setItems(labels, (d,w) -> {
            try (InputStream input = getAssets().open(files.get(w))) {
                ScrollView scroll = new ScrollView(this); TextView body = text(ProjectStore.read(input, 2000000), 12, INK); body.setTextIsSelectable(true); body.setPadding(dp(16),dp(8),dp(16),dp(12)); scroll.addView(body);
                new AlertDialog.Builder(this).setTitle(labels[w]).setView(scroll).setPositiveButton("Done", null).show();
            } catch (Exception error) { showError("That notice could not be opened."); }
        }).setNegativeButton("Close", null).show();
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (screen.equals("solve") && solveView != null) {
            if (code == KeyEvent.KEYCODE_DEL) return solveView.key(' ', true);
            char typed = Character.toUpperCase((char) event.getUnicodeChar());
            if (typed >= 'A' && typed <= 'Z' && !event.isCtrlPressed() && !event.isAltPressed()) return solveView.key(typed, false);
            return super.onKeyDown(code, event);
        }
        if (!screen.equals("grid")) return super.onKeyDown(code, event);
        if (code == KeyEvent.KEYCODE_DEL) { backspace(); return true; }
        if (code == KeyEvent.KEYCODE_TAB) { puzzle.nextEntry(event.isShiftPressed() ? -1 : 1); refreshSelection(); return true; }
        if (code == KeyEvent.KEYCODE_ENTER) { requestFill(30000); return true; }
        int unicode = event.getUnicodeChar(); char letter = Character.toUpperCase((char) unicode);
        if (letter >= 'A' && letter <= 'Z' && !event.isCtrlPressed() && !event.isAltPressed()) { enterLetter(letter); return true; }
        if (unicode == '.' || unicode == '#') { toggleBlock(); return true; }
        return super.onKeyDown(code,event);
    }

    @Override protected void onPause() { super.onPause(); if (solveView != null && screen.equals("solve")) solveView.saveNow(); background = true; saveNow(false); handler.removeCallbacks(historyTick); if (themeView != null) themeView.pauseSearch(); if (engine != null) engine.pause(); }
    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        // The authoring screens remeasure naturally. Keep their fields, dialogs,
        // in-flight exports and AI callbacks attached to the same live views.
        if (screen.equals("grid")) { buildUi(); requestFill(30000); }
    }
    @Override protected void onResume() { super.onResume(); if (background) { background = false; saveNow(false); requestFill(30000); } }
    @Override public void onBackPressed() {
        if (screen.equals("solve") && solveView != null) { solveView.saveNow(); solveView = null; }
        if (!screen.equals("grid")) showGrid(); else super.onBackPressed();
    }

    @Override protected void onDestroy() { destroyed = true; handler.removeCallbacksAndMessages(null); if (engine != null) engine.close(); super.onDestroy(); }

    private LinearLayout row() { LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); return row; }
    private TextView text(String s, int size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setTextSize(13); b.setTextColor(INK); b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(4),0,dp(4),0);
        b.setBackground(round(Color.rgb(235,240,235), 6)); b.setOnClickListener(v -> action.run()); return b;
    }
    private Button addButton(LinearLayout row, String label, Runnable action, float weight) {
        Button b = button(label,action); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-1,weight); lp.setMargins(dp(2),dp(3),dp(2),dp(3)); row.addView(b,lp); return b;
    }
    private GradientDrawable round(int color, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d; }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }
    private void showError(String message) { if (!isFinishing() && !destroyed) new AlertDialog.Builder(this).setTitle("Crossword Studio").setMessage(message).setPositiveButton("OK",null).show(); }
    private void showErrorLater(String message) { handler.post(() -> showError(message)); }
}
