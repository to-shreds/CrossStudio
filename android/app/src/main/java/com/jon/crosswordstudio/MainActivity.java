package com.jon.crosswordstudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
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
import android.util.AtomicFile;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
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
    /** Session Undo and Redo: whole-puzzle snapshots, so locks, letters and the shown fill travel together. */
    private final EditHistory edits = new EditHistory();
    /** What each engine answer does to the grid: the two background stages, New fill, Deep search, proposals. */
    private final FillFlow flow = new FillFlow();
    /** This puzzle's fill options for each kind of search. */
    private final FillFlow.Options fillOptions = kind -> kind == FillRequest.Kind.DEEP ? fill().deepOptions(this.puzzle, this.ratings) : fill().engineOptions(this.puzzle, this.ratings);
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
    private TextView heading, entryLabel, stateText, stateDetail, pangramText, pangramDetail, repeatsText, repeatsDetail;
    private LinearLayout stateTile, pangramTile, repeatsTile;
    private Button undoButton, redoButton, keepButton, deleteButton, directionButton, keyboardButton, repairButton;
    private PadlockButton padlock;
    /** What the Repair button shows: fill, searching, stuck, impossible, invalid or error. */
    private String repairState = "", pendingRepairState = "";
    private final Runnable applyPendingRepairState = () -> showRepairState(pendingRepairState);
    private LinearLayout keyboardPanel;
    private boolean keyboardVisible = true;
    /** True once the constructor has used Hide keys or Show keys in this session: the grid screen then stops deciding it. */
    private boolean keysChosen;
    /** The grid screen as it was last built: landscape or not, and the height of the keys in pixels. */
    private boolean landscape;
    private int keyboardHeight;
    /** The live reading of the grid on screen: the repeat marks and the Pangram and Repeats indicators. */
    private final LiveRepeats live = new LiveRepeats();
    /** The ticket of the last question of the live check that was scheduled for the engine. */
    private long liveAsked;
    /** The repeat marks the grid view was last given. */
    private Set<Integer> shownStrict, shownAdvisory;
    /** Status row: the text room of the Pangram and Repeats indicators in pixels, the narrow room Repeats can fall back to, and the lines of the state's second line. */
    private int pangramRoom, repeatsRoom, repeatsNarrow, detailLines = 1;
    /** The open Pangram or Repeats drill-down, its content, and the reading it was last drawn for. */
    private AlertDialog statusDialog;
    private Runnable statusContent;
    private String statusReading = "";
    private String screen = "grid";
    private ThemePlannerView themeView;
    private RequiredWordsScreen requiredView;
    private int themeTargetSize, themeScope;
    private JSONArray layouts = new JSONArray();
    private LayoutAudit layoutAudit = LayoutAudit.empty();
    private int exportTask;
    private JSONArray templates = new JSONArray();
    private boolean destroyed, background;
    private final Runnable historyTick = () -> {
        if (background || destroyed) return;
        try { scheduleHistory(); }
        catch (Exception error) { reportSaveError("Could not write a history checkpoint. " + error.getMessage()); }
    };
    private final Runnable saveLater = () -> saveNow(false);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        exportTask = state == null ? getTaskId() : state.getInt("pendingExportTask", getTaskId());
        getWindow().setStatusBarColor(INK); getWindow().setNavigationBarColor(PAPER);
        try {
            store = new ProjectStore(this);
            history = new PuzzleHistory(new java.io.File(getFilesDir(), "history"), System::currentTimeMillis);
            try (InputStream input = getAssets().open("templates.json")) {
                JSONObject data = new JSONObject(ProjectStore.read(input, 500000)); templates = data.getJSONArray("templates");
            }
            try (InputStream input = getAssets().open("layout-catalog.json")) { layouts = new JSONObject(ProjectStore.read(input, 2000000)).getJSONArray("templates"); }
            // The audit is optional evidence: without it the gallery falls back to the catalog's own starters.
            try (InputStream input = getAssets().open("layout-audit.json")) { layoutAudit = LayoutAudit.parse(ProjectStore.read(input, 2000000)); } catch (Exception missing) { layoutAudit = LayoutAudit.empty(); }
            puzzle = store.current();
            // A fresh install starts on the default vocabulary; every later puzzle inherits the current puzzle's.
            if (puzzle == null) { puzzle = createPuzzle(15, 0); puzzle.setProfile(Puzzle.DEFAULT_PROFILE); }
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
        requestFill();
    }

    private ButtonLayouts buttonLayouts() {
        return new ButtonLayouts(getSharedPreferences("studio", 0).getString("customButtons", "[]"));
    }
    private ButtonLayouts.Layout activeLayout() {
        String global = getSharedPreferences("studio", 0).getString("buttonLayout", ButtonLayouts.CLASSIC);
        return buttonLayouts().get(puzzle.buttonLayout.isEmpty() ? global : puzzle.buttonLayout);
    }
    private GridPage visiblePage;
    private void buildUi() {
        screen = "grid"; themeView = null;
        GridPage page = new GridPage(activeLayout(), false); visiblePage = page;
        grid = page.grid;
        stateTile = page.stateTile;
        pangramTile = page.pangramTile;
        repeatsTile = page.repeatsTile;
        keyboardPanel = page.keyboardPanel;
        heading = page.heading;
        entryLabel = page.entryLabel;
        stateText = page.stateText;
        stateDetail = page.stateDetail;
        pangramText = page.pangramText;
        pangramDetail = page.pangramDetail;
        repeatsText = page.repeatsText;
        repeatsDetail = page.repeatsDetail;
        undoButton = page.undoButton;
        redoButton = page.redoButton;
        keepButton = page.keepButton;
        deleteButton = page.deleteButton;
        directionButton = page.directionButton;
        keyboardButton = page.keyboardButton;
        repairButton = page.repairButton;
        padlock = page.padlock;
        pangramRoom = page.pangramRoom;
        repeatsRoom = page.repeatsRoom;
        repeatsNarrow = page.repeatsNarrow;
        detailLines = page.detailLines;
        keyboardHeight = page.keyboardHeight;
        landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        repairState = ""; shownStrict = shownAdvisory = null;
        setContentView(page.root); showStatus(); refreshSelection();
    }

    /** Live screen and read-only preview use the same native view tree at full screen dimensions. */
    private final class GridPage {
        final ButtonLayouts.Layout layout;
        LinearLayout root, stateTile, pangramTile, repeatsTile, keyboardPanel;
        TextView heading, entryLabel, stateText, stateDetail, pangramText, pangramDetail, repeatsText, repeatsDetail;
        Button undoButton, redoButton, keepButton, deleteButton, directionButton, keyboardButton, repairButton;
        PadlockButton padlock;
        GridView grid;
        int pangramRoom, repeatsRoom, repeatsNarrow, detailLines, keyboardHeight;
        GridPage(ButtonLayouts.Layout layout, boolean preview) {
            this.layout = layout;
            Configuration config = getResources().getConfiguration();
            final boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
            float fontScale = config.fontScale;
            // A short screen gets a one-line title and tighter rows, so the grid has the room.
            boolean compact = !wide && config.screenHeightDp > 0 && config.screenHeightDp < 700;

            final Appearance look = Appearance.of(MainActivity.this);
            root = new LinearLayout(MainActivity.this); root.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL); root.setBaselineAligned(false); root.setBackgroundColor(PAPER);
            root.setFitsSystemWindows(true);
            grid = new GridView(MainActivity.this, new GridView.Listener() {
                public void selected(int cell, boolean repeat) {
                    if (repeat && !puzzle.blocks[cell]) puzzle.across = !puzzle.across;
                    puzzle.selected = cell; refreshSelection();
                }
                public void longPressed(int cell) {
                    puzzle.selected = cell; refreshSelection();
                    if (!puzzle.blocks[cell]) answerActions();
                }
            });
            grid.setAppearance(look);
            // Landscape: the grid is a square of the full height, and every control stands beside it,
            // so the grid is as large as the screen allows and no key is pushed off the screen.
            LinearLayout panel = root;
            if (wide) {
                root.addView(new Square(MainActivity.this, grid, dp(300)), new LinearLayout.LayoutParams(-2, -1));
                panel = new LinearLayout(MainActivity.this); panel.setOrientation(LinearLayout.VERTICAL); root.addView(panel, new LinearLayout.LayoutParams(0, -1, 1));
            }

            heading = text("", 12, Color.rgb(191,213,208));
            heading.setSingleLine(true); heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
            Button menu = button("Menu", () -> showMenu());
            if (compact) {
                heading.setBackgroundColor(INK); heading.setGravity(Gravity.CENTER_VERTICAL); heading.setIncludeFontPadding(false); heading.setPadding(dp(12), 0, dp(12), 0);
                panel.addView(heading, new LinearLayout.LayoutParams(-1, Math.max(dp(20), heading.getLineHeight() + dp(4))));
            } else if (!wide) {
                LinearLayout header = row(); header.setPadding(dp(12), dp(3), dp(8), dp(3)); header.setBackgroundColor(INK);
                LinearLayout brand = new LinearLayout(MainActivity.this); brand.setOrientation(LinearLayout.VERTICAL);
                TextView name = text("Crossword Studio", 20, Color.WHITE); name.setTypeface(null, Typeface.BOLD);
                // 48 dp at the default font size; a larger font setting makes the header taller and cuts no line.
                brand.setGravity(Gravity.CENTER_VERTICAL); brand.setMinimumHeight(dp(48));
                brand.addView(name); brand.addView(heading); header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
                menu.setTextColor(Color.WHITE); menu.setBackgroundColor(Color.TRANSPARENT);
                header.addView(menu, new LinearLayout.LayoutParams(dp(64), dp(48))); panel.addView(header);
            }

            // One line of tools. It fills the width, and scrolls sideways when a small screen or a
            // large font leaves too little room, so no label is ever squeezed. Without a header the
            // Menu button is the last tool.
            LinearLayout toolbar = row(); toolbar.setPadding(dp(6), 0, dp(6), 0);
            actions(toolbar, layout.top);
            int toolHeight = dp(layout.expanded() ? 54 : wide || compact ? 40 : 44);
            if (wide || compact) {
                LinearLayout line = row();
                if (wide && config.screenWidthDp - config.screenHeightDp >= 480) {
                    heading.setTextColor(MUTED); heading.setPadding(dp(8), 0, dp(4), 0);
                    String title = puzzle.title + " · " + puzzle.size + " × " + puzzle.size;
                    int nameWidth = Math.min(dp(178), (int)Math.ceil(heading.getPaint().measureText(title)) + dp(12));
                    line.addView(heading, new LinearLayout.LayoutParams(nameWidth, -2));
                }
                line.addView(scrolling(toolbar), new LinearLayout.LayoutParams(0, -1, 1));
                menu.setSingleLine(true); line.addView(menu, new LinearLayout.LayoutParams(-2, -1));
                panel.addView(line, new LinearLayout.LayoutParams(-1, toolHeight));
            } else panel.addView(scrolling(toolbar), new LinearLayout.LayoutParams(-1, toolHeight));

            // One fixed-height row: the fill state, the Pangram and Repeats indicators and the Repair
            // button. Each is tappable on its own. The height follows the font size setting only, and
            // the three on the right have fixed widths measured for the widest value they can show,
            // so no status change ever moves the grid, the keys or a neighbor. What an indicator
            // cannot fit it leaves to its drill-down: it shows a count and never a cut-off word.
            detailLines = compact || wide || fontScale > 1.15f ? 1 : 2;
            LinearLayout statusRow = row(); statusRow.setPadding(dp(6), dp(2), dp(6), dp(3));
            stateTile = tile(statusRow, 1, () -> stateTapped()); stateText = tileLine(stateTile, 14, true); stateDetail = tileLine(stateTile, 11, false);
            stateDetail.setSingleLine(detailLines == 1); stateDetail.setMaxLines(detailLines);
            // The state takes the width the others leave; when that changes, its wording is fitted again.
            if (!preview) stateTile.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) handler.post(() -> { fitRow(); fitState(); }); });
            pangramTile = tile(statusRow, 0, () -> showPangram()); pangramText = tileLine(pangramTile, 14, true); pangramDetail = tileLine(pangramTile, 11, false);
            repeatsTile = tile(statusRow, 0, () -> showRepeats()); repeatsText = tileLine(repeatsTile, 14, true); repeatsDetail = tileLine(repeatsTile, 11, false);
            float count = 0, number = 0;
            for (CheckState state : CheckState.values()) { count = Math.max(count, pangramText.getPaint().measureText(state.symbol + " 26/26")); number = Math.max(number, repeatsText.getPaint().measureText(state.symbol + " 88")); }
            pangramRoom = (int) Math.ceil(Math.max(count, pangramDetail.getPaint().measureText("Pangram")));
            repeatsNarrow = (int) Math.ceil(Math.max(number, repeatsDetail.getPaint().measureText("Repeats")));
            repeatsRoom = (int) Math.ceil(Math.max(repeatsNarrow, repeatsDetail.getPaint().measureText("8 possible")));
            pangramTile.getLayoutParams().width = pangramRoom + dp(TILE_PAD * 2); repeatsTile.getLayoutParams().width = repeatsRoom + dp(TILE_PAD * 2);
            repairButton = button("Repair", () -> { if (deepRunning()) stopSearch(); else repairWorkshop(); }); repairButton.setTextSize(13); repairButton.setSingleLine(true);
            android.graphics.Paint bold = new android.graphics.Paint(repairButton.getPaint()); bold.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams repairLp = new LinearLayout.LayoutParams((int) Math.ceil(bold.measureText("Repair ●")) + dp(14), -1); repairLp.setMargins(dp(4), dp(1), 0, dp(1));
            statusRow.addView(repairButton, repairLp);
            // The value lines have one height, that of the tallest state symbol: a symbol drawn from
            // another font (the check mark) must not make its line taller and squeeze the caption.
            int valueHeight = stateText.getLineHeight();
            for (String symbol : new String[] { "✓", "!", "●", "…", "?", "~", "○", "·", "×" }) { stateText.setText(symbol + " 0"); stateText.measure(0, 0); valueHeight = Math.max(valueHeight, stateText.getMeasuredHeight()); }
            stateText.setText("");
            for (TextView value : new TextView[] { stateText, pangramText, repeatsText }) { value.setHeight(valueHeight); value.setGravity(Gravity.CENTER_VERTICAL); }
            panel.addView(statusRow, new LinearLayout.LayoutParams(-1, Math.max(dp(44), valueHeight + detailLines * stateDetail.getLineHeight() + dp(9))));


            if (!wide) panel.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
            if (!preview) grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) handler.post(() -> fitKeys()); });

            LinearLayout entryRow = row(); entryRow.setPadding(dp(12), 0, dp(8), 0);
            int entryHeight = dp(wide || compact ? 34 : 40);
            entryLabel = text("", 14, INK); entryLabel.setTypeface(null, Typeface.BOLD); entryLabel.setSingleLine(true);
            entryRow.addView(entryLabel, new LinearLayout.LayoutParams(0, entryHeight, 1)); entryLabel.setGravity(Gravity.CENTER_VERTICAL);
            directionButton = button("Across ⇄", () -> { puzzle.across = !puzzle.across; refreshSelection(); }); directionButton.setSingleLine(true);
            entryRow.addView(directionButton, new LinearLayout.LayoutParams(-2, entryHeight)); directionButton.setMinWidth(dp(96)); directionButton.setMinimumWidth(dp(96));
            panel.addView(entryRow);

            // The answer's own actions: they all act on the selected Across or Down answer.
            LinearLayout actions = row(); actions.setPadding(dp(7), 0, dp(7), dp(3));
            actions(actions, layout.bottom);
            if (!layout.bottom.isEmpty()) panel.addView(scrolling(actions), new LinearLayout.LayoutParams(-1, dp(layout.expanded() ? 54 : wide || compact ? 38 : 43)));

            // The keys. In portrait they have the height set in Appearance (at most 36 dp on a short
            // screen) and the grid has the rest. In landscape they share the height that is left
            // beside the grid, up to their set height, so all four rows are always on the screen.
            int keyDp = compact ? Math.min(look.keyHeightDp, 36) : look.keyHeightDp, gap = dp(look.keyGapDp), side = dp(look.keySideGapDp());
            Capped keyboard = new Capped(MainActivity.this); keyboardPanel = keyboard; keyboard.setOrientation(LinearLayout.VERTICAL); keyboard.setPadding(dp(3), dp(3), dp(3), dp(4)); keyboard.setBackgroundColor(Color.rgb(222,228,225));
            for (String letters : new String[] { "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM" }) {
                LinearLayout keys = row();
                if (letters.length() < 10) { View space = new View(MainActivity.this); keys.addView(space, new LinearLayout.LayoutParams(0, 1, (10 - letters.length()) / 2f)); }
                for (int i = 0; i < letters.length(); i++) {
                    final char letter = letters.charAt(i); Button key = button(Character.toString(letter), () -> enterLetter(letter));
                    key.setTextSize(look.keyTextSp); key.setTypeface(null, Typeface.BOLD); key.setPadding(0,0,0,0); key.setBackground(round(Color.WHITE, 5));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, wide ? -1 : dp(keyDp), 1); lp.setMargins(side, gap, side, gap); keys.addView(key, lp);
                }
                if (letters.length() < 10) { View space = new View(MainActivity.this); keys.addView(space, new LinearLayout.LayoutParams(0, 1, (10 - letters.length()) / 2f)); }
                keyboard.addView(keys, wide ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout commands = row();
            addButton(commands, "‹ Entry", () -> { puzzle.nextEntry(-1); refreshSelection(); }, 1);
            addButton(commands, "■ / □", () -> toggleBlock(), 1).setContentDescription("Toggle black square with symmetry");
            // A tap deletes one letter. A long press deletes the whole selected answer once; returning
            // true consumes the press, so releasing the key does not also delete a letter.
            Button erase = addButton(commands, "⌫", () -> backspace(), 1);
            erase.setContentDescription("Delete letter. Long press deletes the word.");
            erase.setOnLongClickListener(v -> { deleteWord(); return true; });
            addButton(commands, "Entry ›", () -> { puzzle.nextEntry(1); refreshSelection(); }, 1);
            keyboard.addView(commands, wide ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, dp(keyDp + 2)));
            keyboardHeight = dp(7) + 3 * (dp(keyDp) + 2 * gap) + dp(keyDp + 2);
            if (wide) { keyboard.maxHeight = keyboardHeight; panel.addView(keyboard, new LinearLayout.LayoutParams(-1, 0, 1)); } else panel.addView(keyboard);
            boolean keys = keysChosen ? keyboardVisible : wide || keyboardVisible;
            keyboard.setVisibility(keys ? View.VISIBLE : View.GONE);
            if (keyboardButton != null) keysLabel(keyboardButton, keys, layout);
            grid.bind(puzzle);
        }

        private void actions(LinearLayout line, List<ButtonLayouts.Action> actions) {
            for (ButtonLayouts.Action action : actions) {
                if (action == ButtonLayouts.Action.LOCK) {
                    padlock = new PadlockButton(MainActivity.this);
                    padlock.setBackground(round(Color.rgb(235,240,235), 6));
                    padlock.setOnClickListener(v -> runGridAction(action));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(46), -1); lp.setMargins(dp(2), dp(3), dp(2), dp(3));
                    line.addView(padlock, lp); continue;
                }
                String label = layout.compact() ? action.icon : action == ButtonLayouts.Action.KEYS ? "Hide keys" : action.label;
                float weight = action == ButtonLayouts.Action.KEEP ? 1.3f : action == ButtonLayouts.Action.DELETE ? 1.4f : 1f;
                Button b = addTool(line, label, () -> runGridAction(action), weight);
                b.setContentDescription(action.label); b.setTag(action);
                if (layout.expanded()) b.setTextSize(16);
                switch (action) {
                    case UNDO: undoButton = b; break;
                    case REDO: redoButton = b; break;
                    case KEEP: keepButton = b; break;
                    case DELETE: deleteButton = b; break;
                    case KEYS: keyboardButton = b; if (!layout.expanded()) b.setTextSize(12); break;
                    default: break;
                }
            }
        }

        private void syncPreview(GridPage livePage) {
            TextView[] from = {livePage.heading,livePage.entryLabel,livePage.directionButton,livePage.stateText,livePage.stateDetail,
                    livePage.pangramText,livePage.pangramDetail,livePage.repeatsText,livePage.repeatsDetail,livePage.repairButton};
            TextView[] to = {heading,entryLabel,directionButton,stateText,stateDetail,pangramText,pangramDetail,repeatsText,repeatsDetail,repairButton};
            for (int i = 0; i < from.length; i++) { to[i].setText(from[i].getText()); to[i].setTextColor(from[i].getCurrentTextColor()); }
            if (livePage.repairButton.getBackground().getConstantState() != null)
                repairButton.setBackground(livePage.repairButton.getBackground().getConstantState().newDrawable());
            grid.showTrouble(new HashSet<>(flow.trouble())); grid.showRepeats(live.strictCells(), live.advisoryCells());
            setActionStates(keepButton, deleteButton, undoButton, redoButton, padlock);
        }
    }

    android.graphics.Bitmap layoutPreview(ButtonLayouts.Layout layout) {
        GridPage sample = new GridPage(layout, true);
        sample.syncPreview(visiblePage); sample.grid.viewportFrom(visiblePage.grid);
        int w = visiblePage.root.getWidth(), h = visiblePage.root.getHeight();
        if (w <= 0 || h <= 0) {
            View surface = findViewById(android.R.id.content);
            w = Math.max(1, surface.getWidth()); h = Math.max(1, surface.getHeight());
        }
        int ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), hs = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY);
        sample.root.measure(ws, hs); sample.root.layout(0, 0, w, h);
        if (!keysChosen && !landscape && keyboardVisible) {
            float cell = (Math.min(sample.grid.getWidth(),sample.grid.getHeight())-16f)/puzzle.size/getResources().getDisplayMetrics().density;
            if (cell < 12.5f) { sample.keyboardPanel.setVisibility(View.GONE); if (sample.keyboardButton != null) keysLabel(sample.keyboardButton, false, layout); }
        }
        tightenPreviewRows(sample.root);
        sample.root.measure(ws, hs); sample.root.layout(0, 0, w, h);
        float scale = Math.min(1f, 640f / Math.max(w,h));
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(Math.max(1, Math.round(w*scale)), Math.max(1, Math.round(h*scale)), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap); canvas.scale(scale,scale); sample.root.draw(canvas);
        return bitmap;
    }
    private void tightenPreviewRows(View v) {
        if (v instanceof HorizontalScrollView) {
            LinearLayout row = (LinearLayout) ((HorizontalScrollView)v).getChildAt(0);
            if (row.getWidth() > v.getWidth()) tighten(row);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup)v; for (int i=0; i<g.getChildCount(); i++) tightenPreviewRows(g.getChildAt(i));
        }
    }

    private void runGridAction(ButtonLayouts.Action action) {
        switch (action) {
            case MISSING: fillMissing(); break;
            case NEW: newFill(); break;
            case UNDO: restoreHistory(false); break;
            case REDO: restoreHistory(true); break;
            case ZOOM: grid.toggleZoom(); break;
            case KEYS: toggleKeyboard(); break;
            case WORDS: showCandidates(); break;
            case CLUES: showClues(); break;
            case KEEP: keepWord(); break;
            case DELETE: deleteWord(); break;
            case LOCK: toggleLock(); break;
            case REPAIR: if (deepRunning()) stopSearch(); else repairWorkshop(); break;
            case IMPROVE: improveFill(null, "the whole grid"); break;
            case AROUND: improveAround(); break;
            case PREV: case NEXT: puzzle.nextEntry(action == ButtonLayouts.Action.PREV ? -1 : 1); refreshSelection(); break;
            case INDIVIDUAL: showClueWorkshop(); break;
            case ALL: showAllClues(); break;
            case REFERENCE:
                Puzzle.Entry e = puzzle.selectedEntry();
                if (e == null || !puzzle.displayedWord(e).matches("[A-Z]+")) { toast("Select a complete answer."); break; }
                Puzzle.Clue c = puzzle.clue(e); ReferenceTools.show(this, puzzle.displayedWord(e), c == null ? "" : c.text); break;
            case LAYOUT: chooseButtonLayout(); break;
        }
    }
    private void chooseButtonLayout() {
        new ButtonLayoutPicker(this, buttonLayouts(), puzzle, () -> {
            if (screen.equals("grid")) {
                GridView previous = grid; buildUi(); grid.viewportFrom(previous);
            }
            metadataChanged();
        }).show();
    }
    private void gridControls() {
        ButtonLayouts.Action[] actions = ButtonLayouts.Action.values();
        String[] labels = new String[actions.length];
        for (int i=0; i<actions.length; i++) labels[i] = actions[i].label;
        new AlertDialog.Builder(this).setTitle("Grid controls").setItems(labels,(d,i) -> runGridAction(actions[i])).setNegativeButton("Close",null).show();
    }

    /** Landscape: holds the grid as a square of the full height and leaves at least rest pixels beside it. */
    private static final class Square extends FrameLayout {
        private final int rest;
        Square(Context context, View child, int rest) { super(context); this.rest = rest; addView(child, new FrameLayout.LayoutParams(-1, -1)); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
            int edge = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? width : Math.max(0, Math.min(height, width - rest));
            super.onMeasure(MeasureSpec.makeMeasureSpec(edge, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? edge : height, MeasureSpec.EXACTLY));
        }
    }

    /** The keys: a column that never grows past maxHeight, however much room it is offered. */
    private static final class Capped extends LinearLayout {
        int maxHeight = Integer.MAX_VALUE;
        Capped(Context context) { super(context); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(heightSpec) > maxHeight) heightSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.EXACTLY);
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /**
     * A line of buttons that fills the width. When the buttons need more than there is they first
     * give up the room beside their labels, and only then does the line scroll sideways.
     */
    private HorizontalScrollView scrolling(final LinearLayout line) {
        final HorizontalScrollView scroll = new HorizontalScrollView(this); scroll.setFillViewport(true); scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(line, new FrameLayout.LayoutParams(-2, -1));
        line.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (line.getTag() != null || scroll.getWidth() == 0 || r - l <= scroll.getWidth()) return;
            line.setTag("tight"); handler.post(() -> tighten(line));
        });
        return scroll;
    }

    /** Takes the side room out of a line of buttons. A line made tight stays tight, so it never flips back and forth. */
    private void tighten(LinearLayout line) {
        line.setPadding(dp(3), line.getPaddingTop(), dp(3), line.getPaddingBottom());
        for (int i = 0; i < line.getChildCount(); i++) {
            View child = line.getChildAt(i);
            if (child instanceof Button) child.setPadding(dp(1), 0, dp(1), 0);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams(); lp.leftMargin = dp(1); lp.rightMargin = dp(1); child.setLayoutParams(lp);
        }
    }

    /** A button of such a line: as wide as its label at least, on one line, with its share of any room left over. */
    private Button addTool(LinearLayout line, String label, Runnable action, float weight) {
        Button b = button(label, action); b.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1, weight); lp.setMargins(dp(2), dp(3), dp(2), dp(3)); line.addView(b, lp); return b;
    }

    private static final int TILE_PAD = 6;

    /** One indicator of the status row: a value over a caption, tappable as a whole. Weight 0 is a fixed width, set by the caller. */
    private LinearLayout tile(LinearLayout parent, float weight, Runnable tap) {
        LinearLayout tile = new LinearLayout(this); tile.setOrientation(LinearLayout.VERTICAL); tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(TILE_PAD), 0, dp(TILE_PAD), 0); tile.setBackground(round(Color.rgb(235,240,235), 6));
        tile.setClickable(true); tile.setFocusable(true); tile.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams lp = weight > 0 ? new LinearLayout.LayoutParams(0, -1, weight) : new LinearLayout.LayoutParams(-2, -1);
        lp.setMargins(dp(2), dp(1), dp(2), dp(1)); parent.addView(tile, lp);
        return tile;
    }

    private TextView tileLine(LinearLayout tile, int size, boolean bold) {
        TextView line = text("", size, MUTED); if (bold) line.setTypeface(null, Typeface.BOLD);
        line.setSingleLine(true); line.setIncludeFontPadding(false); tile.addView(line); return line;
    }

    /** Hide keys and Show keys. The choice stands for the session. */
    private void toggleKeyboard() {
        keysChosen = true;
        keyboardVisible = keyboardPanel.getVisibility() != View.VISIBLE;
        showKeys(keyboardVisible);
    }

    private void showKeys(boolean on) {
        keyboardPanel.setVisibility(on ? View.VISIBLE : View.GONE);
        if (keyboardButton != null) keysLabel(keyboardButton, on, visiblePage.layout);
    }
    private void keysLabel(Button button, boolean on, ButtonLayouts.Layout layout) {
        button.setText(layout.compact() ? ButtonLayouts.Action.KEYS.icon : on ? "Hide keys" : "Show keys");
        button.setContentDescription("Show or hide typing keys to give the grid more room");
    }

    /**
     * A grid too small to read gets the room of the keys. In portrait, when the squares of the
     * whole grid would be under 12.5 dp with the keys on screen (a 21 x 21 grid on a small phone),
     * the keys start hidden and Show keys brings them; a grid that has the room gets them back.
     * Only until the constructor uses Hide keys or Show keys: that choice then stands.
     */
    private void fitKeys() {
        if (grid == null || keyboardPanel == null || landscape || keysChosen || !keyboardVisible || !screen.equals("grid") || grid.getWidth() == 0) return;
        boolean shown = keyboardPanel.getVisibility() == View.VISIBLE;
        float square = (Math.min(grid.getWidth(), grid.getHeight() - (shown ? 0 : keyboardHeight)) - 16f) / puzzle.size / getResources().getDisplayMetrics().density;
        if (square >= 12.5f != shown) showKeys(!shown);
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
        if (" ".equals(puzzle.displayedToken(puzzle.selected))) {
            puzzle.moveWithinEntry(-1);
            if (" ".equals(puzzle.displayedToken(puzzle.selected))) { refreshSelection(); return; }
        }
        final int cell = puzzle.selected; final List<Puzzle.Entry> locks = puzzle.locksAgainst(cell, " ");
        unlockThen(locks, () -> { remember(); release(locks); puzzle.eraseToken(cell); changed(); });
    }

    private void toggleBlock() {
        final int cell = puzzle.selected; final boolean block = !puzzle.blocks[cell];
        final List<Puzzle.Entry> locks = puzzle.locksBrokenByBlock(cell, block);
        unlockThen(locks, () -> { remember(); release(locks); puzzle.setBlock(cell, block); changed(); });
    }

    /** Keep word: the shown letters become entered letters. It never locks and never rates. */
    private void keepWord() {
        if (puzzle.keepAndAdvance(edits)) refreshed();
    }

    /**
     * Delete word (the entry row, a long press on the delete key, the menu): one operation and one
     * Undo step. It clears the answer's squares that no lock holds and declines the removed word
     * for this session, so the next search does not put it straight back. A locked answer asks
     * for an unlock first.
     */
    private void deleteWord() {
        final Puzzle.Entry entry = puzzle.selectedEntry(); if (entry == null) return;
        final List<Puzzle.Entry> locks = new ArrayList<>(); if (puzzle.locked(entry)) locks.add(entry);
        if (locks.isEmpty() && puzzle.deletable(entry) == 0) return;
        unlockThen(locks, () -> {
            boolean entered = false; for (int i : entry.cells) if (puzzle.manual[i] != ' ') entered = true;
            // A checkpoint first when letters the constructor entered are about to go.
            if (entered && !beforeChange("Before deleting " + entry.label())) return;
            remember(); release(locks);
            if (puzzle.deleteWord(entry) == 0) { refreshed(); return; }
            changed();
        });
    }

    /** The padlock: locks or unlocks the selected Across or Down answer. Only a complete answer can be locked. */
    private void toggleLock() {
        Puzzle.Entry entry = puzzle.selectedEntry();
        if (entry == null) return;
        if (!puzzle.locked(entry) && !puzzle.lockable(entry)) return;
        remember();
        if (puzzle.locked(entry)) puzzle.unlock(entry); else puzzle.lock(entry);
        refreshed();
    }

    private void remember() { edits.remember(puzzle); }

    private void restoreHistory(boolean forward) {
        boolean cluesOnly=edits.cluesOnly(forward);
        Puzzle previous = edits.restore(puzzle, forward);
        if (previous == null) return;
        if (cluesOnly) { metadataChanged(); refreshSelection(); return; }
        // The snapshot's own fill comes back with its letters and locks; the next request checks it again.
        previous.legacyBans.clear(); puzzle = previous; refreshed();
    }

    /** Letters, blocks or search settings changed: the fill on screen is hidden until a search confirms one. */
    private void changed() {
        puzzle.suggestion = null; // Keep the warm hint private until the new revision is validated.
        puzzle.reviveEntered();
        refreshed();
    }

    /**
     * The puzzle changed in a way that leaves the shown letters as they are (Keep, lock, unlock,
     * Undo, a fill the constructor applied): the fill stays on screen and is checked again. Any
     * proposal was found for the grid as it was, so it is dropped.
     */
    private void refreshed() {
        puzzle.modified = System.currentTimeMillis();
        flow.edited();
        handler.removeCallbacks(saveLater); handler.postDelayed(saveLater, 220);
        requestFill();
    }

    /**
     * Background fill for the puzzle as it is now (see FillFlow). The request asks the engine to
     * keep a complete fill that is already on screen; a state that was searched to the end, or
     * that the constructor chose, is only checked again and not searched again.
     */
    private void requestFill() {
        if (engine == null || destroyed || background || !screen.equals("grid")) return;
        String structural = puzzle.structuralIssue();
        if (structural != null) {
            engine.pause(); puzzle.suggestion = null; flow.invalid(structural);
            showStatus(); refreshSelection(); return;
        }
        try { refreshOverused(); } catch (Exception error) { puzzle.overused.clear(); }
        try { send(flow.background(puzzle, fillOptions)); }
        catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); }
        showStatus(); refreshSelection();
    }

    /** Sends a fill request of the flow. It replaces any search still running. */
    private void send(JSONObject command) throws Exception { revision = engine.submit(command, FillRequest.limitMs(command)); }

    /** New fill: every unlocked letter may change. Nothing on screen changes until a checked fill arrives. */
    private void fillMissing() {
        if (puzzle.complete()) { toast("No missing squares."); return; }
        explicitSearch(FillRequest.Kind.FILL_MISSING);
    }

    private void newFill() { explicitSearch(FillRequest.Kind.NEW_FILL); }

    /** Deep search: several minutes with only the locks held, showing the best fill so far, until it ends or is stopped. */
    private void deepSearch() { explicitSearch(FillRequest.Kind.DEEP); }

    private void explicitSearch(FillRequest.Kind kind) {
        if (engine == null || destroyed || background || !screen.equals("grid")) return;
        if (puzzle.structuralIssue() != null) { requestFill(); return; }
        try { refreshOverused(); } catch (Exception error) { puzzle.overused.clear(); }
        try { send(flow.explicit(puzzle, fillOptions, kind)); }
        catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); }
        showStatus(); refreshSelection();
    }

    private boolean deepRunning() { return flow.busy() && flow.kind() == FillRequest.Kind.DEEP; }

    /** Stop for a Deep search: the best fill it applied stays, with its one Undo step. */
    private void stopSearch() {
        if (engine == null) return;
        engine.pause(); flow.stop(puzzle);
        if (flow.applied()) flow.choose();
        requestFill();
    }

    private void receive(long rev, JSONObject result) {
        if (destroyed || background || rev != revision || !(screen.equals("grid") || displaySettings() && searchInputs().equals(settingsInputs))) return;
        boolean explicit = flow.kind() == FillRequest.Kind.FILL_MISSING || flow.kind() == FillRequest.Kind.NEW_FILL || flow.kind() == FillRequest.Kind.DEEP;
        FillFlow.Next next;
        try { next = flow.receive(puzzle, result, edits); }
        catch (Exception error) { android.util.Log.w("CrosswordStudio", "A fill answer was not applied", error); return; }
        if (flow.changed()) {
            if (explicit) puzzle.modified = System.currentTimeMillis();
            handler.removeCallbacks(saveLater); handler.postDelayed(saveLater, 350);
        }
        try { JSONObject following = flow.follow(puzzle, fillOptions, next); if (following != null) send(following); }
        catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); }
        showStatus(); refreshSelection();
        if (flow.kind() == FillRequest.Kind.ALTERNATIVES) alternativesProgress(next == FillFlow.Next.DONE);
    }

    private static final int RED = Color.rgb(164,65,47), AMBER = Color.rgb(145,91,22), MUTED = Color.rgb(84,101,105);

    /** Draws the status row from the fill flow: state, proposal or message, Pangram, Repeats, Repair. */
    private void showStatus() {
        if (stateText == null || grid == null) return;
        grid.showTrouble(new HashSet<>(flow.trouble()));
        FillFlow.Mode mode = flow.mode();
        boolean explicit = flow.busy() && (flow.kind() == FillRequest.Kind.FILL_MISSING || flow.kind() == FillRequest.Kind.NEW_FILL || flow.kind() == FillRequest.Kind.DEEP);
        stateText.setTextColor(explicit || mode == FillFlow.Mode.FILL || mode == FillFlow.Mode.SEARCHING ? TEAL : mode == FillFlow.Mode.IMPOSSIBLE || mode == FillFlow.Mode.ERROR ? RED : AMBER);
        boolean offer = flow.proposal() != null; String message = flow.message();
        stateDetail.setTextColor(offer ? TEAL : MUTED); stateDetail.setTypeface(null, offer ? Typeface.BOLD : Typeface.NORMAL);
        fitState();
        stateTile.setContentDescription(flow.description() + (message.isEmpty() ? "" : " " + message));

        // Pangram, Repeats and the repeat marks on the grid are one reading of the letters on
        // screen, made by LiveRepeats with PolicyReport: the states, symbols and words Puzzle
        // Quality shows. Reading is local and cheap. The engine is asked only when the complete
        // answers or the allowances changed, after a short wait, and never from a paint.
        FillReport shown = puzzle.suggestion == null ? null : flow.shown();
        LiveRepeats.Ask ask = live.update(puzzle, fill().resolve(puzzle), shown == null ? null : shown.policy);
        mark(pangramText, live.pangramValue(), tone(live.pangramState()));
        pangramDetail.setText(fitting(pangramDetail, pangramRoom, live.pangramCaptions()));
        pangramTile.setContentDescription(live.pangramSpoken());
        mark(repeatsText, live.repeatValue(), tone(live.repeatState()));
        repeatsDetail.setText(fitting(repeatsDetail, repeatsRoom, live.repeatCaptions())); repeatsDetail.setTextColor(live.repeatCaptionOpen() ? AMBER : MUTED);
        repeatsTile.setContentDescription(live.repeatSpoken());
        if (!live.strictCells().equals(shownStrict) || !live.advisoryCells().equals(shownAdvisory)) {
            // Every square of every answer of every repeat: clear ones and possible ones are drawn differently.
            shownStrict = live.strictCells(); shownAdvisory = live.advisoryCells(); grid.showRepeats(shownStrict, shownAdvisory);
        }
        if (ask != null && ask.ticket != liveAsked) { final long ticket = liveAsked = ask.ticket; handler.postDelayed(() -> askLive(ticket), ask.delayMs); }
        // An open drill-down follows the reading: an answer of the engine, an allowance, a dismissal, a lock.
        String reading = live.pangramSpoken() + "|" + live.repeatSpoken() + "|" + shownStrict + shownAdvisory + "|" + puzzle.allowedRepeats + puzzle.dismissed + puzzle.lockTokens.keySet() + live.checking();
        if (!reading.equals(statusReading)) { statusReading = reading; if (statusDialog != null && statusDialog.isShowing() && statusContent != null) statusContent.run(); }

        if (deepRunning()) showRepairState("stop");
        else if (mode == FillFlow.Mode.SEARCHING) setRepairStateSoon("searching");
        else showRepairState(mode == FillFlow.Mode.STUCK ? "stuck" : mode == FillFlow.Mode.IMPOSSIBLE ? "impossible" : mode == FillFlow.Mode.INVALID ? "invalid" : mode == FillFlow.Mode.ERROR ? "error" : "fill");
        fitKeys();
    }

    /** Sends the live check's question, when it is still the question to ask. */
    private void askLive(long ticket) {
        if (destroyed) return;
        JSONObject command = live.due(ticket);
        if (command == null) return;
        if (engine == null) { liveAnswer(ticket, null); return; }
        engine.review(command, (rev, result) -> liveAnswer(ticket, result));
    }

    /** The engine's answer to it, null when the command could not run. An answer for a grid that has changed since is ignored. */
    private void liveAnswer(long ticket, JSONObject result) {
        if (!destroyed && live.answer(ticket, result) && screen.equals("grid")) showStatus();
    }

    private void mark(TextView view, String value, int color) { view.setText(value); view.setTextColor(color); }

    /** The color of a state. The symbol beside it carries the same meaning. */
    private static int tone(CheckState state) {
        switch (state.tone) { case RED: return RED; case AMBER: return AMBER; case GREEN: return TEAL; default: return MUTED; }
    }

    /** The first wording that fits the room in pixels, so a caption is shortened and never cut off. */
    private static String fitting(TextView view, int room, List<String> wordings) {
        for (String wording : wordings) if (view.getPaint().measureText(wording) <= room) return wording;
        return wordings.get(wordings.size() - 1);
    }

    /** The state and its second line in the longest wording that fits the tile as it is laid out now. */
    private void fitState() {
        if (stateText == null) return;
        String label = fit(stateText, 1, flow.label(2), flow.label(1), flow.label(0));
        if (!label.contentEquals(stateText.getText())) stateText.setText(label);
        FillProposal offer = flow.proposal(); String message = flow.message(), detail;
        if (offer != null) detail = fit(stateDetail, 1, offer.indicator(2) + " ›", offer.indicator(1) + " ›", offer.indicator(0) + " ›", "›");
        else if (deepRunning()) detail = "of " + FillFlow.clock(flow.budgetMs());
        // A message too long for the tile is one tap away, in full.
        else if (!message.isEmpty()) detail = fit(stateDetail, detailLines, message, "Details ›", "›");
        else {
            FillSettings.Resolved r = fill().resolve(puzzle); String profile = Puzzle.profileName(puzzle.profile());
            detail = fit(stateDetail, detailLines, profile + " · " + (r.legacy() ? "Legacy / fast" : FillSettings.intensityLabel(r.intensity)), profile, "");
        }
        if (!detail.contentEquals(stateDetail.getText())) stateDetail.setText(detail);
    }

    /** The first wording that fits the view's width in so many lines, so an indicator is shortened and never cut off. */
    private String fit(TextView view, int lines, String... wordings) {
        int room = view.getWidth() - view.getPaddingLeft() - view.getPaddingRight();
        if (room <= 0) return wordings[0];
        for (String wording : wordings) {
            if (view.getPaint().measureText(wording) <= room) return wording;
            if (lines > 1 && android.text.StaticLayout.Builder.obtain(wording, 0, wording.length(), view.getPaint(), room).build().getLineCount() <= lines) return wording;
        }
        return wordings[wordings.length - 1];
    }

    /** When the state has no room for its short wording, the Repeats indicator gives up its wider captions. */
    private void fitRow() {
        if (stateTile == null || stateTile.getWidth() == 0 || repeatsRoom == repeatsNarrow) return;
        float need = 0;
        for (String label : new String[] { "✓ Fill…", "? No fill", "× No fill", "! Engine", "New…" }) need = Math.max(need, stateText.getPaint().measureText(label));
        if (stateTile.getWidth() >= need + dp(TILE_PAD * 2)) return;
        repeatsRoom = repeatsNarrow;
        ViewGroup.LayoutParams lp = repeatsTile.getLayoutParams(); lp.width = repeatsRoom + dp(TILE_PAD * 2); repeatsTile.setLayoutParams(lp);
        showStatus();
    }

    /** The state indicator opens the proposal when there is one, else the full message. */
    private void stateTapped() {
        FillProposal offer = flow.proposal();
        if (offer != null) { previewFill(offer.indicator(), offer, null); return; }
        String message = flow.message();
        if (message.isEmpty()) message = flow.description();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(flow.label()).setMessage(message).setPositiveButton("OK", null);
        FillFlow.Mode mode = flow.mode();
        if (mode == FillFlow.Mode.STUCK || mode == FillFlow.Mode.IMPOSSIBLE) dialog.setNeutralButton("Repair", (d, w) -> repairWorkshop());
        if (mode == FillFlow.Mode.STUCK || mode == FillFlow.Mode.UNMET) dialog.setNegativeButton("Deep search", (d, w) -> deepSearch());
        dialog.show();
    }

    /** What a drill-down of the status row shows. It is drawn again in place whenever the reading changes. */
    private interface StatusContent { void draw(LinearLayout body); }

    private void openStatus(String title, StatusContent content) {
        if (statusDialog != null && statusDialog.isShowing()) statusDialog.dismiss();
        final LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(20), dp(4), dp(20), dp(4));
        ScrollView scroll = new ScrollView(this); scroll.addView(body);
        statusContent = () -> { body.removeAllViews(); content.draw(body); };
        statusContent.run();
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("Close", null).create();
        dialog.setOnDismissListener(d -> { if (statusDialog == dialog) { statusDialog = null; statusContent = null; } });
        statusDialog = dialog; dialog.show();
    }

    private void closeStatus() { if (statusDialog != null) statusDialog.dismiss(); }

    /**
     * Pangram: the missing letters, the rare letters with the answers that hold them, and how
     * often every letter appears. The rows are Puzzle Quality's rows for the same letters.
     */
    private void showPangram() {
        openStatus("Pangram", body -> { drawRows(body, QualityOverview.PANGRAM); drawLetters(body); });
    }

    /**
     * Repeats: every repeated word with every answer that carries it, by number and direction; a
     * tap on an answer selects it on the grid. The rows and their actions (Improve around, Allow
     * in this puzzle, Dismiss, Stop allowing, Show again, Retry) are Puzzle Quality's own.
     */
    private void showRepeats() {
        openStatus("Repeats", body -> {
            drawRows(body, QualityOverview.REPEATS);
            if (live.repeatState() == CheckState.OFF) body.addView(statusButton("Settings", () -> { closeStatus(); showSettings(); }));
        });
    }

    /** One category of Puzzle Quality's model, computed from the live reading: the state line, then every row with its answers and actions. */
    private void drawRows(LinearLayout body, String category) {
        QualityOverview.Category c = QualityOverview.build(live.input(puzzle, fill().resolve(puzzle))).category(category);
        boolean repeats = QualityOverview.REPEATS.equals(category);
        CheckState state = repeats ? live.repeatState() : live.pangramState();
        String summary = repeats ? live.repeatSummary() : live.pangram().summary(state);
        TextView top = text(state.symbol + " " + summary, 15, tone(state));
        top.setTypeface(null, Typeface.BOLD); top.setContentDescription(repeats ? live.repeatSpoken() : live.pangramSpoken()); body.addView(top);
        List<QualityOverview.Item> rows = new ArrayList<>(c.items); rows.addAll(c.settled);
        for (QualityOverview.Item item : rows) {
            // A row that only says what the state line says is not written twice; its detail and actions stay.
            if (!(item.state == state && item.title.equals(summary))) {
                TextView title = text((item.state == null ? "" : item.state.symbol + " ") + item.title, item.state == null ? 13 : 15, item.state == null ? MUTED : item.state.tone == CheckState.Tone.RED ? RED : item.state.tone == CheckState.Tone.AMBER ? AMBER : INK);
                if (item.state != null) { title.setTypeface(null, Typeface.BOLD); title.setContentDescription(item.stateWord() + ": " + item.title); }
                title.setPadding(0, dp(10), 0, 0); body.addView(title);
            }
            if (!item.detail.isEmpty()) body.addView(text(item.detail, 12, MUTED));
            if (!item.refs.isEmpty()) {
                QualityScreen.Flow chips = new QualityScreen.Flow(this, dp(6), 0);
                for (final QualityOverview.Ref ref : item.refs) {
                    Button chip = statusButton(ref.text(), () -> { Puzzle.Entry e = entryOf(ref.number, ref.across); if (e == null) return; closeStatus(); select(e); refreshSelection(); });
                    chip.setContentDescription(ref.spoken() + ". Show in grid"); chips.addView(chip);
                }
                if (item.moreRefs > 0) chips.addView(text("+" + item.moreRefs + " more", 12, MUTED));
                body.addView(chips);
            }
            if (!item.actions.isEmpty()) {
                QualityScreen.Flow actions = new QualityScreen.Flow(this, dp(6), 0);
                for (final QualityOverview.Action a : item.actions) { Button b = statusButton(a.label, () -> statusAction(a)); b.setTextColor(TEAL); b.setTypeface(null, Typeface.BOLD); actions.addView(b); }
                body.addView(actions);
            }
        }
    }

    /** An action of a Quality row, run from the grid screen. Puzzle Quality runs the same methods through its host. */
    private void statusAction(QualityOverview.Action a) {
        switch (a.kind) {
            case IMPROVE_AROUND: { Puzzle.Entry e = a.ref == null ? null : entryOf(a.ref.number, a.ref.across); if (e == null) return; closeStatus(); select(e); refreshSelection(); improveAround(); break; }
            case IMPROVE_FILL: closeStatus(); improveFill(null, "the whole grid"); break;
            // The fill on screen is checked again under the new allowances; the marks follow at once.
            case ALLOW: allowRepeat(a.keys); refreshed(); showStatus(); refreshSelection(); break;
            case STOP_ALLOWING: stopAllowing(a.keys); refreshed(); showStatus(); refreshSelection(); break;
            case DISMISS: dismissAdvisory(a.keys.get(0)); showStatus(); break;
            case RESTORE_DISMISSED: restoreAdvisories(a.keys); showStatus(); break;
            case RETRY: live.retry(); showStatus(); break;
            default: if (a.run != null) a.run.run();
        }
    }

    /** Where the rare letters are, each answer a tap away, and the count of every letter. */
    private void drawLetters(LinearLayout body) {
        final PolicyReport.Pangram pg = live.pangram();
        for (java.util.Map.Entry<String, Integer> rare : pg.rare.entrySet()) {
            if (rare.getValue() == 0) continue;
            final char letter = rare.getKey().charAt(0);
            LinearLayout line = row(); line.setPadding(0, dp(4), 0, 0);
            TextView name = text(rare.getKey(), 15, INK); name.setTypeface(null, Typeface.BOLD); name.setContentDescription("Answers with " + rare.getKey());
            line.addView(name, new LinearLayout.LayoutParams(dp(24), -2));
            QualityScreen.Flow places = new QualityScreen.Flow(this, dp(6), 0);
            List<Puzzle.Entry> entries = LiveRepeats.places(puzzle, letter);
            for (int i = 0; i < entries.size() && i < 6; i++) {
                final Puzzle.Entry e = entries.get(i);
                Button chip = statusButton(e.number + (e.across ? "A " : "D ") + puzzle.displayedWord(e).replace(' ', '·'), () -> {
                    closeStatus(); select(e);
                    for (int cell : e.cells) if (puzzle.displayedToken(cell).indexOf(letter) >= 0) { puzzle.selected = cell; break; }
                    refreshSelection();
                });
                chip.setContentDescription(e.label() + ", " + rare.getKey() + ". Show in grid"); places.addView(chip);
            }
            if (entries.size() > 6) places.addView(text("+" + (entries.size() - 6) + " more", 12, MUTED));
            line.addView(places, new LinearLayout.LayoutParams(0, -2, 1)); body.addView(line);
        }
        QualityScreen.Flow counts = new QualityScreen.Flow(this, dp(12), dp(4)); counts.setPadding(0, dp(12), 0, dp(4));
        int missing = tone(live.pangramState()) == RED ? RED : AMBER;
        for (int i = 0; i < 26; i++) {
            TextView one = text((char) ('A' + i) + " " + pg.counts[i], 13, pg.counts[i] == 0 ? missing : INK); one.setTypeface(Typeface.MONOSPACE, pg.counts[i] == 0 ? Typeface.BOLD : Typeface.NORMAL);
            one.setMinWidth((int) Math.ceil(one.getPaint().measureText("W 00"))); counts.addView(one);
        }
        body.addView(counts);
    }

    /** A button inside a drill-down: at least 44 dp tall to the finger, drawn a little lower. */
    private Button statusButton(String label, Runnable action) {
        Button b = button(label, action); b.setMinHeight(dp(44)); b.setMinimumHeight(dp(44));
        b.setBackground(new android.graphics.drawable.InsetDrawable(round(Color.rgb(235,240,235), 8), 0, dp(4), 0, dp(4)));
        // After the background: an inset background replaces the padding with its insets.
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        return b;
    }

    private Puzzle.Entry entryOf(int number, boolean across) {
        for (Puzzle.Entry e : puzzle.entries()) if (e.number == number && e.across == across) return e;
        return null;
    }

    // The repeat actions of Puzzle Quality and of the Repeats drill-down on the grid: one implementation.
    private void allowRepeat(List<String> keys) { remember(); puzzle.allowedRepeats.addAll(keys); metadataChanged(); }
    private void stopAllowing(List<String> keys) { remember(); puzzle.allowedRepeats.removeAll(keys); metadataChanged(); }
    private void dismissAdvisory(String key) { puzzle.dismissed.add(key); metadataChanged(); }
    private void restoreAdvisories(List<String> keys) { puzzle.dismissed.removeAll(keys); metadataChanged(); }

    private AlertDialog alternativesDialog;
    private TextView alternativesText;
    private long improveRevision = -1;

    /**
     * Alternative fills. They come from a search that holds only the locked letters, so an
     * alternative may replace letters that are entered and not locked; the preview shows what
     * changes, and nothing is applied until the constructor chooses.
     */
    private void alternativeFills() {
        if (engine == null) return;
        if (puzzle.structuralIssue() != null) { toast("Adjust the grid first."); return; }
        if (fill().resolve(puzzle).legacy()) {
            new AlertDialog.Builder(this).setTitle("Alternative fills").setMessage("Legacy / fast keeps only its best fill. Improve fill compares proposals instead.")
                .setPositiveButton("Improve fill", (d, w) -> improveFill(null, "the whole grid")).setNegativeButton("Close", null).show();
            return;
        }
        // A search that already held only the locks has its checked fills ready.
        if (!flow.busy() && flow.alternatives() > 1 && flow.kind() != FillRequest.Kind.STAGE1) { listAlternatives(); return; }
        try { refreshOverused(); } catch (Exception error) { puzzle.overused.clear(); }
        try { send(flow.explicit(puzzle, fillOptions, FillRequest.Kind.ALTERNATIVES)); }
        catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); return; }
        alternativesText = text("Searching…", 14, INK); alternativesText.setPadding(dp(22), dp(8), dp(22), 0);
        alternativesDialog = new AlertDialog.Builder(this).setTitle("Alternative fills").setView(alternativesText).setCancelable(false)
            .setNegativeButton("Cancel", (d, w) -> { alternativesDialog = null; requestFill(); })
            .setPositiveButton("Show", (d, w) -> { alternativesDialog = null; listAlternatives(); }).show();
        showStatus();
    }

    private void alternativesProgress(boolean done) {
        if (alternativesDialog == null) return;
        if (alternativesText != null) alternativesText.setText("Checked fills: " + flow.alternatives() + " · " + FillFlow.clock(flow.elapsedMs()));
        if (done) { alternativesDialog.dismiss(); alternativesDialog = null; listAlternatives(); }
    }

    private void listAlternatives() {
        final long asked = revision;
        try {
            engine.query(revision, FillRequest.alternatives(), (rev, result) -> {
                if (rev != revision || asked != revision || destroyed || !screen.equals("grid")) return;
                JSONArray list = result.optJSONArray("alternatives");
                String kind = advanced() ? "quality" : "score";
                List<FillProposal> fills = new ArrayList<>(); List<String> labels = new ArrayList<>();
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject a = list.optJSONObject(i); String[] cells = a == null ? null : FillRequest.solution(a);
                    if (cells == null || !puzzle.acceptsFill(cells) || Arrays.equals(cells, puzzle.shownCells())) continue;
                    FillProposal fill = new FillProposal(puzzle, cells, FillReport.of(a.optJSONObject("policy")));
                    fills.add(fill); labels.add(fills.size() + ". " + fill.countsLine() + " · " + PolicyText.summaryLine(a.optJSONObject("summary"), kind));
                }
                if (fills.isEmpty()) {
                    new AlertDialog.Builder(this).setTitle("Alternative fills").setMessage("No other checked fill was found.").setPositiveButton("OK", null).setOnDismissListener(d -> requestFill()).show();
                    return;
                }
                showAlternatives(fills, labels);
            });
        } catch (Exception error) { showError("Alternatives could not be read. " + error.getMessage()); }
    }

    private void showAlternatives(List<FillProposal> fills, List<String> labels) {
        final boolean[] opened = new boolean[1];
        new AlertDialog.Builder(this).setTitle("Alternative fills (checked)").setItems(labels.toArray(new String[0]), (d, w) -> {
            opened[0] = true;
            previewFill("Alternative " + (w + 1), fills.get(w), () -> showAlternatives(fills, labels));
        }).setNegativeButton("Close", null).setOnDismissListener(d -> { if (!opened[0]) requestFill(); }).show();
    }

    /** Improve the checked fill on screen, everywhere or inside a region. Only locked letters are held; nothing changes until applied. */
    private void improveFill(List<Integer> region, String scope) {
        if (engine == null) return;
        if (puzzle.structuralIssue() != null) { toast("Adjust the grid before improving the fill."); return; }
        if (puzzle.suggestion == null || puzzle.warmSolution == null) { toast("Improve starts from a checked fill. Wait for one, or use New fill."); return; }
        JSONObject spec;
        try { spec = FillRequest.improve(puzzle, fill(), ratings, region).put("seed", (int) (System.nanoTime() & 0x7fffffff)); }
        catch (Exception error) { showError("Improve could not be prepared. " + error.getMessage()); return; }
        // The proposals are found for the grid as it is now; they are checked against it again before one is applied.
        final Puzzle base = puzzle.copy();
        TextView progress = text("Starting…", 14, INK); progress.setPadding(dp(22), dp(8), dp(22), 0);
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Improving " + scope).setView(progress).setCancelable(false)
            .setNegativeButton("Stop", (d, w) -> { improveRevision = -1; engine.pause(); flow.choose(); requestFill(); }).show();
        final long[] mine = new long[1];
        mine[0] = improveRevision = engine.submitImprove(spec, (rev, result) -> {
            if (rev != improveRevision || rev != mine[0]) return;
            JSONArray found = result.optJSONArray("proposals");
            if (result.optBoolean("searching")) {
                int better = 0; for (int i = 0; found != null && i < found.length(); i++) if (found.optJSONObject(i).optBoolean("better")) better++;
                progress.setText("Better fills: " + better + " · " + Math.round(result.optLong("elapsedMs") / 1000.0) + " of " + Math.round(result.optLong("budgetMs") / 1000.0) + " s");
                return;
            }
            improveRevision = -1; dialog.dismiss();
            // The fill on screen stays exactly as it is while the proposals are open.
            flow.choose(); requestFill();
            showImprovements(result, base);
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

    private void showImprovements(JSONObject result, Puzzle base) {
        if ("error".equals(result.optString("state"))) { showError(result.optString("error", "Improve failed. Nothing changed.")); return; }
        String kind = advanced() ? "quality" : "score";
        JSONArray list = result.optJSONArray("proposals");
        List<FillProposal> fills = new ArrayList<>(); List<String> labels = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject p = list.optJSONObject(i); String[] cells = p == null || !p.optBoolean("better") ? null : FillRequest.solution(p);
            if (cells == null || !base.acceptsFill(cells)) continue;
            FillProposal fill = new FillProposal(base, cells, FillReport.of(p.optJSONObject("policy")));
            fills.add(fill); labels.add(fills.size() + ". " + fill.countsLine() + " · " + PolicyText.summaryLine(p.optJSONObject("summary"), kind));
        }
        if (fills.isEmpty()) {
            String note = FillRequest.improveNote(result);
            new AlertDialog.Builder(this).setTitle("No better fill found").setMessage(note.isEmpty() ? "No better fill was found within the allowance." : note).setPositiveButton("OK", null).show();
            return;
        }
        JSONObject initial = result.optJSONObject("initial");
        final String ranking = (initial == null ? "" : "On screen now: " + PolicyText.summaryLine(initial.optJSONObject("summary"), kind) + "\n\n") + result.optString("ranking");
        new AlertDialog.Builder(this).setTitle("Better fills (checked)").setItems(labels.toArray(new String[0]), (d, w) -> previewFill("Improvement " + (w + 1), fills.get(w), () -> showImprovements(result, base)))
            .setNeutralButton("Ranking", (d, w) -> new AlertDialog.Builder(this).setTitle("Ranking").setMessage(ranking).setPositiveButton("Back", (x, y) -> showImprovements(result, base)).show())
            .setNegativeButton("Close", null).show();
    }

    /**
     * Preview a checked fill against the grid on screen: a proposal of the background fill, an
     * alternative or an improvement. It is applied only on request, as one Undo step, and only to
     * the exact grid it was found for.
     */
    private void previewFill(String title, FillProposal fill, Runnable back) {
        if (fill.stale(puzzle)) { outOfDate(); return; }
        Puzzle preview = puzzle.copy(); preview.selected = -1;
        try { preview.applyFill(fill.values); } catch (Exception error) { outOfDate(); return; }
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16), dp(4), dp(16), 0);
        if (!fill.summary().isEmpty()) body.addView(text(fill.summary(), 13, INK));
        List<String> lines = new ArrayList<>();
        for (FillProposal.Change change : fill.changes) { if (lines.size() == 40) { lines.add("and " + (fill.changes.size() - 40) + " more"); break; } lines.add((change.entered ? "● " : "") + change.line()); }
        body.addView(text(fill.countsLine() + (fill.enteredAnswers > 0 ? "\n● replaces letters you entered" : ""), 13, fill.enteredAnswers > 0 ? AMBER : INK));
        body.addView(text(android.text.TextUtils.join("\n", lines), 14, INK));
        if (fill.cluesToReview > 0) body.addView(text(fill.cluesToReview + (fill.cluesToReview == 1 ? " clue to review afterwards" : " clues to review afterwards"), 12, AMBER));
        GridView view = new GridView(this, (cell, repeat) -> { });
        view.bind(preview); view.showTrouble(new HashSet<>(fill.changedCells));
        body.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        ScrollView scroll = new ScrollView(this); scroll.addView(body);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll)
            .setPositiveButton("Apply", (d, w) -> {
                if (fill.stale(puzzle)) { outOfDate(); return; }
                if (!fill.replacedCells.isEmpty() && !beforeChange("Before applying a fill")) return;
                remember(); fill.apply(puzzle);
                // The constructor chose this fill, so the background leaves it as it is.
                flow.choose(); refreshed();
            });
        // Leaving the preview any other way also goes back to the list it came from.
        if (back != null) dialog.setNegativeButton("Back", (d, w) -> back.run()).setOnCancelListener(d -> back.run()); else dialog.setNegativeButton("Close", null);
        dialog.show();
    }

    private void outOfDate() {
        new AlertDialog.Builder(this).setTitle("This fill is out of date").setMessage("The grid changed after this fill was found. Nothing was changed.").setPositiveButton("OK", null).show();
    }

    /**
     * The Repair button never opens anything by itself. It is muted while a checked fill exists,
     * stays unobtrusive while a search runs, and becomes actionable when the fill is stuck. A
     * short search state is shown only if it lasts, so rapid typing does not make it flicker.
     * While a Deep search runs the same button is Stop.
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
            case "stop":
                label = "Stop"; background = Color.rgb(246,208,196); color = Color.rgb(120,40,24); bold = true;
                description = "Stop the deep search. The best fill found so far stays."; break;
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
                description = "Repair workshop. A checked fill is available; open it to look for changes.";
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
        setActionStates(keepButton, deleteButton, undoButton, redoButton, padlock);
    }
    private void setActionStates(Button keepButton, Button deleteButton, Button undoButton, Button redoButton, PadlockButton padlock) {
        Puzzle.Entry e = puzzle.selectedEntry();
        boolean locked = puzzle.locked(e), lockable = puzzle.lockable(e);
        enable(keepButton, puzzle.canKeep(e));
        enable(deleteButton, e != null && (locked || puzzle.deletable(e) > 0));
        enable(undoButton, edits.canUndo()); enable(redoButton, edits.canRedo());
        // The padlock shows the selected answer's state and is disabled, with the reason, while the answer is incomplete.
        if (padlock == null) return;
        padlock.setLocked(locked); padlock.setEnabled(locked || lockable); padlock.setAlpha(locked || lockable ? 1f : .38f);
        padlock.setContentDescription(e == null ? "Lock answer. Unavailable: select a white square." : locked ? "Unlock answer" : lockable ? "Lock answer" : "Lock answer. Unavailable: the answer is incomplete.");
    }

    private void enable(View view, boolean on) { if (view == null) return; view.setEnabled(on); view.setAlpha(on ? 1f : .38f); }

    /**
     * Words that fit the selected answer. An unlocked answer is matched against every entered letter,
     * as the grid shows it. A locked answer is matched against the other locks only, so its
     * alternatives can be listed; choosing one asks for the unlock.
     */
    private void showCandidates() {
        Puzzle.Entry entry = puzzle.selectedEntry(); if (entry == null) { toast("Select a white square first."); return; }
        final long requested = revision; final int selected = puzzle.selected; final boolean across = puzzle.across;
        engine.candidates(requested, selected, across, FillRequest.candidateCells(puzzle, entry, !puzzle.locked(entry)), (rev, result) -> {
            if (rev != revision || selected != puzzle.selected || across != puzzle.across) return;
            JSONArray choices = result.optJSONArray("candidates");
            if (choices == null) { toast("The wordlist is still loading. Try again in a moment."); return; }
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < choices.length(); i++) {
                JSONObject item = choices.optJSONObject(i); if (item == null) continue;
                String rating = item.optString("rating", "");
                labels.add(item.optString("word") + (rating.equals("preferred") ? "  · Preferred" : rating.equals("discouraged") ? "  · Discouraged" : "") + (item.optBoolean("verified") ? "   ✓" : ""));
            }
            if (labels.isEmpty()) {
                new AlertDialog.Builder(this).setTitle(entry.label()).setMessage("No eligible words match " + puzzle.pattern(entry) + ".").setPositiveButton("OK", null).show(); return;
            }
            LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16), dp(4), dp(16), 0);
            body.addView(text("✓ in the checked fill · long-press to leave out or rate", 12, MUTED));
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
     * The menu: six headings, all closed when it opens, one open at a time, each with its actions
     * directly under it (MenuModel holds the content and the open heading). The window keeps to
     * the top of the screen, so headings above the one tapped do not move, and the list scrolls
     * when a large font or landscape leaves too little room.
     */
    private void showMenu() {
        final AlertDialog[] dialog = new AlertDialog[1];
        final MenuModel model = new MenuModel();
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(8), dp(8), dp(8), 0);
        ScrollView scroll = new ScrollView(this); scroll.addView(body);
        for (int group = 0; group < MenuModel.GROUPS.length; group++) menuGroup(body, scroll, dialog, model, group);
        dialog[0] = new AlertDialog.Builder(this).setView(scroll).setNegativeButton("Close", null).create();
        // No visible title: the headings are the content. The window still has a name for a screen reader.
        dialog[0].getWindow().setTitle("Menu"); dialog[0].getWindow().setGravity(Gravity.TOP);
        dialog[0].show();
    }

    /** One heading and the box of its actions; the body holds the two for each group, in order. */
    private void menuGroup(LinearLayout body, ScrollView scroll, AlertDialog[] dialog, MenuModel model, int group) {
        TextView heading = text(MenuModel.GROUPS[group], 16, INK); heading.setTypeface(null, Typeface.BOLD); heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(14), 0, dp(12), 0); heading.setMinHeight(dp(MenuModel.headingDp(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE))); heading.setBackground(round(Color.rgb(235,240,235), 6));
        heading.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, new MenuMark(dp(18), MUTED, dp(2)), null);
        heading.setAccessibilityHeading(true); heading.setClickable(true); heading.setFocusable(true);
        heading.setContentDescription(MenuModel.GROUPS[group] + ", collapsed");
        heading.setOnClickListener(v -> { model.toggle(group); menuOpened(body, scroll, model); });
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(-1, -2); headingLp.setMargins(0, dp(MenuModel.GAP_DP / 2f), 0, dp(MenuModel.GAP_DP / 2f)); body.addView(heading, headingLp);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(12), 0, 0, 0); box.setVisibility(View.GONE);
        for (String item : MenuModel.items(group, puzzle.symmetry)) {
            TextView row = text(item, 16, INK); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(14), 0, dp(8), 0); row.setMinHeight(dp(MenuModel.ITEM_DP));
            row.setBackground(round(Color.rgb(246,248,246), 4)); row.setClickable(true); row.setFocusable(true);
            row.setOnClickListener(v -> {
                // A switch shows its new state in place; every other action closes the menu and runs.
                if (MenuModel.stays(item)) { menuAction(item); row.setText(MenuModel.symmetryLabel(puzzle.symmetry)); return; }
                if (dialog[0] != null) dialog[0].dismiss(); menuAction(item);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(MenuModel.GAP_DP / 2f), 0, dp(MenuModel.GAP_DP / 2f)); box.addView(row, lp);
        }
        body.addView(box);
    }

    /** Shows the model's open heading and closes the others; an opened group that does not fit is scrolled to its heading. */
    private void menuOpened(LinearLayout body, ScrollView scroll, MenuModel model) {
        for (int group = 0; group < MenuModel.GROUPS.length; group++) {
            boolean open = model.open() == group;
            TextView heading = (TextView) body.getChildAt(2 * group); View box = body.getChildAt(2 * group + 1);
            box.setVisibility(open ? View.VISIBLE : View.GONE); heading.setTextColor(open ? TEAL : INK);
            heading.setContentDescription(MenuModel.GROUPS[group] + (open ? ", expanded" : ", collapsed"));
            ((MenuMark) heading.getCompoundDrawablesRelative()[2]).point(open);
        }
        if (model.open() < 0) return;
        final View heading = body.getChildAt(2 * model.open()), box = body.getChildAt(2 * model.open() + 1);
        scroll.post(() -> {
            int top = heading.getTop() + body.getTop(), bottom = box.getBottom() + body.getTop();
            if (top < scroll.getScrollY() || bottom > scroll.getScrollY() + scroll.getHeight()) scroll.scrollTo(0, top);
        });
    }

    /** The mark at the end of a menu heading: it points down while the heading is closed and up while it is open. */
    private static final class MenuMark extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int size; private boolean up;
        MenuMark(int size, int color, float stroke) {
            this.size = size; paint.setColor(color); paint.setStyle(android.graphics.Paint.Style.STROKE); paint.setStrokeWidth(stroke);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND); paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        }
        void point(boolean up) { if (this.up != up) { this.up = up; invalidateSelf(); } }
        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds(); float cx = b.exactCenterX(), cy = b.exactCenterY(), w = b.width() * .3f, h = w * .55f * (up ? -1 : 1);
            android.graphics.Path path = new android.graphics.Path(); path.moveTo(cx - w, cy - h); path.lineTo(cx, cy + h); path.lineTo(cx + w, cy - h);
            canvas.drawPath(path, paint);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private void menuAction(String item) {
        if (MenuModel.stays(item)) { puzzle.symmetry = !puzzle.symmetry; saveNow(false); return; }
        switch (item) {
            case "Solve puzzles": startActivity(new Intent(this,SolvingActivity.class)); break;
            case "Saved puzzles": showProjects(); break;
            case "New small puzzle": chooseSmallPuzzle(); break;
            case "New 15 × 15 puzzle": newPuzzleMenu(15); break;
            case "New 21 × 21 puzzle": newPuzzleMenu(21); break;
            case "Layout gallery": showLayouts(puzzle.size); break;
            case "Rename / save": rename(); break;
            case "Puzzle history / checkpoints": openHistory(); break;
            case "Rebus / circle this square": rebusDialog(); break;
            case "Delete word": deleteWord(); break;
            case "Keep entire fill": keepEntireFill(); break;
            case "Required words": showRequiredWords(); break;
            case "Theme workshop / word placement": showThemes(); break;
            case "Repair workshop": repairWorkshop(); break;
            case "Improve fill": improveFill(null, "the whole grid"); break;
            case "Improve around this square": improveAround(); break;
            case "Alternative fills": alternativeFills(); break;
            case "Deep search": deepSearch(); break;
            case "Fill missing": fillMissing(); break;
            case "New fill": newFill(); break;
            case "Word ratings": wordRatings(); break;
            case "Locked answers": protectedAnswers(); break;
            case "Submission suite / PDF / PUZ": showSubmission(); break;
            case "Puzzle quality": showQuality(); break;
            case "Submission preview": showPreview(); break;
            case "Test solve": showSolve(); break;
            case "All clues": showAllClues(); break;
            case "Individual clues": showClueWorkshop(); break;
            case "Autoclue": autoclue(null); break;
            case "Print puzzle / PDF": printPuzzle(); break;
            case "Back up puzzles": backupPuzzles(); break;
            case "Restore backup": chooseBackup(); break;
            case "Export project": export(false); break;
            case "Export IPUZ": export(true); break;
            case "Import project / IPUZ / PUZ":
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*"); startActivityForResult(intent, 71); break;
            case "Button layout": chooseButtonLayout(); break;
            case "Grid controls": gridControls(); break;
            case "Settings": showSettings(); break;
            case "Appearance": showAppearance(); break;
            case "How to use": help(); break;
            case "About / credits": credits(); break;
        }
    }

    /** Keep entire fill: every suggested letter becomes an entered letter. Nothing is locked or rated. */
    private void keepEntireFill() {
        if (puzzle.suggestion == null) { toast("Wait for a complete fill first."); return; }
        final FillReport report = flow.shown();
        final List<String> unmet = report == null ? new ArrayList<String>() : report.unmet();
        // Background fill runs on while the question is open: only the fill it was asked about is kept.
        final String[] seen = puzzle.shownCells();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(unmet.isEmpty() ? "Keep the entire fill?" : "Keep a fill that misses your requirements?");
        // Keeping a fill that misses a requirement is a waiver, and the constructor is told so before it is recorded.
        if (!unmet.isEmpty()) dialog.setMessage("Misses: " + android.text.TextUtils.join(" and ", unmet) + ". Keeping it records a waiver for this puzzle.");
        dialog.setNegativeButton("Cancel", null).setPositiveButton(unmet.isEmpty() ? "Keep fill" : "Keep anyway", (d,w) -> {
            if (puzzle.suggestion == null || !Arrays.equals(puzzle.shownCells(), seen)) { toast("The fill changed. Nothing kept."); return; }
            if (!beforeChange("Before keeping the entire fill")) return;
            remember();
            puzzle.keepAll();
            if (report != null) puzzle.waivers.addAll(report.waivers());
            // The constructor accepted this fill as it is, so the background does not offer to change it.
            flow.choose(); refreshed();
        }).show();
    }

    /** Long-press actions for the answer through the pressed square. */
    private void answerActions() {
        Puzzle.Entry entry = puzzle.selectedEntry();
        if (entry == null) return;
        String word = puzzle.displayedWord(entry);
        boolean complete = !word.contains(" ");
        String protection = RepairPlan.protection(puzzle, entry);
        List<String> actions = new ArrayList<>();
        if (complete && puzzle.suggestion != null && puzzle.enteredWord(entry) == null) actions.add("Keep word");
        if (protection != null) actions.add("Unlock answer"); else if (puzzle.lockable(entry)) actions.add("Lock answer");
        actions.add("Words…");
        actions.add("Delete word");
        if (complete && WordRatings.valid(word)) { actions.add("Leave " + word + " out of this puzzle"); actions.add("Rate " + word + " for every puzzle…"); }
        actions.add("Write or research the clue");
        String title = entry.label() + " · " + puzzle.pattern(entry) + ("theme".equals(protection) ? " · locked theme answer" : protection != null ? " · locked" : "");
        new AlertDialog.Builder(this).setTitle(title).setItems(actions.toArray(new String[0]), (d, w) -> {
            String a = actions.get(w);
            if (a.equals("Keep word")) keepWord();
            else if (a.equals("Lock answer") || a.equals("Unlock answer")) toggleLock();
            else if (a.startsWith("Words")) showCandidates();
            else if (a.equals("Delete word")) deleteWord();
            else if (a.startsWith("Leave ")) { remember(); puzzle.rejected.add(word); changed(); }
            else if (a.startsWith("Rate ")) chooseRating(word);
            else if (a.startsWith("Write or research")) showClues();
        }).setNegativeButton("Close", null).show();
    }

    private SettingsScreen.State settingsPage = new SettingsScreen.State();
    private String settingsInputs;
    private boolean settingsPaused;
    private boolean displaySettings() { return screen.equals("settings") || screen.equals("appearance"); }
    private String searchInputs() {
        try { return fill().engineOptions(puzzle,ratings).toString() + puzzle.profile() + puzzle.vocabularyOptOut; }
        catch (Exception e) { return ""; }
    }
    private void enterSettings() {
        if (!displaySettings()) {
            if (!screen.equals("grid")) leaveWorkspace();
            settingsInputs = searchInputs(); settingsPage = new SettingsScreen.State();
        }
    }
    private void showSettings() {
        enterSettings(); screen = "settings"; themeView = null;
        setContentView(new SettingsScreen(this, new SettingsScreen.Host() {
            public Puzzle puzzle() { return puzzle; }
            public android.content.SharedPreferences prefs() { return getSharedPreferences("studio", 0); }
            public void puzzleChanged(Runnable change) { remember(); change.run(); puzzle.suggestion = null; flow.edited(); metadataChanged(); }
            public void back() { showGrid(); }
            public void appearance() { showAppearance(); }
            public void buttonLayouts() { chooseButtonLayout(); }
            public void wordRatings() { MainActivity.this.wordRatings(); }
            public void protectedAnswers() { MainActivity.this.protectedAnswers(); }
            public void history() { openHistory(); }
            public void aiSettings() { ThemeAssistant.settings(MainActivity.this, () -> showSettings()); }
            public void help() { MainActivity.this.help(); }
            public void credits() { MainActivity.this.credits(); }
            public void allowedRepeats() { MainActivity.this.allowedRepeats(); }
            public void resetVocabulary() { MainActivity.this.resetVocabulary(); }
        }, settingsPage));
    }

    /** Appearance for all puzzles, opened from Settings and returning to it. The grid reads the stored choices when it is next built. */
    private void showAppearance() {
        enterSettings(); screen = "appearance"; themeView = null;
        setContentView(new AppearanceScreen(this, getSharedPreferences("studio", 0), this::showSettings, this::chooseButtonLayout));
    }

    private void allowedRepeats() {
        List<String> keys = new ArrayList<>(puzzle.allowedRepeats);
        if (keys.isEmpty()) { new AlertDialog.Builder(this).setTitle("Allowed repeats").setMessage("None in this puzzle.").setPositiveButton("OK", null).show(); return; }
        String[] labels = keys.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Stop allowing a repeat").setItems(labels, (d, w) -> {
            remember(); puzzle.allowedRepeats.remove(keys.get(w)); puzzle.suggestion = null; flow.edited(); metadataChanged(); if (screen.equals("settings")) showSettings();
        }).setNegativeButton("Done", null).show();
    }

    private void resetVocabulary() {
        new AlertDialog.Builder(this).setTitle("Clear vocabulary tracking?").setMessage("This forgets which answers your saved puzzles share. Your puzzles and word ratings are not changed.")
            .setNegativeButton("Cancel", null).setPositiveButton("Clear", (d, w) -> {
                VocabularyTracker t = vocabulary(); t.clear(); puzzle.overused.clear();
                // Stay indexed, so cleared counts are not rebuilt from older saves; new saves count again.
                getSharedPreferences("vocabulary", 0).edit().putString("index", t.toJson().toString()).putBoolean("indexed", true).apply();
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

    private void newPuzzleMenu(int size) { if (Puzzle.standardSize(size)) showLayouts(size); else openNewPuzzle(new Puzzle(size)); }
    private void chooseSmallPuzzle() {
        int[] sizes = {5,9,11};
        new AlertDialog.Builder(this).setTitle("New small puzzle").setItems(new String[]{"5 × 5", "9 × 9", "11 × 11"}, (dialog,which)->newPuzzleMenu(sizes[which])).setNegativeButton("Cancel",null).show();
    }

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

    private void showGrid() {
        if (displaySettings()) {
            boolean changed = settingsPaused || !searchInputs().equals(settingsInputs); settingsPaused = false;
            buildUi();
            if (changed) { flow.edited(); requestFill(); }
        } else { leaveWorkspace(); buildUi(); requestFill(); }
    }

    /** Opens the clue view used last: one at a time (the default) or the All clues list. */
    private void showClues() {
        if ("all".equals(getSharedPreferences("studio", 0).getString("clueView", "one"))) showAllClues(); else showClueWorkshop();
    }

    private static final int CHOOSE_CLUEDATA=73;
    private String clueFilePuzzle, clueFileEntry;
    private boolean reopenClueFile;
    private void autoclue(Puzzle.Entry entry) {
        final Puzzle captured=puzzle;
        final String page=screen;
        new AutoclueDialog(this,new AutoclueDialog.Host() {
            public Puzzle puzzle() { return MainActivity.this.puzzle; }
            // A background fill check can advance the engine while the displayed answers stay the same.
            // The draft checks the actual answers, locks and clue records before the batch is applied.
            public boolean current() { return !destroyed && !background && captured==puzzle && page.equals(screen); }
            public void chooseClueFile() {
                clueFilePuzzle=captured.id; clueFileEntry=entry==null?null:entry.key();
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                pick.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
                String current=getSharedPreferences("studio",0).getString(AutoclueDialog.FILE_PREF,"");
                Uri start=current.isEmpty() ? android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download") : Uri.parse(current);
                pick.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,start);
                pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(pick,CHOOSE_CLUEDATA); }
                catch(android.content.ActivityNotFoundException ex) { toast("No file picker available."); }
            }
            public void undoBatch() {
                if(captured==puzzle && edits.cluesOnly(false)) { restoreHistory(false); if(screen.equals("clues")) showClues(); }
            }
            public void forgetClueFile() {
                setClueFile(""); autoclue(entry);
            }
            public void applied() {
                metadataChanged();
                if (screen.equals("clues")) showClues(); else refreshSelection();
            }
        },edits,entry).open();
    }

    private void showAllClues() {
        leaveWorkspace(); screen = "clues"; themeView = null;
        android.content.SharedPreferences prefs = getSharedPreferences("studio", 0);
        prefs.edit().putString("clueView", "all").apply();
        final ClueListView[] view = new ClueListView[1];
        view[0] = new ClueListView(this, new ClueListView.Host() {
            public Puzzle getPuzzle() { return puzzle; }
            public void onClueChanged() { metadataChanged(); }
            public void autoclue() { MainActivity.this.autoclue(null); }
            public void onReturnToGrid() { saveClueListState(view[0]); showGrid(); }
            public void openEntry(Puzzle.Entry entry) {
                saveClueListState(view[0]);
                if (entry != null) { puzzle.selected = entry.cells[0]; puzzle.across = entry.across; }
                showClueWorkshop();
            }
        }, prefs.getInt(ClueListView.FILTER_KEY, 0));
        setContentView(view[0]);
    }

    /** The list saves its density itself, through ClueAppearance; the 1.0 clueListCompact value is no longer written. */
    private void saveClueListState(ClueListView view) {
        if (view != null) getSharedPreferences("studio", 0).edit().putInt(ClueListView.FILTER_KEY, view.filter()).apply();
    }

    private void showClueWorkshop() {
        leaveWorkspace(); screen = "clues"; themeView = null;
        getSharedPreferences("studio", 0).edit().putString("clueView", "one").apply();
        setContentView(new ClueEditorView(this, new ClueEditorView.Host() {
            public void onAllClues() { showAllClues(); }
            public Puzzle getPuzzle() { return puzzle; }
            public void onClueChanged() { metadataChanged(); }
            public void onReturnToGrid() { showGrid(); }
            public void newClue(Puzzle.Entry entry) { autoclue(entry); }
            public void onKeepAnswer(Puzzle.Entry entry) {
                if (puzzle.keepAndAdvance(edits)) metadataChanged();
            }
        }));
    }

    private void showLayouts(int size) {
        if (!Puzzle.standardSize(size)) size = 15;
        leaveWorkspace(); screen = "layouts"; themeView = null;
        setContentView(new LayoutPicker(this, layouts, layoutAudit, puzzle.profile(), size, new LayoutPicker.Host() {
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
        next.inheritVocabulary(puzzle);
        opened(next); puzzle = next; themeTargetSize = next.size; themeScope = Puzzle.standardSize(next.size) ? 0 : 1; edits.clear();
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
                try { FillRequest.theme(request, fill().engineOptions(puzzle, ratings)); }
                catch (Exception error) { showError("The fill settings could not be prepared. " + error.getMessage()); return; }
                engine.submitTheme(request, (rev, result) -> { if (!destroyed && !background && screen.equals("themes")) listener.update(rev, result); });
            }
            public void apply(JSONObject plan) { applyThemePlan(plan); }
            public void openLayout(int size, boolean[] blocks, String[] tokens, int[][] placed) { openGeneratedLayout(size, blocks, tokens, placed); }
        });
        if (themeTargetSize != 0) themeView.restoreOptions(themeTargetSize, themeScope);
        else if (!Puzzle.standardSize(puzzle.size)) themeView.restoreOptions(15, 1);
        setContentView(themeView);
    }

    /**
     * Uses a checked theme plan. Its theme answers are placed, recorded and locked by default. A
     * plan for the current grid held only the locked letters, so its fill may replace entered
     * letters that are not locked; it is one Undo step.
     */
    private void applyThemePlan(JSONObject plan) {
        try {
            JSONObject validation = plan.optJSONObject("validation");
            if (!plan.optBoolean("verified") || validation == null || !validation.optBoolean("valid")) throw new IllegalArgumentException("This plan has no verified complete fill.");
            int size = plan.getInt("width");
            if (!Puzzle.supportsSize(size) || plan.getInt("height") != size) throw new IllegalArgumentException("Unsupported plan size.");
            boolean current = plan.optString("layoutId").equals("current");
            if (current && size != puzzle.size) throw new IllegalArgumentException("The current grid changed. Search again.");
            Puzzle next = current ? puzzle.copy() : themedPuzzle(size, plan.optString("name", "Theme puzzle"));
            ThemePlans.apply(next, plan, current);
            if (!saveNow(false)) return;
            if (current && !beforeChange("Before applying theme plan")) return;
            if (current) remember(); else { edits.clear(); }
            // The constructor chose this checked fill, so the background leaves it as it is.
            next.selectFirstOpen(); puzzle = next; flow.edited(); flow.choose(); metadataChanged(); saveNow(false); buildUi(); requestFill();
        } catch (Exception error) { showError(error.getMessage() == null ? "The checked plan could not be applied." : error.getMessage()); }
    }

    /** A new puzzle that carries the current theme, contact details and fill settings, but no grid. */
    private Puzzle themedPuzzle(int size, String name) {
        Puzzle next = new Puzzle(size);
        next.title = puzzle.themeDescription.trim().isEmpty() ? name : puzzle.themeDescription.split("\n", 2)[0];
        next.author = puzzle.author; next.email = puzzle.email; next.phone = puzzle.phone; next.address = puzzle.address;
        next.copyright = puzzle.copyright; next.themeDescription = puzzle.themeDescription;
        next.publicationProfile = puzzle.publicationProfile; next.aiAssisted = puzzle.aiAssisted;
        next.inheritVocabulary(puzzle);
        next.revealerPosition = puzzle.revealerPosition; next.themesAcrossOnly = puzzle.themesAcrossOnly; next.themeSymmetry = puzzle.themeSymmetry;
        for (Puzzle.ThemeWord word : puzzle.themeWords) next.themeWords.add(new Puzzle.ThemeWord(word.answer, word.revealer));
        next.rejected.addAll(puzzle.rejected); next.fillMode = puzzle.fillMode;
        return next;
    }

    /** Opens a generated layout as a new puzzle: its black squares plus the theme answers entered in place and locked. */
    private void openGeneratedLayout(int size, boolean[] blocks, String[] tokens, int[][] placed) {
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
            // Each theme answer typed in place is a deliberate placement: recorded, and locked by default.
            ThemePlans.place(next, placed);
            if (!saveNow(false)) return;
            edits.clear();
            next.selectFirstOpen(); puzzle = next; flow.edited(); metadataChanged(); saveNow(false); buildUi(); requestFill();
        } catch (Exception error) { showError(error.getMessage() == null ? "The layout could not be opened." : error.getMessage()); }
    }

    /** Required words: the list, the placement searches and their checked fills (RequiredWordsScreen, RequiredWords). */
    private void showRequiredWords() {
        leaveWorkspace(); screen = "required"; themeView = null;
        requiredView = new RequiredWordsScreen(this, new RequiredWordsScreen.Host() {
            public Puzzle puzzle() { return MainActivity.this.puzzle; }
            public void back() { showGrid(); }
            public void saved() { metadataChanged(); }
            public boolean legacy() { return fill().resolve(puzzle).legacy(); }
            public void check(RequiredWordsScreen.Checked done) { checkRequiredWords(done); }
            public boolean search(RequiredWords.Search search, RequiredWordsScreen.Listener listener) {
                if (engine == null) return false;
                try {
                    // A fresh seed, so that searching again can find other fills.
                    JSONObject command = requiredCommand(search).put("seed", (int) (System.nanoTime() & 0x7fffffff));
                    engine.submitRequired(command, (rev, result) -> { if (!destroyed && !background && screen.equals("required")) listener.update(result); });
                    return true;
                } catch (Exception error) { showError("The search could not be prepared. " + error.getMessage()); return false; }
            }
            public void cancel() { if (engine != null) engine.pause(); }
            public void apply(RequiredWords.Result result) { applyRequiredWords(result); }
        });
        setContentView(requiredView);
    }

    /** The request for the list check and for a required-word search: the puzzle's vocabulary and requirements, as every fill search sends them. */
    private JSONObject requiredCommand(RequiredWords.Search search) throws Exception {
        int size = puzzle.requiredOptions.current() ? puzzle.size : puzzle.requiredOptions.size;
        return RequiredWords.command(puzzle, fill().engineOptions(puzzle, ratings), search, layouts, ThemePlannerView.wordRange(SubmissionProfiles.Publisher.from(puzzle.publicationProfile), size));
    }

    /**
     * The engine reads the list as it is now. Its reading becomes the puzzle's required words on
     * whichever screen the answer arrives, so a list typed just before leaving is in the next fill.
     */
    private void checkRequiredWords(RequiredWordsScreen.Checked done) {
        final String text = puzzle.requiredText, id = puzzle.id;
        JSONObject command = null;
        try { if (engine != null && !destroyed) command = requiredCommand(RequiredWords.Search.anywhere()); } catch (Exception error) { android.util.Log.w("CrosswordStudio", "Required words check skipped", error); }
        if (command == null) { done.result(text, RequiredWords.check(null)); return; }
        engine.requiredCheck(command, (rev, result) -> {
            if (destroyed || !puzzle.id.equals(id)) return;
            RequiredWords.Check check = RequiredWords.check(result);
            if (RequiredWords.accept(puzzle, text, check)) { metadataChanged(); if (screen.equals("grid")) { flow.edited(); requestFill(); } }
            // The screen that asked takes the answer only while it is shown (it may ask while it is being built).
            if (screen.equals("required")) done.result(text, check);
        });
    }

    /**
     * Applies a checked fill that holds every required word. On the current grid it is one Undo
     * step and may replace entered letters that are not locked. A fill of a new layout opens as a
     * new puzzle that carries the list; the puzzle on the desk is saved first and left as it is.
     */
    private void applyRequiredWords(RequiredWords.Result result) {
        try {
            boolean current = result.current(), lock = puzzle.requiredOptions.lockOnApply;
            Puzzle next;
            if (current) { next = puzzle.copy(); RequiredWords.apply(next, result, lock); }
            else next = RequiredWords.open(puzzle, result, lock);
            if (!saveNow(false)) return;
            if (current && !beforeChange("Before applying required words")) return;
            if (current) remember(); else edits.clear();
            // The constructor chose this checked fill, so the background leaves it as it is.
            puzzle = next; flow.edited(); flow.choose(); metadataChanged(); saveNow(false); buildUi(); requestFill();
        } catch (Exception error) { showError(error.getMessage() == null ? "The fill could not be applied." : error.getMessage()); }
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
            public void allowRepeat(List<String> keys) { MainActivity.this.allowRepeat(keys); }
            public void stopAllowing(List<String> keys) { MainActivity.this.stopAllowing(keys); }
            public void dismiss(String key) { dismissAdvisory(key); }
            public void undismiss(List<String> keys) { restoreAdvisories(keys); }
            public void undismissAll() { puzzle.dismissed.clear(); metadataChanged(); }
            public void submission() { showSubmission(); }
            public void themes() { showThemes(); }
            public List<QualityOverview.Item> themeRows() { return RequiredWords.qualityRows(puzzle, () -> showRequiredWords()); }
            public String themeNote() { return RequiredWords.qualityNote(puzzle); }
            public JSONObject engineOptions() throws Exception { return fill().engineOptions(puzzle, ratings); }
            public void ask(JSONObject command, QualityScreen.Reviewed done) {
                if (engine == null) { done.result(null, true); return; }
                engine.review(command, (rev, result) -> { if (!destroyed && screen.equals("quality")) done.result(result, result == null); });
            }
        });
        setContentView(view);
        view.refresh();
    }

    private void showPreview() {
        leaveWorkspace(); screen = "preview"; themeView = null;
        try { setContentView(new PreviewScreen(this, SubmissionBridge.fromPuzzle(puzzle), this::showGrid)); }
        catch (Exception error) { showGrid(); showError("The preview could not be prepared. " + error.getMessage()); }
    }

    private SolveScreen solveView;

    private void showSolve() {
        if (!SolveSession.ready(puzzle)) { toast("Complete every square before test-solving."); return; }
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
        EditText token = new EditText(this); token.setSingleLine(true); token.setHint("Letters for this square, such as STAR");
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

    private AtomicFile pendingExport() {
        // Android can recreate the activity while DocumentsUI owns the foreground.
        return new AtomicFile(new File(getNoBackupFilesDir(), "pending-export-" + exportTask));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingExport().getBaseFile().isFile()) state.putInt("pendingExportTask", exportTask);
    }

    private void exportDocument(String name, String mime, byte[] bytes) {
        if (destroyed || isFinishing()) return;
        AtomicFile pending = pendingExport();
        FileOutputStream file = null;
        try {
            file = pending.startWrite();
            DataOutputStream prepared = new DataOutputStream(file);
            prepared.writeUTF(name);
            prepared.write(bytes);
            prepared.flush();
            pending.finishWrite(file);
            file = null;
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType(mime).putExtra(Intent.EXTRA_TITLE, name);
            startActivityForResult(intent, 72);
        } catch (Exception error) {
            if (file != null) pending.failWrite(file);
            pending.delete();
            showError("The export could not be prepared. " + error.getMessage());
        }
    }

    private void finishExport(Uri destination) throws IOException {
        AtomicFile pending = pendingExport();
        String name;
        try (DataInputStream prepared = new DataInputStream(pending.openRead())) {
            name = prepared.readUTF();
            try (OutputStream output = getContentResolver().openOutputStream(destination)) {
                if (output == null) throw new IOException("The selected document could not be opened for writing.");
                byte[] buffer = new byte[16384];
                int count;
                while ((count = prepared.read(buffer)) != -1) output.write(buffer, 0, count);
            }
        }
        pending.delete();
        toast("Exported " + name + ".");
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
        // The starter for the active vocabulary profile: the audit's best checked fill, or the catalog's
        // reference fill. It is a warm start only (never typed, never locked, not a cold solve): the
        // engine validates it again under the current exclusions and ratings, and may replace it.
        Puzzle active = puzzle != null ? puzzle : p;
        String[] starter = layoutAudit.starter(template, active.profile());
        if (starter != null && starter.length == p.size * p.size) p.warmSolution = starter;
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
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(12),dp(6),dp(12),dp(12)); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Saved puzzles").setView(scroll).setNegativeButton("Close",null).create();
        body.addView(text("New puzzle",14,INK));
        projectButtons(body,dialog,new String[]{"5 × 5","9 × 9","11 × 11"},new Runnable[]{()->newPuzzleMenu(5),()->newPuzzleMenu(9),()->newPuzzleMenu(11)});
        projectButtons(body,dialog,new String[]{"New 15 × 15","New 21 × 21"},new Runnable[]{()->newPuzzleMenu(15),()->newPuzzleMenu(21)});
        projectButtons(body,dialog,new String[]{"Solve puzzles","History of this puzzle"},new Runnable[]{()->startActivity(new Intent(this,SolvingActivity.class)),this::openHistory});
        body.addView(text("Your saved puzzles",14,INK));
        for (Puzzle p : saved) {
            boolean current=p.id.equals(puzzle.id);
            String label=p.title+" · "+p.size+" × "+p.size+(current?" · Current":"")+"\n"+p.manualCount()+" entered letters · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(p.modified);
            Button item=button(label,()->{
                dialog.dismiss();
                // Reopening the current project must not discard Undo or the visible fill.
                if (p.id.equals(puzzle.id)) return;
                if (!saveNow(false)) return;
                opened(p); puzzle=p; edits.clear(); themeTargetSize=p.size; themeScope=Puzzle.standardSize(p.size)?0:1; buildUi(); changed();
            });
            item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL); item.setMinHeight(dp(54)); item.setPadding(dp(10),dp(6),dp(10),dp(6));
            if(current)item.setTypeface(null,Typeface.BOLD);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(3),0,dp(3));body.addView(item,lp);
        }
        body.addView(text("Files",14,INK));
        projectButtons(body,dialog,new String[]{"Import project","Export project"},new Runnable[]{()->menuAction("Import project / IPUZ / PUZ"),()->export(false)});
        projectButtons(body,dialog,new String[]{"Export IPUZ","Print / PDF"},new Runnable[]{()->export(true),this::printPuzzle});
        projectButtons(body,dialog,new String[]{"Back up puzzles","Restore backup"},new Runnable[]{this::backupPuzzles,this::chooseBackup});
        dialog.show();
    }

    private void projectButtons(LinearLayout body,AlertDialog dialog,String[] labels,Runnable[] actions) {
        LinearLayout line=row();body.addView(line,new LinearLayout.LayoutParams(-1,-2));
        for(int i=0;i<labels.length;i++){
            final Runnable action=actions[i];Button b=button(labels[i],()->{dialog.dismiss();action.run();});
            b.setMinHeight(dp(44));b.setPadding(dp(4),dp(5),dp(4),dp(5));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),dp(3),dp(2),dp(3));line.addView(b,lp);
        }
    }

    private void printPuzzle() {
        SubmissionData snapshot=SubmissionBridge.fromPuzzle(puzzle.copy());
        new AlertDialog.Builder(this).setTitle("Print puzzle / PDF").setItems(new String[]{"Puzzle and clues","Solution"},(dialog,which)->{
            if (!snapshot.complete() || !snapshot.connected()) {showError("Finish the grid before printing.");return;}
            if(which==0) for(SubmissionData.Entry entry:snapshot.entries()) {
                if(snapshot.clue(entry).trim().isEmpty()||snapshot.reviewClues.contains(entry.key())) {showError("Finish or review all clues before printing.");return;}
            }
            final SubmissionPdf.Mode mode=which==0?SubmissionPdf.Mode.SOLVER:SubmissionPdf.Mode.SOLUTION;
            new Thread(()->{
                try(java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                    SubmissionPdf.write(snapshot,SubmissionProfiles.Publisher.GENERAL,mode,out);
                    String title=snapshot.title.replaceAll("[^A-Za-z0-9_-]+","-");
                    String name=(title.isEmpty()?"Crossword":title)+(mode==SubmissionPdf.Mode.SOLVER?"-puzzle.pdf":"-solution.pdf");
                    byte[] bytes=out.toByteArray();handler.post(()->exportDocument(name,"application/pdf",bytes));
                }catch(Exception e){showErrorLater("PDF could not be created: "+e.getMessage());}
            },"print-puzzle").start();
        }).setNegativeButton("Cancel",null).show();
    }

    private void backupPuzzles() {
        if(!saveNow(false)) return;
        try { exportDocument("CrosswordStudio-backup.json","application/json",ProjectBackup.encode(store.listStrict(),history)); }
        catch(Exception e){showError("Backup could not be created: "+e.getMessage());}
    }

    private void chooseBackup() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent,74);
    }


    private void rename() {
        EditText input = new EditText(this); input.setSingleLine(true); input.setText(puzzle.title); input.setSelectAllOnFocus(true); input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(100) });
        new AlertDialog.Builder(this).setTitle("Puzzle name").setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", (d,w) -> {
            String name = input.getText().toString().trim(); if (!name.isEmpty()) puzzle.title = name; puzzle.modified = System.currentTimeMillis(); saveNow(true); refreshSelection();
        }).show();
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
        int answers = 0; for (Puzzle.Entry e : puzzle.entries()) if (puzzle.locked(e)) answers++;
        int squares = RepairPlan.protectedCells(puzzle).size(), open = RepairPlan.changeableCells(puzzle).size();
        String message = "Locked: " + answers + (answers == 1 ? " answer, " : " answers, ") + squares + (squares == 1 ? " square" : " squares")
            + "\nMay change: " + open + (open == 1 ? " entered letter" : " entered letters")
            + "\nSearch: up to " + s.budgetSeconds + " seconds, " + (s.maxChanges == 1 ? "one answer at a time" : "up to two answers together");
        new AlertDialog.Builder(this).setTitle("Repair workshop").setMessage(message)
            .setPositiveButton("Find repairs", (d, w) -> findRepairs(false))
            .setNeutralButton("Locked answers", (d, w) -> protectedAnswers())
            .setNegativeButton("Repair settings", (d, w) -> showSettings()).show();
    }

    /** The lock manager: every locked answer and every complete answer that can be locked. Saving is one Undo step. */
    private void protectedAnswers() {
        List<Puzzle.Entry> list = RepairPlan.lockEntries(puzzle);
        if (list.isEmpty()) { toast("No complete answer to lock yet."); return; }
        String[] labels = new String[list.size()], words = new String[list.size()]; boolean[] checked = new boolean[list.size()];
        for (int i = 0; i < labels.length; i++) {
            Puzzle.Entry e = list.get(i); String why = RepairPlan.protection(puzzle, e);
            words[i] = puzzle.displayedWord(e);
            labels[i] = e.label() + "  " + words[i] + ("theme".equals(why) || puzzle.themeUnlocked(e) ? "  · theme" : "");
            checked[i] = why != null;
        }
        boolean[] chosenLocks = checked.clone();
        new AlertDialog.Builder(this).setTitle("Locked answers").setMultiChoiceItems(labels, chosenLocks, (d, w, on) -> chosenLocks[w] = on)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                int asked = 0; for (int i = 0; i < chosenLocks.length; i++) if (chosenLocks[i] != checked[i]) asked++;
                if (asked == 0) return;
                // A background fill may have changed a listed suggestion meanwhile: only the words shown in the list are locked.
                List<Puzzle.Entry> skipped = RepairPlan.saveLocks(puzzle.copy(), list, words, checked, chosenLocks);
                if (skipped.size() < asked) {
                    remember(); RepairPlan.saveLocks(puzzle, list, words, checked, chosenLocks);
                    if (screen.equals("grid")) refreshed(); else { flow.edited(); metadataChanged(); }
                }
                if (!skipped.isEmpty()) toast("Not locked: " + Puzzle.names(skipped) + " changed.");
            }).show();
    }

    private void findRepairs(boolean knownImpossible) {
        if (engine == null) return;
        RepairPlan.Settings s = repairSettings();
        if (RepairPlan.changeableCells(puzzle).isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Nothing repair may change").setMessage("Every entered letter is locked. Unlock an answer to let repair change it.")
                .setPositiveButton("Locked answers", (d, w) -> protectedAnswers()).setNegativeButton("Close", null).show();
            return;
        }
        final String[] base = puzzle.cells(); final TreeSet<Integer> baseProtected = RepairPlan.protectedCells(puzzle);
        JSONObject spec;
        try { spec = FillRequest.repair(puzzle, s, fill().engineOptions(puzzle, ratings), knownImpossible); }
        catch (Exception error) { showError("The repair search could not be prepared. " + error.getMessage()); return; }
        TextView progress = text("Starting…", 14, INK); progress.setPadding(dp(22), dp(8), dp(22), 0);
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Looking for repairs").setView(progress).setCancelable(false)
            .setNegativeButton("Cancel", (d, w) -> { repairRevision = -1; engine.pause(); requestFill(); }).show();
        final long[] mine = new long[1];
        mine[0] = repairRevision = engine.submitRepair(spec, (rev, result) -> {
            if (rev != repairRevision || rev != mine[0]) return;
            if (result.optBoolean("searching")) { progress.setText(repairProgress(result)); return; }
            repairRevision = -1; dialog.dismiss();
            showRepairs(result, base, baseProtected);
            requestFill();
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
            new AlertDialog.Builder(this).setTitle("No change needed").setMessage("A longer search found a complete fill that keeps every entered letter.")
                .setNegativeButton("Close", null).setPositiveButton("Show the fill", (d, w) -> {
                    if (solution == null || !Arrays.equals(puzzle.cells(), base)) { toast("The grid changed after this search. Search again."); return; }
                    String[] cells = new String[solution.length()]; for (int i = 0; i < cells.length; i++) cells[i] = solution.optString(i);
                    if (!puzzle.acceptsWitness(cells)) { toast("That fill no longer matches the grid."); return; }
                    puzzle.setWitness(cells); flow.choose(); refreshed();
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
            new AlertDialog.Builder(this).setTitle("No repair found").setMessage(why + (rejected > 0 ? "\n\n" + rejected + " result(s) failed the app's own check and were discarded." : ""))
                .setNeutralButton("Locked answers", (d, w) -> protectedAnswers()).setPositiveButton("OK", null).show();
            return;
        }
        String[] items = new String[proposals.size()];
        for (int i = 0; i < items.length; i++) {
            RepairPlan.Proposal p = proposals.get(i);
            items[i] = (i + 1) + ". " + p.summary() + "\n" + android.text.TextUtils.join("\n", p.changes) + "\nKeeps " + p.baseProtected.size() + " locked squares · complete fill checked"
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
        body.addView(text("Corner flag: changes · Corner square: locked", 12, Color.rgb(84,96,98)));
        GridView view = new GridView(this, (cell, repeat) -> { });
        view.bind(preview); view.showTrouble(new HashSet<>(p.changedCells)); view.showProtected(new HashSet<>(p.baseProtected));
        body.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(300)));
        new AlertDialog.Builder(this).setTitle("Repair " + (index + 1) + " of " + proposals.size()).setView(body)
            .setNegativeButton("Back", (d, w) -> showRepairs(result, base, baseProtected))
            .setPositiveButton("Apply repair", (d, w) -> {
                if (p.stale(puzzle)) {
                    new AlertDialog.Builder(this).setTitle("This repair is out of date").setMessage("The grid or its locked answers changed after this repair was found. Nothing was changed.")
                        .setPositiveButton("Search again", (x, y) -> findRepairs(false)).setNegativeButton("Close", null).show();
                    return;
                }
                if (!beforeChange("Before repair")) return;
                remember(); p.apply(puzzle); puzzle.reviveEntered(); flow.choose(); refreshed();
            }).show();
    }

    private void wordRatings() {
        List<String> rated = new ArrayList<>();
        for (String word : ratings.preferred()) rated.add(word);
        for (String word : ratings.discouraged()) rated.add(word);
        for (String word : ratings.excluded()) rated.add(word);
        List<String> options = new ArrayList<>(); options.add("＋ Rate a word or phrase");
        options.add("This puzzle only: " + puzzle.rejected.size() + " left out" + (puzzle.declined.isEmpty() ? "" : " · " + puzzle.declined.size() + " deleted this session"));
        for (String word : rated) options.add(word + " · " + WordRatings.label(ratings.rating(word)));
        new AlertDialog.Builder(this).setTitle("Word ratings for automatic fill").setItems(options.toArray(new String[0]), (d,w) -> {
            if (w == 0) {
                EditText input = new EditText(this); input.setSingleLine(true); input.setHint("Word or phrase");
                new AlertDialog.Builder(this).setTitle("Rate a word").setView(input).setNegativeButton("Cancel", null).setPositiveButton("Next", (x,y) -> chooseRating(input.getText().toString())).show();
            } else if (w == 1) puzzleRejections();
            else chooseRating(rated.get(w - 2));
        }).setNeutralButton("About ratings", (d,w) -> new AlertDialog.Builder(this).setTitle("Word ratings").setMessage("One list applies to automatic fill in every puzzle.\n\nPreferred answers are tried first. Discouraged answers are used only when the grid cannot be completed without them. Excluded answers are never filled automatically. Neutral removes a rating.\n\nLeaving a word out of one puzzle affects only that puzzle and never changes these ratings. Ratings never apply to answers you enter yourself.").setPositiveButton("OK", null).show()).setNegativeButton("Done", null).show();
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
            changed();
        }).setNegativeButton("Cancel", null).show();
    }

    private void wordActions(String text) {
        String word = Puzzle.normalizeWord(text);
        if (!WordRatings.valid(word)) return;
        String[] actions = { "Leave out of this puzzle", "Rate for every puzzle…" };
        new AlertDialog.Builder(this).setTitle(word).setItems(actions, (d,w) -> {
            if (w == 0) {
                remember(); puzzle.rejected.add(word); changed();
            } else chooseRating(word);
        }).setNegativeButton("Cancel", null).show();
    }

    /**
     * This puzzle only: words left out of this puzzle (saved with it) and words removed with Delete
     * word (declined until the puzzle is closed, never saved). Either can be allowed again; neither
     * is a rating.
     */
    private void puzzleRejections() {
        final List<String> left = new ArrayList<>(puzzle.rejected); java.util.Collections.sort(left);
        final List<String> declined = new ArrayList<>(puzzle.declined);
        if (left.isEmpty() && declined.isEmpty()) { new AlertDialog.Builder(this).setTitle("This puzzle only").setMessage("No words are left out of this puzzle.").setPositiveButton("OK", null).show(); return; }
        List<String> options = new ArrayList<>();
        for (String word : left) options.add(word + " · left out");
        for (String word : declined) options.add(word + " · deleted this session");
        new AlertDialog.Builder(this).setTitle("Allow again in this puzzle").setItems(options.toArray(new String[0]), (d,w) -> {
            remember();
            if (w < left.size()) puzzle.rejected.remove(left.get(w)); else puzzle.declined.remove(declined.get(w - left.size()));
            refreshed();
        }).setNegativeButton("Done", null).show();
    }

    /** Opening, restoring or creating a puzzle never touches the global ratings. */
    private void opened(Puzzle p) {
        p.legacyBans.clear();
        p.suggestion = null;
        // Nothing found for the previous puzzle applies to this one.
        flow.reset();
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

    /** Saves the puzzle. A successful save is no longer announced; `announce` is kept so the callers stay unchanged. */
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
                puzzle = next; scheduledPuzzle = ""; edits.clear();
                buildUi(); requestFill(); scheduleHistory();
            }
        }).show();
    }

    private void export(boolean ipuz) {
        try {
            String data = (ipuz ? ProjectStore.ipuz(puzzle) : ProjectStore.encode(puzzle)).toString(2);
            String name = puzzle.title.replaceAll("[^A-Za-z0-9_-]+", "-") + (ipuz ? ".ipuz" : ".crossword.json");
            exportDocument(name, "application/json", data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception error) { showError(error.getMessage() == null ? "The project could not be prepared for export." : error.getMessage()); }
    }

    // Returning from DocumentsUI resumes the grid solver and gives it a new revision.
    // Capture the Autoclue stale guard after that resume, even for an already-completed grid.
    private void reopenClueSource() {
        if(!reopenClueFile || background || destroyed) return;
        reopenClueFile=false;
        if(puzzle.id.equals(clueFilePuzzle)) {
            Puzzle.Entry selected=null;
            for(Puzzle.Entry e:puzzle.entries()) if(e.key().equals(clueFileEntry)) selected=e;
            if(clueFileEntry==null || selected!=null) autoclue(selected);
        }
        clueFilePuzzle=null; clueFileEntry=null;
    }

    private void setClueFile(String uri) {
        android.content.SharedPreferences prefs=getSharedPreferences("studio",0);
        String previous=prefs.getString(AutoclueDialog.FILE_PREF,"");
        prefs.edit().putString(AutoclueDialog.FILE_PREF,uri).apply();
        if(!previous.isEmpty() && !previous.equals(uri)) {
            try { getContentResolver().releasePersistableUriPermission(Uri.parse(previous),Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch(SecurityException ignored) { /* The document provider already revoked the grant. */ }
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            if (request == 72) pendingExport().delete();
            return;
        }
        Uri uri = data.getData();
        try {
            if(request==CHOOSE_CLUEDATA) {
                if(!"content".equals(uri.getScheme())) { toast("Choose a local document."); return; }
                getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                setClueFile(uri.toString());
                reopenClueFile=true;
                handler.post(this::reopenClueSource);
            } else if (request == 72) {
                finishExport(uri);
            } else if (request == 74) {
                if(!saveNow(false)) return;
                byte[] bytes;
                try(InputStream input=getContentResolver().openInputStream(uri)) { if(input==null) throw new IOException("Cannot open backup.");bytes=ProjectStore.readBytes(input,ProjectBackup.LIMIT); }
                List<ProjectBackup.Project> projects=ProjectBackup.decode(bytes);
                new AlertDialog.Builder(this).setTitle("Restore puzzles as copies?").setMessage("Import "+projects.size()+" saved puzzle(s) and their checkpoints. Existing puzzles will not be replaced.").setNegativeButton("Cancel",null).setPositiveButton("Restore",(dialog,which)->{
                    try { ProjectBackup.restore(projects,store,history);toast("Restored "+projects.size()+" puzzles as copies.");showProjects(); }
                    catch(Exception e){showError("Restore failed: "+e.getMessage());}
                }).show();
            } else if (request == 71) {
                Puzzle imported;
                try (InputStream input = getContentResolver().openInputStream(uri)) { if (input == null) throw new IllegalArgumentException("The file could not be opened."); byte[] raw = ProjectStore.readBytes(input, ProjectStore.FILE_LIMIT); if (raw.length >= 14 && "ACROSS&DOWN".equals(new String(raw, 2, 11, StandardCharsets.US_ASCII))) imported = SubmissionBridge.toPuzzle(PuzFormat.decode(raw)); else imported = ProjectStore.importFile(new JSONObject(new String(raw, StandardCharsets.UTF_8).replace("\ufeff", ""))); }
                if (!saveNow(false)) return;
                imported.id = UUID.randomUUID().toString();
                // A project's old ban list is honored for that puzzle only; it never changes the global ratings.
                for (String word : imported.legacyBans) if (ratings.rating(word) != WordRatings.Rating.EXCLUDED && WordRatings.valid(word)) imported.rejected.add(word);
                opened(imported);
                puzzle = imported; edits.clear(); grid.resetZoom(); changed();
            }
        } catch (Exception error) { showError(error.getMessage() == null ? "The file operation could not be completed." : error.getMessage()); }
    }

    /**
     * How to use: one short section per task, true to the 1.1 screens. The explanations taken off
     * the screens themselves live here. Nothing in it depends on a color, because Appearance can
     * change every color. docs/QUICK-START.md says the same things; change both together.
     */
    private void help() {
        String[][] parts = {
            { "Type", "Tap a square and type. Tap it again to switch direction. ■ / □ changes a block. Bold letters are yours: typed, chosen or kept. Regular letters are the suggested fill and change as you edit. Long-press a square for its answer's actions." },
            { "Locks", "Only a lock protects an answer. Typed and kept letters are not protected: a search may replace them. Select a complete answer and tap the padlock to lock or unlock it. Locked squares show a small padlock. Theme answers start locked. Changing or deleting a locked answer asks to unlock it first." },
            { "Status row", "Above the grid: fill state, Pangram (letters used of 26), Repeats and Repair. Tap one for detail. Repair looks for the smallest change to your unlocked letters that lets the grid fill. Nothing changes until you apply one." },
            { "Fill", "The grid fills in the background. New fill looks for a different complete fill: every unlocked letter may change, and Undo brings the earlier fill back. Menu > Fill & repair adds Deep search (several minutes, with Stop), Improve fill, Improve around this square and Alternative fills. Your fill stays until you accept another." },
            { "Keep and delete", "Keep word accepts the answer and advances. Fill missing keeps the letters on screen. Delete word, or a long press on ⌫, clears the selected answer in one Undo step and keeps that word out of later fills until you close the puzzle." },
            { "Words and ratings", "Words lists what fits the selected answer. ✓ marks a word from a checked complete fill. Long-press a word to leave it out of this puzzle or to rate it for every puzzle: Preferred is tried first, Discouraged only when needed, Excluded never. Ratings apply to automatic fill, not to what you type." },
            { "Required words", "Menu > Construction > Required words. List the answers the puzzle must contain, then choose Anywhere, Symmetric or Spread out. Each result is a checked complete fill, and nothing changes until you apply one. While a word is on the list, every later search keeps it." },
            { "Repeats", "A clear repeat is one word used twice: SET with SETS, ICE CREAM with ICE CUBE. A possible repeat is only worth a look. On the grid a solid bar under the letters marks a clear repeat, a dashed bar a possible one. In Puzzle quality, Allow in this puzzle accepts a repeat on purpose and Dismiss hides a possible one. Settings lists the repeats you allowed." },
            { "Word lists", "Each puzzle has its own word list, in Settings: Curated (reviewed expressions and widely used words), Familiar (whole tokens and reviewed expressions), Clean (source entries rated 50 and above) or Broader (40 and above)." },
            { "Requirements", "Pangram and Repeated words are your own standards, each Off, Prefer or Require. A fill that misses one is still shown, labeled. Rare letters is a preference among fills that meet them. A double pangram needs two of every letter, and few grids allow it." },
            { "Search settings", "Advanced scoring tries the best-rated answers first; Standard is the original scoring. Quick stops at the first fill that meets your requirements, Balanced then keeps the best fill found briefly, Best quality searches longer. A row named This puzzle overrides the setting for the open puzzle only. Legacy / fast sets every puzzle to the 0.4.1 search." },
            { "Layout gallery", "Menu > Puzzles > Layout gallery opens on the layouts verified to fill. The mark on a card is the result of a fill test with the puzzle's word list: ✓ All 26 letters · no repeats, ✓ Fills (with what it misses), ✓ Starter fill (a catalog fill, not tested with this word list), × No fill exists, ? No fill found or ? Not tested. A test result is not a guarantee. Show all lists every layout. Filters and sort narrows the list." },
            { "Themes", "Menu > Construction > Theme workshop / word placement places theme answers in preset layouts, in the current grid or in new layouts built around them. Only checked fills are offered. Ask AI proposes themes through your own gateway; the solver still checks placement and fill." },
            { "Clues", "Clues opens the view you used last. One clue shows one answer with its drafts and clue history. All clues is a list you edit in place, with filters and search. Both edit the same clues. When an answer changes, its old clue is kept for review." },
            { "NYT clue references", "Off until you switch them on in Settings. A lookup is an HTTPS request to Crosshare that carries the answer and nothing else from the puzzle: no draft clues, no grid. The five most used NYT clues show first; More lists the rest. XWord Info opens in your browser." },
            { "Puzzle quality", "Menu > Clues & review > Puzzle quality reviews six areas: grid and structure, pangram and rare letters, repeats, fill quality and crossings, clues, publisher and submission. Tap an area to open it. Passed checks stay folded. Each finding is labeled Fact, Your rule, Heuristic or Publisher." },
            { "Test solve and submission", "Test solve uses a separate copy: your letters, clues and history are not changed. Submission suite / PDF / PUZ checks the chosen publisher's requirements and prepares files to save. The ZIP holds the crossword file, an editor review PDF, a cover-message draft and a checklist. Nothing is sent to a publisher." },
            { "Saving and export", "Changes save automatically. Puzzle history keeps checkpoints to preview, pin and restore. Undo and Redo cover letters, blocks, locks and applied fills in this session. Export project keeps everything, locks included. Export IPUZ writes the answer grid. Import reads a project, IPUZ or PUZ file." },
            { "Appearance", "Menu > Settings & help > Appearance sets colors and sizes for the grid, the keys and the clue screens. Standard and High contrast are presets." },
            { "Internet", "Filling works offline. The app goes online only for clue history and Ask AI, when you ask or after you switch a lookup on. Optional vocabulary tracking stays on this device." },
        };
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
        for (String[] part : parts) {
            if (text.length() > 0) text.append("\n\n");
            int from = text.length(); text.append(part[0]);
            text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), from, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append("\n").append(part[1]);
        }
        text.append("\n\nCrossword Studio ").append(versionName());
        ScrollView scroll = new ScrollView(this); TextView body = text("", 14, INK); body.setText(text); body.setPadding(dp(20),dp(8),dp(20),dp(12)); scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("How to use").setView(scroll).setPositiveButton("Done", null).show();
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
            + "CURATED VOCABULARY\nComputed on your device from the sources above and an original list of removed and restored answers, dedicated to CC0 1.0. No merged word list is distributed.\n\n"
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
        if (code == KeyEvent.KEYCODE_ENTER) { requestFill(); return true; }
        int unicode = event.getUnicodeChar(); char letter = Character.toUpperCase((char) unicode);
        if (letter >= 'A' && letter <= 'Z' && !event.isCtrlPressed() && !event.isAltPressed()) { enterLetter(letter); return true; }
        if (unicode == '.' || unicode == '#') { toggleBlock(); return true; }
        return super.onKeyDown(code,event);
    }

    @Override protected void onPause() { super.onPause(); if (displaySettings()) settingsPaused = true; if (solveView != null && screen.equals("solve")) solveView.saveNow(); background = true; saveNow(false); handler.removeCallbacks(historyTick); if (themeView != null) themeView.pauseSearch(); if (requiredView != null) requiredView.pauseSearch(); if (engine != null) engine.pause(); }
    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        // The authoring screens remeasure naturally. Keep their fields, dialogs,
        // in-flight exports and AI callbacks attached to the same live views.
        if (screen.equals("grid")) { buildUi(); requestFill(); }
    }
    @Override protected void onPostResume() { super.onPostResume(); reopenClueSource(); }
    @Override protected void onResume() { super.onResume(); if (background) { background = false; saveNow(false); requestFill(); } }
    @Override public void onBackPressed() {
        if (screen.equals("solve") && solveView != null) { solveView.saveNow(); solveView = null; }
        if (screen.equals("appearance")) { showSettings(); return; }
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
