package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The engine's policy report read into plain values (CrossStudio 1.1): alphabet coverage and the
 * repeated-word families, with the one state rule the grid's indicators and Puzzle Quality share,
 * so both always show the same numbers. This is the app's only reader of that report. No Android
 * view classes; host tests read real engine output through it (fixtures/quality-1.1/reviews.json).
 *
 * Repeats are families: one per repeated word, listing every answer that carries it. Counts are
 * families, never pairs. Nothing here infers intent from typing, keeping or locking an answer.
 * Only an explicit allowance for the puzzle turns a clear repeat into an allowed one, and an
 * allowed repeat is reported as allowed, never as passed.
 *
 * Reading a report:
 *   PolicyReport r = PolicyReport.of(snapshot.optJSONObject("policy"));   // null while there is no fill
 *   r.pangram.present, r.pangram.missing, r.pangram.countText()           // 24, [J, Q], "24/26"
 *   r.repeats.strict, r.repeats.advisory, r.repeats.allowed               // families; size() is the count
 *   family.key, family.reasonText(), family.members                       // each member: number, across, answer
 *   r.repeats.lockedRepeats, r.qualifies
 *   PolicyReport.pangramState(...), PolicyReport.repeatState(...)         // the CheckState to show
 *
 * Three sources give the same objects:
 *   {@link #of} reads a policy report (a fill snapshot, an alternative, a proposal);
 *   {@link #ofReview} reads a quality review of a complete grid;
 *   {@link Pangram#count} and {@link Repeats#ofFamilies} cover a partly filled grid, the first
 *   locally and the second from the engine's wordFamilies answer to {@link #familiesCommand}.
 */
public final class PolicyReport {
    /** A clear repeat, a possible one worth a look, or a clear repeat the constructor allowed. */
    public enum Kind { STRICT, ADVISORY, ALLOWED }

    /** False when a required rule is unmet, or when a required check could not run. */
    public final boolean qualifies;
    /** Null when the report has no pangram section. */
    public final Pangram pangram;
    /** Null when the report has no repeated-word section. */
    public final Repeats repeats;

    private PolicyReport(boolean qualifies, Pangram pangram, Repeats repeats) { this.qualifies = qualifies; this.pangram = pangram; this.repeats = repeats; }

    /**
     * Reads the "policy" object of a fill snapshot, alternative, proposal or review. Null when
     * absent. The fill qualifies only when the engine says so and nothing read here contradicts it.
     */
    public static PolicyReport of(JSONObject policy) {
        if (policy == null) return null;
        JSONObject pg = policy.optJSONObject("pangram"), dup = policy.optJSONObject("duplication");
        Pangram pangram = pg == null ? null : Pangram.of(pg);
        Repeats repeats = dup == null ? null : Repeats.of(dup);
        boolean unmet = pangram != null && FillSettings.REQUIRE.equals(pangram.mode) && !pangram.all()
            || repeats != null && FillSettings.REQUIRE.equals(repeats.mode) && !repeats.strict.isEmpty();
        return new PolicyReport(policy.optBoolean("qualifies", true) && !unmet, pangram, repeats);
    }

    /**
     * Reads a quality review of a complete grid. Without the word-quality model the engine cannot
     * look for repeats and reports the rule as off; this reading keeps the constructor's rule
     * (duplicationRule: off, prefer or require) and marks repeats as not checked. Null when the
     * review is absent or the engine reported an error.
     */
    public static PolicyReport ofReview(JSONObject review, String duplicationRule) {
        if (review == null || !review.optBoolean("ok", false)) return null;
        PolicyReport r = of(review.optJSONObject("policy"));
        if (r == null || review.optBoolean("model", true)) return r;
        String rule = level(duplicationRule);
        return new PolicyReport(r.qualifies && !FillSettings.REQUIRE.equals(rule), r.pangram, Repeats.unchecked(rule));
    }

    /** One answer of a repeat family. */
    public static final class Member {
        public final int number;
        public final boolean across;
        public final String answer;
        /** Every square of the answer is locked, so no fill can change it. Says nothing about intent. */
        public final boolean locked;
        public final int[] cells;
        Member(int number, boolean across, String answer, boolean locked, int[] cells) { this.number = number; this.across = across; this.answer = answer; this.locked = locked; this.cells = cells; }
        /** "12 Across". */
        public String label() { return number + (across ? " Across" : " Down"); }
        /** "12A". */
        public String shortLabel() { return number + (across ? "A" : "D"); }
        boolean same(Member other) { return number == other.number && across == other.across; }
    }

    /** One repeated word with every answer that carries it. */
    public static final class Family {
        public final Kind kind;
        /** The repeated word as shown. */
        public final String key;
        /** Every word the same answers share. Allowing the repeat allows them all. */
        public final List<String> keys;
        /** The engine's reason: same, forms, shared, possible or similar. Other values are read tolerantly. */
        public final String reason;
        /** Every answer that carries the word, in grid order, each listed once. */
        public final List<Member> members;
        /** Answers that may carry it too (clear and allowed families only). */
        public final List<Member> possible;
        /** Two or more locked members repeat one another: no fill can cure it, only an unlock or an allowance. */
        public final boolean lockedConflict;

        Family(Kind kind, String key, List<String> keys, String reason, List<Member> members, List<Member> possible, boolean lockedConflict) {
            this.kind = kind; this.key = key; this.keys = Collections.unmodifiableList(keys); this.reason = reason;
            this.members = Collections.unmodifiableList(members); this.possible = Collections.unmodifiableList(possible); this.lockedConflict = lockedConflict;
        }

        /** The key under which an advisory family is dismissed for the puzzle (the 1.0 key, so saved dismissals still apply). */
        public String dismissKey() { return "near:" + key; }

        /** The reason in a few words. A reason this reader does not know reads by the family's kind. */
        public String reasonText() {
            if ("same".equals(reason)) return "Same answer";
            if ("forms".equals(reason)) return "Same word, another form";
            if ("shared".equals(reason)) return "Shared word";
            if ("similar".equals(reason)) return "Nearly the same";
            return kind == Kind.ADVISORY ? "Possible repeat" : "Repeated word";
        }

        /**
         * The allowances that clear this family for the puzzle, or an empty list when allowing has
         * no effect: the engine honors an allowance for a clear repeat and for two nearly identical
         * answers, not for an uncertain split. Every key is needed, and each must fit the saved
         * format (2 to 21 letters).
         */
        public List<String> allowKeys() {
            if (kind != Kind.STRICT && !(kind == Kind.ADVISORY && "similar".equals(reason))) return Collections.emptyList();
            for (String k : keys) if (!k.matches("[A-Z]{2,21}")) return Collections.emptyList();
            return keys;
        }

        /** The puzzle's allowances that cover this family: its words, or member answers allowed by name. */
        public List<String> allowedBy(Collection<String> allowedRepeats) {
            List<String> out = new ArrayList<>();
            if (allowedRepeats == null) return out;
            for (String k : keys) if (allowedRepeats.contains(k) && !out.contains(k)) out.add(k);
            for (Member m : members) if (allowedRepeats.contains(m.answer) && !out.contains(m.answer)) out.add(m.answer);
            return out;
        }

        public Member member(int number, boolean across) {
            for (Member m : members) if (m.number == number && m.across == across) return m;
            return null;
        }

        /** "3D STAYSAT, 13D STAYPUT, 58A STAYMAD". */
        public String membersText() {
            StringBuilder s = new StringBuilder();
            for (Member m : members) { if (s.length() > 0) s.append(", "); s.append(m.shortLabel()).append(' ').append(m.answer); }
            return s.toString();
        }
    }

    /** The repeated-word result for one grid. */
    public static final class Repeats {
        /** The rule in force: off, prefer or require. */
        public final String mode;
        /** False when the rule is off or the engine could not look (no word-quality model, no answer). */
        public final boolean checked;
        /** True when only the complete answers of a partly filled grid were compared. */
        public final boolean partial;
        /** Clear repeats that nothing allows: the count the rule is about. */
        public final List<Family> strict;
        /** Possible repeats, worth a look only. */
        public final List<Family> advisory;
        /** Clear repeats covered by an allowance for the puzzle. */
        public final List<Family> allowed;
        /**
         * Groups of locked answers that clearly repeat one another, each with the shared word and
         * only its locked answers. No fill can cure these; under a required rule the engine stops
         * searching and says so.
         */
        public final List<Family> lockedRepeats;
        /** How many such groups there are, as the engine counts them. */
        public final int lockedConflicts;

        private Repeats(String mode, boolean checked, boolean partial, List<Family> strict, List<Family> advisory, List<Family> allowed, List<Family> lockedRepeats, int lockedConflicts) {
            this.mode = mode; this.checked = checked; this.partial = partial; this.lockedConflicts = lockedConflicts;
            this.strict = Collections.unmodifiableList(strict); this.advisory = Collections.unmodifiableList(advisory); this.allowed = Collections.unmodifiableList(allowed);
            this.lockedRepeats = Collections.unmodifiableList(lockedRepeats);
        }

        private static Repeats none(String mode, boolean checked, boolean partial) {
            return new Repeats(mode, checked, partial, new ArrayList<Family>(), new ArrayList<Family>(), new ArrayList<Family>(), new ArrayList<Family>(), 0);
        }

        /** The rule is on but nothing could be compared. */
        public static Repeats unchecked(String mode) { return none(level(mode), false, false); }

        /** Reads the "duplication" object of a policy report. */
        public static Repeats of(JSONObject duplication) {
            String mode = level(duplication.optString("mode"));
            List<Family> lockedRepeats = new ArrayList<>();
            JSONArray locked = duplication.optJSONArray("lockedRepeats");
            for (int i = 0; locked != null && i < locked.length(); i++) {
                JSONObject group = locked.optJSONObject(i); if (group == null) continue;
                List<Member> members = members(group.optJSONArray("answers"));
                if (members.size() >= 2) lockedRepeats.add(new Family(Kind.STRICT, group.optString("key"), keys(group), "locked", members, new ArrayList<Member>(), true));
            }
            return new Repeats(mode, !FillSettings.OFF.equals(mode), false,
                readFamilies(duplication.optJSONArray("strict"), Kind.STRICT, lockedRepeats), readFamilies(duplication.optJSONArray("advisory"), Kind.ADVISORY, lockedRepeats),
                readFamilies(duplication.optJSONArray("allowed"), Kind.ALLOWED, lockedRepeats), lockedRepeats, duplication.optInt("lockedConflicts", lockedRepeats.size()));
        }

        /**
         * Reads the engine's wordFamilies answer for a partly filled grid. slots is the list the
         * command was built from (see {@link #familiesCommand}); mode is the constructor's rule;
         * allowedRepeats are the puzzle's allowances, needed to tell which locked answers still
         * count against one another.
         */
        public static Repeats ofFamilies(JSONObject result, List<Slot> slots, String mode, Collection<String> allowedRepeats) {
            String rule = level(mode);
            if (FillSettings.OFF.equals(rule)) return none(rule, false, true);
            JSONArray list = result == null || !result.optBoolean("ok", false) ? null : result.optJSONArray("families");
            if (list == null) return unchecked(rule);
            List<Family> strict = new ArrayList<>(), advisory = new ArrayList<>(), allowed = new ArrayList<>(), lockedRepeats = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            for (int i = 0; i < list.length(); i++) {
                JSONObject f = list.optJSONObject(i); if (f == null) continue;
                Kind kind = kind(f.optString("kind")); if (kind == null) continue;
                List<Member> members = slotMembers(f.optJSONArray("indexes"), f.optJSONArray("answers"), slots);
                if (members.size() < 2) continue;
                // The engine's rule for locked answers: a clear repeat stays open while two or
                // more of them are not allowed by name. Groups with the same answers count once.
                List<Member> held = new ArrayList<>(); int open = 0;
                for (Member m : members) if (m.locked) { held.add(m); if (allowedRepeats == null || !allowedRepeats.contains(m.answer)) open++; }
                boolean conflict = kind == Kind.STRICT && open >= 2;
                Family family = new Family(kind, f.optString("key"), keys(f), f.optString("reason"), members, slotMembers(f.optJSONArray("alsoIndexes"), f.optJSONArray("also"), slots), conflict);
                (kind == Kind.STRICT ? strict : kind == Kind.ADVISORY ? advisory : allowed).add(family);
                if (!conflict) continue;
                Family group = new Family(Kind.STRICT, family.key, new ArrayList<>(family.keys), "locked", held, new ArrayList<Member>(), true);
                String id = group.membersText();
                if (!seen.contains(id)) { seen.add(id); lockedRepeats.add(group); }
            }
            return new Repeats(rule, true, true, strict, advisory, allowed, lockedRepeats, lockedRepeats.size());
        }

        /** Every family: clear repeats, then possible ones, then allowed ones. */
        public List<Family> families() {
            List<Family> all = new ArrayList<>(strict); all.addAll(advisory); all.addAll(allowed);
            return all;
        }

        /** The families of one kind. Their number is the count to show; it is never a number of pairs. */
        public List<Family> families(Kind kind) { return kind == Kind.STRICT ? strict : kind == Kind.ADVISORY ? advisory : allowed; }

        /** How many repeated words there are of a kind. */
        public int count(Kind kind) { return families(kind).size(); }

        /** The family shown under this word, of any kind; null when there is none. */
        public Family family(String key) {
            for (Family f : families()) if (f.key.equals(key)) return f;
            for (Family f : families()) if (f.keys.contains(key)) return f;
            return null;
        }

        /** Possible repeats the constructor has not dismissed for this puzzle. */
        public List<Family> openAdvisories(Collection<String> dismissed) {
            List<Family> out = new ArrayList<>();
            for (Family f : advisory) if (dismissed == null || !dismissed.contains(f.dismissKey())) out.add(f);
            return out;
        }

        /** Families with the given answer among their members or possible members. */
        public List<Family> familiesOf(int number, boolean across) {
            List<Family> out = new ArrayList<>();
            for (Family f : families()) {
                boolean has = f.member(number, across) != null;
                for (Member m : f.possible) if (m.number == number && m.across == across) has = true;
                if (has) out.add(f);
            }
            return out;
        }

        /**
         * The live warning for each square, for the grid's highlights: STRICT on every answer of a
         * clear repeat, ADVISORY on the answers of an undismissed possible repeat and on answers
         * that may share a clear one, null elsewhere. Allowed repeats are not warnings.
         */
        public Kind[] cellKinds(int cellCount, Collection<String> dismissed) {
            Kind[] out = new Kind[cellCount];
            for (Family f : openAdvisories(dismissed)) for (Member m : f.members) mark(out, m, Kind.ADVISORY);
            for (Family f : strict) for (Member m : f.possible) mark(out, m, Kind.ADVISORY);
            for (Family f : strict) for (Member m : f.members) mark(out, m, Kind.STRICT);
            return out;
        }
        private static void mark(Kind[] out, Member m, Kind kind) { for (int cell : m.cells) if (cell >= 0 && cell < out.length) out[cell] = kind; }

        /** A few words for the state, with family counts: "4 repeats · 2 possible". */
        public String summary(CheckState state, Collection<String> dismissed) {
            if (state == CheckState.OFF) return "Rule off";
            if (state == CheckState.UNCHECKED || !checked) return "Not checked";
            List<String> parts = new ArrayList<>();
            int open = openAdvisories(dismissed).size();
            if (!strict.isEmpty()) parts.add(strict.size() + (strict.size() == 1 ? " repeat" : " repeats") + (state == CheckState.WAIVED ? " waived" : ""));
            if (open > 0) parts.add(open + " possible");
            if (!allowed.isEmpty()) parts.add(allowed.size() + " allowed");
            if (parts.isEmpty()) return partial ? "None so far" : "No repeated words";
            return join(" · ", parts);
        }
    }

    /** Alphabet coverage for one grid. */
    public static final class Pangram {
        /** The rule in force: off, prefer or require. */
        public final String mode;
        /** How often each letter A to Z appears. Each square counts once; a rebus square counts every letter it holds. */
        public final int[] counts;
        /** Letters present, out of 26. */
        public final int present;
        /** The letters that do not appear, in order. */
        public final List<String> missing;
        /** The constructor's rare letters with their counts, in alphabetical order. */
        public final Map<String, Integer> rare;
        public final int rareTarget;
        /** True when the double pangram goal is on. */
        public final boolean doubleGoal;
        /** With the double pangram goal: letters appearing fewer than twice. */
        public final List<String> doubleMissing;

        private Pangram(String mode, int[] counts, Map<String, Integer> rare, int rareTarget, boolean doubleGoal) {
            this.mode = mode; this.counts = counts; this.rare = Collections.unmodifiableMap(rare); this.rareTarget = rareTarget; this.doubleGoal = doubleGoal;
            // One source for every number shown: the letter counts.
            List<String> missing = new ArrayList<>(), doubleMissing = new ArrayList<>(); int n = 0;
            for (int c = 0; c < 26; c++) {
                String letter = String.valueOf((char) ('A' + c));
                if (counts[c] > 0) n++; else missing.add(letter);
                if (doubleGoal && counts[c] < 2) doubleMissing.add(letter);
            }
            this.present = n; this.missing = Collections.unmodifiableList(missing); this.doubleMissing = Collections.unmodifiableList(doubleMissing);
        }

        /** Reads the "pangram" object of a policy report. */
        public static Pangram of(JSONObject pangram) {
            int[] counts = new int[26];
            JSONArray c = pangram.optJSONArray("counts");
            if (c != null) for (int i = 0; i < 26 && i < c.length(); i++) counts[i] = Math.max(0, c.optInt(i));
            else {
                // A short form without counts lists the missing letters only.
                List<String> missing = strings(pangram.optJSONArray("missing"));
                for (int i = 0; i < 26; i++) counts[i] = missing.contains(String.valueOf((char) ('A' + i))) ? 0 : 1;
            }
            Map<String, Integer> rare = new TreeMap<>();
            JSONObject r = pangram.optJSONObject("rare");
            JSONArray names = r == null ? null : r.names();
            for (int i = 0; names != null && i < names.length(); i++) rare.put(names.optString(i), r.optInt(names.optString(i)));
            return new Pangram(level(pangram.optString("mode")), counts, rare, pangram.optInt("rareTarget", 2), pangram.optBoolean("doublePangram", false));
        }

        /**
         * Counts the letters of a grid locally, complete or not, by the engine's rule. tokens holds
         * one value per square: the letters shown (several for a rebus), a blank for an open square
         * and "." for a block. For a complete grid this equals the engine's report.
         */
        public static Pangram count(String[] tokens, String mode, String rareLetters, int rareTarget, boolean doubleGoal) {
            int[] counts = new int[26];
            if (tokens != null) for (String token : tokens) {
                if (token == null) continue;
                for (int k = 0; k < token.length(); k++) { int c = token.charAt(k) - 'A'; if (c >= 0 && c < 26) counts[c]++; }
            }
            Map<String, Integer> rare = new TreeMap<>();
            String letters = rareLetters == null ? FillSettings.DEFAULT_RARE : rareLetters.toUpperCase(Locale.ROOT);
            for (int k = 0; k < letters.length(); k++) { int c = letters.charAt(k) - 'A'; if (c >= 0 && c < 26) rare.put(String.valueOf(letters.charAt(k)), counts[c]); }
            return new Pangram(level(mode), counts, rare, Math.max(1, Math.min(3, rareTarget)), doubleGoal);
        }

        /** Every letter appears. */
        public boolean all() { return present == 26; }
        /** "24/26". */
        public String countText() { return present + "/26"; }
        /** "J Q", every missing letter. */
        public String missingText() { return join(" ", missing); }
        /** The missing letters, or their number when the list is long: "J Q X Z" or "18 letters". */
        public String missingBrief() { return missing.size() <= 8 ? missingText() : missing.size() + " letters"; }
        /** "J0 K1 Q0 V1 X0 Z0". */
        public String rareText() {
            StringBuilder s = new StringBuilder();
            for (Map.Entry<String, Integer> e : rare.entrySet()) { if (s.length() > 0) s.append(' '); s.append(e.getKey()).append(e.getValue()); }
            return s.toString();
        }

        /** A few words for the state: "All 26 letters", "Missing J Q". */
        public String summary(CheckState state) {
            if (state == CheckState.OFF) return "Rule off";
            if (state == CheckState.UNCHECKED) return "Not checked";
            if (all()) return "All 26 letters";
            if (state == CheckState.WAIVED) return "Waived · missing " + missingBrief();
            return "Missing " + missingBrief() + (state == CheckState.INCOMPLETE ? " so far" : "");
        }
    }

    /**
     * The pangram state, for the grid's indicator and Puzzle Quality alike. gridComplete says
     * whether every white square shows a letter; waived says whether the constructor's waiver
     * covers this grid (see {@link #waiverCovers}). A rule that is off is never passed, and a
     * waiver is never passed.
     */
    public static CheckState pangramState(Pangram pangram, boolean gridComplete, boolean waived) {
        if (pangram == null) return CheckState.UNCHECKED;
        if (FillSettings.OFF.equals(pangram.mode)) return CheckState.OFF;
        if (pangram.all()) return CheckState.PASSED;
        if (!gridComplete) return CheckState.INCOMPLETE;
        if (waived) return CheckState.WAIVED;
        return FillSettings.REQUIRE.equals(pangram.mode) ? CheckState.PROBLEM : CheckState.ADVISORY;
    }

    /**
     * The repeated-word state, for the grid's indicator and Puzzle Quality alike. waived says
     * whether the constructor's waiver covers this grid (see {@link #waiverCovers}); dismissed
     * holds the puzzle's dismissed advisory keys. Clear repeats are a problem under Require and an
     * advisory under Prefer; allowed repeats and waivers are never passed; a rule that is off or a
     * check that could not run is never passed.
     */
    public static CheckState repeatState(Repeats repeats, boolean gridComplete, boolean waived, Collection<String> dismissed) {
        if (repeats == null) return CheckState.UNCHECKED;
        if (FillSettings.OFF.equals(repeats.mode)) return CheckState.OFF;
        if (!repeats.checked) return CheckState.UNCHECKED;
        CheckState state = gridComplete && !repeats.partial ? CheckState.PASSED : CheckState.INCOMPLETE;
        if (!repeats.allowed.isEmpty()) state = CheckState.worst(state, CheckState.WAIVED);
        if (!repeats.openAdvisories(dismissed).isEmpty()) state = CheckState.worst(state, CheckState.ADVISORY);
        if (!repeats.strict.isEmpty()) state = CheckState.worst(state, waived ? CheckState.WAIVED : FillSettings.REQUIRE.equals(repeats.mode) ? CheckState.PROBLEM : CheckState.ADVISORY);
        return state;
    }

    /**
     * Whether the constructor's waiver of a rule ("pangram" or "duplication") covers the grid on
     * screen. The waiver is given when a fill that misses the rule is kept, so it covers a grid
     * whose every white square holds an entered letter. Once a search has put other letters on
     * screen the rule is open again until that fill is kept too.
     */
    public static boolean waiverCovers(Puzzle p, String rule) {
        if (!p.waivers.contains(rule)) return false;
        for (int i = 0; i < p.manual.length; i++) if (!p.blocks[i] && p.manual[i] == ' ') return false;
        return true;
    }

    /**
     * The squares no search may change, one value per square in the engine's form: "." for a block,
     * the letters of a locked square, " " for every other square. Only an explicit lock counts:
     * a typed or kept letter is not locked. An old lock on a partly typed answer holds only the
     * squares that have letters.
     *
     * LOCK MODEL: when the lock model is merged, build this from the puzzle's locked tokens
     * (Puzzle.lockedTokens()), so placed theme answers that lock by default are included.
     */
    public static String[] lockCells(Puzzle p) {
        String[] cells = new String[p.manual.length];
        for (int i = 0; i < cells.length; i++) cells[i] = p.blocks[i] ? "." : " ";
        for (Puzzle.Entry e : p.entries()) if (Boolean.TRUE.equals(p.entryLocks.get(e.key()))) for (int cell : e.cells) cells[cell] = p.fixedToken(cell);
        return cells;
    }

    /** One answer position of a grid, for checking a partly filled grid. */
    public static final class Slot {
        public final int number;
        public final boolean across;
        public final int[] cells;
        /** The answer when it is complete and long enough to compare, else null. */
        public final String answer;
        public final boolean locked;
        public Slot(int number, boolean across, int[] cells, String answer, boolean locked) { this.number = number; this.across = across; this.cells = cells; this.answer = answer; this.locked = locked; }
    }

    /**
     * Every answer position of the puzzle in grid order, which is the engine's order. An answer is
     * locked when every one of its squares is locked in lockCells (see {@link #lockCells}), the
     * rule the engine applies to the cells of a request. Null lockCells means the puzzle's own.
     */
    public static List<Slot> slots(Puzzle p, String[] lockCells) {
        String[] held = lockCells != null && lockCells.length == p.manual.length ? lockCells : lockCells(p);
        List<Slot> out = new ArrayList<>();
        for (Puzzle.Entry e : p.entries()) {
            boolean locked = true;
            for (int cell : e.cells) if (held[cell] == null || held[cell].trim().isEmpty()) locked = false;
            String word = p.displayedWord(e);
            out.add(new Slot(e.number, e.across, e.cells, e.cells.length >= 3 && word.matches("[A-Z]{3,252}") ? word : null, locked));
        }
        return out;
    }

    /**
     * The engine command that looks for repeats among the complete answers of a partly filled
     * grid: every position in grid order, null where the answer is incomplete, with the puzzle's
     * allowances. Read the answer with {@link Repeats#ofFamilies}.
     */
    public static JSONObject familiesCommand(List<Slot> slots, Collection<String> allowedRepeats) throws org.json.JSONException {
        JSONArray words = new JSONArray();
        for (Slot s : slots) words.put(s.answer == null ? JSONObject.NULL : s.answer);
        return new JSONObject().put("op", "wordFamilies").put("words", words).put("allowedRepeats", new JSONArray(allowedRepeats == null ? new ArrayList<String>() : new ArrayList<>(allowedRepeats)));
    }

    /** off, prefer or require; anything else reads as off, as the engine reads it. */
    static String level(String mode) { return FillSettings.level(mode, FillSettings.OFF); }

    private static Kind kind(String name) {
        if ("strict".equals(name)) return Kind.STRICT;
        if ("advisory".equals(name)) return Kind.ADVISORY;
        if ("allowed".equals(name)) return Kind.ALLOWED;
        return null;
    }

    private static List<Family> readFamilies(JSONArray list, Kind kind, List<Family> lockedRepeats) {
        List<Family> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject f = list.optJSONObject(i); if (f == null) continue;
            List<Member> members = members(f.optJSONArray("answers"));
            // A family is two or more answers; anything less is not a repeat.
            if (members.size() < 2) continue;
            // The engine lists the locked answers that repeat one another; a group belongs to
            // every clear family that holds all of its answers.
            boolean conflict = false;
            if (kind == Kind.STRICT) for (Family group : lockedRepeats) if (containsAll(members, group.members)) conflict = true;
            out.add(new Family(kind, f.optString("key"), keys(f), f.optString("reason"), members, members(f.optJSONArray("also")), conflict));
        }
        return out;
    }

    private static boolean containsAll(List<Member> members, List<Member> group) {
        for (Member g : group) { boolean found = false; for (Member m : members) if (m.same(g)) found = true; if (!found) return false; }
        return true;
    }

    private static List<String> keys(JSONObject family) {
        List<String> keys = strings(family.optJSONArray("keys"));
        if (keys.isEmpty()) keys.add(family.optString("key"));
        return keys;
    }

    private static List<Member> members(JSONArray answers) {
        List<Member> out = new ArrayList<>();
        for (int i = 0; answers != null && i < answers.length(); i++) {
            JSONObject a = answers.optJSONObject(i); if (a == null) continue;
            Object d = a.opt("direction");
            boolean across = d instanceof Number ? ((Number) d).intValue() == 0 : "across".equalsIgnoreCase(String.valueOf(d));
            JSONArray c = a.optJSONArray("cells"); int[] cells = new int[c == null ? 0 : c.length()];
            for (int k = 0; k < cells.length; k++) cells[k] = c.optInt(k);
            Member m = new Member(a.optInt("number"), across, a.optString("word"), a.optBoolean("locked", a.optBoolean("authored", false)), cells);
            // Each answer is listed once, whatever the report says.
            boolean listed = false; for (Member other : out) if (other.same(m)) listed = true;
            if (!listed) out.add(m);
        }
        return out;
    }

    private static List<Member> slotMembers(JSONArray indexes, JSONArray answers, List<Slot> slots) {
        List<Member> out = new ArrayList<>();
        for (int i = 0; indexes != null && i < indexes.length(); i++) {
            int at = indexes.optInt(i, -1);
            if (at < 0 || at >= slots.size()) continue;
            Slot s = slots.get(at);
            Member m = new Member(s.number, s.across, answers == null ? String.valueOf(s.answer) : answers.optString(i, String.valueOf(s.answer)), s.locked, s.cells);
            boolean listed = false; for (Member other : out) if (other.same(m)) listed = true;
            if (!listed) out.add(m);
        }
        return out;
    }

    private static List<String> strings(JSONArray list) {
        List<String> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) out.add(list.optString(i));
        return out;
    }

    static String join(String separator, List<String> parts) {
        StringBuilder s = new StringBuilder();
        for (String part : parts) { if (s.length() > 0) s.append(separator); s.append(part); }
        return s.toString();
    }
}
