package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Puzzle Quality as data (CrossStudio 1.1): seven categories, each with one state, a few words and
 * drill-down items. Pure Java, so host tests check every state and count the screen shows;
 * {@link QualityScreen} only draws it.
 *
 * Rules the model keeps:
 *   - Only a check that ran and is satisfied is {@link CheckState#PASSED}. A rule that is off, a
 *     check that has not run and a review that failed are never green.
 *   - A waived requirement and an allowed repeat stay listed as waived or allowed.
 *   - Work not done yet (open squares, missing clues, unplaced theme answers in an unfinished
 *     grid, submission details) is incomplete, not a problem.
 *   - Facts counted from the grid, heuristics, the constructor's own rules and publisher rules
 *     keep separate tags. There is no overall score.
 *   - Repeats are one item per repeated word (family) with every answer, read through
 *     {@link PolicyReport}, the same reading the grid uses.
 */
public final class QualityOverview {
    public static final String GRID = "grid", PANGRAM = "pangram", REPEATS = "repeats", FILL = "fill", THEME = "theme", CLUES = "clues", PUBLISHER = "publisher";

    /** Where the engine's answer stands. */
    public enum Review { PENDING, READY, FAILED }

    /** What a line rests on. */
    public enum Basis {
        FACT("Fact"), HEURISTIC("Heuristic"), RULE("Your rule"), PUBLISHER("Publisher");
        public final String label;
        Basis(String label) { this.label = label; }
    }

    /** Everything the overview is computed from. */
    public static final class Input {
        public Puzzle puzzle;
        public FillSettings.Resolved rules;
        public SubmissionProfiles.Publisher publisher = SubmissionProfiles.Publisher.GENERAL;
        /** The publisher preflight, or null when it could not run. */
        public SubmissionProfiles.Report preflight;
        public Review reviewState = Review.PENDING;
        /**
         * The engine's answer when reviewState is READY: a qualityReview result for a complete
         * grid, a wordFamilies result for a partly filled one (see
         * {@link PolicyReport#familiesCommand}), or null when nothing was asked.
         */
        public JSONObject review;
        /**
         * Rows other features add to Theme and Required Words (missing theme answers, unplaced
         * required words). Each is an {@link Item} with its own state, answers and actions; the
         * category's state, order and counts follow from them, and the screen draws them like any
         * other row.
         */
        public List<Item> themeRows = new ArrayList<>();
        /**
         * A few words the host adds to that category's summary, such as "5 required words". Without
         * a note the summary counts the open rows supplied: "1 to fix", "2 to review", "1 to finish".
         */
        public String themeNote;
        /**
         * The squares no search may change, in the engine's form: "." for a block, the letters of
         * a locked square, " " elsewhere. Null means {@link PolicyReport#lockCells}. The same
         * array goes to the engine and decides which answers this model calls locked.
         */
        public String[] lockCells;
        /**
         * The vocabulary settings of the puzzle as every search sends them
         * (FillSettings.engineOptions), so the review is judged under the same word list and
         * scoring as the fill. May be null.
         */
        public JSONObject options;
    }

    /** An answer an item points at. Tapping it goes to the answer on the grid, or to its clue. */
    public static final class Ref {
        public final int number;
        public final boolean across;
        /** The answer shown, or empty while it is incomplete. */
        public final String answer;
        /** A short qualifier such as "locked" or "possible", or empty. */
        public final String note;
        /** True when the reference opens the clue instead of the grid. */
        public final boolean clue;
        public Ref(int number, boolean across, String answer, String note, boolean clue) { this.number = number; this.across = across; this.answer = answer == null ? "" : answer; this.note = note == null ? "" : note; this.clue = clue; }
        /** "12A". */
        public String shortLabel() { return number + (across ? "A" : "D"); }
        /** "12 Across". */
        public String label() { return number + (across ? " Across" : " Down"); }
        /** "12A STAYSAT · locked". */
        public String text() { return shortLabel() + (answer.isEmpty() ? "" : " " + answer) + (note.isEmpty() ? "" : " · " + note); }
        /** "12 Across, STAYSAT, locked", for screen readers. */
        public String spoken() { return label() + (answer.isEmpty() ? "" : ", " + answer) + (note.isEmpty() ? "" : ", " + note); }
    }

    /** Something the constructor can do about an item or a category. */
    public static final class Action {
        public enum Kind { IMPROVE_AROUND, IMPROVE_FILL, ALLOW, STOP_ALLOWING, DISMISS, RESTORE_DISMISSED, ALL_CLUES, THEMES, SUBMISSION, RETRY, CUSTOM }
        public final Kind kind;
        public final String label;
        /** The answer to improve around. */
        public final Ref ref;
        /** The allowances to add or remove, or the one advisory key to dismiss. */
        public final List<String> keys;
        /** What a host-supplied action does. */
        public final Runnable run;
        Action(Kind kind, String label, Ref ref, List<String> keys, Runnable run) { this.kind = kind; this.label = label; this.ref = ref; this.keys = keys == null ? Collections.<String>emptyList() : keys; this.run = run; }
    }

    /**
     * One line of a category: a state, a title, a short detail, the answers involved and the
     * actions offered. The host builds these for its own rows:
     * {@code new QualityOverview.Item(CheckState.PROBLEM, "MOONLIGHT is no longer in the grid", "Theme answer").ref(17, true, "")}.
     */
    public static final class Item {
        /** Null for a plain statistic. */
        public final CheckState state;
        public final Basis basis;
        public final String title;
        /** May be empty. */
        public final String detail;
        public final List<Ref> refs = new ArrayList<>();
        /** Answers involved beyond the ones listed. */
        public int moreRefs;
        public final List<Action> actions = new ArrayList<>();
        /** The state in words when the usual word does not fit, such as "Allowed" for an allowed repeat. */
        public String word;

        public Item(CheckState state, Basis basis, String title, String detail) { this.state = state; this.basis = basis == null ? Basis.FACT : basis; this.title = title; this.detail = detail == null ? "" : detail; }
        public Item(CheckState state, String title, String detail) { this(state, Basis.FACT, title, detail); }

        /** Adds an answer that goes to the grid when tapped. */
        public Item ref(int number, boolean across, String answer) { refs.add(new Ref(number, across, answer, "", false)); return this; }
        /** Adds a host action. */
        public Item action(String label, Runnable run) { actions.add(new Action(Action.Kind.CUSTOM, label, null, null, run)); return this; }

        Item ref(Ref ref) { refs.add(ref); return this; }
        Item action(Action.Kind kind, String label) { actions.add(new Action(kind, label, null, null, null)); return this; }
        Item action(Action.Kind kind, String label, Ref ref) { actions.add(new Action(kind, label, ref, null, null)); return this; }
        Item action(Action.Kind kind, String label, List<String> keys) { actions.add(new Action(kind, label, null, keys, null)); return this; }
        /** Offers Dismiss when the key can be saved with the puzzle. */
        Item dismiss(String key) { if (savable(key)) actions.add(new Action(Action.Kind.DISMISS, "Dismiss", null, Collections.singletonList(key), null)); return this; }

        /** The state in words, for screen readers; empty for a plain statistic. */
        public String stateWord() { return word != null ? word : state == null ? "" : state.word; }
        /** The first action of a kind, or null. */
        public Action action(Action.Kind kind) { for (Action a : actions) if (a.kind == kind) return a; return null; }
        /** The key this item is dismissed under, or null when it cannot be dismissed. */
        public String dismissKey() { Action a = action(Action.Kind.DISMISS); return a == null ? null : a.keys.get(0); }
    }

    /** One row of the dashboard. */
    public static final class Category {
        public final String id, title;
        public CheckState state = CheckState.PASSED;
        /** The state in words when the usual word does not fit, such as "Allowed" for allowed repeats. */
        public String word;
        /** A count and a few words. */
        public String summary = "";
        /** Problems and advisories still open. */
        public int open;
        /** Advisories the constructor dismissed for this puzzle that would otherwise show here. */
        public int dismissed;
        /** Open issues first, then what is incomplete, unchecked, waived or allowed. */
        public final List<Item> items = new ArrayList<>();
        /** Satisfied checks, rules that are off and statistics: collapsed until asked for. */
        public final List<Item> settled = new ArrayList<>();
        public final List<Action> actions = new ArrayList<>();

        Category(String id, String title) { this.id = id; this.title = title; }

        Category add(Item item) {
            if (item.state == null || item.state == CheckState.PASSED || item.state == CheckState.OFF || item.state == CheckState.NOT_APPLICABLE) settled.add(item); else items.add(item);
            return this;
        }
        Category action(Action.Kind kind, String label) { actions.add(new Action(kind, label, null, null, null)); return this; }

        Category finish(CheckState base, String summary) {
            this.summary = summary;
            CheckState s = base;
            for (Item item : items) s = CheckState.worst(s, item.state);
            for (Item item : settled) if (item.state != null) s = CheckState.worst(s, item.state);
            state = s; open = 0;
            for (Item item : items) if (item.state == CheckState.PROBLEM || item.state == CheckState.ADVISORY) open++;
            Collections.sort(items, new Comparator<Item>() { public int compare(Item a, Item b) { return a.state.ordinal() - b.state.ordinal(); } });
            return this;
        }

        /**
         * True when the satisfied checks and statistics stay behind one more tap: whenever the
         * category has open items to show first. A category with nothing open shows them at once.
         */
        public boolean hidesSettled() { return !items.isEmpty() && !settled.isEmpty(); }

        /** The first item whose title starts with the text, open or settled; null when none does. */
        public Item item(String titleStart) {
            for (Item item : items) if (item.title.startsWith(titleStart)) return item;
            for (Item item : settled) if (item.title.startsWith(titleStart)) return item;
            return null;
        }
        /** The state in words. */
        public String stateWord() { return word != null ? word : state.word; }
        /** "Repeats: Problem. 4 repeats", for screen readers. */
        public String spoken() { return title + ": " + stateWord() + ". " + summary; }
    }

    /**
     * The seven rows: those with something open first, by priority (problems, advisories, unfinished
     * work, checks that did not run); the rest keep their usual order, as rows of equal priority do.
     */
    public final List<Category> categories;
    /** Advisories the constructor dismissed for this puzzle and that would otherwise show. */
    public final int dismissed;

    private QualityOverview(List<Category> categories, int dismissed) { this.categories = Collections.unmodifiableList(categories); this.dismissed = dismissed; }

    public Category category(String id) {
        for (Category c : categories) if (c.id.equals(id)) return c;
        return null;
    }

    /** The category ids in display order. */
    public List<String> order() {
        List<String> ids = new ArrayList<>();
        for (Category c : categories) ids.add(c.id);
        return ids;
    }

    /**
     * What to ask the engine about the grid as it is now, or null when nothing needs asking: a
     * quality review of a complete grid; for a partly filled grid the repeated-word check of its
     * complete answers, unless the repeat rule is off. Give the answer to {@link #build} as
     * {@link Input#review}.
     */
    public static JSONObject request(Input in) throws Exception {
        Puzzle p = in.puzzle;
        String[] locks = in.lockCells != null && in.lockCells.length == p.manual.length ? in.lockCells : PolicyReport.lockCells(p);
        if (!p.complete()) {
            if (FillSettings.OFF.equals(PolicyReport.level(in.rules.duplication))) return null;
            return PolicyReport.familiesCommand(PolicyReport.slots(p, locks), p.allowedRepeats);
        }
        JSONArray solution = new JSONArray();
        for (int i = 0; i < p.manual.length; i++) solution.put(p.blocks[i] ? "." : p.displayedToken(i));
        JSONObject command = in.options == null ? new JSONObject() : new JSONObject(in.options.toString());
        return command.put("op", "qualityReview").put("width", p.size).put("height", p.size).put("cells", new JSONArray(locks))
            .put("solution", solution).put("policy", FillSettings.policy(p, in.rules));
    }

    public static QualityOverview build(Input in) {
        Builder b = new Builder(in);
        List<Category> list = new ArrayList<>();
        list.add(b.noted(b.grid())); list.add(b.noted(b.pangram())); list.add(b.noted(b.repeats())); list.add(b.noted(b.fill()));
        list.add(b.noted(b.theme())); list.add(b.noted(b.clues())); list.add(b.noted(b.publisher()));
        // A stable sort: rows of the same rank keep the usual order.
        Collections.sort(list, new Comparator<Category>() { public int compare(Category a, Category b) { return rank(a.state) - rank(b.state); } });
        return new QualityOverview(list, b.hidden.size());
    }

    /** Display rank of a row: open states by priority, then everything settled together. */
    static int rank(CheckState state) { return state.open() ? state.ordinal() : CheckState.values().length; }

    /** Dismissal keys are saved with the puzzle only in this form (see ProjectStore). */
    static boolean savable(String key) { return key != null && key.matches("[a-z]+:[A-Z0-9:,/]{1,80}"); }

    /**
     * How a publisher preflight error reads on the dashboard. Work that is simply not done yet is
     * incomplete; a clue whose answer changed is a review prompt; everything else is a problem.
     */
    static CheckState errorState(String message, boolean gridComplete) {
        if (message.startsWith("Review clues whose answers changed")) return CheckState.ADVISORY;
        if (message.startsWith("Complete every white square") || message.matches("(?s)\\d+ missing clues?:.*") || message.startsWith("Add the constructor")
            || message.startsWith("Add a contact email") || message.startsWith("Enter a working puzzle title") || message.startsWith("WSJ submissions need a title")
            || message.startsWith("WSJ asks for your") || message.startsWith("Add a Sunday title") || message.startsWith("Mark the entry containing")) return CheckState.INCOMPLETE;
        if (!gridComplete && (message.startsWith("The required theme answer") || message.startsWith("The required revealer"))) return CheckState.INCOMPLETE;
        return CheckState.PROBLEM;
    }

    /** The same comparison the All Clues screen uses for repeated wording. */
    static String normalClue(String clue) { return clue.trim().toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\s]+", " ").trim(); }

    private static final class Builder {
        final Input in; final Puzzle p; final FillSettings.Resolved rules; final List<Puzzle.Entry> entries; final boolean complete;
        final Review status;
        /** The quality review of the complete grid, when one is current. */
        final JSONObject review; final JSONArray answers; final PolicyReport report;
        final PolicyReport.Repeats repeats;
        int compared = -1;
        /** Dismissed advisories that would otherwise show, in the order met; noted says how many are already credited to a row. */
        final List<String> hidden = new ArrayList<>();
        int noted;

        Builder(Input in) {
            this.in = in; p = in.puzzle; rules = in.rules; entries = p.entries(); complete = p.complete();
            Review status = in.reviewState; JSONObject review = null; JSONArray answers = null; PolicyReport report = null; PolicyReport.Repeats repeats = null;
            if (status == Review.READY && in.review != null) {
                JSONObject r = in.review;
                if (r.optBoolean("ok", false) && r.has("policy")) {
                    JSONArray list = r.optJSONArray("answers"); PolicyReport read = PolicyReport.ofReview(r, rules.duplication);
                    // A review of another grid (the puzzle changed since it was asked) or under
                    // another repeat rule is not shown.
                    boolean sameRule = read != null && (read.repeats == null || read.repeats.mode.equals(PolicyReport.level(rules.duplication)));
                    if (complete && sameRule && current(list)) { review = r; answers = list; report = read; repeats = read.repeats; } else status = Review.FAILED;
                } else if (r.optBoolean("ok", false) && r.has("families")) {
                    List<PolicyReport.Slot> slots = slots();
                    if (!complete && current(r.optJSONArray("keys"), slots)) {
                        repeats = PolicyReport.Repeats.ofFamilies(r, slots, rules.duplication, p.allowedRepeats);
                        compared = 0; for (PolicyReport.Slot s : slots) if (s.answer != null) compared++;
                    } else status = Review.FAILED;
                } else status = Review.FAILED;
            } else if (status == Review.READY && complete) status = Review.FAILED;
            this.status = status; this.review = review; this.answers = answers; this.report = report; this.repeats = repeats;
        }

        List<PolicyReport.Slot> slots() { return PolicyReport.slots(p, in.lockCells); }

        boolean current(JSONArray reviewed) {
            if (reviewed == null || reviewed.length() != entries.size()) return false;
            for (int i = 0; i < entries.size(); i++) {
                JSONObject a = reviewed.optJSONObject(i);
                if (a == null || !a.optString("word").equals(p.displayedWord(entries.get(i)))) return false;
            }
            return true;
        }

        boolean current(JSONArray keys, List<PolicyReport.Slot> slots) {
            if (keys == null || keys.length() != slots.size()) return false;
            for (int i = 0; i < slots.size(); i++) {
                JSONObject k = keys.optJSONObject(i); String answer = slots.get(i).answer;
                if (k == null ? answer != null : !k.optString("word").equals(answer)) return false;
            }
            return true;
        }

        boolean dismissed(String key) {
            if (!p.dismissed.contains(key)) return false;
            hidden.add(key); return true;
        }

        /**
         * Credits the advisories dismissed since the last row to this one: a count in its summary,
         * so a row is never quietly clean, and a line in its details that brings them back.
         */
        Category noted(Category c) {
            List<String> keys = new ArrayList<>(hidden.subList(noted, hidden.size())); noted = hidden.size();
            c.dismissed = keys.size();
            if (keys.isEmpty()) return c;
            c.summary += " · " + keys.size() + " dismissed";
            c.settled.add(new Item(null, Basis.FACT, count(keys.size(), "dismissed advisory", "dismissed advisories"), "").action(Action.Kind.RESTORE_DISMISSED, "Show again", keys));
            return c;
        }

        Puzzle.Entry entry(int number, boolean across) {
            for (Puzzle.Entry e : entries) if (e.number == number && e.across == across) return e;
            return null;
        }

        Ref ref(Puzzle.Entry e, String note, boolean clue) {
            String word = p.displayedWord(e);
            return new Ref(e.number, e.across, word.matches("[A-Z]+") ? word : "", note, clue);
        }

        Ref ref(JSONObject answer) {
            return new Ref(answer.optInt("number"), answer.optInt("direction") == 0, answer.optString("word"), "", false);
        }

        Ref ref(PolicyReport.Member m, String note) { return new Ref(m.number, m.across, m.answer, note, false); }

        // ---- Grid and structure: facts counted from the block pattern.
        Category grid() {
            Category c = new Category(GRID, "Grid and structure");
            int total = entries.size(), threes = 0, shortest = Integer.MAX_VALUE, cells = p.manual.length;
            for (Puzzle.Entry e : entries) { if (e.cells.length == 3) threes++; shortest = Math.min(shortest, e.cells.length); }
            int blocks = p.blockCount(), white = cells - blocks, rebus = 0, circles = 0;
            boolean symmetric = true;
            for (int i = 0; i < cells; i++) {
                if (p.blocks[i] != p.blocks[cells - 1 - i]) symmetric = false;
                if (p.blocks[i]) continue;
                if (p.displayedToken(i).length() > 1) rebus++;
                if (p.circles[i]) circles++;
            }
            String issue = p.structuralIssue();
            if (issue != null) c.add(new Item(CheckState.PROBLEM, Basis.FACT, issue, ""));
            else c.add(new Item(CheckState.PASSED, Basis.FACT, "Connected, every answer three squares or longer", ""));
            int share = total == 0 ? 0 : Math.round(threes * 100f / total);
            String threeText = threes + " of " + total + " answers (" + share + "%)";
            // Editors often prefer fewer short answers; the count is a fact, the threshold a heuristic.
            boolean many = share > (p.size == 21 ? 30 : 28) && !dismissed("grid:THREE");
            if (many) c.add(new Item(CheckState.ADVISORY, Basis.HEURISTIC, "Many three-letter answers", threeText).dismiss("grid:THREE"));
            else if (total > 0) c.add(new Item(null, Basis.FACT, "Three-letter answers", threeText));
            c.add(new Item(null, Basis.FACT, count(total, "answer") + " · " + count(blocks, "block") + " · " + count(white, "white square"), ""));
            c.add(new Item(null, Basis.FACT, symmetric ? "Rotational symmetry" : "No rotational symmetry", ""));
            if (rebus > 0) c.add(new Item(null, Basis.FACT, count(rebus, "rebus square"), ""));
            if (circles > 0) c.add(new Item(null, Basis.FACT, count(circles, "circled square"), ""));
            // The summary names what is open, so an amber or red row never shows only its statistics.
            String summary = issue != null ? (white == 0 ? "No white squares" : shortest < 3 ? "Answer under three squares" : "White squares disconnected")
                : many ? count(threes, "three-letter answer") + " (" + share + "%)" : count(total, "answer") + " · " + count(blocks, "block");
            return c.finish(CheckState.PASSED, summary);
        }

        // ---- Pangram and rare letters: the constructor's rule, counted the way the engine counts.
        Category pangram() {
            Category c = new Category(PANGRAM, "Pangram and rare letters");
            // The engine's count when it answers the rule in force; otherwise the same count made here.
            PolicyReport.Pangram pg = report != null && report.pangram != null && report.pangram.mode.equals(PolicyReport.level(rules.pangram)) ? report.pangram
                : PolicyReport.Pangram.count(tokens(), rules.pangram, rules.rareLetters, rules.rareTarget, rules.doublePangram);
            CheckState state = PolicyReport.pangramState(pg, complete, PolicyReport.waiverCovers(p, "pangram"));
            String rule = FillSettings.REQUIRE.equals(pg.mode) ? "Pangram required" : FillSettings.PREFER.equals(pg.mode) ? "Pangram preferred" : "Pangram rule off";
            if (state == CheckState.OFF) c.add(new Item(CheckState.OFF, Basis.RULE, rule, pg.all() ? "All 26 letters appear" : pg.countText() + " · missing " + pg.missingText()));
            else if (state == CheckState.PASSED) c.add(new Item(CheckState.PASSED, Basis.RULE, "All 26 letters appear", rule));
            else {
                Item item = new Item(state, Basis.RULE, "Missing " + pg.missingText(), rule + (state == CheckState.WAIVED ? " · waived: you kept this fill" : state == CheckState.INCOMPLETE ? " · grid not complete" : ""));
                if (complete) item.action(Action.Kind.IMPROVE_FILL, "Improve fill");
                c.add(item);
            }
            if (!pg.rare.isEmpty()) c.add(new Item(null, Basis.FACT, "Rare letters " + pg.rareText(), "Target " + pg.rareTarget + " each · a preference, never a requirement"));
            if (pg.doubleGoal) c.add(new Item(null, Basis.FACT, pg.doubleMissing.isEmpty() ? "Double pangram: every letter appears twice" : "Double pangram: fewer than two of " + PolicyReport.join(" ", pg.doubleMissing), ""));
            return c.finish(state, pg.summary(state));
        }

        String[] tokens() {
            String[] tokens = new String[p.manual.length];
            for (int i = 0; i < tokens.length; i++) tokens[i] = p.blocks[i] ? "." : p.displayedToken(i);
            return tokens;
        }

        // ---- Repeats: one item per repeated word, with every answer that carries it.
        Category repeats() {
            Category c = new Category(REPEATS, "Repeats");
            String rule = PolicyReport.level(rules.duplication);
            if (FillSettings.OFF.equals(rule)) return c.add(new Item(CheckState.OFF, Basis.RULE, "Repeat rule off", "")).finish(CheckState.OFF, "Rule off");
            if (status == Review.PENDING) return c.finish(CheckState.UNCHECKED, "Checking…");
            if (repeats == null) {
                String text = status == Review.FAILED ? "The repeat check could not run" : "Not checked";
                Item item = new Item(CheckState.UNCHECKED, Basis.FACT, text, "");
                if (status == Review.FAILED) item.action(Action.Kind.RETRY, "Retry");
                return c.add(item).finish(CheckState.UNCHECKED, status == Review.FAILED ? "Could not run" : "Not checked");
            }
            if (!repeats.checked) return c.add(new Item(CheckState.UNCHECKED, Basis.FACT, "Repeats need the word-quality data, which could not be loaded", "").action(Action.Kind.RETRY, "Retry")).finish(CheckState.UNCHECKED, "Not checked");
            boolean waived = PolicyReport.waiverCovers(p, "duplication"), require = FillSettings.REQUIRE.equals(rule);
            CheckState state = PolicyReport.repeatState(repeats, complete, waived, p.dismissed);
            // One row per repeated word. The title says what kind it is, so a clear repeat, a
            // possible one and an allowed one read differently whatever the rule and the color.
            for (PolicyReport.Family f : repeats.strict) {
                Item item = new Item(waived ? CheckState.WAIVED : require ? CheckState.PROBLEM : CheckState.ADVISORY, Basis.RULE, f.key,
                    f.reasonText() + " · " + f.members.size() + " answers" + (f.lockedConflict ? " · locked answers repeat" : "") + (waived ? " · waived: you kept this fill" : ""));
                item.word = waived ? "Waived repeat" : "Repeat";
                members(item, f); improve(item, f);
                if (!f.allowKeys().isEmpty()) item.action(Action.Kind.ALLOW, "Allow in this puzzle", f.allowKeys());
                c.add(item);
            }
            for (PolicyReport.Family f : repeats.advisory) {
                if (dismissed(f.dismissKey())) continue;
                Item item = new Item(CheckState.ADVISORY, Basis.HEURISTIC, f.key + " · possible", f.reasonText() + " · " + f.members.size() + " answers");
                item.word = "Possible repeat";
                members(item, f); improve(item, f);
                if (!f.allowKeys().isEmpty()) item.action(Action.Kind.ALLOW, "Allow in this puzzle", f.allowKeys());
                c.add(item.dismiss(f.dismissKey()));
            }
            for (PolicyReport.Family f : repeats.allowed) {
                Item item = new Item(CheckState.WAIVED, Basis.RULE, f.key + " · allowed", "Allowed in this puzzle · " + f.reasonText().toLowerCase(Locale.ROOT) + " · " + f.members.size() + " answers");
                item.word = "Allowed repeat";
                members(item, f);
                List<String> by = f.allowedBy(p.allowedRepeats);
                if (!by.isEmpty()) item.action(Action.Kind.STOP_ALLOWING, "Stop allowing", by);
                c.add(item);
            }
            if (state == CheckState.PASSED) c.add(new Item(CheckState.PASSED, Basis.RULE, "No repeated words", require ? "No repeats required" : "Few repeats preferred"));
            if (repeats.partial) c.add(new Item(null, Basis.FACT, "Compared " + compared + " of " + count(entries.size(), "answer"), "The rest are not complete"));
            // Allowed repeats read as allowed; a kept fill with open repeats reads as waived.
            if (state == CheckState.WAIVED && repeats.strict.isEmpty()) c.word = "Allowed";
            return c.finish(state, repeats.summary(state, p.dismissed));
        }

        void members(Item item, PolicyReport.Family f) {
            for (PolicyReport.Member m : f.members) item.ref(ref(m, m.locked ? "locked" : ""));
            for (PolicyReport.Member m : f.possible) item.ref(ref(m, "possible"));
        }

        /**
         * Improve works on a complete fill and cannot change a locked answer. The shortest unlocked
         * answer is offered, the one a search replaces most easily. Nothing is offered when locked
         * answers repeat one another: no search can cure that, only an unlock or an allowance.
         */
        void improve(Item item, PolicyReport.Family f) {
            if (!complete || f.lockedConflict) return;
            PolicyReport.Member target = null;
            for (PolicyReport.Member m : f.members) if (!m.locked && (target == null || m.cells.length <= target.cells.length)) target = m;
            if (target != null) item.action(Action.Kind.IMPROVE_AROUND, "Improve around " + target.shortLabel(), ref(target, ""));
        }

        // ---- Fill quality and crossings: heuristics from the word-frequency data.
        Category fill() {
            Category c = new Category(FILL, "Fill quality and crossings");
            if (!complete) {
                int open = 0;
                for (int i = 0; i < p.manual.length; i++) if (!p.blocks[i] && !p.displayedToken(i).matches("[A-Z]{1,12}")) open++;
                return c.add(new Item(CheckState.INCOMPLETE, Basis.FACT, "No complete fill to review yet", count(open, "open square"))).finish(CheckState.INCOMPLETE, count(open, "open square"));
            }
            if (status == Review.PENDING) return c.finish(CheckState.UNCHECKED, "Checking…");
            if (review == null) return c.add(new Item(CheckState.UNCHECKED, Basis.FACT, "The fill review could not run", "").action(Action.Kind.RETRY, "Retry")).finish(CheckState.UNCHECKED, "Could not run");
            JSONObject policy = review.optJSONObject("policy");
            boolean model = review.optBoolean("model", true), quality = "quality".equals(policy.optString("valueKind"));
            String scale = quality ? "quality" : "source score";
            List<String> parts = new ArrayList<>();
            JSONArray weak = policy.optJSONArray("weakAnswers");
            int weakOpen = 0;
            for (int i = 0; weak != null && i < weak.length(); i++) {
                String word = weak.optString(i);
                if (dismissed("weak:" + word)) continue;
                if (++weakOpen > 12) continue;
                JSONObject a = automatic(word);
                Item item = new Item(CheckState.ADVISORY, Basis.HEURISTIC, a == null ? "Weak answer " + word : "Weak answer", a == null || a.isNull(quality ? "quality" : "sourceScore") ? "" : capital(scale) + " " + a.optInt(quality ? "quality" : "sourceScore"));
                if (a != null) { Ref ref = ref(a); item.ref(ref).action(Action.Kind.IMPROVE_AROUND, "Improve around " + ref.shortLabel(), ref); }
                c.add(item.dismiss("weak:" + word));
            }
            if (weakOpen > 12) c.add(new Item(CheckState.ADVISORY, Basis.HEURISTIC, count(weakOpen - 12, "more weak answer"), ""));
            if (weakOpen > 0) parts.add(weakOpen + " weak");
            JSONArray crossings = review.optJSONArray("crossings");
            int crossOpen = 0;
            for (int i = 0; crossings != null && i < crossings.length(); i++) {
                JSONObject x = crossings.optJSONObject(i); JSONArray pair = x == null ? null : x.optJSONArray("answers");
                JSONObject a = pair == null ? null : answers.optJSONObject(pair.optInt(0, -1)), b = pair == null ? null : answers.optJSONObject(pair.optInt(1, -1));
                if (a == null || b == null) continue;
                int cell = x.optInt("cell"); String key = "cross:" + cell;
                if (dismissed(key)) continue;
                crossOpen++;
                Ref first = ref(a);
                c.add(new Item(CheckState.ADVISORY, Basis.HEURISTIC, "Two uncommon answers cross", "Row " + (cell / p.size + 1) + ", column " + (cell % p.size + 1) + " · check that the shared letter can be worked out")
                    .ref(first).ref(ref(b)).action(Action.Kind.IMPROVE_AROUND, "Improve around " + first.shortLabel(), first).dismiss(key));
            }
            if (crossOpen > 0) parts.add(count(crossOpen, "crossing"));
            int abbreviations = flagged(c, "abbreviation", "abbr", "likely abbreviation", "No vowels: a simple pattern rule");
            if (abbreviations > 0) parts.add(count(abbreviations, "abbreviation"));
            int partials = flagged(c, "partial", "partial", "likely partial phrase", "A simple pattern rule");
            if (partials > 0) parts.add(count(partials, "partial"));
            int automatic = policy.optInt("automaticAnswers"), fixed = entries.size() - automatic;
            String average = policy.isNull("averageValue") ? null : number(policy.optDouble("averageValue"));
            c.add(new Item(null, Basis.FACT, average == null ? "No automatic answers to score" : "Average " + scale + " " + average + " over " + count(automatic, "automatic answer"), fixed > 0 ? count(fixed, "locked answer") + " not scored" : ""));
            if (!model) c.add(new Item(CheckState.UNCHECKED, Basis.FACT, "Crossings and patterns were not checked", "The word-quality data could not be loaded").action(Action.Kind.RETRY, "Retry"));
            else if (parts.isEmpty()) c.add(new Item(CheckState.PASSED, Basis.HEURISTIC, "No weak answers or uncommon crossings", ""));
            if (!parts.isEmpty()) c.action(Action.Kind.IMPROVE_FILL, "Improve fill");
            if (!model) parts.add(parts.isEmpty() ? "Crossings not checked" : "crossings not checked");
            return c.finish(model ? CheckState.PASSED : CheckState.UNCHECKED, !parts.isEmpty() ? PolicyReport.join(" · ", parts) : average == null ? "No automatic answers" : "Average " + scale + " " + average);
        }

        /** The automatic (unlocked) answer with this word, as the weak-answer list means it. */
        JSONObject automatic(String word) {
            for (int i = 0; i < answers.length(); i++) { JSONObject a = answers.optJSONObject(i); if (a != null && a.optString("word").equals(word) && !a.optBoolean("authored")) return a; }
            return null;
        }

        /** One advisory for every answer carrying a pattern flag; returns how many are open. */
        int flagged(Category c, String flag, String prefix, String noun, String detail) {
            List<JSONObject> found = new ArrayList<>(); Set<String> words = new TreeSet<>();
            for (int i = 0; i < answers.length(); i++) {
                JSONObject a = answers.optJSONObject(i); JSONArray flags = a == null ? null : a.optJSONArray("flags");
                for (int k = 0; flags != null && k < flags.length(); k++) if (flag.equals(flags.optString(k))) { found.add(a); words.add(a.optString("word")); }
            }
            if (found.isEmpty()) return 0;
            String key = prefix + ":" + PolicyReport.join(",", new ArrayList<>(words));
            if (dismissed(key)) return 0;
            Item item = new Item(CheckState.ADVISORY, Basis.HEURISTIC, count(found.size(), noun), detail);
            for (int i = 0; i < found.size(); i++) { if (i < 8) item.ref(ref(found.get(i))); else item.moreRefs++; }
            c.add(item.dismiss(key));
            return found.size();
        }

        // ---- Theme and Required Words: the theme list now; the host adds rows for the rest.
        Category theme() {
            Category c = new Category(THEME, "Theme and Required Words");
            CheckState base; String summary;
            if (p.themeWords.isEmpty()) {
                if (p.themeless) { base = CheckState.NOT_APPLICABLE; summary = "Themeless"; }
                else {
                    base = CheckState.INCOMPLETE; summary = "No theme answers listed";
                    c.add(new Item(CheckState.INCOMPLETE, Basis.FACT, "No theme answers listed", "Add them in the theme workshop, or mark the puzzle themeless").action(Action.Kind.SUBMISSION, "Submission suite"));
                }
            } else {
                Set<String> placed = new TreeSet<>();
                for (Puzzle.Entry e : entries) { String word = p.displayedWord(e); if (word.matches("[A-Z]+")) placed.add(word); }
                List<String> missing = new ArrayList<>(); String revealer = null; int total = p.themeWords.size();
                for (Puzzle.ThemeWord w : p.themeWords) { String a = Puzzle.normalizeWord(w.answer); if (!placed.contains(a)) missing.add(a); if (w.revealer) revealer = a; }
                base = CheckState.PASSED;
                if (missing.isEmpty()) { summary = total == 1 ? "1 theme answer in the grid" : "All " + total + " theme answers in the grid"; c.add(new Item(CheckState.PASSED, Basis.FACT, summary, "")); }
                else {
                    summary = missing.size() + " of " + count(total, "theme answer") + " not in the grid";
                    c.add(new Item(complete ? CheckState.PROBLEM : CheckState.INCOMPLETE, Basis.RULE, "Not in the grid: " + PolicyReport.join(", ", missing), (total - missing.size()) + " of " + total + " placed"));
                }
                c.add(new Item(null, Basis.FACT, revealer == null ? "No revealer is marked" : "Revealer " + revealer, ""));
            }
            int fix = 0, look = 0, finish = 0;
            if (in.themeRows != null) for (Item row : in.themeRows) {
                if (row == null) continue;
                c.add(row);
                if (row.state == CheckState.PROBLEM) fix++; else if (row.state == CheckState.ADVISORY) look++; else if (row.state == CheckState.INCOMPLETE) finish++;
            }
            // The host's note, or a count of its open rows, so the summary always says why the row is open.
            if (in.themeNote != null && !in.themeNote.trim().isEmpty()) summary += " · " + in.themeNote.trim();
            else summary += (fix > 0 ? " · " + fix + " to fix" : "") + (look > 0 ? " · " + look + " to review" : "") + (finish > 0 ? " · " + finish + " to finish" : "");
            return c.action(Action.Kind.THEMES, "Theme workshop").finish(base, summary);
        }

        // ---- Clues: counts are facts; the style lines are surface heuristics.
        Category clues() {
            Category c = new Category(CLUES, "Clues");
            int total = entries.size(), written = 0, blanks = 0, questions = 0, words = 0;
            List<Puzzle.Entry> missing = new ArrayList<>(), stale = new ArrayList<>(), self = new ArrayList<>(), terse = new ArrayList<>();
            Map<String, List<Puzzle.Entry>> wording = new LinkedHashMap<>();
            Map<String, Double> zipf = new HashMap<>();
            for (int i = 0; answers != null && i < answers.length(); i++) { JSONObject a = answers.optJSONObject(i); if (a != null && !a.isNull("zipf")) zipf.put(a.optString("word"), a.optDouble("zipf")); }
            for (Puzzle.Entry e : entries) {
                Puzzle.Clue clue = p.clue(e);
                if (clue == null || clue.text.trim().isEmpty()) { missing.add(e); continue; }
                written++; if (p.clueNeedsReview(e)) stale.add(e);
                String t = clue.text.trim(), same = normalClue(t);
                List<Puzzle.Entry> group = wording.get(same); if (group == null) { group = new ArrayList<>(); wording.put(same, group); } group.add(e);
                if (t.contains("__")) blanks++;
                if (t.endsWith("?")) questions++;
                int count = t.split("\\s+").length; words += count;
                String answer = p.displayedWord(e);
                if (answer.length() >= 4 && t.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "").contains(answer)) self.add(e);
                Double z = zipf.get(answer); if (count <= 2 && z != null && z < 2.6) terse.add(e);
            }
            int check = 0;
            if (!stale.isEmpty()) c.add(clueItem(new Item(CheckState.ADVISORY, Basis.FACT, stale.size() + " to review", "The answer changed after the clue was written"), stale, 12));
            for (List<Puzzle.Entry> group : wording.values()) {
                if (group.size() < 2) continue;
                String key = "same:" + labels(group, "/");
                if (dismissed(key)) continue;
                check++; c.add(clueItem(new Item(CheckState.ADVISORY, Basis.FACT, "Repeated clue wording", ""), group, 8).dismiss(key));
            }
            if (!self.isEmpty() && !dismissed("self:" + labels(self, ","))) { check++; c.add(clueItem(new Item(CheckState.ADVISORY, Basis.FACT, self.size() == 1 ? "A clue contains its own answer" : self.size() + " clues contain their own answers", ""), self, 8).dismiss("self:" + labels(self, ","))); }
            if (written >= 10) {
                int blankPct = Math.round(blanks * 100f / written), questionPct = Math.round(questions * 100f / written);
                c.add(new Item(null, Basis.HEURISTIC, written + " clues: " + blankPct + "% fill-in-the-blank, " + questionPct + "% end in a question mark, " + String.format(Locale.US, "%.1f", words / (float) written) + " words on average", "Surface features only"));
                String day = p.targetDay == null ? "Unspecified" : p.targetDay;
                boolean early = day.equals("Monday") || day.equals("Tuesday"), late = day.equals("Friday") || day.equals("Saturday");
                if (early && questionPct > 12 && !dismissed("style:QUESTIONS")) { check++; c.add(new Item(CheckState.ADVISORY, Basis.HEURISTIC, "More question-mark wordplay than early-week puzzles usually use", questionPct + "% · " + day).dismiss("style:QUESTIONS")); }
                if (late && blankPct > 12 && !dismissed("style:BLANKS")) { check++; c.add(new Item(CheckState.ADVISORY, Basis.HEURISTIC, "More fill-in-the-blank clues than late-week puzzles usually use", blankPct + "% · " + day).dismiss("style:BLANKS")); }
                if (!terse.isEmpty() && !dismissed("terse:" + labels(terse, ","))) { check++; c.add(clueItem(new Item(CheckState.ADVISORY, Basis.HEURISTIC, "Very short clues for uncommon answers", "Can be ambiguous"), terse, 6).dismiss("terse:" + labels(terse, ","))); }
                if (day.equals("Unspecified")) c.add(new Item(null, Basis.FACT, "No target day is set", "Early-week and late-week conventions are not compared").action(Action.Kind.SUBMISSION, "Submission suite"));
            }
            if (!missing.isEmpty()) c.add(clueItem(new Item(CheckState.INCOMPLETE, Basis.FACT, missing.size() + " missing", ""), missing, 8));
            else if (total > 0 && stale.isEmpty()) c.add(new Item(CheckState.PASSED, Basis.FACT, "All " + count(total, "clue") + " written", ""));
            String summary = total == 0 ? "No answers yet" : written + " of " + total + " written" + (stale.isEmpty() ? "" : " · " + stale.size() + " to review") + (check == 0 ? "" : " · " + check + " to check");
            return c.action(Action.Kind.ALL_CLUES, "All clues").finish(total == 0 ? CheckState.NOT_APPLICABLE : CheckState.PASSED, summary);
        }

        Item clueItem(Item item, List<Puzzle.Entry> list, int limit) {
            for (int i = 0; i < list.size(); i++) { if (i < limit) item.ref(ref(list.get(i), "", true)); else item.moreRefs++; }
            return item;
        }

        String labels(List<Puzzle.Entry> list, String separator) {
            List<String> out = new ArrayList<>();
            for (Puzzle.Entry e : list) out.add(e.number + (e.across ? "A" : "D"));
            return PolicyReport.join(separator, out);
        }

        // ---- Publisher and submission: the saved guideline checks, kept apart from the constructor's own rules.
        Category publisher() {
            Category c = new Category(PUBLISHER, "Publisher and submission");
            String name = in.publisher == null || in.publisher == SubmissionProfiles.Publisher.GENERAL ? "General" : in.publisher.name();
            c.action(Action.Kind.SUBMISSION, "Submission suite");
            SubmissionProfiles.Report r = in.preflight;
            if (r == null) return c.add(new Item(CheckState.UNCHECKED, Basis.PUBLISHER, "The publisher checks could not run", "")).finish(CheckState.UNCHECKED, name + " · not checked");
            int fix = 0, finish = 0, look = 0;
            for (String message : r.errors) {
                CheckState s = errorState(message, complete);
                if (s == CheckState.PROBLEM) fix++; else if (s == CheckState.INCOMPLETE) finish++; else look++;
                c.add(new Item(s, Basis.PUBLISHER, message, s == CheckState.PROBLEM ? "To fix" : s == CheckState.INCOMPLETE ? "To finish" : "To review"));
            }
            for (String message : r.exceptions) c.add(new Item(CheckState.ADVISORY, Basis.PUBLISHER, message, "Needs an editorial exception"));
            for (String message : r.warnings) { look++; c.add(new Item(CheckState.ADVISORY, Basis.PUBLISHER, message, "To review")); }
            if (r.errors.isEmpty() && r.exceptions.isEmpty() && r.warnings.isEmpty()) c.add(new Item(CheckState.PASSED, Basis.PUBLISHER, "No technical problems found", ""));
            for (String message : r.information) c.add(new Item(null, Basis.PUBLISHER, message, ""));
            c.add(new Item(null, Basis.PUBLISHER, count(r.words, "word") + " · " + count(r.blocks, "black square") + " · " + count(r.themeEntries, "theme entry", "theme entries") + " · " + count(r.themeSquares, "theme square"), ""));
            c.add(new Item(null, Basis.PUBLISHER, "Saved guideline records, checked " + PublisherRules.CHECKED, "They never guarantee acceptance"));
            List<String> parts = new ArrayList<>();
            if (fix > 0) parts.add(fix + " to fix");
            if (!r.exceptions.isEmpty()) parts.add(count(r.exceptions.size(), "editorial exception"));
            if (look > 0) parts.add(look + " to review");
            if (finish > 0) parts.add(finish + " to finish");
            return c.finish(CheckState.PASSED, name + " · " + (parts.isEmpty() ? "no technical problems" : PolicyReport.join(" · ", parts)));
        }
    }

    static String count(int n, String noun) { return count(n, noun, noun + "s"); }
    static String count(int n, String one, String many) { return n + " " + (n == 1 ? one : many); }
    private static String capital(String text) { return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1); }
    /** 69 or 70.3: one decimal only when there is one. */
    private static String number(double value) { return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.US, "%.1f", value); }
}
