package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;

/**
 * Required words (CrossStudio 1.1): the list, three direct searches, the checked fills they find
 * and Apply. Everything shown comes from {@link RequiredWords}, which the host tests cover: the
 * engine reads the list, the engine searches, and this class draws the answers and passes the
 * constructor's choices on. Nothing in the puzzle's grid changes until Apply.
 */
public final class RequiredWordsScreen extends LinearLayout {
    /** The engine's reading of the list that had this text. */
    public interface Checked { void result(String text, RequiredWords.Check check); }
    /** One planner answer, as the engine gave it. */
    public interface Listener { void update(JSONObject answer); }

    public interface Host {
        /** The puzzle on the desk now. It is asked for every time, because Apply and Undo replace it. */
        Puzzle puzzle();
        void back();
        /** The list, a word's limit or a choice changed: save soon. */
        void saved();
        /** True when this puzzle's fills run as Legacy / fast, which does not read the list. */
        boolean legacy();
        /** Asks the engine to read the list as it is now. The host takes the reading into the puzzle, then calls back. */
        void check(Checked done);
        /** Starts a search for the puzzle as it is now. Answers arrive until it ends or is cancelled. False when it could not start. */
        boolean search(RequiredWords.Search search, Listener listener);
        void cancel();
        /** Applies a checked fill as one Undo step, or opens a fill of a new layout as a new puzzle. */
        void apply(RequiredWords.Result result);
    }

    // The header bar keeps the app's own colors; everything on the page follows Appearance, as Puzzle Quality does.
    private static final int BAR = 0xff132d32;
    /** Placements named on a card; the rest are counted, and the preview lists them all. */
    private static final int CARD_PLACES = 8;
    private final Appearance colors = Appearance.of(getContext());
    private final int INK = colors.clueText, PAPER = colors.clueBackground, TEAL = colors.clueTint(0xff16736b), MUTED = colors.clueTint(0xff546569), AMBER = colors.clueTint(0xff855b14), RED = colors.clueTint(0xff9b2c1f);
    private final int CARD = colors.clueSurface(0xffffffff), CHIP = colors.clueSurface(0xffe4e8e3), LINE = colors.clueSurface(0xffc9d0c8);

    private final Host host;
    private final EditText list;
    private final TextView count, progress;
    private final Button clear, cancel, moreToggle;
    private final Button[] direct = new Button[3];
    private final LinearLayout notes, moreBox, results;
    private RequiredWords.Check check;
    /** What the check on screen was made for: the text, the words' limits and the scope. */
    private String checkedFor = "";
    private RequiredWords.Snapshot snap;
    private RequiredWords.Basis basis;
    private RequiredWords.Search lastSearch, pendingSearch;
    private boolean searching, more, loading, pendingCheck;
    /** The screen was taken off the window: an answer that arrives afterwards is for nobody. */
    private boolean left;
    private int checkSerial, searchSerial;
    private long lastRender;
    private String renderedCards = "";
    private final Runnable checkLater = new Runnable() { public void run() { askCheck(); } };

