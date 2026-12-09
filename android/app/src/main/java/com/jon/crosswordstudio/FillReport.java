package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * How one checked fill ranks, read from the engine's report: whether it meets the requirements,
 * the letters it lacks and its clear repeats, for the fill flow (which fill replaces which), the
 * proposals (their one-line summary) and Keep entire fill (what a waiver names). Pure Java, so
 * the host tests read real engine reports.
 *
 * The status row and its drill-downs do not read these numbers: they read the same report through
 * {@link PolicyReport}, as Puzzle Quality does ({@link #policy} is the report itself, see
 * {@link LiveRepeats}), so the grid and the Quality screen show one state for one grid.
 *
 * It follows the family contract of engine/src/policy.js (evaluatePolicy, repeatFamilies): one family
 * per shared word with every answer that carries it. A field that is absent reads as empty or
 * unknown, never as satisfied. Nothing here looks at who entered an answer or whether it is locked.
 */
public final class FillReport {
    /** One answer of a repeat family. */
    public static final class Member {
        public final int number;
        public final boolean across;
        public final String word;
        public final int[] cells;
        Member(int number, boolean across, String word, int[] cells) { this.number = number; this.across = across; this.word = word; this.cells = cells; }
        public String label() { return number + (across ? " Across" : " Down"); }
    }

    /** One repeated word: kind is strict, allowed or advisory; reason is same, forms, shared, possible or similar. */
    public static final class Family {
        public final String key, kind, reason;
        public final List<Member> answers, also;
        Family(String key, String kind, String reason, List<Member> answers, List<Member> also) { this.key = key; this.kind = kind; this.reason = reason; this.answers = answers; this.also = also; }
        /** Every answer the family names, the clear members first. */
        public List<Member> all() { List<Member> out = new ArrayList<>(answers); out.addAll(also); return out; }
    }

    /** The engine's report itself, for {@link PolicyReport#of}. */
    public final JSONObject policy;
    /** True when the fill meets every requirement that is set to Require. */
    public final boolean qualifies;
    /** off, prefer or require, as the request asked. */
    public final String pangramMode, repeatMode;
    /** Letters A to Z present (0 to 26), or -1 when the report has no letter counts. */
    public final int covered;
    /** How often each letter appears, A first; empty when the report has no letter counts. */
    public final int[] counts;
    public final List<String> missing;
    public final List<Family> strict, advisory, allowed;
    /** The engine's ranking terms: fewer missing letters, then fewer clear repeats, then a higher objective. */
    public final int rankMissing, rankStrict;
    public final double objective;

    private FillReport(JSONObject policy) {
        this.policy = policy;
        JSONObject pangram = policy.optJSONObject("pangram"), repeats = policy.optJSONObject("duplication");
        qualifies = policy.optBoolean("qualifies", false);
        pangramMode = pangram == null ? "off" : pangram.optString("mode", "off");
        repeatMode = repeats == null ? "off" : repeats.optString("mode", "off");
        List<String> gone = new ArrayList<>();
        JSONArray list = pangram == null ? null : pangram.optJSONArray("missing");
        for (int i = 0; list != null && i < list.length(); i++) gone.add(list.optString(i));
        missing = Collections.unmodifiableList(gone);
        JSONArray tally = pangram == null ? null : pangram.optJSONArray("counts");
        counts = new int[tally != null && tally.length() == 26 ? 26 : 0];
        int present = 0;
        for (int i = 0; i < counts.length; i++) { counts[i] = tally.optInt(i); if (counts[i] > 0) present++; }
        covered = counts.length == 26 ? present : list != null ? 26 - gone.size() : -1;
        strict = families(repeats, "strict"); advisory = families(repeats, "advisory"); allowed = families(repeats, "allowed");
        rankMissing = policy.optInt("rankMissing", "off".equals(pangramMode) ? 0 : gone.size());
        rankStrict = policy.optInt("rankStrict", "off".equals(repeatMode) ? 0 : strict.size());
        objective = policy.optDouble("objective", 0);
    }

    /** The report of a checked fill, or null when the engine sent none (a search without requirements). */
    public static FillReport of(JSONObject policy) { return policy == null ? null : new FillReport(policy); }

    private static List<Family> families(JSONObject repeats, String kind) {
        List<Family> out = new ArrayList<>();
        JSONArray list = repeats == null ? null : repeats.optJSONArray(kind);
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject f = list.optJSONObject(i); if (f == null) continue;
            List<Member> answers = members(f.optJSONArray("answers"));
            if (answers.isEmpty()) continue;
            out.add(new Family(f.optString("key"), f.optString("kind", kind), f.optString("reason"), answers, members(f.optJSONArray("also"))));
        }
        return Collections.unmodifiableList(out);
    }

    private static List<Member> members(JSONArray list) {
        List<Member> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject a = list.optJSONObject(i); if (a == null || !a.has("number")) continue;
            JSONArray at = a.optJSONArray("cells"); int[] cells = new int[at == null ? 0 : at.length()];
            for (int k = 0; k < cells.length; k++) cells[k] = at.optInt(k, -1);
            out.add(new Member(a.optInt("number"), a.optInt("direction") == 0, a.optString("word"), cells));
        }
        return Collections.unmodifiableList(out);
    }

    public boolean pangramChecked() { return !"off".equals(pangramMode); }
    public boolean repeatsChecked() { return !"off".equals(repeatMode); }
    /** A required pangram that lacks letters. */
    public boolean pangramUnmet() { return "require".equals(pangramMode) && !missing.isEmpty(); }
    /** A required repeat rule with a clear repeat left. */
    public boolean repeatsUnmet() { return "require".equals(repeatMode) && !strict.isEmpty(); }

    /** The missing letters as one string ("JQX"). */
    public String missingLetters() { StringBuilder s = new StringBuilder(); for (String letter : missing) s.append(letter); return s.toString(); }

    /** The requirements this fill misses, in a few words each; empty when it meets them. */
    public List<String> unmet() {
        List<String> out = new ArrayList<>();
        if (pangramUnmet()) out.add("pangram (missing " + missingLetters() + ")");
        if (repeatsUnmet()) out.add(strict.size() + (strict.size() == 1 ? " repeated word" : " repeated words"));
        return out;
    }

    /** The waiver names recorded when a fill that misses these requirements is kept on purpose. */
    public Set<String> waivers() {
        Set<String> out = new TreeSet<>();
        if (pangramUnmet()) out.add("pangram");
        if (repeatsUnmet()) out.add("duplication");
        return out;
    }

    /**
     * True when this report ranks above the other, in the engine's own order (policyBetter):
     * requirements met first, then fewer missing letters, then fewer clear repeats, then the
     * objective. The objective counts automatic answers only, so the two reports must come from
     * requests that held the same letters.
     */
    public boolean beats(FillReport other) {
        if (other == null) return true;
        if (clearlyBeats(other)) return true;
        if (other.clearlyBeats(this)) return false;
        return objective > other.objective + 1e-9;
    }

    /**
     * The same order without the objective: it compares only what does not depend on which letters
     * the request held, so a fill found with only the locks held can be measured against the fill
     * on screen.
     */
    public boolean clearlyBeats(FillReport other) {
        if (other == null) return true;
        if (qualifies != other.qualifies) return qualifies;
        if (rankMissing != other.rankMissing) return rankMissing < other.rankMissing;
        return rankStrict < other.rankStrict;
    }

    /**
     * The letter counts of a fill, for a search that carries no requirements and so no report. The
     * same rule as the engine: each square once, every letter of a rebus square counted.
     */
    public static FillReport letters(String[] cells) {
        int[] tally = new int[26];
        if (cells != null) for (String token : cells) if (token != null) for (int k = 0; k < token.length(); k++) { char c = token.charAt(k); if (c >= 'A' && c <= 'Z') tally[c - 'A']++; }
        try {
            JSONArray counts = new JSONArray(), missing = new JSONArray();
            for (int i = 0; i < 26; i++) { counts.put(tally[i]); if (tally[i] == 0) missing.put(Character.toString((char) ('A' + i))); }
            return new FillReport(new JSONObject().put("qualifies", true).put("pangram", new JSONObject().put("mode", "off").put("counts", counts).put("missing", missing)));
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    /** The Pangram indicator's count: "26/26", "23/26". */
    public String pangramCount() { return covered < 0 ? "?/26" : covered + "/26"; }

    /** The missing letters while they are few enough to read at a glance ("J Q X"), else an empty string. */
    public String missingFew() {
        if (missing.isEmpty() || missing.size() > 5) return "";
        StringBuilder s = new StringBuilder(); for (String letter : missing) s.append(s.length() > 0 ? " " : "").append(letter);
        return s.toString();
    }

    /** Coverage for the Pangram drill-down: the missing letters, then every letter with its count, six to a line. */
    public String coverageText() {
        StringBuilder s = new StringBuilder();
        if (missing.isEmpty()) s.append("All 26 letters");
        else { s.append("Missing:"); for (String letter : missing) s.append(' ').append(letter); }
        if (counts.length == 26) {
            s.append("\n");
            for (int i = 0; i < 26; i++) {
                String item = (char) ('A' + i) + " " + counts[i];
                s.append(i % 6 == 0 ? "\n" : "").append(item); if (i % 6 != 5 && i != 25) for (int pad = item.length(); pad < 7; pad++) s.append(' ');
            }
        }
        return s.toString();
    }

    /** What a screen reader says for the Pangram indicator. */
    public String pangramDescription() {
        if (covered < 0) return "Pangram: not counted";
        if (missing.isEmpty()) return "Pangram: all 26 letters";
        StringBuilder s = new StringBuilder("Pangram: " + covered + " of 26 letters, missing");
        for (String letter : missing) s.append(' ').append(letter);
        return s.toString();
    }

    /** What a screen reader says for the Repeats indicator. */
    public String repeatsDescription() {
        if (!repeatsChecked()) return "Repeats: not checked";
        return "Repeats: " + strict.size() + " clear" + (advisory.isEmpty() ? "" : ", " + advisory.size() + " to review") + (allowed.isEmpty() ? "" : ", " + allowed.size() + " allowed");
    }
}
