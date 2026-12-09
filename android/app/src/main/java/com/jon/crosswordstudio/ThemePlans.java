package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Applying what the theme workshop found. A theme answer or revealer that is placed on purpose is
 * recorded as a placement and locked by default; a word that is only in the planning list locks
 * nothing. A plan for the current grid was found with only the locked letters held, so applying it
 * may replace entered letters that are not locked, exactly as any explicit search may. Pure Java.
 */
public final class ThemePlans {
    private ThemePlans() {}

    /**
     * Applies a checked plan: to a copy of the puzzle it was searched for (current), or to a new
     * empty puzzle of the plan's size. The theme answers become entered letters, the plan's fill is
     * shown, and every placement is recorded and locked. Returns how many entered letters the fill
     * replaced. Throws IllegalArgumentException with a short reason when the plan does not fit.
     */
    public static int apply(Puzzle p, JSONObject plan, boolean current) throws Exception {
        int n = p.size * p.size;
        JSONArray manual = plan.getJSONArray("manualCells"), solution = plan.getJSONArray("solution");
        if (plan.getInt("width") != p.size || manual.length() != n || solution.length() != n) throw new IllegalArgumentException("Incomplete plan data.");
        String[] witness = new String[n], tokens = new String[n], hard = current ? p.hardCells() : null;
        // Everything is checked before anything changes.
        for (int i = 0; i < n; i++) {
            String token = tokens[i] = manual.getString(i); witness[i] = solution.getString(i);
            if (!token.equals(".") && !token.equals(" ") && !token.matches("[A-Z]{1,12}")) throw new IllegalArgumentException("Invalid square in theme plan.");
            if (!current) continue;
            // The plan was found for this layout and these locked letters.
            if (p.blocks[i] != token.equals(".")) throw new IllegalArgumentException("The grid changed. Search again before using this plan.");
            if (!hard[i].equals(".") && !hard[i].equals(" ") && !hard[i].equals(token)) throw new IllegalArgumentException("The locked letters changed. Search again before using this plan.");
        }
        // The plan's own fill holds every letter the plan fixed: blocks, locks and theme letters.
        for (int i = 0; i < n; i++) if (!tokens[i].equals(" ") && !tokens[i].equals(witness[i]) && !(tokens[i].equals(".") && witness[i].equals("#"))) throw new IllegalArgumentException("The fill does not match the required entries.");
        if (!current) for (int i = 0; i < n; i++) p.blocks[i] = tokens[i].equals(".");
        // Everything the plan fixed beyond the locks is a theme letter: it becomes an entered letter.
        for (int i = 0; i < n; i++) if (!p.blocks[i] && !tokens[i].equals(" ") && !tokens[i].equals(p.fixedToken(i))) p.setManualToken(i, tokens[i]);
        if (!p.acceptsFill(witness)) throw new IllegalArgumentException("The fill does not match the required entries.");
        int replaced = p.applyFill(witness);
        JSONArray placements = plan.optJSONArray("placements");
        for (int k = 0; placements != null && k < placements.length(); k++) {
            JSONObject placement = placements.getJSONObject(k); JSONArray at = placement.getJSONArray("cells");
            int[] cells = new int[at.length()]; for (int j = 0; j < cells.length; j++) cells[j] = at.getInt(j);
            Puzzle.Entry e = cells.length == 0 ? null : p.entryAt(cells[0], placement.optInt("direction") == 0);
            if (e == null || !Arrays.equals(e.cells, cells) || !p.placeTheme(e, p.enteredWord(e))) throw new IllegalArgumentException("A theme answer is not where the plan placed it.");
        }
        Set<String> found = new HashSet<>();
        for (Puzzle.Entry e : p.entries()) found.add(p.displayedWord(e));
        for (Puzzle.ThemeWord word : p.themeWords) if (!found.contains(Puzzle.normalizeWord(word.answer))) throw new IllegalArgumentException("A required theme answer is missing from the plan.");
        return replaced;
    }

    /**
     * Records the theme answers of a generated layout opened without a fill: each run of squares
     * that holds a fully entered answer becomes a placement, locked by default.
     */
    public static int place(Puzzle p, int[][] placed) {
        int count = 0;
        if (placed != null) for (int[] cells : placed) {
            if (cells == null || cells.length < 2) continue;
            Puzzle.Entry e = p.entryAt(cells[0], cells[1] - cells[0] == 1);
            if (e != null && Arrays.equals(e.cells, cells) && p.placeTheme(e, p.enteredWord(e))) count++;
        }
        return count;
    }
}
