package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * What each engine answer does to the construction grid (FillFlow), and the status row's reader of
 * the engine's report (FillReport). Both grid sizes.
 *
 * Part one drives FillFlow with answers written here in the engine's shapes, one branch at a time.
 * Part two replays tests/fixtures/fill-flow/exchange-15.json: the commands the app's own request
 * code sent to the real engine and every answer that came back, recorded by EngineFlowCheck (which
 * runs the same scenes live in the embedded V8 runtime). The scenes are in Scenes below, so the
 * recorded run and a live run check the same things.
 */
public final class FillFlowTest {
    static int assertions;
    static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    static Puzzle.Entry entry(Puzzle p, boolean across, int cell) { return LockModelTest.entry(p, across, cell); }
    static String[] fill(Puzzle p, int seed) { return LockModelTest.fill(p, seed); }
    static String[] open(Puzzle p, int seed) { return LockModelTest.open(p, seed); }
    static String[] strings(JSONArray a) { return LockModelTest.strings(a); }
    static TreeSet<Integer> set(int... values) { return LockModelTest.set(values); }

    // ----- engine answers in the shapes of engine/src/adapter.js (snapshot, policySnapshot) -----

    /** A report in the shape of engine/src/policy.js (evaluatePolicy): pangram and repeats required. */
    static JSONObject report(String missing, int strict, double objective) throws Exception {
        JSONArray gone = new JSONArray(), counts = new JSONArray(), families = new JSONArray();
        for (char c : missing.toCharArray()) gone.put(String.valueOf(c));
        for (int i = 0; i < 26; i++) counts.put(missing.indexOf((char) ('A' + i)) >= 0 ? 0 : 2 + i % 3);
        for (int k = 0; k < strict; k++) families.put(family("WORD" + k, "strict", "forms", 1 + k, 20 + k));
        return new JSONObject().put("qualifies", missing.isEmpty() && strict == 0)
            .put("pangram", new JSONObject().put("mode", "require").put("counts", counts).put("missing", gone).put("satisfied", missing.isEmpty()))
            .put("duplication", new JSONObject().put("mode", "require").put("strictConflicts", strict).put("advisories", 0).put("strict", families).put("advisory", new JSONArray()).put("allowed", new JSONArray()).put("satisfied", strict == 0))
            .put("objective", objective).put("rankMissing", missing.length()).put("rankStrict", strict);
    }

    static JSONObject family(String key, String kind, String reason, int across, int down) throws Exception {
        JSONArray answers = new JSONArray()
            .put(new JSONObject().put("number", across).put("direction", 0).put("word", key).put("locked", false).put("authored", false).put("cells", new JSONArray().put(0).put(1).put(2)))
            .put(new JSONObject().put("number", down).put("direction", 1).put("word", key + "S").put("locked", false).put("authored", false).put("cells", new JSONArray().put(30).put(45).put(60)));
        return new JSONObject().put("key", key).put("keys", new JSONArray().put(key)).put("kind", kind).put("reason", reason).put("answers", answers).put("also", new JSONArray());
    }

    /** One snapshot of a search that carries a policy. fill null: no fill yet. */
    static JSONObject answer(String state, boolean searching, String[] fill, JSONObject report) throws Exception {
        boolean qualifies = report != null && report.optBoolean("qualifies");
        return new JSONObject().put("ok", true).put("state", state).put("searching", searching).put("solution", fill == null ? JSONObject.NULL : new JSONArray(fill))
            .put("validation", fill == null ? JSONObject.NULL : new JSONObject().put("valid", true)).put("phase", "search").put("elapsedMs", 65000).put("diagnostics", new JSONArray())
            .put("policy", report == null ? JSONObject.NULL : report).put("policyState", fill == null ? (searching ? "searching" : "not_found") : qualifies ? "qualified" : searching ? "searching" : "not_found")
            .put("policyDiagnostics", new JSONArray()).put("alternativesCount", fill == null ? 0 : 1).put("intensity", "balanced").put("budgetMs", 180000);
    }

    /** The answer to a settle request whose hints were a complete checked fill. */
    static JSONObject settled(String[] fill, JSONObject report) throws Exception { return answer("complete", false, fill, report).put("phase", "settled"); }

    /** One snapshot of the 0.4.1 search (Legacy / fast): no policy fields at all. */
    static JSONObject legacy(String state, boolean searching, String[] fill) throws Exception {
        return new JSONObject().put("ok", true).put("state", state).put("searching", searching).put("solution", fill == null ? JSONObject.NULL : new JSONArray(fill))
            .put("validation", fill == null ? JSONObject.NULL : new JSONObject().put("valid", true)).put("elapsedMs", 900).put("diagnostics", new JSONArray());
    }

    static JSONObject proof(JSONObject answer, String message, int number, int[] cells) throws Exception {
        JSONObject d = new JSONObject().put("type", "exhaustive_contradiction").put("message", message).put("detail", new JSONObject().put("type", "slot"));
        if (number > 0) d.put("number", number).put("direction", 0);
        if (cells != null) { JSONArray at = new JSONArray(); for (int i : cells) at.put(i); d.put("cells", at); }
        return answer.put("diagnostics", new JSONArray().put(d));
    }

    /** One construction desk without a screen: a puzzle, the flow, Undo, and this puzzle's fill options. */
    static final class Bench {
        Puzzle p;
        final FillFlow flow = new FillFlow();
        final EditHistory history = new EditHistory();
        FillSettings settings = FillSettings.from(new HashMap<String, Object>());
        WordRatings ratings = new WordRatings(null, null, null);
        final FillFlow.Options options = kind -> kind == FillRequest.Kind.DEEP ? this.settings.deepOptions(this.p, this.ratings) : this.settings.engineOptions(this.p, this.ratings);
        Bench(int size) { p = LockModelTest.grid(size); }
        JSONObject background() throws Exception { return flow.background(p, options); }
        JSONObject explicit(FillRequest.Kind kind) throws Exception { return flow.explicit(p, options, kind); }
        FillFlow.Next receive(JSONObject answer) { return flow.receive(p, answer, history); }
        JSONObject follow(FillFlow.Next next) throws Exception { return flow.follow(p, options, next); }
        /** An edit of letters or blocks, as the screen makes it: the fill is hidden and any proposal ends. */
        void edited() { p.suggestion = null; p.reviveEntered(); flow.edited(); }
    }

    // ----- part one: every branch of the flow -----

    private static void reports(int size) throws Exception {
        check(FillReport.of(null) == null, "No report in, no report out");
        FillReport met = FillReport.of(report("", 0, 12)), two = FillReport.of(report("QZ", 0, 10)), one = FillReport.of(report("Q", 0, 3)), repeat = FillReport.of(report("", 2, 40));
        check(met.qualifies && met.covered == 26 && met.pangramCount().equals("26/26") && met.missing.isEmpty() && met.missingFew().isEmpty() && met.unmet().isEmpty() && met.waivers().isEmpty(), "A fill that meets the requirements: 26 of 26, nothing unmet");
        check(!two.qualifies && two.covered == 24 && two.pangramCount().equals("24/26") && two.missingLetters().equals("QZ") && two.missingFew().equals("Q Z") && two.pangramUnmet() && !two.repeatsUnmet(), "Missing letters are counted and named");
        check(two.unmet().equals(Arrays.asList("pangram (missing QZ)")) && two.waivers().equals(new TreeSet<>(Arrays.asList("pangram"))), "A missed pangram is named for the waiver");
        check(repeat.strict.size() == 2 && repeat.repeatsUnmet() && repeat.unmet().equals(Arrays.asList("2 repeated words")) && repeat.waivers().equals(new TreeSet<>(Arrays.asList("duplication"))), "Clear repeats are counted as families");
        FillReport.Family family = repeat.strict.get(0);
        check(family.key.equals("WORD0") && family.kind.equals("strict") && family.reason.equals("forms") && family.answers.size() == 2 && family.all().size() == 2, "A family names its word, its kind and every answer in it");
        check(family.answers.get(0).label().equals("1 Across") && family.answers.get(1).label().equals("20 Down") && family.answers.get(1).word.equals("WORD0S") && Arrays.equals(family.answers.get(1).cells, new int[] { 30, 45, 60 }), "Each answer has its number, direction, word and squares");
        check(met.pangramDescription().equals("Pangram: all 26 letters") && two.pangramDescription().equals("Pangram: 24 of 26 letters, missing Q Z") && repeat.repeatsDescription().equals("Repeats: 2 clear") && met.repeatsDescription().equals("Repeats: 0 clear"), "The indicators have spoken descriptions");
        check(two.coverageText().startsWith("Missing: Q Z\n") && two.coverageText().contains("Q 0") && met.coverageText().startsWith("All 26 letters\n") && met.coverageText().split("\n").length == 7, "The coverage drill-down lists the missing letters and every count");
        // The engine's order: requirements met, then fewer missing letters, then fewer clear repeats, then the objective.
        check(met.beats(two) && !two.beats(met) && one.beats(two) && !two.beats(one) && met.beats(repeat) && met.beats(null), "A fill that meets the requirements ranks first, then fewer missing letters");
        check(FillReport.of(report("Q", 0, 3)).beats(FillReport.of(report("Q", 1, 99))) && FillReport.of(report("Q", 0, 5)).beats(one) && !one.beats(FillReport.of(report("Q", 0, 3))), "Then fewer clear repeats, then the objective; an equal fill does not rank higher");
        check(one.clearlyBeats(two) && !FillReport.of(report("Q", 0, 99)).clearlyBeats(one) && met.clearlyBeats(null), "Across the two background stages only the terms that do not depend on the held letters are compared");
        // Absent fields are unknown, never satisfied.
        FillReport empty = FillReport.of(new JSONObject());
        check(!empty.qualifies && empty.covered == -1 && empty.pangramCount().equals("?/26") && !empty.pangramChecked() && !empty.repeatsChecked() && empty.strict.isEmpty() && empty.pangramDescription().equals("Pangram: not counted") && empty.repeatsDescription().equals("Repeats: not checked"), "A report without fields reads as unknown, not as met");
        FillReport prefer = FillReport.of(new JSONObject().put("qualifies", true).put("pangram", new JSONObject().put("mode", "prefer").put("missing", new JSONArray().put("J"))).put("duplication", new JSONObject().put("mode", "prefer").put("strict", new JSONArray().put(family("SET", "strict", "same", 3, 9))).put("advisory", new JSONArray().put(family("ICE", "advisory", "shared", 5, 7)).put("not a family")).put("allowed", new JSONArray().put(family("ART", "allowed", "same", 8, 2)))));
        check(prefer.qualifies && prefer.covered == 25 && !prefer.pangramUnmet() && !prefer.repeatsUnmet() && prefer.unmet().isEmpty() && prefer.rankMissing == 1 && prefer.rankStrict == 1, "With Prefer a missing letter or a repeat is reported and nothing is unmet");
        check(prefer.strict.size() == 1 && prefer.advisory.size() == 1 && prefer.allowed.size() == 1 && prefer.repeatsDescription().equals("Repeats: 1 clear, 1 to review, 1 allowed"), "Clear, to review and allowed families are kept apart, and a malformed entry is skipped");
        // A search without requirements sends no report: the letters are counted here, each letter of a rebus square included.
        Puzzle p = LockModelTest.grid(size); p.setManualToken(size * 3, "QUIZ");
        String[] cells = new String[size * size]; Arrays.fill(cells, "A"); cells[5] = "."; cells[size * 3] = "QUIZ"; cells[7] = "B";
        FillReport letters = FillReport.letters(cells);
        check(letters.covered == 6 && letters.counts[0] == size * size - 3 && letters.counts['Q' - 'A'] == 1 && letters.counts['Z' - 'A'] == 1 && letters.counts[1] == 1 && !letters.pangramChecked() && !letters.repeatsChecked() && letters.missing.size() == 20 && letters.missingFew().isEmpty(), "Letter counts without a report: every letter of a rebus square counts once");
        check(FillReport.letters(null).covered == 0, "No fill, no letters");
    }

