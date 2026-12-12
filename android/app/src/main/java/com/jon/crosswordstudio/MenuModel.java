package com.jon.crosswordstudio;

/**
 * The menu without its views: six headings, the actions under each, and which heading is open.
 * Nothing is open when the menu opens and never more than one heading is open. MainActivity draws
 * it (showMenu, menuGroup) and routes every action by its label (menuAction), so a label here
 * needs a case there; tests/MenuTest.java checks both directions.
 */
public final class MenuModel {
    public static final String[] GROUPS = { "Puzzles", "Construction", "Fill & repair", "Clues & review", "Import & export", "Settings & help" };
    /** The one action that is a switch: its label ends with the state, and choosing it leaves the menu open. */
    public static final String SYMMETRY = "Symmetry: ";
    private static final String[][] ITEMS = {
        { "Saved puzzles", "Solve puzzles", "New small puzzle", "New 15 × 15 puzzle", "New 21 × 21 puzzle", "Layout gallery", "Rename / save", "Puzzle history / checkpoints" },
        { "Rebus / circle this square", SYMMETRY, "Delete word", "Keep entire fill", "Required words", "Theme workshop / word placement" },
        { "Fill missing", "New fill", "Deep search", "Improve fill", "Improve around this square", "Alternative fills", "Repair workshop", "Word ratings", "Locked answers" },
        { "All clues", "Individual clues", "Autoclue", "Puzzle quality", "Submission preview", "Test solve", "Submission suite / PDF / PUZ" },
        { "Export project", "Export IPUZ", "Import project / IPUZ / PUZ", "Print puzzle / PDF", "Back up puzzles", "Restore backup" },
        { "Settings", "Appearance", "Button layout", "Grid controls", "How to use", "About / credits" },
    };
    /** Sizes MainActivity draws with, in dp, so the room the menu needs can be computed without a screen. */
    public static final int HEADING_DP = 48, HEADING_WIDE_DP = 40, ITEM_DP = 44, GAP_DP = 2;

    private int open = -1;

    /** The actions under a heading, as the menu shows them. */
    public static String[] items(int group, boolean symmetry) {
        String[] items = ITEMS[group].clone();
        for (int i = 0; i < items.length; i++) if (items[i].equals(SYMMETRY)) items[i] = symmetryLabel(symmetry);
        return items;
    }

    public static String symmetryLabel(boolean on) { return SYMMETRY + (on ? "on" : "off"); }

    /** True for an action that changes a state shown in its own label; the menu stays open and shows the new state. */
    public static boolean stays(String item) { return item.startsWith(SYMMETRY); }

    /** The open heading, or -1 when every heading is closed. */
    public int open() { return open; }

    /** A tap on a heading: it opens and any other closes, or it closes when it was the open one. Returns the open heading or -1. */
    public int toggle(int group) {
        if (group < 0 || group >= GROUPS.length) throw new IllegalArgumentException("No such menu heading: " + group);
        open = open == group ? -1 : group;
        return open;
    }

    /** A heading's height: lower in landscape, where six of the usual height do not fit the screen. */
    public static int headingDp(boolean wide) { return wide ? HEADING_WIDE_DP : HEADING_DP; }

    /** Height of the list in dp with this heading open (-1 for none), at font scale 1. */
    public static int heightDp(int open, boolean wide) {
        int height = GROUPS.length * (headingDp(wide) + GAP_DP);
        if (open >= 0) height += ITEMS[open].length * (ITEM_DP + GAP_DP);
        return height;
    }
}
