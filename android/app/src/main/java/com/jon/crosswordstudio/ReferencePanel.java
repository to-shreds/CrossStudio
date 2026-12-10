package com.jon.crosswordstudio;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Historical clue references for one answer. Compact, it lists up to five of the most used clues
 * the source marks as NYT; expanded, it lists the whole returned history, NYT only until that
 * filter is turned off, with the local wording comparison. Loading, unavailable and no-result
 * states are one short line each ({@link ReferenceText}). It never claims the archive is complete
 * or a clue original.
 */
final class ReferencePanel extends LinearLayout {
    // Set first in the constructor: inside a clue view the panel follows Appearance; in its own dialog window it keeps the standard colors.
    private int INK = 0xff132d32, TEAL = 0xff16736b, MUTED = 0xff546569, AMBER = 0xff855b14;
    private static final int PAGE = 60, RETRY = 1, EXPAND = 2, COLLAPSE = 3;
    private final String channel;
    private final boolean window;
    private final ReferenceLookup lookup;
    private final ReferenceLookup.Listener listener = new ReferenceLookup.Listener() {
        @Override public void update(ReferenceLookup.Result update) { if (update.answer.equals(answer)) apply(update); }
    };
    private final Runnable compare = new Runnable() { @Override public void run() { render(); } };
    private final TextView summary, wording;
    private final Button toggle;
    private final LinearLayout controls, rows;
    private final CheckBox nytOnly;
    private String answer = "", draft = "";
    private ReferenceLookup.Result result;
    private final IdentityHashMap<ReferenceTools.ClueRow, String> normal = new IdentityHashMap<>();
    private boolean expanded, binding;
    private int toggleAction, dayFilter=-2, daySort;
    private LinearLayout difficulty;
    private Button filterButton, sortButton;
    private void chooseFilter() {
        String[] options={"Any difficulty","Mon","Tue","Wed","Thur","Fri","Sat","Unknown"};
        new android.app.AlertDialog.Builder(getContext()).setTitle("Estimated difficulty").setItems(options,(d,i)->{
            dayFilter=i==0?-2:i==7?-1:i-1; filterButton.setText(options[i]); render();
        }).show();
    }
    private void chooseSort() {
        String[] options={"Most used","Easiest first","Hardest first"};
        new android.app.AlertDialog.Builder(getContext()).setTitle("Sort history").setItems(options,(d,i)->{ daySort=i; sortButton.setText(options[i]); render(); }).show();
    }

    /** window: shown alone in the full-history window, always expanded, with selectable text. */
    ReferencePanel(Context context, String channel, boolean window) {
        super(context); this.channel = channel; this.window = window; lookup = ReferenceTools.lookup(context);
        if (!window) { Appearance colors = Appearance.of(context); INK = colors.clueText; TEAL = colors.clueTint(TEAL); MUTED = colors.clueTint(MUTED); AMBER = colors.clueTint(AMBER); }
        setOrientation(VERTICAL); setVisibility(GONE);
        LinearLayout head = new LinearLayout(context); head.setOrientation(HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL); head.setMinimumHeight(dp(28));
        summary = label("", 13, TEAL); summary.setTypeface(null, Typeface.BOLD); summary.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        head.addView(summary, new LayoutParams(0, -2, 1));
        toggle = button("", new Runnable() { @Override public void run() { toggled(); } });
        head.addView(toggle, new LayoutParams(-2, dp(36))); addView(head);
        controls = new LinearLayout(context); controls.setOrientation(HORIZONTAL); controls.setGravity(Gravity.CENTER_VERTICAL);
        nytOnly = new CheckBox(context); nytOnly.setText("NYT only"); nytOnly.setTextSize(13); nytOnly.setTextColor(INK); nytOnly.setChecked(true);
        nytOnly.setOnCheckedChangeListener((box, checked) -> { if (!binding) render(); });
        controls.addView(nytOnly, new LayoutParams(0, dp(40), 1));
        if (window) {
            Button xword = button("XWord Info", new Runnable() { @Override public void run() { ReferenceTools.openXwordInfo(getContext(), answer); } });
            xword.setContentDescription("Open XWord Info for this answer in the browser"); controls.addView(xword, new LayoutParams(-2, dp(40)));
        }
        Button source = button("Source", new Runnable() { @Override public void run() { ReferenceTools.about(getContext()); } });
        source.setContentDescription("Source, coverage and privacy of clue references"); controls.addView(source, new LayoutParams(-2, dp(40)));
        addView(controls);
        wording = label("", 13, AMBER); wording.setPadding(0, 0, 0, dp(2)); addView(wording);
        rows = new LinearLayout(context); rows.setOrientation(VERTICAL); addView(rows);
    }

