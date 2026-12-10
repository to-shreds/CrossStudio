package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.Set;

/**
 * Native canvas with fit-to-screen, pinch zoom, drag, and touch selection. The one place that
 * shows the state of every square: {@link GridLook} decides the fill and the marks of a square
 * and where each mark sits; this class draws them with the colors and sizes of an
 * {@link Appearance}. With the standard appearance, a square without a lock, a repeat or trouble
 * is drawn as 1.0 drew it.
 */
public final class GridView extends View {
    public interface Listener {
        void selected(int cell, boolean repeat);
        /** A long press on a square selects it and asks for the answer actions. */
        default void longPressed(int cell) { }
    }
    private static final int[] NONE = new int[0];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final char[] glyphs = new char[4];
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL), bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Listener listener;
    private final ScaleGestureDetector scaleGesture;
    private Puzzle puzzle;
    private Appearance appearance = Appearance.standard();
    private float zoom = 1, offsetX, offsetY, cell, originX, originY, gridWidth, gridHeight;
    private float downX, downY, previousX, previousY;
    private boolean dragged, longPressDone;
    private final Runnable longPress;
    /** The squares each overlay marks, copied when it is shown. */
    private int[] troubleCells = NONE, protectedCells = NONE, strictCells = NONE, advisoryCells = NONE;
    /** The overlays as GridLook state bits per square; rebuilt only when an overlay or the grid size changes. */
    private int[] overlay = NONE;
    private boolean overlayStale = true;
    /** A preview shows only this part of the grid, fitted to the view. windowColumns is 0 for the whole grid. */
    private int windowColumn, windowRow, windowColumns, windowRows;
    private String description = "";

    public GridView(Context context, Listener listener) {
        super(context); this.listener = listener;
        longPress = () -> {
            if (dragged || puzzle == null || cell <= 0) return;
            int x = (int) Math.floor((downX - originX) / cell), y = (int) Math.floor((downY - originY) / cell);
            if (!shows(x, y)) return;
            longPressDone = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            listener.longPressed(y * puzzle.size + x);
        };
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setFocusable(true);
        describe();
        scaleGesture = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                if (windowColumns > 0) return true;
                zoom = Math.max(1, Math.min(3, zoom * detector.getScaleFactor()));
                dragged = true; clampOffsets(); invalidate(); return true;
            }
        });
    }

    public void bind(Puzzle p) { puzzle = p; describe(); invalidate(); }
    void viewportFrom(GridView other) { zoom = other.zoom; offsetX = other.offsetX; offsetY = other.offsetY; invalidate(); }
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
    /** Squares the fill search is stuck on, or that a preview changes: a tint and a corner flag. */
    public void showTrouble(Set<Integer> trouble) { troubleCells = cells(trouble); overlayChanged(); }
    /** Repair previews mark protected squares with a tint and a corner mark. */
    public void showProtected(Set<Integer> squares) { protectedCells = cells(squares); overlayChanged(); }
    /**
     * Repeated answers. The caller passes every square of every answer in a repeat family: strict
     * squares get a solid bar under the letter and the strict tint, advisory squares a dashed bar
     * and the advisory tint. A square in several families, or in both sets, carries one bar.
     */
    public void showRepeats(Set<Integer> strictCells, Set<Integer> advisoryCells) {
        this.strictCells = cells(strictCells); this.advisoryCells = cells(advisoryCells); overlayChanged();
    }
    public void clearRepeats() { strictCells = advisoryCells = NONE; overlayChanged(); }

    /** Colors and sizes. The canvas color becomes the view's background; a grid that is never
     * given an appearance keeps the standard colors on a transparent background, as in 1.0. */
    public void setAppearance(Appearance appearance) {
        this.appearance = appearance == null ? Appearance.standard() : appearance;
        setBackgroundColor(this.appearance.canvas); invalidate();
    }
    public Appearance appearance() { return appearance; }

    /** Shows only part of the grid, fitted to the view, for a small preview. Zoom and drag are off. */
    public void showWindow(int column, int row, int columns, int rows) {
        windowColumn = column; windowRow = row; windowColumns = columns; windowRows = rows; invalidate();
    }

    private static int[] cells(Set<Integer> set) {
        if (set == null || set.isEmpty()) return NONE;
        int[] out = new int[set.size()]; int k = 0;
        for (Integer cell : set) out[k++] = cell == null ? -1 : cell;
        return out;
    }

    private void overlayChanged() { overlayStale = true; describe(); invalidate(); }

    private void rebuildOverlay(int count) {
        if (overlay.length != count) overlay = new int[count]; else java.util.Arrays.fill(overlay, 0);
        mark(troubleCells, GridLook.TROUBLE); mark(protectedCells, GridLook.PROTECTED); mark(strictCells, GridLook.STRICT); mark(advisoryCells, GridLook.ADVISORY);
        overlayStale = false;
    }

    private void mark(int[] cells, int bit) { for (int cell : cells) if (cell >= 0 && cell < overlay.length) overlay[cell] |= bit; }

    private boolean shows(int column, int row) {
        if (puzzle == null || column < 0 || row < 0 || column >= puzzle.size || row >= puzzle.size) return false;
        return windowColumns <= 0 || column >= windowColumn && column < windowColumn + windowColumns && row >= windowRow && row < windowRow + windowRows;
    }

    private void clampOffsets() {
        float side = Math.min(getWidth() - 16, getHeight() - 16) * zoom;
        float maxX = Math.max(0, (side - getWidth()) / 2 + 8), maxY = Math.max(0, (side - getHeight()) / 2 + 8);
        offsetX = Math.max(-maxX, Math.min(maxX, offsetX)); offsetY = Math.max(-maxY, Math.min(maxY, offsetY));
    }

    /** Places the grid in the view: the whole grid with zoom and drag (1.0), or the preview window. */
    private void place(int n) {
        float room = 2 * GridLook.MARGIN_PX;
        if (windowColumns > 0) {
            cell = Math.min((getWidth() - room) / windowColumns, (getHeight() - room) / windowRows);
            gridWidth = windowColumns * cell; gridHeight = windowRows * cell;
            originX = (getWidth() - gridWidth) / 2 - windowColumn * cell; originY = (getHeight() - gridHeight) / 2 - windowRow * cell;
        } else {
            float side = Math.min(getWidth() - room, getHeight() - room) * zoom;
            cell = side / n; gridWidth = gridHeight = side;
            originX = (getWidth() - side) / 2 + offsetX; originY = (getHeight() - side) / 2 + offsetY;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final Puzzle p = puzzle;
        if (p == null) return;
        final Appearance a = appearance;
        final int n = p.size, count = n * n;
        place(n);
        if (overlayStale || overlay.length != count) rebuildOverlay(count);
        final int firstColumn = windowColumns > 0 ? windowColumn : 0, firstRow = windowColumns > 0 ? windowRow : 0;
        final int columns = windowColumns > 0 ? windowColumns : n, rows = windowColumns > 0 ? windowRows : n;
        // One lock lookup per frame; none at all for a puzzle without locks.
        final String[] held = p.lockTokens.isEmpty() ? null : p.lockedTokens();
        // The selected answer is the run of light squares through the selected square.
        final int selected = p.selected >= 0 && p.selected < count ? p.selected : -1;
        int answerFirst = -1, answerLast = -1;
        final int answerStep = p.across ? 1 : n;
        if (selected >= 0 && !p.blocks[selected]) {
            answerFirst = answerLast = selected;
            if (p.across) {
                int rowStart = selected - selected % n, rowEnd = rowStart + n - 1;
                while (answerFirst > rowStart && !p.blocks[answerFirst - 1]) answerFirst--;
                while (answerLast < rowEnd && !p.blocks[answerLast + 1]) answerLast++;
            } else {
                while (answerFirst - n >= 0 && !p.blocks[answerFirst - n]) answerFirst -= n;
                while (answerLast + n < count && !p.blocks[answerLast + n]) answerLast += n;
            }
        }
        final boolean warm = p.suggestion != null && p.warmSolution != null && p.warmSolution.length == count;
        final float numberSize = Math.max(GridLook.NUMBER_MIN_PX, cell * GridLook.NUMBER_SIZE * a.numberScale);
        final float numberBaseline = cell * GridLook.numberBaseline(a.numberScale);
        paint.setStyle(Paint.Style.FILL);
        int number = 0;
        for (int i = 0; i < count; i++) {
            final int column = i % n, row = i / n;
            final boolean block = p.blocks[i];
            // A light square that starts an Across or a Down answer takes the next clue number.
            int label = 0;
            if (!block && (column == 0 || p.blocks[i - 1] || row == 0 || p.blocks[i - n])) label = ++number;
            if (column < firstColumn || column >= firstColumn + columns || row < firstRow || row >= firstRow + rows) continue;
            final float x = originX + column * cell, y = originY + row * cell;
            int state = overlay[i];
            if (block) state |= GridLook.BLOCK;
            if (i == selected) state |= GridLook.CURSOR;
            if (i >= answerFirst && i <= answerLast && (i - answerFirst) % answerStep == 0) state |= GridLook.ANSWER;
            if (!block && p.manual[i] != ' ') state |= GridLook.ENTERED;
            if (held != null && held[i] != null) state |= GridLook.LOCKED;
            if (p.circles[i]) state |= GridLook.CIRCLE;
            paint.setColor(GridLook.fill(state, a)); canvas.drawRect(x, y, x + cell, y + cell, paint);
            if (block) continue;
            final int marks = GridLook.marks(state);
            // The marks under the letter go down first: where the tail of a Q reaches the repeat bar, the letter stays whole.
            if ((marks & GridLook.MARK_TROUBLE) != 0) drawFlag(canvas, x, y, a.troubleMark);
            if ((marks & GridLook.MARK_STRICT) != 0) drawRepeat(canvas, x, y, true, a.strictMark);
            else if ((marks & GridLook.MARK_ADVISORY) != 0) drawRepeat(canvas, x, y, false, a.advisoryMark);
            if ((marks & GridLook.MARK_LOCK) != 0) drawLock(canvas, x, y, a.lock);
            if (label > 0) {
                paint.setTypeface(regular); paint.setTextAlign(Paint.Align.LEFT); paint.setColor(a.number); paint.setTextSize(numberSize);
                canvas.drawText(glyphs, 0, digits(label), x + cell * GridLook.NUMBER_LEFT, y + numberBaseline, paint);
            }
            drawLetter(canvas, p, i, warm, x, y, state, marks, a);
            if ((marks & GridLook.MARK_PROTECTED) != 0) drawProtected(canvas, x, y, a.protectedMark);
            if ((marks & GridLook.MARK_CIRCLE) != 0) drawRing(canvas, x, y, a.ring);
        }
        drawLines(canvas, firstColumn, firstRow, columns, rows, a.line);
        if (selected >= 0 && shows(selected % n, selected / n)) drawCursor(canvas, originX + selected % n * cell, originY + selected / n * cell, a.cursor);
    }

    /** Writes a clue number into the glyph buffer and returns its length. */
    private int digits(int value) {
        int length = value >= 1000 ? 4 : value >= 100 ? 3 : value >= 10 ? 2 : 1;
        for (int k = length - 1; k >= 0; k--) { glyphs[k] = (char) ('0' + value % 10); value /= 10; }
        return length;
    }

    /** The letter or rebus of a square, as Puzzle.displayedToken gives it, without building a String for one letter. */
    private void drawLetter(Canvas canvas, Puzzle p, int i, boolean warm, float x, float y, int state, int marks, Appearance a) {
        String text = null; char letter = 0;
        if (p.manual[i] != ' ') { if (p.rebus[i] != null) text = p.rebus[i]; else letter = p.manual[i]; }
        else if (p.draftSuggestions != null) letter = p.draftSuggestions[i];
        else if (warm) text = p.warmSolution[i];
        else if (p.suggestion != null && i < p.suggestion.length) letter = p.suggestion[i];
        final int length = text != null ? visible(text) : letter > ' ' ? 1 : 0;
        if (length == 0) return;
        paint.setTypeface(GridLook.bold(state) ? bold : regular); paint.setColor(GridLook.ink(state, a)); paint.setTextAlign(Paint.Align.CENTER);
        final float standard = length == 1 ? GridLook.LETTER_SIZE : length <= GridLook.REBUS_SHORT ? GridLook.REBUS_SIZE : GridLook.LONG_SIZE;
        final float size = cell * standard * a.letterScale;
        paint.setTextSize(size);
        final float middle = x + cell / 2;
        if (length <= GridLook.ONE_LINE) {
            // A custom size grows the letter about its middle, so it stays clear of the number above and the marks below.
            final float baseline = y + cell * GridLook.lineBaseline(length, standard, a.letterScale, marks), widest = cell * GridLook.LETTER_FIT;
            if (text == null) {
                glyphs[0] = letter;
                float width = paint.measureText(glyphs, 0, 1); if (width > widest) paint.setTextSize(size * widest / width);
                canvas.drawText(glyphs, 0, 1, middle, baseline, paint);
            } else {
                float width = paint.measureText(text); if (width > widest) paint.setTextSize(size * widest / width);
                canvas.drawText(text, middle, baseline, paint);
            }
        } else {
            // A long rebus takes three rows; with a mark under the letter the rows close up to leave the bottom strip free.
            final int chunk = (length + GridLook.ROWS - 1) / GridLook.ROWS;
            final float pitch = (marks & GridLook.MARKS_BELOW) != 0 ? GridLook.ROW_PITCH_TIGHT : GridLook.ROW_PITCH;
            for (int start = 0, line = 0; start < length; start += chunk, line++)
                canvas.drawText(text, start, Math.min(length, start + chunk), middle, y + cell * (GridLook.ROW_BASELINE + line * pitch), paint);
        }
    }

    /** The length of a token that has something to show, or 0 for a null or blank one. */
    private static int visible(String text) {
        if (text == null) return 0;
        for (int k = 0; k < text.length(); k++) if (text.charAt(k) > ' ') return text.length();
        return 0;
    }

    /** Repair preview: a solid square in the top right corner (1.0). */
    private void drawProtected(Canvas canvas, float x, float y, int color) {
        final float size = cell * GridLook.PROTECTED_SIZE, inset = cell * GridLook.PROTECTED_INSET;
        paint.setColor(color);
        canvas.drawRect(x + cell - size - inset, y + inset, x + cell - inset, y + inset + size, paint);
    }

    /** Circle: a thin ring just inside the square (1.0). */
    private void drawRing(Canvas canvas, float x, float y, int color) {
        final float inset = cell * GridLook.RING_INSET;
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(GridLook.RING_MIN_PX, cell * GridLook.RING_STROKE)); paint.setColor(color);
        canvas.drawOval(x + inset, y + inset, x + cell - inset, y + cell - inset, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Trouble: a solid corner flag in the bottom left corner, its right angle in the corner. */
    private void drawFlag(Canvas canvas, float x, float y, int color) {
        final float left = x + cell * GridLook.FLAG_LEFT, right = x + cell * GridLook.FLAG_RIGHT, top = y + cell * GridLook.FLAG_TOP, bottom = y + cell * GridLook.FLAG_BOTTOM;
        paint.setColor(color);
        path.rewind(); path.moveTo(left, top); path.lineTo(right, bottom); path.lineTo(left, bottom); path.close();
        canvas.drawPath(path, paint);
    }

    /** Repeat: a bar under the letter. Strict is one solid bar; advisory is the same bar broken into dashes. */
    private void drawRepeat(Canvas canvas, float x, float y, boolean strict, int color) {
        final float top = y + cell * GridLook.REPEAT_TOP, bottom = top + Math.max(GridLook.REPEAT_MIN_PX, cell * (GridLook.REPEAT_BOTTOM - GridLook.REPEAT_TOP));
        paint.setColor(color);
        if (strict) { canvas.drawRect(x + cell * GridLook.REPEAT_LEFT, top, x + cell * GridLook.REPEAT_RIGHT, bottom, paint); return; }
        for (int dash = 0; dash < GridLook.REPEAT_DASHES; dash++) {
            final float left = x + cell * (GridLook.REPEAT_LEFT + dash * (GridLook.REPEAT_DASH + GridLook.REPEAT_GAP));
            canvas.drawRect(left, top, left + cell * GridLook.REPEAT_DASH, bottom, paint);
        }
    }

    /** Lock: a padlock in the bottom right corner, a solid body under a half-ring shackle. */
    private void drawLock(Canvas canvas, float x, float y, int color) {
        final float left = x + cell * GridLook.LOCK_LEFT, right = x + cell * GridLook.LOCK_RIGHT, top = y + cell * GridLook.LOCK_TOP, bottom = y + cell * GridLook.LOCK_BOTTOM;
        final float bodyTop = y + cell * GridLook.LOCK_BODY_TOP, stroke = Math.max(GridLook.LOCK_STROKE_MIN_PX, cell * GridLook.LOCK_SHACKLE_STROKE);
        final float shackleLeft = left + cell * GridLook.LOCK_SHACKLE_INSET + stroke / 2, shackleRight = right - cell * GridLook.LOCK_SHACKLE_INSET - stroke / 2, shackleTop = top + stroke / 2;
        paint.setColor(color);
        canvas.drawRect(left, bodyTop, right, bottom, paint);
        // The upper half of an oval centered on the top of the body.
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(stroke);
        canvas.drawArc(shackleLeft, shackleTop, shackleRight, 2 * bodyTop - shackleTop, 180, 180, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Grid lines over the squares (1.0). */
    private void drawLines(Canvas canvas, int firstColumn, int firstRow, int columns, int rows, int color) {
        final float left = originX + firstColumn * cell, top = originY + firstRow * cell;
        paint.setColor(color); paint.setStrokeWidth(Math.max(GridLook.LINE_MIN_PX, cell / GridLook.LINE_DIVISOR));
        for (int i = 0; i <= columns; i++) canvas.drawLine(left + i * cell, top, left + i * cell, top + gridHeight, paint);
        for (int i = 0; i <= rows; i++) canvas.drawLine(left, top + i * cell, left + gridWidth, top + i * cell, paint);
    }

    /** The selected square: a thick outline over the grid lines (1.0). */
    private void drawCursor(Canvas canvas, float x, float y, int color) {
        final float inset = GridLook.CURSOR_INSET_PX;
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(GridLook.CURSOR_MIN_PX, cell * GridLook.CURSOR_STROKE)); paint.setColor(color);
        canvas.drawRect(x + inset, y + inset, x + cell - inset, y + cell - inset, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Keeps the content description on the selected square: where it is and what state it is in. */
    private void describe() {
        final Puzzle p = puzzle; String next;
        if (p == null) next = "Crossword grid";
        else {
            final int n = p.size, count = n * n, selected = p.selected;
            if (selected < 0 || selected >= count) next = GridLook.describe(n, 0, p.across, 0, 0, null, 0);
            else if (p.blocks[selected]) next = GridLook.describe(n, 0, p.across, 0, 0, null, GridLook.BLOCK);
            else {
                final int step = p.across ? 1 : n; int first = selected, last = selected;
                if (p.across) { int rowStart = selected - selected % n, rowEnd = rowStart + n - 1; while (first > rowStart && !p.blocks[first - 1]) first--; while (last < rowEnd && !p.blocks[last + 1]) last++; }
                else { while (first - n >= 0 && !p.blocks[first - n]) first -= n; while (last + n < count && !p.blocks[last + n]) last += n; }
                int number = 0;
                for (int i = 0; i <= first; i++) if (!p.blocks[i] && (i % n == 0 || p.blocks[i - 1] || i < n || p.blocks[i - n])) number++;
                int state = p.manual[selected] != ' ' ? GridLook.ENTERED : 0;
                if (p.lockedCell(selected)) state |= GridLook.LOCKED;
                if (p.circles[selected]) state |= GridLook.CIRCLE;
                if (contains(strictCells, selected)) state |= GridLook.STRICT;
                if (contains(advisoryCells, selected)) state |= GridLook.ADVISORY;
                if (contains(troubleCells, selected)) state |= GridLook.TROUBLE;
                if (contains(protectedCells, selected)) state |= GridLook.PROTECTED;
                next = GridLook.describe(n, number, p.across, (selected - first) / step + 1, (last - first) / step + 1, p.displayedToken(selected), state);
            }
        }
        if (!next.equals(description)) { description = next; setContentDescription(next); }
    }

    private static boolean contains(int[] cells, int cell) { for (int c : cells) if (c == cell) return true; return false; }

    @Override public boolean onTouchEvent(MotionEvent event) {
        scaleGesture.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = previousX = event.getX(); downY = previousY = event.getY(); dragged = false; longPressDone = false;
                removeCallbacks(longPress); postDelayed(longPress, android.view.ViewConfiguration.getLongPressTimeout()); return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > 10 * getResources().getDisplayMetrics().density) dragged = true;
                if (dragged || event.getPointerCount() > 1) removeCallbacks(longPress);
                if (windowColumns <= 0 && zoom > 1.01 && event.getPointerCount() == 1 && !scaleGesture.isInProgress()) {
                    offsetX += event.getX() - previousX; offsetY += event.getY() - previousY; clampOffsets(); invalidate();
                }
                previousX = event.getX(); previousY = event.getY(); return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (!dragged && !longPressDone && puzzle != null && cell > 0) {
                    int x = (int) Math.floor((event.getX() - originX) / cell), y = (int) Math.floor((event.getY() - originY) / cell);
                    if (shows(x, y)) {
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
