package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Puzzle Quality overview as data (CrossStudio 1.1): which category gets which state from
 * which input, the order of the rows, every count, what stays collapsed, and the actions offered.
 * QualityScreen only draws this model, so what these checks fix is what the screen shows.
 *
 * Inputs are puzzles built from the stored requests of fixtures/quality-1.1/reviews.json with the
 * real engine's stored answers, at 15 x 15 and 21 x 21, plus hand-edited copies of real answers
 * for the states a catalog fill does not produce. As in PolicyReportTest, nothing here depends on
 * which answers the classifier ties together: expectations about repeats are derived from the
 * stored answer through PolicyReport, so the suite holds after the fixtures are regenerated.
 */
public final class QualityOverviewTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static void same(Object actual, Object expected, String what) { check(expected == null ? actual == null : expected.equals(actual), what + ": expected <" + expected + "> but was <" + actual + ">"); }

    private static final CheckState PROBLEM = CheckState.PROBLEM, ADVISORY = CheckState.ADVISORY, INCOMPLETE = CheckState.INCOMPLETE, UNCHECKED = CheckState.UNCHECKED,
        WAIVED = CheckState.WAIVED, OFF = CheckState.OFF, PASSED = CheckState.PASSED, NOT_APPLICABLE = CheckState.NOT_APPLICABLE;
    private static final PolicyReport.Kind STRICT = PolicyReport.Kind.STRICT, POSSIBLE = PolicyReport.Kind.ADVISORY, ALLOWED = PolicyReport.Kind.ALLOWED;
    private static final QualityOverview.Action.Kind IMPROVE_AROUND = QualityOverview.Action.Kind.IMPROVE_AROUND, IMPROVE_FILL = QualityOverview.Action.Kind.IMPROVE_FILL,
        ALLOW = QualityOverview.Action.Kind.ALLOW, STOP_ALLOWING = QualityOverview.Action.Kind.STOP_ALLOWING, DISMISS = QualityOverview.Action.Kind.DISMISS,
        RESTORE_DISMISSED = QualityOverview.Action.Kind.RESTORE_DISMISSED, ALL_CLUES = QualityOverview.Action.Kind.ALL_CLUES, THEMES = QualityOverview.Action.Kind.THEMES,
        SUBMISSION = QualityOverview.Action.Kind.SUBMISSION, RETRY = QualityOverview.Action.Kind.RETRY, CUSTOM = QualityOverview.Action.Kind.CUSTOM;
    private static final List<String> USUAL = Arrays.asList(QualityOverview.GRID, QualityOverview.PANGRAM, QualityOverview.REPEATS, QualityOverview.FILL, QualityOverview.THEME,
        QualityOverview.CLUES, QualityOverview.PUBLISHER);
    private static final List<String> GRID_KEYS = Arrays.asList("op", "width", "height", "cells", "solution", "policy");
    private static final Set<String> NONE = Collections.emptySet();

    private static List<JSONObject> cases;
    /** Every kind of action some case offered, so the suite can tell that none is left untested. */
    private static final Set<QualityOverview.Action.Kind> offered = EnumSet.noneOf(QualityOverview.Action.Kind.class);

    public static void main(String[] args) throws Exception {
        cases = PolicyReportTest.cases(args[0]);
        requests();
        everyReview();
        partlyFilled();
        earlyStage();
        handEditedRepeats();
        waiversAndAllowances();
        reviewStates();
        pangramRows();
        gridRows();
        fillRows();
        themeRows();
        clueRows();
        publisherRows();
        ordering();
        dismissals();
        texts();
        check(offered.equals(EnumSet.allOf(QualityOverview.Action.Kind.class)), "Every action the screen can offer is offered in some case here: " + offered);
        System.out.println("PASS QualityOverviewTest: " + assertions + " assertions");
    }

    // ---- Inputs.

    static FillSettings.Resolved rules(String pangram, String duplication) {
        FillSettings.Resolved r = new FillSettings.Resolved();
        r.advanced = true; r.pangram = pangram; r.duplication = duplication; r.intensity = "balanced"; r.rareLetters = "JKQVXZ"; r.rareTarget = 2; r.budgetSeconds = 30;
        return r;
    }

    /** The overview's input for a stored case: the puzzle the request describes, the rules it states, the engine's stored answer. */
    private static QualityOverview.Input input(JSONObject c) throws Exception {
        JSONObject request = c.getJSONObject("request");
        QualityOverview.Input in = new QualityOverview.Input();
        if (c.has("grid")) {
            in.puzzle = PolicyReportTest.puzzle(c.getJSONObject("grid"));
            in.puzzle.allowedRepeats.addAll(PolicyReportTest.strings(request.getJSONArray("allowedRepeats")));
            in.rules = rules("require", "require");
        } else {
            JSONObject policy = request.getJSONObject("policy");
            in.puzzle = PolicyReportTest.puzzle(request);
            in.puzzle.allowedRepeats.addAll(PolicyReportTest.strings(policy.optJSONArray("allowedRepeats")));
            in.rules = PolicyReportTest.rules(policy);
            in.lockCells = PolicyReportTest.strings(request.getJSONArray("cells")).toArray(new String[0]);
            in.options = new JSONObject();
            for (String key : request.keySet()) if (!GRID_KEYS.contains(key)) in.options.put(key, request.get(key));
        }
        in.reviewState = QualityOverview.Review.READY; in.review = c.getJSONObject("result");
        in.publisher = SubmissionProfiles.Publisher.GENERAL; in.preflight = SubmissionProfiles.preflight(SubmissionBridge.fromPuzzle(in.puzzle), in.publisher);
        return in;
    }

    private static QualityOverview.Input input(String id) throws Exception { return input(PolicyReportTest.one(cases, id)); }

    private static List<QualityOverview.Item> all(QualityOverview.Category c) { List<QualityOverview.Item> out = new ArrayList<>(c.items); out.addAll(c.settled); return out; }

    /** The row with exactly this title, open or settled. */
    private static QualityOverview.Item row(QualityOverview.Category c, String title) {
        for (QualityOverview.Item item : all(c)) if (item.title.equals(title)) return item;
        return null;
    }

    private static Puzzle.Entry entry(Puzzle p, int number, boolean across) {
        for (Puzzle.Entry e : p.entries()) if (e.number == number && e.across == across) return e;
        return null;
    }

    /**
     * Builds the overview and checks what must hold for every one: seven rows, open work first,
     * counts that add up, nothing green that holds anything unsettled, keys that can be saved.
     */
    private static QualityOverview built(QualityOverview.Input in) {
        QualityOverview o = QualityOverview.build(in);
        same(o.categories.size(), 7, "Seven rows"); same(new TreeSet<>(o.order()), new TreeSet<>(USUAL), "The seven categories, each once");
        int dismissed = 0; QualityOverview.Category before = null;
        for (QualityOverview.Category c : o.categories) {
            check(o.category(c.id) == c && c.state != null && !c.title.isEmpty() && !c.summary.isEmpty() && !c.stateWord().isEmpty(), c.id + " has a state, a title and a summary");
            if (before != null) {
                int a = QualityOverview.rank(before.state), b = QualityOverview.rank(c.state);
                check(a < b || a == b && USUAL.indexOf(before.id) < USUAL.indexOf(c.id), "Rows with open work come first by priority, the rest in the usual order: " + o.order());
            }
            before = c;
            int open = 0; CheckState worst = null, last = null;
            for (QualityOverview.Item item : c.items) {
                check(item.state != null && item.state != PASSED && item.state != OFF && item.state != NOT_APPLICABLE, c.id + ": \"" + item.title + "\" is listed with the open rows only because it is not settled");
                check(last == null || last.ordinal() <= item.state.ordinal(), c.id + ": open rows are listed by priority");
                last = item.state; worst = CheckState.worst(worst, item.state);
                if (item.state == PROBLEM || item.state == ADVISORY) open++;
            }
            for (QualityOverview.Item item : c.settled) {
                check(item.state == null || item.state == PASSED || item.state == OFF || item.state == NOT_APPLICABLE, c.id + ": \"" + item.title + "\" is collapsed only because it is settled or a statistic");
                worst = CheckState.worst(worst, item.state);
            }
            same(c.open, open, c.id + ": open count is its problems and advisories");
            check(worst == null || c.state.ordinal() <= worst.ordinal(), c.id + " never reads better than its worst row");
            if (c.state == PASSED) for (QualityOverview.Item item : all(c)) check(item.state == null || item.state == PASSED || item.state == NOT_APPLICABLE, c.id + " is green only when every check in it passed: " + item.title);
            // Satisfied checks and statistics stay behind one more tap exactly when open rows come first.
            same(c.hidesSettled(), !c.items.isEmpty() && !c.settled.isEmpty(), c.id + ": collapsed part");
            dismissed += c.dismissed;
            same(c.summary.endsWith(" · " + c.dismissed + " dismissed"), c.dismissed > 0, c.id + ": a row with dismissed advisories says so in its summary: " + c.summary);
            check(c.spoken().equals(c.title + ": " + c.stateWord() + ". " + c.summary), c.id + ": spoken form");
            List<QualityOverview.Action> actions = new ArrayList<>(c.actions);
            for (QualityOverview.Item item : all(c)) {
                check(!item.title.isEmpty() && item.basis != null && item.detail != null, c.id + ": a row has a title and a basis");
                same(item.stateWord().isEmpty(), item.state == null, c.id + ": every state has a word, a statistic has none: " + item.title);
                actions.addAll(item.actions);
            }
            for (QualityOverview.Action a : actions) {
                offered.add(a.kind);
                check(a.label != null && !a.label.isEmpty(), c.id + ": an action has a label");
                if (a.kind == IMPROVE_AROUND) check(a.ref != null && entry(in.puzzle, a.ref.number, a.ref.across) != null, c.id + ": Improve around names an answer of the grid");
                if (a.kind == ALLOW || a.kind == STOP_ALLOWING) { check(!a.keys.isEmpty(), c.id + ": an allowance names its words"); for (String key : a.keys) check(key.matches("[A-Z]{2,21}"), c.id + ": the allowance " + key + " can be saved"); }
                if (a.kind == DISMISS) check(a.keys.size() == 1 && QualityOverview.savable(a.keys.get(0)), c.id + ": the dismissal " + a.keys + " can be saved with the puzzle");
                if (a.kind == CUSTOM) check(a.run != null, c.id + ": a host action can run");
            }
        }
        same(o.dismissed, dismissed, "The dismissed advisories of the rows add up");
        return o;
    }

    // ---- The engine command is built in pure Java and is exactly what the fixtures were asked.
    private static void requests() throws Exception {
        int reviews = 0, ownLocks = 0, partial = 0;
        for (JSONObject c : cases) {
            JSONObject request = c.getJSONObject("request"); String id = c.getString("id");
            if ("qualityReview".equals(request.getString("op"))) {
                if (request.getInt("width") < 15) continue;
                QualityOverview.Input in = input(c);
                String options = in.options.toString();
                check(QualityOverview.request(in).similar(request), id + ": the review command is the stored request");
                same(in.options.toString(), options, id + ": the puzzle's vocabulary settings are copied, not changed");
                reviews++;
                // Where the locked squares are whole locked answers, the puzzle's own explicit locks give the same command.
                if (Arrays.asList(PolicyReport.lockCells(in.puzzle)).equals(PolicyReportTest.strings(request.getJSONArray("cells")))) {
                    in.lockCells = null; ownLocks++;
                    check(QualityOverview.request(in).similar(request), id + ": the command built from the puzzle's own locks is the stored request");
                }
            } else if (c.has("grid")) {
                QualityOverview.Input in = input(c); partial++;
                check(QualityOverview.request(in).similar(request), id + ": for a partly filled grid the repeat check of its complete answers is asked");
                in.rules.duplication = "prefer";
                check(QualityOverview.request(in).similar(request), id + ": the same under Prefer");
                in.rules.duplication = "off";
                check(QualityOverview.request(in) == null, id + ": with the repeat rule off a partly filled grid needs no engine call");
            }
        }
        check(reviews >= 20 && ownLocks >= 18 && partial >= 3, "Requests compared: " + reviews + " reviews, " + ownLocks + " from the puzzle's own locks, " + partial + " partial grids");
        QualityOverview.Input bare = input("daily-clean"); bare.options = null;
        JSONObject command = QualityOverview.request(bare);
        check(command.getString("op").equals("qualityReview") && command.getInt("width") == 15 && command.getJSONArray("solution").length() == 225 && command.getJSONArray("cells").length() == 225
            && command.getJSONObject("policy").getString("duplication").equals("require") && !command.has("minScore"), "Without vocabulary settings the command still carries the grid and the rules");
        QualityOverview.Input wrong = input("daily-locked-pair"); wrong.lockCells = new String[] { "A" };
        check(QualityOverview.request(wrong).similar(PolicyReportTest.one(cases, "daily-locked-pair").getJSONObject("request")), "A lock array of the wrong size is ignored for the puzzle's own locks");
    }

    // ---- Every stored review, both sizes: the rows follow from the engine's answer.
    private static void everyReview() throws Exception {
        int seen = 0, sunday = 0;
        for (JSONObject c : cases) {
            JSONObject request = c.getJSONObject("request"), result = c.getJSONObject("result"); String id = c.getString("id");
            if (!"qualityReview".equals(request.getString("op")) || request.getInt("width") < 15) continue;
            seen++; if (request.getInt("width") == 21) sunday++;
            QualityOverview.Input in = input(c);
            QualityOverview o = built(in);
            PolicyReport report = PolicyReport.ofReview(result, in.rules.duplication);
            boolean model = result.optBoolean("model", true);

            QualityOverview.Category pangram = o.category(QualityOverview.PANGRAM);
            CheckState ps = PolicyReport.pangramState(report.pangram, true, false);
            same(pangram.state, ps, id + ": the pangram row shows the state the grid's indicator shows");
            same(pangram.summary, report.pangram.summary(ps), id + ": pangram summary");
            if (ps == PROBLEM || ps == ADVISORY) {
                QualityOverview.Item missing = row(pangram, "Missing " + report.pangram.missingText());
                check(missing != null && missing.state == ps && missing.basis == QualityOverview.Basis.RULE && missing.action(IMPROVE_FILL) != null, id + ": every missing letter is listed, with Improve fill");
                same(pangram.open, 1, id + ": one open pangram row");
            }
            if (ps == PASSED) check(pangram.items.isEmpty() && row(pangram, "All 26 letters appear").state == PASSED, id + ": a pangram is one passed row");
            if (ps == OFF) check(pangram.items.isEmpty() && row(pangram, "Pangram rule off").state == OFF, id + ": a pangram rule that is off is shown as off");
            check(row(pangram, "Rare letters " + report.pangram.rareText()) != null, id + ": rare letter counts stay available");

            QualityOverview.Category repeats = o.category(QualityOverview.REPEATS);
            if ("off".equals(in.rules.duplication)) {
                check(repeats.state == OFF && repeats.summary.equals("Rule off") && repeats.items.isEmpty() && row(repeats, "Repeat rule off").state == OFF, id + ": a repeat rule that is off is shown as off, never as passed");
            } else if (!model) {
                check(repeats.state == UNCHECKED && repeats.summary.equals("Not checked") && repeats.items.size() == 1 && repeats.items.get(0).action(RETRY) != null, id + ": without the word data repeats are not checked, with Retry");
            } else repeatRows(id, in, repeats, report.repeats, true);

            QualityOverview.Category fill = o.category(QualityOverview.FILL);
            JSONObject policy = result.getJSONObject("policy");
            JSONArray weak = policy.optJSONArray("weakAnswers"), crossings = result.getJSONArray("crossings");
            int weakRows = 0, crossRows = 0;
            for (QualityOverview.Item item : fill.items) { if (item.title.startsWith("Weak answer")) weakRows++; if (item.title.equals("Two uncommon answers cross")) crossRows++; }
            same(weakRows, weak == null ? 0 : Math.min(12, weak.length()), id + ": one row per weak answer");
            same(crossRows, crossings.length(), id + ": one row per crossing of two uncommon answers");
            for (int i = 0; weak != null && i < Math.min(12, weak.length()); i++) {
                QualityOverview.Item item = null;
                for (QualityOverview.Item x : fill.items) if (("weak:" + weak.getString(i)).equals(x.dismissKey())) item = x;
                check(item != null && item.state == ADVISORY && item.basis == QualityOverview.Basis.HEURISTIC, id + ": the weak answer " + weak.getString(i) + " is an advisory that can be dismissed");
                check(item.refs.size() == 1 && item.refs.get(0).answer.equals(weak.getString(i)) && item.action(IMPROVE_AROUND).ref == item.refs.get(0), id + ": it names the answer and offers to improve around it");
            }
            for (int i = 0; i < crossings.length(); i++) {
                String key = "cross:" + crossings.getJSONObject(i).getInt("cell"); QualityOverview.Item item = null;
                for (QualityOverview.Item x : fill.items) if (key.equals(x.dismissKey())) item = x;
                check(item != null && item.refs.size() == 2 && item.action(IMPROVE_AROUND) != null, id + ": a crossing names both answers");
            }
            same(fill.state, fill.open > 0 ? ADVISORY : model ? PASSED : UNCHECKED, id + ": fill state");
            same(fill.actions.size() == 1 && fill.actions.get(0).kind == IMPROVE_FILL, fill.open > 0, id + ": Improve fill is offered when something is open");
            if (!model) check(row(fill, "Crossings and patterns were not checked").action(RETRY) != null && fill.summary.toLowerCase(Locale.ROOT).contains("not checked"), id + ": without the word data the fill checks say so");
            else if (fill.open == 0) check(row(fill, "No weak answers or uncommon crossings").state == PASSED, id + ": a clean fill is one passed row");
            String scale = "quality".equals(policy.optString("valueKind")) ? "quality" : "source score";
            int automatic = policy.getInt("automaticAnswers"), total = in.puzzle.entries().size();
            QualityOverview.Item average = null;
            for (QualityOverview.Item item : fill.settled) if (item.title.startsWith("Average " + scale + " ") || item.title.equals("No automatic answers to score")) average = item;
            check(average != null && average.state == null, id + ": the average is a statistic, on the scale the engine used (" + scale + ")");
            same(average.title.equals("No automatic answers to score"), policy.isNull("averageValue"), id + ": no average without automatic answers");
            same(average.detail, automatic < total ? QualityOverview.count(total - automatic, "locked answer") + " not scored" : "", id + ": locked answers are named as not scored");
        }
        check(seen >= 20 && sunday >= 3, "Reviews read at both sizes: " + seen + ", of which 21 x 21: " + sunday);
    }

    /** The repeat rows against the families read by PolicyReport: one row per repeated word, each with every answer and the right actions. */
    private static void repeatRows(String id, QualityOverview.Input in, QualityOverview.Category c, PolicyReport.Repeats rep, boolean complete) {
        Puzzle p = in.puzzle; boolean require = "require".equals(in.rules.duplication), waived = PolicyReport.waiverCovers(p, "duplication");
        CheckState state = PolicyReport.repeatState(rep, complete, waived, p.dismissed);
        same(c.state, state, id + ": the repeat row shows the state the grid's indicator shows");
        same(c.summary, rep.summary(state, p.dismissed) + (c.dismissed > 0 ? " · " + c.dismissed + " dismissed" : ""), id + ": the repeat summary counts repeated words by kind");
        int rows = 0, open = rep.openAdvisories(p.dismissed).size();
        for (QualityOverview.Item item : all(c)) if (!item.refs.isEmpty()) rows++;
        same(rows, rep.count(STRICT) + open + rep.count(ALLOWED), id + ": one row per repeated word, never one per pair of answers");
        same(c.dismissed, rep.count(POSSIBLE) - open, id + ": dismissed possible repeats are counted");
        for (PolicyReport.Family f : rep.strict) {
            QualityOverview.Item item = row(c, f.key);
            check(item != null && c.items.contains(item), id + ": the clear repeat " + f.key + " has a row of its own");
            same(item.state, waived ? WAIVED : require ? PROBLEM : ADVISORY, id + ": state of the clear repeat " + f.key);
            same(item.stateWord(), waived ? "Waived repeat" : "Repeat", id + ": a clear repeat is named as one, whatever the rule");
            same(item.basis, QualityOverview.Basis.RULE, id + ": a clear repeat is the constructor's rule");
            members(id, p, item, f);
            check(item.detail.startsWith(f.reasonText() + " · " + f.members.size() + " answers"), id + ": reason and number of answers of " + f.key + ": " + item.detail);
            same(item.detail.contains("locked answers repeat"), f.lockedConflict, id + ": a repeat among locked answers says so");
            same(item.detail.contains("waived"), waived, id + ": a waived repeat says so");
            allow(id, item, f); improve(id, item, f, complete);
            check(item.action(DISMISS) == null && item.action(STOP_ALLOWING) == null, id + ": a clear repeat is fixed or allowed, not dismissed");
        }
        for (PolicyReport.Family f : rep.advisory) {
            QualityOverview.Item item = row(c, f.key + " · possible");
            if (p.dismissed.contains(f.dismissKey())) { check(item == null, id + ": a dismissed possible repeat has no row"); continue; }
            check(item != null && item.state == ADVISORY && item.basis == QualityOverview.Basis.HEURISTIC && item.stateWord().equals("Possible repeat"), id + ": the possible repeat " + f.key + " reads as possible, not as a clear repeat");
            same(item.dismissKey(), f.dismissKey(), id + ": a possible repeat can be dismissed under the 1.0 key");
            members(id, p, item, f); allow(id, item, f); improve(id, item, f, complete);
        }
        for (PolicyReport.Family f : rep.allowed) {
            QualityOverview.Item item = row(c, f.key + " · allowed");
            check(item != null && item.state == WAIVED && item.stateWord().equals("Allowed repeat") && item.detail.startsWith("Allowed in this puzzle"), id + ": the allowed repeat " + f.key + " is shown as allowed, not as passed");
            members(id, p, item, f);
            QualityOverview.Action stop = item.action(STOP_ALLOWING);
            check(stop != null && !stop.keys.isEmpty() && stop.keys.equals(f.allowedBy(p.allowedRepeats)), id + ": Stop allowing names the puzzle's allowances that cover " + f.key);
            check(item.action(ALLOW) == null && item.action(IMPROVE_AROUND) == null && item.action(DISMISS) == null, id + ": an allowed repeat offers only Stop allowing");
        }
        same(c.open, (waived ? 0 : rep.count(STRICT)) + open, id + ": open repeats");
        if (complete && rep.count(STRICT) == 0 && open == 0 && rep.count(ALLOWED) > 0) check(c.state == WAIVED && c.stateWord().equals("Allowed"), id + ": only allowed repeats: the row reads Allowed, not Passed");
        same(row(c, "No repeated words") != null, state == PASSED, id + ": \"No repeated words\" is claimed exactly when the check passed");
        if (state == PASSED) check(c.items.isEmpty() && row(c, "No repeated words").state == PASSED, id + ": a clean check is one passed row");
    }

    /** Every member with number, direction and answer, each an answer of the grid, so each can be tapped. */
    private static void members(String id, Puzzle p, QualityOverview.Item item, PolicyReport.Family f) {
        same(item.refs.size(), f.members.size() + f.possible.size(), id + ": every answer of " + f.key + " is listed");
        for (int k = 0; k < item.refs.size(); k++) {
            boolean possible = k >= f.members.size();
            PolicyReport.Member m = possible ? f.possible.get(k - f.members.size()) : f.members.get(k); QualityOverview.Ref r = item.refs.get(k);
            check(r.number == m.number && r.across == m.across && r.answer.equals(m.answer) && !r.clue, id + ": " + f.key + " lists " + m.shortLabel() + " " + m.answer);
            same(r.note, possible ? "possible" : m.locked ? "locked" : "", id + ": note on " + m.shortLabel());
            Puzzle.Entry e = entry(p, r.number, r.across);
            check(e != null && p.displayedWord(e).equals(r.answer), id + ": " + r.shortLabel() + " is an answer on the grid, so tapping it can go there");
        }
    }

    private static void allow(String id, QualityOverview.Item item, PolicyReport.Family f) {
        QualityOverview.Action a = item.action(ALLOW);
        same(a != null, !f.allowKeys().isEmpty(), id + ": Allow is offered for " + f.key + " exactly when an allowance has an effect");
        if (a != null) same(a.keys, f.allowKeys(), id + ": allowing " + f.key + " saves every word of the family");
    }

    /** Improve: only on a complete fill, never for a repeat among locked answers, and around the shortest unlocked answer (the later one of equals). */
    private static void improve(String id, QualityOverview.Item item, PolicyReport.Family f, boolean complete) {
        PolicyReport.Member target = null;
        if (complete && !f.lockedConflict) {
            int shortest = Integer.MAX_VALUE;
            for (PolicyReport.Member m : f.members) if (!m.locked) shortest = Math.min(shortest, m.cells.length);
            for (PolicyReport.Member m : f.members) if (!m.locked && m.cells.length == shortest) target = m;
        }
        QualityOverview.Action a = item.action(IMPROVE_AROUND);
        same(a != null, target != null, id + ": Improve is offered for " + f.key + " exactly when a search could cure it");
        if (a != null) check(a.ref.number == target.number && a.ref.across == target.across && a.label.equals("Improve around " + target.shortLabel()), id + ": Improve targets " + target.shortLabel() + " for " + f.key + ", got " + a.label);
    }

    // ---- A grid with open squares: repeats among the complete answers, nothing passed.
    private static void partlyFilled() throws Exception {
        int seen = 0;
        for (JSONObject c : cases) {
            if (!c.has("grid")) continue;
            seen++;
            String id = c.getString("id"); JSONObject request = c.getJSONObject("request");
            QualityOverview.Input in = input(c); Puzzle p = in.puzzle;
            QualityOverview o = built(in);
            int open = 0, compared = 0;
            for (int i = 0; i < p.manual.length; i++) if (!p.blocks[i] && p.manual[i] == ' ') open++;
            for (int i = 0; i < request.getJSONArray("words").length(); i++) if (!request.getJSONArray("words").isNull(i)) compared++;
            QualityOverview.Category fill = o.category(QualityOverview.FILL), repeats = o.category(QualityOverview.REPEATS), pangram = o.category(QualityOverview.PANGRAM);
            check(fill.state == INCOMPLETE && fill.summary.equals(QualityOverview.count(open, "open square")) && fill.actions.isEmpty(), id + ": an unfinished fill is incomplete, with its open squares counted");
            PolicyReport.Repeats rep = PolicyReport.Repeats.ofFamilies(c.getJSONObject("result"), PolicyReport.slots(p, null), "require", p.allowedRepeats);
            repeatRows(id, in, repeats, rep, false);
            check(repeats.state != PASSED, id + ": a partial comparison is never passed");
            QualityOverview.Item partial = row(repeats, "Compared " + compared + " of " + QualityOverview.count(p.entries().size(), "answer"));
            check(partial != null && partial.state == null, id + ": the row says how many answers were compared");
            for (QualityOverview.Item item : repeats.items) check(item.action(IMPROVE_AROUND) == null, id + ": Improve needs a complete fill");
            PolicyReport.Pangram local = PolicyReport.Pangram.count(tokens(p), "require", "JKQVXZ", 2, false);
            same(pangram.state, local.all() ? PASSED : INCOMPLETE, id + ": missing letters in an unfinished grid are incomplete, not a problem");
            same(pangram.summary, local.summary(pangram.state), id + ": pangram summary of an unfinished grid");
            for (QualityOverview.Item item : pangram.items) check(item.action(IMPROVE_FILL) == null && item.detail.contains("grid not complete"), id + ": no Improve for an unfinished grid");

            // Under Prefer a clear repeat is an advisory and still named as a repeat.
            in.rules.duplication = "prefer";
            QualityOverview preferred = built(in);
            same(preferred.category(QualityOverview.REPEATS).state, rep.count(STRICT) + rep.count(POSSIBLE) > 0 ? ADVISORY : INCOMPLETE, id + ": repeat state under Prefer");
            repeatRows(id + " (prefer)", in, preferred.category(QualityOverview.REPEATS), PolicyReport.Repeats.ofFamilies(c.getJSONObject("result"), PolicyReport.slots(p, null), "prefer", p.allowedRepeats), false);
            in.rules.duplication = "require";

            // An answer to another grid is not shown: the puzzle changed since it was asked.
            int cell = -1;
            for (Puzzle.Entry e : p.entries()) if (cell < 0 && p.displayedWord(e).matches("[A-Z]{3,}")) cell = e.cells[0];
            if (cell >= 0) {
                String kept = p.fixedToken(cell);
                p.setManualToken(cell, kept.equals("Q") ? "X" : "Q");
                QualityOverview.Category stale = built(in).category(QualityOverview.REPEATS);
                check(stale.state == UNCHECKED && stale.summary.equals("Could not run") && stale.items.get(0).action(RETRY) != null, id + ": a stale answer is not shown; the row offers Retry");
                p.setManualToken(cell, kept);
            }
            // Nothing was asked and nothing came back.
            in.review = null;
            QualityOverview.Category unasked = built(in).category(QualityOverview.REPEATS);
            check(unasked.state == UNCHECKED && unasked.summary.equals("Not checked"), id + ": without an answer repeats are not checked");
        }
        check(seen >= 3, "Partly filled grids read: " + seen);
    }

    private static String[] tokens(Puzzle p) {
        String[] tokens = new String[p.manual.length];
        for (int i = 0; i < tokens.length; i++) tokens[i] = p.blocks[i] ? "." : p.displayedToken(i);
        return tokens;
    }

    // ---- A puzzle at the start of construction: nothing is a failure yet, and nothing unchecked is green.
    private static void earlyStage() throws Exception {
        for (SubmissionProfiles.Publisher publisher : SubmissionProfiles.Publisher.values()) for (QualityOverview.Review review : QualityOverview.Review.values()) {
            QualityOverview.Input in = input("partial-empty");
            in.publisher = publisher; in.preflight = SubmissionProfiles.preflight(SubmissionBridge.fromPuzzle(in.puzzle), publisher);
            in.reviewState = review; if (review != QualityOverview.Review.READY) in.review = null;
            QualityOverview o = built(in);
            String what = "An empty grid, " + publisher + ", review " + review;
            for (QualityOverview.Category c : o.categories) {
                check(c.state != PROBLEM, what + ": " + c.id + " is not a problem: " + c.summary);
                for (QualityOverview.Item item : all(c)) check(item.state != PROBLEM, what + ": nothing is red: " + item.title);
                same(c.state == PASSED, c.id.equals(QualityOverview.GRID), what + ": only the block pattern has passed anything: " + c.id);
            }
            QualityOverview.Category clues = o.category(QualityOverview.CLUES);
            int answers = in.puzzle.entries().size();
            check(clues.state == INCOMPLETE && clues.summary.equals("0 of " + answers + " written") && clues.open == 0, what + ": missing clues are incomplete, not failures");
            QualityOverview.Item missing = row(clues, answers + " missing");
            check(missing.state == INCOMPLETE && missing.refs.size() == 8 && missing.moreRefs == answers - 8 && missing.refs.get(0).clue, what + ": the missing clues open the clue, eight listed and the rest counted");
            same(o.category(QualityOverview.FILL).state, INCOMPLETE, what + ": no fill yet");
            same(o.category(QualityOverview.PANGRAM).state, INCOMPLETE, what + ": no letters yet");
            same(o.category(QualityOverview.THEME).state, INCOMPLETE, what + ": no theme answers listed yet");
            same(o.category(QualityOverview.REPEATS).state, review == QualityOverview.Review.READY ? INCOMPLETE : UNCHECKED, what + ": repeats");
            QualityOverview.Category pub = o.category(QualityOverview.PUBLISHER);
            check(pub.state == INCOMPLETE || pub.state == ADVISORY, what + ": the publisher row lists work to finish, perhaps something to review");
            for (QualityOverview.Item item : pub.items) check(item.basis == QualityOverview.Basis.PUBLISHER, what + ": publisher rows are tagged as the publisher's");
        }
        // A brand-new grid of each size, before any answer from the engine.
        for (int size : new int[] { 15, 21 }) {
            QualityOverview.Input in = new QualityOverview.Input();
            in.puzzle = new Puzzle(size); in.rules = rules("require", "require");
            in.preflight = SubmissionProfiles.preflight(SubmissionBridge.fromPuzzle(in.puzzle), in.publisher);
            QualityOverview o = built(in);
            for (QualityOverview.Category c : o.categories) check(c.state != PROBLEM && (c.state != PASSED || c.id.equals(QualityOverview.GRID)), "A new " + size + " grid: " + c.id + " is neither red nor falsely green");
            same(o.category(QualityOverview.REPEATS).summary, "Checking…", "A new grid: repeats wait for the engine");
            same(o.category(QualityOverview.FILL).summary, QualityOverview.count(size * size, "open square"), "A new grid: every square is open");
            in.rules = rules("off", "off");
            QualityOverview quiet = built(in);
            check(quiet.category(QualityOverview.PANGRAM).state == OFF && quiet.category(QualityOverview.REPEATS).state == OFF, "Rules that are off read as off on a new grid");
        }
    }

    /** A copy of a stored review with its repeat section replaced by hand-written families over real answers of that grid. */
    private static JSONObject withFamilies(JSONObject result, String mode, JSONArray lockedRepeats, JSONObject... families) throws Exception {
        JSONObject copy = new JSONObject(result.toString());
        JSONObject dup = PolicyReportTest.duplication(mode, families);
        if (lockedRepeats != null) dup.put("lockedRepeats", lockedRepeats).put("lockedConflicts", lockedRepeats.length());
        copy.getJSONObject("policy").put("duplication", dup).put("qualifies", false);
        return copy;
    }

    /** An answer of a stored review as a family member, with the lock flag given. */
    private static JSONObject member(JSONObject result, int index, boolean locked) throws Exception {
        JSONObject a = result.getJSONArray("answers").getJSONObject(index);
        return new JSONObject().put("number", a.getInt("number")).put("direction", a.getInt("direction")).put("word", a.getString("word")).put("locked", locked).put("authored", locked).put("cells", a.getJSONArray("cells"));
    }

    // ---- Repeat rows for the cases a catalog fill does not produce, on hand-edited copies of a real review.
    private static void handEditedRepeats() throws Exception {
        JSONObject c = PolicyReportTest.one(cases, "daily-clean"), result = c.getJSONObject("result");
        JSONArray answers = result.getJSONArray("answers");
        // Answers by length, to choose a short and a long one and two of equal length.
        int shortOne = -1, longOne = -1, equalA = -1, equalB = -1;
        for (int i = 0; i < answers.length(); i++) {
            int n = answers.getJSONObject(i).getJSONArray("cells").length();
            if (n == 3 && shortOne < 0) shortOne = i;
            if (n >= 7 && longOne < 0) longOne = i;
            if (n == 5) { if (equalA < 0) equalA = i; else if (equalB < 0) equalB = i; }
        }
        check(shortOne >= 0 && longOne >= 0 && equalA >= 0 && equalB >= 0, "The clean daily grid has answers of the lengths this case needs");
        // Five more answers for the families with locked members, so every answer has one lock state throughout.
        List<Integer> spare = new ArrayList<>();
        for (int i = 0; i < answers.length() && spare.size() < 5; i++) if (i != shortOne && i != longOne && i != equalA && i != equalB) spare.add(i);
        JSONObject first = PolicyReportTest.family("strict", "shared", "AAA", member(result, longOne, false), member(result, shortOne, false), member(result, equalA, false));
        JSONObject tie = PolicyReportTest.family("strict", "stem", "BBB", member(result, equalA, false), member(result, equalB, false)).put("also", PolicyReportTest.array(member(result, longOne, false)));
        JSONObject held = PolicyReportTest.family("strict", "same", "CCC", member(result, spare.get(0), true), member(result, spare.get(1), true), member(result, spare.get(2), false));
        JSONObject allLocked = PolicyReportTest.family("strict", "same", "DDD", member(result, spare.get(3), true), member(result, spare.get(4), true));
        JSONObject tooLong = PolicyReportTest.family("strict", "shared", "ABCDEFGHIJKLMNOPQRSTUV", member(result, equalA, false), member(result, equalB, false));
        JSONObject similar = PolicyReportTest.family("advisory", "similar", "EEE", member(result, equalA, false), member(result, equalB, false));
        JSONObject possible = PolicyReportTest.family("advisory", "possible", "FFF", member(result, equalA, false), member(result, shortOne, false));
        JSONArray lockedGroups = PolicyReportTest.array(new JSONObject().put("key", "CCC").put("answers", PolicyReportTest.array(member(result, spare.get(0), true), member(result, spare.get(1), true))));

        QualityOverview.Input in = input(c);
        in.review = withFamilies(result, "require", lockedGroups, first, tie, held, allLocked, tooLong, similar, possible);
        QualityOverview o = built(in);
        QualityOverview.Category rep = o.category(QualityOverview.REPEATS);
        PolicyReport.Repeats read = PolicyReport.ofReview(in.review, "require").repeats;
        repeatRows("hand-edited", in, rep, read, true);
        same(rep.state, PROBLEM, "Clear repeats under Require"); same(rep.summary, "5 repeats · 2 possible", "Five repeated words and two possible ones, however many answers each ties");
        same(rep.open, 7, "Seven open rows");
        JSONObject shortAnswer = answers.getJSONObject(shortOne), tieAnswer = answers.getJSONObject(equalB);
        same(row(rep, "AAA").action(IMPROVE_AROUND).ref.number, shortAnswer.getInt("number"), "Improve goes to the shortest answer of the family");
        same(row(rep, "BBB").action(IMPROVE_AROUND).ref.number, tieAnswer.getInt("number"), "Of two answers of equal length the later one");
        check(row(rep, "BBB").detail.startsWith("Repeated word · 2 answers") && row(rep, "BBB").refs.size() == 3 && row(rep, "BBB").refs.get(2).note.equals("possible"), "A reason from a newer classifier reads as a repeated word; the possible member is listed as possible");
        check(row(rep, "CCC").action(IMPROVE_AROUND) == null && row(rep, "CCC").detail.contains("locked answers repeat") && row(rep, "CCC").action(ALLOW) != null, "Locked answers that repeat: no search cures it, an allowance does");
        check(row(rep, "CCC").refs.get(0).note.equals("locked") && row(rep, "CCC").refs.get(2).note.isEmpty(), "Locked members are marked");
        check(row(rep, "DDD").action(IMPROVE_AROUND) == null && !row(rep, "DDD").detail.contains("locked answers repeat"), "Nothing to improve when every member is locked; a conflict is claimed only when the engine reports one");
        check(row(rep, "ABCDEFGHIJKLMNOPQRSTUV").action(ALLOW) == null, "A word that cannot be saved is not offered for allowing");
        check(row(rep, "EEE · possible").action(ALLOW) != null && row(rep, "FFF · possible").action(ALLOW) == null, "Two nearly identical answers can be allowed; an uncertain split only dismissed");
        check(row(rep, "EEE · possible").action(DISMISS) != null && row(rep, "FFF · possible").action(DISMISS) != null, "Both possible repeats can be dismissed");
        // Clear and possible repeats differ in words and in tag, not only in color.
        check(row(rep, "AAA").stateWord().equals("Repeat") && row(rep, "EEE · possible").stateWord().equals("Possible repeat")
            && row(rep, "AAA").basis != row(rep, "EEE · possible").basis, "A clear repeat and a possible one read differently");

        // The same families under Prefer: amber, and still told apart.
        in.rules.duplication = "prefer"; in.review = withFamilies(result, "prefer", null, first, similar);
        QualityOverview.Category preferred = built(in).category(QualityOverview.REPEATS);
        check(preferred.state == ADVISORY && row(preferred, "AAA").state == ADVISORY && row(preferred, "EEE · possible").state == ADVISORY, "Under Prefer both are advisories");
        check(row(preferred, "AAA").stateWord().equals("Repeat") && row(preferred, "AAA").title.equals("AAA") && row(preferred, "EEE · possible").stateWord().equals("Possible repeat"), "And the row still says which is a clear repeat");
        same(preferred.summary, "1 repeat · 1 possible", "Summary under Prefer");

        // Dismissing a possible repeat: gone from the rows, counted, and the row is not quietly clean.
        in.rules.duplication = "require"; in.review = withFamilies(result, "require", null, possible);
        in.puzzle.dismissed.add("near:FFF");
        QualityOverview dismissed = built(in);
        QualityOverview.Category d = dismissed.category(QualityOverview.REPEATS);
        check(d.state == PASSED && d.dismissed == 1 && d.summary.equals("No repeated words · 1 dismissed") && dismissed.dismissed == 1, "A dismissed possible repeat leaves a count behind: " + d.summary);
        QualityOverview.Item again = row(d, "1 dismissed advisory");
        check(again != null && again.action(RESTORE_DISMISSED).keys.equals(Collections.singletonList("near:FFF")), "The row can bring its dismissed advisories back");
        repeatRows("dismissed", in, d, PolicyReport.ofReview(in.review, "require").repeats, true);
    }

    // ---- Waivers and allowances are shown as such, never as passed.
    private static void waiversAndAllowances() throws Exception {
        // Every square entered (the fill was kept) and both requirements waived.
        QualityOverview.Input kept = input("daily-locked-all");
        JSONObject real = kept.review;
        JSONObject twoClear = withFamilies(real, "require", null, PolicyReportTest.family("strict", "shared", "AAA", member(real, 0, true), member(real, 1, true)),
            PolicyReportTest.family("strict", "same", "BBB", member(real, 2, true), member(real, 3, true)));
        kept.review = twoClear;
        PolicyReport report = PolicyReport.ofReview(kept.review, "require");
        check(!report.pangram.all() && report.repeats.strict.size() == 2, "The kept fill misses both requirements");
        QualityOverview before = built(kept);
        check(before.category(QualityOverview.PANGRAM).state == PROBLEM && before.category(QualityOverview.REPEATS).state == PROBLEM, "Without a waiver both are problems");
        kept.puzzle.waivers.add("pangram"); kept.puzzle.waivers.add("duplication");
        QualityOverview o = built(kept);
        QualityOverview.Category pangram = o.category(QualityOverview.PANGRAM), repeats = o.category(QualityOverview.REPEATS);
        check(pangram.state == WAIVED && pangram.summary.equals("Waived · missing " + report.pangram.missingBrief()), "A waived pangram is shown as waived, with what is missing: " + pangram.summary);
        check(pangram.items.size() == 1 && pangram.items.get(0).state == WAIVED && pangram.items.get(0).detail.contains("waived: you kept this fill") && pangram.open == 0, "The waived row says why");
        check(repeats.state == WAIVED && repeats.stateWord().equals("Waived") && repeats.summary.equals("2 repeats waived") && repeats.open == 0, "Waived repeats are counted as waived, not as none: " + repeats.summary);
        check(row(repeats, "AAA").state == WAIVED && row(repeats, "AAA").stateWord().equals("Waived repeat") && row(repeats, "No repeated words") == null, "Each waived repeat stays listed");
        repeatRows("waived", kept, repeats, report.repeats, true);
        // The engine's own answer for the kept fill, whatever the classifier finds in it.
        kept.review = real;
        repeatRows("waived, real answer", kept, built(kept).category(QualityOverview.REPEATS), PolicyReport.ofReview(real, "require").repeats, true);
        check(built(kept).category(QualityOverview.PANGRAM).state == WAIVED && built(kept).category(QualityOverview.REPEATS).state != PASSED || PolicyReport.ofReview(real, "require").repeats.families().isEmpty(), "A waiver never reads as passed");
        // The waiver belongs to the kept fill: another fill on screen is judged again.
        QualityOverview.Input other = input("daily-families");
        other.review = withFamilies(other.review, "require", null, PolicyReportTest.family("strict", "shared", "AAA", member(other.review, 0, false), member(other.review, 1, false)));
        other.puzzle.waivers.add("pangram"); other.puzzle.waivers.add("duplication");
        QualityOverview fresh = built(other);
        check(fresh.category(QualityOverview.PANGRAM).state == PROBLEM && fresh.category(QualityOverview.REPEATS).state == PROBLEM, "A waiver does not cover a fill that was never kept");

        // Every clear repeat allowed: the row reads Allowed and each repeat can be un-allowed.
        QualityOverview.Input allowed = input("daily-allowed-all");
        PolicyReport.Repeats rep = PolicyReport.ofReview(allowed.review, "require").repeats;
        QualityOverview.Category row = built(allowed).category(QualityOverview.REPEATS);
        repeatRows("daily-allowed-all", allowed, row, rep, true);
        if (rep.count(STRICT) == 0 && rep.count(POSSIBLE) == 0 && rep.count(ALLOWED) > 0)
            check(row.state == WAIVED && row.stateWord().equals("Allowed") && row.summary.equals(rep.count(ALLOWED) + " allowed") && row.open == 0 && row(row, "No repeated words") == null, "Allowed repeats are listed as allowed: " + row.summary);

        // The same by hand, so the allowed row and Stop allowing are covered whatever the classifier
        // finds in the stored fills: one repeat allowed by its word, one by the name of an answer.
        QualityOverview.Input byHand = input("daily-clean");
        JSONObject base = byHand.review; String named = base.getJSONArray("answers").getJSONObject(2).getString("word");
        byHand.review = withFamilies(base, "require", null, PolicyReportTest.family("allowed", "shared", "AAA", member(base, 0, false), member(base, 1, false)),
            PolicyReportTest.family("allowed", "same", "BBB", member(base, 2, false), member(base, 3, false)));
        byHand.puzzle.allowedRepeats.add("AAA"); byHand.puzzle.allowedRepeats.add(named); byHand.puzzle.allowedRepeats.add("UNRELATED");
        QualityOverview.Category only = built(byHand).category(QualityOverview.REPEATS);
        repeatRows("allowed by hand", byHand, only, PolicyReport.ofReview(byHand.review, "require").repeats, true);
        check(only.state == WAIVED && only.stateWord().equals("Allowed") && only.summary.equals("2 allowed") && only.open == 0 && row(only, "No repeated words") == null, "Only allowed repeats: the row reads Allowed, never Passed: " + only.summary);
        QualityOverview.Item byWord = row(only, "AAA · allowed"), byName = row(only, "BBB · allowed");
        check(byWord.state == WAIVED && byWord.stateWord().equals("Allowed repeat") && byWord.detail.equals("Allowed in this puzzle · shared word · 2 answers") && byWord.refs.size() == 2, "An allowed repeat keeps its answers and says it is allowed: " + byWord.detail);
        same(byWord.action(STOP_ALLOWING).keys, Collections.singletonList("AAA"), "Stop allowing names the allowed word");
        same(byName.action(STOP_ALLOWING).keys, Collections.singletonList(named), "Stop allowing names the answer that was allowed by name");
        check(byWord.action(ALLOW) == null && byWord.action(IMPROVE_AROUND) == null && byWord.action(DISMISS) == null, "An allowed repeat offers nothing else");
        // With a clear repeat beside them the row is a problem again and the allowed ones stay listed as allowed.
        byHand.review = withFamilies(base, "require", null, PolicyReportTest.family("allowed", "shared", "AAA", member(base, 0, false), member(base, 1, false)),
            PolicyReportTest.family("strict", "same", "CCC", member(base, 4, false), member(base, 5, false)));
        QualityOverview.Category mixed = built(byHand).category(QualityOverview.REPEATS);
        check(mixed.state == PROBLEM && mixed.summary.equals("1 repeat · 1 allowed") && row(mixed, "AAA · allowed").state == WAIVED && row(mixed, "CCC").state == PROBLEM && mixed.open == 1, "A clear repeat beside an allowed one: " + mixed.summary);
        same(mixed.items.get(0), row(mixed, "CCC"), "The open repeat comes before the allowed one");
    }

    // ---- The engine's answer pending, failed, stale or without the word data.
    private static void reviewStates() throws Exception {
        QualityOverview.Input in = input("daily-families");
        JSONObject result = in.review;
        PolicyReport.Pangram local = PolicyReport.Pangram.count(tokens(in.puzzle), "require", "JKQVXZ", 2, false);

        in.reviewState = QualityOverview.Review.PENDING; in.review = null;
        QualityOverview pending = built(in);
        QualityOverview.Category repeats = pending.category(QualityOverview.REPEATS), fill = pending.category(QualityOverview.FILL);
        check(repeats.state == UNCHECKED && repeats.summary.equals("Checking…") && repeats.items.isEmpty() && repeats.settled.isEmpty(), "While the engine works repeats are not checked yet");
        check(fill.state == UNCHECKED && fill.summary.equals("Checking…") && fill.items.isEmpty(), "And neither is the fill");
        same(pending.category(QualityOverview.PANGRAM).state, PolicyReport.pangramState(local, true, false), "The pangram row does not wait: letters are counted locally");
        same(pending.category(QualityOverview.PANGRAM).summary, local.summary(PolicyReport.pangramState(local, true, false)), "With the same summary");

        for (int variant = 0; variant < 4; variant++) {
            in.reviewState = variant == 0 ? QualityOverview.Review.FAILED : QualityOverview.Review.READY;
            in.review = variant == 2 ? new JSONObject().put("ok", false).put("error", "x") : variant == 3 ? new JSONObject().put("ok", true) : null;
            QualityOverview failed = built(in);
            String what = new String[] { "A failed review", "No answer for a complete grid", "An engine error", "An answer without a report" }[variant];
            for (String id : new String[] { QualityOverview.REPEATS, QualityOverview.FILL }) {
                QualityOverview.Category c = failed.category(id);
                check(c.state == UNCHECKED && c.summary.equals("Could not run") && c.items.size() == 1 && c.items.get(0).state == UNCHECKED && c.items.get(0).action(RETRY) != null, what + ": " + id + " is not checked and offers Retry");
            }
        }
        // The grid changed after the review was asked: the old answer is not shown.
        in.reviewState = QualityOverview.Review.READY; in.review = result;
        same(built(in).category(QualityOverview.REPEATS).state, PolicyReport.repeatState(PolicyReport.ofReview(result, "require").repeats, true, false, NONE), "The current review is shown");
        // A review asked under another repeat rule is not shown either.
        in.rules.duplication = "prefer";
        check(built(in).category(QualityOverview.REPEATS).summary.equals("Could not run") && built(in).category(QualityOverview.FILL).state == UNCHECKED, "A review under another rule is not shown");
        in.rules.duplication = "require";
        Puzzle.Entry e = in.puzzle.entries().get(0);
        in.puzzle.setManualToken(e.cells[0], in.puzzle.displayedToken(e.cells[0]).equals("Q") ? "X" : "Q");
        QualityOverview stale = built(in);
        check(stale.category(QualityOverview.REPEATS).state == UNCHECKED && stale.category(QualityOverview.FILL).state == UNCHECKED, "A review of another fill is not shown");

        // A rule that is off is off at every stage, never checking and never green.
        for (QualityOverview.Review review : QualityOverview.Review.values()) {
            QualityOverview.Input off = input("daily-clean");
            off.rules = rules("off", "off"); off.reviewState = review; if (review != QualityOverview.Review.READY) off.review = null;
            QualityOverview o = built(off);
            check(o.category(QualityOverview.REPEATS).state == OFF && o.category(QualityOverview.REPEATS).summary.equals("Rule off"), "Repeat rule off, review " + review);
            QualityOverview.Category pangram = o.category(QualityOverview.PANGRAM);
            check(pangram.state == OFF && pangram.summary.equals("Rule off") && row(pangram, "Pangram rule off").detail.equals("All 26 letters appear"), "Pangram rule off, review " + review + ": the fact is still shown, the row is not green");
        }

        // Without the word data: repeats not checked, fill checks say so, each with Retry.
        QualityOverview.Input blind = input("daily-no-model");
        QualityOverview o = built(blind);
        check(o.category(QualityOverview.REPEATS).state == UNCHECKED && row(o.category(QualityOverview.REPEATS), "Repeats need the word-quality data, which could not be loaded").action(RETRY) != null, "No word data: repeats");
        check(o.category(QualityOverview.FILL).state != PASSED && row(o.category(QualityOverview.FILL), "Crossings and patterns were not checked").state == UNCHECKED, "No word data: fill");
        blind.rules.duplication = "off";
        same(built(blind).category(QualityOverview.REPEATS).state, OFF, "No word data and the rule off: off");
    }

    // ---- Pangram and rare letters.
    private static void pangramRows() throws Exception {
        QualityOverview.Input clean = input("daily-clean");
        QualityOverview.Category passed = built(clean).category(QualityOverview.PANGRAM);
        check(passed.state == PASSED && passed.summary.equals("All 26 letters") && passed.open == 0 && !passed.hidesSettled(), "A pangram: one passed row, shown at once");
        same(row(passed, "All 26 letters appear").detail, "Pangram required", "The passed row names the rule");
        QualityOverview.Input twice = input("daily-double");
        QualityOverview.Category goal = built(twice).category(QualityOverview.PANGRAM);
        PolicyReport.Pangram read = PolicyReport.ofReview(twice.review, "require").pangram;
        check(read.doubleGoal, "The double pangram goal is on in this case");
        check(row(goal, read.doubleMissing.isEmpty() ? "Double pangram: every letter appears twice" : "Double pangram: fewer than two of " + PolicyReport.join(" ", read.doubleMissing)) != null, "The double pangram goal has a row of its own");
        check(row(goal, "Rare letters " + read.rareText()).detail.startsWith("Target 3 each"), "The rare-letter target is shown");

        QualityOverview.Input prefer = input("daily-families-prefer");
        QualityOverview.Category advisory = built(prefer).category(QualityOverview.PANGRAM);
        check(advisory.state == ADVISORY && advisory.items.get(0).detail.equals("Pangram preferred") && advisory.items.get(0).action(IMPROVE_FILL) != null, "A preferred pangram that is missing letters is an advisory");
        QualityOverview.Input require = input("daily-families");
        QualityOverview.Category problem = built(require).category(QualityOverview.PANGRAM);
        check(problem.state == PROBLEM && problem.items.get(0).detail.equals("Pangram required") && problem.hidesSettled(), "A required pangram that is missing letters is a problem; the statistics stay collapsed behind it");
        QualityOverview.Input off = input("daily-families-off");
        QualityOverview.Category none = built(off).category(QualityOverview.PANGRAM);
        PolicyReport.Pangram counted = PolicyReport.ofReview(off.review, "off").pangram;
        same(row(none, "Pangram rule off").detail, counted.countText() + " · missing " + counted.missingText(), "With the rule off the count is still a fact");
    }

    // ---- Grid and structure.
    private static QualityOverview.Category gridOf(Puzzle p) throws Exception {
        QualityOverview.Input in = new QualityOverview.Input();
        in.puzzle = p; in.rules = rules("off", "off");
        return built(in).category(QualityOverview.GRID);
    }

    private static void gridRows() throws Exception {
        Puzzle open = new Puzzle(15);
        QualityOverview.Category c = gridOf(open);
        check(c.state == PASSED && c.summary.equals("30 answers · 0 blocks") && c.items.isEmpty(), "An open 15 x 15 grid is sound");
        check(row(c, "Connected, every answer three squares or longer").state == PASSED && row(c, "30 answers · 0 blocks · 225 white squares") != null && row(c, "Rotational symmetry") != null
            && row(c, "Three-letter answers").detail.equals("0 of 30 answers (0%)"), "The counts are listed as facts");
        open.setManualToken(4, "STAR"); open.circles[4] = true; open.circles[5] = true;
        c = gridOf(open);
        check(row(c, "1 rebus square") != null && row(c, "2 circled squares") != null, "Rebus and circled squares are counted");

        Puzzle shortAnswer = new Puzzle(15); shortAnswer.blocks[1] = true;
        c = gridOf(shortAnswer);
        check(c.state == PROBLEM && c.summary.equals("Answer under three squares") && c.items.size() == 1 && c.items.get(0).title.equals(shortAnswer.structuralIssue()) && c.open == 1, "An answer under three squares is a problem: " + c.summary);
        check(row(c, "No rotational symmetry") != null && c.hidesSettled(), "The facts stay available behind the problem");
        Puzzle split = new Puzzle(15); for (int x = 0; x < 15; x++) split.blocks[7 * 15 + x] = true;
        same(gridOf(split).summary, "White squares disconnected", "Disconnected white squares");
        Puzzle none = new Puzzle(15); Arrays.fill(none.blocks, true);
        QualityOverview.Input empty = new QualityOverview.Input(); empty.puzzle = none; empty.rules = rules("require", "require");
        QualityOverview o = built(empty);
        same(o.category(QualityOverview.GRID).summary, "No white squares", "No white squares");
        check(o.category(QualityOverview.CLUES).state == NOT_APPLICABLE && o.category(QualityOverview.CLUES).summary.equals("No answers yet"), "Without answers the clue row does not apply");
        same(o.order().get(0), QualityOverview.GRID, "The structural problem comes first");

        // Many three-letter answers: the count is a fact, the threshold a heuristic that can be dismissed.
        Puzzle threes = new Puzzle(15);
        for (int y = 0; y < 15; y++) if (y < 6 || y > 8) for (int x : new int[] { 3, 7, 11 }) threes.blocks[y * 15 + x] = true;
        check(threes.structuralIssue() == null, "The three-letter pattern is a sound grid");
        c = gridOf(threes);
        QualityOverview.Item many = row(c, "Many three-letter answers");
        check(c.state == ADVISORY && many.state == ADVISORY && many.basis == QualityOverview.Basis.HEURISTIC && many.detail.equals("51 of 66 answers (77%)") && "grid:THREE".equals(many.dismissKey()), "Many three-letter answers are an advisory: " + (many == null ? null : many.detail));
        // The collapsed row says why it is amber, not only how big the grid is.
        same(c.summary, "51 three-letter answers (77%)", "The summary names the open advisory");
        check(row(c, "66 answers · 36 blocks · 189 white squares") != null, "The counts stay among the facts");
        threes.dismissed.add("grid:THREE");
        c = gridOf(threes);
        check(c.state == PASSED && c.dismissed == 1 && c.summary.equals("66 answers · 36 blocks · 1 dismissed") && row(c, "Three-letter answers").detail.equals("51 of 66 answers (77%)"), "Dismissed, the count stays as a fact and the row says one advisory was dismissed: " + c.summary);
    }

    // ---- Fill quality and crossings, on hand-edited copies of a real review.
    private static void fillRows() throws Exception {
        JSONObject c = PolicyReportTest.one(cases, "daily-clean");
        QualityOverview.Input in = input(c);
        JSONObject edited = quiet(new JSONObject(c.getJSONObject("result").toString()));
        JSONArray answers = edited.getJSONArray("answers"), weak = new JSONArray(); List<String> words = new ArrayList<>();
        for (int i = 0; i < answers.length() && words.size() < 14; i++) { String w = answers.getJSONObject(i).getString("word"); if (!words.contains(w)) { words.add(w); weak.put(w); } }
        edited.getJSONObject("policy").put("weakAnswers", weak);
        // Two answers that cross, as the engine lists a crossing: the shared square and both answers.
        int first = 0, second = -1, shared = -1;
        for (int j = 1; j < answers.length() && second < 0; j++) for (int a = 0; a < answers.getJSONObject(0).getJSONArray("cells").length(); a++) for (int b = 0; b < answers.getJSONObject(j).getJSONArray("cells").length(); b++)
            if (second < 0 && answers.getJSONObject(0).getJSONArray("cells").getInt(a) == answers.getJSONObject(j).getJSONArray("cells").getInt(b)) { second = j; shared = answers.getJSONObject(0).getJSONArray("cells").getInt(a); }
        edited.put("crossings", PolicyReportTest.array(new JSONObject().put("cell", shared).put("answers", PolicyReportTest.array(first, second)), new JSONObject().put("cell", 3).put("answers", PolicyReportTest.array(0, 999)), "junk"));
        answers.getJSONObject(3).put("flags", PolicyReportTest.array("abbreviation"));
        List<String> partials = new ArrayList<>();
        for (int i = 10; i < 20; i++) { answers.getJSONObject(i).put("flags", PolicyReportTest.array("partial")); partials.add(answers.getJSONObject(i).getString("word")); }
        in.review = edited;
        QualityOverview.Category fill = built(in).category(QualityOverview.FILL);
        int weakRows = 0; for (QualityOverview.Item item : fill.items) if (item.title.equals("Weak answer")) weakRows++;
        same(weakRows, 12, "Twelve weak answers are listed"); check(row(fill, "2 more weak answers").state == ADVISORY, "The rest are counted");
        QualityOverview.Item crossing = row(fill, "Two uncommon answers cross");
        check(crossing.refs.size() == 2 && ("cross:" + shared).equals(crossing.dismissKey()) && crossing.detail.startsWith("Row " + (shared / 15 + 1) + ", column " + (shared % 15 + 1)), "A crossing names its square and both answers; a damaged entry is skipped");
        QualityOverview.Item abbreviation = row(fill, "1 likely abbreviation");
        check(abbreviation.refs.size() == 1 && ("abbr:" + answers.getJSONObject(3).getString("word")).equals(abbreviation.dismissKey()), "A likely abbreviation names its answer");
        QualityOverview.Item partial = row(fill, "10 likely partial phrases");
        String key = "partial:" + PolicyReport.join(",", new ArrayList<>(new TreeSet<>(partials)));
        check(partial.refs.size() == 8 && partial.moreRefs == 2, "Eight answers are listed and the rest counted");
        same(partial.dismissKey(), QualityOverview.savable(key) ? key : null, "Dismiss is offered only when the key can be saved with the puzzle");
        same(fill.state, ADVISORY, "Heuristics are advisories, never problems"); same(fill.open, 16, "Open fill rows");
        same(fill.summary, "14 weak · 1 crossing · 1 abbreviation · 10 partials", "The summary counts each kind");
        check(fill.actions.size() == 1 && fill.actions.get(0).kind == IMPROVE_FILL && fill.hidesSettled(), "Improve fill is offered; the average stays collapsed");
        for (QualityOverview.Item item : fill.items) same(item.basis, QualityOverview.Basis.HEURISTIC, "Fill advisories are heuristics: " + item.title);

        // Dismissing a weak answer removes its row and is counted on this row.
        in.puzzle.dismissed.add("weak:" + words.get(0));
        QualityOverview.Category less = built(in).category(QualityOverview.FILL);
        check(less.dismissed == 1 && less.summary.equals("13 weak · 1 crossing · 1 abbreviation · 10 partials · 1 dismissed"), "One weak answer dismissed: " + less.summary);
        in.puzzle.dismissed.clear();

        // The same review without the word data: the pattern checks did not run.
        edited.put("model", false); edited.getJSONObject("policy").put("weakAnswers", new JSONArray()).put("valueKind", "source score").put("averageValue", JSONObject.NULL); edited.put("crossings", new JSONArray());
        for (int i = 0; i < answers.length(); i++) answers.getJSONObject(i).remove("flags");
        QualityOverview.Category blind = built(in).category(QualityOverview.FILL);
        check(blind.state == UNCHECKED && blind.summary.equals("Crossings not checked") && row(blind, "Crossings and patterns were not checked").action(RETRY) != null && row(blind, "No automatic answers to score") != null, "Without the word data: " + blind.summary);

        QualityOverview.Category locked = built(input("daily-locked-all")).category(QualityOverview.FILL);
        int total = input("daily-locked-all").puzzle.entries().size();
        check(row(locked, "No automatic answers to score").detail.equals(total + " locked answers not scored"), "A fully locked grid has nothing to score, and says so");
        QualityOverview.Input standard = input("daily-clean");
        standard.review = quiet(new JSONObject(standard.review.toString()));
        standard.review.getJSONObject("policy").put("valueKind", "source score").put("averageValue", 50).put("automaticAnswers", 60);
        QualityOverview.Category scored = built(standard).category(QualityOverview.FILL);
        check(row(scored, "Average source score 50 over 60 automatic answers").detail.equals((standard.puzzle.entries().size() - 60) + " locked answers not scored") && scored.state == PASSED, "With Advanced off the average is a source score, and is named so");
        standard.review.getJSONObject("policy").put("valueKind", "quality").put("averageValue", 70.3);
        check(row(built(standard).category(QualityOverview.FILL), "Average quality 70.3 over 60 automatic answers") != null, "With Advanced on it is a quality value, with one decimal when there is one");
    }

    // ---- Theme and Required Words: the theme list, plus rows the host supplies as data.
    private static void themeRows() throws Exception {
        QualityOverview.Input in = input("daily-clean"); Puzzle p = in.puzzle;
        QualityOverview.Category c = built(in).category(QualityOverview.THEME);
        check(c.state == INCOMPLETE && c.summary.equals("No theme answers listed") && c.items.get(0).action(SUBMISSION) != null && c.actions.get(0).kind == THEMES, "No theme answers listed is incomplete, with the way to the theme workshop");
        p.themeless = true;
        c = built(in).category(QualityOverview.THEME);
        check(c.state == NOT_APPLICABLE && c.summary.equals("Themeless") && c.items.isEmpty() && c.settled.isEmpty() && c.actions.get(0).kind == THEMES, "A themeless puzzle: the row does not apply, and is not green");
        p.themeless = false;
        List<String> long2 = new ArrayList<>();
        for (Puzzle.Entry e : p.entries()) if (e.cells.length >= 7 && long2.size() < 2) long2.add(p.displayedWord(e));
        p.themeWords.add(new Puzzle.ThemeWord(long2.get(0), false));
        c = built(in).category(QualityOverview.THEME);
        check(c.state == PASSED && c.summary.equals("1 theme answer in the grid") && row(c, "No revealer is marked") != null, "One theme answer placed");
        p.themeWords.add(new Puzzle.ThemeWord(long2.get(1).toLowerCase(Locale.ROOT), true));
        c = built(in).category(QualityOverview.THEME);
        check(c.state == PASSED && c.summary.equals("All 2 theme answers in the grid") && row(c, "Revealer " + long2.get(1)) != null && row(c, "All 2 theme answers in the grid").state == PASSED, "Both placed, the revealer named");
        p.themeWords.add(new Puzzle.ThemeWord("ZZZNOTHERE", false));
        c = built(in).category(QualityOverview.THEME);
        QualityOverview.Item missing = row(c, "Not in the grid: ZZZNOTHERE");
        check(c.state == PROBLEM && c.summary.equals("1 of 3 theme answers not in the grid") && missing.state == PROBLEM && missing.detail.equals("2 of 3 placed") && c.open == 1, "A theme answer missing from a complete grid is a problem");
        QualityOverview.Input partial = input("partial-15");
        partial.puzzle.themeWords.add(new Puzzle.ThemeWord("ZZZNOTHERE", false));
        c = built(partial).category(QualityOverview.THEME);
        check(c.state == INCOMPLETE && row(c, "Not in the grid: ZZZNOTHERE").state == INCOMPLETE, "In an unfinished grid it is only incomplete");

        // Rows from the host: data only, so features can add rows without touching the layout.
        final boolean[] ran = { false };
        QualityOverview.Input host = input("daily-clean"); host.puzzle.themeless = true;
        // A copy of the review without repeats or fill advisories, whatever the classifier finds in the
        // stored fill, so that the order of the rows depends on the host rows alone.
        host.review = quiet(withFamilies(host.review, "require", null));
        String before = built(host).order().toString();
        QualityOverview.Item lost = new QualityOverview.Item(PROBLEM, "MOONLIGHT is no longer in the grid", "Theme answer").ref(17, true, "").action("Place again", new Runnable() { public void run() { ran[0] = true; } });
        QualityOverview.Item unplaced = new QualityOverview.Item(INCOMPLETE, QualityOverview.Basis.RULE, "2 required words not placed", "OREO, JET");
        QualityOverview.Item placed = new QualityOverview.Item(PASSED, "3 required words placed", "");
        QualityOverview.Item statistic = new QualityOverview.Item(null, "5 required words", null);
        host.themeRows = Arrays.asList(unplaced, placed, null, lost, statistic); host.themeNote = " 5 required words ";
        QualityOverview o = built(host);
        c = o.category(QualityOverview.THEME);
        check(c.state == PROBLEM && c.open == 1 && c.summary.equals("Themeless · 5 required words"), "Host rows decide the state and the note joins the summary: " + c.summary);
        same(c.items, Arrays.asList(lost, unplaced), "Open host rows are listed by priority"); same(c.settled, Arrays.asList(placed, statistic), "Passed host rows and statistics are collapsed");
        check(c.hidesSettled() && lost.refs.get(0).shortLabel().equals("17A") && lost.basis == QualityOverview.Basis.FACT && statistic.detail.isEmpty(), "A host row carries its answers like any other row");
        c.items.get(0).action(CUSTOM).run.run();
        check(ran[0] && c.items.get(0).action(CUSTOM).label.equals("Place again"), "A host row carries its own action");
        same(o.order().get(0), QualityOverview.THEME, "A problem among the host rows brings the row to the top");
        for (QualityOverview.Category other : o.categories) if (!other.id.equals(QualityOverview.THEME)) check(!all(other).contains(lost) && !all(other).contains(unplaced), "Host rows stay in their category");
        host.themeRows = Collections.singletonList(unplaced); host.themeNote = null;
        check(built(host).category(QualityOverview.THEME).state == INCOMPLETE && built(host).category(QualityOverview.THEME).summary.equals("Themeless · 1 to finish"), "Only unplaced words: incomplete, and without a note the summary counts them");
        // Without a note from the host the summary still says why the row is open.
        host.themeRows = Arrays.asList(unplaced, placed, lost, statistic, new QualityOverview.Item(ADVISORY, "A theme answer is shorter than the others", ""));
        same(built(host).category(QualityOverview.THEME).summary, "Themeless · 1 to fix · 1 to review · 1 to finish", "Open host rows are counted in the summary");
        host.themeRows = Arrays.asList(placed, statistic);
        same(built(host).category(QualityOverview.THEME).summary, "Themeless", "Settled host rows add nothing to the summary");
        host.themeRows = Collections.singletonList(placed);
        same(built(host).category(QualityOverview.THEME).state, PASSED, "Only placed words: passed");
        host.themeRows = null; host.themeNote = "  ";
        check(built(host).order().toString().equals(before) && built(host).category(QualityOverview.THEME).summary.equals("Themeless"), "No host rows, no change");
    }

    // ---- Clues.
    private static void write(Puzzle p, Puzzle.Entry e, String text) { p.setClue(e, text, p.displayedWord(e)); }

    private static void clueRows() throws Exception {
        QualityOverview.Input in = input("daily-clean"); Puzzle p = in.puzzle;
        List<Puzzle.Entry> entries = p.entries(); int n = entries.size();
        QualityOverview.Category c = built(in).category(QualityOverview.CLUES);
        check(c.state == INCOMPLETE && c.summary.equals("0 of " + n + " written") && c.actions.get(0).kind == ALL_CLUES && c.open == 0, "No clues yet: incomplete");
        // Clues with no letters in them, so none contains its answer, and five "words" each.
        for (int i = 0; i < n; i++) write(p, entries.get(i), "#" + i + " ~ ~ ~ ~");
        c = built(in).category(QualityOverview.CLUES);
        check(c.state == PASSED && c.summary.equals(n + " of " + n + " written") && c.items.isEmpty() && row(c, "All " + n + " clues written").state == PASSED, "Every clue written: passed: " + c.summary);
        QualityOverview.Item style = row(c, n + " clues: 0% fill-in-the-blank, 0% end in a question mark, 5.0 words on average");
        check(style != null && style.state == null && style.basis == QualityOverview.Basis.HEURISTIC && style.detail.equals("Surface features only"), "The style line is a statistic tagged as a heuristic");
        check(row(c, "No target day is set").action(SUBMISSION) != null, "Without a target day the conventions are not compared, with the way to set one");

        // A clue written for another answer.
        p.setClue(entries.get(0), "#0 ~ ~ ~ ~", "OTHER");
        c = built(in).category(QualityOverview.CLUES);
        QualityOverview.Item stale = row(c, "1 to review");
        check(c.state == ADVISORY && c.summary.equals(n + " of " + n + " written · 1 to review") && stale.state == ADVISORY && stale.refs.size() == 1 && stale.refs.get(0).clue
            && stale.refs.get(0).number == entries.get(0).number && row(c, "All " + n + " clues written") == null, "A clue whose answer changed is to review, and opens that clue");
        write(p, entries.get(0), "#0 ~ ~ ~ ~");

        // The same wording twice.
        write(p, entries.get(1), "#0 ~ ~ ~ ~");
        c = built(in).category(QualityOverview.CLUES);
        QualityOverview.Item repeated = row(c, "Repeated clue wording");
        String key = "same:" + entries.get(0).number + (entries.get(0).across ? "A" : "D") + "/" + entries.get(1).number + (entries.get(1).across ? "A" : "D");
        check(c.state == ADVISORY && c.summary.endsWith(" · 1 to check") && repeated.refs.size() == 2 && repeated.refs.get(1).clue && key.equals(repeated.dismissKey()), "Repeated wording names both clues: " + repeated.dismissKey());
        p.dismissed.add(key);
        c = built(in).category(QualityOverview.CLUES);
        check(c.state == PASSED && c.dismissed == 1 && c.summary.equals(n + " of " + n + " written · 1 dismissed") && row(c, "Repeated clue wording") == null, "Dismissed: " + c.summary);
        p.dismissed.clear(); write(p, entries.get(1), "#1 ~ ~ ~ ~");

        // A clue that contains its own answer.
        Puzzle.Entry longEntry = null; for (Puzzle.Entry e : entries) if (longEntry == null && e.cells.length >= 5) longEntry = e;
        write(p, longEntry, "the " + p.displayedWord(longEntry).toLowerCase(Locale.ROOT) + " itself ~ ~");
        c = built(in).category(QualityOverview.CLUES);
        QualityOverview.Item self = row(c, "A clue contains its own answer");
        check(self.state == ADVISORY && self.refs.get(0).number == longEntry.number && ("self:" + longEntry.number + (longEntry.across ? "A" : "D")).equals(self.dismissKey()), "A clue containing its answer is flagged");
        write(p, longEntry, "#99 ~ ~ ~ ~");

        // Day conventions: surface heuristics, each dismissible.
        for (int i = 0; i < 12; i++) write(p, entries.get(i), "#" + i + " ~ ~ ~ ?");
        p.targetDay = "Monday";
        c = built(in).category(QualityOverview.CLUES);
        QualityOverview.Item questions = row(c, "More question-mark wordplay than early-week puzzles usually use");
        check(questions.state == ADVISORY && questions.basis == QualityOverview.Basis.HEURISTIC && "style:QUESTIONS".equals(questions.dismissKey()) && row(c, "No target day is set") == null, "Early-week question marks");
        p.targetDay = "Saturday";
        check(row(built(in).category(QualityOverview.CLUES), "More question-mark wordplay than early-week puzzles usually use") == null, "Not flagged late in the week");
        for (int i = 0; i < 12; i++) write(p, entries.get(i), "#" + i + " ~ __ ~ ~");
        c = built(in).category(QualityOverview.CLUES);
        check("style:BLANKS".equals(row(c, "More fill-in-the-blank clues than late-week puzzles usually use").dismissKey()), "Late-week blanks");
        for (int i = 0; i < 12; i++) write(p, entries.get(i), "#" + i + " ~ ~ ~ ~");

        // Very short clues for uncommon answers: needs the engine's word frequencies.
        JSONObject edited = new JSONObject(in.review.toString());
        edited.getJSONArray("answers").getJSONObject(2).put("zipf", 1.5);
        in.review = edited;
        write(p, entries.get(2), "#2 ~");
        c = built(in).category(QualityOverview.CLUES);
        QualityOverview.Item terse = row(c, "Very short clues for uncommon answers");
        check(terse != null && terse.refs.size() == 1 && terse.refs.get(0).number == entries.get(2).number && terse.dismissKey().startsWith("terse:"), "A two-word clue for an uncommon answer is flagged");

        // Some clues missing: still incomplete, however many advisories there are.
        p.clues.remove(entries.get(5).key()); p.clues.remove(entries.get(6).key());
        c = built(in).category(QualityOverview.CLUES);
        check(c.state == ADVISORY && row(c, "2 missing").state == INCOMPLETE && row(c, "2 missing").refs.size() == 2 && c.summary.startsWith((n - 2) + " of " + n + " written"), "Missing clues are listed as incomplete beside the advisories");
        same(c.items.get(c.items.size() - 1), row(c, "2 missing"), "Advisories come before unfinished work");
    }

    // ---- Publisher and submission.
    private static void publisherRows() throws Exception {
        // How each known preflight message reads. Work not done yet is incomplete, not a problem.
        String[] unfinished = { "Complete every white square with letters before submitting.", "70 missing clues: 1 Across; 1 Down; and 68 more.", "1 missing clue: 4 Down.", "Add the constructor’s name.",
            "Add the constructor’s mailing address for the solution-grid page.", "Add a contact email address.", "Enter a working puzzle title.", "WSJ submissions need a title.",
            "WSJ asks for your mailing address.", "WSJ asks for your telephone number.", "Add a Sunday title.", "Mark the entry containing the revealer." };
        for (String message : unfinished) for (boolean complete : new boolean[] { true, false }) same(QualityOverview.errorState(message, complete), INCOMPLETE, "\"" + message + "\"");
        for (String message : new String[] { "The required theme answer MOONLIGHT is not in the grid.", "The required revealer is not in the grid." }) {
            same(QualityOverview.errorState(message, false), INCOMPLETE, "In an unfinished grid: " + message);
            same(QualityOverview.errorState(message, true), PROBLEM, "In a complete grid: " + message);
        }
        same(QualityOverview.errorState("Review clues whose answers changed: 4 Across.", true), ADVISORY, "A clue to review is an advisory");
        for (String message : new String[] { "American newspaper profiles support 15 × 15 and 21 × 21 grids.", "Word count 82 exceeds the limit of 78.", "Something new" }) same(QualityOverview.errorState(message, false), PROBLEM, "\"" + message + "\"");

        QualityOverview.Input in = input("daily-clean");
        in.preflight = null;
        QualityOverview.Category c = built(in).category(QualityOverview.PUBLISHER);
        check(c.state == UNCHECKED && c.summary.equals("General · not checked") && c.actions.get(0).kind == SUBMISSION, "Checks that could not run are not passed");

        SubmissionProfiles.Report r = new SubmissionProfiles.Report();
        in.preflight = r; r.words = 78; r.blocks = 38; r.themeEntries = 1; r.themeSquares = 15;
        c = built(in).category(QualityOverview.PUBLISHER);
        check(c.state == PASSED && c.summary.equals("General · no technical problems") && row(c, "No technical problems found").state == PASSED, "A clean preflight");
        check(row(c, "78 words · 38 black squares · 1 theme entry · 15 theme squares") != null && row(c, "Saved guideline records, checked " + PublisherRules.CHECKED).detail.equals("They never guarantee acceptance"), "The counts and the date of the guideline records stay available");

        in.publisher = SubmissionProfiles.Publisher.NYT;
        r.errors.add("Word count 82 exceeds the limit of 78."); r.errors.add("3 missing clues: 1 Across; 2 Down; 5 Down."); r.errors.add("Review clues whose answers changed: 4 Across.");
        r.exceptions.add("A 16-letter theme answer needs an editor's approval."); r.warnings.add("Review the theme, revealer and consistency of the theme entries."); r.information.add("Usual word limit 78.");
        c = built(in).category(QualityOverview.PUBLISHER);
        same(c.state, PROBLEM, "A real error is a problem"); same(c.summary, "NYT · 1 to fix · 1 editorial exception · 2 to review · 1 to finish", "The summary counts each kind");
        same(c.open, 4, "One problem and three advisories are open");
        check(row(c, "Word count 82 exceeds the limit of 78.").state == PROBLEM && row(c, "Word count 82 exceeds the limit of 78.").detail.equals("To fix"), "To fix");
        check(row(c, "A 16-letter theme answer needs an editor's approval.").state == ADVISORY && row(c, "A 16-letter theme answer needs an editor's approval.").detail.equals("Needs an editorial exception"), "An editorial exception is an advisory");
        check(row(c, "Review the theme, revealer and consistency of the theme entries.").state == ADVISORY && row(c, "Review clues whose answers changed: 4 Across.").detail.equals("To review"), "To review");
        check(row(c, "3 missing clues: 1 Across; 2 Down; 5 Down.").state == INCOMPLETE && row(c, "3 missing clues: 1 Across; 2 Down; 5 Down.").detail.equals("To finish"), "Missing clues are to finish, not to fix");
        check(row(c, "Usual word limit 78.").state == null && row(c, "No technical problems found") == null, "Publisher notes are statistics");
        for (QualityOverview.Item item : all(c)) same(item.basis, QualityOverview.Basis.PUBLISHER, "Publisher rows keep their own tag, apart from the constructor's rules: " + item.title);
    }

    /** The review with no weak answers, crossings or pattern flags, so the fill row depends on nothing but the edit. */
    private static JSONObject quiet(JSONObject review) throws Exception {
        review.getJSONObject("policy").put("weakAnswers", new JSONArray());
        review.put("crossings", new JSONArray());
        for (int i = 0; i < review.getJSONArray("answers").length(); i++) review.getJSONArray("answers").getJSONObject(i).remove("flags");
        return review;
    }

    // ---- Row order.
    private static void ordering() throws Exception {
        QualityOverview.Input in = input("daily-families");
        in.review = quiet(withFamilies(in.review, "require", null, PolicyReportTest.family("strict", "shared", "AAA", member(in.review, 0, false), member(in.review, 1, false))));
        in.review.getJSONObject("policy").put("weakAnswers", PolicyReportTest.array(in.review.getJSONArray("answers").getJSONObject(2).getString("word")));
        in.puzzle.themeless = true; in.preflight = null;
        QualityOverview o = built(in);
        List<String> states = new ArrayList<>(); for (QualityOverview.Category c : o.categories) states.add(c.id + "=" + c.state);
        same(states, Arrays.asList("pangram=PROBLEM", "repeats=PROBLEM", "fill=ADVISORY", "clues=INCOMPLETE", "publisher=UNCHECKED", "grid=PASSED", "theme=NOT_APPLICABLE"),
            "Problems, advisories, unfinished work, unchecked; then the settled rows in the usual order");
        same(QualityOverview.rank(WAIVED), QualityOverview.rank(PASSED), "A waived row is settled: it keeps its usual place"); same(QualityOverview.rank(OFF), QualityOverview.rank(NOT_APPLICABLE), "So does a row that is off");
        check(QualityOverview.rank(PROBLEM) < QualityOverview.rank(ADVISORY) && QualityOverview.rank(ADVISORY) < QualityOverview.rank(INCOMPLETE) && QualityOverview.rank(INCOMPLETE) < QualityOverview.rank(UNCHECKED)
            && QualityOverview.rank(UNCHECKED) < QualityOverview.rank(PASSED), "Open states rank by priority, before everything settled");

        // Everything settled: the usual order exactly.
        QualityOverview.Input done = input("daily-clean");
        done.review = quiet(withFamilies(done.review, "require", null));
        done.puzzle.themeless = true; done.preflight = new SubmissionProfiles.Report();
        List<Puzzle.Entry> entries = done.puzzle.entries();
        for (int i = 0; i < entries.size(); i++) write(done.puzzle, entries.get(i), "#" + i + " ~ ~ ~ ~");
        QualityOverview settled = built(done);
        same(settled.order(), USUAL, "With nothing open the rows keep the usual order");
        for (QualityOverview.Category c : settled.categories) check(c.state == PASSED || c.state == NOT_APPLICABLE, "Everything is settled in this case: " + c.id + " " + c.state);
        for (QualityOverview.Category c : settled.categories) check(!c.hidesSettled() && c.items.isEmpty(), "A satisfied row holds only collapsed rows: " + c.id);

        // Rules that are off do not jump the queue, and are not green.
        QualityOverview.Input off = input("daily-families-off");
        off.puzzle.themeless = true; off.preflight = new SubmissionProfiles.Report();
        QualityOverview quiet = built(off);
        check(quiet.order().indexOf(QualityOverview.PANGRAM) > quiet.order().indexOf(QualityOverview.CLUES) && quiet.category(QualityOverview.PANGRAM).state == OFF, "A rule that is off sits with the settled rows");
    }

    // ---- Dismissed advisories: per row, saved keys only, and reversible.
    private static void dismissals() throws Exception {
        for (String id : new String[] { "hand-edited", "daily-crossing", "sunday-families" }) {
            QualityOverview.Input in = input(id.equals("hand-edited") ? "daily-clean" : id);
            if (id.equals("hand-edited")) {
                // Advisories in three rows: two weak answers, a possible repeat, two clues with the same wording.
                JSONObject r = in.review; List<Puzzle.Entry> entries = in.puzzle.entries();
                in.review = quiet(withFamilies(r, "require", null, PolicyReportTest.family("advisory", "possible", "FFF", member(r, 0, false), member(r, 1, false))));
                in.review.getJSONObject("policy").put("weakAnswers", PolicyReportTest.array(r.getJSONArray("answers").getJSONObject(2).getString("word"), r.getJSONArray("answers").getJSONObject(3).getString("word")));
                write(in.puzzle, entries.get(0), "#0 ~ ~ ~ ~"); write(in.puzzle, entries.get(1), "#0 ~ ~ ~ ~");
            }
            QualityOverview o = built(in);
            same(o.dismissed, 0, id + ": nothing dismissed yet");
            List<String> keys = new ArrayList<>(); List<String> owners = new ArrayList<>();
            for (QualityOverview.Category c : o.categories) for (QualityOverview.Item item : c.items) if (item.dismissKey() != null) { keys.add(item.dismissKey()); owners.add(c.id); }
            if (id.equals("hand-edited")) check(keys.size() == 4 && Collections.frequency(owners, QualityOverview.FILL) == 2 && Collections.frequency(owners, QualityOverview.REPEATS) == 1 && Collections.frequency(owners, QualityOverview.CLUES) == 1, "The hand-edited case has four advisories in three rows: " + keys);
            in.puzzle.dismissed.addAll(keys); in.puzzle.dismissed.add("weak:NOTINTHISGRID"); in.puzzle.dismissed.add("near:NOSUCHWORD");
            QualityOverview after = built(in);
            same(after.dismissed, keys.size(), id + ": only dismissals that hide something are counted");
            for (QualityOverview.Category c : after.categories) {
                int mine = Collections.frequency(owners, c.id);
                same(c.dismissed, mine, id + ": " + c.id + " counts its own dismissed advisories");
                for (QualityOverview.Item item : c.items) check(item.dismissKey() == null || !keys.contains(item.dismissKey()), id + ": a dismissed advisory has no row");
                QualityOverview.Item line = row(c, QualityOverview.count(mine, "dismissed advisory", "dismissed advisories"));
                same(line != null, mine > 0, id + ": " + c.id + " lists its dismissed advisories exactly when it has some");
                if (line != null) {
                    List<String> expected = new ArrayList<>(); for (int i = 0; i < keys.size(); i++) if (owners.get(i).equals(c.id)) expected.add(keys.get(i));
                    check(line.state == null && new TreeSet<>(line.action(RESTORE_DISMISSED).keys).equals(new TreeSet<>(expected)), id + ": Show again brings back this row's advisories and no others");
                    check(c.open == o.category(c.id).open - mine, id + ": " + c.id + " has that many fewer open rows");
                }
            }
            // Bringing one row's advisories back.
            QualityOverview.Category fill = after.category(QualityOverview.FILL);
            if (fill.dismissed > 0) {
                in.puzzle.dismissed.removeAll(row(fill, QualityOverview.count(fill.dismissed, "dismissed advisory", "dismissed advisories")).action(RESTORE_DISMISSED).keys);
                QualityOverview back = built(in);
                check(back.category(QualityOverview.FILL).dismissed == 0 && back.category(QualityOverview.FILL).open == o.category(QualityOverview.FILL).open && back.dismissed == keys.size() - fill.dismissed, id + ": restored for one row only");
            }
        }
        check(QualityOverview.savable("near:STAY") && QualityOverview.savable("same:1A/5D") && QualityOverview.savable("cross:206") && QualityOverview.savable("partial:AB,CD"), "Keys in the saved form");
        StringBuilder tooLong = new StringBuilder("partial:"); for (int i = 0; i < 81; i++) tooLong.append('A');
        check(!QualityOverview.savable(tooLong.toString()) && !QualityOverview.savable("near:stay") && !QualityOverview.savable(null) && !QualityOverview.savable("NEAR:STAY"), "Keys the puzzle file would drop are not offered");
    }

    // ---- Words for labels and screen readers; and no overall score anywhere.
    private static void texts() throws Exception {
        QualityOverview.Ref ref = new QualityOverview.Ref(12, false, "STAYSAT", "locked", false), bare = new QualityOverview.Ref(3, true, null, null, true);
        same(ref.shortLabel(), "12D", "Short label"); same(ref.label(), "12 Down", "Label"); same(ref.text(), "12D STAYSAT · locked", "Chip text"); same(ref.spoken(), "12 Down, STAYSAT, locked", "Spoken");
        same(bare.text(), "3A", "A chip without an answer"); same(bare.spoken(), "3 Across", "Spoken without an answer");
        same(QualityOverview.count(1, "answer"), "1 answer", "Singular"); same(QualityOverview.count(2, "answer"), "2 answers", "Plural"); same(QualityOverview.count(2, "theme entry", "theme entries"), "2 theme entries", "Irregular plural");
        same(QualityOverview.normalClue("  Hello,   World! "), "hello world", "Clue wording is compared without case and punctuation");
        same(QualityOverview.Basis.FACT.label + "/" + QualityOverview.Basis.HEURISTIC.label + "/" + QualityOverview.Basis.RULE.label + "/" + QualityOverview.Basis.PUBLISHER.label, "Fact/Heuristic/Your rule/Publisher", "Facts, heuristics, the constructor's rules and publisher rules keep separate tags");
        QualityOverview.Category pangram = built(input("daily-families")).category(QualityOverview.PANGRAM);
        same(pangram.spoken(), "Pangram and rare letters: Problem. " + pangram.summary, "A row read aloud: title, state, summary");

        // No overall score: the overview holds its rows and the count of dismissed advisories, nothing that sums the rows up.
        Set<String> fields = new TreeSet<>();
        for (Field f : QualityOverview.class.getFields()) if (!Modifier.isStatic(f.getModifiers())) fields.add(f.getName());
        same(fields, new TreeSet<>(Arrays.asList("categories", "dismissed")), "The overview's own values");
        for (Class<?> type : new Class<?>[] { QualityOverview.class, QualityOverview.Category.class, QualityOverview.Item.class }) {
            for (Field f : type.getDeclaredFields()) check(!f.getName().toLowerCase(Locale.ROOT).matches(".*(score|grade|rating|percent|total).*"), "No overall score: " + type.getSimpleName() + "." + f.getName());
            for (Method m : type.getDeclaredMethods()) check(!m.getName().toLowerCase(Locale.ROOT).matches(".*(score|grade|rating|percent|total).*"), "No overall score: " + type.getSimpleName() + "." + m.getName());
        }
    }
}
