package com.jon.crosswordstudio;

/**
 * What one check says. The grid's indicators and Puzzle Quality use the same values, so a check
 * never reads differently in two places. Every state has a symbol as well as a tone, so nothing
 * depends on color alone. Pure Java.
 *
 * The order is the display priority, and the order in which states combine ({@link #worst}): open
 * work first (problems, advisories, unfinished or unchecked work), then what is settled. Only
 * {@link #PASSED} is green. A rule that is off, a check that did not run and a requirement that
 * was waived are never shown as passed, and each of them outranks a pass, so a group that holds
 * one of them is never green either.
 */
public enum CheckState {
    /** An actionable problem: a required rule is unmet or the grid is invalid. */
    PROBLEM(Tone.RED, "!", "Problem"),
    /** Worth a look. It never blocks anything and can usually be dismissed. */
    ADVISORY(Tone.AMBER, "●", "Advisory"),
    /** Not finished yet, as every puzzle is early in construction. Not a failure. */
    INCOMPLETE(Tone.NEUTRAL, "…", "Incomplete"),
    /** The check has not run, or could not run. */
    UNCHECKED(Tone.NEUTRAL, "?", "Not checked"),
    /** Unmet or repeated, and waived or allowed by the constructor for this puzzle. */
    WAIVED(Tone.NEUTRAL, "~", "Waived"),
    /** The rule is switched off. */
    OFF(Tone.NEUTRAL, "○", "Off"),
    /** Checked and satisfied. */
    PASSED(Tone.GREEN, "✓", "Passed"),
    /** The check does not apply to this puzzle. */
    NOT_APPLICABLE(Tone.NEUTRAL, "·", "Not applicable");

    public enum Tone { RED, AMBER, GREEN, NEUTRAL }

    public final Tone tone;
    /** The shape shown with the tone. */
    public final String symbol;
    /** The state in words, for labels and screen readers. */
    public final String word;

    CheckState(Tone tone, String symbol, String word) { this.tone = tone; this.symbol = symbol; this.word = word; }

    /** True while something is left to do or to look at. */
    public boolean open() { return this == PROBLEM || this == ADVISORY || this == INCOMPLETE || this == UNCHECKED; }

    /** The state that needs attention first; null counts as no state. */
    public static CheckState worst(CheckState a, CheckState b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.ordinal() <= b.ordinal() ? a : b;
    }
}
