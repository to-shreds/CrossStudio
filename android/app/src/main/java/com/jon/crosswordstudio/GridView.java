package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.HashSet;
import java.util.Set;

/** Native canvas with fit-to-screen, pinch zoom, drag, and touch selection. */
public final class GridView extends View {
    public interface Listener {
        void selected(int cell, boolean repeat);
        /** A long press on a square selects it and asks for the answer actions. */
        default void longPressed(int cell) { }
    }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private final ScaleGestureDetector scaleGesture;
    private Puzzle puzzle;
    private float zoom = 1, offsetX, offsetY, cell, originX, originY;
    private float downX, downY, previousX, previousY;
    private boolean dragged, longPressDone;
    private final Runnable longPress;
    private Set<Integer> trouble = new HashSet<>(), protectedSquares = new HashSet<>();

    public GridView(Context context, Listener listener) {
        super(context); this.listener = listener;
        longPress = () -> {
            if (dragged || puzzle == null || cell <= 0) return;
            int x = (int) Math.floor((downX - originX) / cell), y = (int) Math.floor((downY - originY) / cell);
            if (x < 0 || x >= puzzle.size || y < 0 || y >= puzzle.size) return;
            longPressDone = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            listener.longPressed(y * puzzle.size + x);
        };
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setContentDescription("Crossword grid. Tap a square to select it. Tap again to switch Across and Down. Pinch to zoom.");
        setFocusable(true);
        scaleGesture = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoom = Math.max(1, Math.min(3, zoom * detector.getScaleFactor()));
                dragged = true; clampOffsets(); invalidate(); return true;
            }
        });
    }

    public void bind(Puzzle p) { puzzle = p; invalidate(); }
    public void resetZoom() { zoom = 1; offsetX = offsetY = 0; invalidate(); }
    public void toggleZoom() {
        if (zoom > 1.05) { resetZoom(); return; }
        zoom = 2;
        if (puzzle != null) {
            float side = Math.min(getWidth() - 16, getHeight() - 16) * zoom;
            offsetX = -(puzzle.selected % puzzle.size + .5f - puzzle.size / 2f) * side / puzzle.size;
            offsetY = -(puzzle.selected / puzzle.size + .5f - puzzle.size / 2f) * side / puzzle.size;
        }
        clampOffsets(); invalidate();
    }
    public void showTrouble(Set<Integer> trouble) { this.trouble = trouble; invalidate(); }
    /** Repair previews mark protected squares with a tint and a corner mark. */
    public void showProtected(Set<Integer> squares) { protectedSquares = squares; invalidate(); }

    private void clampOffsets() {
        float side = Math.min(getWidth() - 16, getHeight() - 16) * zoom;
        float maxX = Math.max(0, (side - getWidth()) / 2 + 8), maxY = Math.max(0, (side - getHeight()) / 2 + 8);
        offsetX = Math.max(-maxX, Math.min(maxX, offsetX)); offsetY = Math.max(-maxY, Math.min(maxY, offsetY));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (puzzle == null) return;
        int n = puzzle.size;
        float side = Math.min(getWidth() - 16, getHeight() - 16) * zoom;
        cell = side / n; originX = (getWidth() - side) / 2 + offsetX; originY = (getHeight() - side) / 2 + offsetY;
        int[] numbers = new int[n * n];
        for (Puzzle.Entry e : puzzle.entries()) numbers[e.cells[0]] = e.number;
        Puzzle.Entry selected = puzzle.selectedEntry();
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n * n; i++) {
            float x = originX + i % n * cell, y = originY + i / n * cell;
            int fill = Color.WHITE;
            if (puzzle.blocks[i]) fill = Color.rgb(25, 43, 47);
            else if (trouble.contains(i)) fill = Color.rgb(255, 229, 224);
            else if (protectedSquares.contains(i)) fill = Color.rgb(226, 236, 248);
            else if (selected != null && selected.contains(i)) fill = Color.rgb(224, 239, 232);
            if (i == puzzle.selected) fill = puzzle.blocks[i] ? Color.rgb(91, 85, 49) : Color.rgb(242, 211, 132);
            paint.setColor(fill); canvas.drawRect(x, y, x + cell, y + cell, paint);
            if (!puzzle.blocks[i]) {
                if (numbers[i] > 0) {
                    paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                    paint.setTextAlign(Paint.Align.LEFT); paint.setColor(Color.rgb(40, 61, 60));
                    paint.setTextSize(Math.max(7, cell * .26f));
                    canvas.drawText(Integer.toString(numbers[i]), x + cell * .06f, y + cell * .28f, paint);
                }
                String token = puzzle.displayedToken(i); boolean fixed = puzzle.manual[i] != ' ';
                if (!token.trim().isEmpty()) {
                    paint.setTypeface(Typeface.create("sans-serif", fixed ? Typeface.BOLD : Typeface.NORMAL));
                    paint.setColor(fixed ? Color.rgb(16, 42, 45) : Color.rgb(111, 129, 133));
                    paint.setTextAlign(Paint.Align.CENTER);
                    float size = cell * (token.length() == 1 ? .61f : token.length() <= 3 ? .35f : .25f);
                    paint.setTextSize(size);
                    if (token.length() <= 4) {
                        float width = paint.measureText(token); if (width > cell * .9f) paint.setTextSize(size * cell * .9f / width);
                        canvas.drawText(token, x + cell / 2, y + cell * .78f, paint);
                    } else {
                        int chunk = (token.length() + 2) / 3;
                        for (int start = 0, row = 0; start < token.length(); start += chunk, row++) canvas.drawText(token.substring(start, Math.min(token.length(), start + chunk)), x + cell / 2, y + cell * (.43f + row * .24f), paint);
                    }
                }
                if (protectedSquares.contains(i)) {
                    paint.setColor(Color.rgb(52, 92, 140)); float m = cell * .22f;
                    canvas.drawRect(x + cell - m - cell * .05f, y + cell * .05f, x + cell - cell * .05f, y + cell * .05f + m, paint);
                }
                if (puzzle.circles[i]) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(1f, cell * .025f)); paint.setColor(Color.rgb(90,100,99));
                    canvas.drawOval(x + cell * .06f, y + cell * .06f, x + cell * .94f, y + cell * .94f, paint); paint.setStyle(Paint.Style.FILL);
                }
            }
        }
        paint.setColor(Color.rgb(41, 56, 59)); paint.setStrokeWidth(Math.max(1f, cell / 40));
        for (int i = 0; i <= n; i++) {
            canvas.drawLine(originX + i * cell, originY, originX + i * cell, originY + side, paint);
            canvas.drawLine(originX, originY + i * cell, originX + side, originY + i * cell, paint);
        }
        if (puzzle.selected >= 0) {
            int i = puzzle.selected; paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(2, cell * .065f)); paint.setColor(Color.rgb(175, 122, 22));
            canvas.drawRect(originX + i % n * cell + 1, originY + i / n * cell + 1, originX + (i % n + 1) * cell - 1, originY + (i / n + 1) * cell - 1, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        scaleGesture.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = previousX = event.getX(); downY = previousY = event.getY(); dragged = false; longPressDone = false;
                removeCallbacks(longPress); postDelayed(longPress, android.view.ViewConfiguration.getLongPressTimeout()); return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > 10 * getResources().getDisplayMetrics().density) dragged = true;
                if (dragged || event.getPointerCount() > 1) removeCallbacks(longPress);
                if (zoom > 1.01 && event.getPointerCount() == 1 && !scaleGesture.isInProgress()) {
                    offsetX += event.getX() - previousX; offsetY += event.getY() - previousY; clampOffsets(); invalidate();
                }
                previousX = event.getX(); previousY = event.getY(); return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (!dragged && !longPressDone && puzzle != null && cell > 0) {
                    int x = (int) Math.floor((event.getX() - originX) / cell), y = (int) Math.floor((event.getY() - originY) / cell);
                    if (x >= 0 && x < puzzle.size && y >= 0 && y < puzzle.size) {
                        int index = y * puzzle.size + x;
                        listener.selected(index, index == puzzle.selected);
                        performClick();
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL: case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(longPress); return true;
            default: return true;
        }
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}
