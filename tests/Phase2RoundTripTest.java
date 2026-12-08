package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Independent state-preservation fixtures for the phase-two format and old-project migration. */
public final class Phase2RoundTripTest {
    private static int checks;
    private static final List<String> failures = new ArrayList<>();
    private static void check(boolean condition, String message) { checks++; if (!condition) failures.add(message); }
    private static Puzzle fixture(int size, boolean provisional) {
        Puzzle p = new Puzzle(size); p.title = "The constructor’s test"; p.author = "Synthetic Author"; p.email = "author@example.test";
        p.phone = "555-0100"; p.address = "Example address\nExample City"; p.copyright = "© Synthetic test"; p.notes = "Notes with “curly quotes”.";
        p.themeDescription = "An original synthetic test mechanism."; p.publicationProfile = "wsj";
        p.fileSurname = "de Winter"; p.targetDay = "Thursday"; p.difficulty = "Hard";
        p.revealerPosition = "middle"; p.themesAcrossOnly = false; p.themeSymmetry = false; p.aiAssisted = true; p.themeless = false;
        p.symmetry = false; p.selected = size + 2; p.across = false; p.familiarOnly = false; p.minScore = 40; p.rejected.add("ZZZ");
        for (int i = 0; i < p.manual.length; i++) if (!provisional || i < 3) p.setManualToken(i, "A");
        p.setManualToken(0, "HEART"); p.circles[0] = true; p.circles[p.manual.length - 1] = true;
        if (provisional) { String[] witness = new String[p.manual.length]; Arrays.fill(witness, "A"); witness[0] = "HEART"; p.setWitness(witness); }
        p.themeWords.add(new Puzzle.ThemeWord("ALPHABETSOUP", false)); p.themeWords.add(new Puzzle.ThemeWord("MIXEDLETTERS", true));
        for (Puzzle.Entry e : p.entries()) { p.setClue(e, "Synthetic clue “" + e.label() + "”", p.displayedWord(e)); p.clue(e).source = "https://example.test/references/" + e.number + (e.across ? "a" : "d"); }
        return p;
    }
    private static void compare(Puzzle expected, Puzzle actual, String kind) {
        check(expected.size == actual.size && expected.id.equals(actual.id), kind + ": size and project identity preserved");
        check(Arrays.equals(expected.cells(), actual.cells()), kind + ": fixed letters, rebus tokens and blanks preserved");
        check(Arrays.equals(expected.circles, actual.circles), kind + ": circles preserved");
        check(expected.title.equals(actual.title) && expected.author.equals(actual.author) && expected.copyright.equals(actual.copyright) && expected.notes.equals(actual.notes), kind + ": visible metadata preserved");
        check(expected.email.equals(actual.email) && expected.phone.equals(actual.phone) && expected.address.equals(actual.address), kind + ": submission contact information preserved");
        check(expected.fileSurname.equals(actual.fileSurname) && expected.targetDay.equals(actual.targetDay) && expected.difficulty.equals(actual.difficulty), kind + ": surname, day and difficulty preserved");
        check(expected.themeDescription.equals(actual.themeDescription) && expected.publicationProfile.equals(actual.publicationProfile) && expected.aiAssisted == actual.aiAssisted && expected.themeless == actual.themeless, kind + ": theme and submission profile preserved");
        check(expected.revealerPosition.equals(actual.revealerPosition) && expected.themesAcrossOnly == actual.themesAcrossOnly && expected.themeSymmetry == actual.themeSymmetry, kind + ": placement preferences preserved");
        check(expected.selected == actual.selected && expected.across == actual.across && expected.symmetry == actual.symmetry && expected.familiarOnly == actual.familiarOnly && expected.minScore == actual.minScore && expected.rejected.equals(actual.rejected), kind + ": construction preferences preserved");
        check(expected.themeWords.size() == actual.themeWords.size(), kind + ": theme entry count preserved");
        for (int i = 0; i < Math.min(expected.themeWords.size(), actual.themeWords.size()); i++) check(expected.themeWords.get(i).answer.equals(actual.themeWords.get(i).answer) && expected.themeWords.get(i).revealer == actual.themeWords.get(i).revealer, kind + ": theme answer and revealer preserved");
        check(expected.clues.size() == actual.clues.size(), kind + ": active and retained clue counts preserved");
        for (Map.Entry<String,Puzzle.Clue> entry : expected.clues.entrySet()) {
            Puzzle.Clue found = actual.clues.get(entry.getKey());
            check(found != null && found.text.equals(entry.getValue().text) && found.answer.equals(entry.getValue().answer) && found.source.equals(entry.getValue().source), kind + ": clue text, answer signature and factual source preserved at " + entry.getKey());
        }
    }
    public static void main(String[] args) throws Exception {
        for (int size : new int[] {15,21}) {
            for (boolean provisional : new boolean[] {false,true}) {
                Puzzle p = fixture(size,provisional);
                JSONObject encoded = ProjectStore.encode(p); check(encoded.getInt("version") == 2, "New projects use version two");
                Puzzle restored = ProjectStore.decode(new JSONObject(encoded.toString())); compare(p,restored,size + " JSON " + provisional);
                check(restored.suggestion == null, "Restored suggestions are not shown before verification");
                check(restored.manualCount() == p.manualCount(), "Restoring a project never turns provisional letters into fixed letters");
                Puzzle ipuz = ProjectStore.importFile(new JSONObject(ProjectStore.ipuz(p).toString())); compare(p,ipuz,size + " extended IPUZ " + provisional);
                check(ipuz.suggestion == null && ipuz.manualCount() == p.manualCount(), "Our IPUZ extension preserves fixed-versus-provisional state");
            }

            Puzzle p = fixture(size,false); JSONObject plain = ProjectStore.ipuz(p); plain.remove("org.crosswordstudio.project");
            Puzzle plainRestored = ProjectStore.importFile(plain);
            check(plainRestored.fixedToken(0).equals("HEART") && plainRestored.circles[0] && plainRestored.circles[plainRestored.manual.length - 1], "Standard IPUZ imports expanded rebus cells and circles");
            check(plainRestored.author.equals(p.author) && plainRestored.copyright.equals(p.copyright) && plainRestored.notes.equals(p.notes), "Standard IPUZ preserves supported metadata");
            check(plainRestored.clue(plainRestored.entries().get(0)).text.equals(p.clue(p.entries().get(0)).text), "Standard IPUZ clue order maps to the correct entry");

            JSONObject metadataEdited = ProjectStore.ipuz(p); metadataEdited.put("author", "Updated Author").put("copyright", "Updated copyright").put("notes", "Updated notes");
            Puzzle editedMetadata = ProjectStore.importFile(metadataEdited);
            check(editedMetadata.author.equals("Updated Author") && editedMetadata.copyright.equals("Updated copyright") && editedMetadata.notes.equals("Updated notes"), "Visible external IPUZ metadata edits override the stale embedded copy");
            check(editedMetadata.email.equals(p.email) && editedMetadata.themeDescription.equals(p.themeDescription), "External visible metadata edit retains private extension fields");

            JSONObject answerEdited = ProjectStore.ipuz(p); answerEdited.getJSONArray("solution").getJSONArray(0).put(1,"Z");
            Puzzle changed = ProjectStore.importFile(answerEdited); Puzzle.Entry across = changed.entries().get(0);
            check(changed.fileSurname.equals(p.fileSurname) && changed.targetDay.equals(p.targetDay) && changed.difficulty.equals(p.difficulty), "Externally updated grid retains publisher settings");
            check(changed.fixedToken(1).equals("Z") && changed.clueNeedsReview(across), "External answer edit wins and flags its unchanged clue for review");
            check(changed.clue(across).source.equals(p.clue(p.entries().get(0)).source), "An unchanged clue retains its factual source when an external answer changes");
            check(changed.email.equals(p.email) && changed.phone.equals(p.phone) && changed.address.equals(p.address), "External answer edits retain submission contact information from the extension");

            Puzzle.Entry original = p.entries().get(0); String oldKey = original.key(), oldText = p.clue(original).text, oldSource = p.clue(original).source;
            p.setManualToken(1, "Z"); check(p.clueNeedsReview(original), "Manual edit marks an answer-bound clue for review");
            Puzzle reviewedLater = ProjectStore.decode(ProjectStore.encode(p)); check(reviewedLater.clueNeedsReview(reviewedLater.entries().get(0)), "Review state survives project serialization");
            p.setBlock(3,true); check(p.clues.containsKey(oldKey), "Removing an old entry retains its clue record");
            Puzzle changedLayout = ProjectStore.decode(ProjectStore.encode(p));
            check(changedLayout.clues.get(oldKey).text.equals(oldText) && changedLayout.clues.get(oldKey).source.equals(oldSource), "Retained topology drafts preserve their factual source after reload");
            check(changedLayout.entries().stream().noneMatch(e -> e.key().equals(oldKey)), "Renumbered replacement entries cannot inherit old clues by number");

            Puzzle v1Source = new Puzzle(size); for (int i = 0; i < v1Source.manual.length; i++) v1Source.setManualToken(i,"A");
            v1Source.author = "Legacy Author"; v1Source.copyright = "Legacy copyright"; v1Source.notes = "Legacy source notes";
            Puzzle.Entry v1Entry = v1Source.entries().get(0); v1Source.setClue(v1Entry,"An old imported clue",v1Source.displayedWord(v1Entry));
            JSONObject oldIpuz = ProjectStore.ipuz(v1Source); oldIpuz.remove("org.crosswordstudio.project");
            JSONObject v1 = new JSONObject().put("format","crossword-studio").put("version",1).put("size",size).put("title","Legacy project").put("cells",new JSONArray(v1Source.cells())).put("importedIpuz",oldIpuz).put("minScore",40);
            Puzzle migrated = ProjectStore.decode(v1);
            check(migrated.clue(migrated.entries().get(0)) != null && migrated.clue(migrated.entries().get(0)).text.equals("An old imported clue"), "Version-one projects migrate their opaque source clues");
            check(migrated.author.equals("Legacy Author") && migrated.copyright.equals("Legacy copyright") && migrated.notes.equals("Legacy source notes"), "Version-one migration preserves metadata from the retained source IPUZ");
            check(!migrated.clueNeedsReview(migrated.entries().get(0)), "Unchanged legacy answers remain aligned with their migrated clues");
            check(migrated.themeWords.isEmpty() && !migrated.aiAssisted && migrated.revealerPosition.equals("either"), "New fields have safe version-one defaults");
            v1.getJSONArray("cells").put(1,"Z"); Puzzle modifiedLegacy = ProjectStore.decode(v1);
            check(modifiedLegacy.clueNeedsReview(modifiedLegacy.entries().get(0)), "Legacy edited answers retain the original clue signature for review");
        }
        for (String failure : failures) System.err.println("FAIL: " + failure);
        if (!failures.isEmpty()) throw new AssertionError(failures.size() + " of " + checks + " phase-two round-trip checks failed");
        System.out.println("PASS: " + checks + " phase-two state and migration checks, 15x15 and 21x21.");
    }
}
