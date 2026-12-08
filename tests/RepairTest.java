package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.TreeSet;

/** Answer protection, lock migration, repair requests, proposal checks, staleness, apply and undo. */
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

    public static void main(String[] args) throws Exception {
        for (int size : new int[] {15, 21}) {
            Puzzle p = new Puzzle(size);
            RepairPlan.Settings s = new RepairPlan.Settings();
            Puzzle.Entry across = entry(p, true, 0), down = entry(p, false, 0), down2 = entry(p, false, 2);
            type(p, across, "ABCDEFGHIJKLMNOPQRSTU".substring(0, across.cells.length));
            p.setManualToken(down.cells[1], "X"); p.setManualToken(size * 3 + 7, "Q");

            // Defaults: a complete typed answer is protected; partial answers and stray letters are not.
            check("typed".equals(RepairPlan.protection(p, across, s)), "A complete typed answer is protected by default");
            check(RepairPlan.protection(p, down, s) == null, "A partly typed answer is not protected by itself");
            TreeSet<Integer> locked = RepairPlan.protectedCells(p, s);
            check(locked.contains(0) && locked.contains(2) && locked.size() == across.cells.length, "Only the protected answer's squares are protected");
            check(RepairPlan.changeableCells(p, s).equals(set(down.cells[1], size * 3 + 7)), "Repair may change only unprotected typed letters");

            // Unlocking 1-Down cannot free square 0: 1-Across still protects the shared crossing.
            p.entryLocks.put(down.key(), false);
            check(RepairPlan.protectedCells(p, s).contains(0), "A shared crossing stays protected while any answer through it is protected");
            p.entryLocks.put(down2.key(), true);
            check("locked".equals(RepairPlan.protection(p, down2, s)) && RepairPlan.protectedCells(p, s).contains(2), "A lock protects a partly typed answer's letters");
            p.entryLocks.put(across.key(), false);
            check(RepairPlan.protection(p, across, s) == null && !RepairPlan.protectedCells(p, s).contains(0) && RepairPlan.protectedCells(p, s).contains(2),
                "Unlocking every answer through a square frees it, except where another lock still holds it");
            p.entryLocks.clear();

            // Theme answers and the app-wide defaults.
            p.themeWords.add(new Puzzle.ThemeWord(p.displayedWord(across).toLowerCase(), false));
            check("theme".equals(RepairPlan.protection(p, across, s)), "A placed theme answer is protected as a theme");
            s.protectThemes = false; check("typed".equals(RepairPlan.protection(p, across, s)), "Without theme protection it is still a typed answer");
            s.protectTyped = false; check(RepairPlan.protection(p, across, s) == null && RepairPlan.protectedCells(p, s).isEmpty(), "Both defaults off protect nothing");
            s.protectTyped = true; s.protectThemes = true;

            // A rebus is never changed by repair, even when unprotected.
            p.setManualToken(size * 5 + 5, "HEART");
            check(!RepairPlan.changeableCells(p, s).contains(size * 5 + 5), "A fixed rebus stays");
            p.setManualToken(size * 5 + 5, " ");

            // Migration: a 0.4.0 project has no locks, and its typed answers come in protected.
            JSONObject old = ProjectStore.encode(p); old.remove("entryLocks");
            check(!old.has("entryLocks"), "A project with no locks encodes without the field");
            Puzzle migrated = ProjectStore.decode(old);
            check(migrated.entryLocks.isEmpty() && RepairPlan.protectedCells(migrated, s).equals(RepairPlan.protectedCells(p, s)), "0.4.0 typed and theme answers are protected after upgrade");
            migrated.entryLocks.put(down.key(), true); migrated.entryLocks.put(across.key(), false);
            JSONObject saved = ProjectStore.encode(migrated);
            check(saved.getJSONObject("entryLocks").length() == 2, "Locks are saved");
            saved.getJSONObject("entryLocks").put("junk", true).put("A:1,2,", "yes");
            Puzzle back = ProjectStore.decode(saved);
            check(back.entryLocks.equals(migrated.entryLocks), "Locks round-trip and malformed keys are dropped");
            check(back.copy().entryLocks.equals(back.entryLocks), "A copy keeps the locks");
            Puzzle undone = new Puzzle(size); undone.preserveAuthoringFrom(back);
            check(undone.entryLocks.equals(back.entryLocks), "Grid undo keeps the locks, like other authoring choices");

            // The engine request states the exact grid, protection, scope and budget.
            s.budgetSeconds = 40; s.maxChanges = 1;
            JSONObject request = RepairPlan.request(p, s, new JSONObject().put("minScore", 50).put("banned", new JSONArray()).put("familiarOnly", true), true);
            check(request.getJSONArray("cells").length() == size * size && request.getInt("budgetMs") == 40000 && request.getInt("maxChanges") == 1 && request.getBoolean("skipAsIs"), "Request scope and budget");
            check(request.getJSONArray("protectedCells").length() == RepairPlan.protectedCells(p, s).size(), "Request carries the protected squares");
            check(request.getInt("perAttemptMs") == (size > 15 ? 6000 : 2500), "A Sunday grid gets a longer allowance per attempt");
            check(RepairPlan.Settings.budget(99) == 20 && RepairPlan.Settings.changes(7) == 2, "Settings fall back to their defaults");
            s = new RepairPlan.Settings();

            // A proposal is checked on its own before it is offered.
            String[] base = p.cells(); TreeSet<Integer> baseLocked = RepairPlan.protectedCells(p, s);
            int x = down.cells[1], q = size * 3 + 7;
            RepairPlan.Proposal good = new RepairPlan.Proposal(base, baseLocked, proposal(p, new int[] {x}, "Y", baseLocked));
            check(good.letters == 1 && good.changedCells.equals(set(x)) && good.summary().equals("Change 1 letter in 1 answer"), "A valid proposal is accepted");
            boolean refused = false;
            try { new RepairPlan.Proposal(base, baseLocked, proposal(p, new int[] {0}, "Z", baseLocked)); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "A proposal that changes a protected square is refused");
            refused = false;
            try { JSONObject bad = proposal(p, new int[] {x}, "Y", baseLocked); bad.getJSONArray("solution").put(q, "R"); new RepairPlan.Proposal(base, baseLocked, bad); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "A proposal that changes an unlisted typed letter is refused");
            refused = false;
            try { JSONObject bad = proposal(p, new int[] {x}, "Y", baseLocked); bad.put("verified", false); new RepairPlan.Proposal(base, baseLocked, bad); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "An unverified proposal is refused");

            // Stale proposals: a later edit or protection change refuses the apply.
            check(!good.stale(p, s), "A proposal for the current grid is current");
            Puzzle edited = p.copy(); edited.setManualToken(size * 4 + 9, "M");
            check(good.stale(edited, s), "A later edit makes the proposal stale");
            Puzzle relocked = p.copy(); relocked.entryLocks.put(down.key(), true);
            check(good.stale(relocked, s), "A protection change makes the proposal stale");

            // Apply changes only the proposal's squares; undo (a saved copy) restores the letters.
            Puzzle before = p.copy();
            good.apply(p);
            check(String.valueOf(p.manual[x]).equals("Y") && p.manual[q] == 'Q' && Arrays.equals(p.warmSolution, good.solution), "Apply changes the proposal's square and offers its fill");
            for (int i = 0; i < p.manual.length; i++) if (i != x) check(p.manual[i] == before.manual[i], "Apply leaves every other square alone");
            check(p.acceptsWitness(good.solution), "The applied fill matches the repaired grid");
            Puzzle restored = before.copy(); restored.preserveAuthoringFrom(p);
            check(Arrays.equals(restored.cells(), base), "Undo restores the letters before the repair");
        }
        System.out.println("RepairTest passed " + assertions + " assertions");
    }
}
