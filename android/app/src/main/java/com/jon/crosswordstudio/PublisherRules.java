package com.jon.crosswordstudio;

/**
 * One versioned table of publisher word limits and rebus rules, shared by the layout gallery,
 * the theme layout generator and the submission desk. These are the repository's baseline
 * records (docs/submissions/SOURCES.md, checked December 7, 2026), not a fresh claim about
 * current policy, and geometry alone never guarantees acceptance. A pangram is Jon's own
 * requirement and is never attributed to a publisher here.
 */
public final class PublisherRules {
    public static final int VERSION = 1;
    public static final String CHECKED = "December 7, 2026";
    private PublisherRules() {}

    /** How a word count compares with a publisher's documented limit. */
    public enum Fit { FITS, EXCEPTION, OVER, UNKNOWN }

    public static final class Limit {
        /** Usual maximum; 0 when the source states none. */
        public final int usual;
        /** Highest count the source allows with an editorial exception; equals usual when none is documented. */
        public final int exceptional;
        /** True when counts above usual are an editorial exception rather than a hard limit. */
        public final boolean exceptionAboveUsual;
        public final boolean known;
        public final String label;
        Limit(int usual, int exceptional, boolean exceptionAboveUsual, boolean known, String label) {
            this.usual = usual; this.exceptional = exceptional; this.exceptionAboveUsual = exceptionAboveUsual; this.known = known; this.label = label;
        }
    }

    public static Limit words(SubmissionProfiles.Publisher p, int size, boolean themeless) {
        if (!SubmissionData.newspaperSize(size) && p != SubmissionProfiles.Publisher.GENERAL) return new Limit(0,0,false,false,"No supported newspaper profile for this size");
        String kind = size == 21 ? "21 × 21" : themeless ? "themeless 15 × 15" : "themed 15 × 15";
        switch (p) {
            case NYT: {
                int usual = size == 21 ? 140 : themeless ? 72 : 78;
                return new Limit(usual, usual, true, true, "NYT usual " + kind + " limit " + usual + " (supplied November 25, 2026 guidelines)");
            }
            case WSJ:
                if (size == 21) return new Limit(140, 144, false, true, "WSJ 21 × 21: normally 140, up to 144 in exceptional cases");
                if (themeless) return new Limit(0, 0, false, false, "WSJ specifications describe themed puzzles; a themeless limit is not stated, so confirm with the editor");
                return new Limit(78, 78, false, true, "WSJ 15 × 15 maximum 78");
            case LAT: {
                int max = size == 21 ? 144 : themeless ? 72 : 78;
                return new Limit(max, max, false, true, "LAT " + kind + " maximum " + max);
            }
            default:
                return new Limit(0, 0, false, true, "No publisher word limit");
        }
    }

    public static Fit fit(SubmissionProfiles.Publisher p, int size, boolean themeless, int words) {
        Limit l = words(p, size, themeless);
        if (!l.known) return Fit.UNKNOWN;
        if (l.usual == 0 || words <= l.usual) return Fit.FITS;
        if (l.exceptionAboveUsual) return Fit.EXCEPTION;
        return words <= l.exceptional ? Fit.EXCEPTION : Fit.OVER;
    }

    /** One plain sentence on why a count fits, needs an exception, is over, or is unknown. */
    public static String explain(SubmissionProfiles.Publisher p, int size, boolean themeless, int words) {
        Limit l = words(p, size, themeless);
        switch (fit(p, size, themeless, words)) {
            case FITS: return l.usual == 0 ? words + " words. " + l.label + "." : words + " words, within the " + l.label + ".";
            case EXCEPTION: return words + " words: above the usual limit, so it needs an editorial exception (" + l.label + ").";
            case UNKNOWN: return words + " words. " + l.label + ".";
            default: return words + " words: over the limit (" + l.label + ").";
        }
    }

    /** False where the publisher's guidelines require one letter per square. */
    public static boolean rebusAllowed(SubmissionProfiles.Publisher p) { return p != SubmissionProfiles.Publisher.LAT; }

    public static String rebusNote(SubmissionProfiles.Publisher p) {
        switch (p) {
            case LAT: return "LAT requires one letter per square: no rebus squares.";
            case WSJ: return "WSJ uses rebuses very sparingly.";
            case NYT: return "Rebus squares are allowed; explain the device.";
            default: return "Rebus squares are allowed.";
        }
    }

    /** LAT's black-square preference (fewer than 43 daily themed, well under 80 Sunday); 0 where none is stated. */
    public static int preferredBlocksBelow(SubmissionProfiles.Publisher p, int size, boolean themeless) {
        if (p != SubmissionProfiles.Publisher.LAT || !SubmissionData.newspaperSize(size)) return 0;
        return size == 21 ? 80 : themeless ? 0 : 43;
    }
}
