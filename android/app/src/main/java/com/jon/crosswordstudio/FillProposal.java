package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * A checked fill that is offered, not applied: the second stage of background fill, an alternative
 * or an improvement. It was found with only the locked letters held, so it may replace entered
 * letters that are not locked. It is bound to the exact puzzle it was found for: the letters, the
 * locks and the fill on screen. After any edit it is stale and can no longer be applied. Applying it
 * is one change (the caller takes the Undo step first). Pure Java.
 */
public final class FillProposal {
    /** One answer that would show a different word. */
    public static final class Change {
        public final Puzzle.Entry entry;
        public final String from, to;
        /** True when the change replaces a letter the constructor entered; false when only suggestions change. */
        public final boolean entered;
        Change(Puzzle.Entry entry, String from, String to, boolean entered) { this.entry = entry; this.from = from; this.to = to; this.entered = entered; }
        public String line() { return entry.label() + "  " + (from.trim().isEmpty() ? "" : from.replace(' ', '·') + " → ") + to; }
    }

    public final String[] values;
    /** The engine's report of this fill, or null for a search without requirements. */
    public final FillReport report;
    /** Every answer whose shown word changes, in grid order. */
    public final List<Change> changes;
    /** Squares whose shown letter changes, and the entered squares among them. */
    public final TreeSet<Integer> changedCells = new TreeSet<>(), replacedCells;
    /** Answers that lose an entered letter: what "changes N answers" counts. */
    public final int enteredAnswers;
    /** Changed answers that have a clue written for the word they show now. */
    public final int cluesToReview;
    private final String[] baseCells, baseHard, baseShown;

    public FillProposal(Puzzle p, String[] values, FillReport report) {
        if (!p.acceptsFill(values)) throw new IllegalArgumentException("The fill does not match the grid and its locked letters.");
        this.values = values.clone(); this.report = report;
        baseCells = p.cells(); baseHard = p.hardCells(); baseShown = p.shownCells();
        replacedCells = p.changedCells(values);
        for (int i = 0; i < values.length; i++) if (!p.blocks[i] && !values[i].equals(baseShown[i])) changedCells.add(i);
        List<Change> list = new ArrayList<>(); int entered = 0, clues = 0;
        for (Puzzle.Entry e : p.entries()) {
            StringBuilder to = new StringBuilder(); boolean differs = false, replaces = false;
            for (int i : e.cells) { to.append(values[i]); if (changedCells.contains(i)) differs = true; if (replacedCells.contains(i)) replaces = true; }
            if (!differs) continue;
            list.add(new Change(e, p.displayedWord(e), to.toString(), replaces));
            if (replaces) entered++;
            Puzzle.Clue clue = p.clue(e);
            if (clue != null && !clue.text.trim().isEmpty()) clues++;
        }
        changes = Collections.unmodifiableList(list); enteredAnswers = entered; cluesToReview = clues;
    }

    /** True when the letters, the locks, the blocks or the fill on screen changed after this fill was found. */
    public boolean stale(Puzzle p) {
        return !Arrays.equals(p.cells(), baseCells) || !Arrays.equals(p.hardCells(), baseHard) || !Arrays.equals(p.shownCells(), baseShown) || !p.acceptsFill(values);
    }

    /**
     * Applies the fill: entered letters it agrees with stay entered, unlocked entered letters that
     * differ become suggestions, locked letters are untouched. Refused when stale. Returns the
     * number of entered letters replaced.
     */
    public int apply(Puzzle p) {
        if (stale(p)) throw new IllegalStateException("The grid changed after this fill was found.");
        return p.applyFill(values);
    }

    /** "12 answers change", with the number that lose an entered letter when there are any. */
    public String countsLine() {
        int n = changes.size();
        return n + (n == 1 ? " answer changes" : " answers change") + (enteredAnswers > 0 ? " · " + enteredAnswers + " with entered letters" : "");
    }

    /** One line about the requirements: "✓ Pangram 26/26 · Repeats 0", or an empty string without a report. */
    public String summary() {
        if (report == null) return "";
        StringBuilder s = new StringBuilder(report.qualifies ? "✓" : "!").append(" Pangram ").append(report.pangramCount());
        if (!report.missingFew().isEmpty()) s.append(" (").append(report.missingFew()).append(")");
        if (report.repeatsChecked()) { s.append(" · Repeats ").append(report.strict.size()); if (!report.advisory.isEmpty()) s.append(" (").append(report.advisory.size()).append(" to review)"); }
        return s.toString();
    }

    /** The compact indicator of a background proposal: "Fill · changes 3 answers". */
    public String indicator() { return indicator(2); }

    /** The same indicator in three lengths, for a narrow status row: 2 full, 1 short, 0 shortest. */
    public String indicator(int length) {
        if (enteredAnswers == 0) return "Fill found";
        if (length <= 0) return "Fill · " + enteredAnswers;
        return "Fill · changes " + enteredAnswers + (length == 1 ? "" : enteredAnswers == 1 ? " answer" : " answers");
    }
}
