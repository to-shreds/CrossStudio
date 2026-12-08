package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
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
 */
public final class ClueListView extends LinearLayout {
    public interface Host {
        Puzzle getPuzzle();
        void onClueChanged();
        void onReturnToGrid();
        /** Opens the individual clue workshop on this entry. */
        void openEntry(Puzzle.Entry entry);
    }

    static final String[] FILTERS = {"All clues", "Across", "Down", "Unfinished", "Needs review", "Theme entries"};
    private static final int INK = 0xff132d32, PAPER = 0xfff4f5f1, TEAL = 0xff16736b, MUTED = 0xff546569, AMBER = 0xff855b14;
    private final Host host;
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final TextView progress;
    private final EditText search;
    private final List<Row> all = new ArrayList<>();
    private int filter;
    private boolean compact, loading;

    public ClueListView(Context context, Host host, int initialFilter, boolean compact) {
        super(context); this.host = host; this.filter = Math.max(0, Math.min(FILTERS.length - 1, initialFilter)); this.compact = compact;
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(INK);
        Button back = button("‹ Grid", host::onReturnToGrid); back.setTextColor(0xffffffff); header.addView(back, new LayoutParams(dp(80), dp(48)));
        TextView title = label("All clues", 20, 0xffffffff); title.setTypeface(null, Typeface.BOLD); header.addView(title, new LayoutParams(0, -2, 1));
        Button single = button("One at a time", () -> { Puzzle.Entry e = focusedEntry(); host.openEntry(e != null ? e : firstEntry()); });
        single.setTextColor(0xffffffff); header.addView(single, new LayoutParams(dp(120), dp(48))); addView(header);
        progress = label("", 13, MUTED); progress.setPadding(dp(14), dp(6), dp(14), dp(2)); addView(progress);
        LinearLayout tools = row(); tools.setPadding(dp(8), 0, dp(8), 0);
        Spinner picker = new Spinner(context); ArrayAdapter<String> a = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, FILTERS);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); picker.setAdapter(a); picker.setSelection(filter, false); picker.setContentDescription("Show clues");
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) { if (position != filter) { filter = position; applyFilter(); } }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        tools.addView(picker, new LayoutParams(0, dp(46), 1.2f));
        search = new EditText(context); search.setHint("Search answers and clues"); search.setTextSize(14); search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT); search.setContentDescription("Search answers and clues");
        search.addTextChangedListener(new Watcher(s -> applyFilter()));
        tools.addView(search, new LayoutParams(0, dp(46), 1.4f));
        Button density = button(compact ? "Roomy" : "Compact", null);
        density.setOnClickListener(v -> { this.compact = !this.compact; density.setText(this.compact ? "Roomy" : "Compact"); for (Row r : all) r.style(); });
        tools.addView(density, new LayoutParams(dp(80), dp(46))); addView(tools);
        scroll = new ScrollView(context); rows = new LinearLayout(context); rows.setOrientation(VERTICAL); rows.setPadding(dp(8), 0, dp(8), dp(8));
        scroll.addView(rows); addView(scroll, new LayoutParams(-1, 0, 1));
        LinearLayout nav = row(); nav.setPadding(dp(7), dp(2), dp(7), dp(4));
        nav.addView(button("‹ Previous", () -> move(-1)), new LayoutParams(0, dp(46), 1));
        nav.addView(button("Next unfinished", this::nextUnfinished), new LayoutParams(0, dp(46), 1.3f));
        nav.addView(button("Next ›", () -> move(1)), new LayoutParams(0, dp(46), 1)); addView(nav);
        build();
    }

    public int filter() { return filter; }
    public boolean compact() { return compact; }

    private void build() {
        Puzzle p = host.getPuzzle(); loading = true; rows.removeAllViews(); all.clear();
        List<Puzzle.Entry> entries = p.entries();
        for (boolean across : new boolean[] { true, false }) {
            TextView heading = label(across ? "Across" : "Down", 15, TEAL); heading.setTypeface(null, Typeface.BOLD); heading.setPadding(dp(4), dp(10), 0, dp(2));
            rows.addView(heading);
            for (Puzzle.Entry e : entries) if (e.across == across) { Row r = new Row(e); all.add(r); rows.addView(r.view); }
        }
        loading = false; refreshAll(); applyFilter();
        // Bring the current answer into view, without opening the keyboard.
        Puzzle.Entry selected = p.selectedEntry();
        if (selected != null) for (Row r : all) if (r.entry.key().equals(selected.key())) { scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, r.view.getTop() - dp(40)))); break; }
    }

    private final class Row {
        final Puzzle.Entry entry; final LinearLayout view; final TextView answer, status; final EditText clue; final Button accept;
        Row(Puzzle.Entry e) {
            entry = e; Puzzle p = host.getPuzzle();
            view = new LinearLayout(getContext()); view.setOrientation(VERTICAL); view.setPadding(dp(2), dp(4), dp(2), dp(4));
            LinearLayout line = row();
            answer = label("", 14, INK); answer.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); answer.setClickable(true);
            answer.setBackgroundResource(android.R.drawable.list_selector_background);
            answer.setOnClickListener(v -> host.openEntry(entry));
            answer.setContentDescription("Open " + e.label() + " in the clue workshop");
            line.addView(answer, new LayoutParams(0, -2, 0.42f));
            clue = new EditText(getContext()); clue.setTextColor(INK); clue.setHint("Clue for " + e.label());
            clue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            clue.setHorizontallyScrolling(false); clue.setMaxLines(5); clue.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            clue.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2000) }); clue.setContentDescription("Clue for " + e.label());
            Puzzle.Clue c = p.clue(e); clue.setText(c == null ? "" : c.text);
            clue.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_NEXT) { move(1); return true; } return false; });
            clue.setOnFocusChangeListener((v, focused) -> { if (focused) { Puzzle q = host.getPuzzle(); q.selected = entry.cells[0]; q.across = entry.across; } });
            clue.addTextChangedListener(new Watcher(text -> {
                if (loading) return;
                Puzzle q = host.getPuzzle(); Puzzle.Clue prior = q.clue(entry);
                // Same rule as the individual workshop: a changed answer never silently acquires an old clue.
                String signature = prior == null || prior.text.trim().isEmpty() ? q.displayedWord(entry) : prior.answer;
                q.setClue(entry, text, signature); host.onClueChanged(); refreshAll();
            }));
            line.addView(clue, new LayoutParams(0, -2, 0.58f)); view.addView(line);
            LinearLayout notes = row();
            status = label("", 12, AMBER); notes.addView(status, new LayoutParams(0, -2, 1));
            accept = button("Use for current answer", () -> {
                Puzzle q = host.getPuzzle();
                if (!complete(q, entry)) return;
                q.setClue(entry, clue.getText().toString(), q.displayedWord(entry)); host.onClueChanged(); refreshAll();
            });
            notes.addView(accept, new LayoutParams(-2, dp(36))); view.addView(notes);
            style();
        }
        void style() {
            clue.setTextSize(compact ? 14 : 16); clue.setMinLines(compact ? 1 : 2);
            view.setPadding(dp(2), dp(compact ? 1 : 4), dp(2), dp(compact ? 1 : 4));
        }
        void refresh(Map<String, List<String>> wording) {
            Puzzle p = host.getPuzzle(); Puzzle.Clue c = p.clue(entry);
            StringBuilder shown = new StringBuilder();
            for (int cell : entry.cells) { String t = p.displayedToken(cell); shown.append(t.trim().isEmpty() ? "·" : t.length() > 1 ? "[" + t + "]" : t); }
            boolean written = c != null && !c.text.trim().isEmpty(), review = written && p.clueNeedsReview(entry);
            answer.setText((written ? review ? "! " : "✓ " : "○ ") + entry.number + (entry.across ? "A " : "D ") + shown);
            List<String> notes = new ArrayList<>();
            if (review) notes.add("Review: written for " + c.answer.replace(' ', '·') + ".");
            if (written) {
                List<String> same = wording.get(normal(c.text));
                if (same != null && same.size() > 1) { List<String> others = new ArrayList<>(same); others.remove(entry.label()); notes.add("Same wording as " + String.join(", ", others) + "."); }
                String word = p.displayedWord(entry);
                if (word.length() >= 4 && !word.contains(" ") && c.text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "").contains(word)) notes.add("The clue contains its answer.");
            }
            status.setText(String.join(" ", notes)); status.setVisibility(notes.isEmpty() ? GONE : VISIBLE);
            accept.setVisibility(review && complete(p, entry) ? VISIBLE : GONE);
            accept.setContentDescription("Use this clue for the current answer of " + entry.label());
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
        progress.setText(written + " / " + all.size() + " clues written  •  " + (all.size() - written) + " missing  •  " + review + " to review"
            + (retained > 0 ? "  •  " + retained + " saved draft" + (retained == 1 ? "" : "s") + " from earlier layouts (open one at a time to reuse)" : ""));
    }

    private void applyFilter() {
        Puzzle p = host.getPuzzle(); String q = search.getText().toString().trim(); Set<String> theme = new HashSet<>();
        for (Puzzle.ThemeWord w : p.themeWords) theme.add(Puzzle.normalizeWord(w.answer));
        int shown = 0;
        for (Row r : all) { boolean on = r.matches(q, theme); r.view.setVisibility(on ? VISIBLE : GONE); if (on) shown++; }
        for (int i = 0; i < rows.getChildCount(); i++) {
            View child = rows.getChildAt(i);
            if (child instanceof TextView && !(child instanceof EditText)) {
                boolean across = ((TextView) child).getText().toString().equals("Across"); boolean any = false;
                for (Row r : all) if (r.entry.across == across && r.view.getVisibility() == VISIBLE) { any = true; break; }
                child.setVisibility(any ? VISIBLE : GONE);
            }
        }
        if (shown == 0) progress.setText("No clue matches " + (q.isEmpty() ? "this filter" : "“" + q + "”") + ". Choose All clues or clear the search.");
        else refreshAll();
    }

    private Puzzle.Entry focusedEntry() { for (Row r : all) if (r.clue.hasFocus()) return r.entry; Puzzle p = host.getPuzzle(); return p.selectedEntry(); }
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
                if (r.view.getVisibility() != VISIBLE) { filter = 0; search.setText(""); applyFilter(); }
                focus(r); return;
            }
        }
        android.widget.Toast.makeText(getContext(), "All current entries have reviewed clues.", android.widget.Toast.LENGTH_SHORT).show();
    }

    private void focus(Row r) {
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
    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) { Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setPadding(dp(3), 0, dp(3), 0); b.setMinWidth(0); if (action != null) b.setOnClickListener(v -> action.run()); return b; }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