    private static void stage1(int size) throws Exception {
        Bench t = new Bench(size); Puzzle p = t.p;
        String[] a = fill(p, 1), b = fill(p, 2), c = fill(p, 3);
        JSONObject first = t.background();
        check(first.getBoolean("settle") && first.getInt("solver") == 2 && t.flow.kind() == FillRequest.Kind.STAGE1 && t.flow.busy() && t.flow.mode() == FillFlow.Mode.SEARCHING && t.flow.label().equals("Searching…"), "Background fill starts with stage 1 and asks the engine to settle");
        check(t.receive(answer("searching", true, null, null)) == FillFlow.Next.WAIT && p.suggestion == null && !t.flow.changed() && t.flow.shown() == null, "While there is no fill nothing is shown");
        check(t.receive(answer("searching", true, a, report("QZ", 0, 10))) == FillFlow.Next.WAIT && Arrays.equals(p.shownCells(), a) && t.flow.changed() && t.flow.mode() == FillFlow.Mode.UNMET && t.flow.label().equals("! Fill…"), "The first checked fill is shown at once, marked as missing a requirement");
        check(t.flow.shown().missingLetters().equals("QZ") && t.flow.shown().pangramCount().equals("24/26"), "The indicators read the report of the fill on screen");
        check(t.receive(answer("searching", true, b, report("", 0, 12))) == FillFlow.Next.WAIT && Arrays.equals(p.shownCells(), b) && t.flow.changed() && t.flow.mode() == FillFlow.Mode.FILL && t.flow.label().equals("✓ Fill…"), "A fill that ranks higher replaces it");
        check(t.receive(answer("searching", true, c, report("", 0, 11))) == FillFlow.Next.WAIT && Arrays.equals(p.shownCells(), b) && !t.flow.changed() && t.flow.shown().objective == 12, "A fill that does not rank higher never replaces the one on screen");
        FillFlow.Next end = t.receive(answer("complete", false, b, report("", 0, 12)));
        check(end == FillFlow.Next.DONE && !t.flow.busy() && t.flow.label().equals("✓ Fill") && t.flow.message().isEmpty() && t.flow.trouble().isEmpty(), "The search ends with the fill on screen");
        check(t.history.undoSteps() == 0 && p.manualCount() == 0 && p.lockTokens.isEmpty() && t.flow.proposal() == null, "Background fill takes no Undo step, enters no letter and locks nothing");
        check(t.follow(end) == null && t.flow.rested(p, t.options), "Nothing follows, and the state is remembered as searched");
        // The same state again (coming back from another screen): settled, done.
        t.background();
        end = t.receive(settled(b, report("", 0, 12)));
        check(end == FillFlow.Next.DONE && t.follow(end) == null && Arrays.equals(p.shownCells(), b) && !t.flow.changed() && t.flow.mode() == FillFlow.Mode.FILL, "A fill that meets the requirements is only checked again");

        // A fill that misses a requirement, searched to the end: the same state is not searched again.
        Bench u = new Bench(size);
        u.background();
        end = u.receive(answer("complete", false, a, report("QZ", 0, 10)));
        check(end == FillFlow.Next.DONE && u.flow.mode() == FillFlow.Mode.UNMET && u.flow.label().equals("! Fill") && u.follow(end) == null, "With no entered letter outside a lock there is no second stage");
        JSONObject again = u.background();
        end = u.receive(settled(a, report("QZ", 0, 10)));
        check(again.getBoolean("settle") && end == FillFlow.Next.DONE && u.follow(end) == null && Arrays.equals(u.p.shownCells(), a), "A state that was searched to the end is settled and left alone, even when it misses a requirement");

        // The same fill in a saved project that was just opened: it is a hint until the engine has checked it,
        // then it is shown, and because it misses a requirement the search goes on.
        Bench v = new Bench(size); v.p.warmSolution = a.clone();
        JSONObject opened = v.background();
        check(Arrays.equals(strings(opened.getJSONArray("hints")), a) && opened.getBoolean("settle") && v.p.suggestion == null, "An opened project sends its saved fill as hints");
        end = v.receive(settled(a, report("QZ", 0, 10)));
        check(end == FillFlow.Next.SEARCH_ON && Arrays.equals(v.p.shownCells(), a) && v.flow.changed() && v.flow.mode() == FillFlow.Mode.UNMET, "The saved fill is shown as soon as it is checked; it misses a requirement, so the search goes on");
        JSONObject on = v.follow(end);
        check(on != null && !on.has("settle") && FillRequest.key(on).equals(FillRequest.key(opened)) && v.flow.busy() && v.flow.label().equals("! Fill…"), "The same request goes out again without settle");
        check(v.receive(answer("searching", true, c, report("QZ", 0, 9))) == FillFlow.Next.WAIT && Arrays.equals(v.p.shownCells(), a) && !v.flow.changed(), "A fill that is no better does not replace the fill on screen");
        end = v.receive(answer("complete", false, b, report("Q", 0, 3)));
        check(end == FillFlow.Next.DONE && Arrays.equals(v.p.shownCells(), b) && v.flow.shown().missingLetters().equals("Q") && v.follow(end) == null && v.flow.rested(v.p, v.options), "Fewer missing letters rank higher whatever the objective");

        // A fill on screen that does not pass this request's check is no longer shown as checked.
        Bench w = new Bench(size); w.p.setWitness(a);
        w.background();
        check(w.receive(answer("searching", true, null, null)) == FillFlow.Next.WAIT && w.p.suggestion == null && w.flow.changed() && w.flow.mode() == FillFlow.Mode.SEARCHING && w.flow.shown() == null, "When the engine does not settle, the fill on screen is hidden until a search confirms one");
        // An answer that disagrees with an entered letter (a stale or wrong fill) is never shown.
        Bench x = new Bench(size); x.p.setManualToken(size * 3, a[size * 3].equals("K") ? "L" : "K");
        x.background();
        check(x.receive(answer("searching", true, a, report("", 0, 1))) == FillFlow.Next.WAIT && x.p.suggestion == null && !x.flow.changed(), "A fill that changes an entered letter is never shown by background stage 1");
        check(x.receive(answer("searching", true, a, report("", 0, 1)).put("validation", new JSONObject().put("valid", false))) == FillFlow.Next.WAIT && x.p.suggestion == null, "A fill that failed the engine's separate check is never shown");
    }

