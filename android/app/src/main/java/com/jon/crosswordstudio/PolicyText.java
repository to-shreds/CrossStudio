package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Plain-language descriptions of the engine's policy reports (pangram coverage, repeated words and
 * the editorial score). Pure Java, so host tests check the same wording the app shows. A report
 * describes one complete fill that the engine has already checked; these strings never claim more
 * than the report says.
 *
 * Repeated words are read through {@link PolicyReport} (CrossStudio 1.1): a count is a number of
 * repeated words (families), never of answer pairs, and no wording infers that a repeat was
 * intended because an answer was typed, kept or locked.
 */
public final class PolicyText {
    private PolicyText() {}

    /** "Meets your requirements" or what the fill misses; empty when the report is absent. */
    public static String requirements(JSONObject report) {
        if (report == null) return "";
        if (report.optBoolean("qualifies", true)) {
            List<String> parts = new ArrayList<>();
            PolicyReport r = PolicyReport.of(report);
            if (r.pangram != null && !FillSettings.OFF.equals(r.pangram.mode) && r.pangram.all()) parts.add("all 26 letters");
            if (r.repeats != null && r.repeats.checked && r.repeats.strict.isEmpty()) {
                // An allowed repeat is reported as allowed, never as "no repeats".
                int allowed = r.repeats.allowed.size();
                parts.add(allowed == 0 ? "no clear repeats" : allowed + (allowed == 1 ? " repeat allowed" : " repeats allowed"));
            }
            return parts.isEmpty() ? "Meets your requirements" : "Meets your requirements: " + String.join(", ", parts);
        }
        return "Misses: " + String.join("; ", misses(report));
    }

    /** What a nonqualifying fill misses, one phrase per requirement. */
    public static List<String> misses(JSONObject report) {
        List<String> out = new ArrayList<>();
        PolicyReport r = PolicyReport.of(report);
        if (r.pangram != null && FillSettings.REQUIRE.equals(r.pangram.mode) && !r.pangram.all()) out.add("pangram (no " + r.pangram.missingText() + ")");
        if (r.repeats != null && FillSettings.REQUIRE.equals(r.repeats.mode) && !r.repeats.strict.isEmpty()) {
            List<PolicyReport.Family> strict = r.repeats.strict;
            StringBuilder s = new StringBuilder();
            s.append(strict.size()).append(strict.size() == 1 ? " repeated word" : " repeated words").append(" (");
            for (int i = 0; i < Math.min(2, strict.size()); i++) {
                if (i > 0) s.append(", ");
                s.append(strict.get(i).key).append(": ").append(family(strict.get(i)));
            }
            if (strict.size() > 2) s.append(", …");
            out.add(s.append(")").toString());
        }
        return out;
    }

    /** Compact alphabet coverage, for example "26 of 26 letters · J1 K2 Q1 V2 X1 Z1". */
    public static String coverage(JSONObject report) {
        JSONObject pangram = report == null ? null : report.optJSONObject("pangram");
        if (pangram == null) return "";
        JSONArray counts = pangram.optJSONArray("counts");
        int present = 0; if (counts != null) for (int i = 0; i < counts.length(); i++) if (counts.optInt(i) > 0) present++;
        StringBuilder s = new StringBuilder().append(present).append(" of 26 letters");
        JSONObject rare = pangram.optJSONObject("rare");
        if (rare != null && rare.length() > 0) {
            s.append(" ·");
            JSONArray names = rare.names(); List<String> letters = new ArrayList<>();
            for (int i = 0; names != null && i < names.length(); i++) letters.add(names.optString(i));
            java.util.Collections.sort(letters);
            for (String l : letters) s.append(' ').append(l).append(rare.optInt(l));
        }
        String m = missing(pangram);
        if (!m.isEmpty()) s.append(" · missing ").append(spaced(m));
        return s.toString();
    }

    /** One line for an alternative fill or an Improve proposal, from the engine's summary. */
    public static String summaryLine(JSONObject summary, String valueKind) {
        if (summary == null) return "";
        List<String> parts = new ArrayList<>();
        parts.add(summary.optBoolean("qualifies") ? "Meets your requirements" : "Misses your requirements");
        JSONArray missing = summary.optJSONArray("missing");
        if (missing != null && missing.length() > 0) {
            StringBuilder m = new StringBuilder(); for (int i = 0; i < missing.length(); i++) m.append(missing.optString(i));
            parts.add("no " + spaced(m.toString()));
        }
        int strict = summary.optInt("strictConflicts");
        if (strict > 0) parts.add(strict + (strict == 1 ? " repeat" : " repeats"));
        if (!summary.isNull("averageValue") && summary.has("averageValue"))
            parts.add(("quality".equals(valueKind) ? "average quality " : "average score ") + Math.round(summary.optDouble("averageValue")));
        int weak = summary.optInt("weakAnswers");
        if (weak > 0) parts.add(weak + (weak == 1 ? " weak answer" : " weak answers"));
        return String.join(" · ", parts);
    }

    /** "12 Across OLDWORD → NEWWORD" lines for the answers a proposal changes. */
    public static List<String> changes(JSONArray changes) {
        List<String> out = new ArrayList<>();
        for (int i = 0; changes != null && i < changes.length(); i++) {
            JSONObject c = changes.optJSONObject(i); if (c == null) continue;
            out.add(c.optInt("number") + (c.optInt("direction") == 0 ? " Across " : " Down ") + c.optString("from") + " → " + c.optString("to"));
        }
        return out;
    }

    static String missing(JSONObject pangram) {
        JSONArray m = pangram.optJSONArray("missing"); StringBuilder s = new StringBuilder();
        for (int i = 0; m != null && i < m.length(); i++) s.append(m.optString(i));
        return s.toString();
    }

    /** Every answer of a repeated word with its place: "1A TEASET / 7A ARTSET". */
    static String family(PolicyReport.Family family) {
        List<String> words = new ArrayList<>();
        for (PolicyReport.Member m : family.members) words.add(m.shortLabel() + " " + m.answer);
        return String.join(" / ", words);
    }

    static String spaced(String letters) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < letters.length(); i++) { if (i > 0) s.append(' '); s.append(letters.charAt(i)); }
        return s.toString().toUpperCase(Locale.ROOT);
    }
}
