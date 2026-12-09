package com.jon.crosswordstudio;

import java.util.ArrayDeque;

/**
 * Session Undo and Redo for the construction grid. Each step is a whole-puzzle snapshot, so one
 * Undo reverses one operation however many squares it touched. A snapshot carries the grid state:
 * letters, blocks, circles, the shown fill, answer locks with their tokens, theme placements,
 * vocabulary choices and the words declined this session. Clues and other authoring work made since
 * the snapshot are kept (see {@link Puzzle#preserveAuthoringFrom}). Pure Java, so the host tests run
 * the same code as the app.
 */
public final class EditHistory {
    public static final int LIMIT = 100;
    private final ArrayDeque<Puzzle> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    /** Call before a change: the state as it is now becomes one Undo step, and Redo is cleared. */
    public void remember(Puzzle current) {
        undo.addLast(current.copy());
        while (undo.size() > LIMIT) undo.removeFirst();
        redo.clear();
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public int undoSteps() { return undo.size(); }

    /** The state to show after Undo (or Redo when forward), or null when there is nothing to restore. */
    public Puzzle restore(Puzzle current, boolean forward) {
        ArrayDeque<Puzzle> source = forward ? redo : undo, target = forward ? undo : redo;
        if (source.isEmpty()) return null;
        target.addLast(current.copy());
        Puzzle previous = source.removeLast();
        previous.preserveAuthoringFrom(current);
        return previous;
    }

    public void clear() { undo.clear(); redo.clear(); }
}
