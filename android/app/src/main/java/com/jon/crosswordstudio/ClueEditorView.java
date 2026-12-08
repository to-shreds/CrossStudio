package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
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

/** A separate, autosaving clue workspace. The host pauses its fill worker while it is open. */
public final class ClueEditorView extends LinearLayout {
    public interface Host {
        Puzzle getPuzzle();
        void onClueChanged();
        void onReturnToGrid();
        void onKeepAnswer(Puzzle.Entry entry);
        /** Switches to the All clues list; both views edit the same saved clues. */
        default void onAllClues() { }
    }

    private static final int INK = 0xff132d32, PAPER = 0xfff4f5f1, TEAL = 0xff16736b, MUTED = 0xff546569, AMBER = 0xff855b14;
    private final Host host;
    private final Spinner entryPicker;
    private final EditText clueInput, sourceInput;
    private final TextView progress, answer, state, review, savedState;
    private final Button acrossButton, downButton, acceptButton, keepButton, draftsButton;
    private final List<Puzzle.Entry> visible = new ArrayList<>();
    private Puzzle.Entry current;
    private boolean showingAcross, loading;

    public ClueEditorView(Context context, Host host) {
        super(context); this.host = host;
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(INK);
        Button back = button("‹ Grid", () -> host.onReturnToGrid()); back.setTextColor(0xffffffff);
        header.addView(back, new LayoutParams(dp(80), dp(48)));
        TextView title = label("Clue workshop", 20, 0xffffffff); title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LayoutParams(0, -2, 1));
        Button allClues = button("All clues", () -> host.onAllClues()); allClues.setTextColor(0xffffffff);
        header.addView(allClues, new LayoutParams(dp(96), dp(48))); addView(header);
        progress = label("", 13, MUTED); progress.setPadding(dp(16), dp(9), dp(16), dp(5)); addView(progress);

        LinearLayout directions = row(); directions.setPadding(dp(8), 0, dp(8), 0);
        acrossButton = button("Across", () -> changeDirection(true)); downButton = button("Down", () -> changeDirection(false));
        directions.addView(acrossButton, new LayoutParams(0, dp(44), 1)); directions.addView(downButton, new LayoutParams(0, dp(44), 1));
        draftsButton = button("Saved drafts", () -> showRetainedDrafts()); directions.addView(draftsButton, new LayoutParams(0, dp(44), 1)); addView(directions);
        entryPicker = new Spinner(context); entryPicker.setContentDescription("Choose an entry to clue");
        LayoutParams pickerParams = new LayoutParams(-1, dp(48)); pickerParams.setMargins(dp(12), 0, dp(12), 0); addView(entryPicker, pickerParams);

