package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The clue workshop: one answer at a time, saved as it is typed. The host pauses its fill worker
 * while it is open. Historical references appear inline below the draft: automatically for each
 * complete answer once that setting is switched on, or for one answer when Clue history is tapped.
 */
public final class ClueEditorView extends LinearLayout {
    public interface Host {
        Puzzle getPuzzle();
        void onClueChanged();
        void onReturnToGrid();
        void onKeepAnswer(Puzzle.Entry entry);
        void newClue(Puzzle.Entry entry);
        /** Switches to the All clues list; both views edit the same saved clues. */
        default void onAllClues() { }
    }

    // The header bar keeps the app's own colors; everything drawn on the page follows Appearance (clue and review views).
    private static final int BAR = 0xff132d32;
    private final Appearance colors = Appearance.of(getContext());
    private final int INK = colors.clueText, PAPER = colors.clueBackground, TEAL = colors.clueTint(0xff16736b), MUTED = colors.clueTint(0xff546569), AMBER = colors.clueTint(0xff855b14);
    private static final int WHITE = 0xffffffff, SOFT = 0xffbfd5d0;
    private final Host host;
    private final SharedPreferences prefs;
    private final Spinner entryPicker;
    private final ScrollView scroll;
    private final EditText clueInput, sourceInput;
    private final TextView progress, answer, state, review;
    private final Button acrossButton, downButton, acceptButton, keepButton, draftsButton, historyButton, xwordButton;
    private final CheckBox autoBox;
    private final ReferencePanel references;
    private final List<Puzzle.Entry> visible = new ArrayList<>();
    private Puzzle.Entry current;
    private boolean showingAcross, loading;

    public ClueEditorView(Context context, Host host) {
        super(context); this.host = host; prefs = context.getSharedPreferences(ReferenceTools.PREFS, 0);
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(6), 0, dp(6), 0); header.setBackgroundColor(BAR); header.setMinimumHeight(dp(48));
        Button back = button("‹ Grid", () -> host.onReturnToGrid()); back.setTextColor(WHITE); back.setContentDescription("Back to the grid");
        back.setMinWidth(dp(56)); back.setMinimumWidth(dp(56)); header.addView(back, new LayoutParams(-2, dp(48)));
        LinearLayout titles = new LinearLayout(context); titles.setOrientation(VERTICAL); titles.setPadding(dp(4), 0, dp(4), 0);
        TextView title = label("Clue workshop", 16, WHITE); title.setTypeface(null, Typeface.BOLD); title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
        title.setIncludeFontPadding(false); title.setAccessibilityHeading(true); titles.addView(title);
        // Two lines on a narrow phone, so the review count is not cut off.
        progress = label("", 12, SOFT); progress.setMaxLines(2); progress.setEllipsize(TextUtils.TruncateAt.END); progress.setIncludeFontPadding(false); titles.addView(progress);
        header.addView(titles, new LayoutParams(0, -2, 1));
        header.addView(ClueListView.viewSwitch(context, false, () -> host.onAllClues())); addView(header);

        LinearLayout entryRow = row(); entryRow.setPadding(dp(6), 0, dp(6), 0);
        acrossButton = button("Across", () -> changeDirection(true)); downButton = button("Down", () -> changeDirection(false));
        entryRow.addView(acrossButton, new LayoutParams(-2, dp(44))); entryRow.addView(downButton, new LayoutParams(-2, dp(44)));
        entryPicker = new Spinner(context); entryPicker.setContentDescription("Choose an entry to clue");
        entryRow.addView(entryPicker, new LayoutParams(0, dp(44), 1));
        draftsButton = button("Drafts", () -> showRetainedDrafts(getContext(), host.getPuzzle(), current, () -> { host.onClueChanged(); if (current != null) display(current); }));
        entryRow.addView(draftsButton, new LayoutParams(-2, dp(44))); addView(entryRow);

