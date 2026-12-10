package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

/**
 * What each engine answer does to the construction grid, for every kind of fill search. Pure Java:
 * the activity sends the requests and draws the status row; the decisions are here, so the host
 * tests run them with real and synthetic engine answers.
 *
 * Background fill (after an edit, or when the grid opens) runs in up to two stages. Stage 1 holds
 * the locked and the entered letters. It first asks the engine to settle: a complete fill already
 * on screen that passes the check for this request is kept as it is, and when it meets the
 * requirements nothing else runs. Otherwise stage 1 searches, and a fill it finds replaces the one
 * on screen only when it ranks higher. When stage 1 ends without a fill that meets the requirements
 * and some entered letter is not locked, stage 2 searches with only the locks held. A stage 2 fill
 * that would replace an entered letter is never applied by itself: it becomes a proposal, offered
 * only when it is better than what is on screen, and gone after any edit.
 *
 * New fill and Deep search are explicit: every unlocked letter is replaceable at once. Their first
 * checked fill is applied as one Undo step and later improvements of the same search join that
 * step, each applied to the letters as they were before the search; nothing changes when nothing
 * is found. No answer of any search is applied unless it passed
 * the engine's separate check and matches the puzzle as it is now.
 */
public final class FillFlow {
    /** What the status row shows about the fill. */
    public enum Mode {
        /** No fill on screen yet; a search is running. */
        SEARCHING,
        DRAFT,
        /** A checked fill is on screen and meets the requirements (or none are set). */
        FILL,
        /** A checked fill is on screen and misses a requirement. */
        UNMET,
        /** A proof: no fill exists with the letters the search held. */
        IMPOSSIBLE,
        /** The search ran out of time without a fill. This is not a proof. */
        STUCK,
        /** The grid itself needs adjusting. */
        INVALID,
        ERROR
    }

    /** What the activity does after an answer. */
    public enum Next {
        /** The search is still running. */
        WAIT,
        /** Send the same kind of request again without settle, to look for a better fill. */
        SEARCH_ON,
        /** Start the second background stage. */
        STAGE2,
        /** Nothing more runs until the next edit or action. */
        DONE
    }

    /** The fill options for one kind of search: FillSettings.deepOptions for a Deep search, engineOptions for every other kind. */
    public interface Options { JSONObject of(FillRequest.Kind kind) throws Exception; }

    private FillRequest.Kind kind = FillRequest.Kind.STAGE1;
    private Mode mode = Mode.SEARCHING;
    private boolean busy, rest, restAll, awaitingSettle, applied, changed, chosen;
    /**
     * The state that was last searched to the end or chosen: the stage 1 request (letters, hints,
     * options) and the locked squares, which are the scope of stage 2.
     */
    private String restKey = "", restHard = "";
    private String message = "";
    private final Set<Integer> trouble = new TreeSet<>();
    private FillReport shown, base;
    /** The entered letters as they were before an explicit search applied its first fill. */
    private String[] origin;
    private Puzzle missingOwner;
    private boolean missingPolicy;
    /** The fill the report in shown describes; a report never outlives its fill on screen. */
    private String[] shownFor;
    private FillProposal proposal;
    private long elapsedMs, budgetMs;
    private int alternatives;

    public FillRequest.Kind kind() { return kind; }
    public Mode mode() { return mode; }
    /** True while a search is running. */
    public boolean busy() { return busy; }
    /** The engine's short message about the state, or an empty string. */
    public String message() { return message; }
    /** Squares to mark: where a proof found that no word or no lettering fits. */
    public Set<Integer> trouble() { return trouble; }
    /** The report of the fill on screen, or null when there is none or it carries no requirements. */
    public FillReport shown() { return shown; }
    /** The stage 2 proposal on offer, or null. */
    public FillProposal proposal() { return proposal; }
    /** True when the last answer changed the letters on screen, so the puzzle should be saved. */
    public boolean changed() { return changed; }
    /** True when an explicit search has applied a fill (and taken its one Undo step). */
    public boolean applied() { return applied; }
    public long elapsedMs() { return elapsedMs; }
    public long budgetMs() { return budgetMs; }
    /** How many checked fills the running search holds. */
    public int alternatives() { return alternatives; }

    /**
     * The constructor chose the fill now on screen (applied a proposal, an alternative or an
     * improvement, kept the entire fill, stopped a search that had applied one): the background
     * checks it again and leaves it as it is, even when it misses a requirement.
     */
    public void choose() { chosen = true; }

