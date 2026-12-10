package com.jon.crosswordstudio;

import java.util.List;

/**
 * The words the clue reference views show, kept apart from the views so host tests can pin them.
 * Each line reports what one response held, with its source and the latest year in it. None says
 * the archive is complete, and none calls a clue new or original because it was not found.
 */
final class ReferenceText {
    static final String LOADING = "Looking up…", UNAVAILABLE = "Clue history unavailable", NONE = "No results", SOURCE = "Crosshare";
    /** Most rows of the one-line reference in All clues. */
    static final int LINE_TOP = 3;
    private ReferenceText() { }

    /** A response cut to its most used rows holds more than it lists, so its counts are shown with a plus. */
    static boolean cut(ReferenceLookup.Result r) { return r.rows.size() >= ReferenceTools.MAX_ROWS; }

    /**
     * The state of one lookup in one line. nytOnly: only rows the source marks NYT are listed
     * below it. Empty for the states that show nothing (off, incomplete answer).
     */
    static String headline(ReferenceLookup.Result r, boolean nytOnly) {
        if (r == null) return "";
        if (r.state == ReferenceLookup.State.LOADING) return LOADING;
        if (r.state == ReferenceLookup.State.UNAVAILABLE) return UNAVAILABLE;
        if (r.state != ReferenceLookup.State.READY) return "";
        int total = r.rows.size(), nyt = r.nytCount(); String more = cut(r) ? "+" : "";
        if (total == 0) return NONE + " · " + SOURCE;
        if (!nytOnly) return total + more + (total == 1 ? " clue" : " clues") + " · " + nyt + more + " NYT · latest " + r.latestYear(false) + " · " + SOURCE;
        if (nyt == 0) return "No NYT results · " + total + more + " other · " + SOURCE;
        return nyt + more + (nyt == 1 ? " NYT clue" : " NYT clues") + " · latest " + r.latestYear(true) + " · " + SOURCE;
    }

    /**
     * What the compact list (the most used NYT-marked rows) leaves out, as the label of the control
     * that lists it: every NYT row when there are more than shown, otherwise every row returned.
     * Null when the compact list already holds everything returned.
     */
    static String more(ReferenceLookup.Result r) {
        if (r == null || r.state != ReferenceLookup.State.READY) return null;
        int total = r.rows.size(), nyt = r.nytCount(), shown = Math.min(ReferenceLookup.TOP, nyt);
        if (total <= shown) return null;
        return "All " + (nyt > shown ? nyt : total) + (cut(r) ? "+" : "") + " ▾";
    }

    /**
     * Beside one historical clue: whether it matches the draft (kind 2 same wording, 1 similar),
     * the source's NYT mark where rows of both kinds are listed, the year the source last saw the
     * wording, and its count of uses.
     */
    static String meta(ReferenceTools.ClueRow row, boolean mark, int kind) {
        return (kind == 2 ? "SAME · " : kind == 1 ? "SIMILAR · " : "") + (mark ? row.nyt ? "NYT · " : "Other · " : "") + (row.day()<0 ? "" : row.weekday()+" · ") + row.year + " · ×" + row.uses;
    }

    /** The same facts in words, for a screen reader. */
    static String spoken(ReferenceTools.ClueRow row, int kind) {
        return (kind == 2 ? "Same wording as your draft. " : kind == 1 ? "Similar wording to your draft. " : "")
            + (row.nyt ? "Marked NYT" : "Other source") + (row.day()<0 ? "" : ", estimated "+row.weekday()+" difficulty") + ", last seen " + row.year + ", " + row.uses + (row.uses == 1 ? " use" : " uses");
    }

    /**
     * The local comparison of the draft with the listed rows. It speaks only of the rows returned:
     * with nothing alike it says so only in the full list and only when there is a draft.
     */
    static String wording(int same, int similar, boolean drafted, boolean full, boolean anyListed) {
        if (same > 0 || similar > 0) return (same > 0 ? "Same wording: " + same : "") + (same > 0 && similar > 0 ? " · " : "") + (similar > 0 ? "Similar wording: " + similar : "");
        return full && drafted && anyListed ? "No matching wording in these results." : "";
    }

    /**
     * The one-line reference for the selected row of All clues: its label, then up to
     * {@link #LINE_TOP} of the most used NYT-marked clues with year and use count.
     */
    static String line(String label, ReferenceLookup.Result r) {
        if (r == null) return "";
        switch (r.state) {
            case LOADING: return label + " · looking up…";
            case UNAVAILABLE: return label + " · clue history unavailable · tap to retry";
            case INCOMPLETE: return label + " · answer incomplete";
            case READY: break;
            default: return "";
        }
        if (r.rows.isEmpty()) return label + " · no results";
        List<ReferenceTools.ClueRow> top = r.top(true, LINE_TOP);
        String more = cut(r) ? "+" : "";
        if (top.isEmpty()) return label + " · no NYT results · " + r.rows.size() + more + " other";
        StringBuilder line = new StringBuilder(label).append(" · NYT ").append(r.nytCount()).append(more).append(": ");
        for (int i = 0; i < top.size(); i++) line.append(i > 0 ? " · " : "").append(top.get(i).text).append(" (").append(top.get(i).day()<0 ? "" : top.get(i).weekday()+" ").append(top.get(i).year).append(" ×").append(top.get(i).uses).append(")");
        return line.toString();
    }
}
