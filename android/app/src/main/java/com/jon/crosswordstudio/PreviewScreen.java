package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Read-only submission preview. The solver view shows the numbered empty grid and the clues and never
 * shows an answer; the editor view adds the filled grid and each answer beside its clue. Nothing here
 * can be edited.
 */
public final class PreviewScreen extends LinearLayout {
    private static final int INK = 0xff132d32, PAPER = 0xfff4f5f1, TEAL = 0xff16736b, MUTED = 0xff546569;
    private final SubmissionData data; private final LinearLayout body; private final Button solver, editor; private boolean editorView;

    public PreviewScreen(Context context, SubmissionData data, Runnable back) {
        super(context); this.data = data; setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(INK);
        Button b = button("‹ Grid", back); b.setTextColor(Color.WHITE); header.addView(b, new LayoutParams(dp(80), dp(48)));
        TextView title = label("Submission preview", 20, Color.WHITE); title.setTypeface(null, Typeface.BOLD); header.addView(title, new LayoutParams(0, -2, 1)); addView(header);
        LinearLayout toggle = row(); toggle.setPadding(dp(8), 0, dp(8), 0);
        solver = button("Solver view", () -> { editorView = false; render(); }); editor = button("Editor view", () -> { editorView = true; render(); });
        toggle.addView(solver, new LayoutParams(0, dp(46), 1)); toggle.addView(editor, new LayoutParams(0, dp(46), 1)); addView(toggle);
        ScrollView scroll = new ScrollView(context); body = new LinearLayout(context); body.setOrientation(VERTICAL); body.setPadding(dp(12), dp(4), dp(12), dp(16));
        scroll.addView(body); addView(scroll, new LayoutParams(-1, 0, 1));
        render();
    }

    public boolean editorView() { return editorView; }

    private void render() {
        body.removeAllViews();
        solver.setTypeface(null, editorView ? Typeface.NORMAL : Typeface.BOLD); editor.setTypeface(null, editorView ? Typeface.BOLD : Typeface.NORMAL);
        solver.setTextColor(editorView ? MUTED : TEAL); editor.setTextColor(editorView ? TEAL : MUTED);
        String title = data.title.trim().isEmpty() ? "Untitled" : data.title.trim();
        TextView t = label(title + (data.author.trim().isEmpty() ? "" : "\nby " + data.author.trim()), 17, INK); t.setTypeface(null, Typeface.BOLD); body.addView(t);
        body.addView(label(editorView ? "Editor view: answers shown. Read only." : "Solver view: no answers are shown. Read only.", 12, MUTED));
        GridPicture grid = new GridPicture(getContext(), data, editorView);
        grid.setContentDescription(editorView ? "Filled answer grid" : "Empty numbered grid");
        body.addView(grid, new LayoutParams(-1, dp(340)));
        for (boolean across : new boolean[] { true, false }) {
            TextView h = label(across ? "Across" : "Down", 16, TEAL); h.setTypeface(null, Typeface.BOLD); h.setPadding(0, dp(12), 0, dp(4)); body.addView(h);
            StringBuilder s = new StringBuilder();
            for (SubmissionData.Entry e : data.entries()) if (e.across == across) {
                String clue = data.clue(e).trim();
                s.append(e.number).append(". ").append(clue.isEmpty() ? "(no clue yet)" : clue);
                if (editorView) s.append("  ").append(data.answerWithRebuses(e));
                s.append('\n');
            }
            body.addView(label(s.toString().trim(), 14, INK));
        }
    }

    /** A static drawing of the grid: numbers and circles always; letters only in the editor view. */
    static final class GridPicture extends View {
        final SubmissionData d; final boolean answers; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        GridPicture(Context c, SubmissionData d, boolean answers) { super(c); this.d = d; this.answers = answers; }
        @Override protected void onDraw(Canvas c) {
            int n = d.size; float side = Math.min(getWidth(), getHeight()) - 4, unit = side / n, ox = (getWidth() - side) / 2, oy = 2;
            int[] numbers = d.numbers();
            for (int i = 0; i < n * n; i++) {
                float x = ox + i % n * unit, y = oy + i / n * unit;
                p.setStyle(Paint.Style.FILL); p.setColor(d.block(i) ? 0xff132d32 : Color.WHITE); c.drawRect(x, y, x + unit, y + unit, p);
                if (d.block(i)) continue;
                if (numbers[i] > 0) { p.setColor(0xff283d3c); p.setTextAlign(Paint.Align.LEFT); p.setTextSize(Math.max(6, unit * .28f)); p.setTypeface(Typeface.DEFAULT); c.drawText(Integer.toString(numbers[i]), x + unit * .06f, y + unit * .3f, p); }
                if (d.circles[i]) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(0xff5a6463); c.drawCircle(x + unit / 2, y + unit / 2, unit * .45f, p); p.setStyle(Paint.Style.FILL); }
                if (answers) {
                    String token = d.token(i); if (token.isEmpty()) continue;
                    p.setColor(INK); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT_BOLD);
                    float size = unit * (token.length() == 1 ? .6f : .3f); p.setTextSize(size);
                    float w = p.measureText(token); if (w > unit * .9f) p.setTextSize(size * unit * .9f / w);
                    c.drawText(token, x + unit / 2, y + unit * .78f, p);
                }
            }
            p.setStyle(Paint.Style.STROKE); p.setColor(0xff73817e); p.setStrokeWidth(1);
            for (int k = 0; k <= n; k++) { c.drawLine(ox + k * unit, oy, ox + k * unit, oy + side, p); c.drawLine(ox, oy + k * unit, ox + side, oy + k * unit, p); }
        }
    }

    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) { Button b = new Button(getContext()); b.setText(value); b.setTextSize(14); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setMinWidth(0); b.setOnClickListener(v -> action.run()); return b; }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