    /**
     * Background fill for the puzzle as it is now: the stage 1 command. It asks the engine to keep
     * a complete fill that is already on screen. A state that was searched to the end, or that the
     * constructor chose, is only checked again and not searched again.
     */
    public JSONObject background(Puzzle p, Options options) throws Exception {
        JSONObject command = FillRequest.start(p, options.of(FillRequest.Kind.STAGE1), FillRequest.Kind.STAGE1, true);
        String key = FillRequest.key(command), hard = hardKey(p);
        if (chosen) { restKey = key; restHard = hard; }
        chosen = false;
        boolean searched = key.equals(restKey);
        begin(p, FillRequest.Kind.STAGE1, command.optBoolean("settle"), searched, searched && hard.equals(restHard));
        if (p.draftSuggestions != null) command.put("inspectDraft", true);
        return command;
    }

    private static String hardKey(Puzzle p) { return String.join(",", p.hardCells()); }

    /**
     * New fill, Deep search or alternatives: the command of a search that holds only the locks.
     * Deep first asks for the fill on screen as measured with only the locks held, so that it
     * replaces that fill only with a better one.
     */
    public JSONObject explicit(Puzzle p, Options options, FillRequest.Kind kind) throws Exception {
        JSONObject command = FillRequest.start(p, options.of(kind), kind, kind == FillRequest.Kind.DEEP);
        chosen = false;
        begin(p, kind, command.optBoolean("settle"), false, false);
        if (kind == FillRequest.Kind.FILL_MISSING) {
            missingOwner = p;
            origin = p.shownCells();
            missingPolicy = command.has("policy");
        }
        return command;
    }

    /**
     * The request that follows an answer: the same search without settle, or the second background
     * stage. Null when nothing more runs; the state on screen is then remembered as searched, unless
     * the search was only a list of alternatives, failed, or was an explicit one that applied nothing.
     */
    public JSONObject follow(Puzzle p, Options options, Next next) throws Exception {
        if (next == Next.SEARCH_ON) { searchOn(); return FillRequest.start(p, options.of(kind), kind, false); }
        if (next == Next.STAGE2) { stage2(); return FillRequest.start(p, options.of(FillRequest.Kind.STAGE2), FillRequest.Kind.STAGE2, false); }
        boolean explicit = kind == FillRequest.Kind.NEW_FILL || kind == FillRequest.Kind.DEEP;
        if (next == Next.DONE && kind != FillRequest.Kind.ALTERNATIVES && mode != Mode.ERROR && (!explicit || applied)) {
            restKey = FillRequest.key(FillRequest.start(p, options.of(FillRequest.Kind.STAGE1), FillRequest.Kind.STAGE1, false));
            restHard = hardKey(p);
        }
        return null;
    }

    /** True when the puzzle as it is now, letters and locks, was already searched to the end or chosen. */
    public boolean rested(Puzzle p, Options options) throws Exception {
        return restKey.equals(FillRequest.key(FillRequest.start(p, options.of(FillRequest.Kind.STAGE1), FillRequest.Kind.STAGE1, false))) && restHard.equals(hardKey(p));
    }

    /** A new puzzle is on screen: nothing known about the old one applies. */
    public void reset() {
        proposal = null; show(null, null); base = null; origin = null; restKey = ""; restHard = ""; chosen = false; rest = false; restAll = false; busy = false; applied = false; changed = false;
        message = ""; trouble.clear(); mode = Mode.SEARCHING; kind = FillRequest.Kind.STAGE1; alternatives = 0; elapsedMs = 0; budgetMs = 0;
    }

    /**
     * A request of this kind is about to be sent. settle: it asks the engine to keep the shown fill.
     * rest: these letters, hints and options were already searched to the end in stage 1, or the
     * fill was chosen. restAll: the locks are the same as well, so a settled answer ends the matter.
     */
    private void begin(Puzzle p, FillRequest.Kind kind, boolean settle, boolean rest, boolean restAll) {
        this.kind = kind; this.rest = rest; this.restAll = restAll; awaitingSettle = settle; applied = false; changed = false; base = null; origin = null;
        busy = true; elapsedMs = 0; budgetMs = 0; alternatives = 0; message = ""; trouble.clear();
        // The numbers on the status row describe the fill on screen and nothing else: after Undo, an
        // applied proposal or a new puzzle the old report is dropped until the engine reports again.
        if (p.suggestion == null || shownFor == null || !Arrays.equals(shownFor, p.shownCells())) show(null, null);
        boolean keeps = kind == FillRequest.Kind.ALTERNATIVES || kind == FillRequest.Kind.STAGE1 && restAll;
        if (!keeps || proposal != null && proposal.stale(p)) proposal = null;
        mode = Mode.SEARCHING; screen(p);
    }

