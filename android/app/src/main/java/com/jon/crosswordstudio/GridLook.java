package com.jon.crosswordstudio;

/**
 * What one square of the grid shows, and where each mark sits inside it. Pure: no view and no
 * puzzle, so a host suite checks the whole table. GridView draws exactly what this decides.
 *
 * No state hides another. The fill shows where the constructor is (the selected square, then the
 * selected answer) and otherwise the most serious state of the square. Every other state has a
 * mark of its own shape in its own place, drawn whatever the fill is:
 *
 *   clue number           top left (text)
 *   repair preview        top right, a solid square (1.0)
 *   trouble               bottom left, a corner flag
 *   repeat                under the letter: a solid bar (strict) or a dashed bar (advisory)
 *   lock                  bottom right, a padlock
 *   circle                a ring (1.0)
 *   selected square       a thick outline over the grid lines (1.0)
 *   entered or suggested  the letter's weight as well as its color (1.0)
 *
 * A square in a strict and an advisory repeat carries one bar, the strict one.
 */
public final class GridLook {
    private GridLook() { }

    // ----- The state of a square (bits) -----

    public static final int BLOCK = 1, CURSOR = 2, ANSWER = 4, ENTERED = 8, LOCKED = 16, STRICT = 32, ADVISORY = 64, TROUBLE = 128, PROTECTED = 256, CIRCLE = 512;
    /** One more than the largest state: a table over 0 to STATES - 1 covers every combination. */
    public static final int STATES = 1024;

    // ----- The marks drawn on a square (bits) -----

    public static final int MARK_CURSOR = 1, MARK_LOCK = 2, MARK_STRICT = 4, MARK_ADVISORY = 8, MARK_TROUBLE = 16, MARK_PROTECTED = 32, MARK_CIRCLE = 64;
    /** Marks that sit in the bottom strip of a square, under the letter. */
    public static final int MARKS_BELOW = MARK_LOCK | MARK_STRICT | MARK_ADVISORY | MARK_TROUBLE;
    /** The two of them in the bottom corners, the flag and the padlock: they stand higher than the repeat bar. */
    public static final int MARKS_CORNER = MARK_LOCK | MARK_TROUBLE;

    /**
     * The fill of a square. Order of precedence: block; selected square; selected answer; trouble;
     * repair preview; strict repeat; advisory repeat; light square. 1.0 put trouble and the repair
     * preview above the selected answer; they now have marks, so the selection is never hidden.
     */
    public static int fill(int state, Appearance a) {
        if ((state & BLOCK) != 0) return (state & CURSOR) != 0 ? a.selectedBlock : a.block;
        if ((state & CURSOR) != 0) return a.selected;
        if ((state & ANSWER) != 0) return a.answer;
        if ((state & TROUBLE) != 0) return a.trouble;
        if ((state & PROTECTED) != 0) return a.protectedTint;
        if ((state & STRICT) != 0) return a.strict;
        if ((state & ADVISORY) != 0) return a.advisory;
        return a.light;
    }

    /** The marks of a square. A block shows nothing but the cursor. */
    public static int marks(int state) {
        int marks = (state & CURSOR) != 0 ? MARK_CURSOR : 0;
        if ((state & BLOCK) != 0) return marks;
        if ((state & LOCKED) != 0) marks |= MARK_LOCK;
        if ((state & STRICT) != 0) marks |= MARK_STRICT; else if ((state & ADVISORY) != 0) marks |= MARK_ADVISORY;
        if ((state & TROUBLE) != 0) marks |= MARK_TROUBLE;
        if ((state & PROTECTED) != 0) marks |= MARK_PROTECTED;
        if ((state & CIRCLE) != 0) marks |= MARK_CIRCLE;
        return marks;
    }

    /** Entered letters are bold, suggested letters regular: weight as well as color. */
    public static boolean bold(int state) { return (state & ENTERED) != 0; }

    public static int ink(int state, Appearance a) { return (state & ENTERED) != 0 ? a.entered : a.suggested; }

    // ----- Geometry. Every factor is a fraction of the square's side unless its name ends in PX. -----

    /** Margin around the grid on each side. */
    public static final float MARGIN_PX = 8f;
    /** Grid lines: one fortieth of a square, at least 1 px (1.0). */
    public static final float LINE_DIVISOR = 40f, LINE_MIN_PX = 1f;
    /** The selected square's outline: stroke, least stroke and inset from the square's edge (1.0). */
    public static final float CURSOR_STROKE = .065f, CURSOR_MIN_PX = 2f, CURSOR_INSET_PX = 1f;

    /** Clue number: text size, left edge, baseline and least text size (1.0). */
    public static final float NUMBER_SIZE = .26f, NUMBER_LEFT = .06f, NUMBER_BASELINE = .28f, NUMBER_MIN_PX = 7f;
    /** Letter: text size of one letter, of a rebus of two or three letters and of a longer rebus; baseline; widest text (1.0). */
    public static final float LETTER_SIZE = .61f, REBUS_SIZE = .35f, LONG_SIZE = .25f, LETTER_BASELINE = .78f, LETTER_FIT = .9f;
    /** A rebus of up to REBUS_SHORT letters uses REBUS_SIZE; up to ONE_LINE letters stay on one line; longer ones take three rows (1.0). */
    public static final int REBUS_SHORT = 3, ONE_LINE = 4, ROWS = 3;
    /** Rows of a long rebus: first baseline and pitch (1.0), and the tighter pitch that clears the marks under the letter. */
    public static final float ROW_BASELINE = .43f, ROW_PITCH = .24f, ROW_PITCH_TIGHT = .19f;
    /** Height of a flat capital or digit of the grid typeface as a fraction of its text size (measured: .711). A custom size
     * grows a letter about its middle and a number downward. */
    public static final float CAP = .711f;
    /** Least space between the bottom of a clue number and the top of the letter, for {@link #sizesFit}: 2 px in a
     * 21 x 21 grid on a phone 1080 px wide. At the standard sizes there is .066. */
    public static final float SIZE_GAP = .04f;