        ScrollView scroll = new ScrollView(context); scroll.setFillViewport(true); addView(scroll, new LayoutParams(-1, 0, 1));
        LinearLayout editor = new LinearLayout(context); editor.setOrientation(VERTICAL); editor.setPadding(dp(16), dp(8), dp(16), dp(8)); scroll.addView(editor);
        answer = label("", 24, INK); answer.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); answer.setTextIsSelectable(true); editor.addView(answer);
        state = label("", 13, MUTED); state.setPadding(0, dp(6), 0, dp(5)); editor.addView(state);
        keepButton = button("Keep this answer", () -> { if (current != null) { host.onKeepAnswer(current); refresh(); } }); editor.addView(keepButton, new LayoutParams(-1, dp(42)));
        review = label("", 14, AMBER); review.setPadding(0, dp(8), 0, dp(3)); editor.addView(review);
        acceptButton = button("Use this clue for the current answer", () -> acceptCurrentAnswer()); editor.addView(acceptButton, new LayoutParams(-1, dp(44)));
        TextView clueLabel = label("Your clue", 14, INK); clueLabel.setTypeface(null, Typeface.BOLD); clueLabel.setPadding(0, dp(8), 0, dp(4)); editor.addView(clueLabel);
        clueInput = new EditText(context); clueInput.setTextColor(INK); clueInput.setTextSize(18); clueInput.setMinLines(3); clueInput.setMaxLines(7);
        clueInput.setGravity(Gravity.TOP | Gravity.START); clueInput.setHint("Write an original clue…");
        clueInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        clueInput.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2000) }); editor.addView(clueInput, new LayoutParams(-1, -2));
        savedState = label("Clues save as you type.", 12, MUTED); savedState.setPadding(0, dp(4), 0, dp(7)); editor.addView(savedState);
        TextView sourceLabel = label("Factual source / reference (optional)", 13, INK); sourceLabel.setPadding(0, dp(5), 0, dp(2)); editor.addView(sourceLabel);
        sourceInput = new EditText(context); sourceInput.setTextColor(INK); sourceInput.setTextSize(14); sourceInput.setMinLines(1); sourceInput.setMaxLines(3);
        sourceInput.setHint("Source URL, publication, or research note"); sourceInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        sourceInput.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2000) }); editor.addView(sourceInput, new LayoutParams(-1, -2));
        Button references = button("Clue history / wording check", () -> {
            if (current != null) ReferenceTools.show(getContext(), host.getPuzzle().displayedWord(current), clueInput.getText().toString());
        }); editor.addView(references, new LayoutParams(-1, dp(46)));
        TextView referenceHint = label("Look up this answer in Crosshare’s historical clues, including NYT entries. Results are references, not a guarantee of original wording.", 12, MUTED);
        referenceHint.setPadding(0, dp(3), 0, dp(8)); editor.addView(referenceHint);

        LinearLayout navigation = row(); navigation.setPadding(dp(7), dp(3), dp(7), dp(5));
        navigation.addView(button("‹ Previous", () -> navigate(-1, false)), new LayoutParams(0, dp(48), 1));
        navigation.addView(button("Next unfinished", () -> navigate(1, true)), new LayoutParams(0, dp(48), 1.35f));
        navigation.addView(button("Next ›", () -> navigate(1, false)), new LayoutParams(0, dp(48), 1)); addView(navigation);

        entryPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!loading && position >= 0 && position < visible.size()) display(visible.get(position));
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
            }
        });
        sourceInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (loading || current == null) return;
                Puzzle p = host.getPuzzle(); Puzzle.Clue clue = p.clue(current);
                if (clue == null) { p.setClue(current, clueInput.getText().toString(), p.displayedWord(current)); clue = p.clue(current); }
                clue.source = editable.toString(); host.onClueChanged();
            }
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
        if (visible.isEmpty()) { current = null; answer.setText("No entries in this direction"); clueInput.setEnabled(false); updateStatus(); }
        else display(visible.get(selected));
    }

    private void display(Puzzle.Entry entry) {
        current = entry; Puzzle p = host.getPuzzle(); p.selected = entry.cells[0]; p.across = entry.across;
        loading = true; clueInput.setEnabled(true); Puzzle.Clue clue = p.clue(entry);
        clueInput.setText(clue == null ? "" : clue.text); clueInput.setSelection(clueInput.length()); sourceInput.setText(clue == null ? "" : clue.source); loading = false;
        StringBuilder shown = new StringBuilder();
        for (int cell : entry.cells) { String token = p.displayedToken(cell); shown.append(token.trim().isEmpty() ? "·" : token.length() > 1 ? "[" + token + "]" : token); }
        answer.setText(shown.toString()); updateStatus();
    }

    private void updateStatus() {
        Puzzle p = host.getPuzzle(); int written = 0, needsReview = 0, total = 0; Set<String> active = new HashSet<>();
        for (Puzzle.Entry e : p.entries()) {
            total++; active.add(e.key()); Puzzle.Clue c = p.clue(e);
            if (c != null && !c.text.trim().isEmpty()) { written++; if (p.clueNeedsReview(e)) needsReview++; }
        }
        int retained = 0; for (Map.Entry<String,Puzzle.Clue> c : p.clues.entrySet()) if (!active.contains(c.getKey()) && !c.getValue().text.trim().isEmpty()) retained++;
        progress.setText(written + " / " + total + " clues written  •  " + (total - written) + " missing  •  " + needsReview + " to review");
        draftsButton.setText("Drafts (" + retained + ")"); draftsButton.setEnabled(retained > 0);
        if (current == null) { keepButton.setVisibility(GONE); acceptButton.setVisibility(GONE); review.setVisibility(GONE); return; }
        boolean complete = completeAnswer(p, current), fixed = true;
        for (int cell : current.cells) if (p.fixedToken(cell).trim().isEmpty()) fixed = false;
        state.setText(current.number + (current.across ? " Across" : " Down") + "  •  " + current.cells.length + " squares  •  " + (complete ? fixed ? "Kept answer" : "Suggested answer; may change when filling resumes" : "Answer is incomplete"));
        keepButton.setVisibility(complete && !fixed ? VISIBLE : GONE);
        Puzzle.Clue c = p.clue(current); boolean changed = c != null && !c.text.trim().isEmpty() && p.clueNeedsReview(current);
        review.setVisibility(changed ? VISIBLE : GONE); acceptButton.setVisibility(changed ? VISIBLE : GONE); acceptButton.setEnabled(complete);
        if (changed) review.setText("Review needed. This clue was written for “" + c.answer.replace(' ', '·') + "”. " + (complete ? "Check the wording before using it for the current answer." : "Finish the answer before marking its clue reviewed."));
        savedState.setText(changed ? "Draft saved. Review remains open until you accept the current answer." : "Saved as you type. The answer is tracked with its clue.");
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
        Toast.makeText(getContext(), "All current entries have reviewed clues.", Toast.LENGTH_SHORT).show();
    }

    private void showRetainedDrafts() {
        Set<String> active = new HashSet<>(); for (Puzzle.Entry e : host.getPuzzle().entries()) active.add(e.key());
        List<Puzzle.Clue> records = new ArrayList<>(); List<String> titles = new ArrayList<>();
        for (Map.Entry<String,Puzzle.Clue> c : host.getPuzzle().clues.entrySet()) if (!active.contains(c.getKey()) && !c.getValue().text.trim().isEmpty()) {
            records.add(c.getValue()); titles.add(c.getValue().answer.replace(' ', '·') + "\n" + c.getValue().text);
        }
        if (records.isEmpty()) return;
        new AlertDialog.Builder(getContext()).setTitle("Drafts from earlier grid layouts")
            .setItems(titles.toArray(new String[0]), (dialog, index) -> {
                Puzzle.Clue draft = records.get(index);
                new AlertDialog.Builder(getContext()).setTitle(draft.answer.replace(' ', '·'))
                    .setMessage(draft.text + "\n\nThe earlier draft stays saved. If you copy it into this entry, review it against the current answer.")
                    .setPositiveButton("Copy into this entry", (d, w) -> {
                        if (current == null) return;
                        Runnable copy = () -> { host.getPuzzle().setClue(current, draft.text, draft.answer); host.getPuzzle().clue(current).source = draft.source; host.onClueChanged(); display(current); };
                        Puzzle.Clue existing = host.getPuzzle().clue(current);
                        if (existing != null && !existing.text.trim().isEmpty()) new AlertDialog.Builder(getContext()).setTitle("Replace this entry’s clue?").setMessage("The current clue text will be replaced by the selected saved draft.").setPositiveButton("Replace clue", (dd, ww) -> copy.run()).setNegativeButton("Keep current", null).show();
                        else copy.run();
                    }).setNegativeButton("Close", null).show();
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
    private Button button(String value, Runnable action) { Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setPadding(dp(3), 0, dp(3), 0); b.setMinWidth(0); b.setOnClickListener(v -> action.run()); return b; }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + .5f); }
}