    /** The same kind of request goes out again without settle. */
    private void searchOn() { awaitingSettle = false; busy = true; }

    /** The second background stage starts. What stage 1 found stays on the status row. */
    private void stage2() { kind = FillRequest.Kind.STAGE2; awaitingSettle = false; busy = true; }

    /** Any edit ends a proposal: it was found for the grid as it was. */
    public void edited() { proposal = null; }

    /** The grid has a structural problem the app found before asking the engine. */
    public void invalid(String issue) { mode = Mode.INVALID; message = issue == null ? "" : issue; busy = false; proposal = null; show(null, null); trouble.clear(); }

    /** The constructor stopped the running search. What is on screen stays. */
    public void stop(Puzzle p) { busy = false; message = ""; if (p.suggestion == null) mode = Mode.STUCK; else screen(p); }

    private void show(FillReport report, String[] cells) { shown = report; shownFor = report == null ? null : cells; }

    private void screen(Puzzle p) { if (p.suggestion != null) mode = shown == null || shown.qualifies ? Mode.FILL : Mode.UNMET; }

    /**
     * One engine answer for the request that is running. May change the puzzle: a background fill
     * is shown, or an explicit search's fill is applied after history takes one Undo step.
     */
    public Next receive(Puzzle p, JSONObject answer, EditHistory history) {
        String state = answer.optString("state", "error");
        boolean searching = answer.optBoolean("searching", false), paused = answer.optBoolean("paused", false);
        boolean settled = FillRequest.settled(answer);
        String[] cells = FillRequest.solution(answer);
        FillReport report = cells == null ? null : FillReport.of(answer.optJSONObject("policy"));
        elapsedMs = answer.optLong("elapsedMs", elapsedMs); budgetMs = answer.optLong("budgetMs", budgetMs); alternatives = answer.optInt("alternativesCount", alternatives);
        changed = false;
        boolean first = awaitingSettle; awaitingSettle = false;
        boolean explicit = kind == FillRequest.Kind.NEW_FILL || kind == FillRequest.Kind.DEEP;
        boolean same = cells != null && p.suggestion != null && Arrays.equals(cells, p.shownCells());

        if (kind == FillRequest.Kind.FILL_MISSING) {
            if (searching) return Next.WAIT;
            busy = false;
            if (p != missingOwner || !Arrays.equals(origin, p.shownCells())) return Next.DONE;
            if (cells != null && (!missingPolicy || report != null) && p.acceptsWitness(cells) && p.acceptsFill(cells)) {
                for (int i = 0; i < cells.length; i++) if (!" ".equals(origin[i]) && !p.blocks[i] && !origin[i].equals(cells[i])) {
                    mode = Mode.ERROR; message = "Fill conflicted with retained letters."; return Next.DONE;
                }
                if (!p.complete()) {
                    history.remember(p); p.setWitness(cells); show(report, cells); applied = true; changed = true; screen(p);
                }
            } else {
                failure(answer, state, paused);
                if (mode == Mode.SEARCHING) mode = Mode.STUCK;
                if (message.isEmpty()) message = "No suitable completion found. Try Repair or Deep search.";
            }
            return Next.DONE;
        }
        if (kind == FillRequest.Kind.STAGE1 && p.draftSuggestions != null) {
            mode = Mode.DRAFT; busy = false; show(null, null); return Next.DONE;
        }
        if (kind == FillRequest.Kind.STAGE1) {
            // A fill on screen that did not pass this request's check is no longer shown as checked.
            if (first && !settled && p.suggestion != null) { p.suggestion = null; show(null, null); changed = true; same = false; }
            if (cells != null && p.acceptsWitness(cells)) {
                if (same) { if (report != null) show(report, cells); }
                else if (p.suggestion == null || report == null || shown == null || report.beats(shown)) { p.setWitness(cells); show(report, cells); changed = true; }
            }
            status(p, answer, state, paused);
            if (searching) return Next.WAIT;
            busy = false;
            if (settled) {
                if (shown == null || shown.qualifies) return Next.DONE;
                // The fill on screen misses a requirement. Search for a better one, unless this state
                // was already searched: then only a change of the locks opens the second stage again.
                if (!rest) return Next.SEARCH_ON;
                return restAll || !FillRequest.needsStage2(p, shown) ? Next.DONE : Next.STAGE2;
            }
            boolean ended = paused || "complete".equals(state) || "impossible".equals(state) || "no_completion_found".equals(state);
            return ended && FillRequest.needsStage2(p, shown) ? Next.STAGE2 : Next.DONE;
        }

        if (kind == FillRequest.Kind.STAGE2) {
            if (cells != null && p.acceptsFill(cells) && !same) {
                if (p.changedCells(cells).isEmpty() && p.acceptsWitness(cells)) {
                    // It keeps every entered letter, so it is a fill the first stage could have shown.
                    if (p.suggestion == null || report == null || shown == null || report.clearlyBeats(shown)) {
                        p.setWitness(cells); show(report, cells); proposal = null; changed = true; message = ""; trouble.clear(); screen(p);
                    }
                } else if ((p.suggestion == null || shown != null && report != null && report.clearlyBeats(shown))
                        && (proposal == null || !Arrays.equals(proposal.values, cells) && (report == null || report.beats(proposal.report)))) {
                    proposal = new FillProposal(p, cells, report);
                }
            }
            if (searching) return Next.WAIT;
            busy = false;
            // Even with only the locked letters held no fill exists: that is what the status row now says.
            if (p.suggestion == null && proposal == null && "impossible".equals(state)) failure(answer, state, paused);
            return Next.DONE;
        }

        if (kind == FillRequest.Kind.ALTERNATIVES) {
            if (searching) return Next.WAIT;
            busy = false;
            return Next.DONE;
        }

        // New fill and Deep search.
        if (cells != null && p.acceptsFill(cells)) {
            if (kind == FillRequest.Kind.DEEP && settled) base = report;   // the fill on screen, measured with only the locks held
            else if (!same && (kind == FillRequest.Kind.NEW_FILL || base == null || report == null || report.beats(base))) {
                if (!applied) { history.remember(p); applied = true; origin = p.cells(); }
                // A later improvement is applied to the letters as they were before the search, so the
                // result is that of its best fill alone: an entered letter that an earlier fill of this
                // search replaced is entered again when the better fill agrees with it.
                else for (int i = 0; i < origin.length; i++) if (!p.blocks[i] && p.manual[i] == ' ' && !" ".equals(origin[i])) p.setManualToken(i, origin[i]);
                p.applyFill(cells); show(report, cells); base = report; changed = true;
            }
        }
        if (p.suggestion != null) { screen(p); message = ""; trouble.clear(); }
        else failure(answer, state, paused);
        if (searching) return Next.WAIT;
        busy = false;
        if (kind == FillRequest.Kind.DEEP && settled) return Next.SEARCH_ON;
        if (!applied && p.suggestion != null) {
            // Nothing changed. Say why, without calling the fill on screen into question.
            if ("impossible".equals(state)) { diagnostics(answer); if (message.isEmpty()) message = "No fill exists with only the locked letters held."; }
            else message = explicit && "error".equals(state) ? answer.optString("message", answer.optString("error", "The search stopped.")) : "No other fill found.";
        }
        return Next.DONE;
    }

