package com.jon.crosswordstudio;

import java.util.Arrays;

/** Model regression tests for data-loss and stale-result risks. */
public final class PuzzleTest {
    private static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        for (int size : new int[] { 5, 9, 11, 15, 21 }) {
            Puzzle p = new Puzzle(size);
            check(Puzzle.standardSize(size) || p.publicationProfile.equals("general"), "Small sizes default to general printing");
            check(size != 5 || p.pangramMode.equals(FillSettings.PREFER), "Mini pangram is a preference");
            check(p.entries().size() == size * 2, "Empty-grid Across/Down entries");
            check(p.structuralIssue() == null, "Connected full grid is structurally valid");
            check(p.entries().get(0).number == 1, "Top-left numbering");
            String[] fill = new String[size * size]; Arrays.fill(fill, "A");
            p.manual[0] = 'B';
            check(!p.acceptsWitness(fill), "Stale fill cannot replace a manual letter");
            fill[0] = "B"; p.setWitness(fill);
            check(p.manualCount() == 1, "A full suggestion never becomes manual fill");
            check(p.stillMatchesSuggestion(), "Compatible suggestion recognized");
            Puzzle history = p.copy();
            p.manual[1] = 'Z';
            check(history.manual[1] == ' ', "Undo snapshot preserves prior manual grid");
            check(!p.stillMatchesSuggestion(), "Editing invalidates incompatible suggestion");
            check(p.warmSolution != null && p.warmSolution[1].equals("A"), "Old completion survives only as a hint");
            p.setBlock(2, true);
            check(p.blocks[2] && p.blocks[p.blocks.length - 3], "Block placement keeps rotational symmetry");
            check(p.suggestion == null && p.warmSolution == null, "Grid shape edit drops old completion cache");
            check(p.structuralIssue() != null, "Two-letter slot is identified");
            check(!p.acceptsWitness(fill), "Wrong block layout rejected");
            p.symmetry = false; p.setBlock(2, false);
            check(!p.blocks[2] && p.blocks[p.blocks.length - 3], "Independent block edit when symmetry disabled");
            check(!p.acceptsWitness(new String[2]), "Wrong-size completion rejected");
            p = new Puzzle(size); p.selected = size - 1; p.moveWithinEntry(1);
            check(p.selected == size - 1, "Typing at entry end never wraps into another row");
            p.nextEntry(1); check(p.selected == size, "Entry navigation moves to next Across");
            p.across = false; p.selected = 0; p.moveWithinEntry(1); check(p.selected == size, "Down entry navigation");
            for (int y = 0; y < size; y++) p.blocks[y * size + size/2] = true;
            check(p.structuralIssue() != null, "Disconnected sections are identified");
        }
        check(Puzzle.normalizeWord(" Silver lining! ").equals("SILVERLINING"), "Phrase normalization");
        boolean rejected = false; try { new Puzzle(13); } catch (IllegalArgumentException e) { rejected = true; }
        check(rejected, "Unsupported dimensions rejected");
        System.out.println("PASS: " + checks + " model regression checks, all five sizes.");
    }
}