    /** Baseline of a clue number at a scale: a larger number keeps its top and grows downward. */
    public static float numberBaseline(float scale) { return NUMBER_BASELINE + NUMBER_SIZE * CAP * (scale - 1); }
    /** Baseline of a letter, or of a one-line rebus, of this standard text size at a scale: it grows about its middle,
     * so it stays as far from the number above as from the marks below. */
    public static float letterBaseline(float size, float scale) { return LETTER_BASELINE + size * CAP * (scale - 1) / 2; }
    /** A rebus on one line is wide enough to reach the bottom corners, so over a corner mark it sits on this baseline, just above the mark. */
    public static final float REBUS_CLEAR = .72f;
    /** Baseline of what a square shows on one line: where letterBaseline puts it, except a rebus over a corner mark. A single
     * letter never moves: it ends before the corner marks begin. */
    public static float lineBaseline(int length, float size, float scale, int marks) {
        final float baseline = letterBaseline(size, scale);
        return length > 1 && (marks & MARKS_CORNER) != 0 ? Math.min(baseline, REBUS_CLEAR) : baseline;
    }
    /** Top of a single letter at a scale. */
    public static float letterTop(float scale) { return letterBaseline(LETTER_SIZE, scale) - LETTER_SIZE * scale * CAP; }
    /** True when a clue number at numberScale ends above a letter at letterScale with SIZE_GAP to spare. A larger number needs a smaller letter. */
    public static boolean sizesFit(float letterScale, float numberScale) { return numberBaseline(numberScale) + SIZE_GAP <= letterTop(letterScale); }

    /** Circle: inset of the ring, stroke and least stroke (1.0). */
    public static final float RING_INSET = .06f, RING_STROKE = .025f, RING_MIN_PX = 1f;
    /** Repair preview mark: a solid square in the top right corner (1.0). */
    public static final float PROTECTED_SIZE = .22f, PROTECTED_INSET = .05f;

    /** The bottom corner marks (trouble flag left, padlock right) fill a box of this size, this far from the edges: inside the cursor outline. */
    public static final float MARK_SIZE = .20f, MARK_INSET = .06f;
    public static final float FLAG_LEFT = MARK_INSET, FLAG_RIGHT = MARK_INSET + MARK_SIZE, FLAG_TOP = 1 - MARK_INSET - MARK_SIZE, FLAG_BOTTOM = 1 - MARK_INSET;
    public static final float LOCK_LEFT = 1 - MARK_INSET - MARK_SIZE, LOCK_RIGHT = 1 - MARK_INSET, LOCK_TOP = 1 - MARK_INSET - MARK_SIZE, LOCK_BOTTOM = 1 - MARK_INSET;
    /** Padlock: where the body starts, how far the shackle stands in from the body's sides, and its stroke. */
    public static final float LOCK_BODY_TOP = .835f, LOCK_SHACKLE_INSET = .04f, LOCK_SHACKLE_STROKE = .035f, LOCK_STROKE_MIN_PX = 1f;
    /** Repeat bar: between the corner marks, under the letter's baseline and inside the circle. Advisory: DASHES dashes with gaps. */
    public static final float REPEAT_LEFT = .30f, REPEAT_RIGHT = .70f, REPEAT_TOP = .835f, REPEAT_BOTTOM = .89f, REPEAT_MIN_PX = 2f;
    public static final int REPEAT_DASHES = 3;
    public static final float REPEAT_DASH = .10f, REPEAT_GAP = .05f;

    // ----- Accessibility -----

    /**
     * The grid's content description: its size, the selected answer and the state of the selected
     * square. number is 0 when no square is selected; token is null or blank for an empty square.
     */
    public static String describe(int size, int number, boolean across, int position, int length, String token, int state) {
        StringBuilder s = new StringBuilder("Crossword grid, ").append(size).append(" by ").append(size).append('.');
        if ((state & BLOCK) != 0) return s.append(" Black square.").toString();
        if (number <= 0) return s.toString();
        s.append(' ').append(number).append(across ? " Across" : " Down").append(", square ").append(position).append(" of ").append(length);
        boolean empty = token == null || token.trim().isEmpty();
        s.append(", ").append(empty ? "empty" : token.trim());
        if (!empty && (state & ENTERED) == 0) s.append(" suggested");
        if ((state & LOCKED) != 0) s.append(", locked");
        if ((state & STRICT) != 0) s.append(", repeat"); else if ((state & ADVISORY) != 0) s.append(", possible repeat");
        if ((state & TROUBLE) != 0) s.append(", problem");
        if ((state & PROTECTED) != 0) s.append(", protected");
        if ((state & CIRCLE) != 0) s.append(", circled");
        return s.append('.').toString();
    }
}
