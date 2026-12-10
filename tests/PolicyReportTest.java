package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * CheckState and PolicyReport: the one reading of the engine's policy report that the grid's
 * indicators and Puzzle Quality share (CrossStudio 1.1).
 *
 * Two kinds of input. Small hand-written reports in the engine's shape cover every state, count
 * and wording. The stored answers of the real engine (fixtures/quality-1.1/reviews.json, written
 * by `node engine/tools/quality-fixtures.mjs`) check that the Java reading agrees with the
 * engine's own counts at 15 x 15 and 21 x 21.
 *
 * The fixture checks assert shapes, agreement between the two readings, facts that follow from the
 * request itself (a rule that is off, a missing word model, an explicit allowance) and the repeat
 * cases docs/PLAN-1.1.md fixes. They never assert which answers of a catalog fill the classifier
 * ties together, so they hold when the classifier changes and the file is regenerated.
 */
public final class PolicyReportTest {
    private static int assertions;
    static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    static void same(Object actual, Object expected, String what) { check(expected == null ? actual == null : expected.equals(actual), what + ": expected <" + expected + "> but was <" + actual + ">"); }

    private static final Set<String> NONE = Collections.emptySet();
    private static final CheckState PROBLEM = CheckState.PROBLEM, ADVISORY = CheckState.ADVISORY, INCOMPLETE = CheckState.INCOMPLETE, UNCHECKED = CheckState.UNCHECKED,
        WAIVED = CheckState.WAIVED, OFF = CheckState.OFF, PASSED = CheckState.PASSED, NOT_APPLICABLE = CheckState.NOT_APPLICABLE;
    private static final PolicyReport.Kind STRICT = PolicyReport.Kind.STRICT, POSSIBLE = PolicyReport.Kind.ADVISORY, ALLOWED = PolicyReport.Kind.ALLOWED;

    // ---- Builders for reports in the engine's shape, and readers of the stored engine answers.
    // QualityOverviewTest uses them too.

    /** One answer of a family as the engine writes it; cells are made up when none are given. */
    static JSONObject answer(int number, int direction, String word, boolean locked, int... cells) throws Exception {
        JSONArray list = new JSONArray();
        if (cells.length > 0) for (int cell : cells) list.put(cell); else for (int i = 0; i < word.length(); i++) list.put(number + i * (direction == 0 ? 1 : 15));
        return new JSONObject().put("number", number).put("direction", direction).put("word", word).put("locked", locked).put("authored", locked).put("cells", list);
    }

    /** One family as the engine writes it. */
    static JSONObject family(String kind, String reason, String key, JSONObject... answers) throws Exception {
        JSONArray list = new JSONArray(); for (JSONObject a : answers) list.put(a);
        return new JSONObject().put("key", key).put("keys", new JSONArray().put(key)).put("kind", kind).put("reason", reason).put("answers", list).put("also", new JSONArray());
    }

    /** The "duplication" section of a report; the families go to the list their kind names. */
    static JSONObject duplication(String mode, JSONObject... families) throws Exception {
        JSONArray strict = new JSONArray(), advisory = new JSONArray(), allowed = new JSONArray();
        for (JSONObject f : families) ("strict".equals(f.getString("kind")) ? strict : "advisory".equals(f.getString("kind")) ? advisory : allowed).put(f);
        return new JSONObject().put("mode", mode).put("strictConflicts", strict.length()).put("advisories", advisory.length()).put("lockedConflicts", 0)
            .put("lockedRepeats", new JSONArray()).put("strict", strict).put("advisory", advisory).put("allowed", allowed).put("satisfied", strict.length() == 0);
    }

    /** The "pangram" section of a report: every letter once except the missing ones. */
    static JSONObject pangram(String mode, String missing) throws Exception {
        JSONArray counts = new JSONArray(), list = new JSONArray(); JSONObject rare = new JSONObject();
        for (int i = 0; i < 26; i++) counts.put(missing.indexOf((char) ('A' + i)) >= 0 ? 0 : 1);
        for (char c : missing.toCharArray()) list.put(String.valueOf(c));
        for (char c : "JKQVXZ".toCharArray()) rare.put(String.valueOf(c), missing.indexOf(c) >= 0 ? 0 : 1);
        return new JSONObject().put("mode", mode).put("counts", counts).put("missing", list).put("rare", rare).put("rareTarget", 2).put("satisfied", missing.isEmpty());
    }

    /** A policy report; qualifies may be null to leave the field out. */
    static JSONObject policy(Boolean qualifies, JSONObject pangram, JSONObject duplication) throws Exception {
        JSONObject p = new JSONObject();
        if (qualifies != null) p.put("qualifies", qualifies.booleanValue());
        if (pangram != null) p.put("pangram", pangram);
        if (duplication != null) p.put("duplication", duplication);
        return p;
    }

    static JSONArray array(Object... values) { JSONArray a = new JSONArray(); for (Object v : values) a.put(v); return a; }