    private static void stage2(int size) throws Exception {
        // Stage 1 proves that nothing fits the entered letters; stage 2, with only the locks held, finds a fill.
        Bench s = new Bench(size); Puzzle p = s.p; Puzzle.Entry top = entry(p, true, 0), row = entry(p, true, size * 2);
        LockModelTest.type(p, top, "HELLO"); p.lock(top); LockModelTest.type(p, row, LockModelTest.pad("TYPEDWORD", size));
        JSONObject one = s.background();
        check(Arrays.equals(strings(one.getJSONArray("cells")), p.cells()), "Stage 1 holds the entered letters");
        FillFlow.Next next = s.receive(proof(answer("impossible", false, null, null), "No word fits " + row.number + " Across with the locked letters around it.", row.number, row.cells));
        check(next == FillFlow.Next.STAGE2 && s.flow.mode() == FillFlow.Mode.IMPOSSIBLE && s.flow.label().equals("× No fill") && !s.flow.busy(), "A proof in stage 1 is shown, and the second stage follows because an entered letter is not locked");
        check(s.flow.message().equals("No word fits " + row.number + " Across with the entered letters around it.") && s.flow.trouble().equals(set(row.cells)), "The engine's short message and the squares of the proof are shown; stage 1 held entered letters and says so");
        JSONObject two = s.follow(next);
        check(Arrays.equals(strings(two.getJSONArray("cells")), p.hardCells()) && Arrays.equals(strings(two.getJSONArray("hints")), p.hints()) && !two.has("settle") && two.getInt("solver") == 2 && s.flow.kind() == FillRequest.Kind.STAGE2 && s.flow.busy(), "Stage 2 holds only the locks; the entered letters travel as hints");
        String[] e = open(p, 4), f = open(p, 5); Puzzle before = p.copy();
        check(s.receive(answer("searching", true, e, report("K", 0, 5))) == FillFlow.Next.WAIT && s.flow.proposal() != null && Arrays.equals(s.flow.proposal().values, e), "A stage 2 fill that would replace entered letters becomes a proposal");
        check(Arrays.equals(p.cells(), before.cells()) && p.suggestion == null && !s.flow.changed() && s.history.undoSteps() == 0, "The proposal is never applied by itself: no letter changes and nothing is shown");
        next = s.receive(answer("complete", false, f, report("", 0, 7)));
        check(next == FillFlow.Next.DONE && Arrays.equals(s.flow.proposal().values, f) && !s.flow.busy(), "A better stage 2 fill replaces the proposal");
        check(s.flow.mode() == FillFlow.Mode.IMPOSSIBLE && s.flow.message().contains("entered letters") && s.flow.trouble().equals(set(row.cells)) && Arrays.equals(p.cells(), before.cells()), "What stage 1 found stays on the status row beside the proposal");
        FillProposal offer = s.flow.proposal();
        TreeSet<Integer> rowCells = set(row.cells);
        check(!offer.replacedCells.isEmpty() && rowCells.containsAll(offer.replacedCells) && offer.enteredAnswers == 1 + offer.replacedCells.size(), "The proposal counts the answers that would lose an entered letter: the typed answer and its crossings");
        check(offer.indicator().equals("Fill · changes " + offer.enteredAnswers + " answers") && s.flow.description().contains(offer.indicator()), "The compact indicator names the count");
        check(s.follow(next) == null && s.flow.rested(p, s.options), "Both stages ran: the state is remembered as searched");
        // Coming back to the grid without an edit keeps the proposal; an equal or worse fill does not replace it.
        s.background();
        check(s.flow.proposal() == offer, "Coming back to the grid keeps the proposal while nothing changed");
        next = s.receive(proof(answer("impossible", false, null, null), "No word fits " + row.number + " Across with the locked letters around it.", row.number, row.cells));
        s.follow(next);
        next = s.receive(answer("complete", false, e, report("K", 0, 5)));
        check(next == FillFlow.Next.DONE && s.flow.proposal() == offer, "A fill that ranks no higher does not replace the proposal on offer");

        // Applying is the constructor's choice: one Undo step; afterwards the background only checks the fill.
        Bench chosen = new Bench(size); chosen.p = p.copy();
        chosen.background(); chosen.follow(chosen.receive(proof(answer("impossible", false, null, null), "No word fits here.", row.number, row.cells)));
        chosen.receive(answer("complete", false, f, report("K", 0, 7)));
        FillProposal pick = chosen.flow.proposal();
        chosen.history.remember(chosen.p); int replaced = pick.apply(chosen.p); chosen.flow.choose(); chosen.flow.edited();
        check(replaced == pick.replacedCells.size() && Arrays.equals(chosen.p.shownCells(), f) && chosen.p.locked(entry(chosen.p, true, 0)) && chosen.history.undoSteps() == 1, "Applying the proposal replaces the entered letters that differ, as one Undo step");
        for (int i : pick.replacedCells) check(chosen.p.manual[i] == ' ', "A replaced letter is a suggestion again");
        JSONObject after = chosen.background();
        check(after.getBoolean("settle") && chosen.flow.proposal() == null && chosen.flow.shown() == null, "After the choice the fill is checked again, and the old report is gone until the engine reports");
        next = chosen.receive(settled(f, report("K", 0, 7)));
        check(next == FillFlow.Next.DONE && chosen.follow(next) == null && Arrays.equals(chosen.p.shownCells(), f) && chosen.flow.mode() == FillFlow.Mode.UNMET && chosen.flow.shown().missingLetters().equals("K"), "A fill the constructor chose is left as it is, even when it misses a requirement");
        Puzzle undone = chosen.history.restore(chosen.p, false);
        check(Arrays.equals(undone.cells(), before.cells()) && undone.locked(entry(undone, true, 0)), "One Undo brings the entered letters back");

        // Any edit ends the proposal, and the old one can no longer be applied.
        p.setManualToken(size * 6, "A"); s.edited();
        check(s.flow.proposal() == null && offer.stale(p) && LockModelTest.refuses(() -> offer.apply(p), IllegalStateException.class) && p.fixedToken(row.cells[0]).equals("T"), "After an edit the proposal is gone and a stale one is refused");

        // Stage 1 ran out of time (not a proof); stage 2 finds a fill that keeps every entered letter: it is simply shown.
        Bench k = new Bench(size); LockModelTest.type(k.p, entry(k.p, true, size * 2), LockModelTest.pad("TYPEDWORD", size));
        k.background();
        next = k.receive(answer("searching", false, null, null).put("paused", true));
        check(next == FillFlow.Next.STAGE2 && k.flow.mode() == FillFlow.Mode.STUCK && k.flow.label().equals("? No fill yet") && k.flow.message().equals("Search time ran out. Not a proof.") && k.flow.trouble().isEmpty(), "A search that ran out of time is not a proof and marks no square");
        k.follow(next);
        String[] keeps = fill(k.p, 6);
        next = k.receive(answer("complete", false, keeps, report("", 0, 4)));
        check(next == FillFlow.Next.DONE && Arrays.equals(k.p.shownCells(), keeps) && k.flow.proposal() == null && k.flow.mode() == FillFlow.Mode.FILL && k.flow.message().isEmpty() && k.flow.changed() && k.p.manualCount() == size, "A stage 2 fill that keeps every entered letter replaces nothing, so it is shown directly");

        // Stage 1 found a fill that misses a requirement: a stage 2 fill is offered only when it is clearly better.
        Bench m = new Bench(size); Puzzle.Entry mrow = entry(m.p, true, size * 2); LockModelTest.type(m.p, mrow, LockModelTest.pad("TYPEDWORD", size));
        String[] shown = fill(m.p, 1);
        m.background();
        next = m.receive(answer("complete", false, shown, report("QZ", 0, 10)));
        check(next == FillFlow.Next.STAGE2 && m.flow.mode() == FillFlow.Mode.UNMET, "A stage 1 fill that misses a requirement is shown, and stage 2 looks further");
        m.follow(next);
        check(m.receive(answer("searching", true, open(m.p, 2), report("QZ", 0, 50))) == FillFlow.Next.WAIT && m.flow.proposal() == null, "A stage 2 fill that is no better in the requirements is not offered, whatever its objective");
        check(m.receive(answer("searching", true, open(m.p, 3), report("Q", 0, 1))) == FillFlow.Next.WAIT && m.flow.proposal() != null && m.flow.proposal().report.missingLetters().equals("Q"), "A stage 2 fill with fewer missing letters is offered");
        FillProposal kept = m.flow.proposal();
        check(m.receive(answer("searching", true, open(m.p, 4), report("Q", 0, 0.5))) == FillFlow.Next.WAIT && m.flow.proposal() == kept, "A later fill that ranks lower leaves the offer alone");
        next = m.receive(answer("complete", false, open(m.p, 5), report("", 0, 0.1)));
        check(next == FillFlow.Next.DONE && m.flow.proposal() != kept && m.flow.proposal().report.qualifies && Arrays.equals(m.p.shownCells(), shown) && m.flow.mode() == FillFlow.Mode.UNMET && !m.flow.changed(), "A fill that meets the requirements replaces the offer; the grid still shows the stage 1 fill");
        check(m.flow.label().equals("! Fill") && m.flow.description().contains("Open to preview"), "The status row offers the proposal beside the fill on screen");
        m.follow(next);
        // With the locks changed and the letters the same, stage 1 is not searched again; stage 2 is, because its scope changed.
        m.history.remember(m.p); m.p.lock(entry(m.p, true, size * 6)); m.flow.edited();
        check(m.p.manualCount() == size + entry(m.p, true, size * 6).cells.length, "Locking a suggested answer enters its letters");
        // The entered letters changed with that lock, so this is a new state for stage 1 as well.
        JSONObject relock = m.background();
        next = m.receive(settled(shown, report("QZ", 0, 10)));
        check(relock.getBoolean("settle") && next == FillFlow.Next.SEARCH_ON, "A lock on a suggested answer changes the entered letters: stage 1 searches again");
        m.follow(next);
        next = m.receive(answer("complete", false, shown, report("QZ", 0, 10)));
        check(next == FillFlow.Next.STAGE2, "And stage 2 follows as before");
        m.follow(next); next = m.receive(answer("no_completion_found", false, null, null)); m.follow(next);
        check(next == FillFlow.Next.DONE && m.flow.proposal() == null && m.flow.mode() == FillFlow.Mode.UNMET && Arrays.equals(m.p.shownCells(), shown), "A stage 2 that finds nothing leaves the stage 1 fill and its status");
        // Now lock the entered answer: the letters are the same, only the locks changed.
        m.p.lock(entry(m.p, true, size * 2)); m.flow.edited();
        m.background();
        next = m.receive(settled(shown, report("QZ", 0, 10)));
        check(next == FillFlow.Next.DONE && m.follow(next) == null, "With every entered letter locked nothing more can be searched: stage 2 would be the same search as stage 1");
        m.p.unlock(entry(m.p, true, size * 2)); m.flow.edited();
        m.background();
        next = m.receive(settled(shown, report("QZ", 0, 10)));
        check(next == FillFlow.Next.STAGE2, "After an unlock the letters are the same and stage 1 is not searched again, but stage 2 is: its scope changed");
        JSONObject wider = m.follow(next);
        check(wider.getJSONArray("cells").getString(mrow.cells[0]).equals(" ") && wider.getJSONArray("hints").getString(mrow.cells[0]).equals("T") && m.flow.kind() == FillRequest.Kind.STAGE2, "That stage 2 request holds the locks as they are now");

        // Even with only the locks held no fill exists: the status row says so, in the engine's words.
        Bench none = new Bench(size); Puzzle.Entry nrow = entry(none.p, true, size * 2); LockModelTest.type(none.p, nrow, LockModelTest.pad("TYPEDWORD", size));
        none.background();
        next = none.receive(proof(answer("impossible", false, null, null), nrow.number + " Across has no matching words in the selected dictionary.", nrow.number, nrow.cells));
        none.follow(next);
        String area = "No words from the selected word list fit this area. Change the blocks or locked letters there, or use a broader word list.";
        next = none.receive(proof(answer("impossible", false, null, null), area, 0, new int[] { 0, 1, size, size + 1 }).put("policyState", "not_found"));
        check(next == FillFlow.Next.DONE && none.flow.mode() == FillFlow.Mode.IMPOSSIBLE && none.flow.message().equals(area) && none.flow.trouble().equals(set(0, 1, size, size + 1)) && none.flow.proposal() == null, "A proof with only the locks held replaces the stage 1 message, and its squares are marked");
        // A stage 2 that only ran out of time leaves the stage 1 status.
        Bench out = new Bench(size); Puzzle.Entry orow = entry(out.p, true, size * 2); LockModelTest.type(out.p, orow, LockModelTest.pad("TYPEDWORD", size));
        out.background();
        out.follow(out.receive(proof(answer("impossible", false, null, null), "No word fits there.", orow.number, orow.cells)));
        next = out.receive(answer("searching", false, null, null).put("paused", true));
        check(next == FillFlow.Next.DONE && out.flow.mode() == FillFlow.Mode.IMPOSSIBLE && out.flow.message().equals("No word fits there.") && out.flow.trouble().equals(set(orow.cells)), "A stage 2 that ran out of time proves nothing and changes nothing on the status row");
        // A stage 2 fill that would change a locked letter is never offered.
        Bench bad = new Bench(size); Puzzle.Entry btop = entry(bad.p, true, 0); LockModelTest.type(bad.p, btop, "HELLO"); bad.p.lock(btop); bad.p.setManualToken(size * 3, "M");
        bad.background(); bad.follow(bad.receive(answer("no_completion_found", false, null, null)));
        String[] breaks = open(bad.p, 2); breaks[0] = "J";
        next = bad.receive(answer("complete", false, breaks, report("", 0, 9)));
        check(next == FillFlow.Next.DONE && bad.flow.proposal() == null && bad.p.suggestion == null && bad.p.fixedToken(0).equals("H") && bad.flow.mode() == FillFlow.Mode.STUCK, "A fill that changes a locked letter is ignored");
    }

    private static void requirements(int size) throws Exception {
        // The engine has proved that no fill with these letters meets the repeat rule.
        String engineText = "Locked answers repeat a word, so no fill can meet the repeat rule. Unlock one of them or allow the repeat.";
        for (boolean locked : new boolean[] { true, false }) {
            Bench t = new Bench(size); Puzzle.Entry r2 = entry(t.p, true, size * 2), r4 = entry(t.p, true, size * 4);
            String word = LockModelTest.pad("SAMEWORD", size);
            LockModelTest.type(t.p, r2, word); LockModelTest.type(t.p, r4, word);
            if (locked) { t.p.lock(r2); t.p.lock(r4); }
            String[] shown = fill(t.p, 2);
            JSONObject families = new JSONObject().put("key", word).put("answers", new JSONArray().put(new JSONObject().put("number", r2.number).put("direction", 0).put("word", word)).put(new JSONObject().put("number", r4.number).put("direction", 0).put("word", word)));
            JSONObject proved = answer("complete", false, shown, report("", 1, 3)).put("policyState", "impossible")
                .put("policyDiagnostics", new JSONArray().put(new JSONObject().put("type", "locked_repeat").put("message", engineText).put("families", new JSONArray().put(families))));
            t.background();
            FillFlow.Next next = t.receive(proved);
            check(t.flow.mode() == FillFlow.Mode.UNMET && Arrays.equals(t.p.shownCells(), shown), "The fill is shown although it misses the repeat rule");
            check(t.flow.message().equals(locked ? engineText : "Entered answers repeat a word. Change one of them or allow the repeat."), locked ? "Two locked answers that repeat a word: the engine's message is true as it stands" : "Two entered answers that are not locked: the message does not call them locked");
            check(next == (locked ? FillFlow.Next.DONE : FillFlow.Next.STAGE2), locked ? "Nothing else can be searched while both answers are locked" : "Stage 2 may replace one of the repeated answers");
            check(FillFlow.lockedRepeat(t.p, proved.getJSONArray("policyDiagnostics").getJSONObject(0)) == locked, "The puzzle's own locks decide the wording");
        }
        Bench t = new Bench(size); String[] shown = fill(t.p, 2);
        t.background();
        t.receive(answer("complete", false, shown, report("QZ", 0, 3)).put("policyState", "impossible").put("policyDiagnostics", new JSONArray().put(new JSONObject().put("type", "pangram_impossible").put("message", "No fill of this grid can hold every letter with these words."))));
        check(t.flow.message().equals("No fill of this grid can hold every letter with these words.") && t.flow.mode() == FillFlow.Mode.UNMET && t.flow.trouble().isEmpty(), "A proof about the pangram is shown in the engine's words, with the fill");
        t.background();
        t.receive(settled(shown, report("QZ", 0, 3)).put("policyState", "not_found"));
        check(t.flow.message().isEmpty(), "Without a proof there is no message: the indicators already say what is missing");
    }

