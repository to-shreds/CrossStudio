package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.TreeSet;

/**
 * Repair protection, lock migration, repair requests, proposal checks, staleness, apply and undo.
 *
 * CrossStudio 1.1 changed what repair protects, on purpose: 1.0 protected every complete typed
 * answer and every theme-list answer through app-wide defaults; 1.1 protects exactly the locked
 * squares (explicit locks and the default locks of placed theme answers). The checks below that
 * used to assert the old defaults now assert the new rule, and every other check is kept.
 */
public final class RepairTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static TreeSet<Integer> set(int... values) { TreeSet<Integer> s = new TreeSet<>(); for (int v : values) s.add(v); return s; }
    private static Puzzle.Entry entry(Puzzle p, boolean across, int cell) { for (Puzzle.Entry e : p.entries()) if (e.across == across && e.contains(cell)) return e; throw new AssertionError("No entry"); }
    private static void type(Puzzle p, Puzzle.Entry e, String word) { for (int k = 0; k < e.cells.length; k++) p.setManualToken(e.cells[k], word.substring(k, k + 1)); }

    private static JSONObject proposal(Puzzle p, int[] changed, String letters, TreeSet<Integer> locked) throws Exception {
        String[] cells = p.cells(); JSONArray solution = new JSONArray();
        for (int i = 0; i < cells.length; i++) solution.put(p.blocks[i] ? "." : " ".equals(cells[i]) ? "E" : cells[i]);
        JSONArray c = new JSONArray(); for (int k = 0; k < changed.length; k++) { solution.put(changed[k], letters.substring(k, k + 1)); c.put(changed[k]); }
        JSONArray lockedCells = new JSONArray(); for (int i : locked) lockedCells.put(i);
        JSONObject change = new JSONObject().put("number", 1).put("direction", 0).put("before", "ABC").put("after", "XYZ");
        return new JSONObject().put("verified", true).put("verification", new JSONObject().put("valid", true)).put("solution", solution)
            .put("changedCells", c).put("changes", new JSONArray().put(change)).put("protectedCells", lockedCells)
            .put("disruption", new JSONObject().put("letters", changed.length).put("answers", 1)).put("validation", new JSONObject().put("averageWordScore", 50));
    }

    /** The project JSON as 1.0 wrote it for a puzzle without 1.1 state: today's fields minus the 1.1 ones. */
    private static JSONObject legacy(Puzzle p) throws Exception {
        JSONObject old = ProjectStore.encode(p);
        for (String key : new String[] { "lockModel", "lockTokens", "themePlacements", "profile" }) old.remove(key);
        return old;
    }

    public static void main(String[] args) throws Exception {
        for (int size : new int[] {15, 21}) {
            Puzzle p = new Puzzle(size);
            RepairPlan.Settings s = new RepairPlan.Settings();
            Puzzle.Entry across = entry(p, true, 0), down = entry(p, false, 0), down2 = entry(p, false, 2);
            type(p, across, "ABCDEFGHIJKLMNOPQRSTU".substring(0, across.cells.length));
            p.setManualToken(down.cells[1], "X"); p.setManualToken(size * 3 + 7, "Q");

            // 1.1: typing an answer no longer protects it (1.0 protected a complete typed answer by
            // default). Repair may change every entered letter that no lock holds.
            check(RepairPlan.protection(p, across) == null && RepairPlan.protectedCells(p).isEmpty(), "A complete typed answer is not protected by itself");
            TreeSet<Integer> everyLetter = new TreeSet<>(); for (int i : across.cells) everyLetter.add(i); everyLetter.add(down.cells[1]); everyLetter.add(size * 3 + 7);
            check(RepairPlan.changeableCells(p).equals(everyLetter), "Without locks repair may change every entered letter");
            // A lock protects, exactly as an explicit 1.0 lock did; partial answers and stray letters are not protected.
            p.lock(across);
            check("locked".equals(RepairPlan.protection(p, across)), "A locked answer is protected");
            check(RepairPlan.protection(p, down) == null, "A partly typed answer is not protected by itself");
            TreeSet<Integer> locked = RepairPlan.protectedCells(p);
            check(locked.contains(0) && locked.contains(2) && locked.size() == across.cells.length, "Only the protected answer's squares are protected");
            check(RepairPlan.changeableCells(p).equals(set(down.cells[1], size * 3 + 7)), "Repair may change only unprotected typed letters");

            // Unlocking 1-Down cannot free square 0: 1-Across still protects the shared crossing.
            p.entryLocks.put(down.key(), false);
            check(RepairPlan.protectedCells(p).contains(0), "A shared crossing stays protected while any answer through it is protected");
            p.entryLocks.remove(down.key());
            // 1.1: only a complete answer can be locked (1.0 let a lock sit on a partly typed answer;
            // such a lock still migrates, see LockModelTest). Once complete, the lock protects it.
            boolean refused = false;
            try { p.lock(down2); } catch (IllegalStateException expected) { refused = true; }
            check(refused && RepairPlan.protection(p, down2) == null, "A partly typed answer cannot be locked");
            type(p, down2, "CDEFGHIJKLMNOPQRSTUVW".substring(0, down2.cells.length));
            p.lock(down2);
            check("locked".equals(RepairPlan.protection(p, down2)) && RepairPlan.protectedCells(p).contains(2) && RepairPlan.protectedCells(p).contains(down2.cells[1]), "A lock protects every letter of its answer");
            p.unlock(across);
            check(RepairPlan.protection(p, across) == null && !RepairPlan.protectedCells(p).contains(0) && RepairPlan.protectedCells(p).contains(2),
                "Unlocking every answer through a square frees it, except where another lock still holds it");
            p.unlock(down2); for (int k = 1; k < down2.cells.length; k++) p.setManualToken(down2.cells[k], " ");
            check(p.entryLocks.isEmpty() && p.lockTokens.isEmpty() && RepairPlan.changeableCells(p).equals(everyLetter), "With every lock released the grid is as it started");

            // Theme answers. 1.1: a word that is only in the planning list protects nothing (1.0
            // protected any typed answer found in the theme list); a deliberate placement is locked
            // by default and reported as a theme lock.
            p.themeWords.add(new Puzzle.ThemeWord(p.displayedWord(across).toLowerCase(), false));
            check(RepairPlan.protection(p, across) == null, "A planning-list theme word alone protects nothing");
            check(p.placeTheme(across, p.displayedWord(across)) && "theme".equals(RepairPlan.protection(p, across)), "A placed theme answer is protected as a theme");
            // The app-wide switches are gone: unlocking the answer is the only way to release it.
            p.unlock(across);
            check(RepairPlan.protection(p, across) == null && RepairPlan.protectedCells(p).isEmpty(), "An unlocked theme answer is not protected");
            p.lock(across);
            check("locked".equals(RepairPlan.protection(p, across)), "Locking it again is an explicit lock");
            p.unlock(across); p.entryLocks.clear(); p.themePlacements.clear();

            // A rebus is never changed by repair, even when unprotected.
            p.setManualToken(size * 5 + 5, "HEART");
            check(!RepairPlan.changeableCells(p).contains(size * 5 + 5), "A fixed rebus stays");
            p.setManualToken(size * 5 + 5, " ");

            // Migration: a 0.4.0 project has no locks. 1.0 protected its typed and theme answers by
            // default; 1.1 infers no lock from typed letters, so only the identifiable theme
            // placement (the theme-list answer entered exactly once) comes in locked.
            Puzzle typedProject = p.copy(); Puzzle.Entry typedRow = entry(typedProject, true, size * 4);
            type(typedProject, typedRow, "MNOPQRSTUVWXYZABCDEFG".substring(0, typedRow.cells.length));
            JSONObject old = legacy(typedProject);
            check(!old.has("entryLocks") && !old.has("lockModel"), "A project with no locks encodes without the field");
            Puzzle migrated = ProjectStore.decode(old);
            TreeSet<Integer> themeSquares = new TreeSet<>(); for (int i : across.cells) themeSquares.add(i);
            check(migrated.entryLocks.isEmpty() && RepairPlan.protectedCells(migrated).equals(themeSquares) && "theme".equals(RepairPlan.protection(migrated, entry(migrated, true, 0))),
                "After upgrade only the identifiable theme answer of a 0.4.0 project is protected");
            TreeSet<Integer> free = set(down.cells[1], size * 3 + 7); for (int i : typedRow.cells) free.add(i);
            check(RepairPlan.protection(migrated, entry(migrated, true, size * 4)) == null && RepairPlan.changeableCells(migrated).equals(free), "Its complete typed answer and its other typed letters may change");
            for (int i : typedRow.cells) migrated.setManualToken(i, " ");
            Puzzle.Entry row = entry(migrated, true, size * 2); type(migrated, row, "ZYXWVUTSRQPONMLKJIHGF".substring(0, row.cells.length));
            migrated.lock(row); migrated.unlock(entry(migrated, true, 0));
            JSONObject saved = ProjectStore.encode(migrated);
            check(saved.getJSONObject("entryLocks").length() == 2 && saved.getJSONObject("lockTokens").length() == 1, "Locks are saved");
            saved.getJSONObject("entryLocks").put("junk", true).put("A:1,2,", "yes");
            Puzzle back = ProjectStore.decode(saved);
            check(back.entryLocks.equals(migrated.entryLocks) && back.lockTokens.keySet().equals(migrated.lockTokens.keySet()) && Arrays.equals(back.lockTokens.get(row.key()), migrated.lockTokens.get(row.key())),
                "Locks round-trip and malformed keys are dropped");
            check(back.copy().entryLocks.equals(back.entryLocks) && back.copy().lockTokens.keySet().equals(back.lockTokens.keySet()), "A copy keeps the locks");
            // 1.1: lock state travels with the letters it protects. 1.0 copied the latest locks onto
            // an Undo snapshot like other authoring choices; now Undo restores the snapshot's own locks,
            // so undoing a lock or an unlock really reverses it.
            Puzzle snapshot = back.copy(); back.unlock(entry(back, true, size * 2));
            snapshot.preserveAuthoringFrom(back);
            check(snapshot.locked(entry(snapshot, true, size * 2)) && !back.locked(entry(back, true, size * 2)), "Grid undo restores the snapshot's own locks");
            Puzzle undone = new Puzzle(size); undone.preserveAuthoringFrom(back);
            check(undone.entryLocks.isEmpty() && undone.lockTokens.isEmpty(), "An older snapshot does not inherit locks set after it");

            // The engine request states the exact grid, protection, scope and budget.
            p.lock(across);
            s.budgetSeconds = 40; s.maxChanges = 1;
            JSONObject request = RepairPlan.request(p, s, new JSONObject().put("minScore", 50).put("banned", new JSONArray()).put("familiarOnly", true), true);
            check(request.getJSONArray("cells").length() == size * size && request.getInt("budgetMs") == 40000 && request.getInt("maxChanges") == 1 && request.getBoolean("skipAsIs"), "Request scope and budget");
            check(request.getJSONArray("protectedCells").length() == RepairPlan.protectedCells(p).size() && request.getJSONArray("protectedCells").length() == across.cells.length, "Request carries the protected squares");
            check(request.getInt("perAttemptMs") == (size > 15 ? 6000 : 2500), "A Sunday grid gets a longer allowance per attempt");
            check(RepairPlan.Settings.budget(99) == 20 && RepairPlan.Settings.changes(7) == 2, "Settings fall back to their defaults");
            s = new RepairPlan.Settings();

            // A proposal is checked on its own before it is offered.
            String[] base = p.cells(); TreeSet<Integer> baseLocked = RepairPlan.protectedCells(p);
            int x = down.cells[1], q = size * 3 + 7;
            RepairPlan.Proposal good = new RepairPlan.Proposal(base, baseLocked, proposal(p, new int[] {x}, "Y", baseLocked));
            check(good.letters == 1 && good.changedCells.equals(set(x)) && good.summary().equals("Change 1 letter in 1 answer"), "A valid proposal is accepted");
            refused = false;
            try { new RepairPlan.Proposal(base, baseLocked, proposal(p, new int[] {0}, "Z", baseLocked)); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "A proposal that changes a protected square is refused");
            refused = false;
            try { JSONObject bad = proposal(p, new int[] {x}, "Y", baseLocked); bad.getJSONArray("solution").put(q, "R"); new RepairPlan.Proposal(base, baseLocked, bad); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "A proposal that changes an unlisted typed letter is refused");
            refused = false;
            try { JSONObject bad = proposal(p, new int[] {x}, "Y", baseLocked); bad.put("verified", false); new RepairPlan.Proposal(base, baseLocked, bad); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "An unverified proposal is refused");

            // Stale proposals: a later edit or protection change refuses the apply.
            check(!good.stale(p), "A proposal for the current grid is current");
            Puzzle edited = p.copy(); edited.setManualToken(size * 4 + 9, "M");
            check(good.stale(edited), "A later edit makes the proposal stale");
            Puzzle relocked = p.copy(); relocked.unlock(entry(relocked, true, 0));
            check(good.stale(relocked), "A protection change makes the proposal stale");

            // Apply changes only the proposal's squares; undo (a saved copy) restores the letters.
            Puzzle before = p.copy();
            good.apply(p);
            check(String.valueOf(p.manual[x]).equals("Y") && p.manual[q] == 'Q' && Arrays.equals(p.warmSolution, good.solution), "Apply changes the proposal's square and offers its fill");
            for (int i = 0; i < p.manual.length; i++) if (i != x) check(p.manual[i] == before.manual[i], "Apply leaves every other square alone");
            check(p.acceptsWitness(good.solution), "The applied fill matches the repaired grid");
            check(p.locked(across) && p.manual[x] != ' ', "The lock holds and the repaired letter stays an entered letter");
            Puzzle restored = before.copy(); restored.preserveAuthoringFrom(p);
            check(Arrays.equals(restored.cells(), base), "Undo restores the letters before the repair");
        }
        System.out.println("RepairTest passed " + assertions + " assertions");
    }
}
