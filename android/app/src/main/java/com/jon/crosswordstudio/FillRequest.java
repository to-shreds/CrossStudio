package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;

/**
 * The engine request for every kind of fill search, built from the puzzle's lock model. Pure Java,
 * so the host tests read exactly what the app sends.
 *
 * Only locks are durable hard constraints. Background fill after an edit runs in up to two stages.
 * Stage 1 completes the grid around what is on screen: its cells are the locked letters plus the
 * entered letters, a temporary scope. Stage 2, New fill, Deep search, Improve and the theme
 * workshop's current-grid search hold only the locked letters (and entered rebus squares, which are
 * part of the grid's geometry); every other letter on screen travels as a hint that the search may
 * keep or replace, whether it was typed, chosen, kept or suggested.
 *
 * A request that carries a policy runs the 1.1 solver ("solver": 2, added by FillSettings). The
 * Legacy / fast path has no policy and keeps the exact 0.4.1 command shape (cells, warmSolution,
 * reroll, run by the earlier search); only the content of its cells follows the lock model.
 */
public final class FillRequest {
    private FillRequest() {}

    public enum Kind {
        /** Background fill: locked and entered letters hold; the shown fill is the hint. */
        STAGE1,
        /** Background fill when stage 1 found nothing that meets the requirements: only locks hold. Its result is a proposal, never applied by itself. */
        STAGE2,
        /** New fill: only locks hold and the shown fill is ignored. */
        NEW_FILL,
        /** Deep search: only locks hold, the shown fill is the starting point, intensity deep. */
        DEEP
    }

    /**
     * The start command without op, revision and seed, which the controller adds. Options come from
     * FillSettings.engineOptions, or FillSettings.deepOptions for a Deep search. settle asks the
     * engine to keep the shown fill exactly when it is a complete checked fill for this request.
     */
    public static JSONObject start(Puzzle p, JSONObject options, Kind kind, boolean settle) throws Exception {
        JSONObject command = new JSONObject(options.toString()).put("width", p.size).put("height", p.size);
        boolean stage1 = kind == Kind.STAGE1;
        command.put("cells", new JSONArray(stage1 ? p.cells() : p.hardCells()));
        if (command.has("policy")) {
            if (kind == Kind.NEW_FILL) command.put("reroll", true);
            else {
                command.put("hints", new JSONArray(p.hints()));
                if (settle) command.put("settle", true);
            }
        } else {
            String[] warm = stage1 ? p.warmSolution : shownFill(p);
            if (warm != null) command.put("warmSolution", new JSONArray(warm));
            command.put("reroll", kind == Kind.NEW_FILL);
        }
        return command;
    }

    /**
     * The complete fill the 0.4.1 search takes as its hint when only locks hold: the last checked
     * fill with every entered letter laid over it. Null when the puzzle has never had a fill.
     */
    static String[] shownFill(Puzzle p) {
        if (p.warmSolution == null || p.warmSolution.length != p.manual.length) return null;
        String[] warm = p.warmSolution.clone();
        for (int i = 0; i < warm.length; i++) if (!p.blocks[i] && p.manual[i] != ' ') warm[i] = p.fixedToken(i);
        return warm;
    }

    /**
     * The letters a Words list matches for one answer. entered: every entered letter, which is what
     * the grid shows in dark. Otherwise only what an explicit search would keep: locks and rebus
     * squares, without the answer's own lock, so that the alternatives of a locked answer can be
     * listed. A square that a crossing lock also holds still counts.
     */
    public static String[] candidateCells(Puzzle p, Puzzle.Entry answer, boolean entered) {
        if (entered) return p.cells();
        if (!p.locked(answer)) return p.hardCells();
        Puzzle open = p.copy(); open.unlock(answer);
        return open.hardCells();
    }

    /**
     * Improve fill, or Improve around when a region is given: starts from the fill on screen, holds
     * only the locked letters, and treats the region boundary as a temporary constraint. The caller
     * adds the seed.
     */
    public static JSONObject improve(Puzzle p, FillSettings settings, WordRatings ratings, List<Integer> region) throws Exception {
        FillSettings.Resolved r = settings.resolve(p);
        JSONObject spec = settings.engineOptions(p, ratings);
        JSONObject policy = FillSettings.policy(p, r);
        if (FillSettings.QUICK.equals(r.intensity)) policy.put("intensity", FillSettings.BALANCED);
        spec.put("policy", policy).put("width", p.size).put("height", p.size)
            .put("cells", new JSONArray(p.hardCells())).put("solution", new JSONArray(p.shownCells()));
        if (region != null) spec.put("region", new JSONArray(region));
        return spec;
    }

    /** True when the engine kept the shown fill because the request asked it to settle. */
    public static boolean settled(JSONObject result) { return "settled".equals(result.optString("phase")) && "complete".equals(result.optString("state")); }
}
