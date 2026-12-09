package com.jon.crosswordstudio;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Writes the lock-migration fixtures with the model classes of CrossStudio 1.0.0, so that
 * LockModelTest reads project files exactly as the published 1.0.0 app saved them. Not part of
 * any suite. To regenerate, compile this file against Puzzle.java, ProjectStore.java,
 * FillSettings.java and WordRatings.java taken from the tag v1.0.0 (git show v1.0.0:android/app/
 * src/main/java/com/jon/crosswordstudio/NAME.java), with org.json and the Android framework jar on
 * the classpath, and run it with the output folder as its argument.
 */
public final class Generate100 {
    static String pad(String seed, int n) { StringBuilder s = new StringBuilder(); while (s.length() < n) s.append(seed); return s.substring(0, n); }
    static Puzzle.Entry across(Puzzle p, int cell) { for (Puzzle.Entry e : p.entries()) if (e.across && e.contains(cell)) return e; throw new IllegalStateException(); }
    static void type(Puzzle p, int row, int from, String word) { for (int k = 0; k < word.length(); k++) p.setManualToken(row * p.size + from + k, word.substring(k, k + 1)); }

    public static void main(String[] args) throws Exception {
        for (int n : new int[] { 15, 21 }) {
            Puzzle p = new Puzzle(n);
            p.id = "lock-migration-" + n; p.title = "Lock migration " + n; p.modified = 1765000000000L; p.symmetry = false;
            p.author = "Fixture Author"; p.minScore = 50; p.familiarOnly = false;
            p.blocks[5] = true;
            // Row 0: a complete typed answer under an explicit lock.
            type(p, 0, 0, "HELLO"); p.entryLocks.put(across(p, 0).key(), true);
            // Row 1: a complete typed answer with an explicit unlock.
            type(p, 1, 0, pad("ORDINARY", n)); p.entryLocks.put(across(p, n).key(), false);
            // Row 2: a partly typed answer under an explicit lock.
            type(p, 2, 0, "PART"); p.entryLocks.put(across(p, 2 * n).key(), true);
            // Row 4: a theme answer that appears exactly once, with no explicit choice.
            type(p, 4, 0, pad("THEMEONE", n));
            // Rows 6 and 8: the same theme answer twice (an ambiguous placement).
            type(p, 6, 0, pad("TWICE", n)); type(p, 8, 0, pad("TWICE", n));
            // Row 10: the revealer, explicitly unlocked in 1.0.
            type(p, 10, 0, pad("REVEALER", n)); p.entryLocks.put(across(p, 10 * n).key(), false);
            // Row 12: an ordinary complete typed answer with a rebus square and no lock choice.
            type(p, 12, 0, pad("KEPTWORD", n)); p.setManualToken(12 * n + 3, "STAR");
            // Row 13 has no letters and carries a lock; a lock on an answer that no longer exists is also stored.
            p.entryLocks.put(across(p, 13 * n).key(), true); p.entryLocks.put("A:1,2,3,", true);
            p.themeWords.add(new Puzzle.ThemeWord(pad("themeone", n), false));
            p.themeWords.add(new Puzzle.ThemeWord(pad("twice", n), false));
            p.themeWords.add(new Puzzle.ThemeWord("NOTINTHEGRID", false));
            p.themeWords.add(new Puzzle.ThemeWord(pad("revealer", n), true));
            // Keep history: answers 1.0 recorded as kept from automatic fill.
            p.acceptedWords.add(p.displayedWord(across(p, 12 * n))); p.acceptedWords.add(p.displayedWord(across(p, n)));
            p.rejected.add("ESNE");
            Puzzle.Entry first = across(p, 0), fourth = across(p, 4 * n);
            p.setClue(first, "Greeting", p.displayedWord(first)); p.clue(first).source = "https://example.test/hello";
            p.setClue(fourth, "The theme answer", p.displayedWord(fourth));
            String[] witness = new String[n * n];
            for (int i = 0; i < witness.length; i++) witness[i] = p.blocks[i] ? "." : p.manual[i] != ' ' ? p.fixedToken(i) : "E";
            p.setWitness(witness);
            Files.write(Paths.get(args[0], "project-1.0.0-" + n + ".json"), (ProjectStore.encode(p).toString() + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }
}