    /**
     * Shows the references for this answer. automatic lookups obey the opt-in setting and the
     * debounce; an explicit one goes at once. The NYT filter starts on for every answer.
     */
    void show(String answer, String draft, boolean automatic, boolean expand) {
        this.answer = answer == null ? "" : answer; this.draft = draft == null ? "" : draft;
        expanded = window || expand;
        binding = true; nytOnly.setChecked(true); binding = false;
        apply(lookup.request(channel, this.answer, automatic, listener));
    }

    /** Hides the panel and gives up any lookup it was waiting for. */
    void clear() {
        lookup.release(channel, listener); removeCallbacks(compare);
        answer = ""; result = null; normal.clear(); rows.removeAllViews(); setVisibility(GONE);
    }

    boolean showing() { return getVisibility() == VISIBLE; }
    /** The answer this panel is showing or looking up; empty when it has none. */
    String answer() { return answer; }

    /** The draft changed; the wording comparison follows after a short pause in typing. */
    void setDraft(String text) {
        String next = text == null ? "" : text; if (next.equals(draft)) return;
        draft = next; removeCallbacks(compare);
        if (result != null && result.state == ReferenceLookup.State.READY) postDelayed(compare, 350);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow(); removeCallbacks(compare); lookup.release(channel, listener);
    }

    private void difficultyControls() {
        if(difficulty!=null) return;
        difficulty=new LinearLayout(getContext());
        filterButton=button("Any difficulty",this::chooseFilter); sortButton=button("Most used",this::chooseSort);
        difficulty.addView(filterButton,new LayoutParams(0,dp(40),1)); difficulty.addView(sortButton,new LayoutParams(0,dp(40),1));
        addView(difficulty,indexOfChild(controls)+1);
    }
    private void apply(ReferenceLookup.Result update) { result = update; normal.clear(); render(); }

    private void toggled() {
        if (toggleAction == RETRY) { apply(lookup.request(channel, answer, false, listener)); return; }
        expanded = toggleAction == EXPAND;
        // When every NYT row is already listed, expanding is a request for the other sources.
        if (expanded && result != null && result.nytCount() <= ReferenceLookup.TOP) { binding = true; nytOnly.setChecked(false); binding = false; }
        render();
    }

    private void render() {
        removeCallbacks(compare); rows.removeAllViews();
        ReferenceLookup.Result r = result;
        if (r == null || r.state == ReferenceLookup.State.OFF || r.state == ReferenceLookup.State.INCOMPLETE) { setVisibility(GONE); return; }
        boolean listing = r.state == ReferenceLookup.State.READY && !r.rows.isEmpty();
        setVisibility(VISIBLE); wording.setVisibility(GONE); toggle.setVisibility(GONE);
        // The window keeps XWord Info and Source at hand in every state; inline they come with the full list.
        controls.setVisibility(window || listing && expanded ? VISIBLE : GONE); nytOnly.setVisibility(listing ? VISIBLE : INVISIBLE);
        if (window || expanded) difficultyControls();
        if(difficulty!=null) difficulty.setVisibility(listing && (window || expanded) ? VISIBLE : GONE);
        boolean filter = !expanded || nytOnly.isChecked();
        summary.setText(ReferenceText.headline(r, filter));
        if (r.state == ReferenceLookup.State.UNAVAILABLE) offer(RETRY, "Retry", "Try the clue history lookup again");
        if (!listing) return;

        // All rows that pass the filter, most used first; the wording comparison covers all of them.
        List<ReferenceTools.ClueRow> listed = new java.util.ArrayList<>(r.top(filter, -1));
        if (window || expanded) {
            if(dayFilter!=-2) listed.removeIf(row -> row.day()!=dayFilter);
            if(daySort!=0) listed.sort((a,b) -> a.day()<0 || b.day()<0 ? Integer.compare(a.day()<0?1:0,b.day()<0?1:0)
                    : daySort==1 ? Double.compare(a.average(),b.average()) : Double.compare(b.average(),a.average()));
        }
        final int[] kinds = kinds(listed);
        int same = 0, similar = 0; for (int kind : kinds) { if (kind == 2) same++; else if (kind == 1) similar++; }
        String compared = ReferenceText.wording(same, similar, !ReferenceTools.normalizedWording(draft).isEmpty(), expanded, !listed.isEmpty());
        if (!compared.isEmpty()) { wording.setText(compared); wording.setTextColor(same > 0 || similar > 0 ? AMBER : MUTED); wording.setVisibility(VISIBLE); }
        if (!expanded) {
            int end = Math.min(ReferenceLookup.TOP, listed.size());
            for (int i = 0; i < end; i++) rows.addView(row(listed.get(i), false, kinds[i]));
            String more = ReferenceText.more(r);
            if (more != null) offer(EXPAND, more, "Show the full returned history");
            return;
        }
        if (!window) offer(COLLAPSE, "Top " + ReferenceLookup.TOP + " ▴", "Show only the most used NYT clues");
        if (same > 0 || similar > 0) {
            // Matching wording first, then similar wording; each group keeps the most-used order.
            final List<Integer> order = new ArrayList<>(); for (int i = 0; i < kinds.length; i++) order.add(i);
            Collections.sort(order, new Comparator<Integer>() { @Override public int compare(Integer a, Integer b) { return kinds[b] - kinds[a]; } });
            List<ReferenceTools.ClueRow> sorted = new ArrayList<>(); int[] sortedKinds = new int[kinds.length];
            for (int i = 0; i < order.size(); i++) { sorted.add(listed.get(order.get(i))); sortedKinds[i] = kinds[order.get(i)]; }
            append(sorted, sortedKinds, !filter, 0);
        } else append(listed, kinds, !filter, 0);
    }