    public RequiredWordsScreen(Context context, Host host) {
        super(context); this.host = host;
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(BAR);
        Button back = textButton("‹ Grid", new Runnable() { public void run() { RequiredWordsScreen.this.host.back(); } }); back.setTextColor(0xffffffff); header.addView(back, new LayoutParams(dp(80), dp(48)));
        TextView title = label("Required words", 20, 0xffffffff); title.setTypeface(null, Typeface.BOLD); title.setAccessibilityHeading(true); header.addView(title, new LayoutParams(0, -2, 1)); addView(header);
        ScrollView scroll = new ScrollView(context); LinearLayout body = new LinearLayout(context); body.setOrientation(VERTICAL); body.setPadding(dp(10), dp(8), dp(10), dp(16));
        // The page takes the first focus, so the keyboard comes up when the list is tapped and not before.
        body.setFocusable(true); body.setFocusableInTouchMode(true);
        scroll.addView(body); addView(scroll, new LayoutParams(-1, 0, 1));

        list = new EditText(context); list.setHint("One answer per line"); list.setTextSize(16); list.setTextColor(INK); list.setHintTextColor(MUTED); list.setGravity(Gravity.TOP | Gravity.START);
        list.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        list.setMinLines(3); list.setMaxLines(8); list.setHorizontallyScrolling(false); list.setPadding(dp(10), dp(8), dp(10), dp(8)); list.setBackground(outline(CARD, LINE, 6));
        list.setFilters(new InputFilter[] { new InputFilter.LengthFilter(RequiredWords.TEXT_LIMIT) });
        body.addView(list, new LayoutParams(-1, -2));

        LinearLayout counts = row(); counts.setMinimumHeight(dp(40));
        count = label("", 13, MUTED); count.setPadding(dp(2), 0, dp(6), 0); counts.addView(count, new LayoutParams(0, -2, 1));
        clear = textButton("Clear", new Runnable() { public void run() { confirmClear(); } }); counts.addView(clear, new LayoutParams(-2, dp(48)));
        body.addView(counts);
        notes = column(); body.addView(notes);

        LinearLayout actions = row(); actions.setPadding(0, dp(4), 0, dp(2));
        String[] names = { "Anywhere", "Symmetric", "Spread out" };
        for (int i = 0; i < 3; i++) {
            final int which = i;
            direct[i] = filledButton(names[i], new Runnable() { public void run() { start(which == 0 ? RequiredWords.Search.anywhere() : which == 1 ? RequiredWords.Search.symmetric(options()) : RequiredWords.Search.spread()); } });
            LayoutParams lp = new LayoutParams(0, dp(48), 1); if (i > 0) lp.leftMargin = dp(6); actions.addView(direct[i], lp);
        }
        body.addView(actions);
        moreToggle = textButton("More", new Runnable() { public void run() { more = !more; renderMore(); } }); moreToggle.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        body.addView(moreToggle, new LayoutParams(-1, dp(44)));
        moreBox = column(); body.addView(moreBox);

        LinearLayout state = row(); state.setMinimumHeight(dp(40));
        progress = label("", 14, INK); progress.setTypeface(null, Typeface.BOLD); progress.setPadding(dp(2), dp(4), dp(6), dp(4)); state.addView(progress, new LayoutParams(0, -2, 1));
        cancel = textButton("Cancel", new Runnable() { public void run() { pauseSearch(); } }); cancel.setVisibility(GONE); state.addView(cancel, new LayoutParams(-2, dp(48)));
        body.addView(state);
        results = column(); body.addView(results);

        Puzzle p = host.puzzle();
        loading = true; list.setText(p.requiredText); loading = false;
        list.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { }
            public void afterTextChanged(Editable s) { if (!loading) edited(s.toString()); }
        });
        renderList(); renderMore(); renderResults();
        if (!RequiredWords.lines(p.requiredText).isEmpty()) askCheck();
    }

    private RequiredWords.Options options() { return host.puzzle().requiredOptions; }
    private String key() { Puzzle p = host.puzzle(); return RequiredWords.signature(p) + "\u0002" + (p.requiredOptions.current() ? "" : "new " + p.requiredOptions.size); }
    /** The engine has read the list as it stands and nothing rules it out. */
    private boolean ready() { return check != null && check.ready() && checkedFor.equals(key()); }

    // ----- The list

    private void edited(String text) {
        Puzzle p = host.puzzle();
        if (text.equals(p.requiredText)) return;
        // Fills found for the list as it was are for another list now.
        dropResults();
        RequiredWords.edit(p, text); host.saved();
        pendingCheck = true; removeCallbacks(checkLater); postDelayed(checkLater, 250);
        renderList(); if (more) renderMore();
    }

    private void askCheck() {
        removeCallbacks(checkLater); pendingCheck = false;
        final int mine = ++checkSerial;
        host.check(new Checked() { public void result(String text, RequiredWords.Check answer) { if (mine == checkSerial) checked(text, answer); } });
    }

    private void checked(String text, RequiredWords.Check answer) {
        if (left || !text.equals(host.puzzle().requiredText)) return;
        check = answer; checkedFor = key();
        renderList(); if (more) renderMore();
        RequiredWords.Search next = pendingSearch; pendingSearch = null;
        if (next != null && ready()) start(next);
    }

    private void confirmClear() {
        new AlertDialog.Builder(getContext()).setTitle("Clear the list?").setPositiveButton("Clear", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { list.setText(""); } }).setNegativeButton("Cancel", null).show();
    }

    private void renderList() {
        Puzzle p = host.puzzle(); boolean any = !RequiredWords.lines(p.requiredText).isEmpty();
        boolean current = check != null && checkedFor.equals(key());
        if (!any) { check = null; count.setText(""); }
        else if (check != null) count.setText(check.countLine());
        count.setTextColor(check != null && !check.ok ? RED : MUTED);
        clear.setVisibility(p.requiredText.isEmpty() ? INVISIBLE : VISIBLE);
        notes.removeAllViews();
        if (any && current) {
            for (String problem : check.problems()) notes.addView(note(problem, RED));
            List<String> custom = check.customWords();
            if (!custom.isEmpty()) notes.addView(note("Custom, this puzzle only: " + join(custom), AMBER));
            if (check.impossible()) notes.addView(offers(check.relaxations(), false));
        }
        if (any && host.legacy()) notes.addView(note("Legacy / fast fills do not keep these words", AMBER));
        boolean go = ready() && !searching;
        for (Button b : direct) enable(b, go);
    }

    private static String join(List<String> words) { StringBuilder s = new StringBuilder(); for (String w : words) s.append(s.length() > 0 ? ", " : "").append(w); return s.toString(); }

    // ----- More

    private void renderMore() {
        moreToggle.setText(more ? "Less" : "More"); moreToggle.setContentDescription(more ? "Less. Expanded" : "More. Collapsed");
        moreBox.removeAllViews();
        if (!more) return;
        final Puzzle p = host.puzzle(); final RequiredWords.Options o = p.requiredOptions;
        QualityScreen.Flow scope = flow(); scope.addView(caption("Scope"));
        scope.addView(chip("This grid", o.current(), new Runnable() { public void run() { o.scope = RequiredWords.CURRENT; scopeChanged(); } }));
        scope.addView(chip("New 15 × 15", !o.current() && o.size == 15, new Runnable() { public void run() { o.scope = RequiredWords.GENERATE; o.size = 15; scopeChanged(); } }));
        scope.addView(chip("New 21 × 21", !o.current() && o.size == 21, new Runnable() { public void run() { o.scope = RequiredWords.GENERATE; o.size = 21; scopeChanged(); } }));
        moreBox.addView(scope);
        QualityScreen.Flow way = flow(); way.addView(caption("Direction"));
        String[] ways = { RequiredWords.EITHER, RequiredWords.ACROSS, RequiredWords.DOWN }, wayNames = { "Either", "Across", "Down" };
        for (int i = 0; i < 3; i++) { final String value = ways[i]; way.addView(chip(wayNames[i], o.direction.equals(value), new Runnable() { public void run() { o.direction = value; choiceChanged(); } })); }
        moreBox.addView(way);
        QualityScreen.Flow toggles = flow();
        toggles.addView(chip("Exact symmetry", o.exact, new Runnable() { public void run() { o.exact = !o.exact; choiceChanged(); } }));
        toggles.addView(chip("No crossings", o.noCrossings, new Runnable() { public void run() { o.noCrossings = !o.noCrossings; choiceChanged(); } }));
        toggles.addView(chip("List order", o.keepOrder, new Runnable() { public void run() { o.keepOrder = !o.keepOrder; choiceChanged(); } }));
        toggles.addView(chip("Lock on Apply", o.lockOnApply, new Runnable() { public void run() { o.lockOnApply = !o.lockOnApply; choiceChanged(); } }));
        moreBox.addView(toggles);
        Button both = filledButton("Symmetric + spread", new Runnable() { public void run() { start(RequiredWords.Search.both(options())); } }); enable(both, ready() && !searching);
        LayoutParams lp = new LayoutParams(-2, dp(48)); lp.topMargin = dp(4); lp.bottomMargin = dp(4); moreBox.addView(both, lp);
        if (!p.required.isEmpty()) {
            QualityScreen.Flow words = flow(); words.addView(caption("Words"));
            for (final RequiredWords.Word w : p.required) {
                TextView chip = chip(w.word() + " · " + (w.pin() > 0 && !o.current() ? "Any" : w.limitLabel()), !w.limit.isEmpty() && !(w.pin() > 0 && !o.current()), new Runnable() { public void run() { wordDialog(w); } });
                chip.setContentDescription(w.word() + ", limit " + w.limitLabel() + (w.custom ? ", custom" : "") + ". Change");
                words.addView(chip);
            }
            moreBox.addView(words);
        }
    }

    private void choiceChanged() { host.saved(); renderMore(); }

    /** The scope decides which grid the list is read against, so the engine reads it again. */
    private void scopeChanged() { host.saved(); dropResults(); renderList(); renderMore(); if (!RequiredWords.lines(host.puzzle().requiredText).isEmpty()) askCheck(); }

    /** One word: any answer, one direction, or one answer of the grid on screen; or off the list. */
    private void wordDialog(final RequiredWords.Word w) {
        final Puzzle p = host.puzzle();
        final List<String> names = new ArrayList<>(), limits = new ArrayList<>();
        names.add("Any"); limits.add(""); names.add("Across"); limits.add("A"); names.add("Down"); limits.add("D");
        if (p.requiredOptions.current()) for (Puzzle.Entry e : p.entries()) if (e.cells.length == w.squares()) { names.add(e.label()); limits.add(e.number + (e.across ? "A" : "D")); }
        names.add("Remove from list"); limits.add(null);
        new AlertDialog.Builder(getContext()).setTitle(w.word() + (w.custom ? " · custom" : "")).setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                String limit = limits.get(which);
                if (limit == null) { removeLine(w.text); return; }
                RequiredWords.Word now = RequiredWords.word(host.puzzle(), w.text);
                if (now == null || now.limit.equals(limit)) return;
                RequiredWords.limit(host.puzzle(), now, limit); host.saved();
                dropResults(); renderList(); renderMore(); askCheck();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void removeLine(String line) {
        StringBuilder kept = new StringBuilder();
        for (String raw : host.puzzle().requiredText.split("\\r\\n|\\n|\\r")) if (!raw.trim().equals(line) && !raw.trim().isEmpty()) kept.append(raw).append('\n');
        list.setText(kept.toString());
    }

    // ----- Searching

    private void start(RequiredWords.Search search) {
        if (!ready()) return;
        if (searching) host.cancel();
        final int mine = ++searchSerial;
        lastSearch = search; basis = new RequiredWords.Basis(host.puzzle()); snap = null; renderedCards = ""; results.removeAllViews(); lastRender = 0;
        searching = host.search(search, new Listener() { public void update(JSONObject answer) { if (mine == searchSerial) receive(answer); } });
        renderList(); if (more) renderMore(); renderResults();
    }

    private void receive(JSONObject answer) {
        if (!searching) return;
        boolean active = answer.optBoolean("searching"); long now = SystemClock.uptimeMillis();
        // The engine answers many times a second; the page is drawn four times a second and at the end.
        if (active && now - lastRender < 250) return;
        lastRender = now;
        snap = RequiredWords.snapshot(answer, basis); searching = snap.searching;
        if (!searching) { renderList(); if (more) renderMore(); }
        renderResults();
    }

    /** Cancel, or the app left the foreground: the search stops at once and the fills found so far stay. */
    public void pauseSearch() {
        if (!searching) return;
        searchSerial++; searching = false; host.cancel();
        if (snap != null) snap = snap.stopped();
        renderList(); if (more) renderMore(); renderResults();
    }

    private void dropResults() {
        if (searching) { searchSerial++; searching = false; host.cancel(); }
        pendingSearch = null; snap = null; renderedCards = ""; results.removeAllViews(); renderResults();
    }

    private void renderResults() {
        cancel.setVisibility(searching ? VISIBLE : GONE);
        progress.setText(snap != null ? snap.headline() : searching ? "Searching…" : "");
        progress.setTextColor(snap != null && !searching && (snap.proven() || snap.refused()) ? RED : INK);
        if (snap == null) { if (!searching) results.removeAllViews(); return; }
        StringBuilder cards = new StringBuilder(searching ? "s" : "e");
        for (RequiredWords.Result r : snap.results) cards.append(r.id).append(r.layoutId).append('|');
        if (snap.results.isEmpty() || !searching) cards.append(snap.state).append(snap.reasons());
        if (cards.toString().equals(renderedCards)) return;
        renderedCards = cards.toString();
        results.removeAllViews();
        for (int i = 0; i < snap.results.size(); i++) results.addView(card(snap.results.get(i), i + 1));
        if (!searching && (snap.results.isEmpty() || snap.refused())) {
            for (String reason : snap.reasons()) results.addView(note(reason, snap.ranOut() ? INK : RED));
            results.addView(offers(snap.relaxations, true));
        }
    }

    /** The engine's suggestions as buttons, then the other ways on: again after an allowance ran out, and new layouts when this grid has no fill. */
    private View offers(List<RequiredWords.Relax> relaxations, final boolean afterSearch) {
        QualityScreen.Flow row = flow();
        for (final RequiredWords.Relax relax : relaxations) row.addView(textButton(relax.label(), new Runnable() { public void run() {
            RequiredWords.Search next = relax.lift(host.puzzle(), lastSearch == null ? RequiredWords.Search.anywhere() : lastSearch);
            host.saved(); dropResults(); pendingSearch = afterSearch ? next : null; renderList(); renderMore(); askCheck();
        } }), new LayoutParams(-2, dp(48)));
        if (afterSearch && snap != null && (snap.ranOut() || snap.cancelled()) && lastSearch != null) row.addView(textButton("Search again", new Runnable() { public void run() { start(lastSearch); } }), new LayoutParams(-2, dp(48)));
        if (options().current() && (!afterSearch || snap != null && !snap.refused())) row.addView(textButton("New layouts", new Runnable() { public void run() {
            Puzzle p = host.puzzle(); p.requiredOptions.scope = RequiredWords.GENERATE; p.requiredOptions.size = p.size;
            RequiredWords.Search next = afterSearch && lastSearch != null ? lastSearch : null;
            host.saved(); dropResults(); pendingSearch = next; more = true; renderList(); renderMore(); askCheck();
        } }), new LayoutParams(-2, dp(48)));
        return row;
    }

    private View card(final RequiredWords.Result r, final int ordinal) {
        LinearLayout card = row(); card.setGravity(Gravity.TOP); card.setPadding(dp(8), dp(8), dp(8), dp(4)); card.setBackground(outline(CARD, LINE, 6));
        MiniGrid grid = new MiniGrid(getContext(), r); grid.setContentDescription("Fill " + ordinal + ". " + r.spoken() + " Preview");
        grid.setOnClickListener(new OnClickListener() { public void onClick(View v) { preview(r, ordinal); } });
        card.addView(grid, new LayoutParams(dp(124), dp(124)));
        LinearLayout detail = column(); detail.setPadding(dp(10), 0, 0, 0);
        TextView summary = label(r.summary(), 13, r.qualifies ? INK : AMBER); detail.addView(summary);
        TextView places = label(r.places(CARD_PLACES), 13, INK); places.setTypeface(null, Typeface.BOLD); places.setPadding(0, dp(3), 0, 0); detail.addView(places);
        if (r.generated && !r.name.isEmpty()) detail.addView(label(r.name, 12, MUTED));
        Button apply = textButton(r.current() ? "Apply" : "Open as new puzzle", new Runnable() { public void run() { apply(r); } });
        apply.setContentDescription((r.current() ? "Apply fill " : "Open fill ") + ordinal + (r.current() ? "" : " as new puzzle"));
        detail.addView(apply, new LayoutParams(-2, dp(48)));
        card.addView(detail, new LayoutParams(0, -2, 1));
        LayoutParams lp = new LayoutParams(-1, -2); lp.topMargin = dp(6); card.setLayoutParams(lp);
        return card;
    }

    /** The fill at a readable size, with every placement on a line of its own. */
    private void preview(final RequiredWords.Result r, int ordinal) {
        LinearLayout body = column(); body.setPadding(dp(16), dp(8), dp(16), 0);
        int side = Math.min(getWidth() - dp(80), dp(330));
        LayoutParams lp = new LayoutParams(side, side); lp.gravity = Gravity.CENTER_HORIZONTAL; body.addView(new MiniGrid(getContext(), r), lp);
        body.addView(label(r.summary(), 13, r.qualifies ? INK : AMBER));
        StringBuilder lines = new StringBuilder();
        for (RequiredWords.Placement at : r.placements) lines.append(lines.length() > 0 ? "\n" : "").append(at.label()).append(at.custom ? " · custom" : "").append(r.words > 1 ? (at.paired ? " · paired" : " · unpaired") : "");
        TextView where = label(lines.toString(), 14, INK); where.setPadding(0, dp(4), 0, 0); body.addView(where);
        ScrollView scroll = new ScrollView(getContext()); scroll.addView(body);
        new AlertDialog.Builder(getContext()).setTitle("Fill " + ordinal + (r.generated && !r.name.isEmpty() ? " · " + r.name : "")).setView(scroll)
            .setPositiveButton(r.current() ? "Apply" : "Open as new puzzle", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { apply(r); } }).setNegativeButton("Close", null).show();
    }

    private void apply(RequiredWords.Result r) {
        if (searching) pauseSearch();
        // A fill is applied only to the puzzle it was found for.
        if (r.stale(host.puzzle())) { dropResults(); return; }
        host.apply(r);
    }

    /** Leaving the screen: a list that was just typed is still read, so that later fills carry it. */
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); left = false; }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        left = true;
        if (searching) { searchSerial++; searching = false; host.cancel(); }
        if (pendingCheck) { removeCallbacks(checkLater); pendingCheck = false; host.check(new Checked() { public void result(String text, RequiredWords.Check answer) { } }); }
    }

    // ----- A checked fill, small

    /** The fill of one result: black squares, every letter, the required answers tinted. */
    private final class MiniGrid extends View {
        private final RequiredWords.Result r; private final Set<Integer> marked; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        MiniGrid(Context context, RequiredWords.Result r) { super(context); this.r = r; marked = r.requiredCells(); paint.setTextAlign(Paint.Align.CENTER); }
        @Override protected void onDraw(Canvas canvas) {
            int n = r.width, rows = r.height; float cell = Math.min(getWidth() / (float) n, getHeight() / (float) rows), left = (getWidth() - cell * n) / 2, top = (getHeight() - cell * rows) / 2;
            // Small squares show only the required answers' letters; the preview shows every letter.
            boolean all = cell >= dp(14);
            for (int i = 0; i < r.cells.length; i++) {
                float x = left + (i % n) * cell, y = top + (i / n) * cell; boolean block = ".".equals(r.cells[i]), required = marked.contains(i);
                paint.setStyle(Paint.Style.FILL); paint.setColor(block ? colors.block : required ? colors.answer : colors.light); canvas.drawRect(x, y, x + cell, y + cell, paint);
                if (block || !(all || required)) continue;
                String token = r.solution[i]; boolean wide = token.length() > 1;
                paint.setColor(colors.entered); paint.setFakeBoldText(required); paint.setTextSize(cell * (wide ? Math.max(.24f, .9f / token.length()) : .72f));
                canvas.drawText(wide && token.length() > 4 && !all ? token.substring(0, 1) + "…" : token, x + cell / 2, y + cell / 2 - (paint.ascent() + paint.descent()) / 2, paint);
            }
            paint.setFakeBoldText(false); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(1f, dp(1) / 2f)); paint.setColor(colors.line);
            for (int k = 0; k <= n; k++) canvas.drawLine(left + k * cell, top, left + k * cell, top + rows * cell, paint);
            for (int k = 0; k <= rows; k++) canvas.drawLine(left, top + k * cell, left + n * cell, top + k * cell, paint);
        }
    }

    // ----- Small views

    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private LinearLayout column() { LinearLayout c = new LinearLayout(getContext()); c.setOrientation(VERTICAL); return c; }
    private QualityScreen.Flow flow() { QualityScreen.Flow f = new QualityScreen.Flow(getContext(), dp(6), dp(2)); f.setPadding(0, dp(2), 0, dp(2)); return f; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private TextView note(String value, int color) { TextView t = label(value, 13, color); t.setPadding(dp(2), dp(2), dp(2), dp(3)); return t; }
    private TextView caption(String value) { TextView t = label(value, 12, MUTED); t.setGravity(Gravity.CENTER_VERTICAL); t.setMinWidth(dp(64)); t.setMinHeight(dp(44)); return t; }
    private GradientDrawable outline(int fill, int stroke, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); d.setStroke(Math.max(1, dp(1)), stroke); return d; }
    private Button textButton(String value, final Runnable action) {
        Button b = new Button(getContext()); b.setText(value); b.setTextSize(14); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setPadding(dp(6), 0, dp(6), 0); b.setMinWidth(0); b.setMinimumWidth(dp(48));
        b.setOnClickListener(new OnClickListener() { public void onClick(View v) { action.run(); } });
        return b;
    }
    private Button filledButton(String value, Runnable action) {
        Button b = textButton(value, action); b.setTextColor(0xffffffff); b.setTypeface(null, Typeface.BOLD); b.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable d = new GradientDrawable(); d.setColor(0xff16736b); d.setCornerRadius(dp(6)); b.setBackground(d);
        return b;
    }
    private void enable(Button b, boolean on) { b.setEnabled(on); b.setAlpha(on ? 1f : .45f); }
    /** A choice: filled when it is the one chosen, or when the option is on. */
    private TextView chip(String value, boolean on, final Runnable action) {
        TextView t = label(value, 13, on ? 0xffffffff : INK); t.setGravity(Gravity.CENTER); t.setMinHeight(dp(44)); t.setMinWidth(dp(48));
        GradientDrawable d = new GradientDrawable(); d.setColor(on ? 0xff16736b : CHIP); d.setCornerRadius(dp(22)); t.setBackground(new android.graphics.drawable.InsetDrawable(d, 0, dp(4), 0, dp(4)));
        // After the background: a background with insets replaces the padding.
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setClickable(true); t.setFocusable(true); t.setContentDescription(value + (on ? ", on" : ", off"));
        t.setOnClickListener(new OnClickListener() { public void onClick(View v) { action.run(); } });
        return t;
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
