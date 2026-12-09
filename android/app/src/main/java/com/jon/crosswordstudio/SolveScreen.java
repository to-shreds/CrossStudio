package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Test-solve mode: a blank numbered grid and the constructor's clues, with optional check and reveal.
 * It works on a {@link SolveSession} and a display-only Puzzle, so the construction is never edited.
 * The amber banner makes the mode obvious.
 */
public final class SolveScreen extends LinearLayout {
    public interface Host { void back(); }
    private static final int INK = 0xff132d32, PAPER = 0xfff4f5f1, TEAL = 0xff16736b, AMBER = 0xff8a5a0b;
    private final Puzzle source; private final SolveSession session; private Puzzle shown; private final GridView grid;
    private final TextView clue, status; private final SharedPreferences store; private final Handler handler = new Handler(Looper.getMainLooper());
    private Set<Integer> marked = new HashSet<>(); private long resumedAt = SystemClock.elapsedRealtime(); private boolean announced;
    private final Runnable save = this::saveNow;

    public SolveScreen(Context context, Puzzle construction, Host host) {
        super(context); source = construction; setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        store = context.getSharedPreferences("solve", Context.MODE_PRIVATE);
        session = new SolveSession(construction);
        try { String raw = store.getString(construction.id, null); if (raw != null) session.restore(new org.json.JSONObject(raw)); } catch (Exception ignored) { }
        shown = session.displayPuzzle(construction);
        LinearLayout banner = row(); banner.setBackgroundColor(AMBER); banner.setPadding(dp(10), dp(2), dp(10), dp(2));
        Button back = button("‹ Construction", () -> { saveNow(); host.back(); }); back.setTextColor(Color.WHITE); banner.addView(back, new LayoutParams(dp(130), dp(46)));
        TextView mode = label("TEST SOLVE · your construction is not changed", 13, Color.WHITE); mode.setTypeface(null, Typeface.BOLD); banner.addView(mode, new LayoutParams(0, -2, 1));
        addView(banner);
        status = label("", 12, 0xff546569); status.setPadding(dp(12), dp(3), dp(12), dp(1)); addView(status);
        grid = new GridView(context, new GridView.Listener() {
            public void selected(int cell, boolean repeat) { if (repeat && !shown.blocks[cell]) shown.across = !shown.across; shown.selected = cell; refresh(); }
        });
        grid.setContentDescription("Test-solve grid. Tap a square, then type. Tap again to switch Across and Down.");
        final Appearance look = Appearance.of(context); grid.setAppearance(look);
        final int sideGap = Math.round(look.keySideGapDp() * getResources().getDisplayMetrics().density);
        addView(grid, new LayoutParams(-1, 0, 1));
        clue = label("", 15, INK); clue.setPadding(dp(12), dp(6), dp(12), dp(6)); clue.setBackgroundColor(0xffe6efe9); clue.setMinLines(2); addView(clue, new LayoutParams(-1, -2));
        LinearLayout tools = row(); tools.setPadding(dp(4), 0, dp(4), 0);
        tools.addView(button("‹ Clue", () -> { shown.nextEntry(-1); refresh(); }), new LayoutParams(0, dp(42), 1));
        tools.addView(button("Check", this::checkMenu), new LayoutParams(0, dp(42), 1));
        tools.addView(button("Reveal", this::revealMenu), new LayoutParams(0, dp(42), 1));
        tools.addView(button("Rebus", this::rebus), new LayoutParams(0, dp(42), 1));
        tools.addView(button("Reset", this::resetAsk), new LayoutParams(0, dp(42), 1));
        tools.addView(button("Clue ›", () -> { shown.nextEntry(1); refresh(); }), new LayoutParams(0, dp(42), 1));
        addView(tools, new LayoutParams(-1, dp(44)));
        LinearLayout keyboard = new LinearLayout(context); keyboard.setOrientation(VERTICAL); keyboard.setBackgroundColor(Color.rgb(222, 228, 225)); keyboard.setPadding(dp(3), dp(2), dp(3), dp(3));
        for (String letters : new String[] { "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM⌫" }) {
            LinearLayout keys = row();
            for (int i = 0; i < letters.length(); i++) {
                final char ch = letters.charAt(i);
                Button key = button(Character.toString(ch), () -> { if (ch == '⌫') backspace(); else type(Character.toString(ch)); });
                key.setTextSize(look.keyTextSp); key.setTypeface(null, Typeface.BOLD); key.setBackgroundColor(Color.WHITE); key.setTextColor(INK);
                if (ch == '⌫') key.setContentDescription("Delete letter");
                LayoutParams lp = new LayoutParams(0, dp(look.keyHeightDp), 1); lp.setMargins(sideGap, dp(look.keyGapDp), sideGap, dp(look.keyGapDp)); keys.addView(key, lp);
            }
            keyboard.addView(keys);
        }
        addView(keyboard);
        grid.bind(shown); refresh();
    }

    /** Hardware keyboard input from the activity. */
    public boolean key(char letter, boolean delete) { if (delete) backspace(); else type(Character.toString(letter)); return true; }

    private void type(String token) {
        int cell = shown.selected; if (shown.blocks[cell]) return;
        if (session.revealed[cell]) { shown.moveWithinEntry(1); refresh(); return; }
        session.enter(cell, token); shown.setManualToken(cell, session.entries[cell]); marked.remove(cell);
        shown.moveWithinEntry(1); changed();
    }

