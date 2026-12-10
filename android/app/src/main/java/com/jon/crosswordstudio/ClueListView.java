package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * All clues on one screen: one row per answer with its clue in an inline field. It edits the same
 * Puzzle.Clue records as the individual clue workshop (keyed by Entry.key()), saves as you type, and
 * never marks a clue for a changed answer as current on its own. The host pauses automatic fill while
 * this screen is open, so an answer cannot change underneath a clue being written.
 *
 * Row density, text size, padding and row height come from {@link ClueAppearance} (app-level
 * preferences); the density button changes the density at once and saves it. With the separate
 * reference setting on, one line above the navigation shows the most used NYT-marked historical
 * clues for the selected row only: one answer at a time, never the whole grid.
 */
public final class ClueListView extends LinearLayout {
    public interface Host {
        Puzzle getPuzzle();
        void onClueChanged();
        void onReturnToGrid();
        void autoclue();
        /** Opens the individual clue workshop on this entry. */
        void openEntry(Puzzle.Entry entry);
    }

    static final String[] FILTERS = {"All clues", "Across", "Down", "Unfinished", "Needs review", "Theme entries"};
    /** The filter last used, kept with the app's other view preferences. */
    static final String FILTER_KEY = "clueListFilter";
    // The header bar keeps the app's own colors; everything drawn on the page follows Appearance (clue and review views).
    private static final int BAR = 0xff132d32;
    private final Appearance colors = Appearance.of(getContext());
    private final int INK = colors.clueText, PAPER = colors.clueBackground, TEAL = colors.clueTint(0xff16736b), MUTED = colors.clueTint(0xff546569), AMBER = colors.clueTint(0xff855b14);
    private static final int WHITE = 0xffffffff, SOFT = 0xffbfd5d0;
    private final int SELECTED = Appearance.wash(TEAL, 0x24), HAIRLINE = Appearance.wash(INK, 0x26), HINT = Appearance.wash(MUTED, 0x99);
    private static final int REFERENCE_ITEM = 10, SPACING_ITEM = 11;
    /** Lines of a long clue shown before its field scrolls. */
    static final int MAX_LINES = 6;
    private final Host host;
    private final SharedPreferences prefs;
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final TextView progress, acrossHeading, downHeading, referenceLine;
    private final LinearLayout empty;
    private final EditText search;
    private final Spinner picker;
    private final Button densityButton, draftsButton;
    private final List<Row> all = new ArrayList<>();
    private final ReferenceLookup.Listener referenceListener = new ReferenceLookup.Listener() {
        @Override public void update(ReferenceLookup.Result result) {
            Row row = referenceRow;
            if (references && row != null && result.answer.equals(host.getPuzzle().displayedWord(row.entry))) showReference(row, result);
        }
    };
    private ClueAppearance look;
    private int filter, answerWidth;
    private boolean loading, references;
    private Row marked, referenceRow;
    private ReferenceLookup.State referenceState = ReferenceLookup.State.OFF;

    public ClueListView(Context context, Host host, int initialFilter) {
        super(context); this.host = host; prefs = context.getSharedPreferences(ReferenceTools.PREFS, 0);
        filter = Math.max(0, Math.min(FILTERS.length - 1, initialFilter)); look = ClueAppearance.from(prefs.getAll());
        references = prefs.getBoolean(ReferenceTools.LIST, false);
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);

        LinearLayout header = row(); header.setPadding(dp(6), 0, dp(6), 0); header.setBackgroundColor(BAR); header.setMinimumHeight(dp(ClueAppearance.HEADER_DP));
        Button back = button("‹ Grid", host::onReturnToGrid); back.setTextColor(WHITE); back.setContentDescription("Back to the grid");
        back.setMinWidth(dp(56)); back.setMinimumWidth(dp(56)); header.addView(back, new LayoutParams(-2, dp(ClueAppearance.HEADER_DP)));
        // Up to three short lines on a narrow phone or at a large font, so the counts are not cut off.
        progress = label("", 13, SOFT); progress.setMaxLines(3); progress.setEllipsize(TextUtils.TruncateAt.END); progress.setIncludeFontPadding(false); progress.setPadding(dp(4), 0, dp(4), 0);
        header.addView(progress, new LayoutParams(0, -2, 1));
        Button auto=button("Autoclue",host::autoclue); auto.setTextColor(WHITE); header.addView(auto,new LayoutParams(-2,dp(ClueAppearance.HEADER_DP)));
        header.addView(viewSwitch(context, true, () -> { Puzzle.Entry e = focusedEntry(); host.openEntry(e != null ? e : firstEntry()); })); addView(header);