        scroll = new ScrollView(context); scroll.setFillViewport(true); addView(scroll, new LayoutParams(-1, 0, 1));
        LinearLayout editor = new LinearLayout(context); editor.setOrientation(VERTICAL); editor.setPadding(dp(14), dp(4), dp(14), dp(8)); scroll.addView(editor);
        answer = label("", 22, INK); answer.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); answer.setTextIsSelectable(true); editor.addView(answer);
        LinearLayout stateRow = row(); stateRow.setMinimumHeight(dp(36));
        state = label("", 13, MUTED); stateRow.addView(state, new LayoutParams(0, -2, 1));
        keepButton = button("Keep this answer", () -> { if (current != null) { host.onKeepAnswer(current); current = host.getPuzzle().selectedEntry(); refresh(); } });
        Button reroll=button("New clue",()->{ if(current!=null) host.newClue(current); });
        stateRow.addView(reroll,new LayoutParams(-2,dp(36)));
        stateRow.addView(keepButton, new LayoutParams(-2, dp(36))); editor.addView(stateRow);
        review = label("", 13, AMBER); review.setPadding(0, dp(2), 0, 0); editor.addView(review);
        acceptButton = button("Use this clue for the current answer", () -> acceptCurrentAnswer()); editor.addView(acceptButton, new LayoutParams(-1, dp(40)));
        clueInput = new EditText(context); clueInput.setTextColor(INK); clueInput.setTextSize(18); clueInput.setMinLines(2); clueInput.setMaxLines(7);
        clueInput.setGravity(Gravity.TOP | Gravity.START); clueInput.setHint("Write an original clue…");
        clueInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        clueInput.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2000) }); editor.addView(clueInput, new LayoutParams(-1, -2));
        references = new ReferencePanel(context, ReferenceTools.WORKSHOP, false); editor.addView(references, new LayoutParams(-1, -2));
        TextView sourceLabel = label("Factual source / reference (optional)", 12, MUTED); sourceLabel.setPadding(0, dp(6), 0, 0); editor.addView(sourceLabel);
        sourceInput = new EditText(context); sourceInput.setTextColor(INK); sourceInput.setTextSize(14); sourceInput.setMinLines(1); sourceInput.setMaxLines(3);
        sourceInput.setHint("Source URL, publication, or research note"); sourceInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sourceInput.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2000) }); editor.addView(sourceInput, new LayoutParams(-1, -2));
        LinearLayout lookups = row();
        historyButton = button("Clue history", () -> showReferences(true)); historyButton.setContentDescription("Look up the clue history of this answer");
        lookups.addView(historyButton, new LayoutParams(-2, dp(44)));
        autoBox = new CheckBox(context); autoBox.setText("Auto"); autoBox.setTextSize(13); autoBox.setTextColor(INK);
        autoBox.setContentDescription("Show NYT clue references automatically"); autoBox.setChecked(prefs.getBoolean(ReferenceTools.AUTO, false));
        lookups.addView(autoBox, new LayoutParams(-2, dp(44)));
        lookups.addView(new View(context), new LayoutParams(0, 1, 1));
        xwordButton = button("XWord Info", () -> { if (current != null) ReferenceTools.openXwordInfo(getContext(), host.getPuzzle().displayedWord(current)); });
        xwordButton.setContentDescription("Open XWord Info for this answer in the browser");
        lookups.addView(xwordButton, new LayoutParams(-2, dp(44))); editor.addView(lookups);

        LinearLayout navigation = row(); navigation.setPadding(dp(6), 0, dp(6), 0);
        navigation.addView(button("‹ Previous", () -> navigate(-1, false)), new LayoutParams(0, dp(48), 1));
        navigation.addView(button("Next unfinished", () -> navigate(1, true)), new LayoutParams(0, dp(48), 1.35f));
        navigation.addView(button("Next ›", () -> navigate(1, false)), new LayoutParams(0, dp(48), 1)); addView(navigation);

        entryPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                // The picker also reports the entry it was just set to; only a different entry is a move.
                if (loading || position < 0 || position >= visible.size()) return;
                if (current == null || !visible.get(position).key().equals(current.key())) display(visible.get(position));
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        clueInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (loading || current == null) return;
                Puzzle p = host.getPuzzle(); Puzzle.Clue prior = p.clue(current);
                // A changed answer never silently acquires an old clue, including while editing that clue.
                String signature = prior == null || prior.text.trim().isEmpty() ? p.displayedWord(current) : prior.answer;
                p.setClue(current, editable.toString(), signature); host.onClueChanged(); updateStatus();
                references.setDraft(editable.toString());
            }
        });
        sourceInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (loading || current == null) return;
                Puzzle p = host.getPuzzle(); Puzzle.Clue clue = p.clue(current);
                if (clue == null) { p.setClue(current, clueInput.getText().toString(), p.displayedWord(current)); clue = p.clue(current); }
                if (!clue.historyText.isEmpty() && !clue.source.equals(editable.toString())) clue.historyEdited=true;
                clue.source = editable.toString(); host.onClueChanged();
            }
        });
        autoBox.setOnCheckedChangeListener((box, on) -> {
            if (loading) return;
            final boolean before = prefs.getBoolean(ReferenceTools.AUTO, false);
            // Turning it on asks once, with the disclosure; the box then shows what was decided.
            ReferenceTools.setAutomatic(getContext(), ReferenceTools.AUTO, on, () -> {
                boolean after = prefs.getBoolean(ReferenceTools.AUTO, false);
                loading = true; autoBox.setChecked(after); loading = false;
                if (after == before) return;
                if (after) showReferences(false); else references.clear();
            });
        });
        current = host.getPuzzle().selectedEntry(); showingAcross = current == null || current.across;
        refresh();
    }

    /** Rebind after a kept answer or a host-side restore, without losing the selected entry. */
    public void refresh() {
        String key = current == null ? null : current.key(); visible.clear();
        List<String> labels = new ArrayList<>(); int selected = 0;
        for (Puzzle.Entry e : host.getPuzzle().entries()) if (e.across == showingAcross) {
            if (e.key().equals(key)) selected = visible.size(); visible.add(e); labels.add(pickerLabel(e));
        }
        loading = true;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); entryPicker.setAdapter(adapter); entryPicker.setSelection(selected);
        loading = false;
        acrossButton.setTextColor(showingAcross ? TEAL : MUTED); downButton.setTextColor(showingAcross ? MUTED : TEAL);
        acrossButton.setTypeface(null, showingAcross ? Typeface.BOLD : Typeface.NORMAL); downButton.setTypeface(null, showingAcross ? Typeface.NORMAL : Typeface.BOLD);
        acrossButton.setContentDescription(showingAcross ? "Across entries, shown" : "Show Across entries");
        downButton.setContentDescription(showingAcross ? "Show Down entries" : "Down entries, shown");
        if (visible.isEmpty()) {
            current = null; answer.setText("No entries in this direction");
            loading = true; clueInput.setText(""); sourceInput.setText(""); loading = false;
            clueInput.setEnabled(false); sourceInput.setEnabled(false); references.clear(); updateStatus();
        }
        else display(visible.get(selected));
    }

    private void display(Puzzle.Entry entry) {
        current = entry; Puzzle p = host.getPuzzle(); p.selected = entry.cells[0]; p.across = entry.across;
        loading = true; clueInput.setEnabled(true); sourceInput.setEnabled(true); Puzzle.Clue clue = p.clue(entry);
        clueInput.setText(clue == null ? "" : clue.text); clueInput.setSelection(clueInput.length()); sourceInput.setText(clue == null ? "" : clue.source); loading = false;
        StringBuilder shown = new StringBuilder();
        for (int cell : entry.cells) { String token = p.displayedToken(cell); shown.append(token.trim().isEmpty() ? "·" : token.length() > 1 ? "[" + token + "]" : token); }
        answer.setText(shown.toString()); updateStatus(); showReferences(false);
    }

    /**
     * Inline references for the current answer. Automatic: only while the setting is on, and only
     * for a complete answer. Explicit (the Clue history button): this answer, whatever the setting.
     */
    private void showReferences(boolean explicit) {
        String word = current == null ? "" : host.getPuzzle().displayedWord(current), draft = clueInput.getText().toString();
        if (explicit) {
            if (!ReferenceLookup.valid(word)) return;
            references.show(word, draft, false, true);
            // Keep the draft in view above its references.
            scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, clueInput.getTop() - dp(4))));
        }
        // The same answer again (a kept answer, a copied draft): leave the panel as the constructor has it.
        else if (references.showing() && word.equals(references.answer())) references.setDraft(draft);
        else if (prefs.getBoolean(ReferenceTools.AUTO, false)) references.show(word, draft, true, false);
        else references.clear();
    }

    private void updateStatus() {
        Puzzle p = host.getPuzzle(); int written = 0, needsReview = 0, total = 0; Set<String> active = new HashSet<>();
        for (Puzzle.Entry e : p.entries()) {
            total++; active.add(e.key()); Puzzle.Clue c = p.clue(e);
            if (c != null && !c.text.trim().isEmpty()) { written++; if (p.clueNeedsReview(e)) needsReview++; }
        }
        int retained = 0; for (Map.Entry<String,Puzzle.Clue> c : p.clues.entrySet()) if (!active.contains(c.getKey()) && !c.getValue().text.trim().isEmpty()) retained++;
        progress.setText(written + "/" + total + " written" + (needsReview > 0 ? " · " + needsReview + " to review" : ""));
        progress.setContentDescription(written + " of " + total + " clues written, " + (total - written) + " missing, " + needsReview + " to review");
        draftsButton.setText("Drafts (" + retained + ")"); draftsButton.setVisibility(retained > 0 ? VISIBLE : GONE);
        draftsButton.setContentDescription(retained + (retained == 1 ? " draft" : " drafts") + " kept from earlier grid layouts");
        if (current == null) {
            state.setText(""); keepButton.setVisibility(GONE); acceptButton.setVisibility(GONE); review.setVisibility(GONE);
            historyButton.setEnabled(false); xwordButton.setEnabled(false); return;
        }
        boolean complete = completeAnswer(p, current), fixed = true;
        for (int cell : current.cells) if (p.fixedToken(cell).trim().isEmpty()) fixed = false;
        state.setText(current.label() + " · " + current.cells.length + " squares" + (complete ? fixed ? "" : " · suggested" : " · incomplete"));
        keepButton.setVisibility(p.canKeep(current) ? VISIBLE : GONE);
        Puzzle.Clue c = p.clue(current);
        if (c!=null && c.historical()) state.append(" · Historical" + (c.historyDay>=0 && c.historyDay<6 ? " · "+Autoclue.DAYS[c.historyDay] : "") + " · "+c.historyYear);
        boolean changed = c != null && !c.text.trim().isEmpty() && p.clueNeedsReview(current);
        review.setVisibility(changed ? VISIBLE : GONE); acceptButton.setVisibility(changed ? VISIBLE : GONE); acceptButton.setEnabled(complete);
        if (changed) review.setText("Review: written for " + c.answer.replace(' ', '·') + "." + (complete ? "" : " Finish the answer first."));
        boolean lookup = ReferenceLookup.valid(p.displayedWord(current));
        historyButton.setEnabled(lookup); xwordButton.setEnabled(lookup);
        historyButton.setTextColor(lookup ? TEAL : MUTED); xwordButton.setTextColor(lookup ? TEAL : MUTED);
    }

    private void acceptCurrentAnswer() {
        if (current == null || !completeAnswer(host.getPuzzle(), current)) return;
        host.getPuzzle().setClue(current, clueInput.getText().toString(), host.getPuzzle().displayedWord(current)); host.onClueChanged(); updateStatus();
    }

    private void changeDirection(boolean across) { if (showingAcross != across) { showingAcross = across; current = null; refresh(); } }

    private void navigate(int direction, boolean unfinished) {
        List<Puzzle.Entry> ordered = new ArrayList<>(); List<Puzzle.Entry> all = host.getPuzzle().entries();
        for (boolean across : new boolean[] { true, false }) for (Puzzle.Entry e : all) if (e.across == across) ordered.add(e);
        if (ordered.isEmpty()) return;
        int start = 0; for (int i = 0; i < ordered.size(); i++) if (current != null && ordered.get(i).key().equals(current.key())) start = i;
        for (int step = 1; step <= ordered.size(); step++) {
            Puzzle.Entry e = ordered.get((start + direction * step + ordered.size() * 2) % ordered.size()); Puzzle.Clue c = host.getPuzzle().clue(e);
            if (!unfinished || c == null || c.text.trim().isEmpty() || host.getPuzzle().clueNeedsReview(e)) { current = e; showingAcross = e.across; refresh(); return; }
        }
        Toast.makeText(getContext(), "No unfinished clues.", Toast.LENGTH_SHORT).show();
    }

    /**
     * Drafts kept from earlier grid layouts, for both clue views. A chosen draft can be copied
     * into the target entry. The copy keeps the answer it was written for, so it is marked for
     * review, and the earlier draft stays saved.
     */
    static void showRetainedDrafts(final Context context, final Puzzle puzzle, final Puzzle.Entry target, final Runnable copied) {
        Set<String> active = new HashSet<>(); for (Puzzle.Entry e : puzzle.entries()) active.add(e.key());
        final List<Puzzle.Clue> records = new ArrayList<>(); List<String> titles = new ArrayList<>();
        for (Map.Entry<String,Puzzle.Clue> c : puzzle.clues.entrySet()) if (!active.contains(c.getKey()) && !c.getValue().text.trim().isEmpty()) {
            records.add(c.getValue()); titles.add(c.getValue().answer.replace(' ', '·') + "\n" + c.getValue().text);
        }
        if (records.isEmpty()) return;
        new AlertDialog.Builder(context).setTitle("Drafts from earlier grid layouts")
            .setItems(titles.toArray(new String[0]), (dialog, index) -> {
                final Puzzle.Clue draft = records.get(index);
                AlertDialog.Builder one = new AlertDialog.Builder(context).setTitle(draft.answer.replace(' ', '·')).setMessage(draft.text).setNegativeButton("Close", null);
                if (target != null) one.setPositiveButton("Copy into " + target.label(), (d, w) -> {
                    final Runnable copy = () -> { puzzle.setClue(target, draft.text, draft.answer); puzzle.clue(target).source = draft.source; puzzle.clue(target).copyHistory(draft); if (copied != null) copied.run(); };
                    Puzzle.Clue existing = puzzle.clue(target);
                    if (existing != null && !existing.text.trim().isEmpty()) new AlertDialog.Builder(context).setTitle("Replace the clue of " + target.label() + "?").setMessage(existing.text)
                        .setPositiveButton("Replace clue", (dd, ww) -> copy.run()).setNegativeButton("Keep current", null).show();
                    else copy.run();
                });
                one.show();
            }).setNegativeButton("Close", null).show();
    }

    private String pickerLabel(Puzzle.Entry e) {
        Puzzle p = host.getPuzzle(); Puzzle.Clue c = p.clue(e);
        String flag = c == null || c.text.trim().isEmpty() ? "○" : p.clueNeedsReview(e) ? "!" : "✓";
        return flag + "  " + e.number + (e.across ? " Across" : " Down") + "   " + p.displayedWord(e).replace(' ', '·');
    }
    private static boolean completeAnswer(Puzzle p, Puzzle.Entry e) { for (int cell : e.cells) if (!p.displayedToken(cell).matches("[A-Z]{1,12}")) return false; return true; }
    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) {
        Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000);
        b.setPadding(dp(8), 0, dp(8), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setOnClickListener(v -> action.run()); return b;
    }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }
}
