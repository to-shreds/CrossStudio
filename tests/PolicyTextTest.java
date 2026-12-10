package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Wording of policy reports: what a fill meets or misses, coverage and proposal summaries.
 *
 * Changed for CrossStudio 1.1, on purpose: the engine now reports repeated words as families (one
 * per repeated word, with every answer that carries it) and no longer infers that a repeat was
 * meant because an answer was typed. The 1.0 expectation "1 repeated word (SET: LEGOSET (yours) /
 * ARTSET)" therefore became "1 repeated word (SET: 1A LEGOSET / 7A ARTSET)": no "(yours)", and
 * each answer with its number and direction. The reports below are written in the engine's 1.1
 * shape (see fixtures/quality-1.1/reviews.json for real ones). Every 1.0 check is kept with an
 * exact expected string, and the family cases are new.
 */
public final class PolicyTextTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static void same(String actual, String expected) { check(expected.equals(actual), "Expected \"" + expected + "\" but was \"" + actual + "\""); }

    /** One answer of a family as the engine writes it. */
    static JSONObject answer(int number, int direction, String word, boolean locked) throws Exception {
        JSONArray cells = new JSONArray(); for (int i = 0; i < word.length(); i++) cells.put(number * 30 + i * (direction == 0 ? 1 : 15));
        return new JSONObject().put("number", number).put("direction", direction).put("word", word).put("locked", locked).put("authored", locked).put("cells", cells);
    }

    /** One family as the engine writes it. */
    static JSONObject family(String kind, String reason, String key, JSONObject... answers) throws Exception {
        JSONArray list = new JSONArray(); for (JSONObject a : answers) list.put(a);
        return new JSONObject().put("key", key).put("keys", new JSONArray().put(key)).put("kind", kind).put("reason", reason).put("answers", list).put("also", new JSONArray());
    }

    static JSONObject report(boolean qualifies, String pangramMode, String missing, String dupMode, JSONObject... families) throws Exception {
        JSONArray counts = new JSONArray(); for (int i = 0; i < 26; i++) counts.put(missing.indexOf((char) ('A' + i)) >= 0 ? 0 : 1);
        JSONArray m = new JSONArray(); for (char c : missing.toCharArray()) m.put(String.valueOf(c));
        JSONObject rare = new JSONObject().put("J", missing.contains("J") ? 0 : 1).put("Z", 2);
        JSONArray strict = new JSONArray(), advisory = new JSONArray(), allowed = new JSONArray();
        for (JSONObject f : families) ("strict".equals(f.getString("kind")) ? strict : "advisory".equals(f.getString("kind")) ? advisory : allowed).put(f);
        return new JSONObject().put("qualifies", qualifies)
            .put("pangram", new JSONObject().put("mode", pangramMode).put("counts", counts).put("missing", m).put("rare", rare))
            .put("duplication", new JSONObject().put("mode", dupMode).put("strictConflicts", strict.length()).put("advisories", advisory.length())
                .put("lockedConflicts", 0).put("lockedRepeats", new JSONArray()).put("strict", strict).put("advisory", advisory).put("allowed", allowed));
    }

    public static void main(String[] args) throws Exception {
        JSONObject set = family("strict", "shared", "SET", answer(1, 0, "LEGOSET", true), answer(7, 0, "ARTSET", false));
        JSONObject stay = family("strict", "shared", "STAY", answer(3, 1, "STAYSAT", false), answer(13, 1, "STAYPUT", false), answer(58, 0, "STAYMAD", false));
        JSONObject jet = family("strict", "forms", "JET", answer(20, 0, "JET", false), answer(41, 1, "JETS", false));

        check(PolicyText.requirements(null).isEmpty(), "No report, no claim");
        same(PolicyText.requirements(report(true, "require", "", "require")), "Meets your requirements: all 26 letters, no clear repeats");
        same(PolicyText.requirements(report(true, "off", "QZ", "off")), "Meets your requirements");

        // 1.0 said "(SET: LEGOSET (yours) / ARTSET)". A locked or typed answer is no longer marked
        // as the constructor's: only an explicit allowance says a repeat is meant.
        String miss = PolicyText.requirements(report(false, "require", "JQ", "require", set));
        same(miss, "Misses: pangram (no J Q); 1 repeated word (SET: 1A LEGOSET / 7A ARTSET)");
        check(!miss.contains("yours"), "No intent is read from a locked answer");

        // A count is a number of repeated words, never of answer pairs: three answers sharing one
        // word are one repeated word (three pairs), and every one of them is named.
        same(PolicyText.requirements(report(false, "off", "", "require", stay)), "Misses: 1 repeated word (STAY: 3D STAYSAT / 13D STAYPUT / 58A STAYMAD)");
        same(PolicyText.requirements(report(false, "off", "", "require", stay, set)), "Misses: 2 repeated words (STAY: 3D STAYSAT / 13D STAYPUT / 58A STAYMAD, SET: 1A LEGOSET / 7A ARTSET)");
        same(PolicyText.requirements(report(false, "off", "", "require", stay, set, jet)),
            "Misses: 3 repeated words (STAY: 3D STAYSAT / 13D STAYPUT / 58A STAYMAD, SET: 1A LEGOSET / 7A ARTSET, …)");

        // Prefer never reads as a miss.
        check(PolicyText.misses(report(false, "prefer", "JQ", "require", set)).size() == 1, "Prefer pangram is not listed as missed");
        check(PolicyText.misses(report(false, "require", "JQ", "prefer", set)).size() == 1, "Prefer repeats are not listed as missed");

        // An allowed repeat is reported as allowed, never as "no repeats"; a possible repeat is not a miss.
        JSONObject allowedSet = family("allowed", "shared", "SET", answer(1, 0, "LEGOSET", false), answer(7, 0, "ARTSET", false));
        JSONObject allowedJet = family("allowed", "forms", "JET", answer(20, 0, "JET", false), answer(41, 1, "JETS", false));
        same(PolicyText.requirements(report(true, "require", "", "require", allowedSet)), "Meets your requirements: all 26 letters, 1 repeat allowed");
        same(PolicyText.requirements(report(true, "off", "Q", "require", allowedSet, allowedJet)), "Meets your requirements: 2 repeats allowed");
        JSONObject possible = family("advisory", "possible", "ONE", answer(28, 0, "ONEAM", false), answer(42, 1, "NOONE", false));
        same(PolicyText.requirements(report(true, "require", "", "require", possible)), "Meets your requirements: all 26 letters, no clear repeats");
        check(PolicyText.misses(report(true, "require", "", "require", possible)).isEmpty(), "A possible repeat is not a miss");

        // The reading never says more than the report: a report that claims to qualify while it
        // lists a clear repeat under a required rule is read as a miss.
        same(PolicyText.requirements(report(true, "require", "", "require", set)), "Misses: 1 repeated word (SET: 1A LEGOSET / 7A ARTSET)");
        same(PolicyText.requirements(new JSONObject().put("qualifies", false)), "Misses your requirements");

        same(PolicyText.coverage(report(false, "require", "JQ", "off")), "24 of 26 letters · J0 Z2 · missing J Q");
        same(PolicyText.coverage(report(true, "require", "", "off")), "26 of 26 letters · J1 Z2");
        check(PolicyText.coverage(null).isEmpty() && PolicyText.coverage(new JSONObject()).isEmpty(), "No pangram section, no coverage line");

        // The engine's short summary counts strict families under "strictConflicts".
        JSONObject summary = new JSONObject().put("qualifies", false).put("missing", new JSONArray().put("Q")).put("strictConflicts", 2).put("averageValue", 63.4).put("weakAnswers", 1);
        same(PolicyText.summaryLine(summary, "quality"), "Misses your requirements · no Q · 2 repeats · average quality 63 · 1 weak answer");
        JSONArray changes = new JSONArray().put(new JSONObject().put("number", 12).put("direction", 1).put("from", "ERA").put("to", "EON"));
        same(PolicyText.changes(changes).get(0), "12 Down ERA → EON");

        // The theme workshop's status line reads the same report through the same reader.
        same(ThemePlannerView.requirementStatus(report(false, "require", "JQ", "require", stay, set)),
            "Provisional: does not yet meet your fill requirements\nMissing letters: JQ\nClear repeated words: 2");
        same(ThemePlannerView.requirementStatus(report(true, "require", "", "require", allowedSet)), "Meets your fill requirements");
        check(ThemePlannerView.requirementStatus(null) == null, "No requirements, no status line");
        System.out.println("PASS PolicyTextTest: " + assertions + " assertions");
    }
}