        LinearLayout tools = row(); tools.setPadding(dp(6), 0, dp(6), 0);
        picker = new Spinner(context);
        ArrayAdapter<String> a = new ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, FILTERS) {
            @Override public View getView(int position, View convert, ViewGroup parent) {
                View v = super.getView(position, convert, parent);
                if (v instanceof TextView) { TextView t = (TextView) v; t.setTextSize(14); t.setTextColor(INK); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(dp(4), 0, 0, 0); }
                return v;
            }
        };
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); picker.setAdapter(a); picker.setSelection(filter, false); picker.setContentDescription("Show clues");
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
                if (position == filter) return;
                filter = position; prefs.edit().putInt(FILTER_KEY, filter).apply(); applyFilter();
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        tools.addView(picker, new LayoutParams(0, dp(ClueAppearance.TOOLS_DP), 1.1f));
        // One word, so the hint is whole on a 360 dp phone and beside the Drafts button; the description says what is searched.
        search = new EditText(context); search.setHint("Search"); search.setTextSize(14); search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT); search.setContentDescription("Search answers and clues"); search.setPadding(dp(6), 0, dp(6), 0);
        search.addTextChangedListener(new Watcher(s -> applyFilter()));
        tools.addView(search, new LayoutParams(0, dp(ClueAppearance.TOOLS_DP), 1.3f));
        draftsButton = button("Drafts", this::showDrafts); draftsButton.setVisibility(GONE);
        tools.addView(draftsButton, new LayoutParams(-2, dp(ClueAppearance.TOOLS_DP)));
        densityButton = button("", this::showViewOptions);
        tools.addView(densityButton, new LayoutParams(-2, dp(ClueAppearance.TOOLS_DP))); addView(tools);

        scroll = new ScrollView(context); rows = new LinearLayout(context); rows.setOrientation(VERTICAL); rows.setPadding(dp(6), 0, dp(6), dp(6));
        GradientDrawable hairline = new GradientDrawable(); hairline.setColor(HAIRLINE); hairline.setSize(1, 1);
        rows.setDividerDrawable(hairline); rows.setShowDividers(SHOW_DIVIDER_MIDDLE);
        scroll.addView(rows); addView(scroll, new LayoutParams(-1, 0, 1));
        acrossHeading = heading("Across"); downHeading = heading("Down");
        empty = row(); empty.setPadding(dp(4), dp(8), dp(4), dp(8));
        empty.addView(label("No clues match.", 14, MUTED), new LayoutParams(0, -2, 1));
        empty.addView(button("Show all", () -> { search.setText(""); picker.setSelection(0); if (filter != 0) { filter = 0; prefs.edit().putInt(FILTER_KEY, 0).apply(); } applyFilter(); }), new LayoutParams(-2, dp(40)));

        referenceLine = label("", 13, INK); referenceLine.setSingleLine(true); referenceLine.setEllipsize(TextUtils.TruncateAt.END);
        referenceLine.setGravity(Gravity.CENTER_VERTICAL); referenceLine.setPadding(dp(10), 0, dp(10), 0); referenceLine.setMinHeight(dp(ClueAppearance.REFERENCE_DP));
        referenceLine.setBackgroundColor(0xffe3ede9); referenceLine.setOnClickListener(v -> openReference());
        referenceLine.setVisibility(references ? VISIBLE : GONE); addView(referenceLine, new LayoutParams(-1, -2));

        LinearLayout nav = row(); nav.setPadding(dp(6), 0, dp(6), 0);
        nav.addView(button("‹ Previous", () -> move(-1)), new LayoutParams(0, dp(ClueAppearance.NAV_DP), 1));
        nav.addView(button("Next unfinished", this::nextUnfinished), new LayoutParams(0, dp(ClueAppearance.NAV_DP), 1.3f));
        nav.addView(button("Next ›", () -> move(1)), new LayoutParams(0, dp(ClueAppearance.NAV_DP), 1)); addView(nav);
        build();
    }

    public int filter() { return filter; }
    /** The density in use: "dense", "normal" or "roomy". */
    public String density() { return look.density; }

    /**
     * The same two-part switch in the header of both clue views, so each view is one tap from the
     * other. The view on screen is the filled part.
     */
    static LinearLayout viewSwitch(Context context, boolean allClues, final Runnable other) {
        float density = context.getResources().getDisplayMetrics().density;
        int radius = Math.round(6 * density), inset = Math.round(8 * density);
        LinearLayout box = new LinearLayout(context); box.setOrientation(HORIZONTAL);
        for (int i = 0; i < 2; i++) {
            boolean all = i == 1, current = all == allClues;
            Button part = new Button(context); part.setText(all ? "All clues" : "One clue"); part.setAllCaps(false); part.setTextSize(13);
            part.setTypeface(null, current ? Typeface.BOLD : Typeface.NORMAL); part.setTextColor(current ? BAR : WHITE);
            part.setMinWidth(0); part.setMinimumWidth(0); part.setMinHeight(0); part.setMinimumHeight(0); part.setStateListAnimator(null);
            GradientDrawable shape = new GradientDrawable(); shape.setColor(current ? WHITE : 0x00000000); shape.setStroke(Math.max(1, Math.round(density)), SOFT);
            float left = all ? 0 : radius, right = all ? radius : 0;
            shape.setCornerRadii(new float[] { left, left, right, right, right, right, left, left });
            // The touch target is the full header height; the drawn part is inset. A view takes its
            // padding from its background, so the padding is set after it.
            part.setBackground(new InsetDrawable(shape, 0, inset, 0, inset));
            part.setPadding(Math.round(10 * density), 0, Math.round(10 * density), 0);
            part.setContentDescription(all ? (current ? "All clues, shown" : "Show all clues") : (current ? "One clue at a time, shown" : "Show one clue at a time"));
            part.setSelected(current);
            if (current) part.setClickable(false); else part.setOnClickListener(v -> other.run());
            box.addView(part, new LayoutParams(-2, Math.round(ClueAppearance.HEADER_DP * density)));
        }
        return box;
    }

    private void build() {
        Puzzle p = host.getPuzzle(); loading = true; rows.removeAllViews(); all.clear();
        answerWidth = dp(128);
        List<Puzzle.Entry> entries = p.entries();
        for (boolean across : new boolean[] { true, false }) {
            rows.addView(across ? acrossHeading : downHeading);
            for (Puzzle.Entry e : entries) if (e.across == across) { Row r = new Row(e); all.add(r); rows.addView(r.view); }
        }
        rows.addView(empty);
        loading = false; refreshAll(); restyle(); applyFilter();
        // Bring the current answer into view, without opening the keyboard.
        Puzzle.Entry selected = p.selectedEntry();
        if (selected != null) for (final Row r : all) if (r.entry.key().equals(selected.key())) { mark(r); reference(r); scroll.post(() -> scroll.scrollTo(0, Math.max(0, r.view.getTop() - dp(40)))); break; }
    }

    private final class Row {
        final Puzzle.Entry entry; final LinearLayout view, line; final TextView answer; final EditText clue;
        LinearLayout notes; TextView status; Button accept;
        String shownAnswer = "", shownStatus = "";
        Row(Puzzle.Entry e) {
            entry = e; Puzzle p = host.getPuzzle();
            view = new LinearLayout(getContext()); view.setOrientation(VERTICAL);
            // Answer and clue share a text baseline; each is at least the row height, so a tap anywhere in the row lands on one of them.
            line = new LinearLayout(getContext()); line.setOrientation(HORIZONTAL);
            answer = label("", 14, INK); answer.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); answer.setIncludeFontPadding(false); answer.setClickable(true);
            // The status mark is drawn from a symbol font whose line is taller than the text font's. Left
            // to itself that makes the answer, and with it the row, taller than the row height asks for.
            answer.setFallbackLineSpacing(false);
            answer.setBackgroundResource(android.R.drawable.list_selector_background);
            answer.setOnClickListener(v -> host.openEntry(entry));
            line.addView(answer, new LayoutParams(answerWidth, -2));
            clue = new EditText(getContext()); clue.setBackground(null); clue.setIncludeFontPadding(false); clue.setTextColor(INK); clue.setHintTextColor(HINT);
            clue.setHint("Clue");
            clue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            clue.setHorizontallyScrolling(false); clue.setMaxLines(MAX_LINES); clue.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            clue.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2000) }); clue.setContentDescription("Clue for " + e.label());
            Puzzle.Clue c = p.clue(e); clue.setText(c == null ? "" : c.text);
            clue.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_NEXT) { move(1); return true; } return false; });
            clue.setOnFocusChangeListener((v, focused) -> {
                if (!focused) return;
                Puzzle q = host.getPuzzle(); q.selected = entry.cells[0]; q.across = entry.across; mark(Row.this); reference(Row.this);
            });
            clue.addTextChangedListener(new Watcher(text -> {
                if (loading) return;
                Puzzle q = host.getPuzzle(); Puzzle.Clue prior = q.clue(entry);
                // Same rule as the individual workshop: a changed answer never silently acquires an old clue.
                String signature = prior == null || prior.text.trim().isEmpty() ? q.displayedWord(entry) : prior.answer;
                q.setClue(entry, text, signature); host.onClueChanged(); refreshAll();
            }));
            line.addView(clue, new LayoutParams(0, -2, 1)); view.addView(line);
            // A tap beside a short clue, next to an answer that wraps, still reaches the clue. The line
            // itself is not a stop for keyboard focus or a screen reader; its two parts are.
            line.setOnClickListener(v -> focus(Row.this));
            line.setFocusable(false); line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void style() {
            answer.setTextSize(look.fontSp); clue.setTextSize(look.fontSp);
            Paint.FontMetricsInt metrics = clue.getPaint().getFontMetricsInt(); int text = metrics.descent - metrics.ascent;
            // Center one line of text in the least row height; never less than the padding.
            int space = look.spacePx(getResources().getDisplayMetrics().density, text);
            answer.setPadding(dp(4), space, dp(4), space); clue.setPadding(dp(4), space, dp(6), space);
            if (status != null) status.setTextSize(Math.max(11, look.fontSp - 2));
        }
        void refresh(Map<String, List<String>> wording) {
            Puzzle p = host.getPuzzle(); Puzzle.Clue c = p.clue(entry);
            StringBuilder shown = new StringBuilder();
            for (int cell : entry.cells) { String t = p.displayedToken(cell); shown.append(t.trim().isEmpty() ? "·" : t.length() > 1 ? "[" + t + "]" : t); }
            boolean written = c != null && !c.text.trim().isEmpty(), review = written && p.clueNeedsReview(entry), whole = complete(p, entry);
            String text = (written ? review ? "! " : "✓ " : "○ ") + entry.number + (entry.across ? "A " : "D ") + shown;
            if (!text.equals(shownAnswer)) {
                shownAnswer = text; SpannableString marked = new SpannableString(text);
                marked.setSpan(new ForegroundColorSpan(review ? AMBER : written ? TEAL : MUTED), 0, 1, 0); answer.setText(marked);
                answer.setContentDescription(entry.label() + ", " + (whole ? p.displayedWord(entry) : "answer incomplete") + ", "
                    + (written ? review ? "clue needs review" : "clue written" : "no clue") + ". Opens the clue workshop.");
            }
            List<String> found = new ArrayList<>();
            if (review) found.add("Review: written for " + c.answer.replace(' ', '·') + ".");
            if (written) {
                if (c.historical()) found.add("Historical" + (c.historyDay>=0 && c.historyDay<6 ? " · "+Autoclue.DAYS[c.historyDay] : "") + " · "+c.historyYear);
                List<String> same = wording.get(normal(c.text));
                if (same != null && same.size() > 1) { List<String> others = new ArrayList<>(same); others.remove(entry.label()); found.add("Same wording as " + String.join(", ", others) + "."); }
                String word = p.displayedWord(entry);
                if (word.length() >= 4 && !word.contains(" ") && c.text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "").contains(word)) found.add("The clue contains its answer.");
            }
            String note = String.join(" ", found); boolean acceptable = review && whole;
            if (note.isEmpty() && !acceptable) { if (notes != null) notes.setVisibility(GONE); shownStatus = ""; return; }
            if (notes == null) {
                // Most rows never need this second line, so it is built on first use.
                notes = row(); notes.setPadding(dp(4), 0, dp(4), dp(2));
                status = label("", Math.max(11, look.fontSp - 2), AMBER); notes.addView(status, new LayoutParams(0, -2, 1));
                accept = button("Use for current answer", () -> {
                    Puzzle q = host.getPuzzle();
                    if (!complete(q, entry)) return;
                    q.setClue(entry, clue.getText().toString(), q.displayedWord(entry)); host.onClueChanged(); refreshAll();
                });
                accept.setContentDescription("Use this clue for the current answer of " + entry.label());
                notes.addView(accept, new LayoutParams(-2, dp(32))); view.addView(notes);
            }
            if (!note.equals(shownStatus)) { shownStatus = note; status.setText(note); }
            status.setVisibility(note.isEmpty() ? INVISIBLE : VISIBLE); accept.setVisibility(acceptable ? VISIBLE : GONE); notes.setVisibility(VISIBLE);
        }
        boolean matches(String query, Set<String> theme) {
            Puzzle p = host.getPuzzle(); Puzzle.Clue c = p.clue(entry);
            boolean written = c != null && !c.text.trim().isEmpty();
            switch (filter) {
                case 1: if (!entry.across) return false; break;
                case 2: if (entry.across) return false; break;
                case 3: if (written && !p.clueNeedsReview(entry)) return false; break;
                case 4: if (!written || !p.clueNeedsReview(entry)) return false; break;
                case 5: if (!theme.contains(p.displayedWord(entry))) return false; break;
                default: break;
            }
            if (query.isEmpty()) return true;
            return p.displayedWord(entry).contains(query.toUpperCase(Locale.ROOT)) || written && c.text.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))
                || (entry.number + (entry.across ? "a" : "d")).equalsIgnoreCase(query);
        }
    }

    private void refreshAll() {
        Puzzle p = host.getPuzzle(); Map<String, List<String>> wording = new HashMap<>(); int written = 0, review = 0;
        for (Row r : all) {
            Puzzle.Clue c = p.clue(r.entry);
            if (c != null && !c.text.trim().isEmpty()) {
                written++; if (p.clueNeedsReview(r.entry)) review++;
                wording.computeIfAbsent(normal(c.text), k -> new ArrayList<>()).add(r.entry.label());
            }
        }
        for (Row r : all) r.refresh(wording);
        Set<String> active = new HashSet<>(); for (Row r : all) active.add(r.entry.key());
        int retained = 0; for (Map.Entry<String, Puzzle.Clue> c : p.clues.entrySet()) if (!active.contains(c.getKey()) && !c.getValue().text.trim().isEmpty()) retained++;
        String summary = written + "/" + all.size() + " written" + (review > 0 ? " · " + review + " to review" : "");
        if (!summary.contentEquals(progress.getText())) {
            progress.setText(summary);
            progress.setContentDescription(written + " of " + all.size() + " clues written, " + (all.size() - written) + " missing, " + review + " to review");
        }
        String drafts = "Drafts (" + retained + ")";
        if (!drafts.contentEquals(draftsButton.getText())) {
            draftsButton.setText(drafts);
            draftsButton.setContentDescription(retained + (retained == 1 ? " draft" : " drafts") + " kept from earlier grid layouts");
        }
        draftsButton.setVisibility(retained > 0 ? VISIBLE : GONE);
    }

    private void applyFilter() {
        Puzzle p = host.getPuzzle(); String q = search.getText().toString().trim(); Set<String> theme = new HashSet<>();
        for (Puzzle.ThemeWord w : p.themeWords) theme.add(Puzzle.normalizeWord(w.answer));
        boolean across = false, down = false;
        for (Row r : all) {
            boolean on = r.matches(q, theme); r.view.setVisibility(on ? VISIBLE : GONE);
            if (on) { if (r.entry.across) across = true; else down = true; }
        }
        acrossHeading.setVisibility(across ? VISIBLE : GONE); downHeading.setVisibility(down ? VISIBLE : GONE);
        empty.setVisibility(across || down ? GONE : VISIBLE);
    }

    /** Applies the stored appearance to every row. */
    private void restyle() {
        look = ClueAppearance.from(prefs.getAll());
        for (Row r : all) r.style();
        densityButton.setText(ClueAppearance.label(look.density) + " ▾");
        densityButton.setContentDescription("Row density: " + ClueAppearance.label(look.density) + ". Change the density, the text and spacing, or the reference line.");
        sizeColumns();
    }

    /**
     * The answer column is as wide as nine answers in ten need, between about a quarter and two
     * fifths of the row, so the clue column gets the rest. A longer answer keeps its one line by
     * taking the room it needs in its own row, where its clue starts further right; an answer
     * that would need more than two fifths of the row wraps.
     */
    private void sizeColumns() {
        if (all.isEmpty()) return;
        int width = (rows.getWidth() > 0 ? rows.getWidth() : getResources().getDisplayMetrics().widthPixels) - rows.getPaddingLeft() - rows.getPaddingRight();
        if (width <= 0) return;
        int[] lengths = new int[all.size()]; for (int i = 0; i < lengths.length; i++) lengths[i] = all.get(i).shownAnswer.length();
        Arrays.sort(lengths); int letters = lengths[Math.min(lengths.length - 1, lengths.length * 9 / 10)];
        TextView sample = all.get(0).answer; Paint paint = sample.getPaint();
        int pad = sample.getPaddingLeft() + sample.getPaddingRight(), most = width * 42 / 100;
        int wanted = (int) Math.ceil(paint.measureText("M") * (letters + 0.5f)) + pad;
        answerWidth = Math.max(width * 26 / 100, Math.min(most, wanted));
        // The mark changes as a clue is written; room for the widest keeps a row from wrapping while it is typed in.
        float mark = Math.max(paint.measureText("✓"), Math.max(paint.measureText("○"), paint.measureText("!")));
        for (Row r : all) {
            String label = r.shownAnswer; int next = answerWidth;
            if (!label.isEmpty()) {
                int own = (int) Math.ceil(mark + paint.measureText(label, 1, label.length())) + pad + 2;
                // Too long for one line: it wraps after its number, with room for the answer itself where the row allows.
                if (own > most) own = Math.min(most, (int) Math.ceil(paint.measureText(label, label.lastIndexOf(' ') + 1, label.length())) + pad + 2);
                next = Math.max(answerWidth, own);
            }
            ViewGroup.LayoutParams lp = r.answer.getLayoutParams();
            if (lp.width != next) { lp.width = next; r.answer.setLayoutParams(lp); }
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw) post(this::sizeColumns);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        ReferenceTools.lookup(getContext()).release(ReferenceTools.ROWS, referenceListener);
    }

    /** Density and the reference line: the two choices about how this list looks. */
    private void showViewOptions() {
        PopupMenu menu = new PopupMenu(getContext(), densityButton);
        for (int i = 0; i < ClueAppearance.DENSITIES.length; i++) menu.getMenu().add(1, i, i, ClueAppearance.label(ClueAppearance.DENSITIES[i]));
        menu.getMenu().setGroupCheckable(1, true, true);
        for (int i = 0; i < ClueAppearance.DENSITIES.length; i++) if (ClueAppearance.DENSITIES[i].equals(look.density)) menu.getMenu().findItem(i).setChecked(true);
        menu.getMenu().add(2, SPACING_ITEM, SPACING_ITEM, "Text and spacing…");
        menu.getMenu().add(2, REFERENCE_ITEM, REFERENCE_ITEM, "NYT reference line").setCheckable(true).setChecked(references);
        menu.setOnMenuItemClickListener((MenuItem item) -> {
            if (item.getItemId() == REFERENCE_ITEM) { ReferenceTools.setAutomatic(getContext(), ReferenceTools.LIST, !references, this::referencesChanged); return true; }
            if (item.getItemId() == SPACING_ITEM) { showSpacing(); return true; }
            if (item.getItemId() >= 0 && item.getItemId() < ClueAppearance.DENSITIES.length) setDensity(ClueAppearance.DENSITIES[item.getItemId()]);
            return true;
        });
        menu.show();
    }

    private void setDensity(String density) {
        // The chosen density's own spacing replaces any custom spacing; a custom text size stays.
        SharedPreferences.Editor edit = prefs.edit().putString(ClueAppearance.DENSITY, density);
        for (String key : ClueAppearance.SPACING_KEYS) edit.remove(key);
        edit.apply();
        restyleInPlace();
    }

    /** Restyles every row and keeps the row being worked on where it was. */
    private void restyleInPlace() {
        final Row anchor = focusedRow() != null ? focusedRow() : marked;
        restyle();
        if (anchor != null) scroll.post(() -> scroll.scrollTo(0, Math.max(0, anchor.view.getTop() - dp(40))));
    }

    /**
     * Text size, row padding and least row height, each inside its range. Every step is saved and
     * shows at once in the list behind. Reset returns the three to the chosen density.
     */
    private void showSpacing() {
        LinearLayout body = new LinearLayout(getContext()); body.setOrientation(VERTICAL); body.setPadding(dp(20), dp(4), dp(12), 0);
        final List<Runnable> shows = new ArrayList<>();
        stepper(body, shows, "Text size", "sp", ClueAppearance.FONT_SP, ClueAppearance.FONT_MIN, ClueAppearance.FONT_MAX);
        stepper(body, shows, "Row padding", "dp", ClueAppearance.ROW_PAD_DP, ClueAppearance.PAD_MIN, ClueAppearance.PAD_MAX);
        stepper(body, shows, "Least row height", "dp", ClueAppearance.ROW_HEIGHT_DP, ClueAppearance.HEIGHT_MIN, ClueAppearance.HEIGHT_MAX);
        AlertDialog dialog = new AlertDialog.Builder(getContext()).setTitle("Text and spacing").setView(body).setPositiveButton("Done", null).setNeutralButton("Reset", null).create();
        // The dialog sits at the bottom and does not dim the list, so the rows changing behind it can be seen.
        if (dialog.getWindow() != null) { dialog.getWindow().setGravity(Gravity.BOTTOM); dialog.getWindow().setDimAmount(0f); }
        dialog.show();
        // Reset keeps the dialog open, so its listener is set on the button itself.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            prefs.edit().remove(ClueAppearance.FONT_SP).remove(ClueAppearance.ROW_PAD_DP).remove(ClueAppearance.ROW_HEIGHT_DP).apply();
            restyleInPlace(); for (Runnable show : shows) show.run();
        });
    }

    private int custom(String key) { return ClueAppearance.FONT_SP.equals(key) ? look.fontSp : ClueAppearance.ROW_PAD_DP.equals(key) ? look.rowPadDp : look.rowHeightDp; }

    private void stepper(LinearLayout body, List<Runnable> shows, String name, final String unit, final String key, final int low, final int high) {
        LinearLayout line = row();
        line.addView(label(name, 15, INK), new LayoutParams(0, -2, 1));
        final TextView value = label("", 15, INK); value.setGravity(Gravity.CENTER);
        final Button less = button("−", null), more = button("+", null); less.setTextSize(20); more.setTextSize(20);
        less.setContentDescription(name + ": less"); more.setContentDescription(name + ": more");
        final Runnable show = () -> {
            int now = custom(key); value.setText(now + " " + unit); value.setContentDescription(name + " " + now + " " + unit);
            less.setEnabled(now > low); more.setEnabled(now < high); less.setAlpha(now > low ? 1f : .35f); more.setAlpha(now < high ? 1f : .35f);
        };
        View.OnClickListener step = v -> {
            // Saved under the key the Appearance settings read.
            prefs.edit().putInt(key, Math.max(low, Math.min(high, custom(key) + (v == more ? 1 : -1)))).apply();
            restyleInPlace(); show.run();
        };
        less.setOnClickListener(step); more.setOnClickListener(step);
        line.addView(less, new LayoutParams(dp(48), dp(48))); line.addView(value, new LayoutParams(dp(64), -2)); line.addView(more, new LayoutParams(dp(48), dp(48)));
        body.addView(line); shows.add(show); show.run();
    }

    private void referencesChanged() {
        references = prefs.getBoolean(ReferenceTools.LIST, false);
        referenceLine.setVisibility(references ? VISIBLE : GONE);
        if (references) reference(focusedRow() != null ? focusedRow() : marked);
        else { referenceRow = null; referenceState = ReferenceLookup.State.OFF; referenceLine.setText(""); }
    }

    /** Looks up the selected row's answer, when the reference line is switched on. */
    private void reference(Row row) {
        referenceRow = row;
        if (!references) return;
        if (row == null) { referenceState = ReferenceLookup.State.OFF; referenceLine.setText(""); return; }
        showReference(row, ReferenceTools.lookup(getContext()).request(ReferenceTools.ROWS, host.getPuzzle().displayedWord(row.entry), true, referenceListener));
    }

    private void showReference(Row row, ReferenceLookup.Result result) {
        String text = ReferenceText.line(row.entry.number + (row.entry.across ? "A" : "D"), result);
        referenceState = result.state; referenceLine.setText(text);
        referenceLine.setContentDescription(text.isEmpty() ? "Clue references" : text.replace("×", "uses ") + (result.state == ReferenceLookup.State.READY && !result.rows.isEmpty() ? ". Opens the full history." : ""));
    }

    /** Tapping the reference line opens the full history, or tries again after a failure. */
    private void openReference() {
        Row row = referenceRow; if (row == null) return;
        String word = host.getPuzzle().displayedWord(row.entry);
        if (!ReferenceLookup.valid(word)) return;
        if (referenceState == ReferenceLookup.State.UNAVAILABLE) showReference(row, ReferenceTools.lookup(getContext()).request(ReferenceTools.ROWS, word, false, referenceListener));
        else if (referenceState == ReferenceLookup.State.READY) ReferenceTools.show(getContext(), word, row.clue.getText().toString());
    }

    private void showDrafts() {
        final Puzzle.Entry target = focusedEntry();
        ClueEditorView.showRetainedDrafts(getContext(), host.getPuzzle(), target, () -> { host.onClueChanged(); if (target != null) reload(target); });
    }

    /** A clue was changed from outside its field (a copied draft): show the saved text. */
    private void reload(Puzzle.Entry entry) {
        for (Row r : all) if (r.entry.key().equals(entry.key())) {
            Puzzle.Clue c = host.getPuzzle().clue(entry);
            loading = true; r.clue.setText(c == null ? "" : c.text); loading = false;
        }
        refreshAll();
    }

    private void mark(Row row) {
        if (marked == row) return;
        if (marked != null) marked.view.setBackgroundColor(0x00000000);
        marked = row; if (row != null) row.view.setBackgroundColor(SELECTED);
    }

    private Row focusedRow() { for (Row r : all) if (r.clue.hasFocus()) return r; return null; }
    private Puzzle.Entry focusedEntry() { Row r = focusedRow(); if (r != null) return r.entry; Puzzle p = host.getPuzzle(); return p.selectedEntry(); }
    private Puzzle.Entry firstEntry() { return all.isEmpty() ? null : all.get(0).entry; }

    private void move(int delta) {
        List<Row> visible = new ArrayList<>(); for (Row r : all) if (r.view.getVisibility() == VISIBLE) visible.add(r);
        if (visible.isEmpty()) return;
        int at = -1; for (int i = 0; i < visible.size(); i++) if (visible.get(i).clue.hasFocus()) at = i;
        if (at < 0) { Puzzle.Entry e = host.getPuzzle().selectedEntry(); if (e != null) for (int i = 0; i < visible.size(); i++) if (visible.get(i).entry.key().equals(e.key())) at = i; }
        focus(visible.get(at < 0 ? 0 : ((at + delta) % visible.size() + visible.size()) % visible.size()));
    }

    private void nextUnfinished() {
        Puzzle p = host.getPuzzle(); int start = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).clue.hasFocus()) start = i;
        for (int step = 1; step <= all.size(); step++) {
            Row r = all.get((start + step + all.size()) % all.size()); Puzzle.Clue c = p.clue(r.entry);
            if (c == null || c.text.trim().isEmpty() || p.clueNeedsReview(r.entry)) {
                if (r.view.getVisibility() != VISIBLE) {
                    // The next unfinished clue is hidden by the filter or the search: show every clue.
                    filter = 0; prefs.edit().putInt(FILTER_KEY, 0).apply(); picker.setSelection(0); search.setText(""); applyFilter();
                }
                focus(r); return;
            }
        }
        Toast.makeText(getContext(), "No unfinished clues.", Toast.LENGTH_SHORT).show();
    }

    private void focus(final Row r) {
        r.clue.requestFocus(); r.clue.setSelection(r.clue.length());
        scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, r.view.getTop() - dp(40))));
    }

    static String normal(String clue) { return clue.trim().toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\s]+", " ").trim(); }
    private static boolean complete(Puzzle p, Puzzle.Entry e) { for (int cell : e.cells) if (!p.displayedToken(cell).matches("[A-Z]{1,12}")) return false; return true; }

    interface TextChange { void changed(String text); }
    private static final class Watcher implements TextWatcher {
        final TextChange change; Watcher(TextChange change) { this.change = change; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable e) { change.changed(e.toString()); }
    }
    private TextView heading(String name) {
        TextView t = label(name, ClueAppearance.SECTION_SP, TEAL); t.setTypeface(null, Typeface.BOLD); t.setIncludeFontPadding(false);
        t.setPadding(dp(4), dp(ClueAppearance.SECTION_PAD_TOP_DP), 0, dp(ClueAppearance.SECTION_PAD_BOTTOM_DP)); t.setAccessibilityHeading(true); return t;
    }
    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) {
        Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000);
        b.setPadding(dp(8), 0, dp(8), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        if (action != null) b.setOnClickListener(v -> action.run()); return b;
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