    static List<String> strings(JSONArray list) {
        List<String> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) out.add(list.getString(i));
        return out;
    }

    /** The stored answers of the real engine. */
    static List<JSONObject> cases(String root) throws Exception {
        JSONObject doc = new JSONObject(new String(Files.readAllBytes(Paths.get(root, "fixtures/quality-1.1/reviews.json")), StandardCharsets.UTF_8));
        List<JSONObject> out = new ArrayList<>(); JSONArray list = doc.getJSONArray("cases");
        for (int i = 0; i < list.length(); i++) out.add(list.getJSONObject(i));
        return out;
    }

    static JSONObject one(List<JSONObject> cases, String id) {
        for (JSONObject c : cases) if (id.equals(c.getString("id"))) return c;
        throw new AssertionError("The fixtures have no case " + id + ". Run node engine/tools/quality-fixtures.mjs");
    }

    /**
     * The puzzle a stored grid describes (width, cells, solution): its blocks; the locked squares
     * as entered letters, with an explicit lock on every answer that lies wholly inside them; the
     * rest of a complete fill as the suggestion on screen; the letters of a partial grid as typed
     * letters, which lock nothing.
     */
    static Puzzle puzzle(JSONObject grid) throws Exception {
        int size = grid.getInt("width");
        Puzzle p = new Puzzle(size);
        JSONArray cells = grid.getJSONArray("cells"), solution = grid.getJSONArray("solution");
        String[] values = new String[size * size]; boolean complete = true;
        for (int i = 0; i < values.length; i++) p.blocks[i] = ".".equals(cells.getString(i));
        for (int i = 0; i < values.length; i++) {
            values[i] = p.blocks[i] ? "." : solution.getString(i);
            if (p.blocks[i]) continue;
            if (!cells.getString(i).trim().isEmpty()) p.setManualToken(i, cells.getString(i));
            if (values[i].trim().isEmpty()) complete = false;
        }
        if (complete) p.setWitness(values);
        else for (int i = 0; i < values.length; i++) if (!p.blocks[i] && !values[i].trim().isEmpty()) p.setManualToken(i, values[i]);
        for (Puzzle.Entry e : p.entries()) if (held(cells, e.cells)) p.lock(e);
        return p;
    }

    /** True when every one of these squares is locked in a request's cells. */
    static boolean held(JSONArray cells, int[] squares) {
        for (int cell : squares) if (cells.getString(cell).trim().isEmpty()) return false;
        return true;
    }

    /** The constructor's rules as a stored request's policy states them. */
    static FillSettings.Resolved rules(JSONObject policy) {
        FillSettings.Resolved r = new FillSettings.Resolved();
        r.advanced = true; r.pangram = policy.getString("pangram"); r.duplication = policy.getString("duplication"); r.intensity = policy.getString("intensity");
        r.rareLetters = policy.getString("rareLetters"); r.rareTarget = policy.getInt("rareTarget"); r.budgetSeconds = policy.getInt("budgetMs") / 1000;
        r.doublePangram = policy.optBoolean("doublePangram", false);
        return r;
    }

    public static void main(String[] args) throws Exception {
        states();
        reading();
        tolerance();
        qualification();
        wording();
        pangramStates();
        repeatStates();
        letterCounts();
        partlyFilled();
        puzzleSide();
        String coverage = engineAnswers(cases(args[0]));
        System.out.println("PASS PolicyReportTest: " + assertions + " assertions; real engine answers read: " + coverage);
    }

    // ---- CheckState: one symbol and one word per state, one green state, a fixed priority.
    private static void states() {
        CheckState[] order = { PROBLEM, ADVISORY, INCOMPLETE, UNCHECKED, WAIVED, OFF, PASSED, NOT_APPLICABLE };
        check(Arrays.equals(CheckState.values(), order), "States are listed by priority, open work first: " + Arrays.toString(CheckState.values()));
        Set<String> symbols = new HashSet<>(), words = new HashSet<>();
        for (CheckState s : CheckState.values()) {
            check(s.symbol.length() == 1 && symbols.add(s.symbol), s + " has a symbol of its own, so no state is told apart by color alone");
            check(!s.word.isEmpty() && words.add(s.word), s + " has a word of its own for screen readers");
            same(s.tone, s == PASSED ? CheckState.Tone.GREEN : s == PROBLEM ? CheckState.Tone.RED : s == ADVISORY ? CheckState.Tone.AMBER : CheckState.Tone.NEUTRAL, "Tone of " + s);
            same(s.open(), s == PROBLEM || s == ADVISORY || s == INCOMPLETE || s == UNCHECKED, s + " open");
        }
        check(CheckState.worst(null, null) == null, "Nothing combined with nothing is nothing");
        for (CheckState a : CheckState.values()) {
            same(CheckState.worst(a, null), a, "A state combined with nothing");
            same(CheckState.worst(null, a), a, "Nothing combined with a state");
            for (CheckState b : CheckState.values()) {
                CheckState w = CheckState.worst(a, b);
                same(w, a.ordinal() <= b.ordinal() ? a : b, "The state that needs attention first of " + a + " and " + b);
                same(CheckState.worst(b, a), w, "Combining does not depend on the order");
                // A group is green only when every part passed or does not apply, and one passed.
                boolean green = (a == PASSED || a == NOT_APPLICABLE) && (b == PASSED || b == NOT_APPLICABLE) && (a == PASSED || b == PASSED);
                same(w.tone == CheckState.Tone.GREEN, green, a + " with " + b + " is green");
            }
        }
        same(CheckState.worst(PASSED, OFF), OFF, "A group holding a rule that is off is not passed");
        same(CheckState.worst(PASSED, UNCHECKED), UNCHECKED, "A group holding a check that did not run is not passed");
        same(CheckState.worst(PASSED, WAIVED), WAIVED, "A group holding a waiver is not passed");
        same(CheckState.worst(PASSED, NOT_APPLICABLE), PASSED, "A check that does not apply does not hide a pass");
    }

    // ---- Reading one report: families, members, counts by kind, locked repeats.
    private static void reading() throws Exception {
        check(PolicyReport.of(null) == null, "No report, no reading");
        PolicyReport empty = PolicyReport.of(new JSONObject());
        check(empty.pangram == null && empty.repeats == null, "A report without sections has none");
        same(PolicyReport.pangramState(empty.pangram, true, false), UNCHECKED, "A missing pangram section is not checked");
        same(PolicyReport.repeatState(empty.repeats, true, false, NONE), UNCHECKED, "A missing repeat section is not checked");

        JSONObject staysat = answer(3, 1, "STAYSAT", false, 2, 17, 32, 47, 62, 77, 92), stayput = answer(13, 1, "STAYPUT", false, 14, 29, 44, 59, 74, 89, 104);
        JSONObject staymad = answer(58, 0, "STAYMAD", false, 180, 181, 182, 183, 184, 185, 186), tripsat = answer(17, 0, "TRIPSAT", false, 30, 31, 32, 33, 34, 35, 36);
        JSONObject legoset = answer(1, 0, "LEGOSET", true, 0, 1, 2, 3, 4, 5, 6), artset = answer(7, 0, "ARTSET", true, 8, 9, 10, 11, 12, 13), reset = answer(9, 1, "RESET", false, 10, 25, 40, 55, 70);
        JSONObject oneam = answer(28, 0, "ONEAM", false, 120, 121, 122, 123, 124), noone = answer(42, 1, "NOONE", false, 124, 139, 154, 169, 184);
        JSONObject stay = family("strict", "shared", "STAY", staysat, stayput, staymad), sat = family("strict", "shared", "SAT", staysat, tripsat);
        JSONObject set = family("strict", "shared", "SET", legoset, artset).put("keys", array("SET", "SETS")).put("also", array(reset));
        JSONObject one = family("advisory", "possible", "ONE", oneam, noone);
        JSONObject under = family("advisory", "similar", "UNDERST", answer(30, 0, "UNDERSTAND", false, 200, 201, 202), answer(44, 1, "UNDERSTUDY", false, 210, 211, 212));
        JSONObject jet = family("allowed", "forms", "JET", answer(20, 0, "JET", false, 60, 61, 63), answer(41, 1, "JETS", false, 150, 165, 195));
        JSONObject dup = duplication("require", stay, sat, set, one, under, jet).put("lockedConflicts", 1)
            .put("lockedRepeats", array(new JSONObject().put("key", "SET").put("answers", array(legoset, artset))));
        PolicyReport r = PolicyReport.of(policy(false, pangram("require", "JQ"), dup));
        PolicyReport.Repeats rep = r.repeats;

        check(!r.qualifies, "The engine's verdict is read");
        same(rep.mode, "require", "Rule"); check(rep.checked && !rep.partial, "A report of a complete grid is checked in full");
        // Families, never pairs: STAY ties three answers (three pairs) and is one repeated word.
        same(rep.count(STRICT), 3, "Clear repeats are counted by repeated word"); same(rep.count(POSSIBLE), 2, "Possible repeats"); same(rep.count(ALLOWED), 1, "Allowed repeats");
        check(rep.families(STRICT) == rep.strict && rep.families(POSSIBLE) == rep.advisory && rep.families(ALLOWED) == rep.allowed, "families(kind) is the list of that kind");
        List<String> keys = new ArrayList<>(); for (PolicyReport.Family f : rep.families()) keys.add(f.key);
        same(keys, Arrays.asList("STAY", "SAT", "SET", "ONE", "UNDERST", "JET"), "Clear repeats first, then possible, then allowed");

        PolicyReport.Family stays = rep.family("STAY");
        same(stays.kind, STRICT, "Kind"); same(stays.reason, "shared", "Reason"); same(stays.members.size(), 3, "Every answer that carries the word is a member");
        same(stays.membersText(), "3D STAYSAT, 13D STAYPUT, 58A STAYMAD", "Members with number, direction and answer");
        PolicyReport.Member first = stays.members.get(0);
        check(first.number == 3 && !first.across && first.answer.equals("STAYSAT") && !first.locked, "A member carries number, direction, answer and lock");
        same(first.label(), "3 Down", "Label"); same(first.shortLabel(), "3D", "Short label"); same(stays.members.get(2).label(), "58 Across", "Across label");
        check(Arrays.equals(first.cells, new int[] { 2, 17, 32, 47, 62, 77, 92 }), "A member carries its squares");
        same(stays.member(13, false).answer, "STAYPUT", "A member is found by number and direction"); check(stays.member(13, true) == null, "13 Across is not a member");
        check(rep.family("SETS") == rep.family("SET") && rep.family("SET") != null, "A family is found by any of its words");
        check(rep.family("NONE") == null, "No family under an unknown word");
        same(rep.family("SET").possible.size(), 1, "Answers that may share the word are kept apart from the members"); same(rep.family("SET").possible.get(0).shortLabel(), "9D", "The possible member");
        same(rep.family("JET").kind, ALLOWED, "An allowed repeat keeps its own kind"); same(rep.family("ONE").kind, POSSIBLE, "A possible repeat keeps its own kind");

        // Locked answers that repeat one another.
        same(rep.lockedConflicts, 1, "Locked repeats as the engine counts them"); same(rep.lockedRepeats.size(), 1, "One group of locked answers");
        PolicyReport.Family group = rep.lockedRepeats.get(0);
        same(group.key, "SET", "The group names the shared word"); same(group.membersText(), "1A LEGOSET, 7A ARTSET", "The group lists the locked answers");
        check(group.lockedConflict && group.members.get(0).locked && group.members.get(1).locked, "Every answer of the group is locked");
        check(rep.family("SET").lockedConflict, "The clear repeat that holds the group cannot be cured by a fill"); check(!stays.lockedConflict && !rep.family("JET").lockedConflict, "Other families can");

        // Looking families up from the grid.
        same(rep.familiesOf(3, false), Arrays.asList(stays, rep.family("SAT")), "An answer may belong to several families");
        same(rep.familiesOf(9, false), Collections.singletonList(rep.family("SET")), "A possible member finds its family");
        check(rep.familiesOf(99, true).isEmpty(), "An answer outside every family finds none");
        same(rep.openAdvisories(NONE).size(), 2, "Possible repeats not dismissed"); same(rep.openAdvisories(null).size(), 2, "No dismissals at all");
        same(rep.openAdvisories(Collections.singleton("near:ONE")), Collections.singletonList(rep.family("UNDERST")), "A dismissed possible repeat is not open");
        same(rep.family("ONE").dismissKey(), "near:ONE", "The 1.0 dismissal key, so saved dismissals still apply");

        // What allowing does.
        same(stays.allowKeys(), Collections.singletonList("STAY"), "Allowing a clear repeat allows its word");
        same(rep.family("SET").allowKeys(), Arrays.asList("SET", "SETS"), "Every word of the family is allowed together");
        same(rep.family("UNDERST").allowKeys(), Collections.singletonList("UNDERST"), "Two nearly identical answers can be allowed");
        check(rep.family("ONE").allowKeys().isEmpty(), "An uncertain split cannot be allowed, only dismissed"); check(rep.family("JET").allowKeys().isEmpty(), "An allowed repeat is not allowed again");
        check(family(rep, family("strict", "shared", "A", staysat, stayput)).allowKeys().isEmpty(), "A word too short to be saved cannot be allowed");
        check(family(rep, family("strict", "shared", "ABCDEFGHIJKLMNOPQRSTUV", staysat, stayput)).allowKeys().isEmpty(), "A word too long to be saved cannot be allowed");
        same(rep.family("JET").allowedBy(Collections.singleton("JET")), Collections.singletonList("JET"), "Allowed by its word");
        same(rep.family("JET").allowedBy(Collections.singleton("JETS")), Collections.singletonList("JETS"), "Allowed by an answer's name");
        same(rep.family("JET").allowedBy(new TreeSet<>(Arrays.asList("JET", "JETS", "OTHER"))), Arrays.asList("JET", "JETS"), "Every allowance that covers the family");
        check(rep.family("JET").allowedBy(Collections.singleton("OTHER")).isEmpty() && rep.family("JET").allowedBy(null).isEmpty(), "No allowance covers it");

        // Highlights for the grid: clear over possible, dismissed and allowed repeats unmarked.
        PolicyReport.Kind[] kinds = rep.cellKinds(225, NONE);
        same(kinds.length, 225, "One value per square");
        for (int cell : new int[] { 2, 17, 92, 14, 104, 180, 186, 30, 36, 0, 6, 8, 13 }) same(kinds[cell], STRICT, "Square " + cell + " of a clear repeat");
        for (int cell : new int[] { 120, 123, 139, 169, 200, 212, 25, 40, 55, 70 }) same(kinds[cell], POSSIBLE, "Square " + cell + " of a possible repeat");
        same(kinds[10], STRICT, "A square of a clear repeat and of a possible member shows the clear repeat");
        same(kinds[184], STRICT, "A square of a clear repeat and of a possible repeat shows the clear repeat");
        for (int cell : new int[] { 60, 61, 63, 150, 165, 195, 7, 224 }) check(kinds[cell] == null, "Square " + cell + " carries no warning: allowed repeats are not warnings");
        PolicyReport.Kind[] dismissed = rep.cellKinds(225, new TreeSet<>(Arrays.asList("near:ONE", "near:UNDERST")));
        check(dismissed[120] == null && dismissed[200] == null && dismissed[184] == STRICT && dismissed[25] == POSSIBLE, "Dismissed possible repeats are not highlighted");
        same(rep.cellKinds(100, NONE).length, 100, "Squares outside the grid are ignored");

        // The pangram section.
        same(r.pangram.mode, "require", "Pangram rule"); same(r.pangram.present, 24, "Letters covered"); same(r.pangram.missing, Arrays.asList("J", "Q"), "Missing letters");
        same(r.pangram.countText(), "24/26", "Count"); same(r.pangram.missingText(), "J Q", "Missing letters as text"); check(!r.pangram.all(), "Not a pangram");
        same(r.pangram.rareText(), "J0 K1 Q0 V1 X1 Z1", "Rare letters in alphabetical order"); same(r.pangram.rareTarget, 2, "Rare target");
        check(!r.pangram.doubleGoal && r.pangram.doubleMissing.isEmpty(), "No double pangram goal");
    }

    /** Reads one more family through the reader, with the given report's rule. */
    private static PolicyReport.Family family(PolicyReport.Repeats like, JSONObject f) throws Exception {
        return PolicyReport.Repeats.of(duplication(like.mode, f)).families().get(0);
    }

    // ---- Reports that are short, old or new in ways the reader must tolerate.
    private static void tolerance() throws Exception {
        JSONObject lone = family("strict", "same", "SOLO", answer(5, 0, "SOLO", false));
        JSONObject twice = family("strict", "same", "OREO", answer(5, 0, "OREO", false), answer(5, 0, "OREO", false), answer(9, 1, "OREO", false));
        JSONObject bare = new JSONObject().put("key", "ERA").put("answers", array(
            new JSONObject().put("number", 2).put("direction", "across").put("word", "ERA").put("authored", true),
            new JSONObject().put("number", 4).put("direction", "down").put("word", "ERAS")));
        JSONObject dup = new JSONObject().put("mode", "require").put("strict", array(lone, twice, "not a family", bare))
            .put("lockedRepeats", array(new JSONObject().put("key", "X").put("answers", array(answer(5, 0, "OREO", true))), "junk"));
        PolicyReport.Repeats rep = PolicyReport.Repeats.of(dup);
        same(rep.strict.size(), 2, "A family of one answer is not a repeat, and junk is skipped");
        same(rep.strict.get(0).members.size(), 2, "An answer listed twice is one member");
        PolicyReport.Family era = rep.strict.get(1);
        same(era.keys, Collections.singletonList("ERA"), "A family without a word list has its own word"); same(era.reason, "", "No reason given");
        check(era.members.get(0).across && !era.members.get(1).across, "Directions written as words are read");
        check(era.members.get(0).locked && !era.members.get(1).locked, "The 1.0 name of the lock flag is still read");
        same(era.members.get(0).cells.length, 0, "An answer without squares has none"); check(era.possible.isEmpty(), "No possible members");
        check(rep.advisory.isEmpty() && rep.allowed.isEmpty(), "Missing lists are empty");
        check(rep.lockedRepeats.isEmpty() && rep.lockedConflicts == 0, "A locked group of one answer is not a group");
        same(PolicyReport.Repeats.of(new JSONObject().put("mode", "require").put("lockedRepeats", array(new JSONObject().put("key", "SET").put("answers",
            array(answer(1, 0, "LEGOSET", true), answer(7, 0, "ARTSET", true)))))).lockedConflicts, 1, "Without the engine's count the groups are counted");

        // A rule this reader does not know reads as off, as the engine reads it, and off is never passed.
        PolicyReport.Repeats strange = PolicyReport.Repeats.of(new JSONObject().put("mode", "strictly"));
        same(strange.mode, "off", "An unknown rule"); check(!strange.checked, "Nothing was checked");
        same(PolicyReport.repeatState(strange, true, false, NONE), OFF, "An unknown rule is off, not passed");
        same(PolicyReport.Repeats.of(new JSONObject()).mode, "off", "No rule at all");

        // Pangram sections: full, short, damaged.
        PolicyReport.Pangram shortForm = PolicyReport.Pangram.of(new JSONObject().put("mode", "prefer").put("missing", array("J", "Q")));
        check(shortForm.present == 24 && shortForm.missing.equals(Arrays.asList("J", "Q")) && shortForm.counts[0] == 1 && shortForm.counts['J' - 'A'] == 0, "Without letter counts the missing letters are read");
        check(shortForm.rare.isEmpty() && shortForm.rareTarget == 2 && shortForm.rareText().isEmpty(), "No rare letters listed");
        PolicyReport.Pangram damaged = PolicyReport.Pangram.of(new JSONObject().put("mode", "require").put("counts", array(3, -2, 1)));
        check(damaged.counts.length == 26 && damaged.counts[0] == 3 && damaged.counts[1] == 0 && damaged.counts[2] == 1 && damaged.present == 2, "Short or negative counts are read as far as they go");
        JSONObject disagree = pangram("require", "").put("missing", array("J"));
        check(PolicyReport.Pangram.of(disagree).all(), "Every number comes from the letter counts, so the count and the missing letters cannot disagree");
        PolicyReport.Pangram twiceGoal = PolicyReport.Pangram.of(pangram("require", "Q").put("doublePangram", true));
        check(twiceGoal.doubleGoal && twiceGoal.doubleMissing.size() == 26, "With the double pangram goal every letter appearing fewer than twice is listed");
        same(PolicyReport.Pangram.of(new JSONObject()).mode, "off", "A pangram section without a rule is off");
    }

    // ---- Whether the fill qualifies: the engine's verdict, never contradicted by what is read.
    private static void qualification() throws Exception {
        JSONObject set = family("strict", "shared", "SET", answer(1, 0, "LEGOSET", false), answer(7, 0, "ARTSET", false));
        check(PolicyReport.of(policy(true, pangram("require", ""), duplication("require"))).qualifies, "Both rules met");
        check(!PolicyReport.of(policy(false, pangram("require", ""), duplication("require"))).qualifies, "The engine's no is final");
        check(!PolicyReport.of(policy(true, pangram("require", "Q"), duplication("require"))).qualifies, "A required pangram that is missing a letter never qualifies");
        check(!PolicyReport.of(policy(true, pangram("require", ""), duplication("require", set))).qualifies, "A required repeat rule with a clear repeat never qualifies");
        check(PolicyReport.of(policy(true, pangram("prefer", "Q"), duplication("prefer", set))).qualifies, "Preferences do not disqualify");
        check(PolicyReport.of(policy(true, pangram("off", "Q"), duplication("off", set))).qualifies, "Rules that are off do not disqualify");
        check(PolicyReport.of(policy(null, pangram("require", ""), duplication("require"))).qualifies, "A short report with nothing unmet qualifies");
        check(!PolicyReport.of(policy(null, pangram("require", "Q"), null)).qualifies, "A short report with a required rule unmet does not");
        JSONObject allowed = family("allowed", "shared", "SET", answer(1, 0, "LEGOSET", false), answer(7, 0, "ARTSET", false));
        check(PolicyReport.of(policy(true, pangram("require", ""), duplication("require", allowed))).qualifies, "An allowed repeat does not disqualify");

        // A quality review: the same reading, and a required check that could not run does not qualify.
        check(PolicyReport.ofReview(null, "require") == null, "No review");
        check(PolicyReport.ofReview(new JSONObject().put("ok", false).put("error", "x"), "require") == null, "A failed review");
        check(PolicyReport.ofReview(new JSONObject().put("ok", true), "require") == null, "A review without a report");
        JSONObject report = policy(true, pangram("require", ""), duplication("require", set));
        PolicyReport full = PolicyReport.ofReview(new JSONObject().put("ok", true).put("model", true).put("policy", report), "require");
        check(full.repeats.checked && full.repeats.strict.size() == 1 && !full.qualifies, "A review with the word data reads like any report");
        JSONObject blind = policy(true, pangram("require", ""), duplication("off"));
        PolicyReport noModel = PolicyReport.ofReview(new JSONObject().put("ok", true).put("model", false).put("policy", blind), "require");
        check(!noModel.repeats.checked && noModel.repeats.mode.equals("require") && !noModel.qualifies, "Without the word data a required repeat rule is not checked and does not qualify");
        same(PolicyReport.repeatState(noModel.repeats, true, false, NONE), UNCHECKED, "Not checked is not passed and not off");
        PolicyReport preferred = PolicyReport.ofReview(new JSONObject().put("ok", true).put("model", false).put("policy", blind), "prefer");
        check(preferred.qualifies && !preferred.repeats.checked && preferred.repeats.mode.equals("prefer"), "A preference that could not be checked does not disqualify, and is still not checked");
        PolicyReport off = PolicyReport.ofReview(new JSONObject().put("ok", true).put("model", false).put("policy", blind), "off");
        same(PolicyReport.repeatState(off.repeats, true, false, NONE), OFF, "With the rule off the missing word data changes nothing");
        same(PolicyReport.Repeats.unchecked("require").summary(UNCHECKED, NONE), "Not checked", "Summary of a check that did not run");
    }

    // ---- Words: reasons, summaries, counts.
    private static void wording() throws Exception {
        JSONObject a = answer(1, 0, "AAA", false), b = answer(2, 0, "AAAS", false);
        PolicyReport.Repeats like = PolicyReport.Repeats.of(duplication("require"));
        same(family(like, family("strict", "same", "X", a, b)).reasonText(), "Same answer", "same");
        same(family(like, family("strict", "forms", "X", a, b)).reasonText(), "Same word, another form", "forms");
        same(family(like, family("strict", "shared", "X", a, b)).reasonText(), "Shared word", "shared");
        same(family(like, family("advisory", "similar", "X", a, b)).reasonText(), "Nearly the same", "similar");
        same(family(like, family("advisory", "possible", "X", a, b)).reasonText(), "Possible repeat", "possible");
        // A reason a newer classifier may add reads by the family's kind, never as the wrong kind.
        same(family(like, family("strict", "stem", "X", a, b)).reasonText(), "Repeated word", "A new reason on a clear repeat");
        same(family(like, family("advisory", "stem", "X", a, b)).reasonText(), "Possible repeat", "A new reason on a possible repeat");
        same(family(like, family("allowed", "", "X", a, b)).reasonText(), "Repeated word", "No reason on an allowed repeat");

        JSONObject s1 = family("strict", "same", "ONE", a, b), s2 = family("strict", "same", "TWO", a, b), p1 = family("advisory", "possible", "MAY", a, b), al = family("allowed", "same", "OK", a, b);
        same(PolicyReport.Repeats.of(duplication("require", s1)).summary(PROBLEM, NONE), "1 repeat", "One clear repeat");
        PolicyReport.Repeats mixed = PolicyReport.Repeats.of(duplication("require", s1, s2, p1, al));
        same(mixed.summary(PROBLEM, NONE), "2 repeats · 1 possible · 1 allowed", "Counts by kind");
        same(mixed.summary(PROBLEM, Collections.singleton("near:MAY")), "2 repeats · 1 allowed", "A dismissed possible repeat is not counted as open");
        same(mixed.summary(WAIVED, NONE), "2 repeats waived · 1 possible · 1 allowed", "A waiver is named");
        same(mixed.summary(OFF, NONE), "Rule off", "Off"); same(mixed.summary(UNCHECKED, NONE), "Not checked", "Unchecked");
        same(PolicyReport.Repeats.of(duplication("require", al)).summary(WAIVED, NONE), "1 allowed", "Only allowed repeats: not \"no repeats\"");
        same(PolicyReport.Repeats.of(duplication("require")).summary(PASSED, NONE), "No repeated words", "None");
        same(PolicyReport.Repeats.of(duplication("off")).summary(PASSED, NONE), "Not checked", "A rule that is off never reads as no repeats");

        PolicyReport.Pangram two = PolicyReport.Pangram.of(pangram("require", "JQ")), all = PolicyReport.Pangram.of(pangram("require", ""));
        same(two.summary(PROBLEM), "Missing J Q", "Problem"); same(two.summary(ADVISORY), "Missing J Q", "Advisory"); same(two.summary(INCOMPLETE), "Missing J Q so far", "Incomplete");
        same(two.summary(WAIVED), "Waived · missing J Q", "Waived"); same(two.summary(OFF), "Rule off", "Off"); same(two.summary(UNCHECKED), "Not checked", "Unchecked");
        same(all.summary(PASSED), "All 26 letters", "Passed"); same(all.countText(), "26/26", "Full count"); same(all.missingText(), "", "Nothing missing");
        // A long list of missing letters is shortened in the one-line summary and kept in full in the details.
        PolicyReport.Pangram eight = PolicyReport.Pangram.of(pangram("prefer", "BCDFGHJK")), nine = PolicyReport.Pangram.of(pangram("prefer", "BCDFGHJKL"));
        same(eight.missingBrief(), "B C D F G H J K", "Eight letters are listed"); same(nine.missingBrief(), "9 letters", "Nine are counted");
        same(nine.missingText(), "B C D F G H J K L", "The full list stays available"); same(nine.summary(INCOMPLETE), "Missing 9 letters so far", "Summary with many letters");
    }

    // ---- The pangram state, for every rule, grid and waiver.
    private static void pangramStates() throws Exception {
        for (boolean complete : new boolean[] { true, false }) for (boolean waived : new boolean[] { true, false }) {
            same(PolicyReport.pangramState(null, complete, waived), UNCHECKED, "No pangram reading is not checked");
            for (String mode : new String[] { "off", "prefer", "require" }) for (String missing : new String[] { "", "JQ" }) {
                CheckState s = PolicyReport.pangramState(PolicyReport.Pangram.of(pangram(mode, missing)), complete, waived);
                CheckState expected = mode.equals("off") ? OFF : missing.isEmpty() ? PASSED : !complete ? INCOMPLETE : waived ? WAIVED : mode.equals("require") ? PROBLEM : ADVISORY;
                same(s, expected, "Pangram " + mode + (missing.isEmpty() ? ", all letters" : ", missing letters") + (complete ? ", complete" : ", open squares") + (waived ? ", waived" : ""));
                same(s == PASSED, !mode.equals("off") && missing.isEmpty(), "Green only when the rule is on and every letter appears");
            }
        }
    }

    // ---- The repeat state, for every rule, kind of family, grid, waiver and dismissal.
    private static void repeatStates() throws Exception {
        JSONObject a = answer(1, 0, "AAA", false), b = answer(2, 0, "AAAS", false);
        JSONObject strict = family("strict", "same", "ONE", a, b), possible = family("advisory", "possible", "MAY", a, b), allowed = family("allowed", "same", "OK", a, b);
        Set<String> dismissal = Collections.singleton("near:MAY");
        for (boolean complete : new boolean[] { true, false }) for (boolean waived : new boolean[] { true, false }) {
            same(PolicyReport.repeatState(null, complete, waived, NONE), UNCHECKED, "No repeat reading is not checked");
            same(PolicyReport.repeatState(PolicyReport.Repeats.unchecked("require"), complete, waived, NONE), UNCHECKED, "A required check that could not run");
            same(PolicyReport.repeatState(PolicyReport.Repeats.unchecked("prefer"), complete, waived, NONE), UNCHECKED, "A preferred check that could not run");
            same(PolicyReport.repeatState(PolicyReport.Repeats.unchecked("off"), complete, waived, NONE), OFF, "A rule that is off");
            for (String mode : new String[] { "off", "prefer", "require" }) for (int mask = 0; mask < 16; mask++) {
                boolean hasStrict = (mask & 1) != 0, hasPossible = (mask & 2) != 0, hasAllowed = (mask & 4) != 0, isDismissed = (mask & 8) != 0;
                List<JSONObject> list = new ArrayList<>();
                if (hasStrict) list.add(strict); if (hasPossible) list.add(possible); if (hasAllowed) list.add(allowed);
                PolicyReport.Repeats rep = PolicyReport.Repeats.of(duplication(mode, list.toArray(new JSONObject[0])));
                CheckState s = PolicyReport.repeatState(rep, complete, waived, isDismissed ? dismissal : NONE);
                boolean open = hasPossible && !isDismissed, require = mode.equals("require");
                // The same rule written as a priority list.
                CheckState expected = mode.equals("off") ? OFF
                    : hasStrict && !waived && require ? PROBLEM
                    : hasStrict && !waived || open ? ADVISORY
                    : !complete ? INCOMPLETE
                    : hasStrict || hasAllowed ? WAIVED
                    : PASSED;
                String what = "Repeats " + mode + (hasStrict ? ", clear repeat" : "") + (hasPossible ? ", possible repeat" : "") + (hasAllowed ? ", allowed repeat" : "")
                    + (isDismissed ? ", dismissed" : "") + (complete ? ", complete" : ", open squares") + (waived ? ", waived" : "");
                same(s, expected, what);
                same(s == PASSED, !mode.equals("off") && !hasStrict && !open && !hasAllowed && complete, what + ": green only when checked in full and nothing is repeated, allowed or waived");
            }
        }
        same(PolicyReport.repeatState(PolicyReport.Repeats.of(duplication("require", strict)), true, false, NONE), PROBLEM, "Required: a clear repeat is a problem");
        same(PolicyReport.repeatState(PolicyReport.Repeats.of(duplication("prefer", strict)), true, false, NONE), ADVISORY, "Preferred: a clear repeat is an advisory");
        same(PolicyReport.repeatState(PolicyReport.Repeats.of(duplication("require", allowed)), true, false, NONE), WAIVED, "An allowed repeat is allowed, not passed");
        same(PolicyReport.repeatState(PolicyReport.Repeats.of(duplication("require", strict)), true, true, NONE), WAIVED, "A waived repeat is waived, not passed");
        same(PolicyReport.repeatState(PolicyReport.Repeats.of(duplication("require", possible)), true, false, dismissal), PASSED, "A dismissed possible repeat no longer shows");
    }

    // ---- Counting letters locally, the way the engine counts them.
    private static void letterCounts() {
        String[] tokens = { "A", "B", ".", " ", "STAR", null, "a", "Z", "Z", "" };
        PolicyReport.Pangram pg = PolicyReport.Pangram.count(tokens, "require", null, 2, false);
        check(pg.counts[0] == 2 && pg.counts[1] == 1 && pg.counts['S' - 'A'] == 1 && pg.counts['T' - 'A'] == 1 && pg.counts['R' - 'A'] == 1 && pg.counts[25] == 2, "A rebus square counts every letter it holds, once");
        same(pg.present, 6, "Blocks, open squares and anything that is not a capital letter are not counted"); same(pg.missing.size(), 20, "Missing letters");
        same(pg.rareText(), "J0 K0 Q0 V0 X0 Z2", "The default rare letters"); same(pg.mode, "require", "Rule");
        same(pg.missingBrief(), "20 letters", "Many missing letters are counted in the summary");
        PolicyReport.Pangram custom = PolicyReport.Pangram.count(tokens, "bogus", "qz", 9, true);
        same(custom.mode, "off", "An unknown rule is off"); same(custom.rareText(), "Q0 Z2", "Custom rare letters"); same(custom.rareTarget, 3, "The target is held to 1 to 3");
        same(PolicyReport.Pangram.count(tokens, "off", "Q", 0, false).rareTarget, 1, "The target is at least 1");
        check(custom.doubleGoal && custom.doubleMissing.size() == 24 && !custom.doubleMissing.contains("A") && !custom.doubleMissing.contains("Z"), "The double pangram goal lists letters seen fewer than twice");
        PolicyReport.Pangram nothing = PolicyReport.Pangram.count(null, "require", null, 2, false);
        check(nothing.present == 0 && nothing.missing.size() == 26 && !nothing.all(), "An empty grid has no letters");
        same(PolicyReport.pangramState(nothing, false, false), INCOMPLETE, "An empty grid is incomplete, not a problem");
        String[] every = new String[26]; for (int i = 0; i < 26; i++) every[i] = String.valueOf((char) ('A' + i));
        check(PolicyReport.Pangram.count(every, "require", null, 2, false).all(), "All 26 letters");
    }

    // ---- A partly filled grid: the engine's wordFamilies answer read against the grid's answers.
    private static void partlyFilled() throws Exception {
        List<PolicyReport.Slot> slots = Arrays.asList(
            new PolicyReport.Slot(1, true, new int[] { 0, 1, 2, 3, 4, 5, 6 }, "LEGOSET", true), new PolicyReport.Slot(2, true, new int[] { 15, 16, 17, 18, 19, 20 }, "ARTSET", true),
            new PolicyReport.Slot(3, false, new int[] { 30, 45, 60 }, "SET", false), new PolicyReport.Slot(4, true, new int[] { 40, 41, 42, 43, 44 }, "ASSET", false),
            new PolicyReport.Slot(5, true, new int[] { 50, 51, 52 }, null, false));
        JSONObject set = new JSONObject().put("key", "SET").put("keys", array("SET")).put("kind", "strict").put("reason", "shared")
            .put("answers", array("LEGOSET", "ARTSET", "SET")).put("indexes", array(0, 1, 2)).put("also", array("ASSET")).put("alsoIndexes", array(3));
        JSONObject tea = new JSONObject().put("key", "LEG").put("keys", array("LEG")).put("kind", "strict").put("reason", "shared").put("answers", array("LEGOSET", "ARTSET")).put("indexes", array(0, 1));
        JSONObject may = new JSONObject().put("key", "ASS").put("keys", array("ASS")).put("kind", "advisory").put("reason", "possible").put("answers", array("SET", "ASSET")).put("indexes", array(2, 3));
        JSONObject odd = new JSONObject().put("key", "ODD").put("kind", "curious").put("answers", array("SET", "ASSET")).put("indexes", array(2, 3));
        JSONObject thin = new JSONObject().put("key", "THIN").put("kind", "strict").put("answers", array("SET")).put("indexes", array(2));
        JSONObject outside = new JSONObject().put("key", "OUT").put("kind", "strict").put("answers", array("SET", "GONE")).put("indexes", array(2, 99));
        JSONObject result = new JSONObject().put("ok", true).put("keys", new JSONArray()).put("families", array(set, tea, may, odd, thin, outside, "junk"));

        PolicyReport.Repeats rep = PolicyReport.Repeats.ofFamilies(result, slots, "require", NONE);
        check(rep.checked && rep.partial && rep.mode.equals("require"), "A partly filled grid is checked in part");
        same(rep.count(STRICT), 2, "Clear repeats; unknown kinds, single answers and answers outside the grid are skipped"); same(rep.count(POSSIBLE), 1, "Possible repeats"); same(rep.count(ALLOWED), 0, "Allowed repeats");
        PolicyReport.Family f = rep.family("SET");
        same(f.membersText(), "1A LEGOSET, 2A ARTSET, 3D SET", "Members take number and direction from the grid's answers");
        check(Arrays.equals(f.members.get(2).cells, new int[] { 30, 45, 60 }) && f.members.get(0).locked && !f.members.get(2).locked, "Members take squares and locks from the grid's answers");
        same(f.possible.get(0).shortLabel(), "4A", "Possible members too"); same(f.reason, "shared", "Reason");
        // Two locked answers that repeat: no fill cures it. The same two answers under two words are one group.
        check(f.lockedConflict && rep.family("LEG").lockedConflict, "Both clear repeats hold the two locked answers");
        same(rep.lockedRepeats.size(), 1, "The same locked answers are one group"); same(rep.lockedConflicts, 1, "Counted once");
        same(rep.lockedRepeats.get(0).membersText(), "1A LEGOSET, 2A ARTSET", "The group lists only the locked answers");
        // The engine's rule: a locked answer allowed by name no longer counts against the others.
        PolicyReport.Repeats named = PolicyReport.Repeats.ofFamilies(result, slots, "require", Collections.singleton("ARTSET"));
        check(!named.family("SET").lockedConflict && named.lockedRepeats.isEmpty() && named.lockedConflicts == 0, "One locked answer left is no locked repeat");
        // Only a clear repeat can be a locked conflict.
        JSONObject allowedSet = new JSONObject(set.toString()).put("kind", "allowed");
        PolicyReport.Repeats allowed = PolicyReport.Repeats.ofFamilies(new JSONObject().put("ok", true).put("families", array(allowedSet)), slots, "require", Collections.singleton("SET"));
        check(allowed.count(ALLOWED) == 1 && !allowed.allowed.get(0).lockedConflict && allowed.lockedRepeats.isEmpty(), "An allowed repeat of locked answers is not a conflict");

        // States of a partial reading: never passed, whatever was found.
        same(PolicyReport.repeatState(rep, false, false, NONE), PROBLEM, "A clear repeat in a partly filled grid shows at once under Require");
        same(PolicyReport.repeatState(PolicyReport.Repeats.ofFamilies(result, slots, "prefer", NONE), false, false, NONE), ADVISORY, "And as an advisory under Prefer");
        PolicyReport.Repeats none = PolicyReport.Repeats.ofFamilies(new JSONObject().put("ok", true).put("families", new JSONArray()), slots, "require", NONE);
        same(PolicyReport.repeatState(none, false, false, NONE), INCOMPLETE, "Nothing found so far is incomplete");
        same(PolicyReport.repeatState(none, true, false, NONE), INCOMPLETE, "A partial comparison never passes, even when told the grid is complete");
        same(none.summary(INCOMPLETE, NONE), "None so far", "Summary of a clean partial comparison");
        same(PolicyReport.repeatState(allowed, false, false, NONE), INCOMPLETE, "Allowed repeats in a partly filled grid: still incomplete");
        // Off, failed and missing answers.
        PolicyReport.Repeats off = PolicyReport.Repeats.ofFamilies(result, slots, "off", NONE);
        check(!off.checked && off.families().isEmpty(), "With the rule off nothing is read"); same(PolicyReport.repeatState(off, false, false, NONE), OFF, "Off");
        for (JSONObject bad : new JSONObject[] { null, new JSONObject().put("ok", false).put("error", "x"), new JSONObject().put("ok", true) }) {
            PolicyReport.Repeats failed = PolicyReport.Repeats.ofFamilies(bad, slots, "require", NONE);
            check(!failed.checked && failed.families().isEmpty(), "An answer that failed or is missing is not checked");
            same(PolicyReport.repeatState(failed, false, false, NONE), UNCHECKED, "Not checked, never passed");
        }
    }

    // ---- What the reader takes from the puzzle: explicit locks, answer positions, waivers.
    private static void puzzleSide() throws Exception {
        Puzzle p = new Puzzle(15);
        p.blocks[3] = true;
        List<Puzzle.Entry> entries = p.entries();
        Puzzle.Entry first = entries.get(0);
        check(first.number == 1 && first.across && first.cells.length == 3, "1 Across has three squares");
        p.setManualToken(0, "C"); p.setManualToken(1, "A"); p.setManualToken(2, "T");
        String[] cells = PolicyReport.lockCells(p);
        same(cells.length, 225, "One value per square"); same(cells[3], ".", "A block");
        check(cells[0].equals(" ") && cells[1].equals(" ") && cells[2].equals(" "), "A typed letter is not locked");
        // The 1.1 lock model: a lock is made with Puzzle.lock and holds the letters shown then.
        p.lock(first); p.unlock(first);
        check(PolicyReport.lockCells(p)[0].equals(" "), "An answer that was unlocked again is not locked");
        p.lock(first);
        cells = PolicyReport.lockCells(p);
        check(cells[0].equals("C") && cells[1].equals("A") && cells[2].equals("T") && cells[4].equals(" ") && cells[15].equals(" "), "Only a lock holds letters, and only its own squares");
        p.unlock(first); p.setManualToken(1, "STAR"); p.lock(first);
        same(PolicyReport.lockCells(p)[1], "STAR", "A locked rebus square holds every letter");

        List<PolicyReport.Slot> slots = PolicyReport.slots(p, null);
        same(slots.size(), entries.size(), "One position per answer, in grid order");
        for (int i = 0; i < slots.size(); i++) check(slots.get(i).number == entries.get(i).number && slots.get(i).across == entries.get(i).across && Arrays.equals(slots.get(i).cells, entries.get(i).cells), "Position " + i + " is the grid's answer");
        check(slots.get(0).locked && "CSTART".equals(slots.get(0).answer), "A complete locked answer, rebus letters included");
        check(slots.get(1).answer == null && !slots.get(1).locked, "An incomplete answer has no word to compare and is not locked");
        // A 1.0 project can hold a lock on a partly typed answer; the migration keeps it for the squares that have letters.
        p.unlock(first); p.setManualToken(2, null); p.entryLocks.put(first.key(), Boolean.TRUE); p.migrateLocks();
        check(PolicyReport.lockCells(p)[0].equals("C") && PolicyReport.lockCells(p)[2].equals(" ") && !PolicyReport.slots(p, null).get(0).locked && PolicyReport.slots(p, null).get(0).answer == null, "A lock on a partly typed answer holds only the squares that have letters");
        p.unlock(first); p.setManualToken(2, "T"); p.setManualToken(1, "A");
        check(PolicyReport.lockCells(p)[0].equals(" ") && !PolicyReport.slots(p, null).get(0).locked, "Without the lock the answer is not locked");
        String[] given = PolicyReport.lockCells(p); given[0] = "C"; given[1] = "A"; given[2] = "T";
        check(PolicyReport.slots(p, given).get(0).locked, "The squares the host says are locked decide");
        check(!PolicyReport.slots(p, new String[] { "C", "A", "T" }).get(0).locked, "An array of the wrong size is not used");

        p.allowedRepeats.add("SET"); p.allowedRepeats.add("JETS");
        JSONObject command = PolicyReport.familiesCommand(PolicyReport.slots(p, null), p.allowedRepeats);
        same(command.getString("op"), "wordFamilies", "The command"); same(command.getJSONArray("words").length(), entries.size(), "One word per answer position");
        same(command.getJSONArray("words").getString(0), "CAT", "A complete answer is sent"); check(command.getJSONArray("words").isNull(1), "An incomplete answer is sent as null");
        same(strings(command.getJSONArray("allowedRepeats")), Arrays.asList("JETS", "SET"), "The puzzle's allowances go with it");
        same(PolicyReport.familiesCommand(PolicyReport.slots(p, null), null).getJSONArray("allowedRepeats").length(), 0, "No allowances");

        // A waiver covers the kept fill only: every white square holds an entered letter.
        Puzzle kept = new Puzzle(15);
        check(!PolicyReport.waiverCovers(kept, "pangram"), "No waiver was given");
        kept.waivers.add("pangram");
        check(!PolicyReport.waiverCovers(kept, "pangram"), "A waiver does not cover an empty grid");
        String[] fill = new String[225];
        for (int i = 0; i < 225; i++) { fill[i] = "A"; kept.setManualToken(i, "A"); }
        check(PolicyReport.waiverCovers(kept, "pangram") && !PolicyReport.waiverCovers(kept, "duplication"), "A waiver covers the kept fill, for its own rule only");
        kept.setManualToken(7, null); kept.setWitness(fill);
        check(kept.complete() && !PolicyReport.waiverCovers(kept, "pangram"), "Once a search has put another letter on screen the rule is open again");
    }

    // ---- The stored answers of the real engine.
    private static String engineAnswers(List<JSONObject> cases) throws Exception {
        int reviews = 0, lists = 0, daily = 0, sunday = 0, partialDaily = 0, partialSunday = 0;
        int[] seen = new int[4];
        for (JSONObject c : cases) {
            JSONObject request = c.getJSONObject("request"), result = c.getJSONObject("result"); String id = c.getString("id");
            check(result.getBoolean("ok"), id + " is an engine answer, not an error");
            if ("qualityReview".equals(request.getString("op"))) {
                reviews++; if (request.getInt("width") == 15) daily++; if (request.getInt("width") == 21) sunday++;
                review(id, request, result, seen);
            } else {
                lists++; if (c.has("grid")) { if (c.getJSONObject("grid").getInt("width") == 15) partialDaily++; else partialSunday++; }
                wordList(id, c, request, result, seen);
            }
        }
        check(reviews >= 20 && lists >= 6, "The fixtures hold the reviews and word lists the suites read: " + reviews + " and " + lists);
        check(daily >= 10 && sunday >= 3 && partialDaily >= 2 && partialSunday >= 1, "Both grid sizes are covered, complete and partly filled");
        plan(cases);
        return reviews + " reviews, " + lists + " word lists; families read: " + seen[0] + " clear, " + seen[1] + " possible, " + seen[2] + " allowed, " + seen[3] + " locked groups";
    }

    private static void review(String id, JSONObject request, JSONObject result, int[] seen) throws Exception {
        JSONObject asked = request.getJSONObject("policy"), policy = result.getJSONObject("policy"), dup = policy.getJSONObject("duplication"), pg = policy.getJSONObject("pangram");
        JSONArray cells = request.getJSONArray("cells"), answers = result.getJSONArray("answers");
        boolean model = result.optBoolean("model", true);
        String rule = asked.getString("duplication"), pangramRule = asked.getString("pangram");
        PolicyReport r = PolicyReport.ofReview(result, rule);
        check(r != null && r.pangram != null && r.repeats != null, id + " is read");

        // Alphabet coverage: the engine's numbers, and the same numbers counted locally from the fill.
        for (int i = 0; i < 26; i++) same(r.pangram.counts[i], pg.getJSONArray("counts").getInt(i), id + ": count of " + (char) ('A' + i));
        same(r.pangram.missing, strings(pg.getJSONArray("missing")), id + ": the missing letters are the engine's");
        same(r.pangram.present, 26 - pg.getJSONArray("missing").length(), id + ": letters covered");
        same(r.pangram.mode, pangramRule, id + ": pangram rule");
        JSONObject rare = pg.getJSONObject("rare");
        same(r.pangram.rare.size(), rare.length(), id + ": rare letters");
        for (String letter : r.pangram.rare.keySet()) same(r.pangram.rare.get(letter), rare.getInt(letter), id + ": rare letter " + letter);
        if (pg.has("doubleMissing")) same(r.pangram.doubleMissing, strings(pg.getJSONArray("doubleMissing")), id + ": double pangram letters");
        List<String> tokens = strings(request.getJSONArray("solution"));
        PolicyReport.Pangram local = PolicyReport.Pangram.count(tokens.toArray(new String[0]), pangramRule, asked.optString("rareLetters", null), asked.optInt("rareTarget", 2), asked.optBoolean("doublePangram", false));
        check(Arrays.equals(local.counts, r.pangram.counts), id + ": letters counted locally equal the engine's count");
        check(local.missing.equals(r.pangram.missing) && local.rare.equals(r.pangram.rare) && local.rareTarget == r.pangram.rareTarget && local.mode.equals(r.pangram.mode), id + ": the local reading equals the engine's");
        check(local.doubleGoal == r.pangram.doubleGoal && local.doubleMissing.equals(r.pangram.doubleMissing), id + ": the double pangram goal reads the same locally");
        CheckState ps = PolicyReport.pangramState(r.pangram, true, false);
        same(ps, pangramRule.equals("off") ? OFF : r.pangram.missing.isEmpty() ? PASSED : pangramRule.equals("require") ? PROBLEM : ADVISORY, id + ": pangram state");
        same(PolicyReport.pangramState(r.pangram, true, true), ps == PROBLEM || ps == ADVISORY ? WAIVED : ps, id + ": pangram state under a waiver");

        // Answer positions: the Java numbering is the engine's, on both sizes.
        int width = request.getInt("width");
        if (width == request.getInt("height") && (width == 15 || width == 21)) {
            Puzzle p = puzzle(request);
            check(p.complete(), id + ": the stored fill is complete");
            List<PolicyReport.Slot> slots = PolicyReport.slots(p, strings(cells).toArray(new String[0]));
            same(slots.size(), answers.length(), id + ": answer positions");
            boolean wholeAnswers = true; Set<Integer> covered = new HashSet<>();
            for (int i = 0; i < slots.size(); i++) {
                JSONObject a = answers.getJSONObject(i); PolicyReport.Slot s = slots.get(i);
                check(s.number == a.getInt("number") && s.across == (a.getInt("direction") == 0) && a.getString("word").equals(s.answer), id + ": position " + i + " is the engine's answer " + a.getInt("number"));
                same(s.locked, held(cells, s.cells), id + ": an answer is locked when every square of it is");
                if (s.locked) for (int cell : s.cells) covered.add(cell);
            }
            for (int i = 0; i < cells.length(); i++) if (!".".equals(cells.getString(i)) && !cells.getString(i).trim().isEmpty() && !covered.contains(i)) wholeAnswers = false;
            // Where the locked squares are whole locked answers, the puzzle's own locks give the same squares.
            if (wholeAnswers) same(Arrays.asList(PolicyReport.lockCells(p)), strings(cells), id + ": the puzzle's explicit locks are the squares sent to the engine");
        }

        if (!model) {
            // Without the word data the engine cannot look for repeats: not checked, never passed.
            check(!r.repeats.checked && r.repeats.families().isEmpty(), id + ": without the word data repeats are not checked");
            same(r.repeats.mode, PolicyReport.level(rule), id + ": the constructor's rule is kept");
            same(PolicyReport.repeatState(r.repeats, true, false, NONE), rule.equals("off") ? OFF : UNCHECKED, id + ": repeat state without the word data");
            if (rule.equals("require")) check(!r.qualifies, id + ": a required check that did not run does not qualify");
            return;
        }

        // Repeats: every count is the engine's own, and counts are families.
        PolicyReport.Repeats rep = r.repeats;
        same(rep.mode, dup.getString("mode"), id + ": repeat rule"); same(rep.mode, rule, id + ": the rule asked for");
        same(rep.count(STRICT), dup.getInt("strictConflicts"), id + ": clear repeats as the engine counts them");
        same(rep.count(POSSIBLE), dup.getInt("advisories"), id + ": possible repeats as the engine counts them");
        same(rep.count(ALLOWED), dup.getJSONArray("allowed").length(), id + ": allowed repeats");
        same(rep.lockedConflicts, dup.getInt("lockedConflicts"), id + ": locked repeats as the engine counts them");
        same(rep.lockedRepeats.size(), dup.getJSONArray("lockedRepeats").length(), id + ": locked groups");
        same(r.qualifies, policy.getBoolean("qualifies"), id + ": the reading never contradicts the engine's verdict");
        seen[0] += rep.count(STRICT); seen[1] += rep.count(POSSIBLE); seen[2] += rep.count(ALLOWED); seen[3] += rep.lockedRepeats.size();

        Set<String> allowances = new TreeSet<>(strings(asked.optJSONArray("allowedRepeats")));
        for (PolicyReport.Kind kind : PolicyReport.Kind.values()) {
            JSONArray list = dup.getJSONArray(kind == STRICT ? "strict" : kind == POSSIBLE ? "advisory" : "allowed");
            List<PolicyReport.Family> read = rep.families(kind);
            same(read.size(), list.length(), id + ": families of kind " + kind);
            for (int i = 0; i < read.size(); i++) {
                JSONObject f = list.getJSONObject(i); PolicyReport.Family got = read.get(i); JSONArray members = f.getJSONArray("answers");
                check(got.kind == kind && got.key.equals(f.getString("key")) && got.keys.equals(strings(f.getJSONArray("keys"))) && got.reason.equals(f.getString("reason")), id + ": family " + got.key + " is read as written");
                check(!got.reasonText().isEmpty() && got.keys.contains(got.key), id + ": family " + got.key + " has a reason in words");
                same(got.members.size(), members.length(), id + ": every answer of " + got.key + " is a member");
                check(got.members.size() >= 2, id + ": a family is two answers or more");
                same(got.possible.size(), f.getJSONArray("also").length(), id + ": possible members of " + got.key);
                int lockedMembers = 0;
                for (int k = 0; k < got.members.size(); k++) {
                    JSONObject a = members.getJSONObject(k); PolicyReport.Member m = got.members.get(k);
                    check(m.number == a.getInt("number") && m.across == (a.getInt("direction") == 0) && m.answer.equals(a.getString("word")), id + ": member " + m.shortLabel() + " of " + got.key);
                    // The member is an answer of the reviewed grid, with the same letters and squares.
                    JSONObject reviewed = null;
                    for (int j = 0; j < answers.length(); j++) { JSONObject x = answers.getJSONObject(j); if (x.getInt("number") == m.number && (x.getInt("direction") == 0) == m.across) reviewed = x; }
                    check(reviewed != null && reviewed.getString("word").equals(m.answer), id + ": " + m.shortLabel() + " is an answer of the grid");
                    same(m.cells.length, reviewed.getJSONArray("cells").length(), id + ": squares of " + m.shortLabel());
                    for (int j = 0; j < m.cells.length; j++) same(m.cells[j], reviewed.getJSONArray("cells").getInt(j), id + ": square " + j + " of " + m.shortLabel());
                    same(m.locked, held(cells, m.cells), id + ": " + m.shortLabel() + " is locked exactly when every square of it is locked");
                    if (m.locked) lockedMembers++;
                }
                if (got.lockedConflict) check(kind == STRICT && lockedMembers >= 2, id + ": only a clear repeat with two locked answers is a locked conflict");
                if (lockedMembers < 2) check(!got.lockedConflict, id + ": " + got.key + " can be cured by a fill");
                // Explicit allowances, and nothing else, make a repeat allowed.
                if (kind == STRICT) check(!allowances.contains(got.key), id + ": the allowed word " + got.key + " is not counted as a clear repeat");
                if (kind == ALLOWED) check(!got.allowedBy(allowances).isEmpty(), id + ": the allowed repeat " + got.key + " names the allowance that covers it");
            }
        }
        if (allowances.isEmpty()) check(rep.allowed.isEmpty(), id + ": nothing is allowed without an explicit allowance, whatever is locked");
        for (PolicyReport.Family group : rep.lockedRepeats) {
            check(group.members.size() >= 2, id + ": a locked group is two answers or more");
            for (PolicyReport.Member m : group.members) check(m.locked, id + ": " + m.shortLabel() + " of a locked group is locked");
            boolean inside = false;
            for (PolicyReport.Family f : rep.strict) {
                boolean all = true; for (PolicyReport.Member m : group.members) if (f.member(m.number, m.across) == null) all = false;
                if (all) { inside = true; check(f.lockedConflict, id + ": the clear repeat " + f.key + " holding a locked group is a locked conflict"); }
            }
            check(inside, id + ": a locked group lies inside a clear repeat");
        }
        same(rep.lockedConflicts > 0, !rep.lockedRepeats.isEmpty(), id + ": locked count and groups agree");
        if (rule.equals("off")) check(!rep.checked && rep.families().isEmpty(), id + ": with the rule off nothing is checked or listed");
        else check(rep.checked && !rep.partial, id + ": a review checks the whole grid");

        // The state follows from the report itself.
        int strict = rep.count(STRICT), possible = rep.count(POSSIBLE), allowed = rep.count(ALLOWED);
        boolean require = rule.equals("require");
        CheckState rs = PolicyReport.repeatState(rep, true, false, NONE);
        same(rs, rule.equals("off") ? OFF : strict > 0 ? (require ? PROBLEM : ADVISORY) : possible > 0 ? ADVISORY : allowed > 0 ? WAIVED : PASSED, id + ": repeat state");
        same(rs == PASSED, !rule.equals("off") && strict + possible + allowed == 0, id + ": repeats are green only when checked and nothing is repeated or allowed");
        Set<String> all = new TreeSet<>(); for (PolicyReport.Family f : rep.advisory) all.add(f.dismissKey());
        same(PolicyReport.repeatState(rep, true, false, all), rule.equals("off") ? OFF : strict > 0 ? (require ? PROBLEM : ADVISORY) : allowed > 0 ? WAIVED : PASSED, id + ": repeat state with every possible repeat dismissed");
        same(PolicyReport.repeatState(rep, true, true, NONE), rule.equals("off") ? OFF : possible > 0 ? ADVISORY : strict + allowed > 0 ? WAIVED : PASSED, id + ": repeat state under a waiver");
        same(PolicyReport.repeatState(rep, false, false, all), rule.equals("off") ? OFF : strict > 0 ? (require ? PROBLEM : ADVISORY) : INCOMPLETE, id + ": repeat state with open squares");
        // Red exactly when the engine says the fill does not meet the requirements.
        same(ps == PROBLEM || rs == PROBLEM, !policy.getBoolean("qualifies"), id + ": a problem is shown exactly when the engine says the fill does not qualify");

        String summary = rep.summary(rs, NONE);
        if (rule.equals("off")) same(summary, "Rule off", id + ": summary");
        else if (strict + possible + allowed == 0) same(summary, "No repeated words", id + ": summary");
        else {
            List<String> parts = new ArrayList<>();
            if (strict > 0) parts.add(strict + (strict == 1 ? " repeat" : " repeats")); if (possible > 0) parts.add(possible + " possible"); if (allowed > 0) parts.add(allowed + " allowed");
            same(summary, PolicyReport.join(" · ", parts), id + ": the summary counts repeated words by kind");
        }

        // Highlights: every square of a clear repeat, and nothing outside the families.
        PolicyReport.Kind[] kinds = rep.cellKinds(width * request.getInt("height"), NONE);
        Set<Integer> clear = new HashSet<>(), maybe = new HashSet<>();
        for (PolicyReport.Family f : rep.strict) { for (PolicyReport.Member m : f.members) for (int cell : m.cells) clear.add(cell); for (PolicyReport.Member m : f.possible) for (int cell : m.cells) maybe.add(cell); }
        for (PolicyReport.Family f : rep.advisory) for (PolicyReport.Member m : f.members) for (int cell : m.cells) maybe.add(cell);
        for (int cell = 0; cell < kinds.length; cell++) same(kinds[cell], clear.contains(cell) ? STRICT : maybe.contains(cell) ? POSSIBLE : null, id + ": highlight of square " + cell);
    }

    private static void wordList(String id, JSONObject c, JSONObject request, JSONObject result, int[] seen) throws Exception {
        JSONArray words = request.getJSONArray("words"), families = result.getJSONArray("families");
        Set<String> allowances = new TreeSet<>(strings(request.getJSONArray("allowedRepeats")));
        List<PolicyReport.Slot> slots = slots(c, request);
        if (c.has("grid")) {
            // The command the app builds from the puzzle is the stored request.
            Puzzle p = puzzle(c.getJSONObject("grid")); p.allowedRepeats.addAll(allowances);
            check(!p.complete(), id + ": the stored grid has open squares");
            check(PolicyReport.familiesCommand(PolicyReport.slots(p, null), p.allowedRepeats).similar(request), id + ": the command built from the puzzle is the stored request");
            for (PolicyReport.Slot s : slots) check(!s.locked, id + ": typed letters lock nothing");
        }
        same(slots.size(), words.length(), id + ": one position per word");
        PolicyReport.Repeats rep = PolicyReport.Repeats.ofFamilies(result, slots, "require", allowances);
        check(rep.checked && rep.partial && rep.mode.equals("require"), id + ": a word list is a partial comparison");
        int[] count = new int[3];
        for (int i = 0; i < families.length(); i++) {
            JSONObject f = families.getJSONObject(i); String kindName = f.getString("kind");
            PolicyReport.Kind kind = kindName.equals("strict") ? STRICT : kindName.equals("advisory") ? POSSIBLE : ALLOWED;
            PolicyReport.Family got = rep.families(kind).get(count[kind.ordinal()]++);
            JSONArray indexes = f.getJSONArray("indexes"), listed = f.getJSONArray("answers");
            check(got.kind == kind && got.key.equals(f.getString("key")) && got.reason.equals(f.getString("reason")) && got.keys.equals(strings(f.getJSONArray("keys"))), id + ": family " + got.key + " is read as written");
            same(got.members.size(), indexes.length(), id + ": every answer of " + got.key + " is a member");
            check(got.members.size() >= 2, id + ": a family is two answers or more");
            for (int k = 0; k < got.members.size(); k++) {
                PolicyReport.Slot s = slots.get(indexes.getInt(k)); PolicyReport.Member m = got.members.get(k);
                check(m.number == s.number && m.across == s.across && m.cells == s.cells, id + ": member " + k + " of " + got.key + " is the grid's answer at that position");
                check(m.answer.equals(listed.getString(k)) && m.answer.equals(s.answer) && m.answer.equals(words.getString(indexes.getInt(k))), id + ": member " + k + " of " + got.key + " carries the compared word");
            }
            same(got.possible.size(), f.getJSONArray("alsoIndexes").length(), id + ": possible members of " + got.key);
            if (kind == STRICT) check(!allowances.contains(got.key), id + ": the allowed word " + got.key + " is not counted as a clear repeat");
            if (kind == ALLOWED) check(!got.allowedBy(allowances).isEmpty(), id + ": the allowed repeat " + got.key + " names the allowance that covers it");
        }
        same(rep.count(STRICT) + rep.count(POSSIBLE) + rep.count(ALLOWED), families.length(), id + ": every family is read, each once");
        if (allowances.isEmpty()) check(rep.allowed.isEmpty(), id + ": nothing is allowed without an explicit allowance");
        check(rep.lockedRepeats.isEmpty() && rep.lockedConflicts == 0, id + ": nothing is locked, so no locked repeats");
        seen[0] += rep.count(STRICT); seen[1] += rep.count(POSSIBLE); seen[2] += rep.count(ALLOWED);

        CheckState s = PolicyReport.repeatState(rep, false, false, NONE);
        same(s, rep.count(STRICT) > 0 ? PROBLEM : rep.count(POSSIBLE) > 0 ? ADVISORY : INCOMPLETE, id + ": state of a partial comparison");
        check(s != PASSED && PolicyReport.repeatState(rep, true, false, NONE) != PASSED, id + ": a partial comparison is never passed");
        if (families.length() == 0) same(rep.summary(s, NONE), "None so far", id + ": summary with nothing found");
        same(PolicyReport.repeatState(PolicyReport.Repeats.ofFamilies(result, slots, "off", allowances), false, false, NONE), OFF, id + ": with the rule off");
    }

    /** The answer positions a stored word list stands for: the grid's own, or one made-up Across answer per word. */
    static List<PolicyReport.Slot> slots(JSONObject c, JSONObject request) throws Exception {
        if (c.has("grid")) return PolicyReport.slots(puzzle(c.getJSONObject("grid")), null);
        JSONArray words = request.getJSONArray("words");
        List<PolicyReport.Slot> slots = new ArrayList<>();
        for (int i = 0; i < words.length(); i++) slots.add(new PolicyReport.Slot(i + 1, true, new int[] { i * 30, i * 30 + 1, i * 30 + 2 }, words.isNull(i) ? null : words.getString(i), false));
        return slots;
    }

    /** True when one family of these holds both answers as members; with possible, members that may share the word count too. */
    static boolean together(Collection<PolicyReport.Family> families, String first, String second, boolean possible) {
        for (PolicyReport.Family f : families) {
            List<PolicyReport.Member> all = new ArrayList<>(f.members); if (possible) all.addAll(f.possible);
            for (PolicyReport.Member a : all) for (PolicyReport.Member b : all) if (a != b && a.answer.equals(first) && b.answer.equals(second)) return true;
        }
        return false;
    }

    // ---- The repeat cases docs/PLAN-1.1.md section 5 fixes, asked of the real classifier.
    private static void plan(List<JSONObject> cases) throws Exception {
        JSONObject c = one(cases, "families-plan");
        List<PolicyReport.Slot> slots = slots(c, c.getJSONObject("request"));
        PolicyReport.Repeats rep = PolicyReport.Repeats.ofFamilies(c.getJSONObject("result"), slots, "require", NONE);
        check(together(rep.strict, "OREO", "OREO", false), "An exact duplicate is a clear repeat");
        check(together(rep.strict, "JET", "JETS", false), "JET and JETS are a clear repeat");
        check(together(rep.strict, "LEGOSET", "ARTSET", false), "LEGO SET and ART SET are a clear repeat");
        check(together(rep.strict, "ICECREAM", "ICECUBE", false), "ICE CREAM and ICE CUBE are a clear repeat");
        check(!together(rep.families(), "SET", "ASSET", true), "SET and ASSET are not a repeat of any kind");
        check(!together(rep.families(), "CAT", "CATCH", true), "CAT and CATCH are not a repeat of any kind");
        check(!together(rep.strict, "EMS", "ORSOITSEEMS", false), "EMS inside OR SO IT SEEMS is not a clear repeat");
        check(rep.count(STRICT) >= 4, "Four different repeated words are four clear repeats");
        same(PolicyReport.repeatState(rep, false, false, NONE), PROBLEM, "They are a problem under Require");
        same(PolicyReport.repeatState(PolicyReport.Repeats.ofFamilies(c.getJSONObject("result"), slots, "prefer", NONE), false, false, NONE), ADVISORY, "And an advisory under Prefer");
        for (PolicyReport.Family f : rep.strict) check(!f.allowKeys().isEmpty(), "The clear repeat " + f.key + " can be allowed for the puzzle");

        // Locking says nothing about intent: two locked copies of OREO are a locked repeat, one locked LEGOSET is not.
        List<PolicyReport.Slot> held = new ArrayList<>();
        for (PolicyReport.Slot s : slots) held.add(new PolicyReport.Slot(s.number, s.across, s.cells, s.answer, "OREO".equals(s.answer) || "LEGOSET".equals(s.answer)));
        PolicyReport.Repeats locked = PolicyReport.Repeats.ofFamilies(c.getJSONObject("result"), held, "require", NONE);
        same(locked.count(STRICT), rep.count(STRICT), "Locking answers does not make their repeat intended");
        same(locked.lockedRepeats.size(), 1, "The two locked duplicates are one locked group"); same(locked.lockedRepeats.get(0).members.size(), 2, "With both answers");
        for (PolicyReport.Family f : locked.strict) same(f.lockedConflict, together(Collections.singletonList(f), "OREO", "OREO", false), "Only the family of the two locked answers is a locked conflict: " + f.key);

        JSONObject controls = one(cases, "families-controls");
        PolicyReport.Repeats none = PolicyReport.Repeats.ofFamilies(controls.getJSONObject("result"), slots(controls, controls.getJSONObject("request")), "require", NONE);
        check(!together(none.families(), "SET", "ASSET", true) && !together(none.families(), "CAT", "CATCH", true), "Shared letters inside unrelated words are not repeats");
        check(!together(none.strict, "EMS", "ORSOITSEEMS", false), "EMS inside OR SO IT SEEMS is not a clear repeat among the controls either");

        // Only an explicit allowance turns a clear repeat into an allowed one: by an answer's name or by the shared word.
        JSONObject a = one(cases, "families-plan-allowed");
        Set<String> allowances = new TreeSet<>(strings(a.getJSONObject("request").getJSONArray("allowedRepeats")));
        same(allowances, new TreeSet<>(Arrays.asList("JETS", "SET")), "The stored allowances");
        PolicyReport.Repeats allowed = PolicyReport.Repeats.ofFamilies(a.getJSONObject("result"), slots(a, a.getJSONObject("request")), "require", allowances);
        check(together(allowed.allowed, "JET", "JETS", false) && !together(allowed.strict, "JET", "JETS", false), "JET and JETS with the answer JETS allowed are an allowed repeat");
        check(together(allowed.allowed, "LEGOSET", "ARTSET", false) && !together(allowed.strict, "LEGOSET", "ARTSET", false), "LEGO SET and ART SET with SET allowed are an allowed repeat");
        check(together(allowed.strict, "OREO", "OREO", false) && together(allowed.strict, "ICECREAM", "ICECUBE", false), "The repeats nobody allowed stay clear repeats");
        for (PolicyReport.Family f : allowed.allowed) check(f.kind == ALLOWED && !f.allowedBy(allowances).isEmpty() && f.allowKeys().isEmpty(), "An allowed repeat is listed as allowed, with its allowance");
        same(PolicyReport.repeatState(allowed, false, false, NONE), PROBLEM, "The remaining clear repeats still count");
        check(allowed.summary(PROBLEM, NONE).endsWith(allowed.count(ALLOWED) + " allowed"), "The summary says how many repeats are allowed: " + allowed.summary(PROBLEM, NONE));
    }
}