    /** The status after a stage 1 answer: the fill on screen, or why there is none. */
    private void status(Puzzle p, JSONObject answer, String state, boolean paused) {
        if (p.suggestion == null) { failure(answer, state, paused); return; }
        screen(p); trouble.clear();
        message = mode == Mode.UNMET && "impossible".equals(answer.optString("policyState")) ? requirementMessage(p, answer) : "";
    }

    private void failure(JSONObject answer, String state, boolean paused) {
        message = ""; trouble.clear();
        if ("impossible".equals(state)) { mode = Mode.IMPOSSIBLE; diagnostics(answer); }
        else if ("invalid_grid".equals(state)) { mode = Mode.INVALID; diagnostics(answer); }
        else if ("error".equals(state)) { mode = Mode.ERROR; message = answer.optString("message", answer.optString("error", "")); }
        else if (paused || "no_completion_found".equals(state)) { mode = Mode.STUCK; message = "Search time ran out. Not a proof."; }
        else mode = Mode.SEARCHING;
    }

    /** The first diagnostic's short message, and every square the diagnostics point at. */
    private void diagnostics(JSONObject answer) {
        JSONArray list = answer.optJSONArray("diagnostics");
        JSONObject first = list == null ? null : list.optJSONObject(0);
        message = FillRequest.message(first, kind);
        trouble.clear(); trouble.addAll(FillRequest.troubleCells(answer));
    }