    private void backspace() {
        int cell = shown.selected; if (shown.blocks[cell]) return;
        if (session.entries[cell].isEmpty() || session.revealed[cell]) { shown.moveWithinEntry(-1); cell = shown.selected; }
        if (!session.revealed[cell]) { session.enter(cell, ""); shown.setManualToken(cell, ""); marked.remove(cell); }
        changed();
    }

    private void rebus() {
        int cell = shown.selected; if (shown.blocks[cell] || session.revealed[cell]) return;
        EditText input = new EditText(getContext()); input.setSingleLine(true); input.setHint("All letters for this square");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS); input.setText(session.entries[cell]);
        new AlertDialog.Builder(getContext()).setTitle("Several letters in one square").setView(input)
            .setPositiveButton("Enter", (d, w) -> { session.enter(cell, input.getText().toString()); shown.setManualToken(cell, session.entries[cell]); marked.remove(cell); changed(); })
            .setNegativeButton("Cancel", null).show();
    }

    private List<Integer> scope(int which) {
        List<Integer> cells = new ArrayList<>();
        if (which == 0) cells.add(shown.selected);
        else if (which == 1) { Puzzle.Entry e = shown.selectedEntry(); if (e != null) for (int i : e.cells) cells.add(i); }
        else for (int i = 0; i < session.entries.length; i++) if (!session.blocks[i]) cells.add(i);
        return cells;
    }

    private void checkMenu() {
        new AlertDialog.Builder(getContext()).setTitle("Check").setItems(new String[] { "This square", "This answer", "Whole puzzle" }, (d, w) -> {
            Set<Integer> wrong = session.wrong(scope(w)); marked.removeAll(scope(w)); marked.addAll(wrong);
            grid.showTrouble(marked);
            android.widget.Toast.makeText(getContext(), wrong.isEmpty() ? "No wrong letters there. Empty squares are not checked." : wrong.size() + " wrong square" + (wrong.size() == 1 ? "" : "s") + " marked.", android.widget.Toast.LENGTH_SHORT).show();
        }).setNegativeButton("Cancel", null).show();
    }

    private void revealMenu() {
        new AlertDialog.Builder(getContext()).setTitle("Reveal").setItems(new String[] { "This square", "This answer", "Whole puzzle" }, (d, w) -> {
            Runnable go = () -> { List<Integer> cells = scope(w); session.reveal(cells); for (int i : cells) shown.setManualToken(i, session.entries[i]); marked.removeAll(cells); changed(); };
            if (w == 2) new AlertDialog.Builder(getContext()).setTitle("Reveal the whole solution?").setMessage("This shows every answer in the test solve.").setPositiveButton("Reveal", (dd, ww) -> go.run()).setNegativeButton("Cancel", null).show();
            else go.run();
        }).setNegativeButton("Cancel", null).show();
    }

    private void resetAsk() {
        new AlertDialog.Builder(getContext()).setTitle("Start the test solve over?").setMessage("This clears only your solving letters. The construction is not changed.")
            .setPositiveButton("Reset", (d, w) -> { session.reset(); shown = session.displayPuzzle(source); grid.bind(shown); marked.clear(); grid.showTrouble(marked); announced = false; resumedAt = SystemClock.elapsedRealtime(); changed(); })
            .setNegativeButton("Cancel", null).show();
    }

    private void changed() { grid.showTrouble(marked); refresh(); handler.removeCallbacks(save); handler.postDelayed(save, 400); }

    private void refresh() {
        grid.invalidate();
        Puzzle.Entry e = shown.selectedEntry();
        if (e == null) clue.setText("Select a white square.");
        else { Puzzle.Clue c = source.clue(e); String text = c == null || c.text.trim().isEmpty() ? "(no clue written yet)" : c.text.trim(); clue.setText(e.number + (e.across ? " Across: " : " Down: ") + text); }
        int filled = session.filled(), open = session.open();
        String s = filled + " of " + open + " squares filled";
        if (session.full() && session.solved()) {
            s = "Solved" + (session.everRevealed ? " (with reveals)" : "") + " in " + minutes(totalMs()) + ".";
            if (!announced) { announced = true; android.widget.Toast.makeText(getContext(), "Solved! Every square is right.", android.widget.Toast.LENGTH_LONG).show(); }
        } else if (session.full()) s += ". The grid is full, but at least one square is wrong. Use Check to find it.";
        status.setText(s);
    }

    private long totalMs() { return session.elapsedMs + SystemClock.elapsedRealtime() - resumedAt; }
    private static String minutes(long ms) { long s = ms / 1000; return s / 60 + ":" + String.format(java.util.Locale.US, "%02d", s % 60); }

    /** Saves solving progress under its own key, never in the construction or its history. */
    public void saveNow() {
        handler.removeCallbacks(save);
        long now = SystemClock.elapsedRealtime(); session.elapsedMs += now - resumedAt; resumedAt = now;
        store.edit().putString(source.id, session.toJson().toString()).apply();
    }

    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) { Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setPadding(dp(2), 0, dp(2), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setOnClickListener(v -> action.run()); return b; }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
