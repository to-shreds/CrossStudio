package com.jon.crosswordstudio;

/** Grid history restores squares while retaining the latest independently authored material. */
public final class AuthoringUndoTest {
    private static int checks;
    private static void check(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
    private static Puzzle.Entry row(Puzzle p, int start) { for (Puzzle.Entry e : p.entries()) if (e.across && e.cells[0] == start) return e; throw new AssertionError("Missing fixture entry"); }
    public static void main(String[] args) {
        for (int size : new int[] {15,21}) {
            Puzzle previous = new Puzzle(size); previous.symmetry = false;
            for (int i = 0; i < previous.manual.length; i++) previous.setManualToken(i,"A");
            previous.setManualToken(0,"HEART"); previous.circles[0] = true;
            Puzzle.Entry oldFirst = row(previous,0), oldSecond = row(previous,size);
            previous.setClue(oldFirst,"Earlier layout clue",previous.displayedWord(oldFirst)); previous.clue(oldFirst).source = "Earlier layout source";
            previous.setClue(oldSecond,"Earlier answer clue",previous.displayedWord(oldSecond));

            Puzzle latest = previous.copy(); latest.setManualToken(0,"STAR"); latest.circles[0] = false; latest.setBlock(3,true); latest.setManualToken(size,"Z");
            Puzzle.Entry newFirst = row(latest,0), newSecond = row(latest,size);
            latest.setClue(newFirst,"A clue for the newer entry",latest.displayedWord(newFirst)); latest.clue(newFirst).source = "New entry source";
            latest.setClue(newSecond,"A clue written after the grid edit",latest.displayedWord(newSecond)); latest.clue(newSecond).source = "Latest factual source";
            latest.title = "Latest title"; latest.author = "Latest author"; latest.email = "latest@example.test"; latest.phone = "Latest phone"; latest.address = "Latest address";
            latest.copyright = "Latest copyright"; latest.notes = "Latest notes"; latest.themeDescription = "Latest theme explanation"; latest.publicationProfile = "lat";
            latest.revealerPosition = "bottomRight"; latest.themesAcrossOnly = false; latest.themeSymmetry = false; latest.aiAssisted = true; latest.themeless = true;
            latest.themeWords.add(new Puzzle.ThemeWord("LATESTTHEME",false)); latest.themeWords.add(new Puzzle.ThemeWord("LATESTREVEAL",true));
            Puzzle redo = latest.copy();

            // This is MainActivity.restoreHistory's exact operation before swapping models.
            previous.preserveAuthoringFrom(latest);
            check(previous.fixedToken(0).equals("HEART") && !previous.blocks[3] && previous.circles[0], "Undo restores rebus, block and circle history");
            check(previous.fixedToken(size).equals("A"), "Undo restores the earlier fixed letter");
            check(previous.title.equals(latest.title) && previous.author.equals(latest.author), "Undo preserves the latest title and author");
            check(previous.email.equals(latest.email) && previous.phone.equals(latest.phone) && previous.address.equals(latest.address), "Undo preserves latest contact details");
            check(previous.copyright.equals(latest.copyright) && previous.notes.equals(latest.notes), "Undo preserves latest copyright and notes");
            check(previous.themeDescription.equals(latest.themeDescription) && previous.publicationProfile.equals(latest.publicationProfile) && previous.themeless, "Undo preserves current submission preparation");
            check(previous.revealerPosition.equals("bottomRight") && !previous.themesAcrossOnly && !previous.themeSymmetry && previous.aiAssisted, "Undo preserves current theme placement preferences and AI provenance");
            check(previous.themeWords.size() == 2 && previous.themeWords.get(1).revealer, "Undo preserves the current theme list and revealer");
            check(previous.clue(oldSecond).text.equals("A clue written after the grid edit") && previous.clue(oldSecond).source.equals("Latest factual source"), "Undo preserves a newly written clue and source");
            check(previous.clueNeedsReview(oldSecond), "Undo marks a preserved clue for review against its restored answer");
            check(previous.clues.containsKey(newFirst.key()) && previous.clues.get(newFirst.key()).source.equals("New entry source"), "Undo retains clues from a topology that is no longer active");
            check(previous.clue(oldFirst).text.equals("Earlier layout clue"), "Undo can recover an active earlier-layout clue from retained drafts");

            previous.clue(oldSecond).text = "Updated while undone"; previous.clue(oldSecond).source = "Updated source while undone";
            previous.themeWords.get(0).answer = "UPDATEDTHEME"; previous.themeWords.get(1).revealer = false; previous.notes = "Updated notes while undone";
            check(latest.clue(newSecond).text.equals("A clue written after the grid edit") && latest.clue(newSecond).source.equals("Latest factual source"), "Preserved clue objects do not alias the prior live model");
            check(latest.themeWords.get(0).answer.equals("LATESTTHEME") && latest.themeWords.get(1).revealer, "Preserved theme records do not alias the prior live model");
            redo.preserveAuthoringFrom(previous);
            check(redo.fixedToken(0).equals("STAR") && redo.blocks[3] && !redo.circles[0] && redo.fixedToken(size).equals("Z"), "Redo restores newer grid squares while preserving its own history");
            check(redo.clue(newSecond).text.equals("Updated while undone") && redo.clue(newSecond).source.equals("Updated source while undone"), "Redo keeps clue edits made after Undo");
            check(!redo.clueNeedsReview(newSecond), "Redo clears the mismatch naturally when the recorded answer is restored");
            check(redo.themeWords.get(0).answer.equals("UPDATEDTHEME") && redo.notes.equals("Updated notes while undone"), "Redo keeps newer theme and metadata edits");
            redo.clue(newSecond).source = "An independent redo edit"; redo.themeWords.get(0).answer = "REDOTHEME";
            check(previous.clue(oldSecond).source.equals("Updated source while undone") && previous.themeWords.get(0).answer.equals("UPDATEDTHEME"), "Redo authoring records are deeply independent");
            previous.setClue(oldSecond,"",previous.displayedWord(oldSecond)); redo.preserveAuthoringFrom(previous);
            check(redo.clue(newSecond).text.isEmpty(), "Grid Redo cannot resurrect a deliberately deleted clue");
        }
        System.out.println("PASS: " + checks + " authoring-preserving Undo/Redo checks, both grid sizes.");
    }
}