    private static void newFill(int size) throws Exception {
        Bench t = new Bench(size); Puzzle.Entry top = entry(t.p, true, 0), row = entry(t.p, true, size * 2);
        LockModelTest.type(t.p, top, "HELLO"); t.p.lock(top); LockModelTest.type(t.p, row, LockModelTest.pad("TYPEDWORD", size));
        String[] onScreen = fill(t.p, 1); t.p.setWitness(onScreen); Puzzle before = t.p.copy();
        JSONObject command = t.explicit(FillRequest.Kind.NEW_FILL);
        check(command.getBoolean("reroll") && Arrays.equals(strings(command.getJSONArray("cells")), t.p.hardCells()) && !command.has("hints") && t.flow.kind() == FillRequest.Kind.NEW_FILL && t.flow.busy() && t.flow.label().equals("New fill…"), "New fill holds only the locks and ignores the fill on screen");
        check(t.receive(answer("searching", true, null, null)) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), onScreen) && Arrays.equals(t.p.cells(), before.cells()) && t.history.undoSteps() == 0 && !t.flow.changed(), "Nothing on screen changes until a checked fill arrives");
        String[] y = open(t.p, 2), z = open(t.p, 3);
        check(t.receive(answer("searching", true, y, report("Q", 0, 2))) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), y) && t.history.undoSteps() == 1 && t.flow.applied() && t.flow.changed(), "The first checked fill is applied as one Undo step");
        check(t.p.locked(entry(t.p, true, 0)) && t.p.fixedToken(0).equals("H") && t.p.manual[row.cells[0]] == (y[row.cells[0]].equals("T") ? 'T' : ' '), "Locked letters stay; an entered letter that differs is replaced and becomes a suggestion");
        // A later improvement is applied to the letters as they were before the search, not to what
        // an earlier improvement left behind: the result never depends on the fills shown on the way.
        String typedRow = LockModelTest.pad("TYPEDWORD", size);
        check(t.p.enteredWord(row) == null, "The first fill replaced an entered letter of the typed answer");
        String[] agrees = y.clone(); for (int k = 0; k < row.cells.length; k++) agrees[row.cells[k]] = typedRow.substring(k, k + 1);
        check(t.receive(answer("searching", true, agrees, report("Q", 0, 3))) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), agrees) && typedRow.equals(t.p.enteredWord(row)) && t.history.undoSteps() == 1, "A better fill that agrees with an entered letter the first fill replaced leaves that letter entered");
        FillFlow.Next next = t.receive(answer("complete", false, z, report("", 0, 4)));
        check(next == FillFlow.Next.DONE && Arrays.equals(t.p.shownCells(), z) && t.history.undoSteps() == 1 && t.flow.mode() == FillFlow.Mode.FILL && t.flow.label().equals("✓ Fill") && t.flow.message().isEmpty(), "A later improvement of the same search joins that one step");
        for (int k = 0; k < row.cells.length; k++) check((t.p.manual[row.cells[k]] != ' ') == z[row.cells[k]].equals(typedRow.substring(k, k + 1)), "After the last fill exactly the entered letters it agrees with are entered");
        check(t.follow(next) == null && t.flow.rested(t.p, t.options), "The applied fill is the constructor's choice: the background will only check it");
        Puzzle undone = t.history.restore(t.p, false);
        check(Arrays.equals(undone.cells(), before.cells()) && Arrays.equals(undone.shownCells(), onScreen) && undone.locked(entry(undone, true, 0)), "One Undo restores the letters and the fill that were on screen");

        // Nothing found: nothing changes and no Undo step is taken.
        Bench n = new Bench(size); n.p.setWitness(fill(n.p, 1)); String[] stays = n.p.shownCells();
        n.explicit(FillRequest.Kind.NEW_FILL);
        next = n.receive(answer("no_completion_found", false, null, null));
        check(next == FillFlow.Next.DONE && Arrays.equals(n.p.shownCells(), stays) && n.history.undoSteps() == 0 && !n.flow.applied() && n.flow.message().equals("No other fill found.") && n.flow.mode() == FillFlow.Mode.FILL, "When New fill finds nothing, the fill on screen stays and no Undo step is taken");
        check(n.follow(next) == null && !n.flow.rested(n.p, n.options), "A search that applied nothing does not mark the state as searched");
        // The same fill again, or a fill that conflicts with a lock, is not applied.
        n.explicit(FillRequest.Kind.NEW_FILL);
        next = n.receive(answer("complete", false, stays, report("", 0, 4)));
        check(next == FillFlow.Next.DONE && n.history.undoSteps() == 0 && n.flow.message().equals("No other fill found."), "The fill already on screen is not applied again");
        // A proof with only the locks held: the message says so, and the fill on screen is not called into question.
        n.explicit(FillRequest.Kind.NEW_FILL);
        next = n.receive(proof(answer("impossible", false, null, null), "No word fits 3 Down with the locked letters around it.", 3, new int[] { 2, size + 2 }));
        check(next == FillFlow.Next.DONE && n.flow.message().equals("No word fits 3 Down with the locked letters around it.") && n.flow.trouble().equals(set(2, size + 2)) && n.flow.mode() == FillFlow.Mode.FILL && Arrays.equals(n.p.shownCells(), stays), "A proof found by New fill is reported in the engine's words; the fill on screen stays");
        n.explicit(FillRequest.Kind.NEW_FILL);
        next = n.receive(new JSONObject().put("state", "error").put("message", "The fill search stopped unexpectedly. Your entries are saved."));
        check(next == FillFlow.Next.DONE && n.flow.message().equals("The fill search stopped unexpectedly. Your entries are saved.") && Arrays.equals(n.p.shownCells(), stays), "An engine failure during New fill is reported and changes nothing");

        // New fill on a grid without a fill: the first fill is applied; a failure is shown as the state.
        Bench e = new Bench(size);
        e.explicit(FillRequest.Kind.NEW_FILL);
        check(e.receive(answer("searching", true, null, null)) == FillFlow.Next.WAIT && e.flow.label().equals("New fill…"), "New fill runs on an empty grid too");
        next = e.receive(answer("searching", false, null, null).put("paused", true));
        check(next == FillFlow.Next.DONE && e.flow.mode() == FillFlow.Mode.STUCK && e.flow.label().equals("? No fill yet") && e.history.undoSteps() == 0, "Out of time without a fill: said plainly, and not as a proof");
    }

    private static void deep(int size) throws Exception {
        Bench t = new Bench(size); Puzzle.Entry row = entry(t.p, true, size * 2); LockModelTest.type(t.p, row, LockModelTest.pad("TYPEDWORD", size));
        String[] onScreen = fill(t.p, 1); t.p.setWitness(onScreen); Puzzle before = t.p.copy();
        JSONObject probe = t.explicit(FillRequest.Kind.DEEP);
        check(probe.getBoolean("settle") && probe.getJSONObject("policy").getString("intensity").equals("deep") && Arrays.equals(strings(probe.getJSONArray("cells")), t.p.hardCells()) && Arrays.equals(strings(probe.getJSONArray("hints")), onScreen), "Deep search first has the fill on screen measured with only the locks held");
        FillFlow.Next next = t.receive(settled(onScreen, report("QZ", 0, 5)));
        check(next == FillFlow.Next.SEARCH_ON && Arrays.equals(t.p.shownCells(), onScreen) && t.history.undoSteps() == 0 && !t.flow.changed(), "The measurement changes nothing");
        JSONObject search = t.follow(next);
        check(!search.has("settle") && search.getJSONObject("policy").getLong("budgetMs") == FillSettings.deepSeconds(size) * 1000L && t.flow.busy() && t.flow.kind() == FillRequest.Kind.DEEP, "Then the search runs with the Deep allowance");
        check(t.receive(answer("searching", true, open(t.p, 2), report("QZX", 0, 9))) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), onScreen) && t.history.undoSteps() == 0, "A fill that is worse than the one on screen is not applied");
        check(t.flow.label().equals("Deep 1:05") && t.flow.description().contains("Deep search running, 1:05 of 3:00"), "Elapsed time is shown while Deep search runs");
        String[] better = open(t.p, 3), best = open(t.p, 4);
        check(t.receive(answer("searching", true, better, report("Q", 0, 1))) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), better) && t.history.undoSteps() == 1 && t.flow.applied(), "A better fill is applied, as one Undo step");
        check(t.receive(answer("searching", true, open(t.p, 5), report("Q", 0, 0.5))) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), better), "A later fill that ranks lower than the best so far is not applied");
        next = t.receive(answer("complete", false, best, report("", 0, 2)));
        check(next == FillFlow.Next.DONE && Arrays.equals(t.p.shownCells(), best) && t.history.undoSteps() == 1 && t.flow.mode() == FillFlow.Mode.FILL && !t.flow.busy() && t.flow.label().equals("✓ Fill"), "The best fill so far stays on screen; the whole search is one Undo step");
        check(t.follow(next) == null && t.flow.rested(t.p, t.options), "It is the constructor's choice afterwards");
        check(Arrays.equals(t.history.restore(t.p, false).shownCells(), onScreen), "One Undo restores the fill from before the Deep search");

        // Stop: the best fill so far stays.
        Bench s = new Bench(size); s.p.setWitness(fill(s.p, 1));
        s.explicit(FillRequest.Kind.DEEP); s.follow(s.receive(settled(s.p.shownCells(), report("QZ", 0, 5))));
        String[] found = open(s.p, 7);
        s.receive(answer("searching", true, found, report("Z", 0, 1)));
        s.flow.stop(s.p);
        check(!s.flow.busy() && s.flow.applied() && Arrays.equals(s.p.shownCells(), found) && s.flow.mode() == FillFlow.Mode.UNMET && s.history.undoSteps() == 1 && s.flow.label().equals("! Fill"), "Stop keeps the best fill found so far, with its one Undo step");
        s.flow.choose(); JSONObject after = s.background();
        FillFlow.Next rest = s.receive(settled(found, report("Z", 0, 1)));
        check(after.getBoolean("settle") && rest == FillFlow.Next.DONE && s.follow(rest) == null, "After Stop the background only checks that fill");
        // Deep search found nothing better.
        Bench n = new Bench(size); n.p.setWitness(fill(n.p, 1)); String[] stays = n.p.shownCells();
        n.explicit(FillRequest.Kind.DEEP); n.follow(n.receive(settled(stays, report("", 0, 5))));
        next = n.receive(answer("complete", false, open(n.p, 2), report("", 0, 4)));
        check(next == FillFlow.Next.DONE && Arrays.equals(n.p.shownCells(), stays) && n.history.undoSteps() == 0 && n.flow.message().equals("No other fill found.") && !n.flow.rested(n.p, n.options), "A Deep search that finds nothing better changes nothing");
        // Deep search with no fill on screen: the engine cannot settle and searches at once.
        Bench e = new Bench(size);
        e.explicit(FillRequest.Kind.DEEP);
        check(e.receive(answer("searching", true, null, null)) == FillFlow.Next.WAIT && e.flow.mode() == FillFlow.Mode.SEARCHING && e.flow.label().equals("Deep 1:05"), "Deep search on a grid without a fill searches at once");
        String[] first = open(e.p, 1);
        check(e.receive(answer("searching", true, first, report("QZ", 0, 1))) == FillFlow.Next.WAIT && Arrays.equals(e.p.shownCells(), first) && e.history.undoSteps() == 1, "Its first fill is applied");
        check(FillFlow.clock(0).equals("0:00") && FillFlow.clock(65000).equals("1:05") && FillFlow.clock(300000).equals("5:00") && FillFlow.clock(-5).equals("0:00"), "Minutes and seconds");
    }

    private static void others(int size) throws Exception {
        // The state in three lengths: the row shows the longest that fits, down to the symbol alone.
        Bench w = new Bench(size);
        check(w.flow.label(2).equals("Searching…") && w.flow.label(1).equals("…") && w.flow.label(0).equals("…") && w.flow.label().equals(w.flow.label(2)), "Searching, in three lengths");
        w.background(); String[] shownFill = fill(w.p, 1);
        w.receive(answer("searching", true, shownFill, report("", 0, 1)));
        check(w.flow.label(2).equals("✓ Fill…") && w.flow.label(1).equals("✓ Fill…") && w.flow.label(0).equals("✓…"), "A fill on screen while the search runs on");
        w.receive(answer("complete", false, shownFill, report("", 0, 1)));
        check(w.flow.label(2).equals("✓ Fill") && w.flow.label(0).equals("✓"), "A checked fill");
        w.explicit(FillRequest.Kind.NEW_FILL);
        check(w.flow.label(2).equals("New fill…") && w.flow.label(1).equals("New…") && w.flow.label(0).equals("…"), "New fill running");
        w.explicit(FillRequest.Kind.DEEP); w.receive(answer("searching", true, null, null));
        check(w.flow.label(2).equals("Deep 1:05") && w.flow.label(1).equals("1:05") && w.flow.label(0).equals("1:05"), "Deep search keeps its clock at every length");
        Bench u = new Bench(size); u.background(); u.receive(answer("complete", false, fill(u.p, 1), report("QZ", 0, 1)));
        check(u.flow.label(2).equals("! Fill") && u.flow.label(1).equals("! Fill") && u.flow.label(0).equals("!"), "A fill that misses a requirement");
        Bench v = new Bench(size); v.background(); v.receive(answer("no_completion_found", false, null, null));
        check(v.flow.label(2).equals("? No fill yet") && v.flow.label(1).equals("? No fill") && v.flow.label(0).equals("?"), "Out of time");
        v.background(); v.receive(proof(answer("impossible", false, null, null), "No word fits there.", 1, new int[] { 0 }));
        check(v.flow.label(2).equals("× No fill") && v.flow.label(1).equals("× No fill") && v.flow.label(0).equals("×"), "A proof");
        v.flow.invalid("An answer is too short.");
        check(v.flow.label(2).equals("! Grid") && v.flow.label(0).equals("!"), "A grid that needs adjusting");
        // Alternatives: a search of its own that never changes the grid; a proposal on offer survives it.
        Bench t = new Bench(size); t.p.setWitness(fill(t.p, 1)); String[] stays = t.p.shownCells();
        JSONObject command = t.explicit(FillRequest.Kind.ALTERNATIVES);
        check(Arrays.equals(strings(command.getJSONArray("cells")), t.p.hardCells()) && !command.has("reroll") && !command.has("settle") && t.flow.busy(), "The alternatives search holds only the locks");
        check(t.receive(answer("searching", true, open(t.p, 2), report("", 0, 3)).put("alternativesCount", 2)) == FillFlow.Next.WAIT && Arrays.equals(t.p.shownCells(), stays) && t.flow.alternatives() == 2, "Its fills are counted, not applied");
        FillFlow.Next next = t.receive(answer("complete", false, open(t.p, 3), report("", 0, 4)).put("alternativesCount", 5));
        check(next == FillFlow.Next.DONE && Arrays.equals(t.p.shownCells(), stays) && t.history.undoSteps() == 0 && t.flow.alternatives() == 5 && !t.flow.busy() && t.follow(next) == null && !t.flow.rested(t.p, t.options), "When it ends nothing has changed and nothing is marked as searched");

        // Legacy / fast: the 0.4.1 search sends no report; the flow still shows, proposes and never settles.
        Bench l = new Bench(size); l.settings = FillSettings.from(LockModelTest.LEGACY);
        Puzzle.Entry row = entry(l.p, true, size * 2); LockModelTest.type(l.p, row, LockModelTest.pad("TYPEDWORD", size));
        JSONObject first = l.background();
        check(!first.has("settle") && !first.has("policy") && !first.has("solver") && first.has("reroll") && !first.getBoolean("reroll"), "Legacy / fast background fill is the 0.4.1 command");
        String[] a = fill(l.p, 1);
        check(l.receive(legacy("searching", true, null)) == FillFlow.Next.WAIT && l.receive(legacy("searching", true, a)) == FillFlow.Next.WAIT && Arrays.equals(l.p.shownCells(), a) && l.flow.shown() == null && l.flow.mode() == FillFlow.Mode.FILL, "Its fill is shown; there is no report to read");
        next = l.receive(legacy("searching", false, a).put("paused", true));
        check(next == FillFlow.Next.DONE && l.flow.label().equals("✓ Fill") && l.follow(next) == null, "The controller's limit ends it with the fill on screen");
        Bench l2 = new Bench(size); l2.settings = FillSettings.from(LockModelTest.LEGACY); LockModelTest.type(l2.p, entry(l2.p, true, size * 2), LockModelTest.pad("TYPEDWORD", size));
        l2.background();
        next = l2.receive(legacy("searching", false, null).put("paused", true));
        check(next == FillFlow.Next.STAGE2 && l2.flow.mode() == FillFlow.Mode.STUCK, "Without a fill the second stage runs on the legacy path too");
        JSONObject second = l2.follow(next);
        check(!second.has("policy") && !second.has("hints") && Arrays.equals(strings(second.getJSONArray("cells")), l2.p.hardCells()) && !second.getBoolean("reroll"), "It is the 0.4.1 command with only the locks held");
        next = l2.receive(legacy("complete", false, open(l2.p, 3)));
        check(next == FillFlow.Next.DONE && l2.flow.proposal() != null && l2.flow.proposal().report == null && l2.p.suggestion == null && l2.flow.proposal().summary().isEmpty(), "Its fill is a proposal as well, without a report");

        // The grid itself needs adjusting: no request goes out.
        Bench g = new Bench(size); g.p.setWitness(fill(g.p, 1));
        g.flow.invalid("3 Across has fewer than three squares. Adjust the blocks.");
        check(g.flow.mode() == FillFlow.Mode.INVALID && g.flow.label().equals("! Grid") && g.flow.message().startsWith("3 Across") && !g.flow.busy() && g.flow.shown() == null && g.flow.description().equals("The grid needs adjusting."), "A structural problem is a state of its own");
        // The engine reports an invalid grid or fails.
        Bench x = new Bench(size);
        x.background();
        next = x.receive(answer("invalid_grid", false, null, null).put("diagnostics", new JSONArray().put(new JSONObject().put("type", "short_slot").put("message", "An answer is too short.").put("cells", new JSONArray().put(1).put(2)))));
        check(next == FillFlow.Next.DONE && x.flow.mode() == FillFlow.Mode.INVALID && x.flow.message().equals("An answer is too short.") && x.flow.trouble().equals(set(1, 2)), "The engine's own grid check is shown the same way");
        x.background();
        next = x.receive(new JSONObject().put("state", "error").put("message", "The offline filler could not start."));
        check(next == FillFlow.Next.DONE && x.flow.mode() == FillFlow.Mode.ERROR && x.flow.label().equals("! Engine") && x.flow.message().equals("The offline filler could not start.") && x.follow(next) == null && !x.flow.rested(x.p, x.options), "An engine failure is shown and the state is not marked as searched");
        // A new puzzle: nothing of the old one stays.
        x.flow.reset();
        check(x.flow.mode() == FillFlow.Mode.SEARCHING && x.flow.message().isEmpty() && x.flow.proposal() == null && x.flow.shown() == null && !x.flow.busy(), "Opening another puzzle clears the flow");
    }

    // ----- part two: the scenes, run against the real engine (live or recorded) -----

    /** The engine as the construction screen meets it. */
    interface Engine {
        /**
         * Every answer the controller delivers for one start command, in order. stopAfterMs: the
         * constructor stops the search after about this long; 0 lets it end by itself.
         */
        List<JSONObject> answers(JSONObject command, long stopAfterMs) throws Exception;
        /** A read-only question about the search that ran last (alternatives, candidates). */
        JSONObject ask(JSONObject question) throws Exception;
    }

    /**
     * The fill part of the construction screen, line for line as MainActivity runs it (requestFill,
     * explicitSearch, receive, stopSearch, changed, refreshed, previewFill's Apply, restoreHistory).
     * A change there is repeated here.
     */
    static final class Desk {
        Puzzle puzzle;
        final EditHistory edits = new EditHistory();
        final FillFlow flow = new FillFlow();
        final FillSettings settings;
        final WordRatings ratings;
        final Engine engine;
        final List<JSONObject> sent = new ArrayList<>();
        /** The first answer to the last request: what the screen showed at once. */
        JSONObject firstAnswer;
        /** True when the last New fill or Deep search applied a fill (the flow forgets it when the next request starts). */
        boolean applied;
        /** The first answer of the last request, or of the stage that followed it, that was a proof of no fill. */
        JSONObject proof;
        final FillFlow.Options options;

        Desk(Engine engine, FillSettings settings, WordRatings ratings, Puzzle puzzle) {
            this.engine = engine; this.settings = settings; this.ratings = ratings; this.puzzle = puzzle;
            options = kind -> kind == FillRequest.Kind.DEEP ? settings.deepOptions(this.puzzle, ratings) : settings.engineOptions(this.puzzle, ratings);
        }

        void requestFill() throws Exception {
            String structural = puzzle.structuralIssue();
            if (structural != null) { puzzle.suggestion = null; flow.invalid(structural); return; }
            run(flow.background(puzzle, options), 0);
        }
        void explicit(FillRequest.Kind kind, long stopAfterMs) throws Exception { applied = false; run(flow.explicit(puzzle, options, kind), stopAfterMs); }
        private void run(JSONObject command, long stopAfterMs) throws Exception {
            firstAnswer = null; proof = null;
            while (command != null) {
                sent.add(command);
                FillFlow.Next next = FillFlow.Next.WAIT;
                for (JSONObject answer : engine.answers(command, stopAfterMs)) {
                    if (firstAnswer == null) firstAnswer = answer;
                    if (proof == null && "impossible".equals(answer.optString("state"))) proof = answer;
                    next = flow.receive(puzzle, answer, edits);
                    if (next != FillFlow.Next.WAIT) break;
                }
                if (flow.kind() == FillRequest.Kind.NEW_FILL || flow.kind() == FillRequest.Kind.DEEP) applied = flow.applied();
                if (next == FillFlow.Next.WAIT) {
                    // stopSearch(): the constructor stopped it.
                    flow.stop(puzzle); if (flow.applied()) flow.choose();
                    command = flow.background(puzzle, options); stopAfterMs = 0;
                } else command = flow.follow(puzzle, options, next);
            }
        }
        void changed() throws Exception { puzzle.suggestion = null; puzzle.reviveEntered(); refreshed(); }
        void refreshed() throws Exception { flow.edited(); requestFill(); }
        void enter(int[] cells, String... tokens) throws Exception { edits.remember(puzzle); for (int k = 0; k < tokens.length; k++) puzzle.setManualToken(cells[k], tokens[k]); changed(); }
        void keep(Puzzle.Entry e) throws Exception { edits.remember(puzzle); puzzle.keep(e); refreshed(); }
        void lock(Puzzle.Entry e) throws Exception { edits.remember(puzzle); puzzle.lock(e); refreshed(); }
        void unlock(Puzzle.Entry e) throws Exception { edits.remember(puzzle); puzzle.unlock(e); refreshed(); }
        void delete(Puzzle.Entry e) throws Exception { edits.remember(puzzle); if (puzzle.deleteWord(e) == 0) { refreshed(); return; } changed(); }
        boolean undo(boolean forward) throws Exception { Puzzle previous = edits.restore(puzzle, forward); if (previous == null) return false; previous.legacyBans.clear(); puzzle = previous; refreshed(); return true; }
        void apply(FillProposal fill) throws Exception { edits.remember(puzzle); fill.apply(puzzle); flow.choose(); refreshed(); }
        /** listAlternatives(): the checked fills of the search that just ran, as proposals against the grid on screen. */
        List<FillProposal> alternatives() throws Exception {
            explicit(FillRequest.Kind.ALTERNATIVES, 0);
            JSONArray list = engine.ask(FillRequest.alternatives()).optJSONArray("alternatives");
            List<FillProposal> fills = new ArrayList<>();
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject a = list.optJSONObject(i); String[] cells = a == null ? null : FillRequest.solution(a);
                if (cells == null || !puzzle.acceptsFill(cells) || Arrays.equals(cells, puzzle.shownCells())) continue;
                fills.add(new FillProposal(puzzle, cells, FillReport.of(a.optJSONObject("policy"))));
            }
            return fills;
        }
    }

    /** What a run of the scenes reports, one line per scene. */
    interface Log { void line(String text); }

    static Puzzle layout(String[] rows) {
        int size = rows.length; Puzzle p = new Puzzle(size); p.symmetry = false;
        for (int i = 0; i < size * size; i++) p.blocks[i] = rows[i / size].charAt(i % size) == '#';
        return p;
    }
    static int open(Puzzle p) { int n = 0; for (boolean b : p.blocks) if (!b) n++; return n; }
    static boolean holds(JSONObject command, String[] cells) { return Arrays.equals(strings(command.getJSONArray("cells")), cells); }
    static String words(Puzzle p, List<Puzzle.Entry> entries) { StringBuilder s = new StringBuilder(); for (Puzzle.Entry e : entries) s.append(s.length() > 0 ? " " : "").append(p.displayedWord(e)); return s.toString(); }
    static Puzzle.Entry longest(Puzzle p, boolean across, int from) {
        Puzzle.Entry best = null;
        for (Puzzle.Entry e : p.entries()) if (e.across == across && e.cells[0] >= from && (best == null || e.cells.length > best.cells.length)) best = e;
        return best;
    }

    /**
     * The scenes: background fill, settle, typing, Keep word, the padlock, New fill with Undo and
     * Redo, entered letters that cannot be completed and the stage 2 proposal, Delete word, a
     * locked grid that has no fill, alternatives, Deep search with Stop, the Words list,
     * Legacy / fast, and (with knotRows) entered letters that only the search itself can prove
     * impossible. Every check holds for any correct engine; what the engine found is logged.
     */
    static void scenes(Engine engine, String[] rows, String[] conflictRows, String[] knotRows, Map<String, Object> prefs, List<String> excluded, Log log) throws Exception {
        scenes(engine, rows, conflictRows, knotRows, prefs, excluded, log, null);
    }
    static void scenes(Engine engine, String[] rows, String[] conflictRows, String[] knotRows, Map<String,Object> prefs, List<String> excluded, Log log, String[] legacyStarter) throws Exception {
        FillSettings settings = FillSettings.from(prefs);
        // The Excluded ratings of a fresh install are the default exclusions.
        WordRatings ratings = new WordRatings(null, null, excluded);
        Puzzle start = layout(rows); start.setProfile(Puzzle.DEFAULT_PROFILE);
        int size = start.size;
        Desk d = new Desk(engine, settings, ratings, start);

        // 1. An empty grid: background fill.
        d.requestFill();
        JSONObject first = d.sent.get(0);
        check(first.getBoolean("settle") && first.getInt("solver") == 2 && Puzzle.CURATED.equals(first.optString("profile")) && holds(first, d.puzzle.cells()), "Scene 1: stage 1 of a fresh puzzle is a Curated solver 2 request with settle");
        check(d.puzzle.suggestion != null && !d.flow.busy() && d.flow.shown() != null && (d.flow.mode() == FillFlow.Mode.FILL || d.flow.mode() == FillFlow.Mode.UNMET), "Scene 1: the engine filled the empty grid");
        check(d.puzzle.manualCount() == 0 && d.edits.undoSteps() == 0 && d.puzzle.lockTokens.isEmpty() && d.flow.proposal() == null, "Scene 1: background fill enters nothing, locks nothing and takes no Undo step");
        FillReport report = d.flow.shown();
        check(report.covered >= 1 && report.covered <= 26 && report.covered == 26 - report.missing.size() && report.counts.length == 26 && report.pangramChecked() && report.repeatsChecked() && report.qualifies == (report.missing.isEmpty() && report.strict.isEmpty()), "Scene 1: the real report is read: letters covered, missing letters, repeat families, qualifies");
        int letters = 0; for (int count : report.counts) letters += count;
        check(letters == open(d.puzzle) && Arrays.equals(FillReport.letters(d.puzzle.shownCells()).counts, report.counts), "Scene 1: the engine's letter counts are the letters on screen");
        boolean qualified = report.qualifies; String[] firstFill = d.puzzle.shownCells();
        log.line("1 background fill: " + d.flow.label() + ", pangram " + report.pangramCount() + (report.missing.isEmpty() ? "" : " missing " + report.missingLetters()) + ", repeats " + report.strict.size() + " clear " + report.advisory.size() + " to review, requests " + d.sent.size());

        // 2. The same state again: the engine settles, nothing is searched.
        int sent = d.sent.size();
        d.requestFill();
        check(d.sent.size() == sent + 1 && d.sent.get(sent).getBoolean("settle") && FillRequest.settled(d.firstAnswer) && Arrays.equals(d.puzzle.shownCells(), firstFill), "Scene 2: coming back to the grid sends one settle request and the engine keeps the fill exactly");
        log.line("2 same state again: settled, " + d.flow.label());

        // 3. Typing the letter the fill already shows: the fill comes straight back.
        Puzzle.Entry across = longest(d.puzzle, true, 0); int cell = across.cells[0]; String same = firstFill[cell];
        sent = d.sent.size();
        d.enter(new int[] { cell }, same);
        check(FillRequest.settled(d.firstAnswer) && d.puzzle.suggestion != null && d.puzzle.fixedToken(cell).equals(same) && d.puzzle.manualCount() == 1 && d.edits.undoSteps() == 1, "Scene 3: typing the letter already shown settles at once");
        if (qualified) check(d.sent.size() == sent + 1 && Arrays.equals(d.puzzle.shownCells(), firstFill), "Scene 3: a fill that meets the requirements stays exactly as it was");
        check(d.sent.get(sent).getJSONArray("cells").getString(cell).equals(same) && d.sent.get(sent).getJSONArray("hints").getString(cell).equals(same), "Scene 3: the typed letter is held by stage 1");
        log.line("3 typed the shown letter " + same + ": " + d.flow.label() + ", requests " + (d.sent.size() - sent));

        // 4. Typing a different letter: stage 1 searches around it; whatever it finds agrees with the entered letters.
        int other = across.cells[1]; String typed = d.puzzle.shownCells()[other].equals("S") ? "T" : "S";
        sent = d.sent.size();
        d.enter(new int[] { other }, typed);
        check(!FillRequest.settled(d.firstAnswer) && d.puzzle.fixedToken(other).equals(typed) && d.puzzle.fixedToken(cell).equals(same) && d.puzzle.manualCount() == 2, "Scene 4: a different letter cannot settle; the entered letters stay");
        check(d.puzzle.suggestion == null || d.puzzle.acceptsWitness(d.puzzle.shownCells()) && d.puzzle.shownCells()[other].equals(typed), "Scene 4: a fill shown by stage 1 holds every entered letter");
        log.line("4 typed " + typed + " next to it: " + d.flow.label() + (d.flow.proposal() != null ? ", " + d.flow.proposal().indicator() : "") + ", requests " + (d.sent.size() - sent));
        // Back to the fill before that letter.
        check(d.undo(false) && d.puzzle.manualCount() == 1 && d.puzzle.suggestion != null, "Scene 4: Undo removes the letter and brings back the fill that was on screen");
        String[] base = d.puzzle.shownCells();

        // 5. Keep word, then the padlock.
        Puzzle.Entry down = longest(d.puzzle, false, 0); String word = d.puzzle.displayedWord(down);
        boolean baseQualified = d.flow.shown() != null && d.flow.shown().qualifies;
        d.keep(down);
        check(word.equals(d.puzzle.enteredWord(down)) && d.puzzle.acceptedWords.contains(word) && d.puzzle.lockTokens.isEmpty() && !d.puzzle.locked(down) && Arrays.equals(d.puzzle.hardCells(), layout(rows).hardCells()), "Scene 5: Keep word enters the letters and never locks: nothing is hard");
        check(FillRequest.settled(d.firstAnswer) && d.puzzle.suggestion != null && (!baseQualified || Arrays.equals(d.puzzle.shownCells(), base)), "Scene 5: after Keep word the engine keeps the fill on screen");
        sent = d.sent.size();
        d.lock(down);
        check(d.puzzle.locked(down) && d.puzzle.hardCells()[down.cells[0]].equals(word.substring(0, 1)) && d.puzzle.suggestion != null, "Scene 5: the padlock locks the answer; the fill stays on screen");
        check(d.sent.get(sent).getBoolean("settle") && FillRequest.settled(d.firstAnswer) && holds(d.sent.get(sent), d.puzzle.cells()) && (!baseQualified || d.sent.size() == sent + 1 && Arrays.equals(d.puzzle.shownCells(), base)), "Scene 5: a lock change is checked by one settle request and searches nothing");
        log.line("5 kept and locked " + down.label() + " " + word + ": " + d.flow.label());

        // 6. New fill: only the lock holds; one Undo step; Undo and Redo.
        String[] beforeNew = d.puzzle.shownCells(); String[] enteredBefore = d.puzzle.cells(); int steps = d.edits.undoSteps();
        sent = d.sent.size();
        d.explicit(FillRequest.Kind.NEW_FILL, 0);
        JSONObject fresh = d.sent.get(sent);
        check(fresh.getBoolean("reroll") && !fresh.has("hints") && !fresh.has("settle") && fresh.getJSONArray("cells").getString(down.cells[0]).equals(word.substring(0, 1)) && fresh.getJSONArray("cells").getString(cell).equals(" "), "Scene 6: New fill holds the locked answer and not the other entered letter");
        check(word.equals(d.puzzle.displayedWord(down)) && d.puzzle.locked(down), "Scene 6: the locked answer is untouched");
        boolean appliedNew = d.applied; String foundNothing = d.flow.message();
        if (appliedNew) {
            check(d.edits.undoSteps() == steps + 1 && !Arrays.equals(d.puzzle.shownCells(), beforeNew) && d.puzzle.acceptsFill(d.puzzle.shownCells()), "Scene 6: the new fill is one Undo step");
            String[] newFill = d.puzzle.shownCells();
            check(d.undo(false) && Arrays.equals(d.puzzle.cells(), enteredBefore) && d.puzzle.locked(down), "Scene 6: Undo restores the entered letters and the lock");
            check(d.undo(true) && d.puzzle.locked(down) && d.puzzle.acceptsFill(newFill), "Scene 6: Redo applies it again");
        } else check(Arrays.equals(d.puzzle.shownCells(), beforeNew) && d.edits.undoSteps() == steps && !foundNothing.isEmpty(), "Scene 6: nothing found, nothing changed, and the row says so");
        log.line("6 New fill: " + (appliedNew ? "a different fill applied as one Undo step" : "nothing found (" + foundNothing + ")") + ", " + d.flow.label());

        // 7. Entered letters that no word can complete: a proof with squares in stage 1, a proposal from stage 2.
        Puzzle.Entry stuck = null;
        for (Puzzle.Entry e : d.puzzle.entries()) if (e.across && e.cells.length >= 5 && d.puzzle.locksAt(e.cells[0]).isEmpty() && d.puzzle.locksAt(e.cells[1]).isEmpty() && d.puzzle.locksAt(e.cells[2]).isEmpty() && d.puzzle.locksAt(e.cells[3]).isEmpty()) { stuck = e; break; }
        check(stuck != null, "Scene 7: the layout has an answer of five squares that no lock touches");
        sent = d.sent.size();
        d.enter(new int[] { stuck.cells[0], stuck.cells[1], stuck.cells[2], stuck.cells[3] }, "Q", "J", "X", "Z");
        Puzzle typedState = d.puzzle.copy();
        JSONObject stageOne = d.sent.get(sent);
        check(stageOne.getJSONArray("cells").getString(stuck.cells[0]).equals("Q") && "impossible".equals(d.firstAnswer.optString("state")), "Scene 7: stage 1 holds the entered letters and the engine proves that nothing fits");
        check(d.sent.size() == sent + 2 && holds(d.sent.get(sent + 1), d.puzzle.hardCells()) && d.sent.get(sent + 1).getJSONArray("cells").getString(stuck.cells[0]).equals(" ") && d.sent.get(sent + 1).getJSONArray("hints").getString(stuck.cells[0]).equals("Q"), "Scene 7: stage 2 follows with only the lock held and the entered letters as hints");
        check(d.puzzle.suggestion == null && d.flow.mode() == FillFlow.Mode.IMPOSSIBLE && !d.flow.message().isEmpty() && !d.flow.message().contains("locked letters") && d.flow.trouble().containsAll(set(stuck.cells[0], stuck.cells[1], stuck.cells[2], stuck.cells[3])), "Scene 7: the status row shows the proof and marks its squares");
        check(Arrays.equals(d.puzzle.cells(), typedState.cells()) && d.puzzle.fixedToken(stuck.cells[0]).equals("Q"), "Scene 7: nothing the constructor entered was changed");
        FillProposal offer = d.flow.proposal();
        log.line("7 typed QJXZ in " + stuck.label() + ": " + d.flow.label() + " \"" + d.flow.message() + "\", squares " + d.flow.trouble().size() + ", " + (offer == null ? "no proposal" : offer.indicator()));
        check(offer != null && offer.enteredAnswers >= 1 && !offer.replacedCells.isEmpty() && !offer.stale(d.puzzle) && offer.report != null, "Scene 7: stage 2 offers a fill that replaces entered letters");
        // An edit ends it.
        int extra = -1; for (int i = 0; i < d.puzzle.manual.length; i++) if (!d.puzzle.blocks[i] && d.puzzle.manual[i] == ' ' && d.puzzle.locksAt(i).isEmpty() && !stuck.contains(i)) { extra = i; break; }
        d.enter(new int[] { extra }, offer.values[extra]);
        check(offer.stale(d.puzzle) && LockModelTest.refuses(() -> offer.apply(d.puzzle), IllegalStateException.class) && d.flow.proposal() != offer, "Scene 7: after an edit the old proposal is stale and refused");
        FillProposal again = d.flow.proposal();
        check(again != null, "Scene 7: the search after the edit offers a proposal of its own");
        // Apply: the constructor's choice, one Undo step, then only a check.
        steps = d.edits.undoSteps(); sent = d.sent.size(); String[] enteredThen = d.puzzle.cells();
        d.apply(again);
        check(Arrays.equals(d.puzzle.shownCells(), again.values) && d.edits.undoSteps() == steps + 1 && d.puzzle.locked(down) && word.equals(d.puzzle.displayedWord(down)), "Scene 7: applying the proposal shows its fill as one Undo step; the lock holds");
        for (int i : again.replacedCells) check(d.puzzle.manual[i] == ' ', "Scene 7: a replaced letter is a suggestion again");
        check(d.sent.size() == sent + 1 && d.sent.get(sent).getBoolean("settle") && FillRequest.settled(d.firstAnswer) && d.flow.proposal() == null && d.flow.shown() != null, "Scene 7: the applied fill is checked once and left as it is");
        check(d.undo(false) && Arrays.equals(d.puzzle.cells(), enteredThen) && d.puzzle.fixedToken(stuck.cells[0]).equals("Q"), "Scene 7: one Undo brings the entered letters back");
        check(d.undo(true) && Arrays.equals(d.puzzle.shownCells(), again.values), "Scene 7: Redo applies the fill again");
        log.line("7 applied " + again.indicator() + ": " + d.flow.label() + ", pangram " + d.flow.shown().pangramCount());

        // 8. Delete word: the word is declined for the session and the next fill does not use it.
        Puzzle.Entry gone = null;
        for (Puzzle.Entry e : d.puzzle.entries()) if (e.across && e.cells.length >= 5 && d.puzzle.deletable(e) == e.cells.length && d.puzzle.enteredWord(e) == null && d.puzzle.displayedWord(e).matches("[A-Z]+")) { gone = e; break; }
        check(gone != null, "Scene 8: an unlocked suggested answer exists");
        String removed = d.puzzle.displayedWord(gone); sent = d.sent.size(); steps = d.edits.undoSteps();
        d.delete(gone);
        check(d.puzzle.declined.contains(removed) && d.edits.undoSteps() == steps + 1 && d.puzzle.rejected.isEmpty(), "Scene 8: the deleted word is declined for the session, not left out for good");
        boolean banned = false; JSONArray bans = d.sent.get(sent).getJSONArray("banned"); for (int i = 0; i < bans.length(); i++) banned |= removed.equals(bans.getString(i));
        check(banned, "Scene 8: the declined word travels to the engine as banned");
        if (d.puzzle.suggestion != null) for (Puzzle.Entry e : d.puzzle.entries()) check(!removed.equals(d.puzzle.displayedWord(e)), "Scene 8: the next fill does not put the word back");
        log.line("8 deleted " + gone.label() + " " + removed + ": " + d.flow.label() + (d.puzzle.suggestion != null ? ", now " + d.puzzle.displayedWord(gone) : ""));
        check(d.undo(false) && d.puzzle.declined.isEmpty(), "Scene 8: Undo ends the decline");

        // 9. Alternatives: a search of its own; its checked fills are proposals; none is applied.
        String[] shownBefore = d.puzzle.shownCells(); String[] cellsBefore = d.puzzle.cells(); steps = d.edits.undoSteps();
        List<FillProposal> fills = d.alternatives();
        check(Arrays.equals(d.puzzle.shownCells(), shownBefore) && Arrays.equals(d.puzzle.cells(), cellsBefore) && d.edits.undoSteps() == steps, "Scene 9: listing alternatives changes nothing");
        for (FillProposal fill : fills) check(!fill.stale(d.puzzle) && d.puzzle.acceptsFill(fill.values) && !fill.changes.isEmpty() && word.equals(join(fill.values, down)), "Scene 9: every alternative holds the locked answer and differs from the screen");
        log.line("9 alternatives: " + fills.size() + " checked fills besides the one on screen" + (fills.isEmpty() ? "" : ", first: " + fills.get(0).countsLine() + " " + fills.get(0).summary()));
        d.requestFill();

        // 10. The Words list for the locked answer matches the other locks only, so alternatives to it can be listed.
        JSONObject candidates = engine.ask(new JSONObject().put("op", "candidates").put("cell", down.cells[0]).put("direction", 1).put("limit", 100).put("cells", new JSONArray(FillRequest.candidateCells(d.puzzle, down, false))));
        JSONArray list = candidates.optJSONArray("candidates");
        check(list != null && list.length() > 1, "Scene 10: the Words list of a locked answer offers other words");
        JSONObject own = engine.ask(new JSONObject().put("op", "candidates").put("cell", down.cells[0]).put("direction", 1).put("limit", 100).put("cells", new JSONArray(d.puzzle.cells())));
        check(own.optJSONArray("candidates") != null && own.getJSONArray("candidates").length() <= 1, "Scene 10: matched against its own letters only the word itself could fit");
        log.line("10 Words for locked " + down.label() + ": " + list.length() + " candidates with only the other locks held, " + own.getJSONArray("candidates").length() + " with its own letters");

        // 11. Deep search, stopped by the constructor.
        sent = d.sent.size(); steps = d.edits.undoSteps(); String[] beforeDeep = d.puzzle.shownCells();
        d.explicit(FillRequest.Kind.DEEP, 6000);
        JSONObject probe = d.sent.get(sent);
        check(probe.getBoolean("settle") && probe.getJSONObject("policy").getString("intensity").equals("deep") && holds(probe, d.puzzle.hardCells()) && Arrays.equals(strings(probe.getJSONArray("hints")), beforeDeep), "Scene 11: Deep search starts by measuring the fill on screen with only the lock held");
        check(d.sent.size() >= sent + 2 && !d.sent.get(sent + 1).has("settle") && d.sent.get(sent + 1).getJSONObject("policy").getLong("budgetMs") == FillSettings.deepSeconds(size) * 1000L, "Scene 11: then it searches with the Deep allowance");
        check(d.puzzle.suggestion != null && d.puzzle.locked(down) && word.equals(d.puzzle.displayedWord(down)) && (d.applied ? d.edits.undoSteps() == steps + 1 && !Arrays.equals(d.puzzle.shownCells(), beforeDeep) : Arrays.equals(d.puzzle.shownCells(), beforeDeep) && d.edits.undoSteps() == steps), "Scene 11: after Stop the best fill stays, as one Undo step when it changed");
        check(d.sent.get(d.sent.size() - 1).getBoolean("settle") && FillRequest.settled(d.firstAnswer) && !d.flow.busy(), "Scene 11: after Stop the background only checks the fill that stays");
        log.line("11 Deep search stopped after 6 s: " + (d.applied ? "a better fill was applied as one Undo step" : "nothing better yet") + ", " + d.flow.label());

        // 12. A grid whose locked answers allow no fill: proved in both stages, in the engine's words.
        Puzzle conflict = layout(conflictRows); conflict.setProfile(Puzzle.DEFAULT_PROFILE);
        Puzzle blank = layout(conflictRows); List<Puzzle.Entry> locked = new ArrayList<>();
        for (Puzzle.Entry e : blank.entries()) {
            StringBuilder given = new StringBuilder(); for (int i : e.cells) given.append(conflictRows[i / blank.size].charAt(i % blank.size));
            if (e.across && given.toString().matches("[A-Z]+")) { LockModelTest.type(conflict, e, given.toString()); locked.add(e); }
        }
        for (Puzzle.Entry e : locked) conflict.lock(entry(conflict, true, e.cells[0]));
        Desk c = new Desk(engine, settings, ratings, conflict);
        c.requestFill();
        check(c.puzzle.suggestion == null && c.flow.mode() == FillFlow.Mode.IMPOSSIBLE && !c.flow.message().isEmpty() && c.flow.proposal() == null && c.sent.size() == 1, "Scene 12: with every entered letter locked there is one search, and it proves that no fill exists");
        check(Arrays.equals(c.puzzle.cells(), c.puzzle.hardCells()) && locked.size() == c.puzzle.lockTokens.size(), "Scene 12: the locks are untouched");
        log.line("12 locked " + words(c.puzzle, locked) + ": " + c.flow.label() + " \"" + c.flow.message() + "\", squares " + c.flow.trouble().size());
        // New fill says the same and changes nothing.
        c.explicit(FillRequest.Kind.NEW_FILL, 0);
        check(c.flow.mode() == FillFlow.Mode.IMPOSSIBLE && !c.applied && c.edits.undoSteps() == 0 && Arrays.equals(c.puzzle.cells(), c.puzzle.hardCells()), "Scene 12: New fill cannot fill it either and changes nothing");

        // 13. Legacy / fast: the 0.4.1 command and search, with the lock model's cells.
        Map<String, Object> old = new HashMap<>(LockModelTest.LEGACY);
        Puzzle plain = layout(rows); plain.setProfile(Puzzle.FAMILIAR); plain.warmSolution = legacyStarter;
        Desk l = new Desk(engine, FillSettings.from(old), ratings, plain);
        l.requestFill();
        JSONObject legacy = l.sent.get(0);
        check(!legacy.has("policy") && !legacy.has("solver") && !legacy.has("hints") && !legacy.has("settle") && !legacy.getBoolean("reroll") && !legacy.has("profile"), "Scene 13: Legacy / fast sends the 0.4.1 command");
        check(l.puzzle.suggestion != null && l.flow.shown() == null && l.flow.mode() == FillFlow.Mode.FILL && l.puzzle.acceptsWitness(l.puzzle.shownCells()), "Scene 13: the earlier search fills the grid; it sends no report");
        log.line("13 Legacy / fast: " + l.flow.label() + ", letters " + FillReport.letters(l.puzzle.shownCells()).pangramCount());

        // 14. Entered letters that only the search can prove impossible: every answer alone still has
        // words, two crossing answers together have none. The engine names the answer and the row
        // marks its squares. With no lock in the way a fill exists, so stage 2 offers one; with
        // those letters locked the proof stands and nothing else runs.
        if (knotRows == null) return;
        Puzzle knot = layout(knotRows); knot.setProfile(Puzzle.DEFAULT_PROFILE);
        for (int i = 0; i < knot.manual.length; i++) { char letter = knotRows[i / knot.size].charAt(i % knot.size); if (letter >= 'A' && letter <= 'Z') knot.setManualToken(i, Character.toString(letter)); }
        String[] entered = knot.cells();
        Desk k = new Desk(engine, settings, ratings, knot);
        k.requestFill();
        check(k.sent.size() == 2 && holds(k.sent.get(0), entered) && holds(k.sent.get(1), layout(knotRows).hardCells()), "Scene 14: stage 1 holds the entered letters, stage 2 nothing but the grid");
        JSONArray found = k.proof == null ? null : k.proof.optJSONArray("diagnostics"); JSONObject diagnostic = found == null ? null : found.optJSONObject(0);
        check(diagnostic != null && diagnostic.has("number") && diagnostic.optJSONArray("cells") != null && !diagnostic.optString("message").isEmpty(), "Scene 14: the engine proves that the entered letters have no fill and names an answer");
        Puzzle.Entry named = null;
        for (Puzzle.Entry e : k.puzzle.entries()) if (e.number == diagnostic.getInt("number") && e.across == (diagnostic.getInt("direction") == 0)) named = e;
        TreeSet<Integer> squares = new TreeSet<>(); if (named != null) for (int i : named.cells) squares.add(i);
        check(named != null && squares.equals(FillRequest.troubleCells(k.proof)) && k.flow.trouble().equals(squares), "Scene 14: the squares to mark are the squares of the answer the engine names, as the app numbers it");
        check(k.flow.mode() == FillFlow.Mode.IMPOSSIBLE && k.flow.message().equals(FillRequest.message(diagnostic, FillRequest.Kind.STAGE1)) && !k.flow.message().contains("locked letters"), "Scene 14: the status row gives the engine's message, worded for entered letters");
        check(Arrays.equals(k.puzzle.cells(), entered) && k.puzzle.suggestion == null && k.puzzle.lockTokens.isEmpty(), "Scene 14: nothing the constructor entered was changed");
        FillProposal way = k.flow.proposal();
        log.line("14 entered letters with no fill: " + k.flow.label() + " \"" + k.flow.message() + "\" (" + diagnostic.optString("type") + "), marks " + named.label() + ", " + (way == null ? "no proposal" : way.indicator()));
        check(way != null && way.enteredAnswers >= 1 && !way.replacedCells.isEmpty() && !way.stale(k.puzzle), "Scene 14: with no lock in the way a fill exists; it is offered, not applied");
        // Lock every complete answer: the same letters are now locked.
        List<Puzzle.Entry> complete = new ArrayList<>(); for (Puzzle.Entry e : k.puzzle.entries()) if (k.puzzle.lockable(e)) complete.add(e);
        k.edits.remember(k.puzzle); for (Puzzle.Entry e : complete) k.puzzle.lock(e); k.refreshed();
        check(complete.size() >= 2 && Arrays.equals(k.puzzle.hardCells(), entered) && k.sent.size() == 3 && holds(k.sent.get(2), entered), "Scene 14: every entered letter is locked, and one stage 1 request follows");
        check(k.flow.mode() == FillFlow.Mode.IMPOSSIBLE && k.flow.proposal() == null && k.flow.trouble().equals(squares) && way.stale(k.puzzle), "Scene 14: the proof stands; no second stage, no proposal, and the earlier one is stale");
        k.explicit(FillRequest.Kind.NEW_FILL, 0);
        check(k.proof != null && k.flow.mode() == FillFlow.Mode.IMPOSSIBLE && !k.applied && k.flow.message().equals(k.proof.getJSONArray("diagnostics").getJSONObject(0).optString("message")) && k.flow.trouble().equals(FillRequest.troubleCells(k.proof)) && Arrays.equals(k.puzzle.cells(), entered), "Scene 14: New fill gives the proof in the engine's own words and changes nothing");
        log.line("14 locked " + complete.size() + " answers: " + k.flow.label() + " \"" + k.flow.message() + "\", squares " + k.flow.trouble().size());
        // Unlock one of them: its letters that no other lock holds are replaceable again, so stage 2 runs with the remaining locks held.
        Puzzle.Entry freed = null; int loose = -1;
        for (Puzzle.Entry e : complete) for (int i : e.cells) if (freed == null && k.puzzle.locksAt(i).size() == 1) { freed = e; loose = i; }
        check(freed != null, "Scene 14: some locked answer has a square no other lock holds");
        int before = k.sent.size();
        k.unlock(freed);
        check(k.sent.size() == before + 2 && holds(k.sent.get(before), entered) && holds(k.sent.get(before + 1), k.puzzle.hardCells()) && k.sent.get(before + 1).getJSONArray("cells").getString(loose).equals(" ") && k.sent.get(before + 1).getJSONArray("hints").getString(loose).equals(entered[loose]), "Scene 14: after the unlock stage 1 holds the same letters and stage 2 only the remaining locks");
        check(k.flow.mode() == FillFlow.Mode.IMPOSSIBLE && Arrays.equals(k.puzzle.cells(), entered) && k.puzzle.suggestion == null, "Scene 14: still nothing entered was changed");
        log.line("14 unlocked " + freed.label() + ": " + k.flow.label() + ", " + (k.flow.proposal() != null ? k.flow.proposal().indicator() : "no proposal \"" + k.flow.message() + "\""));
    }

    static String join(String[] cells, Puzzle.Entry e) { StringBuilder s = new StringBuilder(); for (int i : e.cells) s.append(cells[i]); return s.toString(); }

    /** The recorded exchange: answers come from the file, and each command the app builds is compared with the one that was really sent. */
    static final class Recorded implements Engine {
        private final JSONArray calls; private int at;
        Recorded(JSONArray calls) { this.calls = calls; }
        private JSONObject next(String kind) throws Exception {
            check(at < calls.length(), "The app sends a request the recording does not hold (call " + (at + 1) + ")");
            JSONObject call = calls.getJSONObject(at++);
            check(kind.equals(call.getString("kind")), "Call " + at + " is a " + kind + " now and was a " + call.getString("kind") + " when it was recorded");
            return call;
        }
        public List<JSONObject> answers(JSONObject command, long stopAfterMs) throws Exception {
            JSONObject call = next("start"), was = call.getJSONObject("command");
            // The letters that hold, the hints and the search controls are what the engine really received.
            for (String key : new String[] { "cells", "hints", "warmSolution", "settle", "reroll", "solver", "width", "height", "profile", "minScore", "familiarOnly", "banned", "policy" })
                check(command.has(key) == was.has(key) && (!command.has(key) || String.valueOf(command.get(key)).equals(String.valueOf(was.get(key))) || similar(command.get(key), was.get(key))), "Call " + at + ": the app's request differs from the recorded one in \"" + key + "\"");
            List<JSONObject> out = new ArrayList<>(); JSONArray list = call.getJSONArray("answers");
            for (int i = 0; i < list.length(); i++) out.add(list.getJSONObject(i));
            return out;
        }
        public JSONObject ask(JSONObject question) throws Exception {
            JSONObject call = next("ask");
            check(similar(question, call.getJSONObject("question")), "Call " + at + ": the app's question differs from the recorded one");
            return call.getJSONObject("answer");
        }
        boolean finished() { return at == calls.length(); }
        private static boolean similar(Object a, Object b) { return a instanceof JSONObject ? ((JSONObject) a).similar(b) : a instanceof JSONArray ? ((JSONArray) a).similar(b) : a.equals(b); }
    }

    static String[] rows(JSONArray a) { return strings(a); }
    static Map<String, Object> prefs(JSONObject o) throws Exception { Map<String, Object> m = new HashMap<>(); for (String key : LockModelTest.keys(o)) m.put(key, o.get(key)); return m; }

    private static void recorded(String root) throws Exception {
        File file = new File(root, "tests/fixtures/fill-flow/exchange-15.json");
        JSONObject fixture = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        Recorded engine = new Recorded(fixture.getJSONArray("calls"));
        List<String> lines = new ArrayList<>();
        scenes(engine, rows(fixture.getJSONArray("rows")), rows(fixture.getJSONArray("conflictRows")), fixture.has("knotRows") ? rows(fixture.getJSONArray("knotRows")) : null, prefs(fixture.getJSONObject("prefs")), Arrays.asList(rows(fixture.getJSONArray("excluded"))), lines::add);
        check(engine.finished(), "Every recorded call was replayed");
        JSONArray was = fixture.getJSONArray("log");
        check(was.length() == lines.size(), "The replay runs the same scenes as the recording");
        for (int i = 0; i < lines.size(); i++) check(lines.get(i).equals(was.getString(i)), "Scene line " + (i + 1) + " differs from the recording: " + lines.get(i));
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";
        for (int size : new int[] { 15, 21 }) { reports(size); stage1(size); stage2(size); requirements(size); newFill(size); deep(size); others(size); }
        int synthetic = assertions;
        recorded(root);
        System.out.println("PASS FillFlowTest: " + synthetic + " assertions on the flow at 15x15 and 21x21, " + (assertions - synthetic) + " on the recorded engine exchange.");
    }
}
