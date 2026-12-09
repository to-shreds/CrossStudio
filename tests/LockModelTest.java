package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The CrossStudio 1.1 answer-lock model: three kinds of letters, exact lock tokens, shared
 * crossings, theme placements, migration of projects saved by 1.0.0, persistence, applying a
 * fill, Delete word, Keep word and the vocabulary profile; the engine request of every search path
 * (FillRequest), the fill options per profile and intensity, stale proposals (FillProposal) and
 * theme plans (ThemePlans). Both grid sizes. What each engine answer does to the grid is in
 * FillFlowTest.
 *
 * The migration fixtures under tests/fixtures/lock-migration were written by the model classes of
 * the tag v1.0.0 (see Generate100.java there), so they are project files exactly as the published
 * app saved them.
 */
public final class LockModelTest {
    private static int assertions;
    static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    static Puzzle.Entry entry(Puzzle p, boolean across, int cell) { for (Puzzle.Entry e : p.entries()) if (e.across == across && e.contains(cell)) return e; throw new AssertionError("No entry"); }
    static void type(Puzzle p, Puzzle.Entry e, String word) { for (int k = 0; k < e.cells.length; k++) p.setManualToken(e.cells[k], word.substring(k, k + 1)); }
    static String pad(String seed, int n) { StringBuilder s = new StringBuilder(); while (s.length() < n) s.append(seed); return s.substring(0, n); }
    static TreeSet<Integer> set(int... values) { TreeSet<Integer> s = new TreeSet<>(); for (int v : values) s.add(v); return s; }
    static boolean refuses(Runnable work, Class<? extends RuntimeException> kind) {
        try { work.run(); } catch (RuntimeException error) { return kind.isInstance(error); }
        return false;
    }
    /** A complete fill that agrees with every entered letter; other squares get a letter from their position. */
    static String[] fill(Puzzle p, int seed) {
        String[] out = new String[p.manual.length];
        for (int i = 0; i < out.length; i++) out[i] = p.blocks[i] ? "." : p.manual[i] != ' ' ? p.fixedToken(i) : Character.toString((char) ('A' + (i * 7 + seed) % 26));
        return out;
    }
    static boolean sameTokens(Puzzle a, Puzzle b) {
        if (!a.lockTokens.keySet().equals(b.lockTokens.keySet())) return false;
        for (String key : a.lockTokens.keySet()) if (!Arrays.equals(a.lockTokens.get(key), b.lockTokens.get(key))) return false;
        return true;
    }
    static boolean sameLocks(Puzzle a, Puzzle b) { return a.entryLocks.equals(b.entryLocks) && sameTokens(a, b) && a.themePlacements.equals(b.themePlacements); }
    static JSONObject fixture(String root, int size) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(new File(root, "tests/fixtures/lock-migration/project-1.0.0-" + size + ".json").toPath()), StandardCharsets.UTF_8));
    }
    /** A grid with one short answer (row 0, squares 0 to 4) and long answers elsewhere. */
    static Puzzle grid(int size) { Puzzle p = new Puzzle(size); p.symmetry = false; p.blocks[5] = true; return p; }
    /** A complete fill that keeps only what every search must keep (blocks, locks, entered rebus squares); every other square, entered or not, gets a letter from its position. */
    static String[] open(Puzzle p, int seed) {
        String[] out = p.hardCells();
        for (int i = 0; i < out.length; i++) if (out[i].equals(" ")) out[i] = Character.toString((char) ('A' + (i * 11 + seed) % 26));
        return out;
    }
    static TreeSet<String> keys(JSONObject o) { TreeSet<String> k = new TreeSet<>(); for (Iterator<String> it = o.keys(); it.hasNext();) k.add(it.next()); return k; }
    static String[] strings(JSONArray a) { String[] out = new String[a.length()]; for (int i = 0; i < out.length; i++) out[i] = a.optString(i, null); return out; }
    static Map<String, Object> prefs(Object... pairs) { Map<String, Object> m = new HashMap<>(); for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]); return m; }
    static final Map<String, Object> LEGACY = prefs("advancedFill", false, "pangramPolicy", "off", "duplicationPolicy", "off", "searchIntensity", "balanced");
    /** The same command for two puzzles, whatever order the keys are in. */
    static boolean same(JSONObject a, JSONObject b) { return a.similar(b); }

    private static void locks(int size) {
        Puzzle p = grid(size);
        Puzzle.Entry a = entry(p, true, 0), d0 = entry(p, false, 0), d1 = entry(p, false, 1);
        type(p, a, "HELLO"); p.setManualToken(a.cells[3], "STAR"); p.setManualToken(size * 3 + 7, "Q");

        // Typing does not lock, and an incomplete answer cannot be locked.
        check(p.lockTokens.isEmpty() && !p.locked(a) && !p.lockedCell(0), "Typing an answer does not lock it");
        check(Arrays.equals(p.hardCells(), hardOf(p)) && p.hardCells()[a.cells[3]].equals("STAR") && p.hardCells()[0].equals(" ") && p.hardCells()[5].equals("."), "Before any lock only blocks and the entered rebus are hard");
        check(!p.lockable(d1) && refuses(() -> p.lock(d1), IllegalStateException.class) && p.lockTokens.isEmpty(), "An incomplete answer cannot be locked");

        // A lock captures the exact tokens shown, the rebus included, and every square becomes hard.
        p.lock(a);
        check(p.locked(a) && Boolean.TRUE.equals(p.entryLocks.get(a.key())), "A complete typed answer can be locked");
        check(Arrays.equals(p.lockTokens.get(a.key()), new String[] { "H", "E", "L", "STAR", "O" }), "The lock holds its exact tokens, rebus included");
        String[] hard = p.hardCells();
        for (int k = 0; k < a.cells.length; k++) check(hard[a.cells[k]].equals(p.lockTokens.get(a.key())[k]), "Every square of a locked answer is hard");
        check(hard[5].equals(".") && hard[size * 3 + 7].equals(" ") && p.cells()[size * 3 + 7].equals("Q"), "An entered letter outside any lock stays open for explicit searches and is still part of the saved grid");
        check(p.replaceableCells().equals(set(size * 3 + 7)), "Only unlocked entered letters are replaceable");

        // A locked square keeps its token until the answer is unlocked on purpose.
        check(refuses(() -> p.setManualToken(0, "X"), IllegalStateException.class) && refuses(() -> p.setManualToken(0, " "), IllegalStateException.class) && refuses(() -> p.setManualToken(a.cells[3], "S"), IllegalStateException.class),
            "Changing or clearing a locked square is refused");
        p.setManualToken(0, "H"); p.setManualToken(a.cells[3], "star");
        check(p.fixedToken(0).equals("H") && p.fixedToken(a.cells[3]).equals("STAR") && p.locked(a), "Entering the token a lock already holds needs no unlock");
        check(p.locksAgainst(0, "X").size() == 1 && p.locksAgainst(0, "X").get(0).key().equals(a.key()) && p.locksAgainst(0, "H").isEmpty() && p.locksAgainst(0, null).size() == 1, "The model names the lock an edit would break");
        check(p.locksAt(size * 3 + 7).isEmpty() && p.locksAt(2).size() == 1, "Locks are reported per square");

        // Shared crossings: the square stays hard while any locked answer holds it; the rest of an unlocked crossing is free.
        check(!p.locked(d0) && p.hardCells()[size].equals(" "), "The other squares of an unlocked crossing answer stay free");
        p.setManualToken(size, "Z"); p.setManualToken(size, " ");
        type(p, d0, pad("HDOWNWORD", d0.cells.length));
        p.lock(d0);
        check(p.locksAt(0).size() == 2 && p.locksAgainst(0, "X").size() == 2, "A crossing square can be held by both of its answers");
        check(Puzzle.names(p.locksAgainst(0, "X")).equals("1 Across and 1 Down") && Puzzle.names(p.locksAt(1)).equals("1 Across") && Puzzle.names(Arrays.asList(a, d0, d1)).equals("1 Across, 1 Down and 2 Down"), "An unlock confirmation names the answers");
        check(p.locksAgainst(a, new String[] { "H", "E", "L", "STAR", "O" }).isEmpty() && p.locksAgainst(a, new String[] { "J", "E", "L", "STAR", "Y" }).size() == 2 && p.locksAgainst(a, new String[] { "H", "E", "L", "STAR", "Y" }).size() == 1,
            "Replacing a word names each lock it would break once, and none when every locked letter is kept");
        p.unlock(a);
        check(!p.locked(a) && p.lockedCell(0) && !p.lockedCell(1) && p.fixedToken(1).equals("E") && !p.entryLocks.containsKey(a.key()), "Unlocking one answer frees only the squares no other lock holds, and keeps the letters");
        check(refuses(() -> p.setManualToken(0, "X"), IllegalStateException.class), "The shared square is still locked by the crossing answer");
        p.setManualToken(1, "A");
        check(p.fixedToken(1).equals("A"), "An unlocked square can change again");
        p.unlock(d0);
        check(p.lockTokens.isEmpty() && p.entryLocks.isEmpty() && !p.lockedCell(0), "With every lock released the square is free");
        p.setManualToken(1, "E");

        // Two locks never disagree in the model: each captures the same grid.
        p.lock(a); p.lock(d0);
        check(p.lockTokens.get(a.key())[0].equals(p.lockTokens.get(d0.key())[0]) && p.reconcileLocks().isEmpty(), "Crossing locks agree on their shared square");

        // Layout changes that would cut, extend or alter a locked answer are refused until it is unlocked.
        check(p.locksBrokenByBlock(2, true).size() == 1 && p.locksBrokenByBlock(2, true).get(0).key().equals(a.key()) && p.locksBrokenByBlock(0, true).size() == 2, "A block inside a locked answer breaks every lock through that square");
        check(refuses(() -> p.setBlock(2, true), IllegalStateException.class) && !p.blocks[2] && p.fixedToken(2).equals("L"), "A block that would cut a locked answer is refused and nothing changes");
        check(p.locksBrokenByBlock(5, false).size() == 1 && refuses(() -> p.setBlock(5, false), IllegalStateException.class) && p.blocks[5], "Removing the block that ends a locked answer is refused: the answer would no longer be the same entry");
        check(refuses(() -> p.setBlock(3, false), IllegalStateException.class) && p.fixedToken(3).equals("STAR"), "Clearing a locked square through a block change is refused");
        check(p.locksBrokenByBlock(size * 5 + 8, true).isEmpty(), "A block away from every locked answer breaks nothing");
        p.symmetry = true;
        check(p.locksBrokenByBlock(p.manual.length - 3, true).size() == 1 && refuses(() -> p.setBlock(p.manual.length - 3, true), IllegalStateException.class), "The mirror square of a symmetric block change is checked too");
        p.symmetry = false;
        p.setBlock(size * 5 + 8, true);
        check(p.blocks[size * 5 + 8] && p.locked(a) && p.locked(d0), "Other layout changes go through and keep the locks");
        p.unlock(a); p.setBlock(2, true);
        check(p.blocks[2] && !p.entryLocks.containsKey(a.key()), "After an intentional unlock the layout can change");
    }

    /** What hardCells must be for a puzzle with no locks: blocks and entered rebus tokens only. */
    private static String[] hardOf(Puzzle p) {
        String[] out = new String[p.manual.length];
        for (int i = 0; i < out.length; i++) out[i] = p.blocks[i] ? "." : p.rebus[i] != null && p.manual[i] != ' ' ? p.rebus[i] : " ";
        return out;
    }

    private static void provenance(int size) {
        // The same shown fill reached three ways: all suggested, one answer typed, one answer kept.
        Puzzle base = grid(size); String[] shown = fill(base, 3);
        Puzzle suggested = base.copy(); suggested.setWitness(shown);
        Puzzle typed = base.copy(); Puzzle.Entry row = entry(typed, true, size * 2);
        for (int i : row.cells) typed.setManualToken(i, shown[i]);
        typed.setWitness(shown);
        Puzzle kept = base.copy(); kept.setWitness(shown); check(kept.keep(entry(kept, true, size * 2)), "Keep word succeeds on a shown answer");
        check(Arrays.equals(suggested.hardCells(), typed.hardCells()) && Arrays.equals(typed.hardCells(), kept.hardCells()), "Typed, kept and suggested letters are equally open to an explicit search");
        check(Arrays.equals(suggested.hints(), typed.hints()) && Arrays.equals(typed.hints(), kept.hints()) && Arrays.equals(suggested.hints(), shown), "Typed, kept and suggested letters give the same warm start");
        check(Arrays.equals(typed.cells(), kept.cells()) && !Arrays.equals(typed.cells(), suggested.cells()), "Only the temporary background scope tells entered letters from suggestions");
        check(kept.acceptedWords.contains(kept.displayedWord(row)) && typed.acceptedWords.isEmpty(), "Keeping records provenance; typing does not");
        check(kept.lockTokens.isEmpty() && kept.entryLocks.isEmpty() && kept.replaceableCells().size() == row.cells.length, "Keep word never locks: the kept letters stay replaceable");

        // Locking the same answer gives the same hard squares whatever its letters were before.
        for (Puzzle p : new Puzzle[] { suggested, typed, kept }) p.lock(entry(p, true, size * 2));
        check(Arrays.equals(suggested.hardCells(), typed.hardCells()) && Arrays.equals(typed.hardCells(), kept.hardCells()), "A lock is the same hard constraint for typed, kept and suggested answers");
        check(suggested.manualCount() == row.cells.length && suggested.acceptedWords.contains(suggested.displayedWord(row)) && suggested.stillMatchesSuggestion() && suggested.suggestion != null,
            "Locking a fully suggested answer first makes its letters entered and leaves the shown fill in place");
        String[] hard = suggested.hardCells(); int hardCount = 0; for (int i = 0; i < hard.length; i++) if (!suggested.blocks[i] && !hard[i].equals(" ")) hardCount++;
        check(hardCount == row.cells.length, "Only the locked answer is hard");

        // Keep entire fill: every letter becomes entered, provenance is recorded, nothing is locked.
        Puzzle all = base.copy(); all.setWitness(shown); int open = 0; for (boolean b : all.blocks) if (!b) open++;
        check(all.keepAll() && all.manualCount() == open && all.lockTokens.isEmpty() && all.entryLocks.isEmpty(), "Keep entire fill turns every suggestion into an entered letter and locks nothing");
        for (Puzzle.Entry e : all.entries()) check(all.acceptedWords.contains(all.displayedWord(e)), "Keep entire fill records provenance for every kept answer");
        check(Arrays.equals(all.hardCells(), hardOf(all)) && all.replaceableCells().size() == open, "A fully kept fill can still change: none of its letters is hard");
        Puzzle none = base.copy();
        check(!none.keepAll() && !none.keep(entry(none, true, size * 2)) && none.manualCount() == 0, "Nothing is kept while no fill is shown");
    }

    private static void undo(int size) {
        Puzzle p = grid(size); Puzzle.Entry a = entry(p, true, 0); type(p, a, "HELLO");
        EditHistory history = new EditHistory();
        history.remember(p); p.lock(a);
        history.remember(p); p.unlock(a);
        check(history.undoSteps() == 2 && !p.locked(a), "Lock and unlock are two Undo steps");
        Puzzle current = history.restore(p, false);
        check(current.locked(a) && Arrays.equals(current.lockTokens.get(a.key()), new String[] { "H", "E", "L", "L", "O" }) && Boolean.TRUE.equals(current.entryLocks.get(a.key())), "Undo of an unlock restores the lock with its tokens");
        // A clue written after the change is authoring work and survives; lock state follows the snapshot.
        current.setClue(a, "Greeting", "HELLO");
        current = history.restore(current, false);
        check(!current.locked(a) && current.entryLocks.isEmpty() && current.lockTokens.isEmpty() && current.clue(a).text.equals("Greeting"), "Undo of a lock releases it and keeps clues written since");
        check(!history.canUndo() && history.canRedo(), "The history is at its start");
        current = history.restore(current, true);
        check(current.locked(a), "Redo locks again");
        current = history.restore(current, true);
        check(!current.locked(a) && !history.canRedo() && current.fixedToken(0).equals("H"), "Redo unlocks again and the letters never changed");

        // Locking a suggested answer and undoing it puts the letters back among the suggestions.
        Puzzle q = grid(size); q.setWitness(fill(q, 5)); Puzzle.Entry row = entry(q, true, size * 4); String word = q.displayedWord(row);
        EditHistory h = new EditHistory(); h.remember(q); q.lock(row);
        Puzzle before = h.restore(q, false);
        check(before.manualCount() == 0 && !before.locked(row) && before.acceptedWords.isEmpty() && before.displayedWord(row).equals(word) && before.suggestion != null, "One Undo reverses a lock of a suggested answer completely");
        // A newer edit clears Redo; the limit is 100 steps.
        for (int i = 0; i < EditHistory.LIMIT + 20; i++) h.remember(before);
        check(h.undoSteps() == EditHistory.LIMIT && !h.canRedo(), "Undo keeps the last 100 steps and a new edit clears Redo");
        h.clear(); check(!h.canUndo() && h.restore(before, false) == null, "A cleared history restores nothing");
    }

    private static void themes(int size) throws Exception {
        Puzzle t = grid(size);
        String theme = pad("THEMEONE", size), revealer = pad("REVEALER", size), listed = pad("LISTEDONLY", size), absent = "NOTINTHEGRID";
        t.themeWords.add(new Puzzle.ThemeWord(theme.toLowerCase(), false)); t.themeWords.add(new Puzzle.ThemeWord(revealer, true));
        t.themeWords.add(new Puzzle.ThemeWord(listed, false)); t.themeWords.add(new Puzzle.ThemeWord(absent, false));
        Puzzle.Entry e4 = entry(t, true, size * 4), e10 = entry(t, true, size * 10), e6 = entry(t, true, size * 6);
        type(t, e4, theme); type(t, e10, revealer); type(t, e6, listed);

        // A word that is only in the planning list locks nothing, even when it is typed into the grid.
        check(t.lockTokens.isEmpty() && t.themePlacements.isEmpty() && RepairPlan.protection(t, e6) == null, "A planning-list word locks nothing");
        // A deliberate placement is locked by default, and the placement is recorded apart from lock state.
        check(t.placeTheme(e4, theme) && t.placeTheme(e10, revealer), "A theme plan records its placements");
        check(t.locked(e4) && t.locked(e10) && !t.entryLocks.containsKey(e4.key()) && theme.equals(t.themePlacements.get(e4.key())), "A placed theme answer and the revealer are locked by default, with no explicit choice stored");
        check("theme".equals(RepairPlan.protection(t, e4)) && "theme".equals(RepairPlan.protection(t, e10)) && !t.locked(e6), "The default lock is reported as a theme lock; the listed word stays unlocked");
        check(refuses(() -> t.setManualToken(e4.cells[0], "X"), IllegalStateException.class), "A default theme lock is a hard constraint");
        check(!t.placeTheme(e6, theme) && !t.themePlacements.containsKey(e6.key()), "A placement is recorded only where the answer is actually entered");

        List<Puzzle.ThemeStatus> status = t.themeStatus();
        check(status.size() == 4 && status.get(0).placed() && status.get(0).locked && !status.get(0).unlocked && status.get(0).shown.size() == 1 && status.get(1).revealer && status.get(1).locked, "Theme status reports the locked placements");
        check(!status.get(2).placed() && status.get(2).shown.size() == 1 && !status.get(2).missing() && !status.get(3).placed() && status.get(3).shown.isEmpty() && !status.get(3).missing(), "A listed word that was never placed is neither locked nor missing");
        check(t.missingThemeAnswers().isEmpty(), "No theme answer is missing");

        // An explicit unlock persists across a reload and is never silently re-locked.
        t.unlock(e4);
        check(!t.locked(e4) && Boolean.FALSE.equals(t.entryLocks.get(e4.key())) && t.themeUnlocked(e4) && theme.equals(t.themePlacements.get(e4.key())), "Unlocking a theme answer is stored as an explicit override and keeps the placement");
        Puzzle reloaded = ProjectStore.decode(new JSONObject(ProjectStore.encode(t).toString()));
        check(!reloaded.locked(entry(reloaded, true, size * 4)) && reloaded.themeUnlocked(entry(reloaded, true, size * 4)) && reloaded.locked(entry(reloaded, true, size * 10)) && sameLocks(t, reloaded), "The explicit unlock survives a reload; the other theme lock stays");
        check(reloaded.placeTheme(entry(reloaded, true, size * 4), theme) && !reloaded.locked(entry(reloaded, true, size * 4)), "Placing the same answer in the same entry again does not undo an explicit unlock");
        check(t.themeStatus().get(0).unlocked && !t.themeStatus().get(0).locked && !t.themeStatus().get(0).missing(), "An unlocked theme answer that is still in the grid is not missing");

        // If the unlocked theme answer then leaves the grid, that is data for the quality screen. Nothing relocks.
        t.setManualToken(e4.cells[0], "X");
        check(t.missingThemeAnswers().equals(Arrays.asList(theme)) && t.themeStatus().get(0).missing() && !t.locked(e4), "A placed theme answer that is no longer in the grid is reported as missing, not relocked");
        Puzzle again = ProjectStore.decode(new JSONObject(ProjectStore.encode(t).toString()));
        check(again.missingThemeAnswers().equals(Arrays.asList(theme)) && !again.locked(entry(again, true, size * 4)), "The missing-theme data survives a reload");
        // The answer appearing elsewhere is not missing, and still nothing is locked for it.
        Puzzle.Entry e8 = entry(t, true, size * 8); type(t, e8, theme);
        check(t.missingThemeAnswers().isEmpty() && !t.locked(e8) && t.themeStatus().get(0).shown.size() == 1, "The same answer typed elsewhere ends the warning and locks nothing");

        // A new deliberate placement locks, replacing an old explicit unlock of a different answer.
        String second = pad("SECONDTHEME", size); type(t, e4, second);
        check(t.placeTheme(e4, second) && t.locked(e4) && !t.entryLocks.containsKey(e4.key()) && second.equals(t.themePlacements.get(e4.key())), "A new placement in the same entry is locked by default");
        // An explicit lock on a placed theme answer is an ordinary explicit lock.
        t.unlock(e10); t.lock(e10);
        check(t.locked(e10) && Boolean.TRUE.equals(t.entryLocks.get(e10.key())) && "locked".equals(RepairPlan.protection(t, e10)), "Locking an unlocked theme answer again is an explicit lock");
        // Lock state follows Undo snapshots; the planning list follows the latest state.
        EditHistory history = new EditHistory(); history.remember(t); t.unlock(e10); t.themeWords.add(new Puzzle.ThemeWord("ADDEDLATER", false));
        Puzzle undone = history.restore(t, false);
        check(undone.locked(e10) && undone.themeWords.size() == 5, "Undo restores the theme lock and keeps the latest planning list");
    }

    private static void migration(String root, int size) throws Exception {
        JSONObject saved = fixture(root, size);
        check(!saved.has("lockModel") && !saved.has("lockTokens") && !saved.has("themePlacements") && !saved.has("profile") && saved.getInt("version") == 2, "The fixture is a 1.0.0 project: no lock model marker");
        Puzzle p = ProjectStore.decode(new JSONObject(saved.toString()));
        JSONArray cells = saved.getJSONArray("cells"); String[] now = p.cells();
        for (int i = 0; i < now.length; i++) check(now[i].equals(cells.getString(i)), "Opening a 1.0 project changes no letter");
        check(p.suggestion == null && p.warmSolution != null, "The saved fill stays a hint until it is checked again");
        Puzzle.Entry hello = entry(p, true, 0), ordinary = entry(p, true, size), part = entry(p, true, size * 2), theme = entry(p, true, size * 4),
            twiceA = entry(p, true, size * 6), twiceB = entry(p, true, size * 8), revealer = entry(p, true, size * 10), kept = entry(p, true, size * 12), blank = entry(p, true, size * 13);

        // Explicit true locks stay locks and capture the entered letters.
        check(p.locked(hello) && Arrays.equals(p.lockTokens.get(hello.key()), new String[] { "H", "E", "L", "L", "O" }) && Boolean.TRUE.equals(p.entryLocks.get(hello.key())), "An explicit 1.0 lock stays a lock with its letters");
        // Explicit false stays an explicit unlock.
        check(!p.locked(ordinary) && Boolean.FALSE.equals(p.entryLocks.get(ordinary.key())), "An explicit 1.0 unlock stays an explicit unlock");
        // A lock on a partly typed answer covers only the squares that have letters.
        String[] partial = p.lockTokens.get(part.key());
        check(p.locked(part) && partial.length == part.cells.length && "P".equals(partial[0]) && "T".equals(partial[3]) && partial[4] == null && partial[partial.length - 1] == null, "A 1.0 lock on a partly typed answer locks only the squares that have letters");
        check(p.lockedCell(part.cells[3]) && !p.lockedCell(part.cells[4]) && p.hardCells()[part.cells[4]].equals(" ") && "locked".equals(RepairPlan.protection(p, part)), "The untyped squares of that answer stay open");
        p.setManualToken(part.cells[4], "Y"); p.setManualToken(part.cells[4], " ");
        check(refuses(() -> p.setManualToken(part.cells[0], "X"), IllegalStateException.class), "Its typed squares are locked");
        // An identifiable theme placement is recorded and locked by default.
        String themeWord = pad("THEMEONE", size), twice = pad("TWICE", size), reveal = pad("REVEALER", size);
        check(themeWord.equals(p.themePlacements.get(theme.key())) && p.locked(theme) && !p.entryLocks.containsKey(theme.key()) && "theme".equals(RepairPlan.protection(p, theme)), "A theme answer that is exactly one fully entered answer becomes a locked placement");
        // An ambiguous placement creates no lock and is exposed as data.
        check(!p.locked(twiceA) && !p.locked(twiceB) && !p.themePlacements.containsValue(twice), "A theme answer entered twice is not guessed at: no placement, no lock");
        Puzzle.ThemeStatus ambiguous = p.themeStatus().get(1);
        check(ambiguous.answer.equals(twice) && ambiguous.ambiguous() && ambiguous.shown.size() == 2 && !ambiguous.placed(), "The ambiguous placement is exposed as data");
        check(!p.themeStatus().get(2).placed() && p.themeStatus().get(2).shown.isEmpty(), "A listed theme answer that is not in the grid creates nothing");
        // The explicitly unlocked revealer: placement recorded, unlock kept.
        check(reveal.equals(p.themePlacements.get(revealer.key())) && !p.locked(revealer) && p.themeUnlocked(revealer) && p.themeStatus().get(3).unlocked, "An explicitly unlocked revealer keeps its placement and stays unlocked");
        // Nothing is inferred from typed letters or keep history.
        check(!p.locked(kept) && !p.entryLocks.containsKey(kept.key()) && RepairPlan.protection(p, kept) == null && p.acceptedWords.contains(p.displayedWord(ordinary)), "A complete typed answer with keep history is not locked");
        check(p.fixedToken(kept.cells[3]).equals("STAR") && p.hardCells()[kept.cells[3]].equals("STAR") && p.hardCells()[kept.cells[2]].equals(" ") && !p.lockedCell(kept.cells[3]), "The entered rebus keeps its token without locking the rest of its answer");
        // Locks that protected nothing in 1.0 are dropped.
        check(!p.entryLocks.containsKey(blank.key()) && !p.entryLocks.containsKey("A:1,2,3,") && !p.locked(blank), "A lock on an empty answer or on an answer that no longer exists is dropped");
        check(p.lockTokens.size() == 3 && p.themePlacements.size() == 2 && p.entryLocks.size() == 4, "Exactly the explicit locks and the identifiable theme placement are locked");
        // The old protection preferences no longer exist: nothing reads them.
        for (java.lang.reflect.Field field : RepairPlan.Settings.class.getDeclaredFields()) check(!field.getName().toLowerCase().contains("protect"), "RepairPlan.Settings has no automatic protection switch");
        TreeSet<Integer> protectedSquares = new TreeSet<>(); for (int i : hello.cells) protectedSquares.add(i); for (int k = 0; k < 4; k++) protectedSquares.add(part.cells[k]); for (int i : theme.cells) protectedSquares.add(i);
        check(RepairPlan.protectedCells(p).equals(protectedSquares), "Repair protects exactly the migrated locks");

        // The first save writes the marker, so the migration runs once.
        JSONObject first = ProjectStore.encode(p);
        check(first.getInt("lockModel") == ProjectStore.LOCK_MODEL && first.getJSONObject("lockTokens").length() == 3 && first.getJSONObject("themePlacements").length() == 2 && first.getInt("version") == 2, "The saved project carries the lock model marker, tokens and placements");
        check(first.getJSONObject("lockTokens").getJSONArray(part.key()).isNull(4) && first.getJSONObject("lockTokens").getJSONArray(part.key()).getString(0).equals("P"), "A partial lock is saved with its uncovered squares");
        for (int i = 0; i < now.length; i++) check(first.getJSONArray("cells").getString(i).equals(cells.getString(i)), "Saving after migration changes no letter");
        Puzzle second = ProjectStore.decode(new JSONObject(first.toString()));
        check(sameLocks(p, second) && Arrays.equals(p.cells(), second.cells()), "A migrated project reloads with the same locks");
        // Changes made after migration are never overridden by a second migration.
        second.unlock(entry(second, true, 0)); second.unlock(entry(second, true, size * 4));
        for (int i : entry(second, true, size * 8).cells) second.setManualToken(i, " ");
        Puzzle third = ProjectStore.decode(new JSONObject(ProjectStore.encode(second).toString()));
        check(!third.locked(entry(third, true, 0)) && !third.entryLocks.containsKey(hello.key()), "An explicit lock released after migration stays released");
        check(!third.locked(entry(third, true, size * 4)) && third.themeUnlocked(entry(third, true, size * 4)), "A theme lock released after migration is not locked again");
        check(!third.themePlacements.containsValue(twice) && !third.locked(entry(third, true, size * 6)), "A placement that became identifiable later is not inferred on the next load");
        check(third.profile().equals(Puzzle.CLEAN) && !third.curated && !third.familiarOnly && third.minScore == 50, "The project keeps exactly the vocabulary it was saved with");
    }

    private static void persistence(int size) throws Exception {
        Puzzle p = grid(size); Puzzle.Entry a = entry(p, true, 0), row = entry(p, true, size * 2), themeRow = entry(p, true, size * 4);
        type(p, a, "HELLO"); p.setManualToken(a.cells[3], "STAR"); type(p, row, pad("ORDINARY", size)); type(p, themeRow, pad("THEMEONE", size));
        p.themeWords.add(new Puzzle.ThemeWord(pad("THEMEONE", size), false));
        p.lock(a); p.placeTheme(themeRow, pad("THEMEONE", size)); p.lock(row); p.unlock(themeRow); p.setProfile(Puzzle.CURATED);
        p.declined.add("GONE");

        // Save and reload.
        JSONObject json = ProjectStore.encode(p);
        check(json.getInt("lockModel") == 1 && json.getJSONObject("lockTokens").getJSONArray(a.key()).getString(3).equals("STAR") && json.getJSONObject("entryLocks").length() == 3 && !json.has("declined"), "Locks, their tokens and the explicit unlock are saved; declined words are not");
        Puzzle back = ProjectStore.decode(new JSONObject(json.toString()));
        check(sameLocks(p, back) && back.locked(entry(back, true, 0)) && back.themeUnlocked(entry(back, true, size * 4)) && back.declined.isEmpty() && back.curated, "A reload restores locks, tokens, placements and the profile, and forgets declined words");
        // Copy is deep.
        Puzzle copy = p.copy(); copy.lockTokens.get(a.key())[0] = "X"; copy.unlock(entry(copy, true, size * 2)); copy.declined.clear();
        check(p.lockTokens.get(a.key())[0].equals("H") && p.locked(row) && p.declined.contains("GONE") && p.copy().declined.contains("GONE") && sameLocks(p, p.copy()), "A copy carries the lock state and the declined words, and shares nothing");

        // History checkpoint and restore.
        File folder = Files.createTempDirectory("crossstudio-locks").toFile(); AtomicLong clock = new AtomicLong(100000);
        PuzzleHistory history = new PuzzleHistory(folder, clock::get);
        history.checkpoint(p, "Locked", true, false, 10);
        Puzzle later = p.copy(); later.unlock(entry(later, true, 0)); later.unlock(entry(later, true, size * 2)); later.setManualToken(0, "J"); later.setProfile(Puzzle.BROADER);
        clock.addAndGet(5); history.checkpoint(later, "Unlocked", false, false, 10);
        check(history.list(p.id).size() == 2, "Lock changes are project changes: each state is its own checkpoint");
        Puzzle restored = history.prepareRestore(later, history.list(p.id).get(1), 10);
        check(sameLocks(p, restored) && restored.fixedToken(0).equals("H") && restored.curated, "Restoring a checkpoint restores its locks, tokens, placements and profile");

        // Project export and import (IPUZ with the project extension), unchanged outside the app.
        p.declined.clear();
        Puzzle imported = ProjectStore.importFile(new JSONObject(ProjectStore.ipuz(p).toString()));
        check(sameLocks(p, imported) && Arrays.equals(p.cells(), imported.cells()) && imported.curated, "Export and import keep locks, tokens, placements and the profile");
        check(sameLocks(p, ProjectStore.importFile(new JSONObject(ProjectStore.encode(p).toString()))), "A project file import keeps them too");

        // The same file with a locked answer changed outside the app: the outer grid wins, that lock
        // cannot hold, no letter is changed back, and every other lock stays.
        Puzzle complete = p.copy(); complete.setWitness(fill(complete, 2));
        JSONObject edited = ProjectStore.ipuz(complete);
        edited.getJSONArray("solution").getJSONArray(0).put(1, "A");
        Puzzle outer = ProjectStore.importFile(edited);
        check(outer.fixedToken(1).equals("A") && !outer.locked(entry(outer, true, 0)) && !outer.entryLocks.containsKey(a.key()), "A locked answer changed outside the app loses its lock, and the outside letter stays");
        check(outer.locked(entry(outer, true, size * 2)) && outer.themeUnlocked(entry(outer, true, size * 4)) && outer.curated, "Locks whose letters are unchanged, the explicit unlock and the profile come along");

        // Two locks that conflict in a saved file: the one that disagrees with the saved letters is
        // dropped, the other holds, and no letter changes.
        Puzzle q = grid(size); Puzzle.Entry qa = entry(q, true, 0), qd = entry(q, false, 0);
        type(q, qa, "HELLO"); type(q, qd, pad("HDOWNWORD", qd.cells.length)); q.lock(qa); q.lock(qd);
        JSONObject conflict = ProjectStore.encode(q);
        conflict.getJSONObject("lockTokens").getJSONArray(qd.key()).put(0, "X");
        Puzzle resolved = ProjectStore.decode(conflict);
        check(resolved.locked(entry(resolved, true, 0)) && !resolved.locked(entry(resolved, false, 0)) && !resolved.entryLocks.containsKey(qd.key()) && Arrays.equals(resolved.cells(), q.cells()), "Of two saved locks that disagree on a square, only the one matching the letters holds");
        // Malformed lock data is ignored without losing the project.
        JSONObject junk = ProjectStore.encode(q);
        junk.getJSONObject("lockTokens").put("junk", new JSONArray().put("A")).put("A:1,2,3,", new JSONArray().put("A").put("B").put("C")).put(qa.key(), new JSONArray().put("H"));
        junk.getJSONObject("entryLocks").put("junk", true).put("A:1,2,", "yes");
        junk.put("themePlacements", new JSONObject().put("junk", "WORD").put("A:900,901,902,", "WORD"));
        Puzzle cleaned = ProjectStore.decode(junk);
        check(!cleaned.locked(entry(cleaned, true, 0)) && cleaned.locked(entry(cleaned, false, 0)) && cleaned.lockTokens.size() == 1 && cleaned.entryLocks.size() == 1 && Arrays.equals(cleaned.cells(), q.cells()), "Malformed lock entries are dropped and the letters are untouched");
        check(cleaned.themeStatus().isEmpty() && cleaned.missingThemeAnswers().isEmpty(), "A placement that names no answer of the grid is harmless");

        // Two locked answers may hold the same word; the model keeps both and the engine reports the conflict.
        Puzzle twin = grid(size); Puzzle.Entry r2 = entry(twin, true, size * 2), r4 = entry(twin, true, size * 4);
        type(twin, r2, pad("SAMEWORD", size)); type(twin, r4, pad("SAMEWORD", size)); twin.lock(r2); twin.lock(r4);
        check(twin.locked(r2) && twin.locked(r4) && twin.hardCells()[r2.cells[0]].equals("S") && twin.hardCells()[r4.cells[0]].equals("S"), "Two locks holding the same word both stay; neither is released silently");
    }

    private static void applyFill(int size) {
        Puzzle f = grid(size); Puzzle.Entry locked = entry(f, true, 0), typed = entry(f, true, size * 2), other = entry(f, true, size * 6);
        type(f, locked, "HELLO"); f.lock(locked); type(f, typed, pad("ORDINARY", size)); f.setManualToken(size * 8 + 2, "STAR");
        f.setWitness(fill(f, 1));
        f.setClue(typed, "A clue for the typed answer", f.displayedWord(typed)); f.setClue(other, "A clue for an untouched answer", f.displayedWord(other));
        Puzzle.Entry down0 = entry(f, false, typed.cells[0]); f.setClue(down0, "A clue for a crossing answer", f.displayedWord(down0));
        String[] next = f.shownCells().clone();
        next[typed.cells[0]] = "Z"; next[typed.cells[1]] = "Z"; next[size * 10 + 4] = "W";
        check(!f.acceptsWitness(next), "The background scope refuses a fill that changes an entered letter");
        check(f.acceptsFill(next) && f.changedCells(next).equals(set(typed.cells[0], typed.cells[1])), "An explicit search may replace unlocked entered letters");
        check(f.changedEntries(next).size() == 3, "The change count names the answers with a replaced entered letter: the answer and its two crossings");
        String[] breaksLock = next.clone(); breaksLock[0] = "J";
        String[] breaksRebus = next.clone(); breaksRebus[size * 8 + 2] = "S";
        String[] movesBlock = next.clone(); movesBlock[5] = "A";
        Puzzle untouched = f.copy();
        check(!f.acceptsFill(breaksLock) && !f.acceptsFill(breaksRebus) && !f.acceptsFill(movesBlock) && refuses(() -> f.applyFill(breaksLock), IllegalArgumentException.class), "A fill that changes a locked token, the rebus or a block is refused");
        check(Arrays.equals(f.cells(), untouched.cells()) && Arrays.equals(f.shownCells(), untouched.shownCells()), "A refused fill changes nothing");

        EditHistory history = new EditHistory(); history.remember(f);
        int replaced = f.applyFill(next);
        check(replaced == 2 && f.manual[typed.cells[0]] == ' ' && f.manual[typed.cells[1]] == ' ' && f.displayedToken(typed.cells[0]).equals("Z"), "Unlocked entered letters that differ are replaced and become suggestions");
        for (int k = 2; k < typed.cells.length; k++) check(f.manual[typed.cells[k]] != ' ', "Entered letters the fill agrees with stay entered");
        check(f.locked(locked) && f.fixedToken(0).equals("H") && f.fixedToken(size * 8 + 2).equals("STAR") && Arrays.equals(f.shownCells(), next) && f.suggestion != null, "The locked answer and the rebus are exactly as before, and the grid shows the fill");
        // Clue drafts are flagged for review where the answer changed; they are never moved to another answer.
        check(f.clueNeedsReview(typed) && f.clueNeedsReview(down0) && !f.clueNeedsReview(other), "Clues of changed answers need review; a clue of an unchanged answer does not");
        check(f.clue(typed).text.equals("A clue for the typed answer") && f.clue(typed).answer.equals(untouched.displayedWord(typed)) && f.clues.keySet().equals(untouched.clues.keySet()), "A draft stays with its entry and keeps the answer it was written for");
        // One Undo restores everything.
        Puzzle before = history.restore(f, false);
        check(Arrays.equals(before.cells(), untouched.cells()) && Arrays.equals(before.shownCells(), untouched.shownCells()) && before.locked(locked) && !before.clueNeedsReview(typed) && history.undoSteps() == 0, "One Undo restores every replaced letter");
        Puzzle redone = history.restore(before, true);
        check(Arrays.equals(redone.shownCells(), next) && redone.manual[typed.cells[0]] == ' ', "Redo applies the fill again");
    }

    private static void deleteWord(int size) throws Exception {
        Puzzle d = grid(size); Puzzle.Entry down = entry(d, false, 0), across = entry(d, true, size * 3);
        type(d, down, pad("HDOWNWORD", down.cells.length)); d.lock(down);
        String word = d.fixedToken(size * 3) + pad("CROSSING", size).substring(1);
        type(d, across, word); d.setWitness(fill(d, 4));
        check(refuses(() -> d.deleteWord(down), IllegalStateException.class) && d.locked(down), "Delete word on a locked answer needs an unlock first");
        EditHistory history = new EditHistory(); history.remember(d);
        int cleared = d.deleteWord(across);
        check(cleared == across.cells.length - 1 && d.fixedToken(size * 3).equals(word.substring(0, 1)) && d.locked(down), "Delete word clears only the unlocked squares: the locked crossing letter stays");
        for (int k = 1; k < across.cells.length; k++) check(d.manual[across.cells[k]] == ' ', "The unlocked squares are cleared");
        check(d.declined.equals(new TreeSet<>(Arrays.asList(word))) && d.suggestion == null && d.warmSolution != null, "The removed word is declined for the session and the old fill is only a hint");
        check(!ProjectStore.encode(d).has("declined") && d.rejected.isEmpty(), "A declined word is not saved and is not a puzzle exclusion");
        // Undo restores the letters and takes the word off the declined list; Redo declines it again.
        Puzzle before = history.restore(d, false);
        check(before.declined.isEmpty() && before.enteredWord(across).equals(word) && before.suggestion != null, "Undo restores the answer and no longer declines it");
        Puzzle again = history.restore(before, true);
        check(again.declined.contains(word) && again.manual[across.cells[1]] == ' ', "Redo deletes and declines again");
        // Entering the word again by hand ends the decline.
        type(again, across, word); again.reviveEntered();
        check(again.declined.isEmpty(), "A declined word the constructor enters again is no longer declined");

        // A suggested answer: nothing entered changes, the word is declined, one Undo brings the fill back.
        Puzzle s = grid(size); s.setWitness(fill(s, 6)); Puzzle.Entry row = entry(s, true, size * 5); String shown = s.displayedWord(row);
        EditHistory h = new EditHistory(); h.remember(s);
        check(s.deleteWord(row) == row.cells.length && s.declined.contains(shown) && s.manualCount() == 0 && s.suggestion == null, "Deleting a suggested answer declines it");
        check(h.restore(s, false).declined.isEmpty(), "Undo of that deletion ends the decline");
        // Keep word on a declined word ends the decline as well.
        Puzzle k = grid(size); k.setWitness(fill(k, 6)); k.declined.add(k.displayedWord(entry(k, true, size * 5))); k.keep(entry(k, true, size * 5));
        check(k.declined.isEmpty(), "Keeping a word ends its decline");
        // An incomplete answer: its letters are cleared and nothing is declined.
        Puzzle partial = grid(size); partial.setManualToken(size * 7 + 1, "A"); partial.setManualToken(size * 7 + 2, "B");
        check(partial.deleteWord(entry(partial, true, size * 7)) == 2 && partial.declined.isEmpty() && partial.manualCount() == 0, "Deleting an incomplete answer clears its letters and declines nothing");
        // Changed on purpose in 1.1 (PLAN section 7, "preserve rebuses"): an entered rebus square is part
        // of the grid's geometry and is held by every search (hardCells), so Delete word leaves it in
        // place and clears the rest of the answer. In 1.0, Clear this entry removed the rebus as well.
        // The rebus dialog and the delete key still remove it.
        Puzzle rebus = grid(size); Puzzle.Entry r = entry(rebus, true, size * 9); type(rebus, r, pad("REBUSWORD", size)); rebus.setManualToken(r.cells[2], "HEART");
        String rebusWord = rebus.displayedWord(r);
        check(rebus.deletable(r) == r.cells.length - 1, "Delete word counts every square of the answer except the entered rebus");
        check(rebus.deleteWord(r) == r.cells.length - 1 && "HEART".equals(rebus.rebus[r.cells[2]]) && rebus.fixedToken(r.cells[2]).equals("HEART") && rebus.manualCount() == 1, "Delete word keeps an entered rebus square and clears the other squares");
        check(rebus.hardCells()[r.cells[2]].equals("HEART") && rebus.deletable(r) == 0 && rebus.deleteWord(r) == 0, "The kept rebus is still held by every search, and a second Delete word has nothing to clear");
        check(rebus.declined.contains(rebusWord) == (rebusWord.length() <= 21), "The removed word is declined with its rebus letters when the engine could hold a word that long");
        rebus.setManualToken(r.cells[2], " ");
        check(rebus.rebus[r.cells[2]] == null && rebus.manualCount() == 0, "The delete key still removes the rebus square");
        // deletable: what the Delete word control is enabled by.
        Puzzle count = grid(size); Puzzle.Entry c0 = entry(count, true, 0), cd = entry(count, false, 0);
        check(count.deletable(c0) == 0 && count.deletable(null) == 0, "An empty answer has nothing to delete");
        count.setManualToken(1, "E");
        check(count.deletable(c0) == 1, "An entered letter can be deleted");
        type(count, cd, pad("HDOWNWORD", cd.cells.length)); count.lock(cd);
        check(count.deletable(c0) == 1 && count.deletable(cd) == 0, "A square a lock holds is not counted, in the locked answer or in its crossing");
        count.setWitness(fill(count, 2));
        check(count.deletable(c0) == c0.cells.length - 1, "Suggested letters count once a fill is shown; the locked crossing square still does not");
    }

    private static void profiles(int size) throws Exception {
        check(Puzzle.DEFAULT_PROFILE.equals(Puzzle.CURATED), "The fresh-install default profile is held in one constant");
        Puzzle fresh = new Puzzle(size);
        check(fresh.profile().equals(Puzzle.FAMILIAR) && !fresh.curated && !ProjectStore.encode(fresh).has("profile"), "A puzzle is Familiar unless told otherwise, and stores no profile field");
        File folder = Files.createTempDirectory("crossstudio-profile").toFile(); AtomicLong clock = new AtomicLong(100000);
        PuzzleHistory history = new PuzzleHistory(folder, clock::get);
        for (String profile : new String[] { Puzzle.FAMILIAR, Puzzle.CURATED, Puzzle.CLEAN, Puzzle.BROADER }) {
            Puzzle p = new Puzzle(size); p.setProfile(profile); p.setManualToken(0, "A");
            check(p.profile().equals(profile), "The profile reads back: " + profile);
            check(p.curated == profile.equals(Puzzle.CURATED) && p.minScore == (profile.equals(Puzzle.BROADER) ? 40 : 50) && p.familiarOnly == (profile.equals(Puzzle.FAMILIAR) || profile.equals(Puzzle.CURATED)), "The profile maps to the saved fields: " + profile);
            JSONObject json = ProjectStore.encode(p);
            check(json.has("profile") == profile.equals(Puzzle.CURATED), "Only Curated writes the profile field: " + profile);
            check(ProjectStore.decode(new JSONObject(json.toString())).profile().equals(profile), "Save and reload keep the profile: " + profile);
            check(p.copy().profile().equals(profile), "A copy keeps the profile: " + profile);
            check(ProjectStore.importFile(new JSONObject(ProjectStore.ipuz(p).toString())).profile().equals(profile), "Export and import keep the profile: " + profile);
            Puzzle next = new Puzzle(size == 15 ? 21 : 15); next.inheritVocabulary(p);
            check(next.profile().equals(profile), "A new puzzle inherits the profile: " + profile);
            clock.addAndGet(5); history.checkpoint(p, "Profile " + profile, false, false, 20);
            Puzzle changed = p.copy(); changed.setProfile(profile.equals(Puzzle.CLEAN) ? Puzzle.BROADER : Puzzle.CLEAN);
            check(history.prepareRestore(changed, history.list(p.id).get(0), 20).profile().equals(profile), "A history restore brings the profile back: " + profile);
            EditHistory undo = new EditHistory(); undo.remember(p); Puzzle switched = p.copy(); switched.setProfile(Puzzle.BROADER);
            check(undo.restore(switched, false).profile().equals(profile), "Undo of a profile change restores it: " + profile);
        }
        // A 1.0 pair the dialog never produced still reads as what 1.0 called it, and is kept exactly.
        Puzzle odd = new Puzzle(size); odd.minScore = 40; odd.familiarOnly = true;
        Puzzle oddBack = ProjectStore.decode(ProjectStore.encode(odd));
        check(oddBack.minScore == 40 && oddBack.familiarOnly && oddBack.profile().equals(Puzzle.FAMILIAR), "An unusual saved pair is preserved as saved");
        check(refuses(() -> new Puzzle(size).setProfile("everything"), IllegalArgumentException.class), "An unknown profile is refused");
        check(Puzzle.profileName(Puzzle.CURATED).equals("Curated") && Puzzle.profileName(Puzzle.CLEAN).equals("Clean") && Puzzle.profileName(Puzzle.BROADER).equals("Broader") && Puzzle.profileName(Puzzle.FAMILIAR).equals("Familiar"), "Profiles have their names");
    }

    /** The engine request of every search path: what holds, what is only a hint, and nothing about who entered a letter. */
    private static void requests(int size) throws Exception {
        Puzzle p = grid(size); Puzzle.Entry locked = entry(p, true, 0), typed = entry(p, true, size * 2);
        type(p, locked, "HELLO"); p.lock(locked); type(p, typed, pad("ORDINARY", size)); p.setManualToken(size * 8 + 2, "STAR");
        p.setWitness(fill(p, 1)); p.rejected.add("LEFTOUT"); p.declined.add("DECLINED"); p.allowedRepeats.add("SET");
        WordRatings ratings = new WordRatings(Arrays.asList("LIKED"), Arrays.asList("WEAK"), Arrays.asList("NEVER"));
        FillSettings normal = FillSettings.from(prefs());
        JSONObject options = normal.engineOptions(p, ratings);
        String[] entered = p.cells(), hard = p.hardCells(), shown = p.shownCells();
        check(entered[typed.cells[0]].equals("O") && hard[typed.cells[0]].equals(" ") && hard[0].equals("H") && hard[size * 8 + 2].equals("STAR") && shown[typed.cells[0]].equals("O"), "The fixture: a locked answer, an entered answer that is not locked, an entered rebus and a fill on screen");
        TreeSet<String> optionKeys = keys(options);
        check(optionKeys.equals(new TreeSet<>(Arrays.asList("advanced", "banned", "familiarOnly", "minScore", "policy", "ratings", "solver"))) && options.getInt("solver") == 2, "The fill options: vocabulary, exclusions, ratings, requirements, and the 1.1 solver with every policy");
        check(Arrays.equals(strings(options.getJSONArray("banned")), new String[] { "DECLINED", "LEFTOUT", "NEVER" }), "Excluded ratings, this puzzle's exclusions and the words declined this session all reach the engine as banned");
        check(keys(options.getJSONObject("policy")).equals(new TreeSet<>(Arrays.asList("allowedRepeats", "budgetMs", "duplication", "intensity", "pangram", "rareLetters", "rareTarget"))), "The policy carries the requirements and the search allowance and nothing about the origin of a letter");

        // Stage 1: locked and entered letters hold; the fill on screen is the hint; the engine is asked to settle.
        JSONObject s1 = FillRequest.start(p, options, FillRequest.Kind.STAGE1, true);
        check(s1.getInt("solver") == 2 && s1.has("policy") && s1.getInt("width") == size && s1.getInt("height") == size, "Stage 1 runs the 1.1 solver on this grid");
        check(Arrays.equals(strings(s1.getJSONArray("cells")), entered), "Stage 1 holds the locked and the entered letters");
        check(Arrays.equals(strings(s1.getJSONArray("hints")), shown) && s1.getBoolean("settle") && !s1.has("reroll") && !s1.has("warmSolution"), "Stage 1 sends the fill on screen as hints and asks the engine to settle");
        check(!FillRequest.start(p, options, FillRequest.Kind.STAGE1, false).has("settle") && FillRequest.key(s1).equals(FillRequest.key(FillRequest.start(p, options, FillRequest.Kind.STAGE1, false))), "The search that follows a settled answer is the same request without settle");
        TreeSet<String> added = keys(s1); added.removeAll(optionKeys);
        check(added.equals(new TreeSet<>(Arrays.asList("cells", "height", "hints", "settle", "width"))), "Stage 1 adds only the grid, the letters that hold, the hints and settle");
        check(FillRequest.limitMs(s1) == 33000, "The controller's limit is the search allowance plus a margin");

        // Stage 2, alternatives: only the locks (and the rebus) hold; every other letter on screen is a hint.
        for (FillRequest.Kind kind : new FillRequest.Kind[] { FillRequest.Kind.STAGE2, FillRequest.Kind.ALTERNATIVES }) {
            JSONObject s2 = FillRequest.start(p, options, kind, false);
            check(Arrays.equals(strings(s2.getJSONArray("cells")), hard) && Arrays.equals(strings(s2.getJSONArray("hints")), shown) && s2.getInt("solver") == 2, kind + " holds only the locked letters; entered letters travel as hints");
            check(!s2.has("settle") && !s2.has("reroll") && !s2.has("warmSolution") && same(s2.getJSONObject("policy"), options.getJSONObject("policy")), kind + " searches with the same requirements");
        }
        // New fill: only the locks hold and the fill on screen is ignored.
        JSONObject fresh = FillRequest.start(p, options, FillRequest.Kind.NEW_FILL, true);
        check(Arrays.equals(strings(fresh.getJSONArray("cells")), hard) && fresh.getBoolean("reroll") && !fresh.has("hints") && !fresh.has("settle") && !fresh.has("warmSolution") && fresh.getInt("solver") == 2, "New fill holds only the locks and sends no hint");
        // Deep search: only the locks hold, the fill on screen is the starting point, intensity deep with its own allowance.
        JSONObject deep = FillRequest.deep(p, normal, ratings, true);
        JSONObject deepPolicy = deep.getJSONObject("policy");
        check(Arrays.equals(strings(deep.getJSONArray("cells")), hard) && Arrays.equals(strings(deep.getJSONArray("hints")), shown) && deep.getBoolean("settle") && deep.getInt("solver") == 2, "Deep search holds only the locks and starts from the fill on screen");
        check(deepPolicy.getString("intensity").equals("deep") && deepPolicy.getLong("budgetMs") == (size > 15 ? 300000 : 180000) && deepPolicy.getString("pangram").equals("require") && deepPolicy.getString("duplication").equals("require"), "Deep search keeps the puzzle's requirements and has its own allowance");
        check(FillRequest.limitMs(deep) == (size > 15 ? 303000 : 183000) && !FillRequest.deep(p, normal, ratings, false).has("settle"), "Deep search runs for its whole allowance");
        check(same(FillRequest.start(p, normal.deepOptions(p, ratings), FillRequest.Kind.DEEP, true), deep), "The Deep request is the start request with the Deep options");

        // Improve fill and Improve around: the locks hold, the fill on screen is the starting solution.
        List<Integer> region = new ArrayList<>(); for (int i : typed.cells) region.add(i);
        JSONObject improve = FillRequest.improve(p, normal, ratings, null), around = FillRequest.improve(p, normal, ratings, region);
        check(Arrays.equals(strings(improve.getJSONArray("cells")), hard) && Arrays.equals(strings(improve.getJSONArray("solution")), shown) && improve.getInt("solver") == 2 && !improve.has("region"), "Improve fill holds only the locks and starts from the fill on screen");
        check(around.getJSONArray("region").length() == typed.cells.length && around.getJSONArray("region").getInt(0) == typed.cells[0] && Arrays.equals(strings(around.getJSONArray("cells")), hard), "Improve around adds the region as a temporary boundary");
        Puzzle quick = p.copy(); quick.intensityMode = "quick";
        check(FillRequest.improve(quick, normal, ratings, null).getJSONObject("policy").getString("intensity").equals("balanced") && FillRequest.improve(p, FillSettings.from(LEGACY), ratings, null).getInt("solver") == 2, "Improve always carries a policy and the 1.1 solver, and never the stop-at-first-fill intensity");

        // Repair: the entered letters as the grid, the locked squares as the ones it may not change.
        RepairPlan.Settings repairSettings = new RepairPlan.Settings();
        JSONObject repair = FillRequest.repair(p, repairSettings, options, true);
        JSONArray kept = repair.getJSONArray("protectedCells"); TreeSet<Integer> protectedSquares = new TreeSet<>(); for (int i = 0; i < kept.length(); i++) protectedSquares.add(kept.getInt(i));
        check(Arrays.equals(strings(repair.getJSONArray("cells")), entered) && protectedSquares.equals(set(locked.cells)) && repair.getBoolean("skipAsIs") && repair.getInt("solver") == 2, "Repair sends every entered letter and protects exactly the locked squares");
        check(same(repair, RepairPlan.request(p, repairSettings, options, true)) && !protectedSquares.contains(typed.cells[0]) && !protectedSquares.contains(size * 8 + 2), "An entered answer that is not locked is changeable for repair, whoever entered it");

        // The Words list: an unlocked answer is matched against every entered letter; a locked answer against the other locks only.
        check(Arrays.equals(FillRequest.candidateCells(p, typed, true), entered) && Arrays.equals(FillRequest.candidateCells(p, typed, false), hard), "Words for an unlocked answer match the entered letters, or only the locks when asked");
        String[] forLocked = FillRequest.candidateCells(p, locked, false);
        check(forLocked[0].equals(" ") && forLocked[4].equals(" ") && forLocked[size * 8 + 2].equals("STAR") && p.locked(locked), "Words for a locked answer leave its own squares open, and asking does not unlock it");
        Puzzle crossed = p.copy(); Puzzle.Entry down = entry(crossed, false, 0); type(crossed, down, pad("HDOWNWORD", down.cells.length)); crossed.lock(down);
        String[] forCrossed = FillRequest.candidateCells(crossed, entry(crossed, true, 0), false);
        check(forCrossed[0].equals("H") && forCrossed[1].equals(" ") && forCrossed[size].equals("D"), "A square that a crossing lock also holds still counts for the Words list");

        // The theme workshop's current-grid search: only the locks hold; the puzzle's fill options are laid over the request.
        JSONObject layout = FillRequest.themeLayout(p);
        check(layout.getString("id").equals("current") && Arrays.equals(strings(layout.getJSONArray("cells")), hard) && Arrays.equals(strings(layout.getJSONArray("warmSolution")), shown), "The theme workshop searches the current grid with only the locks held");
        check(FillRequest.themeLayout(grid(size)).isNull("warmSolution"), "A grid that never had a fill sends no hint to the theme workshop");
        JSONObject theme = FillRequest.theme(new JSONObject().put("answers", new JSONArray().put("THEMEWORD")).put("layouts", new JSONArray().put(layout)), options);
        check(theme.getInt("solver") == 2 && theme.has("policy") && theme.getJSONArray("banned").similar(options.getJSONArray("banned")) && theme.getJSONArray("answers").length() == 1, "The theme search carries the vocabulary, the exclusions and the requirements of every other search");

        // Legacy / fast: no policy, no solver field, the exact 0.4.1 command shape; only the content of its cells follows the lock model.
        FillSettings legacy = FillSettings.from(LEGACY); WordRatings none = new WordRatings(null, null, null);
        Puzzle plain = p.copy(); plain.rejected.clear(); plain.declined.clear();
        JSONObject legacyOptions = legacy.engineOptions(plain, none);
        TreeSet<String> shape = new TreeSet<>(Arrays.asList("banned", "cells", "familiarOnly", "height", "minScore", "reroll", "warmSolution", "width"));
        JSONObject l1 = FillRequest.start(plain, legacyOptions, FillRequest.Kind.STAGE1, true);
        check(keys(l1).equals(shape) && !l1.getBoolean("reroll") && Arrays.equals(strings(l1.getJSONArray("cells")), entered) && Arrays.equals(strings(l1.getJSONArray("warmSolution")), plain.warmSolution), "Legacy / fast background fill is the 0.4.1 command: cells, warmSolution, reroll");
        check(FillRequest.limitMs(l1) == 30000, "Legacy / fast keeps the 30 second limit");
        JSONObject l2 = FillRequest.start(plain, legacyOptions, FillRequest.Kind.STAGE2, false), l3 = FillRequest.start(plain, legacyOptions, FillRequest.Kind.NEW_FILL, false);
        check(keys(l2).equals(shape) && !l2.getBoolean("reroll") && Arrays.equals(strings(l2.getJSONArray("cells")), hard) && Arrays.equals(strings(l2.getJSONArray("warmSolution")), shown), "Legacy / fast stage 2 has the same shape with only the locks held");
        check(keys(l3).equals(shape) && l3.getBoolean("reroll") && Arrays.equals(strings(l3.getJSONArray("cells")), hard), "Legacy / fast New fill is the 0.4.1 reroll with only the locks held");
        Puzzle never = grid(size);
        check(!FillRequest.start(never, legacy.engineOptions(never, none), FillRequest.Kind.STAGE1, true).has("warmSolution") && !FillRequest.start(never, legacy.engineOptions(never, none), FillRequest.Kind.NEW_FILL, true).has("warmSolution"), "Without an earlier fill the legacy command has no warmSolution, as in 0.4.1");

        // No origin-based term anywhere: the same fill reached by typing, by keeping and by suggestion alone
        // gives the same request for every search that holds only the locks.
        Puzzle base = grid(size); Puzzle.Entry top = entry(base, true, 0); type(base, top, "HELLO"); base.lock(top);
        String[] fill = fill(base, 3); Puzzle.Entry row = entry(base, true, size * 4);
        Puzzle suggested = base.copy(); suggested.setWitness(fill);
        Puzzle byHand = base.copy(); for (int i : row.cells) byHand.setManualToken(i, fill[i]); byHand.setWitness(fill);
        Puzzle keptOne = base.copy(); keptOne.setWitness(fill); keptOne.keep(entry(keptOne, true, size * 4));
        Puzzle keptAll = base.copy(); keptAll.setWitness(fill); keptAll.keepAll();
        for (Puzzle other : new Puzzle[] { byHand, keptOne, keptAll }) {
            for (FillRequest.Kind kind : new FillRequest.Kind[] { FillRequest.Kind.STAGE2, FillRequest.Kind.NEW_FILL, FillRequest.Kind.ALTERNATIVES })
                check(same(FillRequest.start(other, normal.engineOptions(other, ratings), kind, false), FillRequest.start(suggested, normal.engineOptions(suggested, ratings), kind, false)), kind + " is the same request whether a letter was typed, kept or suggested");
            check(same(FillRequest.deep(other, normal, ratings, true), FillRequest.deep(suggested, normal, ratings, true)), "Deep search is the same request whether a letter was typed, kept or suggested");
            check(same(FillRequest.improve(other, normal, ratings, null), FillRequest.improve(suggested, normal, ratings, null)), "Improve is the same request whether a letter was typed, kept or suggested");
            check(same(FillRequest.start(other, legacyOptionsOf(legacy, other, none), FillRequest.Kind.NEW_FILL, false), FillRequest.start(suggested, legacyOptionsOf(legacy, suggested, none), FillRequest.Kind.NEW_FILL, false)), "Legacy / fast New fill is the same request too");
            check(same(FillRequest.themeLayout(other), FillRequest.themeLayout(suggested)), "The theme workshop's current-grid layout is the same too");
        }
        check(same(FillRequest.start(byHand, normal.engineOptions(byHand, ratings), FillRequest.Kind.STAGE1, true), FillRequest.start(keptOne, normal.engineOptions(keptOne, ratings), FillRequest.Kind.STAGE1, true)), "Typed and kept letters are the same in stage 1");
        check(!same(FillRequest.start(byHand, normal.engineOptions(byHand, ratings), FillRequest.Kind.STAGE1, true), FillRequest.start(suggested, normal.engineOptions(suggested, ratings), FillRequest.Kind.STAGE1, true)), "Only stage 1, the temporary background scope, tells entered letters from suggestions");

        // Engine answers are read tolerantly, and only a checked fill is ever taken.
        JSONObject answer = new JSONObject().put("state", "complete").put("phase", "settled").put("solution", new JSONArray(shown)).put("validation", new JSONObject().put("valid", true));
        check(FillRequest.settled(answer) && Arrays.equals(FillRequest.solution(answer), shown), "A settled answer carries the checked fill");
        check(FillRequest.solution(new JSONObject(answer.toString()).put("validation", new JSONObject().put("valid", false))) == null && FillRequest.solution(new JSONObject().put("solution", new JSONArray(shown))) == null && FillRequest.solution(new JSONObject()) == null, "A fill that did not pass the engine's separate check is never taken");
        check(!FillRequest.settled(new JSONObject(answer.toString()).put("phase", "search")) && !FillRequest.settled(new JSONObject(answer.toString()).put("state", "searching")), "Only a complete settled answer counts as settled");
        JSONObject trouble = new JSONObject().put("diagnostics", new JSONArray()
            .put(new JSONObject().put("type", "exhaustive_contradiction").put("message", "No word fits 12 Across with the locked letters around it.").put("number", 12).put("direction", 0).put("cells", new JSONArray().put(30).put(31).put(32)).put("detail", new JSONObject().put("slot", 7)))
            .put(new JSONObject().put("type", "exhaustive_contradiction").put("area", true).put("cells", new JSONArray().put(32).put(47)).put("message", "No words from the selected word list fit this area."))
            .put(new JSONObject().put("type", "exhaustive_contradiction").put("required", true).put("message", "No fill of this grid holds every required word.")).put("not an object"));
        check(FillRequest.troubleCells(trouble).equals(set(30, 31, 32, 47)) && FillRequest.troubleCells(new JSONObject()).isEmpty(), "The squares of every diagnostic are collected; a diagnostic without squares adds none");
        JSONObject first = trouble.getJSONArray("diagnostics").getJSONObject(0);
        check(FillRequest.message(first, FillRequest.Kind.STAGE2).equals("No word fits 12 Across with the locked letters around it.") && FillRequest.message(first, FillRequest.Kind.STAGE1).equals("No word fits 12 Across with the entered letters around it.") && FillRequest.message(null, FillRequest.Kind.STAGE1).isEmpty(),
            "The engine's short message is shown as it is, except that stage 1 also held entered letters and says so");
        check(FillRequest.improveNote(new JSONObject().put("state", "nothing_to_change")).equals("Every square there is locked, so nothing can change."), "Improve says when every square is locked");
        check(FillRequest.improveNote(new JSONObject().put("state", "no_fill").put("diagnostics", new JSONArray().put(new JSONObject().put("type", "no_checked_fill").put("message", "The fill is not valid.").put("details", new JSONArray().put("ineligible:ZZTOP").put("ineligible:AAAA"))))).equals("AAAA, ZZTOP are not in this puzzle's vocabulary. Lock the answer to keep it, or use New fill."), "Improve names the answers that keep it from starting");
        check(FillRequest.improveNote(new JSONObject().put("state", "no_improvement").put("diagnostics", new JSONArray().put(new JSONObject().put("message", "No better fill was found.")))).equals("No better fill was found.") && FillRequest.improveNote(new JSONObject()).isEmpty(), "Otherwise Improve passes the planner's last message on");
        check(same(FillRequest.alternatives(), new JSONObject().put("op", "alternatives")), "The list of checked fills is asked for with one op");

        // Background fill goes on to stage 2 only without a qualifying fill and with an entered letter that is not locked.
        FillReport met = FillReport.of(new JSONObject().put("qualifies", true)), unmet = FillReport.of(new JSONObject().put("qualifies", false));
        Puzzle onlyLocks = base.copy(); onlyLocks.setWitness(fill);
        check(FillRequest.needsStage2(p, unmet) && !FillRequest.needsStage2(p, met) && !FillRequest.needsStage2(p, null), "Stage 2 follows a fill that misses the requirements when an entered letter is not locked");
        check(!FillRequest.needsStage2(onlyLocks, unmet), "With every entered letter locked there is no second stage: it would be the same search");
        Puzzle noFill = p.copy(); noFill.suggestion = null; Puzzle noFillLocks = onlyLocks.copy(); noFillLocks.suggestion = null;
        check(FillRequest.needsStage2(noFill, null) && !FillRequest.needsStage2(noFillLocks, null), "Stage 2 follows a stage 1 without any fill, again only when an entered letter is not locked");
    }

    private static JSONObject legacyOptionsOf(FillSettings legacy, Puzzle p, WordRatings ratings) throws Exception { return legacy.engineOptions(p, ratings); }

    /** The fill options for every profile and intensity, and for the Deep search. */
    private static void engineOptions(int size) throws Exception {
        WordRatings ratings = new WordRatings(null, null, null);
        for (String profile : new String[] { Puzzle.FAMILIAR, Puzzle.CURATED, Puzzle.CLEAN, Puzzle.BROADER }) {
            for (String intensity : new String[] { FillSettings.QUICK, FillSettings.BALANCED, FillSettings.BEST }) {
                Puzzle p = new Puzzle(size); p.setProfile(profile);
                FillSettings settings = FillSettings.from(prefs("searchIntensity", intensity));
                JSONObject options = settings.engineOptions(p, ratings); String name = profile + " " + intensity;
                check(options.getInt("minScore") == (profile.equals(Puzzle.BROADER) ? 40 : 50) && options.getBoolean("familiarOnly") == (profile.equals(Puzzle.FAMILIAR) || profile.equals(Puzzle.CURATED)), "The vocabulary fields follow the profile: " + name);
                check(profile.equals(Puzzle.CURATED) ? Puzzle.CURATED.equals(options.optString("profile")) : !options.has("profile"), "Only Curated sends the profile field: " + name);
                JSONObject policy = options.getJSONObject("policy");
                check(options.getInt("solver") == 2 && policy.getString("intensity").equals(intensity) && policy.getLong("budgetMs") == (intensity.equals(FillSettings.QUICK) ? 20000 : intensity.equals(FillSettings.BEST) ? 60000 : 30000), "Every request with a policy runs the 1.1 solver with the intensity's allowance: " + name);
                check(policy.getString("pangram").equals("require") && policy.getString("duplication").equals("require"), "The default requirements travel with every profile: " + name);
                check(EngineController.needsQuality(options), "Repeated-word checks and Curated read the word-quality inputs: " + name);
                JSONObject deep = settings.deepOptions(p, ratings);
                check(deep.getInt("solver") == 2 && deep.getJSONObject("policy").getString("intensity").equals("deep") && deep.getJSONObject("policy").getLong("budgetMs") == FillSettings.deepSeconds(size) * 1000L && deep.optString("profile").equals(options.optString("profile")) && deep.getInt("minScore") == options.getInt("minScore"), "Deep search uses the puzzle's vocabulary: " + name);
                // The per-puzzle intensity override wins, and the choice survives the request builder.
                JSONObject start = FillRequest.start(p, options, FillRequest.Kind.STAGE1, true);
                check(start.optString("profile").equals(options.optString("profile")) && start.getInt("minScore") == options.getInt("minScore") && start.getBoolean("familiarOnly") == options.getBoolean("familiarOnly") && start.getInt("solver") == 2, "The profile reaches the request unchanged: " + name);
                // Legacy / fast with this profile: no policy and no solver, and Curated still names its profile.
                JSONObject legacy = FillSettings.from(LEGACY).engineOptions(p, ratings);
                check(!legacy.has("policy") && !legacy.has("solver") && legacy.has("profile") == profile.equals(Puzzle.CURATED) && EngineController.needsQuality(legacy) == profile.equals(Puzzle.CURATED), "Legacy / fast sends no policy for any profile: " + name);
            }
            Puzzle own = new Puzzle(size); own.setProfile(profile); own.intensityMode = "best"; own.pangramMode = "off"; own.duplicationMode = "prefer";
            JSONObject policy = FillSettings.from(prefs("searchIntensity", "quick")).engineOptions(own, ratings).getJSONObject("policy");
            check(policy.getString("intensity").equals("best") && policy.getString("pangram").equals("off") && policy.getString("duplication").equals("prefer"), "This puzzle's own choices win over the settings for all puzzles: " + profile);
        }
        // A request with requirements off and Quick still has a policy, and therefore the 1.1 solver.
        Puzzle p = new Puzzle(size);
        JSONObject quickOff = FillSettings.from(prefs("pangramPolicy", "off", "duplicationPolicy", "off", "searchIntensity", "quick")).engineOptions(p, ratings);
        check(quickOff.has("policy") && quickOff.getInt("solver") == 2 && !EngineController.needsQuality(new JSONObject(quickOff.toString()).put("advanced", false)), "Every request that carries a policy carries solver 2, whatever the policy says");
        check(FillSettings.deepSeconds(15) == 180 && FillSettings.deepSeconds(21) == 300, "Deep search allowance: 3 minutes at 15 x 15 and 5 minutes at 21 x 21");
    }

    /** A checked fill that is offered: its change list, and that it can only be applied to the grid it was found for. */
    private static void proposals(int size) throws Exception {
        Puzzle p = grid(size); Puzzle.Entry locked = entry(p, true, 0), typed = entry(p, true, size * 2), other = entry(p, true, size * 6);
        type(p, locked, "HELLO"); p.lock(locked); type(p, typed, pad("ORDINARY", size)); p.setManualToken(size * 8 + 2, "STAR");
        p.setWitness(fill(p, 1));
        p.setClue(typed, "A clue for the typed answer", p.displayedWord(typed)); p.setClue(other, "A clue for an untouched answer", p.displayedWord(other));
        String[] next = p.shownCells().clone();
        next[typed.cells[0]] = "Z"; next[typed.cells[1]] = "Z"; next[size * 10 + 4] = next[size * 10 + 4].equals("W") ? "V" : "W";
        FillReport report = FillReport.of(new JSONObject().put("qualifies", true).put("pangram", new JSONObject().put("mode", "require").put("missing", new JSONArray())).put("duplication", new JSONObject().put("mode", "require")));
        FillProposal offer = new FillProposal(p, next, report);
        check(offer.replacedCells.equals(set(typed.cells[0], typed.cells[1])) && offer.changedCells.equals(set(typed.cells[0], typed.cells[1], size * 10 + 4)), "A proposal knows the entered letters it would replace and every square it would change");
        check(offer.changes.size() == 5 && offer.enteredAnswers == 3 && offer.cluesToReview == 1, "It lists every answer that would show a different word, and counts those that lose an entered letter and the clues to review");
        FillProposal.Change firstChange = null; for (FillProposal.Change change : offer.changes) if (change.entry.key().equals(typed.key())) firstChange = change;
        check(firstChange != null && firstChange.entered && firstChange.from.equals(p.displayedWord(typed)) && firstChange.to.startsWith("ZZ") && firstChange.line().equals(typed.label() + "  " + firstChange.from + " → " + firstChange.to), "Each change names the answer, the word now and the word offered");
        check(offer.countsLine().equals("5 answers change · 3 with entered letters") && offer.indicator().equals("Fill · changes 3 answers") && offer.indicator(1).equals("Fill · changes 3") && offer.indicator(0).equals("Fill · 3"), "The compact indicator counts the answers with entered letters, in three lengths");
        check(offer.summary().equals("✓ Pangram 26/26 · Repeats 0"), "The summary line reports the requirements");
        String[] suggestionsOnly = p.shownCells().clone(); suggestionsOnly[size * 10 + 4] = next[size * 10 + 4];
        FillProposal gentle = new FillProposal(p, suggestionsOnly, null);
        check(gentle.enteredAnswers == 0 && gentle.replacedCells.isEmpty() && gentle.changes.size() == 2 && gentle.indicator().equals("Fill found") && gentle.countsLine().equals("2 answers change") && gentle.summary().isEmpty(), "A proposal that changes only suggestions says so");
        String[] breaksLock = next.clone(); breaksLock[0] = "J";
        check(refuses(() -> new FillProposal(p, breaksLock, null), IllegalArgumentException.class), "A fill that changes a locked letter is never a proposal");

        // Not stale while nothing changed; applying it is the same as applyFill.
        check(!offer.stale(p) && !offer.stale(p.copy()), "A proposal stays valid while the grid, the locks and the fill on screen are as they were");
        Puzzle applied = p.copy(); EditHistory history = new EditHistory(); history.remember(applied);
        check(offer.apply(applied) == 2 && Arrays.equals(applied.shownCells(), next) && applied.manual[typed.cells[0]] == ' ' && applied.manual[typed.cells[2]] != ' ' && applied.locked(entry(applied, true, 0)), "Applying replaces the entered letters that differ, keeps the others entered and leaves the lock alone");
        check(applied.clueNeedsReview(typed) && !applied.clueNeedsReview(other) && offer.stale(applied), "The clue of a changed answer needs review, and the proposal cannot be applied twice");
        check(Arrays.equals(history.restore(applied, false).cells(), p.cells()), "One Undo restores the letters");

        // Stale after any edit: a letter, a lock, an unlock, a block, another fill on screen, a deleted word.
        Puzzle a = p.copy(); a.setManualToken(size * 12 + 3, "Q");
        Puzzle b = p.copy(); b.lock(entry(b, true, size * 2));
        Puzzle c = p.copy(); c.unlock(entry(c, true, 0));
        Puzzle d = p.copy(); d.setBlock(size * 13 + 7, true);
        Puzzle e = p.copy(); e.setWitness(fill(e, 9));
        Puzzle f = p.copy(); f.deleteWord(entry(f, true, size * 6));
        Puzzle g = p.copy(); g.keep(entry(g, true, size * 6));
        Puzzle h = p.copy(); h.suggestion = null;
        int at = 0;
        for (Puzzle changed : new Puzzle[] { a, b, c, d, e, f, g, h }) {
            String[] cellsBefore = changed.cells(), shownBefore = changed.shownCells(); at++;
            check(offer.stale(changed) && refuses(() -> offer.apply(changed), IllegalStateException.class), "A proposal is stale after edit " + at + " and is refused");
            check(Arrays.equals(changed.cells(), cellsBefore) && Arrays.equals(changed.shownCells(), shownBefore), "A refused proposal changes nothing (edit " + at + ")");
        }
        // A changed clue or title is not an edit of the grid.
        Puzzle clued = p.copy(); clued.setClue(other, "Another clue", clued.displayedWord(other)); clued.title = "Renamed";
        check(!offer.stale(clued), "Writing a clue does not end a proposal");
    }

    /** Theme plans under the lock model: placements are recorded and locked by default; a planning-list word alone locks nothing. */
    private static void themePlans(int size) throws Exception {
        String theme = pad("THEMEONE", size), revealer = pad("REVEALER", size);
        // A plan for a new puzzle: the layout's blocks, the theme letters as entered letters, the checked fill, the placements.
        Puzzle shape = grid(size); Puzzle.Entry r4 = entry(shape, true, size * 4), r10 = entry(shape, true, size * 10);
        type(shape, r4, theme); type(shape, r10, revealer);
        String[] solution = fill(shape, 2);
        JSONObject plan = new JSONObject().put("layoutId", "themed-1").put("width", size).put("height", size).put("manualCells", new JSONArray(shape.cells())).put("solution", new JSONArray(solution))
            .put("placements", new JSONArray().put(placement(theme, r4)).put(placement(revealer, r10)));
        Puzzle fresh = new Puzzle(size); fresh.themeWords.add(new Puzzle.ThemeWord(theme, false)); fresh.themeWords.add(new Puzzle.ThemeWord(revealer, true));
        check(ThemePlans.apply(fresh, plan, false) == 0 && fresh.blocks[5] && Arrays.equals(fresh.shownCells(), solution) && fresh.manualCount() == 2 * size, "A plan for a new puzzle sets the blocks, enters the theme letters and shows the checked fill");
        Puzzle.Entry f4 = entry(fresh, true, size * 4), f10 = entry(fresh, true, size * 10);
        check(fresh.locked(f4) && fresh.locked(f10) && theme.equals(fresh.themePlacements.get(f4.key())) && "theme".equals(RepairPlan.protection(fresh, f4)) && !fresh.entryLocks.containsKey(f4.key()), "Each placed theme answer is recorded and locked by default");
        check(fresh.lockTokens.size() == 2 && fresh.hardCells()[f4.cells[0]].equals(theme.substring(0, 1)) && fresh.hardCells()[size * 6].equals(" "), "Nothing else is locked");

        // A plan for the current grid: found with only the locks held, so it may replace entered letters that are not locked.
        Puzzle current = grid(size); Puzzle.Entry top = entry(current, true, 0), typed = entry(current, true, size * 2);
        type(current, top, "HELLO"); current.lock(top); type(current, typed, pad("ORDINARY", size)); current.setWitness(fill(current, 1));
        current.themeWords.add(new Puzzle.ThemeWord(theme, false));
        String[] held = current.hardCells(); Puzzle.Entry c4 = entry(current, true, size * 4);
        String[] planCells = held.clone(); for (int k = 0; k < c4.cells.length; k++) planCells[c4.cells[k]] = theme.substring(k, k + 1);
        String[] planFill = open(current, 5); for (int k = 0; k < c4.cells.length; k++) planFill[c4.cells[k]] = theme.substring(k, k + 1);
        JSONObject here = new JSONObject().put("layoutId", "current").put("width", size).put("height", size).put("manualCells", new JSONArray(planCells)).put("solution", new JSONArray(planFill)).put("placements", new JSONArray().put(placement(theme, c4)));
        String[] untouched = current.cells();
        Puzzle target = current.copy(); int replaced = ThemePlans.apply(target, here, true);
        check(replaced == target.size - countSame(planFill, current, typed) && replaced > 0 && Arrays.equals(target.shownCells(), planFill), "A plan for the current grid may replace entered letters that are not locked, and says how many");
        check(target.locked(entry(target, true, 0)) && target.fixedToken(0).equals("H") && target.locked(entry(target, true, size * 4)) && theme.equals(target.enteredWord(entry(target, true, size * 4))) && target.themePlacements.size() == 1, "The existing lock is untouched and the placed theme answer is locked by default");
        check(Arrays.equals(current.cells(), untouched) && !current.locked(c4) && current.themePlacements.isEmpty(), "The plan is applied to a copy: the puzzle on screen is unchanged until the copy replaces it");
        // An explicit unlock of the same placement stays in force when the plan is applied again.
        Puzzle unlocked = target.copy(); unlocked.unlock(entry(unlocked, true, size * 4));
        ThemePlans.apply(unlocked, new JSONObject(here.toString()).put("manualCells", new JSONArray(unlocked.hardCells())), true);
        check(!unlocked.locked(entry(unlocked, true, size * 4)) && unlocked.themeUnlocked(entry(unlocked, true, size * 4)), "Applying a plan never undoes an explicit unlock of the same placement");

        // Plans that do not fit are refused with a short reason and change nothing they should not.
        Puzzle moved = current.copy(); moved.setBlock(size * 13 + 7, true);
        check(refusesPlan(moved, here, true, "The grid changed. Search again before using this plan."), "A plan is refused after the blocks changed");
        Puzzle relocked = current.copy(); relocked.unlock(entry(relocked, true, 0)); relocked.setManualToken(0, "J"); relocked.lock(entry(relocked, true, 0));
        check(refusesPlan(relocked, here, true, "The locked letters changed. Search again before using this plan."), "A plan is refused after a locked letter changed");
        check(refusesPlan(new Puzzle(size == 15 ? 21 : 15), plan, false, "Incomplete plan data."), "A plan of another size is refused");
        check(refusesPlan(new Puzzle(size), new JSONObject(plan.toString()).put("manualCells", new JSONArray(shape.cells()).put(3, "a1")), false, "Invalid square in theme plan."), "A plan with an invalid square is refused");
        String[] wrongFill = solution.clone(); wrongFill[r4.cells[0]] = wrongFill[r4.cells[0]].equals("A") ? "B" : "A";
        check(refusesPlan(new Puzzle(size), new JSONObject(plan.toString()).put("solution", new JSONArray(wrongFill)), false, "The fill does not match the required entries."), "A plan whose fill disagrees with its theme letters is refused");
        JSONObject misplaced = new JSONObject(plan.toString()); misplaced.getJSONArray("placements").getJSONObject(0).put("cells", new JSONArray().put(r4.cells[0]).put(r4.cells[1]));
        check(refusesPlan(new Puzzle(size), misplaced, false, "A theme answer is not where the plan placed it."), "A placement that is not a whole answer is refused");
        Puzzle listed = new Puzzle(size); listed.themeWords.add(new Puzzle.ThemeWord("NOTINTHEPLAN", false));
        check(refusesPlan(listed, plan, false, "A required theme answer is missing from the plan."), "A plan that leaves out a planning-list answer is refused");

        // A generated layout opened without a fill: each fully entered run is a placement, locked by default.
        Puzzle generated = grid(size); Puzzle.Entry g4 = entry(generated, true, size * 4), g10 = entry(generated, true, size * 10), g6 = entry(generated, true, size * 6);
        type(generated, g4, theme); type(generated, g10, revealer); generated.setManualToken(g6.cells[0], "A");
        check(ThemePlans.place(generated, new int[][] { g4.cells, g10.cells, g6.cells, null, { 3 }, { g4.cells[0], g4.cells[1] } }) == 2, "Only runs that are whole, fully entered answers become placements");
        check(generated.locked(g4) && generated.locked(g10) && !generated.locked(g6) && generated.themePlacements.size() == 2 && generated.suggestion == null && ThemePlans.place(generated, null) == 0, "They are locked by default, and nothing else is");
    }

    private static JSONObject placement(String answer, Puzzle.Entry e) throws Exception {
        JSONArray cells = new JSONArray(); for (int i : e.cells) cells.put(i);
        return new JSONObject().put("answer", answer).put("number", e.number).put("direction", e.across ? 0 : 1).put("cells", cells);
    }
    private static int countSame(String[] fill, Puzzle p, Puzzle.Entry e) { int n = 0; for (int i : e.cells) if (fill[i].equals(p.fixedToken(i))) n++; return n; }
    private static boolean refusesPlan(Puzzle p, JSONObject plan, boolean current, String reason) {
        try { ThemePlans.apply(p, plan, current); } catch (IllegalArgumentException error) { return reason.equals(error.getMessage()); } catch (Exception error) { return false; }
        return false;
    }

    /**
     * The Locked answers dialog lists answers and words when it opens; a background fill may replace
     * or clear suggested letters before Save (review finding R1). Before RepairPlan.saveLocks the
     * dialog locked whatever the grid showed at Save (a word never listed) or threw
     * IllegalStateException when the suggestion had been cleared.
     */
    private static void lockManager(int size) {
        Puzzle p = grid(size);
        Puzzle.Entry typed = entry(p, true, size * 2), row = entry(p, true, size), down = entry(p, false, size * 4 + 8);
        type(p, typed, pad("TYPED", typed.cells.length));
        p.setWitness(fill(p, 1));
        List<Puzzle.Entry> list = RepairPlan.lockEntries(p);
        String[] words = new String[list.size()]; boolean[] before = new boolean[list.size()];
        int iTyped = -1, iRow = -1, iDown = -1;
        for (int i = 0; i < words.length; i++) {
            words[i] = p.displayedWord(list.get(i)); before[i] = p.locked(list.get(i));
            String key = list.get(i).key();
            if (key.equals(typed.key())) iTyped = i; else if (key.equals(row.key())) iRow = i; else if (key.equals(down.key())) iDown = i;
        }
        check(iTyped >= 0 && iRow >= 0 && iDown >= 0, "The dialog lists complete typed and suggested answers");
        boolean[] after = before.clone(); after[iTyped] = after[iRow] = after[iDown] = true;

        // Nothing changed meanwhile: every chosen answer is locked with the word that was listed.
        Puzzle same = p.copy();
        check(RepairPlan.saveLocks(same, list, words, before, after).isEmpty() && same.locked(typed) && same.locked(row) && same.locked(down)
            && same.displayedWord(row).equals(words[iRow]) && String.join("", same.lockTokens.get(row.key())).equals(words[iRow]), "Save locks the listed words");

        // A background fill replaced the suggestions: the typed answer still shows its word and is locked;
        // the suggested ones show other words and are left alone, never locked with a word that was not listed.
        Puzzle moved = p.copy(); moved.setWitness(fill(moved, 5));
        check(!moved.displayedWord(row).equals(words[iRow]) && !moved.displayedWord(down).equals(words[iDown]), "The fixture changes both suggested answers");
        List<Puzzle.Entry> skipped = RepairPlan.saveLocks(moved, list, words, before, after);
        check(moved.locked(typed) && !moved.locked(row) && !moved.locked(down) && skipped.size() == 2, "Only answers that still show the listed word are locked");
        check(moved.manualCount() == p.manualCount() && moved.lockTokens.size() == 1, "A skipped answer gets no entered letters and no lock");

        // The first answer of a new search did not settle and cleared the suggestion: Save does not throw.
        Puzzle cleared = p.copy(); cleared.suggestion = null;
        check(refuses(() -> cleared.lock(row), IllegalStateException.class), "Locking a cleared suggestion directly throws, which is what Save used to do");
        boolean[] threw = { false };
        try { skipped = RepairPlan.saveLocks(cleared, list, words, before, after); } catch (RuntimeException error) { threw[0] = true; }
        check(!threw[0] && cleared.locked(typed) && !cleared.locked(row) && !cleared.locked(down) && skipped.size() == 2, "Save skips answers that are no longer complete instead of throwing");

        // Unlocking from the dialog works whatever the fill does meanwhile.
        Puzzle locked = same.copy(); boolean[] was = after.clone(), now = after.clone(); now[iTyped] = now[iRow] = false;
        locked.setWitness(fill(locked, 9));
        check(RepairPlan.saveLocks(locked, list, words, was, now).isEmpty() && !locked.locked(typed) && !locked.locked(row) && locked.locked(down), "Unlocking from the dialog releases the chosen answers");
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";
        for (int size : new int[] { 15, 21 }) {
            locks(size); provenance(size); undo(size); themes(size); migration(root, size); persistence(size); applyFill(size); deleteWord(size); profiles(size);
            requests(size); engineOptions(size); proposals(size); themePlans(size); lockManager(size);
        }
        System.out.println("PASS LockModelTest: " + assertions + " assertions, both 15x15 and 21x21.");
    }
}
