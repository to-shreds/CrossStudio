package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The live check of the grid on screen (CrossStudio 1.1): which squares carry a repeat mark, and
 * what the Pangram and Repeats indicators of the status row show. Pure Java, no Android view
 * classes; the activity calls it and draws what it says, and the host tests run it with real
 * engine answers.
 *
 * One source of truth. Every state here comes from {@link PolicyReport} (pangramState,
 * repeatState, waiverCovers, the summaries), the reader Puzzle Quality uses, and {@link #input}
 * hands Puzzle Quality's own model ({@link QualityOverview}) the same answer, so the indicators,
 * the drill-downs and the Quality rows cannot disagree about one grid.
 *
 * Where the families come from:
 *   a complete fill that the engine reported on: its policy report, when that report is about
 *     the letters on screen and was made under the allowances the puzzle has now;
 *   anything else (a partly filled grid, a grid without a report, a changed allowance): the
 *     engine's wordFamilies operation over the complete answers, see {@link #update}.
 *
 * Economy. {@link #update} is cheap and local: it reads the answers on screen and compares them
 * with the answers of the last check. The engine is asked only when the set of complete answers
 * or the allowances changed, never while painting, only when two or more answers are complete,
 * and only after the grid has been still for {@link #DEBOUNCE_MS}. Answers are cached by the words. Each question carries a ticket; any later
 * change issues a new ticket, and an answer with an old ticket is ignored. Nothing here uses a
 * network.
 *
 * While a question is open, a family stays marked on its unchanged answers when two or more of
 * them stand (any two answers of a family still share its key); marks on changed answers are
 * dropped at once.
 *
 * Use:
 *   Ask ask = live.update(puzzle, rules, fillPolicy);        // after every change and engine answer
 *   // draw: live.strictCells(), live.advisoryCells(), live.pangramValue(), live.repeatValue() ...
 *   // if ask != null and its ticket is new: after ask.delayMs send live.due(ask.ticket) when it
 *   // is not null, and give the engine's answer to live.answer(ask.ticket, result); when that
 *   // returns true call update again and redraw.
 */
public final class LiveRepeats {
    /** How long the answers on screen must stay unchanged before the engine is asked. */
    public static final long DEBOUNCE_MS = 350;
    /** How many answers are remembered, by their words and the allowances. */
    static final int CACHE_SIZE = 32;
    /** A check that failed is tried once more. */
    private static final int TRIES = 2;

    /** A question for the engine. */
    public static final class Ask {
        /** Identifies the question; a later change of the grid issues another. */
        public final long ticket;
        /** Wait this long, then call {@link #due}. */
        public final long delayMs;
        Ask(long ticket, long delayMs) { this.ticket = ticket; this.delayMs = delayMs; }
    }

    private final Map<String, JSONArray> cache = new LinkedHashMap<String, JSONArray>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, JSONArray> eldest) { return size() > CACHE_SIZE; }
    };
    /** The complete answers and the allowances of the grid at the last update. */
    private String key = "", pattern = "";
    private String[] words = new String[0];
    /** The families of that grid in the engine's wordFamilies form, or null while they are not known. */
    private JSONArray families;
    /** Families of the grid before that are still true of this one, shown while the answer is awaited. */
    private JSONArray carried = new JSONArray();
    private long serial, ticket;
    private boolean sent;
    private int failures, asked;
    /** The fill report last given, and the allowances in force when it was first given. */
    private JSONObject seenPolicy;
    private String seenAllowed;

    // What the last update computed.
    private List<PolicyReport.Slot> slots = Collections.emptyList();
    private String rule = FillSettings.OFF;
    private Set<String> allowed = Collections.emptySet();
    private boolean complete;
    private PolicyReport.Pangram pangram = PolicyReport.Pangram.count(null, FillSettings.OFF, null, 2, false);
    private PolicyReport.Repeats repeats = PolicyReport.Repeats.unchecked(FillSettings.OFF);
    private CheckState pangramState = CheckState.UNCHECKED, repeatState = CheckState.UNCHECKED;
    private Set<Integer> strictCells = Collections.emptySet(), advisoryCells = Collections.emptySet();
    private JSONObject review;
    private int openAdvisories;
    private String repeatSummary = "";

    /**
     * Reads the grid on screen. rules are the puzzle's resolved rules; fillPolicy is the engine's
     * policy report of the fill on screen, or null when there is none (no fill shown, or a search
     * without requirements). Returns the question to put to the engine, or null when nothing needs
     * asking: the same Ask is returned until {@link #due} hands its command out.
     */
    public Ask update(Puzzle p, FillSettings.Resolved rules, JSONObject fillPolicy) {
        Set<String> allowedBefore = allowed;
        rule = PolicyReport.level(rules.duplication);
        slots = PolicyReport.slots(p, null);
        complete = p.complete();
        allowed = new TreeSet<>(p.allowedRepeats);
        pangram = PolicyReport.Pangram.count(p.shownCells(), rules.pangram, rules.rareLetters, rules.rareTarget, rules.doublePangram);
        String[] now = new String[slots.size()];
        StringBuilder k = new StringBuilder(), shape = new StringBuilder();
        int finished = 0;
        for (int i = 0; i < now.length; i++) {
            PolicyReport.Slot s = slots.get(i);
            now[i] = s.answer; if (now[i] != null) { k.append(now[i]); finished++; } k.append(',');
            shape.append(s.cells.length == 0 ? -1 : s.cells[0]).append(s.across ? 'a' : 'd').append(s.cells.length).append(',');
        }
        String allowedNow = PolicyReport.join(",", new ArrayList<>(allowed));
        String next = k.append('|').append(allowedNow).toString();
        // A report describes the fill under the allowances of its request. When they change the
        // same report stays on the flow until the engine answers again, so it is not used then.
        if (fillPolicy != seenPolicy) { seenPolicy = fillPolicy; seenAllowed = fillPolicy == null ? null : allowedNow; }

        if (FillSettings.OFF.equals(rule)) {
            key = ""; families = null; carried = new JSONArray(); ticket = 0; sent = false; failures = 0;
        } else {
            JSONArray reported = complete && fillPolicy != null && allowedNow.equals(seenAllowed) ? fromPolicy(fillPolicy, slots, pangram.counts) : null;
            if (!next.equals(key)) {
                // Fewer than two complete answers cannot repeat one another: nothing to ask.
                JSONArray known = reported != null ? reported : finished < 2 ? new JSONArray() : cache.get(next);
                carried = known != null ? new JSONArray()
                    : carry(families != null ? families : carried, words, now, shape.toString().equals(pattern), allowedBefore, allowed);
                key = next; words = now; families = known; failures = 0; sent = false;
                ticket = known == null ? ++serial : 0;
            } else if (families == null) {
                if (reported != null) { families = reported; carried = new JSONArray(); ticket = 0; sent = false; failures = 0; }
                else if (ticket == 0 && failures < TRIES) { ticket = ++serial; sent = false; }
            }
            if (families != null) cache.put(key, families);
        }
        pattern = shape.toString();
        read(p, rules);
        return ticket != 0 && !sent ? new Ask(ticket, DEBOUNCE_MS) : null;
    }

    /**
     * The engine command for a ticket, to be sent now; null when the grid changed since the ticket
     * was issued, when the answer is known by now, or when the command was already handed out.
     */
    public JSONObject due(long asking) {
        if (asking == 0 || asking != ticket || sent || families != null) return null;
        try { JSONObject command = PolicyReport.familiesCommand(slots, allowed); sent = true; asked++; return command; }
        catch (org.json.JSONException impossible) { return null; }
    }

    /**
     * The engine's answer to the command of a ticket; null when the command could not run. Returns
     * false, and changes nothing, when the grid has changed since: a stale answer is ignored. After
     * true, call {@link #update} again and redraw.
     */
    public boolean answer(long answering, JSONObject result) {
        if (answering == 0 || answering != ticket) return false;
        ticket = 0; sent = false;
        JSONArray list = result != null && result.optBoolean("ok", false) ? result.optJSONArray("families") : null;
        if (list == null || !about(result.optJSONArray("keys"))) { failures++; return true; }
        families = list; carried = new JSONArray(); failures = 0; cache.put(key, list);
        return true;
    }

    /** Asks again after a check that could not run. Call {@link #update} afterwards. */
    public void retry() { if (families == null && ticket == 0) failures = 0; }

    /** True while the families of the grid on screen are still being asked for. */
    public boolean checking() { return !FillSettings.OFF.equals(rule) && families == null && ticket != 0; }
    /** True when the check of this grid could not run. */
    public boolean failed() { return !FillSettings.OFF.equals(rule) && families == null && ticket == 0; }
    /** How many commands were handed out for the engine, for tests and measurements. */
    public int asked() { return asked; }

    public PolicyReport.Pangram pangram() { return pangram; }
    public PolicyReport.Repeats repeats() { return repeats; }
    public CheckState pangramState() { return pangramState; }
    public CheckState repeatState() { return repeatState; }
    /** Every square of every answer of a clear repeat that nothing allows. */
    public Set<Integer> strictCells() { return strictCells; }
    /** Every square of every answer of a possible repeat that was not dismissed, clear repeats excepted. */
    public Set<Integer> advisoryCells() { return advisoryCells; }

    /** The Pangram indicator: the state's symbol and the letters present, "✓ 26/26". */
    public String pangramValue() { return pangramState.symbol + " " + pangram.countText(); }

    /**
     * What the line under it may say, the most telling first; the row shows the first wording
     * that fits, so a long list of missing letters is never cut off (the drill-down lists them).
     */
    public List<String> pangramCaptions() {
        List<String> out = new ArrayList<>();
        if (!pangram.all() && pangramState != CheckState.OFF) { out.add(pangram.missingText()); out.add(pangram.missing.size() + " missing"); }
        out.add("Pangram");
        return out;
    }

    /** "Pangram: Problem. Missing J Q", for screen readers; the words Puzzle Quality uses. */
    public String pangramSpoken() { return "Pangram: " + pangramState.word + ". " + pangram.summary(pangramState); }

    /**
     * The Repeats indicator: the state's symbol and the number of clear repeats, "! 2". The symbol
     * alone when nothing was compared, and while the answer is awaited unless a clear repeat
     * among unchanged answers is known to stand.
     */
    public String repeatValue() {
        boolean counted = repeats.checked && (families != null || !repeats.strict.isEmpty());
        return counted ? repeatState.symbol + " " + repeats.strict.size() : repeatState.symbol;
    }

    /** The line under it: possible repeats still to look at, else allowed ones, else the name. */
    public List<String> repeatCaptions() {
        List<String> out = new ArrayList<>();
        if (openAdvisories > 0) { out.add(openAdvisories + " possible"); out.add("+" + openAdvisories + " ?"); }
        else if (!repeats.allowed.isEmpty()) out.add(repeats.allowed.size() + " allowed");
        out.add("Repeats");
        return out;
    }

    /** True when the caption counts possible repeats, which the row shows in the advisory tone. */
    public boolean repeatCaptionOpen() { return openAdvisories > 0; }

    /** "4 repeats · 2 possible": the words of the Quality row, also while checking and after a check that could not run. */
    public String repeatSummary() { return checking() ? "Checking…" : failed() ? "Could not run" : repeatSummary; }

    /** "Repeats: Problem. 4 repeats · 2 possible", for screen readers. */
    public String repeatSpoken() {
        String word = repeatState == CheckState.WAIVED && repeats.strict.isEmpty() ? "Allowed" : repeatState.word;
        return "Repeats: " + word + ". " + repeatSummary();
    }

    /**
     * What Puzzle Quality's model is given for this grid: the puzzle, the rules and the engine's
     * answer as this check holds it. QualityOverview.build(input).category(REPEATS or PANGRAM) is
     * then the same row, with the same items, answers and actions, that the Quality screen shows.
     */
    public QualityOverview.Input input(Puzzle p, FillSettings.Resolved rules) {
        QualityOverview.Input in = new QualityOverview.Input();
        in.puzzle = p; in.rules = rules; in.review = review;
        in.reviewState = review != null ? QualityOverview.Review.READY : failed() ? QualityOverview.Review.FAILED : QualityOverview.Review.PENDING;
        return in;
    }

    /**
     * Where a letter is on the grid: the answers that show it, each once, in grid order. A square
     * is named by its Across answer; by its Down answer only when no Across answer listed holds it.
     */
    public static List<Puzzle.Entry> places(Puzzle p, char letter) {
        List<Puzzle.Entry> out = new ArrayList<>(), entries = p.entries();
        Set<Integer> named = new TreeSet<>();
        String wanted = String.valueOf(letter);
        for (int pass = 0; pass < 2; pass++) for (Puzzle.Entry e : entries) {
            if (e.across != (pass == 0)) continue;
            boolean holds = false;
            for (int cell : e.cells) if (!named.contains(cell) && p.displayedToken(cell).contains(wanted)) holds = true;
            if (!holds) continue;
            for (int cell : e.cells) if (p.displayedToken(cell).contains(wanted)) named.add(cell);
            out.add(e);
        }
        Collections.sort(out, new java.util.Comparator<Puzzle.Entry>() {
            public int compare(Puzzle.Entry a, Puzzle.Entry b) { return a.cells[0] != b.cells[0] ? a.cells[0] - b.cells[0] : a.across == b.across ? 0 : a.across ? -1 : 1; }
        });
        return out;
    }

    // ---- reading

    private void read(Puzzle p, FillSettings.Resolved rules) {
        pangramState = PolicyReport.pangramState(pangram, complete, PolicyReport.waiverCovers(p, "pangram"));
        review = null;
        try {
            if (FillSettings.OFF.equals(rule)) repeats = PolicyReport.Repeats.ofFamilies(null, slots, rule, allowed);
            else if (failed()) repeats = PolicyReport.Repeats.unchecked(rule);
            else if (families != null && complete) {
                // A complete grid reads as a review of a complete grid does.
                review = whole(p, families);
                PolicyReport report = PolicyReport.ofReview(review, rule);
                repeats = report == null || report.repeats == null ? PolicyReport.Repeats.unchecked(rule) : report.repeats;
            } else {
                JSONObject part = part(families != null ? families : carried);
                if (families != null) review = part;
                repeats = PolicyReport.Repeats.ofFamilies(part, slots, rule, allowed);
            }
        } catch (org.json.JSONException impossible) { review = null; repeats = PolicyReport.Repeats.unchecked(rule); }
        repeatState = PolicyReport.repeatState(repeats, complete, PolicyReport.waiverCovers(p, "duplication"), p.dismissed);
        // Until the engine has answered for this grid nothing reads as passed, waived or allowed:
        // a complete grid is not checked yet, a grid with open squares is incomplete. A repeat
        // among unchanged answers is still shown as what it is.
        if (checking() && repeatState != CheckState.PROBLEM && repeatState != CheckState.ADVISORY) repeatState = complete ? CheckState.UNCHECKED : CheckState.INCOMPLETE;
        openAdvisories = repeats.openAdvisories(p.dismissed).size();
        repeatSummary = repeats.summary(repeatState, p.dismissed);
        Set<Integer> strict = new TreeSet<>(), advisory = new TreeSet<>();
        PolicyReport.Kind[] kinds = repeats.cellKinds(p.manual.length, p.dismissed);
        for (int i = 0; i < kinds.length; i++) { if (kinds[i] == PolicyReport.Kind.STRICT) strict.add(i); else if (kinds[i] == PolicyReport.Kind.ADVISORY) advisory.add(i); }
        strictCells = Collections.unmodifiableSet(strict); advisoryCells = Collections.unmodifiableSet(advisory);
    }

    /** The answer for a partly filled grid, in the form of the engine's wordFamilies answer. */
    private JSONObject part(JSONArray list) throws org.json.JSONException {
        JSONArray keys = new JSONArray();
        for (String word : words) keys.put(word == null ? JSONObject.NULL : new JSONObject().put("word", word));
        return new JSONObject().put("ok", true).put("keys", keys).put("families", list);
    }

    /**
     * The answer for a complete grid, in the form of a quality review: the families become the
     * repeat section of a policy report. An answer is locked when the puzzle locks every square of
     * it; locked answers that clearly repeat one another are listed as the engine lists them (two
     * or more locked answers of a clear repeat that no allowance names).
     */
    private JSONObject whole(Puzzle p, JSONArray list) throws org.json.JSONException {
        JSONArray strict = new JSONArray(), advisory = new JSONArray(), allowedOnes = new JSONArray(), lockedRepeats = new JSONArray();
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject f = list.optJSONObject(i); if (f == null) continue;
            String kind = f.optString("kind");
            JSONArray answers = answers(f.optJSONArray("indexes"), f.optJSONArray("answers"), false);
            JSONObject family = new JSONObject().put("key", f.optString("key")).put("kind", kind).put("reason", f.optString("reason"))
                .put("answers", answers).put("also", answers(f.optJSONArray("alsoIndexes"), f.optJSONArray("also"), false));
            if (f.optJSONArray("keys") != null) family.put("keys", f.optJSONArray("keys"));
            if ("strict".equals(kind)) {
                strict.put(family);
                JSONArray held = answers(f.optJSONArray("indexes"), f.optJSONArray("answers"), true);
                int open = 0; StringBuilder id = new StringBuilder();
                for (int a = 0; a < held.length(); a++) { JSONObject m = held.getJSONObject(a); if (!allowed.contains(m.optString("word"))) open++; id.append(m.optInt("number")).append(m.optInt("direction")).append(','); }
                if (open >= 2 && !seen.contains(id.toString())) { seen.add(id.toString()); lockedRepeats.put(new JSONObject().put("key", f.optString("key")).put("answers", held)); }
            } else if ("advisory".equals(kind)) advisory.put(family);
            else if ("allowed".equals(kind)) allowedOnes.put(family);
        }
        JSONObject duplication = new JSONObject().put("mode", rule).put("strict", strict).put("advisory", advisory).put("allowed", allowedOnes)
            .put("lockedRepeats", lockedRepeats).put("lockedConflicts", lockedRepeats.length());
        JSONArray shown = new JSONArray();
        for (Puzzle.Entry e : p.entries()) shown.put(new JSONObject().put("number", e.number).put("direction", e.across ? 0 : 1).put("word", p.displayedWord(e)));
        return new JSONObject().put("ok", true).put("model", true).put("answers", shown).put("policy", new JSONObject().put("qualifies", true).put("duplication", duplication));
    }

    /** The answers at these positions as a policy report names them; lockedOnly keeps the locked ones. */
    private JSONArray answers(JSONArray indexes, JSONArray named, boolean lockedOnly) throws org.json.JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; indexes != null && i < indexes.length(); i++) {
            int at = indexes.optInt(i, -1); if (at < 0 || at >= slots.size()) continue;
            PolicyReport.Slot s = slots.get(at);
            if (lockedOnly && !s.locked) continue;
            JSONArray cells = new JSONArray(); for (int cell : s.cells) cells.put(cell);
            out.put(new JSONObject().put("number", s.number).put("direction", s.across ? 0 : 1).put("word", named == null ? String.valueOf(s.answer) : named.optString(i, String.valueOf(s.answer)))
                .put("locked", s.locked).put("cells", cells));
        }
        return out;
    }

    /**
     * The families of a policy report in the wordFamilies form, by position in slots. Null when the
     * report has no repeat section or was made with the rule off (the engine reports the rule as
     * off when it has no word data), and when the report is about another grid: it names an answer
     * that is not on screen as it names it, or its letter counts are not those of the grid (counts).
     */
    static JSONArray fromPolicy(JSONObject policy, List<PolicyReport.Slot> slots, int[] counts) {
        JSONObject duplication = policy == null ? null : policy.optJSONObject("duplication");
        if (duplication == null || FillSettings.OFF.equals(PolicyReport.level(duplication.optString("mode")))) return null;
        JSONObject letters = policy.optJSONObject("pangram"); JSONArray counted = letters == null ? null : letters.optJSONArray("counts");
        for (int i = 0; counted != null && counts != null && i < 26 && i < counted.length(); i++) if (counted.optInt(i, -1) != counts[i]) return null;
        Map<String, Integer> at = new HashMap<>();
        for (int i = 0; i < slots.size(); i++) at.put(slots.get(i).number + (slots.get(i).across ? "A" : "D"), i);
        JSONArray out = new JSONArray();
        try {
            for (String kind : new String[] { "strict", "allowed", "advisory" }) {
                JSONArray list = duplication.optJSONArray(kind);
                for (int i = 0; list != null && i < list.length(); i++) {
                    JSONObject f = list.optJSONObject(i); if (f == null) continue;
                    JSONArray indexes = new JSONArray(), answers = new JSONArray(), alsoIndexes = new JSONArray(), also = new JSONArray();
                    if (!place(f.optJSONArray("answers"), slots, at, indexes, answers) || !place(f.optJSONArray("also"), slots, at, alsoIndexes, also)) return null;
                    JSONObject family = new JSONObject().put("key", f.optString("key")).put("kind", kind).put("reason", f.optString("reason"))
                        .put("answers", answers).put("indexes", indexes).put("also", also).put("alsoIndexes", alsoIndexes);
                    if (f.optJSONArray("keys") != null) family.put("keys", f.optJSONArray("keys"));
                    out.put(family);
                }
            }
        } catch (org.json.JSONException impossible) { return null; }
        return out;
    }

    private static boolean place(JSONArray named, List<PolicyReport.Slot> slots, Map<String, Integer> at, JSONArray indexes, JSONArray answers) {
        for (int i = 0; named != null && i < named.length(); i++) {
            JSONObject a = named.optJSONObject(i); if (a == null) return false;
            Object d = a.opt("direction");
            boolean across = d instanceof Number ? ((Number) d).intValue() == 0 : "across".equalsIgnoreCase(String.valueOf(d));
            Integer index = at.get(a.optInt("number") + (across ? "A" : "D"));
            if (index == null || !a.optString("word").equals(slots.get(index).answer)) return false;
            indexes.put(index.intValue()); answers.put(a.optString("word"));
        }
        return true;
    }

    /**
     * The families of the grid before that are still true of this one, shown while the engine is
     * asked. A family keeps the answers that stand unchanged, when two or more do: the answers of
     * a family share one key, so any two of them still share it. A clear repeat needs two standing
     * answers that no allowance names. A family that a changed allowance touches (its key or one
     * of its answers) is left for the engine, and so is everything when the pattern changed.
     */
    private static JSONArray carry(JSONArray list, String[] before, String[] now, boolean samePattern, Set<String> allowedBefore, Set<String> allowedNow) {
        JSONArray out = new JSONArray();
        if (list == null || !samePattern || before.length != now.length) return out;
        Set<String> changed = new TreeSet<>(allowedBefore), both = new TreeSet<>(allowedBefore);
        changed.addAll(allowedNow); both.retainAll(allowedNow); changed.removeAll(both);
        try {
            for (int i = 0; i < list.length(); i++) {
                JSONObject f = list.optJSONObject(i); JSONArray was = f == null ? null : f.optJSONArray("indexes");
                if (was == null) continue;
                boolean touched = changed.contains(f.optString("key"));
                JSONArray keys = f.optJSONArray("keys");
                for (int k = 0; keys != null && k < keys.length(); k++) if (changed.contains(keys.optString(k))) touched = true;
                JSONArray indexes = new JSONArray(), answers = new JSONArray();
                int open = 0;
                for (int a = 0; a < was.length(); a++) {
                    int at = was.optInt(a, -1);
                    if (at >= 0 && at < before.length && before[at] != null && changed.contains(before[at])) touched = true;
                    if (!stands(at, before, now)) continue;
                    indexes.put(at); answers.put(now[at]);
                    if (!allowedNow.contains(now[at])) open++;
                }
                if (touched || indexes.length() < 2 || ("strict".equals(f.optString("kind")) && open < 2)) continue;
                JSONArray alsoIndexes = new JSONArray(), also = new JSONArray(), alsoWas = f.optJSONArray("alsoIndexes");
                for (int a = 0; alsoWas != null && a < alsoWas.length(); a++) if (stands(alsoWas.optInt(a, -1), before, now)) { alsoIndexes.put(alsoWas.optInt(a)); also.put(now[alsoWas.optInt(a)]); }
                out.put(new JSONObject(f.toString()).put("indexes", indexes).put("answers", answers).put("alsoIndexes", alsoIndexes).put("also", also));
            }
        } catch (org.json.JSONException impossible) { return new JSONArray(); }
        return out;
    }

    private static boolean stands(int at, String[] before, String[] now) { return at >= 0 && at < now.length && now[at] != null && now[at].equals(before[at]); }

    /** True when the engine's answer lists exactly the answers this check asked about. */
    private boolean about(JSONArray keys) {
        if (keys == null || keys.length() != words.length) return false;
        for (int i = 0; i < words.length; i++) {
            JSONObject k = keys.optJSONObject(i);
            if (k == null ? words[i] != null : !k.optString("word").equals(words[i])) return false;
        }
        return true;
    }
}
