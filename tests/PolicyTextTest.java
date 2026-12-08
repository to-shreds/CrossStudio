package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

/** Wording of policy reports: what a fill meets or misses, coverage and proposal summaries. */
public final class PolicyTextTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }

    private static JSONObject report(boolean qualifies, String pangramMode, String missing, String dupMode, int strict) throws Exception {
        JSONArray counts = new JSONArray(); for (int i = 0; i < 26; i++) counts.put(missing.indexOf((char) ('A' + i)) >= 0 ? 0 : 1);
        JSONArray m = new JSONArray(); for (char c : missing.toCharArray()) m.put(String.valueOf(c));
        JSONObject rare = new JSONObject().put("J", missing.contains("J") ? 0 : 1).put("Z", 2);
        JSONArray list = new JSONArray();
        if (strict > 0) list.put(new JSONObject().put("key", "SET").put("kind", "strict").put("answers", new JSONArray()
            .put(new JSONObject().put("word", "LEGOSET").put("authored", true)).put(new JSONObject().put("word", "ARTSET").put("authored", false))));
        return new JSONObject().put("qualifies", qualifies)
            .put("pangram", new JSONObject().put("mode", pangramMode).put("counts", counts).put("missing", m).put("rare", rare))
            .put("duplication", new JSONObject().put("mode", dupMode).put("strictConflicts", strict).put("strict", list));
    }

    public static void main(String[] args) throws Exception {
        check(PolicyText.requirements(null).isEmpty(), "No report, no claim");
        check(PolicyText.requirements(report(true, "require", "", "require", 0)).equals("Meets your requirements: all 26 letters, no clear repeats"), "Qualifying fill");
        check(PolicyText.requirements(report(true, "off", "QZ", "off", 0)).equals("Meets your requirements"), "Requirements off claim nothing more");
        String miss = PolicyText.requirements(report(false, "require", "JQ", "require", 1));
        check(miss.equals("Misses: pangram (no J Q); 1 repeated word (SET: LEGOSET (yours) / ARTSET)"), miss);
        // Prefer never reads as a miss.
        check(PolicyText.misses(report(false, "prefer", "JQ", "require", 1)).size() == 1, "Prefer pangram is not listed as missed");
        String coverage = PolicyText.coverage(report(false, "require", "JQ", "off", 0));
        check(coverage.equals("24 of 26 letters · J0 Z2 · missing J Q"), coverage);
        JSONObject summary = new JSONObject().put("qualifies", false).put("missing", new JSONArray().put("Q")).put("strictConflicts", 2).put("averageValue", 63.4).put("weakAnswers", 1);
        String line = PolicyText.summaryLine(summary, "quality");
        check(line.equals("Misses your requirements · no Q · 2 repeats · average quality 63 · 1 weak answer"), line);
        JSONArray changes = new JSONArray().put(new JSONObject().put("number", 12).put("direction", 1).put("from", "ERA").put("to", "EON"));
        check(PolicyText.changes(changes).get(0).equals("12 Down ERA → EON"), "Change line");
        System.out.println("PASS PolicyTextTest: " + assertions + " assertions");
    }
}
