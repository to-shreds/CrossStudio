package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/**
 * Answer protection and repair proposals for the repair workshop. Pure Java, so the host tests
 * exercise the same rules the app uses. A proposal never changes a puzzle until it is applied,
 * and it is applied only to the exact grid and protection it was found for.
 */
public final class RepairPlan {
    private RepairPlan() {}

    /** App-wide repair choices. Typed and theme answers are protected unless a puzzle unlocks one. */
    public static final class Settings {
        public boolean protectTyped = true, protectThemes = true, autoOffer = false;
        public int budgetSeconds = 20, maxChanges = 2;
        public static int budget(int seconds) { return seconds == 10 || seconds == 40 ? seconds : 20; }
        public static int changes(int value) { return value == 1 ? 1 : 2; }
    }

    /**
     * Why an answer is protected, or null when repair may change its typed letters. A lock the
     * constructor set on this answer wins; otherwise complete typed answers and theme answers are
     * protected by the app-wide settings. Puzzles from 0.4.0 carry no locks, so on upgrade every
     * typed and theme answer they hold is protected exactly as these defaults say.
     */
    public static String protection(Puzzle p, Puzzle.Entry e, Settings s) {
        boolean any = false, complete = true;
        for (int i : e.cells) { if (p.manual[i] == ' ') complete = false; else any = true; }
        if (!any) return null;
        Boolean explicit = p.entryLocks.get(e.key());
        if (explicit != null) return explicit ? "locked" : null;
        if (s.protectThemes && complete && theme(p, e)) return "theme";
        if (s.protectTyped && complete) return "typed";
        return null;
    }

    static boolean theme(Puzzle p, Puzzle.Entry e) {
        StringBuilder word = new StringBuilder();
        for (int i : e.cells) word.append(p.fixedToken(i));
        for (Puzzle.ThemeWord t : p.themeWords) if (Puzzle.normalizeWord(t.answer).equals(word.toString())) return true;
        return false;
    }

    /** A typed square is protected while any answer through it is protected, so unlocking one
     * answer never frees a square that its crossing answer still protects. */
    public static TreeSet<Integer> protectedCells(Puzzle p, Settings s) {
        TreeSet<Integer> out = new TreeSet<>();
        for (Puzzle.Entry e : p.entries()) if (protection(p, e, s) != null) for (int i : e.cells) if (p.manual[i] != ' ') out.add(i);
        return out;
    }

    /** Typed single letters that repair may change. A fixed rebus is a deliberate choice and stays. */
    public static TreeSet<Integer> changeableCells(Puzzle p, Settings s) {
        TreeSet<Integer> locked = protectedCells(p, s), out = new TreeSet<>();
        for (int i = 0; i < p.manual.length; i++) if (!p.blocks[i] && p.manual[i] != ' ' && p.rebus[i] == null && !locked.contains(i)) out.add(i);
        return out;
    }

    public static List<Puzzle.Entry> typedEntries(Puzzle p) {
        List<Puzzle.Entry> out = new ArrayList<>();
        for (Puzzle.Entry e : p.entries()) for (int i : e.cells) if (p.manual[i] != ' ') { out.add(e); break; }
        return out;
    }

    /** The engine request: the exact grid, the protected squares and the stated scope and budget. */
    public static JSONObject request(Puzzle p, Settings s, JSONObject options, boolean knownImpossible) throws Exception {
        JSONObject r = new JSONObject(options.toString());
        String[] cells = p.cells();
        JSONArray grid = new JSONArray(); for (String c : cells) grid.put(c);
        JSONArray locked = new JSONArray(); for (int i : protectedCells(p, s)) locked.put(i);
        r.put("width", p.size).put("height", p.size).put("cells", grid).put("protectedCells", locked)
            .put("budgetMs", Settings.budget(s.budgetSeconds) * 1000).put("perAttemptMs", p.size > 15 ? 6000 : 2500)
            .put("maxChanges", Settings.changes(s.maxChanges)).put("maxProposals", 3).put("skipAsIs", knownImpossible);
        if (p.warmSolution != null && p.warmSolution.length == cells.length) { JSONArray warm = new JSONArray(); for (String t : p.warmSolution) warm.put(t); r.put("warmSolution", warm); }
        return r;
    }

    /** One verified repair, bound to the grid and protection it was found for. */
    public static final class Proposal {
        public final String[] baseCells, solution;
        public final TreeSet<Integer> baseProtected = new TreeSet<>(), changedCells = new TreeSet<>();
        public final List<String> changes = new ArrayList<>();
        public final int letters, answers;
        public final double quality;
        /** Whether the proposal's fill meets the personal requirements, in words; empty when they are off. */
        public final String requirements;

        public Proposal(String[] baseCells, TreeSet<Integer> baseProtected, JSONObject json) throws Exception {
            this.baseCells = baseCells.clone(); this.baseProtected.addAll(baseProtected);
            if (!json.optBoolean("verified") || !json.getJSONObject("verification").optBoolean("valid")) throw new IllegalArgumentException("Unverified repair");
            JSONArray s = json.getJSONArray("solution");
            if (s.length() != baseCells.length) throw new IllegalArgumentException("Repair size differs from the grid");
            solution = new String[s.length()]; for (int i = 0; i < solution.length; i++) solution[i] = s.getString(i);
            JSONArray c = json.getJSONArray("changedCells"); for (int i = 0; i < c.length(); i++) changedCells.add(c.getInt(i));
            JSONArray list = json.getJSONArray("changes");
            for (int i = 0; i < list.length(); i++) {
                JSONObject x = list.getJSONObject(i);
                changes.add(x.getInt("number") + (x.getInt("direction") == 0 ? " Across " : " Down ") + x.getString("before") + " → " + x.getString("after"));
            }
            JSONObject d = json.getJSONObject("disruption"); letters = d.getInt("letters"); answers = d.getInt("answers");
            JSONObject v = json.optJSONObject("validation");
            quality = v == null ? 0 : v.optDouble("averageQuality", v.optDouble("averageWordScore", 0));
            requirements = PolicyText.requirements(json.optJSONObject("policy"));
            check();
        }

        /** Independent of the engine: only changed squares differ, every protected square and every
         * other typed letter is kept, blocks stay blocks and every open square holds a letter. */
        void check() {
            for (int i = 0; i < baseCells.length; i++) {
                String was = baseCells[i], now = solution[i];
                if (".".equals(was)) { if (!".".equals(now)) throw new IllegalArgumentException("Repair moved a block"); continue; }
                if (now == null || !now.matches("[A-Z]{1,12}")) throw new IllegalArgumentException("Repair left a square empty");
                boolean typed = !" ".equals(was);
                if (changedCells.contains(i)) {
                    if (!typed || baseProtected.contains(i) || was.length() != 1 || now.length() != 1 || was.equals(now)) throw new IllegalArgumentException("Repair changed a square it may not change");
                } else if (typed && !was.equals(now)) throw new IllegalArgumentException("Repair changed a kept letter");
            }
        }

        /** True when the puzzle or its protection changed after this proposal was found. */
        public boolean stale(Puzzle p, Settings s) {
            return !Arrays.equals(p.cells(), baseCells) || !protectedCells(p, s).equals(baseProtected);
        }

        /** Changes only the proposal's squares and offers its fill as the hint to validate again. */
        public void apply(Puzzle p) {
            for (int i : changedCells) p.setManualToken(i, solution[i]);
            p.warmSolution = solution.clone();
        }

        public String summary() {
            return (letters == 1 ? "Change 1 letter" : "Change " + letters + " letters") + " in " + (answers == 1 ? "1 answer" : answers + " answers");
        }
    }
}
