package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * LiveRepeats: the live repeat marks of the grid and the Pangram and Repeats indicators of the
 * status row (CrossStudio 1.1).
 *
 * The scenes run on real grids and real engine answers. The fills, their policy reports and the
 * reviews Puzzle Quality reads are the stored cases of fixtures/quality-1.1/reviews.json; the
 * engine's answers to the questions the live check asks while a grid is edited are stored in
 * fixtures/live-repeats/families.json (engine/tools/live-repeats-fixtures.mjs writes it by running
 * this test with --wanted, and engine/tests/live-repeats-fixtures.test.mjs keeps it current).
 *
 * A Desk stands in for the activity: it makes each edit the way MainActivity makes it, calls
 * LiveRepeats.update after every change and every engine answer, keeps the delayed questions on a
 * clock the test moves, and holds what GridView.showRepeats would be given.
 *
 * The scenes need a fill with three answers of one clear repeat, one of which also belongs to a
 * pair (case "daily-families"), and one with clear and possible repeats ("daily-advisory"). If the
 * classifier changes so that a stored fill no longer has that shape, the scene says so; choose
 * another fill for it. Nothing else here depends on which words the classifier ties together.
 */
public final class LiveRepeatsTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static void same(Object actual, Object expected, String what) { check(expected == null ? actual == null : expected.equals(actual), what + ": expected <" + expected + "> but was <" + actual + ">"); }

    private static final String FIXTURE = "fixtures/live-repeats/families.json";
    private static final String HOW = "Run `node engine/tools/live-repeats-fixtures.mjs`, then `python3 tests/run_java.py`.";
    private static final long WAIT = LiveRepeats.DEBOUNCE_MS;
    private static final Set<String> NONE = Collections.emptySet();
    private static final Set<Integer> NOTHING = Collections.emptySet();
    private static final CheckState PROBLEM = CheckState.PROBLEM, ADVISORY = CheckState.ADVISORY, INCOMPLETE = CheckState.INCOMPLETE, UNCHECKED = CheckState.UNCHECKED,
        WAIVED = CheckState.WAIVED, OFF = CheckState.OFF, PASSED = CheckState.PASSED;

    private static List<JSONObject> cases;
    private static final Engine engine = new Engine();

    /** Thrown in --wanted mode when a scene asks a question that has no stored answer yet. */
    private static final class Missing extends RuntimeException { Missing() { super("no stored answer"); } }

    /** The engine as the test has it: the stored answers of the real one, found by the question. */
    private static final class Engine {
        final Map<String, JSONObject> stored = new HashMap<>();
        /** Questions answered from the live fixture, and questions it has no answer for. */
        final Map<String, JSONObject> used = new LinkedHashMap<>(), unknown = new LinkedHashMap<>();
        final Set<String> elsewhere = new TreeSet<>();
        boolean recording, down;
        int calls;

        static String id(JSONObject command) {
            StringBuilder s = new StringBuilder(); JSONArray words = command.getJSONArray("words"), allowed = command.getJSONArray("allowedRepeats");
            for (int i = 0; i < words.length(); i++) { if (i > 0) s.append(','); if (!words.isNull(i)) s.append(words.getString(i)); }
            s.append('|');
            for (int i = 0; i < allowed.length(); i++) { if (i > 0) s.append(','); s.append(allowed.getString(i)); }
            return s.toString();
        }

        void load(String root) throws Exception {
            for (JSONObject c : cases) if ("wordFamilies".equals(c.getJSONObject("request").getString("op"))) { String id = id(c.getJSONObject("request")); stored.put(id, c.getJSONObject("result")); elsewhere.add(id); }
            if (!Files.exists(Paths.get(root, FIXTURE))) return;
            JSONArray list = new JSONObject(new String(Files.readAllBytes(Paths.get(root, FIXTURE)), StandardCharsets.UTF_8)).getJSONArray("answers");
            for (int i = 0; i < list.length(); i++) stored.put(id(list.getJSONObject(i).getJSONObject("request")), list.getJSONObject(i).getJSONObject("result"));
        }

        /** The engine's answer, or null when the command could not run. */
        JSONObject answer(JSONObject command) {
            calls++;
            if (down) return null;
            same(command.getString("op"), "wordFamilies", "The live check asks only for the families of a list of answers");
            String id = id(command); JSONObject result = stored.get(id);
            if (result == null) {
                if (!recording) throw new AssertionError("No stored engine answer for a question of this test. " + HOW);
                unknown.put(id, command); throw new Missing();
            }
            if (!elsewhere.contains(id)) used.put(id, command);
            return result;
        }
    }

    /** The grid screen as far as the live check goes. */
    private static final class Desk {
        Puzzle puzzle; FillSettings.Resolved rules;
        /** The policy report of the fill on screen, as FillFlow.shown() holds it; null when there is none. */
        JSONObject fillPolicy;
        final LiveRepeats live = new LiveRepeats(); final EditHistory edits = new EditHistory();
        long now, scheduled;
        final List<long[]> timers = new ArrayList<>(); final List<Object[]> held = new ArrayList<>();
        /** A slow engine: questions sent wait in held until release(). */
        boolean slow;
        int sent, ignored, tickets, draws;
        /** What GridView.showRepeats was last given. */
        Set<Integer> strict = NOTHING, advisory = NOTHING;

        /** MainActivity.showStatus: read, draw, and schedule the question when there is a new one. */
        void show() {
            LiveRepeats.Ask ask = live.update(puzzle, rules, puzzle.suggestion == null ? null : fillPolicy);
            strict = live.strictCells(); advisory = live.advisoryCells(); draws++;
            if (ask != null && ask.ticket != scheduled) { scheduled = ask.ticket; tickets++; timers.add(new long[] { now + ask.delayMs, ask.ticket }); }
        }

        /** Time passes; questions that are due are sent, in order. */
        void pass(long ms) {
            long end = now + ms;
            while (true) {
                int first = -1;
                for (int i = 0; i < timers.size(); i++) if (timers.get(i)[0] <= end && (first < 0 || timers.get(i)[0] < timers.get(first)[0])) first = i;
                if (first < 0) break;
                long[] timer = timers.remove(first); now = timer[0];
                JSONObject command = live.due(timer[1]);
                if (command == null) continue;
                sent++;
                if (slow) held.add(new Object[] { timer[1], command }); else deliver(timer[1], engine.answer(command));
            }
            now = end;
        }

        void deliver(long ticket, JSONObject result) { if (live.answer(ticket, result)) show(); else ignored++; }
        void release() { List<Object[]> list = new ArrayList<>(held); held.clear(); for (Object[] h : list) deliver((Long) h[0], engine.answer((JSONObject) h[1])); }
        /** Long enough for a question, its answer and one more try. */
        void settle() { pass(WAIT); release(); pass(WAIT); release(); }

        // The edits, each as MainActivity makes it.
        void type(int cell, String letter) { edits.remember(puzzle); puzzle.setManualToken(cell, letter); puzzle.suggestion = null; puzzle.reviveEntered(); show(); }
        void erase(int cell) { type(cell, " "); }
        void fillShown(String[] values, JSONObject policy) { puzzle.setWitness(values); fillPolicy = policy; show(); }
        void fillApplied(String[] values, JSONObject policy) { edits.remember(puzzle); puzzle.applyFill(values); fillPolicy = policy; show(); }
        void lock(Puzzle.Entry e) { edits.remember(puzzle); puzzle.lock(e); show(); }
        void unlock(Puzzle.Entry e) { edits.remember(puzzle); puzzle.unlock(e); show(); }
        void allow(List<String> keys) { edits.remember(puzzle); puzzle.allowedRepeats.addAll(keys); show(); }
        void stopAllowing(List<String> keys) { edits.remember(puzzle); puzzle.allowedRepeats.removeAll(keys); show(); }
        void dismiss(String key) { puzzle.dismissed.add(key); show(); }
        void restore(List<String> keys) { puzzle.dismissed.removeAll(keys); show(); }
        boolean undo() { Puzzle previous = edits.restore(puzzle, false); if (previous == null) return false; puzzle = previous; show(); return true; }
        boolean redo() { Puzzle next = edits.restore(puzzle, true); if (next == null) return false; puzzle = next; show(); return true; }
        void open(Desk other) { puzzle = other.puzzle; rules = other.rules; fillPolicy = other.fillPolicy; edits.clear(); show(); }

        QualityOverview.Category row(String id) { return QualityOverview.build(live.input(puzzle, rules)).category(id); }
    }

    public static void main(String[] args) throws Exception {
        cases = PolicyReportTest.cases(args[0]);
        engine.recording = args.length == 3 && "--wanted".equals(args[1]);
        engine.load(args[0]);
        Scene[] scenes = {
            LiveRepeatsTest::pairAndTriple, LiveRepeatsTest::strictAgainstAdvisory, LiveRepeatsTest::allowed, LiveRepeatsTest::dismissed, LiveRepeatsTest::sameAsQuality,
            LiveRepeatsTest::partlyFilled, LiveRepeatsTest::edits, LiveRepeatsTest::fills, LiveRepeatsTest::anotherPuzzle, LiveRepeatsTest::staleAnswers,
            LiveRepeatsTest::economy, LiveRepeatsTest::failure, LiveRepeatsTest::indicators, LiveRepeatsTest::letterPlaces };
        for (Scene scene : scenes) {
            if (!engine.recording) { scene.run(); continue; }
            // Recording: a scene stops at its first unanswered question; the tool answers it and runs the test again.
            // A scene that fails for another reason is left to the ordinary run to report.
            try { scene.run(); } catch (Missing wanted) { engine.down = false; } catch (AssertionError failed) { engine.down = false; System.out.println("(a scene failed: " + failed.getMessage() + ")"); }
        }
        if (engine.recording) {
            JSONObject out = new JSONObject().put("used", new JSONArray(engine.used.values())).put("unknown", new JSONArray(engine.unknown.values()));
            Files.write(Paths.get(args[2]), out.toString().getBytes(StandardCharsets.UTF_8));
            System.out.println("LiveRepeatsTest --wanted: " + engine.used.size() + " stored answers used, " + engine.unknown.size() + " questions without one");
            return;
        }
        System.out.println("PASS LiveRepeatsTest: " + assertions + " assertions; " + engine.calls + " questions answered from stored engine output");
    }

    private interface Scene { void run() throws Exception; }

    // ---- The stored cases as desks, and what a stored report says should be outlined.

    private static JSONObject stored(String id) { return PolicyReportTest.one(cases, id); }
    private static JSONObject duplication(String id) { return stored(id).getJSONObject("result").getJSONObject("policy").getJSONObject("duplication"); }
    private static String[] values(JSONArray list) { String[] out = new String[list.length()]; for (int i = 0; i < out.length; i++) out[i] = list.getString(i); return out; }
    private static JSONObject copy(JSONObject o) { return new JSONObject(o.toString()); }

    /** A complete grid of a stored review: its fill on screen, with the fill's own policy report or without one. */
    private static Desk complete(String id, boolean report) throws Exception {
        JSONObject c = stored(id), request = c.getJSONObject("request"), policy = request.getJSONObject("policy");
        Desk d = new Desk();
        d.puzzle = PolicyReportTest.puzzle(request);
        d.puzzle.allowedRepeats.addAll(PolicyReportTest.strings(policy.optJSONArray("allowedRepeats")));
        d.rules = PolicyReportTest.rules(policy);
        d.fillPolicy = report ? c.getJSONObject("result").getJSONObject("policy") : null;
        return d;
    }

    /** A partly filled grid of a stored word list: every letter typed. */
    private static Desk partial(String id) throws Exception {
        JSONObject c = stored(id);
        Desk d = new Desk();
        d.puzzle = PolicyReportTest.puzzle(c.getJSONObject("grid"));
        d.puzzle.allowedRepeats.addAll(PolicyReportTest.strings(c.getJSONObject("request").getJSONArray("allowedRepeats")));
        d.rules = QualityOverviewTest.rules("require", "require");
        return d;
    }

    /** What Puzzle Quality is given for a stored case (as QualityOverviewTest builds it). */
    private static QualityOverview.Input quality(String id) throws Exception {
        JSONObject c = stored(id), request = c.getJSONObject("request");
        QualityOverview.Input in = new QualityOverview.Input();
        if (c.has("grid")) {
            in.puzzle = PolicyReportTest.puzzle(c.getJSONObject("grid"));
            in.puzzle.allowedRepeats.addAll(PolicyReportTest.strings(request.getJSONArray("allowedRepeats")));
            in.rules = QualityOverviewTest.rules("require", "require");
        } else {
            in.puzzle = PolicyReportTest.puzzle(request);
            in.puzzle.allowedRepeats.addAll(PolicyReportTest.strings(request.getJSONObject("policy").optJSONArray("allowedRepeats")));
            in.rules = PolicyReportTest.rules(request.getJSONObject("policy"));
            in.lockCells = PolicyReportTest.strings(request.getJSONArray("cells")).toArray(new String[0]);
        }
        in.reviewState = QualityOverview.Review.READY; in.review = c.getJSONObject("result");
        return in;
    }

    /** Every square of the named answers ("answers" or "also") of the families of a policy report. */
    private static Set<Integer> cells(JSONArray families, String list) {
        Set<Integer> out = new TreeSet<>();
        for (int i = 0; i < families.length(); i++) {
            JSONArray answers = families.getJSONObject(i).getJSONArray(list);
            for (int a = 0; a < answers.length(); a++) { JSONArray c = answers.getJSONObject(a).getJSONArray("cells"); for (int k = 0; k < c.length(); k++) out.add(c.getInt(k)); }
        }
        return out;
    }

    private static Set<Integer> cells(Puzzle.Entry... entries) { Set<Integer> out = new TreeSet<>(); for (Puzzle.Entry e : entries) for (int cell : e.cells) out.add(cell); return out; }

    private static Puzzle.Entry entry(Puzzle p, JSONObject answer) {
        for (Puzzle.Entry e : p.entries()) if (e.number == answer.getInt("number") && e.across == (answer.getInt("direction") == 0)) return e;
        throw new AssertionError("No answer " + answer);
    }

    /** The answers of one family of a policy report as entries of the puzzle. */
    private static List<Puzzle.Entry> members(Puzzle p, JSONObject family) {
        List<Puzzle.Entry> out = new ArrayList<>(); JSONArray answers = family.getJSONArray("answers");
        for (int i = 0; i < answers.length(); i++) out.add(entry(p, answers.getJSONObject(i)));
        return out;
    }

    /** Clear repeats outlined and possible repeats outlined, as a stored policy report has them; dismissed holds dismissed advisory keys. */
    private static Set<Integer>[] outlined(JSONObject duplication, Set<String> dismissed) {
        Set<Integer> strict = cells(duplication.getJSONArray("strict"), "answers"), advisory = cells(duplication.getJSONArray("strict"), "also");
        JSONArray open = new JSONArray(), all = duplication.getJSONArray("advisory");
        for (int i = 0; i < all.length(); i++) if (!dismissed.contains("near:" + all.getJSONObject(i).getString("key"))) open.put(all.getJSONObject(i));
        advisory.addAll(cells(open, "answers")); advisory.removeAll(strict);
        @SuppressWarnings("unchecked") Set<Integer>[] out = new Set[] { strict, advisory };
        return out;
    }

    /**
     * What the engine says about the grid a desk shows now, read here without LiveRepeats: the
     * squares of the clear repeats and of the possible ones (answers that may share a clear one
     * included, dismissed ones left out). Asks the stored engine directly.
     */
    private static Set<Integer>[] truth(Desk d) throws Exception {
        List<Puzzle.Entry> entries = d.puzzle.entries(); JSONArray words = new JSONArray();
        for (Puzzle.Entry e : entries) { String w = d.puzzle.displayedWord(e); words.put(e.cells.length >= 3 && w.matches("[A-Z]{3,}") ? w : JSONObject.NULL); }
        int calls = engine.calls;
        JSONObject result = engine.answer(new JSONObject().put("op", "wordFamilies").put("words", words).put("allowedRepeats", new JSONArray(new ArrayList<>(d.puzzle.allowedRepeats))));
        engine.calls = calls;
        Set<Integer> strict = new TreeSet<>(), advisory = new TreeSet<>(); JSONArray families = result.getJSONArray("families");
        for (int i = 0; i < families.length(); i++) {
            JSONObject f = families.getJSONObject(i); String kind = f.getString("kind");
            if ("allowed".equals(kind) || "advisory".equals(kind) && d.puzzle.dismissed.contains("near:" + f.getString("key"))) continue;
            JSONArray at = f.getJSONArray("indexes"), also = f.getJSONArray("alsoIndexes");
            for (int a = 0; a < at.length(); a++) for (int cell : entries.get(at.getInt(a)).cells) ("strict".equals(kind) ? strict : advisory).add(cell);
            if ("strict".equals(kind)) for (int a = 0; a < also.length(); a++) for (int cell : entries.get(also.getInt(a)).cells) advisory.add(cell);
        }
        advisory.removeAll(strict);
        @SuppressWarnings("unchecked") Set<Integer>[] out = new Set[] { strict, advisory };
        return out;
    }

    private static void agrees(Desk d, String when) throws Exception {
        Set<Integer>[] truth = truth(d);
        check(!d.live.checking() && !d.live.failed(), when + ": the check has an answer");
        same(d.strict, truth[0], when + ": every square of every answer of every clear repeat is outlined, and nothing else");
        same(d.advisory, truth[1], when + ": possible repeats are outlined in their own way");
        consistent(d, when);
    }

    /** Whatever the grid, the indicators say what the drill-downs (Puzzle Quality's rows for the same answer) say. */
    private static void consistent(Desk d, String when) {
        QualityOverview.Category repeats = d.row(QualityOverview.REPEATS), pangram = d.row(QualityOverview.PANGRAM);
        same(d.live.repeatState(), repeats.state, when + ": the Repeats indicator and its drill-down show one state");
        same(d.live.repeatSpoken(), repeats.spoken(), when + ": and say the same");
        same(d.live.pangramState(), pangram.state, when + ": the Pangram indicator and its drill-down show one state");
        same(d.live.pangram().summary(d.live.pangramState()), pangram.summary, when + ": and say the same");
    }

    /** The complete answers on screen, by position. */
    private static List<String> finished(Puzzle p) {
        List<String> out = new ArrayList<>();
        for (Puzzle.Entry e : p.entries()) { String w = p.displayedWord(e); out.add(e.cells.length >= 3 && w.matches("[A-Z]{3,}") ? w : null); }
        return out;
    }

    /** True when the answer is complete and long enough to be compared. */
    private static boolean whole(Puzzle p, Puzzle.Entry e) { return e.cells.length >= 3 && p.displayedWord(e).matches("[A-Z]{3,}"); }

    /** A square of the answer that no other of the given answers holds. */
    private static int own(Puzzle.Entry e, Set<Integer> others) {
        for (int cell : e.cells) if (!others.contains(cell)) return cell;
        throw new AssertionError("Every square of " + e.key() + " lies in another repeated answer; choose another fill");
    }

    /** Every square of the answers of the clear repeats of a policy report, one answer left out. */
    private static Set<Integer> rest(Puzzle p, JSONObject duplication, Puzzle.Entry except) {
        Set<Integer> out = new TreeSet<>(); JSONArray strict = duplication.getJSONArray("strict");
        for (int i = 0; i < strict.length(); i++) for (Puzzle.Entry e : members(p, strict.getJSONObject(i))) if (!e.key().equals(except.key())) out.addAll(cells(e));
        return out;
    }

    /** The same for an engine answer by position: the squares of the clear repeats' answers other than the given ones. */
    private static Set<Integer> rest(List<Puzzle.Entry> entries, JSONArray families, Puzzle.Entry... except) {
        Set<Integer> out = new TreeSet<>(); List<Puzzle.Entry> skip = Arrays.asList(except);
        for (int i = 0; i < families.length(); i++) {
            JSONObject f = families.getJSONObject(i); if (!"strict".equals(f.getString("kind"))) continue;
            for (int a = 0; a < f.getJSONArray("indexes").length(); a++) { Puzzle.Entry e = entries.get(f.getJSONArray("indexes").getInt(a)); if (!skip.contains(e)) out.addAll(cells(e)); }
        }
        return out;
    }

    private static Set<Integer> minus(Set<Integer> a, Set<Integer> b) { Set<Integer> out = new TreeSet<>(a); out.removeAll(b); return out; }
    private static boolean holds(Set<Integer> all, Set<Integer> part) { return all.containsAll(part); }
    private static boolean apart(Set<Integer> a, Set<Integer> b) { for (int x : a) if (b.contains(x)) return false; return true; }

    /** One row of Puzzle Quality with everything the drill-down shows of it. */
    private static String text(QualityOverview.Category c) {
        StringBuilder s = new StringBuilder(c.id + " | " + c.state + " | " + c.stateWord() + " | " + c.summary + " | open " + c.open + " | dismissed " + c.dismissed + "\n");
        List<QualityOverview.Item> all = new ArrayList<>(c.items); all.addAll(c.settled);
        for (QualityOverview.Item item : all) {
            s.append("  ").append(item.state).append(" | ").append(item.basis).append(" | ").append(item.title).append(" | ").append(item.detail).append(" | ").append(item.stateWord()).append(" | +").append(item.moreRefs);
            for (QualityOverview.Ref r : item.refs) s.append(" | ").append(r.text());
            for (QualityOverview.Action a : item.actions) s.append(" | [").append(a.kind).append(' ').append(a.label).append(a.keys == null ? "" : " " + a.keys).append(a.ref == null ? "" : " @" + a.ref.text()).append(']');
            s.append('\n');
        }
        for (QualityOverview.Action a : c.actions) s.append("  [").append(a.kind).append(' ').append(a.label).append("]\n");
        return s.toString();
    }

    /** The family of three (or more) answers, and a pair that shares one answer with it. */
    private static final class Shape {
        JSONObject triple, pair; Puzzle.Entry shared; final List<Puzzle.Entry> tripleOnly = new ArrayList<>(), pairOnly = new ArrayList<>();
        final Set<Integer> all = new TreeSet<>();
    }

    private static Shape shape(Puzzle p, JSONObject duplication) {
        JSONArray strict = duplication.getJSONArray("strict"); Shape s = new Shape();
        for (int i = 0; i < strict.length() && s.shared == null; i++) for (int k = 0; k < strict.length() && s.shared == null; k++) {
            JSONObject a = strict.getJSONObject(i), b = strict.getJSONObject(k);
            if (a.getJSONArray("answers").length() < 3 || b.getJSONArray("answers").length() != 2 || a.getJSONArray("also").length() + b.getJSONArray("also").length() > 0) continue;
            List<Puzzle.Entry> first = members(p, a), second = members(p, b);
            for (Puzzle.Entry e : first) for (Puzzle.Entry o : second) if (e.key().equals(o.key())) s.shared = e;
            if (s.shared == null) continue;
            s.triple = a; s.pair = b;
            for (Puzzle.Entry e : first) if (!e.key().equals(s.shared.key())) s.tripleOnly.add(e);
            for (Puzzle.Entry e : second) if (!e.key().equals(s.shared.key())) s.pairOnly.add(e);
        }
        check(s.shared != null, "The stored fill has a clear repeat of three answers one of which also belongs to a pair; if the classifier changed, choose another fill for these scenes");
        s.all.addAll(cells(strict, "answers"));
        return s;
    }

    // ---- 1. Both answers of a pair and all three of a triple are outlined.
    private static void pairAndTriple() throws Exception {
        for (int path = 0; path < 2; path++) {
            String how = path == 0 ? "from the fill's report" : "from the engine's answer";
            Desk d = complete("daily-families", path == 0);
            JSONObject dup = duplication("daily-families"); Shape s = shape(d.puzzle, dup);
            int calls = engine.calls;
            d.show();
            if (path == 0) {
                check(!d.live.checking() && d.sent == 0 && d.timers.isEmpty(), "A fill that comes with its report is marked at once and nothing is asked");
            } else {
                check(d.live.checking() && d.strict.isEmpty() && d.advisory.isEmpty(), "Before the engine has answered nothing is outlined");
                same(d.live.repeatState(), UNCHECKED, "A complete grid that is still being checked is not shown as passed");
                same(d.live.repeatValue(), "?", "No count before the answer"); same(d.live.repeatSummary(), "Checking…", "It says it is checking");
                d.pass(WAIT - 1); same(d.sent, 0, "The question waits until the grid has been still");
                d.pass(1); same(d.sent, 1, "Then one question is sent");
            }
            List<Puzzle.Entry> triple = members(d.puzzle, s.triple), pair = members(d.puzzle, s.pair);
            check(triple.size() >= 3, "A family of three");
            for (Puzzle.Entry e : triple) check(holds(d.strict, cells(e)), how + ": every square of " + e.key() + ", one of three answers of a clear repeat, is outlined");
            same(pair.size(), 2, "A pair");
            for (Puzzle.Entry e : pair) check(holds(d.strict, cells(e)), how + ": every square of " + e.key() + ", one of a pair, is outlined");
            Set<Integer>[] expected = outlined(dup, NONE);
            same(d.strict, expected[0], how + ": the clear outlines are the squares of every answer of every clear repeat"); same(d.advisory, expected[1], how + ": the possible outlines");
            same(d.live.repeatState(), PROBLEM, how + ": clear repeats under Require are a problem");
            same(d.live.repeatValue(), "! " + dup.getJSONArray("strict").length(), how + ": the indicator counts repeated words, never pairs");
            same(engine.calls - calls, path, how + ": questions asked");
        }
        // 21 x 21.
        for (int path = 0; path < 2; path++) {
            Desk d = complete("sunday-families", path == 0); JSONObject dup = duplication("sunday-families");
            d.show(); d.settle();
            Set<Integer>[] expected = outlined(dup, NONE);
            check(!expected[0].isEmpty() && !expected[1].isEmpty(), "The 21 x 21 fill has clear and possible repeats");
            same(d.strict, expected[0], "21 x 21: clear outlines"); same(d.advisory, expected[1], "21 x 21: possible outlines");
            JSONArray strict = dup.getJSONArray("strict");
            for (int i = 0; i < strict.length(); i++) for (Puzzle.Entry e : members(d.puzzle, strict.getJSONObject(i))) check(holds(d.strict, cells(e)), "21 x 21: every answer of " + strict.getJSONObject(i).getString("key") + " is outlined");
            same(d.sent, path, "21 x 21: questions asked");
        }
    }

    // ---- 2. Clear repeats and possible repeats are told apart.
    private static void strictAgainstAdvisory() throws Exception {
        for (String id : new String[] { "daily-advisory", "daily-also", "sunday-families" }) for (int path = 0; path < 2; path++) {
            Desk d = complete(id, path == 0); JSONObject dup = duplication(id);
            d.show(); d.settle();
            Set<Integer>[] expected = outlined(dup, NONE);
            check(!expected[0].isEmpty() && !expected[1].isEmpty(), id + " has clear and possible repeats");
            same(d.strict, expected[0], id + ": clear repeats"); same(d.advisory, expected[1], id + ": possible repeats");
            check(apart(d.strict, d.advisory), id + ": a square is outlined one way only, and a clear repeat wins where two answers cross");
            int open = dup.getJSONArray("advisory").length();
            same(d.live.repeatValue(), "! " + dup.getJSONArray("strict").length(), id + ": the number is the clear repeats");
            same(d.live.repeatCaptions().get(0), open + " possible", id + ": the possible ones are counted beside it"); check(d.live.repeatCaptionOpen(), id + ": and shown in the advisory tone");
            same(d.live.repeatCaptions().get(d.live.repeatCaptions().size() - 1), "Repeats", id + ": the name is the last wording, for a narrow tile");
        }
        // An answer that may share a clear repeat is a possible one.
        JSONArray strict = duplication("daily-also").getJSONArray("strict"); Set<Integer> also = cells(strict, "also");
        check(!also.isEmpty(), "daily-also has an answer that may belong to a clear repeat");
        Desk d = complete("daily-also", true); d.show();
        check(holds(d.advisory, minus(also, cells(strict, "answers"))), "It is outlined as possible");
        // Only possible repeats.
        d = complete("daily-advisory-only", true); d.show();
        check(d.strict.isEmpty() && !d.advisory.isEmpty(), "A grid with only a possible repeat has only possible outlines");
        same(d.live.repeatState(), ADVISORY, "It is an advisory"); same(d.live.repeatValue(), "● 0", "No clear repeat is counted");
        // Prefer: the same outlines, an advisory state.
        d = complete("daily-families-prefer", true); d.show();
        same(d.strict, outlined(duplication("daily-families-prefer"), NONE)[0], "Under Prefer a clear repeat is outlined as a clear repeat");
        same(d.live.repeatState(), ADVISORY, "Under Prefer it is an advisory"); same(d.live.repeatValue(), "● " + duplication("daily-families-prefer").getJSONArray("strict").length(), "With its count");
        // Off: nothing is outlined and nothing is asked.
        for (int path = 0; path < 2; path++) {
            d = complete("daily-families-off", path == 0); d.show(); d.settle();
            check(d.strict.isEmpty() && d.advisory.isEmpty() && d.sent == 0 && d.tickets == 0, "With the rule off nothing is outlined and nothing is asked");
            same(d.live.repeatState(), OFF, "A rule that is off is off, never passed"); same(d.live.repeatValue(), "○", "Off shows its symbol alone"); same(d.live.repeatSummary(), "Rule off", "Off in words");
            same(d.live.pangramState(), OFF, "The pangram rule is off too"); same(d.live.pangramCaptions(), Arrays.asList("Pangram"), "No missing letters are listed for a rule that is off");
        }
        // Turning the rule on and off.
        d = complete("daily-families", true); d.show(); check(!d.strict.isEmpty(), "Rule on: outlined");
        d.rules = QualityOverviewTest.rules("require", "off"); d.show(); check(d.strict.isEmpty() && d.live.repeatState() == OFF, "Rule switched off: the outlines go");
        d.rules = QualityOverviewTest.rules("require", "require"); d.show(); same(d.strict, outlined(duplication("daily-families"), NONE)[0], "Rule switched on again: they are back");
    }

    // ---- 3. Allowed repeats are not outlined; the marks follow an allowance added or removed.
    private static void allowed() throws Exception {
        for (String id : new String[] { "daily-allowed-key", "daily-allowed-answer", "daily-allowed-all", "daily-allowed-locked", "sunday-locked-allowed" }) for (int path = 0; path < 2; path++) {
            Desk d = complete(id, path == 0); JSONObject dup = duplication(id);
            d.show(); d.settle();
            Set<Integer>[] expected = outlined(dup, NONE);
            check(dup.getJSONArray("allowed").length() > 0, id + " has an allowed repeat");
            same(d.strict, expected[0], id + ": only the repeats that are not allowed are outlined"); same(d.advisory, expected[1], id + ": possible repeats");
            Set<Integer> onlyAllowed = minus(minus(cells(dup.getJSONArray("allowed"), "answers"), expected[0]), expected[1]);
            check(apart(d.strict, onlyAllowed) && apart(d.advisory, onlyAllowed), id + ": no square of an allowed repeat is outlined for it");
            same(d.live.repeats().allowed.size(), dup.getJSONArray("allowed").length(), id + ": allowed repeats are still counted as allowed");
        }
        Desk all = complete("daily-allowed-all", true); all.show();
        check(all.strict.isEmpty() && all.advisory.isEmpty(), "Every repeat allowed: nothing outlined");
        same(all.live.repeatState(), WAIVED, "Allowed repeats are never shown as passed"); same(all.live.repeatValue(), "~ 0", "The indicator says so");
        same(all.live.repeatCaptions().get(0), duplication("daily-allowed-all").getJSONArray("allowed").length() + " allowed", "And counts them");
        check(all.live.repeatSpoken().startsWith("Repeats: Allowed. "), "In words: allowed, as Puzzle Quality says it: " + all.live.repeatSpoken());

        // Live: Allow in this puzzle, then Stop allowing, on the complete fill.
        for (int path = 0; path < 2; path++) {
            Desk d = complete("daily-families", path == 0); JSONObject dup = duplication("daily-families"); Shape s = shape(d.puzzle, dup);
            d.show(); d.settle();
            Set<Integer> before = d.strict; int asked = d.live.asked();
            List<String> keys = PolicyReportTest.strings(stored("daily-allowed-key").getJSONObject("request").getJSONObject("policy").getJSONArray("allowedRepeats"));
            same(d.row(QualityOverview.REPEATS).item(s.triple.getString("key")).action(QualityOverview.Action.Kind.ALLOW).keys, keys, "Allow in this puzzle saves the words of the family");
            d.allow(keys);
            // At once, before the engine has answered: the family the allowance touches is no longer outlined, the others stay.
            check(d.live.checking(), "A changed allowance is checked again");
            for (Puzzle.Entry e : s.tripleOnly) check(apart(d.strict, minus(cells(e), cells(others(dup, s.triple), "answers"))), "At once: " + e.key() + " is no longer outlined for the allowed word");
            for (Puzzle.Entry e : members(d.puzzle, s.pair)) check(holds(d.strict, cells(e)), "At once: the other repeat stays outlined on " + e.key());
            d.settle();
            same(d.live.asked(), asked + 1, "One question for the new allowances");
            Set<Integer>[] expected = outlined(duplication("daily-allowed-key"), NONE);
            same(d.strict, expected[0], "After the answer: as the engine reports the fill with the allowance"); agrees(d, "Allowance added");
            same(text(d.row(QualityOverview.REPEATS)), text(QualityOverview.build(quality("daily-allowed-key")).category(QualityOverview.REPEATS)), "The drill-down shows the rows Puzzle Quality shows after the allowance");
            asked = d.live.asked();
            d.stopAllowing(keys);
            same(d.strict, before, "Stop allowing: the outlines are back at once"); check(!d.live.checking(), "From what was already known");
            d.settle(); same(d.live.asked(), asked, "Nothing is asked again for answers already checked");
            // An allowance is one Undo step.
            d.allow(keys); d.settle(); same(d.strict, expected[0], "Allowed again");
            check(d.undo(), "Undo"); same(d.strict, before, "Undo of an allowance brings the outlines back");
            check(d.redo(), "Redo"); same(d.strict, expected[0], "Redo allows it again");
        }
    }

    /** The clear families of a report other than one. */
    private static JSONArray others(JSONObject duplication, JSONObject family) {
        JSONArray out = new JSONArray(), strict = duplication.getJSONArray("strict");
        for (int i = 0; i < strict.length(); i++) if (!strict.getJSONObject(i).getString("key").equals(family.getString("key"))) out.put(strict.getJSONObject(i));
        return out;
    }

    // ---- 4. Dismissed possible repeats are not outlined; nothing is asked for a dismissal.
    private static void dismissed() throws Exception {
        for (int path = 0; path < 2; path++) {
            Desk d = complete("daily-advisory", path == 0); JSONObject dup = duplication("daily-advisory");
            d.show(); d.settle();
            JSONArray advisory = dup.getJSONArray("advisory"); check(advisory.length() >= 2, "daily-advisory has two possible repeats");
            int asked = d.live.asked(), calls = engine.calls; Set<Integer> strict = d.strict, before = d.advisory;
            JSONObject first = advisory.getJSONObject(0);
            // The key is the one the Quality row dismisses under.
            String key = d.row(QualityOverview.REPEATS).item(first.getString("key") + " · possible").dismissKey();
            same(key, "near:" + first.getString("key"), "The dismissal key of a possible repeat");
            d.dismiss(key);
            Set<Integer>[] expected = outlined(dup, Collections.singleton(key));
            same(d.advisory, expected[1], "A dismissed possible repeat is no longer outlined"); same(d.strict, strict, "Clear repeats are untouched by it");
            check(!d.advisory.equals(before), "The outlines changed");
            same(d.live.repeatCaptions().get(0), (advisory.length() - 1) + " possible", "And it is no longer counted");
            same(d.row(QualityOverview.REPEATS).item(first.getString("key") + " · possible"), null, "Nor listed");
            d.settle(); check(d.live.asked() == asked && engine.calls == calls && !d.live.checking(), "A dismissal asks the engine nothing");
            d.restore(Collections.singletonList(key));
            same(d.advisory, before, "Shown again: outlined again"); same(d.live.repeatCaptions().get(0), advisory.length() + " possible", "And counted again");
            // Every possible repeat dismissed.
            Set<String> every = new TreeSet<>(); for (int i = 0; i < advisory.length(); i++) every.add("near:" + advisory.getJSONObject(i).getString("key"));
            for (String k : every) d.dismiss(k);
            same(d.advisory, outlined(dup, every)[1], "All dismissed: only the answers that may share a clear repeat stay");
            check(!d.live.repeatCaptionOpen(), "Nothing possible is counted");
        }
        Desk only = complete("daily-advisory-only", true); only.show();
        String key = "near:" + duplication("daily-advisory-only").getJSONArray("advisory").getJSONObject(0).getString("key");
        only.dismiss(key);
        check(only.advisory.isEmpty() && only.strict.isEmpty(), "The only possible repeat dismissed: nothing outlined");
        same(only.live.repeatState(), PASSED, "And nothing open"); same(only.live.repeatValue(), "✓ 0", "Passed"); same(only.live.repeatCaptions(), Arrays.asList("Repeats"), "The plain name");
    }

    // ---- 5. One source of truth: the indicators and the drill-downs say what Puzzle Quality says.
    private static void sameAsQuality() throws Exception {
        int seen = 0, sunday = 0;
        for (JSONObject c : cases) {
            JSONObject request = c.getJSONObject("request"), result = c.getJSONObject("result"); String id = c.getString("id");
            if (!"qualityReview".equals(request.getString("op")) || request.getInt("width") < 15) continue;
            seen++; if (request.getInt("width") == 21) sunday++;
            boolean model = result.optBoolean("model", true);
            for (int path = 0; path < 2; path++) {
                String what = id + (path == 0 ? " (fill report)" : " (engine answer)");
                Desk d = complete(id, path == 0);
                boolean off = FillSettings.OFF.equals(PolicyReport.level(d.rules.duplication));
                // Without the word data the engine cannot compare answers: its command fails.
                engine.down = !model;
                d.show(); d.settle();
                engine.down = false;
                PolicyReport report = PolicyReport.ofReview(result, d.rules.duplication);
                QualityOverview theirs = QualityOverview.build(quality(id));
                QualityOverview.Category pangram = theirs.category(QualityOverview.PANGRAM), repeats = theirs.category(QualityOverview.REPEATS);

                CheckState ps = PolicyReport.pangramState(report.pangram, true, false);
                same(d.live.pangramState(), ps, what + ": pangram state"); same(d.live.pangramState(), pangram.state, what + ": the pangram state Puzzle Quality shows");
                same(d.live.pangram().summary(d.live.pangramState()), pangram.summary, what + ": pangram summary");
                same(d.live.pangram().countText(), report.pangram.countText(), what + ": the engine's letter count"); same(d.live.pangram().missing, report.pangram.missing, what + ": the engine's missing letters");
                same(d.live.pangramValue(), ps.symbol + " " + report.pangram.countText(), what + ": pangram indicator");
                same(d.live.pangramSpoken(), "Pangram: " + ps.word + ". " + pangram.summary, what + ": pangram in words");
                same(text(d.row(QualityOverview.PANGRAM)), text(pangram), what + ": the Pangram drill-down shows Puzzle Quality's rows");

                CheckState rs = PolicyReport.repeatState(report.repeats, true, false, NONE);
                same(d.live.repeatState(), rs, what + ": repeat state"); same(d.live.repeatState(), repeats.state, what + ": the repeat state Puzzle Quality shows");
                if (!model) {
                    check(d.live.failed() && d.strict.isEmpty() && d.advisory.isEmpty(), what + ": without the word data nothing is compared and nothing outlined");
                    same(d.live.repeatValue(), "?", what + ": not checked is not passed"); same(d.live.repeatSummary(), "Could not run", what + ": in words");
                    consistent(d, what);
                    check(d.row(QualityOverview.REPEATS).items.get(0).action(QualityOverview.Action.Kind.RETRY) != null, what + ": Retry is offered");
                    continue;
                }
                same(d.live.repeatSummary(), repeats.summary, what + ": repeat summary");
                same(d.live.repeatSpoken(), repeats.spoken(), what + ": repeats in words");
                same(text(d.row(QualityOverview.REPEATS)), text(repeats), what + ": the Repeats drill-down shows Puzzle Quality's rows, answers and actions");
                if (off) { check(d.strict.isEmpty() && d.advisory.isEmpty(), what + ": off"); continue; }
                JSONObject dup = result.getJSONObject("policy").getJSONObject("duplication");
                Set<Integer>[] expected = outlined(dup, NONE);
                same(d.strict, expected[0], what + ": clear outlines"); same(d.advisory, expected[1], what + ": possible outlines");
                same(d.live.repeats().strict.size(), dup.getInt("strictConflicts"), what + ": the engine's count of clear repeats");
                same(d.live.repeats().advisory.size(), dup.getInt("advisories"), what + ": the engine's count of possible repeats");
                same(d.live.repeats().lockedConflicts, dup.getInt("lockedConflicts"), what + ": the engine's count of locked answers that repeat one another");
                same(d.live.repeatValue(), rs.symbol + " " + dup.getInt("strictConflicts"), what + ": repeat indicator");
                same(d.sent, path, what + ": questions asked");
            }
        }
        check(seen >= 20 && sunday >= 3, "Reviews read at both sizes: " + seen + ", of which 21 x 21: " + sunday);
    }

    // ---- 6. A partly filled grid: only the complete answers are compared.
    private static void partlyFilled() throws Exception {
        for (String id : new String[] { "partial-15", "partial-15-allowed", "partial-21" }) {
            JSONObject c = stored(id); Desk d = partial(id);
            d.show();
            check(d.live.checking() && d.strict.isEmpty(), id + ": nothing is outlined before the answer");
            same(d.live.repeatState(), INCOMPLETE, id + ": a grid with open squares is incomplete"); same(d.live.repeatValue(), "…", id + ": no count yet");
            d.slow = true; d.pass(WAIT); same(d.held.size(), 1, id + ": one question");
            JSONObject command = (JSONObject) d.held.get(0)[1], request = c.getJSONObject("request");
            same(command.getJSONArray("words").toString(), request.getJSONArray("words").toString(), id + ": the question lists every answer in grid order, null where one is not complete");
            same(command.getJSONArray("allowedRepeats").toString(), request.getJSONArray("allowedRepeats").toString(), id + ": with the puzzle's allowances");
            d.release();
            agrees(d, id);
            JSONArray families = c.getJSONObject("result").getJSONArray("families"); int strict = 0, allowedOnes = 0, possible = 0;
            for (int i = 0; i < families.length(); i++) { String kind = families.getJSONObject(i).getString("kind"); if ("strict".equals(kind)) strict++; else if ("allowed".equals(kind)) allowedOnes++; else possible++; }
            check(strict > 0 && !d.strict.isEmpty(), id + " has clear repeats among its complete answers");
            same(d.live.repeatState(), PROBLEM, id + ": a clear repeat is a problem before the grid is complete");
            same(d.live.repeatValue(), "! " + strict, id + ": counted");
            same(d.live.repeatCaptions().get(0), possible > 0 ? possible + " possible" : allowedOnes > 0 ? allowedOnes + " allowed" : "Repeats", id + ": the line under the count");
            same(d.live.pangramState(), d.live.pangram().all() ? PASSED : INCOMPLETE, id + ": missing letters are not a problem before the grid is complete");
            same(text(d.row(QualityOverview.REPEATS)), text(QualityOverview.build(quality(id)).category(QualityOverview.REPEATS)), id + ": the drill-down shows Puzzle Quality's rows for the partly filled grid");
            same(text(d.row(QualityOverview.PANGRAM)), text(QualityOverview.build(quality(id)).category(QualityOverview.PANGRAM)), id + ": and its pangram rows");
            check(d.row(QualityOverview.REPEATS).item("Compared ") != null, id + ": it says how many answers were compared");
        }
        // No complete answer, or one: nothing can repeat, nothing is asked.
        Desk empty = partial("partial-empty"); empty.show(); empty.settle();
        check(empty.sent == 0 && empty.tickets == 0 && !empty.live.checking() && empty.strict.isEmpty(), "An empty grid asks nothing");
        same(empty.live.repeatState(), INCOMPLETE, "Empty grid: incomplete"); same(empty.live.repeatValue(), "… 0", "Empty grid: none"); same(empty.live.repeatSummary(), "None so far", "Empty grid: in words");
        same(text(empty.row(QualityOverview.REPEATS)), text(QualityOverview.build(quality("partial-empty")).category(QualityOverview.REPEATS)), "Empty grid: the same rows as Puzzle Quality");
        Puzzle.Entry one = null; for (Puzzle.Entry e : empty.puzzle.entries()) if (e.across && e.cells.length == 5 && one == null) one = e;
        for (int k = 0; k < one.cells.length; k++) empty.type(one.cells[k], String.valueOf("HELLO".charAt(k)));
        empty.settle();
        check(empty.sent == 0 && empty.tickets == 0, "One complete answer asks nothing");
    }

    // ---- 7. The marks follow every edit: typed and deleted letters, Undo and Redo, lock and unlock.
    private static void edits() throws Exception {
        Desk d = partial("partial-15");
        JSONObject whole = stored("daily-families"), dup = duplication("daily-families");
        String[] solution = values(whole.getJSONObject("request").getJSONArray("solution"));
        d.show(); d.settle(); agrees(d, "Partly filled");

        // Typed letters. A letter that completes no answer asks nothing; the first that does is checked.
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < solution.length; i++) if (!d.puzzle.blocks[i] && " ".equals(d.puzzle.displayedToken(i))) open.add(i);
        check(open.size() >= 6, "The corner has open squares");
        int quiet = 0, changes = 0;
        for (int cell : open) {
            List<String> before = finished(d.puzzle); int tickets = d.tickets, asked = d.live.asked();
            d.type(cell, solution[cell]);
            if (finished(d.puzzle).equals(before)) {
                quiet++;
                same(d.tickets, tickets, "A typed letter that completes no answer asks nothing");
                if (changes == 0) check(!d.live.checking(), "And the answer already known stands");
            } else if (changes++ == 0) {
                same(d.tickets, tickets + 1, "A typed letter that completes an answer is checked");
                d.settle(); same(d.live.asked(), asked + 1, "With one question"); agrees(d, "Typed letter");
            } else d.pass(60);
        }
        check(quiet > 0 && changes > 1, "Both kinds of typed letter were seen: " + quiet + " and " + changes);
        int asked = d.live.asked();
        d.settle();
        same(d.live.asked(), asked + 1, "Letters typed in quick succession lead to one question, for the grid as it ends up");
        check(d.puzzle.complete(), "The grid is complete now");
        agrees(d, "Grid completed by typing");
        Set<Integer>[] full = outlined(dup, NONE);
        same(d.strict, full[0], "The complete typed grid is outlined as the engine's report of that fill says"); same(d.advisory, full[1], "Possible repeats too");
        same(d.live.repeatState(), PROBLEM, "Complete with repeats: a problem"); same(d.live.repeatValue(), "! " + dup.getJSONArray("strict").length(), "Counted");
        same(text(d.row(QualityOverview.REPEATS)), text(QualityOverview.build(quality("daily-families")).category(QualityOverview.REPEATS)), "The typed grid reads as Puzzle Quality reads the same fill");

        // Deleted letter, in the answer that belongs to the family of three and to the pair.
        Shape s = shape(d.puzzle, dup);
        int cell = own(s.shared, rest(d.puzzle, dup, s.shared));
        asked = d.live.asked();
        d.erase(cell);
        check(d.live.checking(), "A deleted letter that breaks an answer is checked");
        check(apart(d.strict, minus(cells(s.shared), rest(d.puzzle, dup, s.shared))), "At once: the broken answer is no longer outlined");
        for (Puzzle.Entry e : s.tripleOnly) check(holds(d.strict, cells(e)), "At once: the two answers of the family that still stand stay outlined (" + e.key() + ")");
        for (Puzzle.Entry e : s.pairOnly) check(apart(d.strict, minus(cells(e), rest(d.puzzle, dup, e))), "At once: the one answer left of the pair is no longer outlined (" + e.key() + ")");
        same(d.live.repeatState(), PROBLEM, "A repeat that still stands is shown while the engine is asked"); check(d.live.repeatValue().startsWith("! "), "With a count: " + d.live.repeatValue());
        Set<Integer> carried = d.strict;
        d.settle();
        same(d.live.asked(), asked + 1, "One question for the deleted letter"); agrees(d, "Deleted letter");
        same(d.strict, carried, "The engine's answer confirms what was kept");
        Set<Integer> afterDelete = d.strict;

        // Undo and Redo: answers already checked are not asked for again.
        asked = d.live.asked(); int calls = engine.calls;
        check(d.undo(), "Undo");
        same(d.strict, full[0], "Undo brings the outlines back at once"); check(!d.live.checking(), "From what was already known");
        check(d.redo(), "Redo"); same(d.strict, afterDelete, "Redo shows the outlines of that grid at once");
        check(d.undo(), "Undo again"); same(d.strict, full[0], "And back");
        d.settle(); check(d.live.asked() == asked && engine.calls == calls, "Undo and Redo of checked grids ask nothing");
        agrees(d, "Undo");

        // Lock and unlock. The outlines do not change; what can be done about the repeat does.
        JSONObject lockedCase = stored("daily-locked-pair"); JSONArray lockedCells = lockedCase.getJSONObject("request").getJSONArray("cells");
        List<Puzzle.Entry> toLock = new ArrayList<>();
        for (Puzzle.Entry e : d.puzzle.entries()) if (PolicyReportTest.held(lockedCells, e.cells)) toLock.add(e);
        check(toLock.size() >= 2, "Two answers to lock");
        String before = text(d.row(QualityOverview.REPEATS));
        for (Puzzle.Entry e : toLock) d.lock(e);
        same(d.strict, full[0], "Locking changes no outline"); check(d.live.asked() == asked && !d.live.checking(), "And asks nothing");
        same(d.live.repeats().lockedConflicts, duplication("daily-locked-pair").getInt("lockedConflicts"), "Locked answers that repeat one another are counted as the engine counts them");
        same(text(d.row(QualityOverview.REPEATS)), text(QualityOverview.build(quality("daily-locked-pair")).category(QualityOverview.REPEATS)), "After locking, the drill-down shows what Puzzle Quality shows for the locked answers");
        check(!before.equals(text(d.row(QualityOverview.REPEATS))), "Which differs from before the lock");
        for (Puzzle.Entry e : toLock) d.unlock(e);
        same(text(d.row(QualityOverview.REPEATS)), before, "After unlocking it is as before"); same(d.strict, full[0], "Unlocking changes no outline either");
        d.settle(); same(d.live.asked(), asked, "Lock and unlock asked nothing");

        // 21 x 21: a deleted letter in one answer of a pair.
        Desk big = partial("partial-21"); big.show(); big.settle(); agrees(big, "21 x 21 partly filled");
        JSONArray families = stored("partial-21").getJSONObject("result").getJSONArray("families"); JSONObject pair = null;
        for (int i = 0; i < families.length(); i++) if ("strict".equals(families.getJSONObject(i).getString("kind")) && families.getJSONObject(i).getJSONArray("indexes").length() == 2 && pair == null) pair = families.getJSONObject(i);
        check(pair != null, "partial-21 has a clear pair");
        List<Puzzle.Entry> entries = big.puzzle.entries();
        Puzzle.Entry first = entries.get(pair.getJSONArray("indexes").getInt(0)), second = entries.get(pair.getJSONArray("indexes").getInt(1));
        check(holds(big.strict, cells(first, second)), "21 x 21: both answers of the pair are outlined");
        Set<Integer> rest = rest(entries, families, first, second);
        big.erase(own(first, rest));
        check(apart(big.strict, minus(cells(first, second), rest)), "21 x 21, at once: a pair with one answer broken is no longer outlined on either");
        big.settle(); agrees(big, "21 x 21 deleted letter");
        check(big.undo(), "21 x 21 Undo"); check(holds(big.strict, cells(first, second)) && !big.live.checking(), "21 x 21: Undo outlines the pair again at once");
    }

    // ---- 8. A new fill shown or applied.
    private static void fills() throws Exception {
        JSONObject c = stored("daily-advisory"), policy = c.getJSONObject("result").getJSONObject("policy"), dup = policy.getJSONObject("duplication");
        String[] solution = values(c.getJSONObject("request").getJSONArray("solution"));
        Set<Integer>[] expected = outlined(dup, NONE);
        Desk d = complete("daily-advisory", false);
        d.puzzle.suggestion = null;   // An empty grid with its blocks.
        d.show(); d.settle();
        check(d.strict.isEmpty() && d.advisory.isEmpty() && d.sent == 0, "An empty grid: nothing outlined, nothing asked");
        // The engine shows a fill, with its report.
        d.fillShown(solution, copy(policy));
        same(d.strict, expected[0], "A new fill is outlined the moment it is shown"); same(d.advisory, expected[1], "Its possible repeats too");
        check(!d.live.checking() && d.sent == 0 && d.tickets == 0, "From the fill's own report, without a question");
        // A typed letter hides the fill until the engine has checked the new grid.
        int cell = expected[0].iterator().next();
        d.type(cell, solution[cell]);
        check(d.strict.isEmpty() && d.advisory.isEmpty(), "A typed letter hides the fill, and its outlines with it, at once");
        same(d.live.repeatState(), INCOMPLETE, "The grid is incomplete again");
        d.fillShown(solution, copy(policy));
        same(d.strict, expected[0], "The fill shown again: outlined again");
        // The same fill once more, this time without a report: its answers are known from before.
        d.type(cell, " "); d.fillShown(solution, null);
        check(!d.live.checking() && d.sent == 0, "A fill whose answers were read before needs no question, with or without a report");
        same(d.strict, expected[0], "And is outlined the same way"); same(d.advisory, expected[1], "Possible repeats too");
        consistent(d, "A fill shown");
        // A report of another grid is never used: the same report with other letters on screen.
        Desk other = complete("daily-families", false); other.fillPolicy = copy(policy);
        other.show();
        check(other.live.checking() && other.strict.isEmpty(), "A report that is not about the letters on screen is not used");
        JSONObject bare = copy(policy); bare.getJSONObject("duplication").put("strict", new JSONArray()).put("advisory", new JSONArray()).put("allowed", new JSONArray());
        other = complete("daily-families", false); other.fillPolicy = bare; other.show();
        check(other.live.checking(), "Not even one that names no answer: its letter counts are not those of the grid");
        // A fill the constructor applies (a proposal, an alternative, an improvement).
        Desk a = complete("daily-families", false); JSONObject families = stored("daily-families");
        String[] fill = values(families.getJSONObject("request").getJSONArray("solution")); JSONObject report = families.getJSONObject("result").getJSONObject("policy");
        a.puzzle.keepAll(); a.puzzle.suggestion = null;
        JSONObject dupA = duplication("daily-families"); Shape s = shape(a.puzzle, dupA);
        Set<Integer> mine = minus(cells(s.shared), rest(a.puzzle, dupA, s.shared));
        int own = own(s.shared, rest(a.puzzle, dupA, s.shared));
        a.puzzle.setManualToken(own, "Q".equals(fill[own]) ? "Z" : "Q");
        a.show();
        check(apart(a.strict, mine), "An entered letter that makes another word: that answer is not outlined");
        a.fillApplied(fill, copy(report));
        same(a.strict, outlined(dupA, NONE)[0], "An applied fill is outlined the moment it is applied"); check(!a.live.checking() && a.sent == 0, "From its report");
        check(holds(a.strict, mine), "The answer the fill replaced is outlined with the others");
        check(a.undo(), "Undo of the applied fill"); check(apart(a.strict, mine), "Undo: the grid before the fill, and its outlines");
        for (Puzzle.Entry e : s.tripleOnly) check(holds(a.strict, cells(e)), "Undo: the answers that still repeat stay outlined (" + e.key() + ")");
    }

    // ---- 9. Opening another puzzle.
    private static void anotherPuzzle() throws Exception {
        Desk d = complete("daily-families", true); d.show();
        Set<Integer> first = d.strict; check(!first.isEmpty(), "The first puzzle is outlined");
        // A 21 x 21 with its fill and report.
        d.open(complete("sunday-families", true));
        Set<Integer>[] expected = outlined(duplication("sunday-families"), NONE);
        same(d.strict, expected[0], "Another puzzle: its own outlines at once"); same(d.advisory, expected[1], "And its possible repeats");
        check(!d.edits.canUndo(), "The other puzzle's history is not this one's");
        // A partly filled 15 x 15 without a report: nothing of the puzzle before stays.
        d.open(partial("partial-15"));
        check(d.strict.isEmpty() && d.advisory.isEmpty() && d.live.checking(), "Another puzzle, not yet checked: no outline of the puzzle before is left");
        d.settle(); agrees(d, "Another puzzle");
        // Another 15 x 15 with another pattern, complete, without a report.
        d.open(complete("daily-advisory", false));
        check(d.strict.isEmpty() && d.advisory.isEmpty() && d.live.checking(), "Another pattern: nothing is carried over");
        d.settle(); same(d.strict, outlined(duplication("daily-advisory"), NONE)[0], "Then its own outlines");
        // Back to a puzzle already checked in this session.
        int asked = d.live.asked();
        d.open(partial("partial-15"));
        check(!d.live.checking() && !d.strict.isEmpty(), "A puzzle checked before is outlined at once when it is opened again");
        d.settle(); same(d.live.asked(), asked, "Without a question");
    }

    // ---- 10. An answer that arrives after the grid changed is ignored.
    private static void staleAnswers() throws Exception {
        Desk d = partial("partial-15"); d.slow = true;
        JSONArray families = stored("partial-15").getJSONObject("result").getJSONArray("families"); JSONObject triple = null;
        for (int i = 0; i < families.length(); i++) if (families.getJSONObject(i).getJSONArray("indexes").length() >= 3 && triple == null) triple = families.getJSONObject(i);
        check(triple != null, "partial-15 has a family of three");
        List<Puzzle.Entry> entries = d.puzzle.entries(); Puzzle.Entry changed = entries.get(triple.getJSONArray("indexes").getInt(0));
        String letter = d.puzzle.displayedToken(changed.cells[0]);
        d.show(); d.pass(WAIT);
        same(d.held.size(), 1, "The question is with the engine");
        Object[] old = d.held.get(0);
        // The grid changes while the engine works.
        d.erase(changed.cells[0]);
        int ignored = d.ignored, draws = d.draws;
        d.release();
        same(d.ignored, ignored + 1, "The answer for the grid as it was is ignored"); same(d.draws, draws, "Nothing is redrawn for it");
        check(d.strict.isEmpty() && d.live.checking(), "No outline comes from the stale answer, and the question for the grid as it is stays open");
        d.pass(WAIT); same(d.held.size(), 1, "The question for the grid as it is now");
        d.release(); agrees(d, "After the stale answer");
        check(apart(d.strict, minus(cells(changed), rest(entries, families, changed))), "The changed answer is not outlined");
        for (int i = 1; i < triple.getJSONArray("indexes").length(); i++) check(holds(d.strict, cells(entries.get(triple.getJSONArray("indexes").getInt(i)))), "The answers of the family that still stand are");
        Set<Integer> now = d.strict;
        // The old answer arriving once more changes nothing.
        check(!d.live.answer((Long) old[0], engine.answer((JSONObject) old[1])), "A late answer to an old question is refused");
        d.show(); same(d.strict, now, "And changes nothing");
        // Edit, Undo, and an answer to the question in between: the grid is the one of before, but the answer is not for the question now open.
        d.type(changed.cells[0], letter); d.pass(WAIT); same(d.held.size(), 1, "A question for the grid with the letter back");
        Object[] between = d.held.remove(0);
        check(d.undo(), "Undo while the engine works"); same(d.strict, now, "The grid of before is outlined from what is known");
        check(!d.live.answer((Long) between[0], null), "A failure reported for an abandoned question is ignored"); check(!d.live.failed(), "It does not make this grid unchecked");
        // An answer that is about other answers than the ones asked about is not used.
        Desk e = partial("partial-15"); e.slow = true; e.show(); e.pass(WAIT);
        long ticket = (Long) e.held.remove(0)[0];
        JSONObject wrong = stored("partial-21").getJSONObject("result");
        check(e.live.answer(ticket, wrong), "An answer under the open ticket is taken"); e.show();
        check(e.strict.isEmpty() && e.live.checking(), "But one that lists other answers is not used: the check is tried again");
        e.slow = false; e.settle(); agrees(e, "After the wrong answer");
    }

    // ---- 11. Not on every keypress, never on paint, debounced, cached.
    private static void economy() throws Exception {
        Desk d = partial("partial-15"); d.show(); d.settle();
        int asked = d.live.asked(), calls = engine.calls, tickets = d.tickets;
        // Painting again and again asks nothing.
        for (int i = 0; i < 50; i++) d.show();
        d.settle();
        check(d.live.asked() == asked && engine.calls == calls && d.tickets == tickets, "Drawing the same grid again asks nothing");
        // Three deletions in quick succession, each breaking a complete answer: one question, for the last grid.
        // The four squares of the top left corner: two Across answers and two Down answers cross there.
        int size = d.puzzle.size; List<Integer> picks = Arrays.asList(0, 1, size); int fourth = size + 1;
        Puzzle.Entry a1 = d.puzzle.entryAt(0, true), a2 = d.puzzle.entryAt(size, true), d1 = d.puzzle.entryAt(0, false), d2 = d.puzzle.entryAt(1, false);
        check(a1 != null && a2 != null && d1 != null && d2 != null && a1.contains(1) && a2.contains(fourth) && d1.contains(size) && d2.contains(fourth), "The corner is open");
        for (Puzzle.Entry e : Arrays.asList(a1, a2, d1, d2)) check(whole(d.puzzle, e), "Its four answers are complete");
        d.erase(picks.get(0)); d.pass(100); d.erase(picks.get(1)); d.pass(100); d.erase(picks.get(2));
        same(d.tickets, tickets + 3, "Each change of the complete answers prepares a question");
        d.pass(WAIT - 1); same(d.live.asked(), asked, "While the grid keeps changing nothing is sent");
        d.pass(1); same(d.live.asked(), asked + 1, "Once it has been still, one question is sent");
        d.settle(); same(d.live.asked(), asked + 1, "And only that one"); agrees(d, "After three quick deletions");
        // The fourth square lies in two answers that are incomplete already: deleting it asks nothing.
        tickets = d.tickets; Set<Integer> before = d.strict;
        d.erase(fourth);
        same(d.tickets, tickets, "A deletion that breaks no complete answer asks nothing"); check(!d.live.checking(), "And the answer known stands"); same(d.strict, before, "With its outlines");
        d.settle(); same(d.live.asked(), asked + 1, "Still one question");

        // Cache: going back and forth between two grids asks once for each.
        Desk c = partial("partial-15"); c.show(); c.settle();
        JSONArray families = stored("partial-15").getJSONObject("result").getJSONArray("families");
        Puzzle.Entry member = c.puzzle.entries().get(families.getJSONObject(0).getJSONArray("indexes").getInt(0));
        int cell = member.cells[0]; String letter = c.puzzle.displayedToken(cell);
        asked = c.live.asked();
        c.erase(cell); c.settle(); same(c.live.asked(), asked + 1, "A new grid: one question");
        Set<Integer> without = c.strict;
        for (int i = 0; i < 4; i++) {
            c.type(cell, letter); check(!c.live.checking(), "A grid checked before needs no question"); agrees(c, "Back");
            c.erase(cell); check(!c.live.checking(), "Nor does the other"); same(c.strict, without, "Forth");
        }
        c.settle(); same(c.live.asked(), asked + 1, "Back and forth eight times: still one question");
        check(LiveRepeats.CACHE_SIZE >= 8 && LiveRepeats.DEBOUNCE_MS >= 200 && LiveRepeats.DEBOUNCE_MS <= 600, "The cache and the wait are in a sensible range");
    }

    // ---- 12. A check that cannot run is not a pass; it is tried once more, then offered as Retry.
    private static void failure() throws Exception {
        Desk d = partial("partial-15");
        engine.down = true;
        d.show(); d.pass(WAIT);
        check(d.live.checking() && d.sent == 1, "The first failure is followed by another try");
        d.pass(WAIT);
        same(d.sent, 2, "Two tries");
        check(d.live.failed() && !d.live.checking(), "Then the check is marked as not run");
        same(d.live.repeatState(), UNCHECKED, "Not checked"); same(d.live.repeatValue(), "?", "Its symbol alone"); same(d.live.repeatSummary(), "Could not run", "In words");
        consistent(d, "A check that could not run");
        check(d.strict.isEmpty() && d.advisory.isEmpty(), "Nothing is outlined");
        QualityOverview.Category row = d.row(QualityOverview.REPEATS);
        check(row.state == UNCHECKED && row.items.size() == 1 && row.items.get(0).action(QualityOverview.Action.Kind.RETRY) != null, "The drill-down offers Retry");
        for (int i = 0; i < 5; i++) d.show();
        d.settle(); same(d.sent, 2, "It is not asked again by itself");
        // Retry, with the engine working again.
        engine.down = false;
        d.live.retry(); d.show();
        check(d.live.checking(), "Retry asks again");
        d.settle(); same(d.sent, 3, "One question"); agrees(d, "After Retry");
        // A failure does not stick to the next grid.
        engine.down = true;
        Puzzle.Entry e = null; for (Puzzle.Entry x : d.puzzle.entries()) if (x.across && whole(d.puzzle, x) && e == null) e = x;
        String letter = d.puzzle.displayedToken(e.cells[0]);
        d.erase(e.cells[0]); d.settle(); check(d.live.failed(), "The engine is down again");
        engine.down = false;
        d.type(e.cells[0], letter);
        check(!d.live.failed() && !d.live.checking(), "The grid checked before is known"); agrees(d, "After a failure elsewhere");
    }

    // ---- 13. What the two indicators say.
    private static void indicators() throws Exception {
        Desk d = complete("daily-families", true); d.show();
        PolicyReport.Pangram pg = d.live.pangram(); int missing = pg.missing.size();
        check(missing >= 2 && missing <= 8, "daily-families misses a few letters");
        same(d.live.pangramValue(), "! " + (26 - missing) + "/26", "The indicator shows the count");
        same(d.live.pangramCaptions(), Arrays.asList(pg.missingText(), missing + " missing", "Pangram"), "The line under it: the letters, then their number, then the name; the row uses the first that fits");
        same(d.live.pangramSpoken(), "Pangram: Problem. Missing " + pg.missingText(), "In words");
        // A waiver is never a pass. It covers a grid whose every letter is entered.
        d.puzzle.keepAll(); d.puzzle.waivers.add("pangram"); d.puzzle.waivers.add("duplication"); d.show();
        same(d.live.pangramState(), WAIVED, "A waived pangram is waived"); same(d.live.pangramValue(), "~ " + (26 - missing) + "/26", "And shown so");
        check(d.live.pangramSpoken().startsWith("Pangram: Waived. "), "In words: " + d.live.pangramSpoken());
        same(d.live.repeatState(), WAIVED, "Waived repeats are waived"); same(d.live.repeatValue(), "~ " + d.live.repeats().strict.size(), "Still counted");
        check(d.live.repeatSpoken().startsWith("Repeats: Waived. ") && d.live.repeatSpoken().contains("waived"), "In words: " + d.live.repeatSpoken());
        same(d.strict, outlined(duplication("daily-families"), NONE)[0], "A waived repeat is still a repeat on the grid: only allowed and dismissed ones lose their outline");
        same(text(d.row(QualityOverview.REPEATS)), text(waivedQuality()), "And the drill-down shows it as Puzzle Quality does");
        // A pangram.
        Desk clean = complete("daily-clean", true); clean.show();
        same(clean.live.pangramValue(), "✓ 26/26", "A pangram"); same(clean.live.pangramCaptions(), Arrays.asList("Pangram"), "Nothing missing to list"); same(clean.live.pangramSpoken(), "Pangram: Passed. All 26 letters", "In words");
        // Prefer.
        Desk prefer = complete("daily-families-prefer", true); prefer.show();
        same(prefer.live.pangramState(), ADVISORY, "Under Prefer missing letters are an advisory"); same(prefer.live.pangramValue(), "● " + (26 - missing) + "/26", "Shown so");
        // A partly filled grid misses many letters: the count always fits.
        Desk few = partial("partial-empty"); few.show();
        same(few.live.pangramValue(), "… 0/26", "An empty grid"); same(few.live.pangramCaptions().get(1), "26 missing", "The number of missing letters is the short wording");
        same(few.live.pangramState(), INCOMPLETE, "Incomplete, not a problem");
        // Nothing here is long: the row has to fit them at 360 dp.
        for (String id : new String[] { "daily-families", "daily-advisory", "daily-allowed-all", "sunday-families", "daily-clean" }) {
            Desk x = complete(id, true); x.show();
            check(x.live.pangramValue().length() <= 7 && x.live.repeatValue().length() <= 5, id + ": the values are a symbol and a count");
            for (String caption : x.live.repeatCaptions()) check(caption.length() <= 11, id + ": a short caption: " + caption);
            same(x.live.pangramCaptions().get(x.live.pangramCaptions().size() - 1), "Pangram", id + ": the name is always the last wording");
            consistent(x, id);
        }
    }

    private static QualityOverview.Category waivedQuality() throws Exception {
        QualityOverview.Input in = quality("daily-families");
        in.puzzle.keepAll(); in.puzzle.waivers.add("pangram"); in.puzzle.waivers.add("duplication"); in.lockCells = null;
        return QualityOverview.build(in).category(QualityOverview.REPEATS);
    }

    // ---- 14. Where a letter is, for the Pangram drill-down.
    private static void letterPlaces() throws Exception {
        for (String id : new String[] { "daily-clean", "sunday-families" }) {
            Desk d = complete(id, true); Puzzle p = d.puzzle;
            for (char letter = 'A'; letter <= 'Z'; letter++) {
                Set<Integer> shown = new TreeSet<>();
                for (int i = 0; i < p.manual.length; i++) if (!p.blocks[i] && p.displayedToken(i).indexOf(letter) >= 0) shown.add(i);
                List<Puzzle.Entry> places = LiveRepeats.places(p, letter);
                Set<Integer> covered = new TreeSet<>(), keys = new TreeSet<>(); int last = -1;
                for (Puzzle.Entry e : places) {
                    boolean has = false; for (int cell : e.cells) if (shown.contains(cell)) { has = true; covered.add(cell); }
                    check(has, id + " " + letter + ": every answer listed shows the letter");
                    check(e.cells[0] >= last, id + " " + letter + ": in grid order"); last = e.cells[0];
                    check(keys.add(e.cells[0] * 2 + (e.across ? 0 : 1)), id + " " + letter + ": each answer once");
                }
                same(covered, shown, id + " " + letter + ": every square that shows the letter is in a listed answer");
                check(places.size() <= shown.size(), id + " " + letter + ": no more answers than squares");
                same(places.isEmpty(), shown.isEmpty(), id + " " + letter + ": a missing letter has no place");
            }
        }
    }
}
