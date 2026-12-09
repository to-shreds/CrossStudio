package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * The padlock of the entry row: drawn closed and solid while the selected answer is locked, open
 * and outlined while it is not, so the state does not rest on color. The activity sets the content
 * description ("Lock answer", "Unlock answer", or the reason it is unavailable) and the click action.
 */
public final class PadlockButton extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shackle = new Path();
    private final RectF box = new RectF();
    private boolean locked;

    public PadlockButton(Context context) { super(context); setClickable(true); setFocusable(true); }

    public void setLocked(boolean value) { if (locked != value) { locked = value; invalidate(); } }
    public boolean locked() { return locked; }

    /** Screen readers announce it as a button. */
    @Override public CharSequence getAccessibilityClassName() { return android.widget.Button.class.getName(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float u = Math.min(getWidth(), getHeight()) / 13f, cx = getWidth() / 2f, top = getHeight() / 2f - u * 0.4f;
        int ink = locked ? Color.rgb(19,45,50) : Color.rgb(84,101,105);
        paint.setColor(ink); paint.setStrokeWidth(u * 1.05f); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        // The shackle: closed, both legs meet the body; open, it is lifted and one leg hangs free.
        float lift = locked ? 0 : u * 1.5f, r = u * 2f;
        shackle.reset();
        shackle.moveTo(cx - r, top);
        shackle.lineTo(cx - r, top - u * 1.3f - lift);
        box.set(cx - r, top - u * 1.3f - lift - r, cx + r, top - u * 1.3f - lift + r);
        shackle.arcTo(box, 180, 180);
        shackle.lineTo(cx + r, locked ? top : top - u * 1.5f);
        paint.setStyle(Paint.Style.STROKE); canvas.drawPath(shackle, paint);
        // The body: solid when locked, an outline when open.
        box.set(cx - u * 3.1f, top, cx + u * 3.1f, top + u * 4.6f);
        paint.setStyle(locked ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        canvas.drawRoundRect(box, u * 0.8f, u * 0.8f, paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(locked ? Color.rgb(235,240,235) : ink);
        canvas.drawCircle(cx, top + u * 2.3f, u * 0.75f, paint);
    }
}