    private void append(final List<ReferenceTools.ClueRow> listed, final int[] kinds, final boolean mark, int start) {
        final int end = Math.min(start + PAGE, listed.size());
        for (int i = start; i < end; i++) rows.addView(row(listed.get(i), mark, kinds[i]));
        if (end >= listed.size()) return;
        final Button more = button("More (" + (listed.size() - end) + ")", null);
        more.setOnClickListener(v -> { rows.removeView(more); append(listed, kinds, mark, end); });
        rows.addView(more, new LayoutParams(-1, dp(40)));
    }

    /** 2, 1 or 0 for each listed row: same wording as the draft, similar wording, or neither. */
    private int[] kinds(List<ReferenceTools.ClueRow> listed) {
        int[] kinds = new int[listed.size()];
        String mine = ReferenceTools.normalizedWording(draft); if (mine.isEmpty()) return kinds;
        Set<String> words = ReferenceTools.wordSet(mine);
        for (int i = 0; i < kinds.length; i++) {
            ReferenceTools.ClueRow row = listed.get(i); String theirs = normal.get(row);
            if (theirs == null) { theirs = ReferenceTools.normalizedWording(row.text); normal.put(row, theirs); }
            kinds[i] = ReferenceTools.wordingKind(mine, words, theirs);
        }
        return kinds;
    }

    /** One historical clue with its year and use count; mark adds the source's NYT mark where both kinds are listed. */
    private View row(final ReferenceTools.ClueRow item, boolean mark, int kind) {
        LinearLayout line = new LinearLayout(getContext()); line.setOrientation(HORIZONTAL); line.setPadding(0, dp(3), 0, dp(3));
        TextView text = label(item.text, 15, INK); if (kind > 0) text.setTypeface(null, Typeface.BOLD);
        if (window) text.setTextIsSelectable(true);
        else line.setOnLongClickListener(v -> { copy(item.text); return true; });
        TextView meta = label(ReferenceText.meta(item, mark, kind) + (item.day()<0 && (window || expanded) ? " · ?" : ""), 12, kind > 0 ? AMBER : MUTED);
        meta.setPadding(dp(8), 0, 0, 0); meta.setContentDescription(ReferenceText.spoken(item, kind) + (item.day()<0 ? ", difficulty unknown" : ""));
        line.addView(text, new LayoutParams(0, -2, 1)); line.addView(meta, new LayoutParams(-2, -2));
        return line;
    }

    private void copy(String text) {
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("Historical clue", text));
        // Android 13 and later show their own confirmation.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(getContext(), "Copied", Toast.LENGTH_SHORT).show();
    }

    private void offer(int action, String text, String description) {
        toggleAction = action; toggle.setText(text); toggle.setContentDescription(description); toggle.setVisibility(VISIBLE);
    }

    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) {
        Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000);
        b.setPadding(dp(8), 0, dp(8), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        if (action != null) b.setOnClickListener(v -> action.run()); return b;
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