    /**
     * Why no fill with these letters can meet a requirement, when the engine has proved it. The
     * engine calls an answer locked when the request held all its letters; in stage 1 that includes
     * entered answers, so the puzzle's own locks decide which wording is true.
     */
    private String requirementMessage(Puzzle p, JSONObject answer) {
        JSONArray list = answer.optJSONArray("policyDiagnostics");
        for (int i = list == null ? -1 : list.length() - 1; i >= 0; i--) {
            JSONObject d = list.optJSONObject(i); String type = d == null ? "" : d.optString("type");
            if ("locked_repeat".equals(type)) return lockedRepeat(p, d) ? d.optString("message") : "Entered answers repeat a word. Change one of them or allow the repeat.";
            if ("pangram_impossible".equals(type) || "requirements_impossible".equals(type)) return d.optString("message");
        }
        return "";
    }

    /** True when some family of the diagnostic has two answers that are locked in the puzzle itself. */
    static boolean lockedRepeat(Puzzle p, JSONObject diagnostic) {
        JSONArray families = diagnostic.optJSONArray("families");
        for (int f = 0; families != null && f < families.length(); f++) {
            JSONObject family = families.optJSONObject(f); JSONArray answers = family == null ? null : family.optJSONArray("answers"); int locked = 0;
            for (int a = 0; answers != null && a < answers.length(); a++) {
                JSONObject item = answers.optJSONObject(a); if (item == null) continue;
                for (Puzzle.Entry e : p.entries()) if (e.number == item.optInt("number") && e.across == (item.optInt("direction") == 0) && p.locked(e)) locked++;
            }
            if (locked >= 2) return true;
        }
        return false;
    }

    /** The compact state for the status row. Symbols carry the meaning with the color: a check, a mark, a question. */
    public String label() { return label(2); }

    /**
     * The same state in three lengths, for a narrow row or a large font: 2 full, 1 short, 0 the
     * symbol alone. The row shows the longest one that fits, so the state is never cut off.
     */
    public String label(int length) {
        if (busy && kind == FillRequest.Kind.NEW_FILL) return length >= 2 ? "New fill…" : length == 1 ? "New…" : "…";
        if (busy && kind == FillRequest.Kind.DEEP) return (length >= 2 ? "Deep " : "") + clock(elapsedMs);
        String running = busy ? "…" : "";
        switch (mode) {
            case DRAFT: return length >= 1 ? "Partial fill" : "…";
            case FILL: return (length >= 1 ? "✓ Fill" : "✓") + running;
            case UNMET: return (length >= 1 ? "! Fill" : "!") + running;
            case IMPOSSIBLE: return length >= 1 ? "× No fill" : "×";
            case STUCK: return length >= 2 ? "? No fill yet" : length == 1 ? "? No fill" : "?";
            case INVALID: return length >= 1 ? "! Grid" : "!";
            case ERROR: return length >= 1 ? "! Engine" : "!";
            default: return length >= 2 ? "Searching…" : "…";
        }
    }

    /** What a screen reader says for the state. */
    public String description() {
        String running = busy ? (kind == FillRequest.Kind.DEEP ? " Deep search running, " + clock(elapsedMs) + " of " + clock(budgetMs) + "." : kind == FillRequest.Kind.NEW_FILL ? " New fill search running." : " Search running.") : "";
        String offer = proposal == null ? "" : " " + proposal.indicator() + ". Open to preview.";
        switch (mode) {
            case DRAFT: return "Partial draft. Use Fill missing to complete it.";
            case FILL: return "Checked fill on screen." + running + offer;
            case UNMET: return "Checked fill on screen. It misses a requirement." + running + offer;
            case IMPOSSIBLE: return "No fill exists with these letters." + running + offer;
            case STUCK: return "No fill found yet. Not a proof." + running + offer;
            case INVALID: return "The grid needs adjusting.";
            case ERROR: return "The fill search is unavailable.";
            default: return "Searching for a fill." + offer;
        }
    }

    /** Minutes and seconds: 0:42. */
    public static String clock(long ms) { long s = Math.max(0, ms) / 1000; return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60; }
}
