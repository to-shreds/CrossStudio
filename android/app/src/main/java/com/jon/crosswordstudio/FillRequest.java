package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The engine request for every kind of fill search, built from the puzzle's lock model. Pure Java,
 * so the host tests read exactly what the app sends.
 *
 * Only locks are durable hard constraints. Background fill after an edit runs in up to two stages.
 * Stage 1 completes the grid around what is on screen: its cells are the locked letters plus the
 * entered letters, a temporary scope. Stage 2, New fill, Deep search, alternatives, Improve and the
 * theme workshop's current-grid search hold only the locked letters (and entered rebus squares,
 * which are part of the grid's geometry); every other letter on screen travels as a hint that the
 * search may keep or replace, whether it was typed, chosen, kept or suggested. Repair sends the
 * entered letters with the locked squares marked as the ones it may not change.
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
        FILL_MISSING,
        /** Background fill when stage 1 found nothing that meets the requirements: only locks hold. Its result is a proposal, never applied by itself. */
        STAGE2,
        /** New fill: only locks hold and the shown fill is ignored. */
        NEW_FILL,
        /** Deep search: only locks hold, the shown fill is the starting point, intensity deep. */
        DEEP,
        /** Alternative fills: only locks hold; the fills the search checks are listed, none is applied by itself. */
        ALTERNATIVES
    }

    /**
     * The start command without op, revision and seed, which the controller adds. Options come from
     * FillSettings.engineOptions, or FillSettings.deepOptions for a Deep search. settle asks the
     * engine to keep the shown fill exactly when it is a complete checked fill for this request.
     */
    public static JSONObject start(Puzzle p, JSONObject options, Kind kind, boolean settle) throws Exception {
        JSONObject command = new JSONObject(options.toString()).put("width", p.size).put("height", p.size);
        boolean stage1 = kind == Kind.STAGE1;
        boolean missing = kind == Kind.FILL_MISSING;
        command.put("cells", new JSONArray(missing ? p.shownCells() : stage1 ? p.cells() : p.hardCells()));
        if (missing) {
            // Temporary gray constraints are not a manual exception to vocabulary admission.
            command.put("enteredCells", new JSONArray(p.cells()));
            if (!command.has("policy") && !p.required.isEmpty()) {
                command.put("solver", 2).put("policy", new JSONObject().put("pangram", "off").put("duplication", "off").put("intensity", "balanced"));
            }
        }
        if (command.has("policy")) {
            if (kind == Kind.NEW_FILL) command.put("reroll", true);
            else {
                command.put("hints", new JSONArray(missing ? p.shownCells() : p.hints()));
                if (settle) command.put("settle", true);
            }
            // The required words: every 1.1 search returns only fills that hold each of them. The
            // list is part of the command, so it is part of the key. Nothing is added without a list.
            RequiredWords.require(command, p);
        } else {
            String[] warm = stage1 ? p.warmSolution : shownFill(p);
            if (!missing && warm != null) command.put("warmSolution", new JSONArray(warm));
            command.put("reroll", kind == Kind.NEW_FILL);
        }
        return command;
    }

    /** The Deep search: this puzzle's vocabulary and requirements, intensity deep, only locks held. */
    public static JSONObject deep(Puzzle p, FillSettings settings, WordRatings ratings, boolean settle) throws Exception {
        return start(p, settings.deepOptions(p, ratings), Kind.DEEP, settle);
    }

    /**
     * What identifies a request apart from the settle flag: the same grid, letters, hints and
     * options give the same key. The app uses it to leave a state alone once it has been searched
     * or chosen.
     */
    public static String key(JSONObject command) throws Exception {
        JSONObject plain = new JSONObject(command.toString()); plain.remove("settle");
        return plain.toString();
    }

    /** The overall time limit the controller applies: the requirements search carries its own allowance. */
    public static long limitMs(JSONObject command) {
        JSONObject policy = command.optJSONObject("policy");
        return policy == null ? 30000 : policy.optLong("budgetMs", 30000) + 3000;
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
        spec.put("policy", policy).put("solver", 2).put("width", p.size).put("height", p.size)
            .put("cells", new JSONArray(RequiredWords.held(p, p.hardCells()))).put("solution", new JSONArray(p.shownCells()));
        if (region != null) spec.put("region", new JSONArray(region));
        return spec;
    }

    /**
     * Repair: the grid with every entered letter, and the locked squares as the ones repair may
     * never change. Every other entered letter is changeable, whoever entered it.
     */
    public static JSONObject repair(Puzzle p, RepairPlan.Settings settings, JSONObject options, boolean knownImpossible) throws Exception {
        JSONObject request = RepairPlan.request(p, settings, options, knownImpossible);
        // An entered required word is not Repair's to change.
        RequiredWords.protect(request, p);
        return request;
    }

    /**
     * The current grid as a layout for the theme workshop: only the locked letters hold, and the
     * fill on screen is the hint. Theme answers are placed around the locks.
     */
    public static JSONObject themeLayout(Puzzle p) throws Exception {
        String[] warm = shownFill(p);
        return new JSONObject().put("id", "current").put("name", p.title).put("width", p.size).put("height", p.size)
            .put("cells", new JSONArray(p.hardCells())).put("warmSolution", warm == null ? JSONObject.NULL : new JSONArray(warm));
    }

    /** A theme workshop request with the puzzle's fill options (vocabulary, exclusions, ratings, requirements) laid over it. */
    public static JSONObject theme(JSONObject request, JSONObject options) throws Exception {
        for (Iterator<String> keys = options.keys(); keys.hasNext();) { String key = keys.next(); request.put(key, options.get(key)); }
        return request;
    }

    /** The question that lists the fills the running search has checked. */
    public static JSONObject alternatives() throws Exception { return new JSONObject().put("op", "alternatives"); }

    /** True when the engine kept the shown fill because the request asked it to settle. */
    public static boolean settled(JSONObject result) { return "settled".equals(result.optString("phase")) && "complete".equals(result.optString("state")); }

    /** The fill in an engine answer, only when it passed the engine's separate check; otherwise null. */
    public static String[] solution(JSONObject answer) {
        JSONArray solution = answer.optJSONArray("solution"); JSONObject checked = answer.optJSONObject("validation");
        if (solution == null || checked == null || !checked.optBoolean("valid")) return null;
        String[] cells = new String[solution.length()];
        for (int i = 0; i < cells.length; i++) { cells[i] = solution.optString(i, null); if (cells[i] == null) return null; }
        return cells;
    }

    /**
     * Background fill goes on to its second stage when the first ended without a fill that meets
     * the requirements (none at all, or one that misses them) and at least one entered letter is
     * not locked. shown is the report of the fill on screen, or null.
     */
    public static boolean needsStage2(Puzzle p, FillReport shown) {
        boolean unmet = p.suggestion == null || shown != null && !shown.qualifies;
        return unmet && !p.replaceableCells().isEmpty();
    }

    /**
     * The engine's short message for a diagnostic. The engine calls every letter of a request
     * locked; in the first background stage the request also holds entered letters that are not
     * locked, so the wording is corrected there.
     */
    public static String message(JSONObject diagnostic, Kind kind) {
        String text = diagnostic == null ? "" : diagnostic.optString("message", "");
        return kind == Kind.FILL_MISSING ? text.replace("locked letters", "retained letters").replace("Locked answers", "Retained answers") : kind == Kind.STAGE1 ? text.replace("locked letters", "entered letters").replace("Locked answers", "Entered answers") : text;
    }

    /**
     * Why Improve found nothing better, in the words of the lock model. The planner's own messages
     * were written when every entered letter was fixed; Improve now holds only the locked letters.
     */
    public static String improveNote(JSONObject result) {
        JSONArray diagnostics = result.optJSONArray("diagnostics");
        JSONObject last = diagnostics == null || diagnostics.length() == 0 ? null : diagnostics.optJSONObject(diagnostics.length() - 1);
        String state = result.optString("state");
        if ("nothing_to_change".equals(state)) return "Every square there is locked, so nothing can change.";
        if ("no_fill".equals(state) && last != null) {
            // The fill on screen holds an answer that is not in the vocabulary and is not locked.
            Set<String> words = new TreeSet<>(); JSONArray details = last.optJSONArray("details");
            for (int i = 0; details != null && i < details.length(); i++) { String d = details.optString(i); if (d.startsWith("ineligible:")) words.add(d.substring(11)); }
            if (!words.isEmpty()) {
                StringBuilder names = new StringBuilder(); for (String word : words) names.append(names.length() > 0 ? ", " : "").append(word);
                return names + (words.size() == 1 ? " is" : " are") + " not in this puzzle's vocabulary. Lock the answer to keep it, or use New fill.";
            }
        }
        return last == null ? "" : last.optString("message");
    }

    /** The squares the diagnostics of an answer point at: an answer without words, an area without a lettering. */
    public static Set<Integer> troubleCells(JSONObject answer) {
        Set<Integer> out = new TreeSet<>();
        JSONArray diagnostics = answer.optJSONArray("diagnostics");
        for (int k = 0; diagnostics != null && k < diagnostics.length(); k++) {
            JSONObject d = diagnostics.optJSONObject(k); JSONArray cells = d == null ? null : d.optJSONArray("cells");
            for (int i = 0; cells != null && i < cells.length(); i++) { int cell = cells.optInt(i, -1); if (cell >= 0) out.add(cell); }
        }
        return out;
    }
}
