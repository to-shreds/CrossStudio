package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Required words (CrossStudio 1.1): answers the constructor wants in the grid. Pure Java: the list,
 * its options, the engine requests and the reading of the engine's answers, so the host tests run
 * the same code as the screen.
 *
 * The list is kept as typed, one answer per line. The engine is the only reader of a line
 * (requiredCheck): this class never normalizes text itself. What the engine read as a valid answer
 * becomes a {@link Word}, stored with its squares exactly as the engine returned them, and that
 * reading is what later requests send back, so the two can never disagree.
 *
 * Inclusion is a constraint of its own. A word on the list must appear as a whole answer in every
 * later fill of the puzzle (see {@link #require}); it is not a lock and not a theme answer. A line
 * that is removed stops being required at once, and nothing else changes. No word is ever dropped,
 * replaced or relaxed by this code: a list that cannot be met is reported.
 */
public final class RequiredWords {
    private RequiredWords() {}

    public static final String CURRENT = "current", GENERATE = "generate";
    public static final String OFF = "off", PREFER = "prefer", EXACT = "exact";
    public static final String EITHER = "either", ACROSS = "across", DOWN = "down";

    /** One answer of the list, as the engine read it. */
    public static final class Word {
        /** The line as typed. */
        public final String text;
        /** One element per square; a rebus square holds several letters. */
        public final String[] tokens;
        /** Outside the puzzle's word list when it was last read: allowed as this one answer, in this puzzle only. */
        public final boolean custom;
        /** The word's own limit: "" (any answer), "A" or "D" (a direction), or one answer such as "17A". */
        public final String limit;

        public Word(String text, String[] tokens, boolean custom, String limit) {
            this.text = text; this.tokens = tokens.clone(); this.custom = custom; this.limit = limit(limit);
        }
        /** The answer's letters. */
        public String word() { StringBuilder s = new StringBuilder(); for (String token : tokens) s.append(token); return s.toString(); }
        public int squares() { return tokens.length; }
        public boolean rebus() { for (String token : tokens) if (token.length() > 1) return true; return false; }
        /** The engine's reading written back in the form it reads: letters, with brackets around a rebus square. */
        public String canonical() {
            StringBuilder s = new StringBuilder();
            for (String token : tokens) { if (token.length() > 1) s.append('[').append(token).append(']'); else s.append(token); }
            return s.toString();
        }
        public Word limited(String next) { return new Word(text, tokens, custom, next); }
        /** 0 for Across, 1 for Down, -1 when the limit names no direction. */
        public int direction() { return limit.endsWith("A") ? 0 : limit.endsWith("D") ? 1 : -1; }
        /** The number of the one answer the word is pinned to, or 0. */
        public int pin() { return limit.length() > 1 ? Integer.parseInt(limit.substring(0, limit.length() - 1)) : 0; }
        /** True when the limit lets the word stand in this answer. */
        public boolean allows(Puzzle.Entry e) {
            if (limit.isEmpty()) return true;
            if (e.across != (direction() == 0)) return false;
            return pin() == 0 || pin() == e.number;
        }
        /** "Any", "Across", "Down" or "17 Across". */
        public String limitLabel() {
            if (limit.isEmpty()) return "Any";
            String way = direction() == 0 ? "Across" : "Down";
            return pin() == 0 ? way : pin() + " " + way;
        }
        /** The entry the engine reads: the word alone, or the word with its limit. */
        Object request(boolean pins) throws Exception { return request(canonical(), pins); }
        Object request(String word, boolean pins) throws Exception {
            if (limit.isEmpty() || pin() > 0 && !pins) return word;
            JSONObject entry = new JSONObject().put("word", word);
            String way = direction() == 0 ? ACROSS : DOWN;
            if (pin() == 0) entry.put("direction", way); else entry.put("pin", new JSONObject().put("number", pin()).put("direction", way));
            return entry;
        }
    }

    /** A well-formed limit, or "" for anything else. */
    public static String limit(String value) { return value != null && value.matches("([1-9][0-9]{0,2})?[AD]") ? value : ""; }

    /** The choices of the Required Words screen, saved with the puzzle. */
    public static final class Options {
        /** CURRENT: the grid on screen, with its blocks and locks. GENERATE: new layouts built for the words. */
        public String scope = CURRENT;
        /** The size of new layouts, 15 or 21. */
        public int size = 15;
        public String direction = EITHER;
        public boolean exact, noCrossings, keepOrder, lockOnApply;

        public void set(Options from) { scope = from.scope; size = from.size; direction = from.direction; exact = from.exact; noCrossings = from.noCrossings; keepOrder = from.keepOrder; lockOnApply = from.lockOnApply; }
        public boolean current() { return !GENERATE.equals(scope); }
        boolean standard() { return current() && EITHER.equals(direction) && !exact && !noCrossings && !keepOrder && !lockOnApply; }
        JSONObject encode() throws Exception {
            JSONObject o = new JSONObject();
            if (!current()) o.put("scope", scope).put("size", size);
            if (!EITHER.equals(direction)) o.put("direction", direction);
            if (exact) o.put("exact", true);
            if (noCrossings) o.put("noCrossings", true);
            if (keepOrder) o.put("keepOrder", true);
            if (lockOnApply) o.put("lockOnApply", true);
            return o;
        }
        void decode(JSONObject o) {
            if (o == null) return;
            scope = GENERATE.equals(o.optString("scope")) ? GENERATE : CURRENT; size = o.optInt("size", 15) == 21 ? 21 : 15;
            String d = o.optString("direction", EITHER); direction = ACROSS.equals(d) || DOWN.equals(d) ? d : EITHER;
            exact = o.optBoolean("exact"); noCrossings = o.optBoolean("noCrossings"); keepOrder = o.optBoolean("keepOrder"); lockOnApply = o.optBoolean("lockOnApply");
        }
    }

    /** One search: a direct action, or the combination under More. */
    public static final class Search {
        public final String symmetric;
        public final boolean spread;
        public Search(String symmetric, boolean spread) { this.symmetric = EXACT.equals(symmetric) || PREFER.equals(symmetric) ? symmetric : OFF; this.spread = spread; }
        public static Search anywhere() { return new Search(OFF, false); }
        public static Search symmetric(Options o) { return new Search(o.exact ? EXACT : PREFER, false); }
        public static Search spread() { return new Search(OFF, true); }
        public static Search both(Options o) { return new Search(o.exact ? EXACT : PREFER, true); }
        public String label() {
            String s = OFF.equals(symmetric) ? "" : EXACT.equals(symmetric) ? "Symmetric (exact)" : "Symmetric";
            return s.isEmpty() ? (spread ? "Spread out" : "Anywhere") : spread ? s + " + spread" : s;
        }
    }

    // ----- The list

    /** The lines of the list that hold something, each trimmed of the white space around it. */
    public static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        if (text != null) for (String line : text.split("\\r\\n|\\n|\\r")) { String t = line.trim(); if (!t.isEmpty()) out.add(t); }
        return out;
    }

    /**
     * The list was edited. The text is kept as typed, and a word whose line is gone stops being
     * required at once. Words on new lines join when the engine has read them ({@link #accept}).
     * True when a word was released.
     */
    public static boolean edit(Puzzle p, String text) {
        p.requiredText = text == null ? "" : text;
        Set<String> kept = new HashSet<>(lines(p.requiredText));
        boolean released = false;
        for (Iterator<Word> it = p.required.iterator(); it.hasNext();) if (!kept.contains(it.next().text)) { it.remove(); released = true; }
        return released;
    }

    /** The word read from this line, or null when the engine has not read the line as an answer. */
    public static Word word(Puzzle p, String line) {
        for (Word w : p.required) if (w.text.equals(line)) return w;
        return null;
    }

    /** Sets one word's own limit ("" removes it). */
    public static void limit(Puzzle p, Word word, String limit) {
        for (int i = 0; i < p.required.size(); i++) if (p.required.get(i) == word) p.required.set(i, word.limited(limit));
    }

    /** Removes every direction limit of a word (pins stay), or every pin (directions stay). */
    public static void clearLimits(Puzzle p, boolean pins) {
        for (int i = 0; i < p.required.size(); i++) { Word w = p.required.get(i); if (!w.limit.isEmpty() && (w.pin() > 0) == pins) p.required.set(i, w.limited("")); }
    }

    /** Lines of the list that are not required words: the engine could not read them as answers, or has not read them yet. */
    public static List<String> unread(Puzzle p) {
        List<String> out = new ArrayList<>();
        for (String line : lines(p.requiredText)) if (word(p, line) == null) out.add(line);
        return out;
    }

    /** What identifies the list for a search: its lines and every word's limit. */
    static String signature(Puzzle p) {
        StringBuilder s = new StringBuilder();
        for (String line : lines(p.requiredText)) { Word w = word(p, line); s.append(line).append('\u0001').append(w == null ? "?" : w.limit).append('\n'); }
        return s.toString();
    }

    // ----- Requests

    /**
     * The command for requiredCheck and requiredStart, without op, revision and seed. Every line of
     * the list goes to the engine as typed, with the word's own limit when it has one, so the engine
     * judges exactly what the screen shows and refuses a list with a line it cannot read. options
     * are the puzzle's fill options (FillSettings.engineOptions): vocabulary, exclusions, ratings
     * and requirements. The current grid is sent with its blocks and locked letters only; letters
     * that are merely entered bind nothing. For new layouts, catalog holds the gallery layouts a
     * generated one must differ from and wordRange the word count range; both may be null. The
     * allowances are the engine's own defaults.
     */
    public static JSONObject command(Puzzle p, JSONObject options, Search search, JSONArray catalog, int[] wordRange) throws Exception {
        Options o = p.requiredOptions;
        boolean current = o.current(); int size = current ? p.size : o.size;
        JSONArray words = new JSONArray();
        for (String line : lines(p.requiredText)) { Word w = word(p, line); words.put(w == null ? line : w.request(line, current)); }
        JSONObject command = new JSONObject().put("words", words).put("scope", current ? CURRENT : GENERATE).put("width", size).put("height", size)
            .put("symmetric", search.symmetric).put("spread", search.spread ? PREFER : OFF).put("direction", o.direction)
            .put("avoidIntersections", o.noCrossings).put("preserveOrder", o.keepOrder).put("maxResults", MAX_RESULTS);
        if (current) command.put("cells", new JSONArray(p.hardCells()));
        else {
            if (wordRange != null && wordRange.length == 2) command.put("wordRange", new JSONArray().put(wordRange[0]).put(wordRange[1]));
            JSONArray known = new JSONArray();
            for (int i = 0; catalog != null && i < catalog.length(); i++) {
                JSONObject t = catalog.optJSONObject(i);
                if (t != null && t.optInt("size", t.optInt("width")) == size && t.optJSONArray("rows") != null) known.put(new JSONObject().put("id", t.optString("id")).put("rows", t.getJSONArray("rows")));
            }
            if (known.length() > 0) command.put("knownLayouts", known);
        }
        // The vocabulary and the fill requirements of the puzzle, as every fill search sends them.
        for (Iterator<String> keys = options.keys(); keys.hasNext();) { String key = keys.next(); if (!"solver".equals(key)) command.put(key, options.get(key)); }
        return command;
    }

    /** How many checked fills one search is asked for. */
    public static final int MAX_RESULTS = 3;

    /**
     * Adds the list to a fill request of the 1.1 search (FillRequest): every word of the list, in
     * the engine's own reading, with its limit. The search then returns only fills that hold each
     * one as a whole answer. Nothing is added for an empty list, so such a request is unchanged.
     */
    public static void require(JSONObject command, Puzzle p) throws Exception {
        if (p.required.isEmpty()) return;
        JSONArray list = new JSONArray();
        for (Word w : p.required) list.put(w.request(true));
        command.put("required", list);
    }

    /**
     * The squares Improve must leave alone: hard are the squares every search keeps, and to them
     * are added the squares of each answer that shows a required word now. The engine's Improve
     * search does not read the list itself; holding the answers keeps every required word that is
     * in the grid. A boundary of this one request, never a lock.
     */
    public static String[] held(Puzzle p, String[] hard) {
        if (p.required.isEmpty()) return hard;
        String[] out = hard.clone();
        for (Puzzle.Entry e : p.entries()) if (requiredAt(p, e, p.displayedWord(e)) != null) for (int i : e.cells) out[i] = p.displayedToken(i);
        return out;
    }

    /**
     * Repair may not change an entered required word: its squares are added to the squares the
     * request protects. The engine's Repair search does not read the list itself.
     */
    public static void protect(JSONObject repair, Puzzle p) throws Exception {
        if (p.required.isEmpty()) return;
        Set<Integer> cells = new TreeSet<>();
        JSONArray given = repair.optJSONArray("protectedCells");
        for (int i = 0; given != null && i < given.length(); i++) cells.add(given.getInt(i));
        for (Puzzle.Entry e : p.entries()) { String entered = p.enteredWord(e); if (entered != null && requiredAt(p, e, entered) != null) for (int i : e.cells) cells.add(i); }
        repair.put("protectedCells", new JSONArray(cells));
    }

    /** The required word this answer holds, when the letters are that word and its limit allows the answer; otherwise null. */
    private static Word requiredAt(Puzzle p, Puzzle.Entry e, String letters) {
        for (Word w : p.required) if (w.word().equals(letters) && w.allows(e)) return w;
        return null;
    }

    // ----- The engine's reading of the list

    /** One line of the list as requiredCheck read it. */
    public static final class Line {
        public final int index;
        public final String text;
        /** The answer's letters, or "" when the line could not be read that far. */
        public final String word;
        public final String[] tokens;
        public final int squares, letters;
        /** How many answers of the current grid the word may use, or -1 when the engine did not say. */
        public final int homes;
        public final boolean valid, custom, rebus;
        /** The engine's problem code and sentence for the first problem; empty when valid. */
        public final String code, problem;
        Line(JSONObject e, int at) {
            index = e.optInt("index", at); text = e.isNull("text") ? "" : e.optString("text"); word = e.isNull("word") ? "" : e.optString("word");
            JSONArray list = e.optJSONArray("tokens"); String[] read = list == null ? null : new String[list.length()]; boolean wellFormed = read != null && read.length > 0;
            for (int i = 0; read != null && i < read.length; i++) { read[i] = list.optString(i); if (!read[i].matches("[A-Z]{1,12}")) wellFormed = false; }
            tokens = wellFormed ? read : null;
            squares = e.optInt("length", tokens == null ? 0 : tokens.length); letters = e.optInt("letters", word.length());
            homes = e.has("homes") && !e.isNull("homes") ? e.optInt("homes", -1) : -1;
            JSONArray problems = e.optJSONArray("problems"); JSONObject first = problems == null ? null : problems.optJSONObject(0);
            code = first == null ? "" : first.optString("code"); problem = first == null ? "" : first.optString("message");
            // A line counts as an answer only when the engine says so and gave its squares.
            valid = e.optBoolean("valid") && first == null && tokens != null;
            custom = valid && e.optBoolean("custom"); rebus = e.optBoolean("rebus");
        }
    }

    /** Something the engine reports about a list or a search: a problem with the input, a proof, or an allowance that ran out. */
    public static final class Diagnostic {
        public final String type, message, word, because, layoutId;
        /** The optional limit that caused it, when the engine names one. */
        public final Relax relax;
        Diagnostic(JSONObject d) {
            type = d.optString("type"); message = d.optString("message"); word = d.isNull("word") ? "" : d.optString("word"); because = d.optString("because");
            layoutId = d.optString("layoutId"); relax = Relax.of(d.optJSONObject("relax"), true);
        }
    }

    /** An optional limit the engine names as standing in the way. Lifting it is the constructor's choice; required inclusion is never one. */
    public static final class Relax {
        public final String constraint, to;
        /** True when the engine established that this limit, and nothing else, rules every placement out. */
        public final boolean determined;
        Relax(String constraint, String to, boolean determined) { this.constraint = constraint; this.to = to; this.determined = determined; }
        static Relax of(JSONObject r, boolean determined) {
            return r == null || r.optString("constraint").isEmpty() ? null : new Relax(r.optString("constraint"), r.optString("to"), determined);
        }
        /** The action that lifts the limit, or null for a limit this screen does not set. */
        public String label() {
            switch (constraint) {
                case "symmetric": return OFF.equals(to) ? "No symmetry" : "Prefer symmetry";
                case "avoidIntersections": return "Allow crossings";
                case "preserveOrder": return "Any order";
                case "direction": return "Either direction";
                case "wordDirection": return "Free word directions";
                case "pins": return "Remove pins";
                default: return null;
            }
        }
        String key() { return constraint + ">" + to; }
        /**
         * Lifts the limit on the constructor's request: changes the option or the words' limits and
         * returns the search to run again.
         */
        public Search lift(Puzzle p, Search search) {
            Options o = p.requiredOptions;
            switch (constraint) {
                case "symmetric": o.exact = false; return new Search(OFF.equals(to) ? OFF : PREFER, search.spread);
                case "avoidIntersections": o.noCrossings = false; return search;
                case "preserveOrder": o.keepOrder = false; return search;
                case "direction": o.direction = EITHER; return search;
                case "wordDirection": clearLimits(p, false); return search;
                case "pins": clearLimits(p, true); return search;
                default: return search;
            }
        }
    }

    /** The engine's reading of the whole list against the grid in scope, without a search. */
    public static final class Check {
        /** False when the engine refused the question; error then says why. */
        public final boolean ok;
        public final String state, error;
        /** The engine's bound on a list, or 0 when it gave none. */
        public final int maxWords;
        public final List<Line> lines;
        public final List<Diagnostic> diagnostics;
        Check(JSONObject a) {
            ok = a != null && a.optBoolean("ok"); state = a == null ? "error" : a.optString("state", "error");
            error = a == null ? "The list could not be checked." : a.optString("error", a.optString("message", ""));
            maxWords = a == null ? 0 : a.optInt("maxWords", 0);
            List<Line> read = new ArrayList<>(); JSONArray entries = a == null ? null : a.optJSONArray("entries");
            for (int i = 0; entries != null && i < entries.length(); i++) { JSONObject e = entries.optJSONObject(i); if (e != null) read.add(new Line(e, i)); }
            lines = Collections.unmodifiableList(read); diagnostics = diagnostics(a);
        }
        /** Nothing rules the list out before a search. */
        public boolean ready() { return ok && "ready".equals(state); }
        /** A proof already exists that no fill can hold the list, for every grid in scope. */
        public boolean impossible() { return ok && "impossible".equals(state); }
        public int words() { int n = 0; for (Line line : lines) if (line.valid) n++; return n; }
        public int custom() { int n = 0; for (Line line : lines) if (line.custom) n++; return n; }
        public int toFix() { return lines.size() - words(); }
        /** "4 of 40 · 1 custom · 2 to fix". The bound is the engine's and is always shown. */
        public String countLine() {
            if (!ok) return error;
            StringBuilder s = new StringBuilder().append(lines.size());
            if (maxWords > 0) s.append(" of ").append(maxWords);
            if (custom() > 0) s.append(" · ").append(custom()).append(" custom");
            if (toFix() > 0) s.append(" · ").append(toFix()).append(" to fix");
            return s.toString();
        }
        /**
         * What stands in the way before any search, in the engine's words: a line it cannot read
         * (with its line number), a list over the bound, a word with no answer to go in. Empty when ready.
         */
        public List<String> problems() {
            List<String> out = new ArrayList<>();
            // The engine names the entry itself where the text cannot be quoted as an answer ("Entry 7 (...)").
            for (Line line : lines) if (!line.valid) out.add(line.problem.startsWith("Entry ") ? line.problem : (line.index + 1) + " · " + line.problem);
            for (Diagnostic d : diagnostics) if (!"required_invalid".equals(d.type) && !d.message.isEmpty()) out.add(d.message);
            return out;
        }
        /** Optional limits the engine names as the cause of a proof, each once. Required inclusion is never among them. */
        public List<Relax> relaxations() {
            List<Relax> out = new ArrayList<>(); Set<String> seen = new HashSet<>();
            for (Diagnostic d : diagnostics) if (d.relax != null && d.relax.label() != null && seen.add(d.relax.key())) out.add(d.relax);
            return out;
        }
        /** The custom answers, for the line that shows them as such. */
        public List<String> customWords() { List<String> out = new ArrayList<>(); for (Line line : lines) if (line.custom) out.add(line.word); return out; }
    }

    public static Check check(JSONObject answer) { return new Check(answer); }

    static List<Diagnostic> diagnostics(JSONObject a) {
        List<Diagnostic> out = new ArrayList<>(); JSONArray list = a == null ? null : a.optJSONArray("diagnostics");
        for (int i = 0; list != null && i < list.length(); i++) { JSONObject d = list.optJSONObject(i); if (d != null) out.add(new Diagnostic(d)); }
        return Collections.unmodifiableList(out);
    }

    /**
     * Takes the engine's reading of the list into the puzzle: the lines it read as valid answers
     * become the required words, each keeping the limit it had. text is the list the question was
     * asked for; an answer for an older text is ignored. True when the required words changed.
     */
    public static boolean accept(Puzzle p, String text, Check check) {
        if (check == null || !check.ok || text == null || !text.equals(p.requiredText)) return false;
        Map<String, String> limits = new HashMap<>();
        for (Word w : p.required) limits.put(w.word(), w.limit);
        List<Word> next = new ArrayList<>();
        for (Line line : check.lines) if (line.valid) { String kept = limits.get(line.word); next.add(new Word(line.text, line.tokens, line.custom, kept == null ? "" : kept)); }
        boolean same = next.size() == p.required.size();
        for (int i = 0; same && i < next.size(); i++) {
            Word a = next.get(i), b = p.required.get(i);
            same = a.text.equals(b.text) && Arrays.equals(a.tokens, b.tokens) && a.custom == b.custom && a.limit.equals(b.limit);
        }
        if (same) return false;
        p.required.clear(); p.required.addAll(next);
        return true;
    }

    // ----- The planner's answers

    /** What a search was started for. Its results are for exactly this list, and on the current grid for exactly these letters and locks. */
    public static final class Basis {
        final String scope, list;
        final String[] cells, hard;
        public Basis(Puzzle p) { scope = p.requiredOptions.current() ? CURRENT : GENERATE; list = signature(p); cells = p.cells(); hard = p.hardCells(); }
        public boolean current() { return CURRENT.equals(scope); }
        public boolean matches(Puzzle p) {
            return list.equals(signature(p)) && (!current() || Arrays.equals(cells, p.cells()) && Arrays.equals(hard, p.hardCells()));
        }
    }

    /** Where one required word stands in a result. */
    public static final class Placement {
        public final int index, number, pairedWith;
        public final String word;
        public final boolean across, custom, paired, selfSymmetric;
        public final int[] cells;
        public final String[] tokens;
        Placement(JSONObject o) {
            index = o.optInt("index"); number = o.optInt("number"); word = o.optString("word"); across = o.optInt("direction") == 0;
            custom = o.optBoolean("custom"); paired = o.optBoolean("paired"); selfSymmetric = o.optBoolean("selfSymmetric");
            pairedWith = o.isNull("pairedWith") ? -1 : o.optInt("pairedWith", -1);
            JSONArray at = o.optJSONArray("cells"), held = o.optJSONArray("cellTokens");
            cells = new int[at == null ? 0 : at.length()]; for (int i = 0; i < cells.length; i++) cells[i] = at.optInt(i, -1);
            tokens = new String[held == null ? 0 : held.length()]; for (int i = 0; i < tokens.length; i++) tokens[i] = held.optString(i);
        }
        /** "39A JUKEBOX". */
        public String label() { return number + (across ? "A " : "D ") + word; }
        /** "JUKEBOX at 39 Across", for screen readers. */
        public String spoken() { return word + " at " + number + (across ? " Across" : " Down"); }
    }

    /** One checked fill that holds every required word. Nothing in the puzzle changes until it is applied. */
    public static final class Result {
        public final String id, layoutId, name, valueKind;
        public final int width, height, pairedWords, words, intersections, weakAnswers;
        public final boolean generated, qualifies;
        public final String[] cells, solution;
        /** The engine's requirement report for this fill, or null. */
        public final FillReport report;
        public final List<Placement> placements;
        public final double spread, quality;
        final Basis basis;

        Result(JSONObject r, Basis basis) throws Exception {
            this.basis = basis;
            id = r.optString("id"); layoutId = r.optString("layoutId"); name = r.optString("name"); width = r.getInt("width"); height = r.getInt("height");
            generated = r.optBoolean("generated"); qualifies = r.optBoolean("qualifies");
            JSONObject checked = r.optJSONObject("validation");
            if (!r.optBoolean("verified") || checked == null || !checked.optBoolean("valid")) throw new IllegalArgumentException("Not a checked fill.");
            cells = strings(r.getJSONArray("cells")); solution = strings(r.getJSONArray("solution"));
            if (cells.length != width * height || solution.length != cells.length) throw new IllegalArgumentException("Incomplete fill data.");
            report = FillReport.of(r.optJSONObject("policy"));
            List<Placement> list = new ArrayList<>(); JSONArray placed = r.optJSONArray("placements");
            for (int i = 0; placed != null && i < placed.length(); i++) list.add(new Placement(placed.getJSONObject(i)));
            placements = Collections.unmodifiableList(list);
            JSONObject pairing = r.optJSONObject("pairing"), measure = r.optJSONObject("spread"), value = r.optJSONObject("quality");
            pairedWords = pairing == null ? 0 : pairing.optInt("pairedWords"); words = pairing == null ? list.size() : pairing.optInt("words", list.size());
            spread = measure == null ? 0 : measure.optDouble("score", 0); intersections = r.optInt("intersections");
            quality = value == null ? 0 : value.optDouble("averageValue", 0); valueKind = value == null ? "" : value.optString("valueKind");
            weakAnswers = value == null ? 0 : value.optInt("weakAnswers");
        }

        private static String[] strings(JSONArray list) { String[] out = new String[list.length()]; for (int i = 0; i < out.length; i++) out[i] = list.optString(i, ""); return out; }

        /** True for a fill of the grid on screen; false for a fill of another layout, which opens as a new puzzle. */
        public boolean current() { return basis.current(); }
        /** True when the list changed after the search began, or, for the current grid, its letters, locks or blocks. */
        public boolean stale(Puzzle p) { return !basis.matches(p); }
        public Placement placement(String word) { for (Placement at : placements) if (at.word.equals(word)) return at; return null; }
        /** Every square of a required answer. */
        public Set<Integer> requiredCells() { Set<Integer> out = new TreeSet<>(); for (Placement at : placements) for (int i : at.cells) out.add(i); return out; }
        /** The words without a partner under the grid's symmetry. */
        public List<String> unpaired() { List<String> out = new ArrayList<>(); for (Placement at : placements) if (!at.paired) out.add(at.word); return out; }

        /**
         * The fill in one line: requirements, quality, pairing and spread. A fill that misses a
         * requirement starts with "!" and says what it lacks: "! Pangram 24/26 (Q Z) · Repeats 1".
         */
        public String summary() {
            StringBuilder s = new StringBuilder(qualifies ? "✓" : "!");
            if (report != null && report.pangramChecked()) { s.append(" Pangram ").append(report.pangramCount()); if (!report.missingFew().isEmpty()) s.append(" (").append(report.missingFew()).append(")"); }
            if (report != null && report.repeatsChecked()) s.append(report.pangramChecked() ? " · " : " ").append("Repeats ").append(report.strict.size());
            s.append(s.length() > 1 ? " · " : " ").append("quality".equals(valueKind) ? "Quality " : "Score ").append(Math.round(quality));
            if (words > 1) s.append(" · Paired ").append(pairedWords).append("/").append(words);
            s.append(" · Spread ").append(Math.round(spread * 100)).append("%");
            return s.toString();
        }
        /** Where each word went: "39A JUKEBOX · 16A QUIZSHOW". */
        public String places() { return places(Integer.MAX_VALUE); }
        /** The same for a card: the first max words, then how many more there are ("· +32"). */
        public String places(int max) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < placements.size() && i < max; i++) s.append(s.length() > 0 ? " · " : "").append(placements.get(i).label());
            if (placements.size() > max) s.append(" · +").append(placements.size() - max);
            return s.toString();
        }
        /** For screen readers: the summary in words, then every placement. */
        public String spoken() {
            StringBuilder s = new StringBuilder(qualifies ? "Meets the fill requirements." : "Misses a fill requirement.");
            for (Placement at : placements) s.append(' ').append(at.spoken()).append(at.paired ? ", paired." : ", unpaired.");
            return s.toString();
        }
    }

    /** One planner answer: the state of the search, the checked fills so far, and why it ended. */
    public static final class Snapshot {
        public final String state, reason, error;
        public final boolean searching;
        public final long elapsedMs, budgetMs;
        public final int attempts, qualifying;
        public final List<Result> results;
        public final List<Diagnostic> diagnostics;
        /** Optional limits the engine names as standing in the way, each once. */
        public final List<Relax> relaxations;

        private final JSONObject source; private final Basis basis;

        Snapshot(JSONObject a, Basis basis) {
            source = a; this.basis = basis;
            state = a.optString("state", "error"); reason = a.isNull("reason") ? "" : a.optString("reason");
            error = a.optBoolean("ok", !"error".equals(state)) && !"error".equals(state) ? "" : a.optString("error", a.optString("message", "The search failed."));
            searching = a.optBoolean("searching"); elapsedMs = a.optLong("elapsedMs"); budgetMs = a.optLong("budgetMs");
            JSONObject tried = a.optJSONObject("tried"); attempts = tried == null ? 0 : tried.optInt("attempts");
            List<Result> found = new ArrayList<>(); JSONArray list = a.optJSONArray("results"); int meets = 0;
            for (int i = 0; list != null && i < list.length(); i++) {
                // Only a fill that passed the engine's check and reads completely is shown.
                try { Result r = new Result(list.getJSONObject(i), basis); found.add(r); if (r.qualifies) meets++; } catch (Exception skipped) { }
            }
            results = Collections.unmodifiableList(found); qualifying = meets;
            diagnostics = RequiredWords.diagnostics(a);
            List<Relax> lifts = new ArrayList<>(); Set<String> seen = new HashSet<>();
            JSONArray open = a.optJSONArray("relaxations");
            for (int i = 0; open != null && i < open.length(); i++) {
                JSONObject r = open.optJSONObject(i); Relax relax = r == null ? null : Relax.of(r, r.optBoolean("determined"));
                if (relax != null && relax.label() != null && seen.add(relax.key())) lifts.add(relax);
            }
            for (Diagnostic d : diagnostics) if (d.relax != null && d.relax.label() != null && seen.add(d.relax.key())) lifts.add(d.relax);
            relaxations = Collections.unmodifiableList(lifts);
        }

        /** A proof: no fill holds every required word under these limits, for every grid in scope. */
        public boolean proven() { return "impossible".equals(state); }
        /** The allowance ran out with no fill and no proof. Nothing is claimed. */
        public boolean ranOut() { return "budget_exhausted".equals(state); }
        /** The list or the grid was refused before any search. */
        public boolean refused() { return "invalid_input".equals(state) || "invalid_grid".equals(state) || !error.isEmpty(); }
        public boolean cancelled() { return "cancelled".equals(state); }
        /**
         * The constructor stopped the search (Cancel, or the app went to the background): the same
         * answer as a search that is over, with the fills found so far. A search that had ended is
         * returned as it is.
         */
        public Snapshot stopped() {
            if (!searching) return this;
            try { return new Snapshot(new JSONObject(source.toString()).put("state", "cancelled").put("searching", false), basis); }
            catch (Exception impossible) { return this; }
        }
        /** True when these fills were searched for the list and, on the current grid, the letters and locks as they are now. */
        public boolean current(Puzzle p) { return basis.matches(p); }

        /** The state in a few words: "Searching 0:07 · 2 fills", "3 fills · 0:12", "× Proved impossible", "? No fill in 0:45 · not a proof". */
        public String headline() {
            String fills = results.size() + (results.size() == 1 ? " fill" : " fills");
            int provisional = results.size() - qualifying;
            if (searching) return "Searching " + FillFlow.clock(elapsedMs) + " · " + fills;
            if (!error.isEmpty()) return error;
            if (proven()) return "× Proved impossible";
            if (ranOut()) return "? No fill in " + FillFlow.clock(elapsedMs) + " · not a proof";
            if (refused()) return "! Cannot search";
            if (cancelled()) return "Stopped · " + fills;
            return fills + " · " + FillFlow.clock(elapsedMs) + (provisional > 0 ? " · " + provisional + " provisional" : "");
        }
        /** The engine's own sentences for a search that ended without a fill: the proofs, or the statement that the allowance ran out. */
        public List<String> reasons() {
            List<String> out = new ArrayList<>(); Set<String> seen = new HashSet<>();
            if (results.isEmpty() || refused()) for (Diagnostic d : diagnostics) if (!d.message.isEmpty() && seen.add(d.message)) out.add(d.message);
            return out;
        }
    }

    public static Snapshot snapshot(JSONObject answer, Basis basis) { return new Snapshot(answer, basis); }

    // ----- Applying a result

    /**
     * Applies a checked fill of the current grid, after checking it again apart from the engine:
     * blocks and locked letters unchanged, and every word of the list a whole answer where the
     * result says, within the word's own limit. The required answers become entered letters, as if
     * typed: they are not locked and not theme answers, and they are no record of automatic fill.
     * With lock each one is then locked. Every other unlocked letter is replaced by the fill, as
     * with any explicit search. Nothing changes when the fill is refused. The caller takes the Undo
     * step first. Returns how many entered letters were replaced.
     */
    public static int apply(Puzzle p, Result r, boolean lock) {
        if (!r.current()) throw new IllegalArgumentException("This fill is for another layout.");
        if (r.stale(p)) throw new IllegalStateException("The grid or the list changed after this fill was found.");
        write(p.copy(), r, lock);   // refused here, the puzzle is untouched
        return write(p, r, lock);
    }

    /**
     * A checked fill of another layout as a new puzzle: the layout's blocks, the fill, the required
     * answers entered, and from the puzzle it was searched for the list, the vocabulary, the fill
     * requirements and the authoring details. That puzzle itself is not changed.
     */
    public static Puzzle open(Puzzle from, Result r, boolean lock) {
        if (r.current()) throw new IllegalArgumentException("This fill is for the current grid.");
        if (r.stale(from)) throw new IllegalStateException("The list changed after this fill was found.");
        if (r.width != r.height || r.width != 15 && r.width != 21) throw new IllegalArgumentException("Unsupported grid size.");
        Puzzle next = new Puzzle(r.width);
        for (int i = 0; i < r.cells.length; i++) next.blocks[i] = ".".equals(r.cells[i]);
        String problem = next.structuralIssue();
        if (problem != null) throw new IllegalArgumentException(problem);
        next.title = from.title; next.author = from.author; next.email = from.email; next.phone = from.phone; next.address = from.address; next.copyright = from.copyright;
        next.notes = from.notes; next.themeDescription = from.themeDescription; next.publicationProfile = from.publicationProfile; next.aiAssisted = from.aiAssisted;
        next.targetDay = from.targetDay; next.difficulty = from.difficulty; next.fileSurname = from.fileSurname; next.themeless = from.themeless;
        next.revealerPosition = from.revealerPosition; next.themesAcrossOnly = from.themesAcrossOnly; next.themeSymmetry = from.themeSymmetry;
        for (Puzzle.ThemeWord word : from.themeWords) next.themeWords.add(new Puzzle.ThemeWord(word.answer, word.revealer));
        // The fill was found under these choices, so they travel with it.
        next.inheritVocabulary(from); next.fillMode = from.fillMode; next.pangramMode = from.pangramMode; next.duplicationMode = from.duplicationMode; next.intensityMode = from.intensityMode;
        next.rejected.addAll(from.rejected); next.declined.addAll(from.declined); next.allowedRepeats.addAll(from.allowedRepeats); next.vocabularyOptOut = from.vocabularyOptOut;
        copy(from, next); next.requiredOptions.scope = CURRENT;
        // Pins name answers of the grid they were set on.
        clearLimits(next, true);
        write(next, r, lock);
        next.selectFirstOpen();
        return next;
    }

    private static int write(Puzzle p, Result r, boolean lock) {
        int n = p.size * p.size;
        if (r.width != p.size || r.height != p.size || r.solution.length != n || r.cells.length != n) throw new IllegalArgumentException("This fill is for another grid size.");
        String[] hard = p.hardCells();
        for (int i = 0; i < n; i++) {
            boolean block = ".".equals(r.cells[i]);
            if (p.blocks[i] != block || block != (".".equals(r.solution[i]) || "#".equals(r.solution[i]))) throw new IllegalStateException("The grid changed. Search again.");
            if (block) continue;
            if (!r.solution[i].matches("[A-Z]{1,12}")) throw new IllegalArgumentException("The fill has an empty square.");
            if (!" ".equals(hard[i]) && !hard[i].equals(r.solution[i])) throw new IllegalStateException("The locked letters changed. Search again.");
        }
        List<Puzzle.Entry> placed = new ArrayList<>(); List<Word> words = new ArrayList<>(p.required);
        if (words.isEmpty()) throw new IllegalStateException("The list is empty.");
        for (Word w : words) {
            Placement at = r.placement(w.word());
            if (at == null) throw new IllegalArgumentException(w.word() + " is missing from this fill.");
            Puzzle.Entry e = at.cells.length == 0 || at.cells[0] < 0 || at.cells[0] >= n || p.blocks[at.cells[0]] ? null : p.entryAt(at.cells[0], at.across);
            if (e == null || !Arrays.equals(e.cells, at.cells) || at.tokens.length != at.cells.length) throw new IllegalArgumentException(w.word() + " is not a whole answer in this fill.");
            StringBuilder letters = new StringBuilder();
            for (int k = 0; k < at.cells.length; k++) { if (!at.tokens[k].equals(r.solution[at.cells[k]])) throw new IllegalArgumentException(w.word() + " is not a whole answer in this fill."); letters.append(at.tokens[k]); }
            if (!letters.toString().equals(w.word())) throw new IllegalArgumentException(w.word() + " is not a whole answer in this fill.");
            if (!w.allows(e)) throw new IllegalArgumentException(w.word() + " is outside its limit in this fill.");
            placed.add(e);
        }
        // A rebus square of a required word becomes an entered rebus square. No fill search can write
        // one, so from here on it is part of the grid, as an entered rebus always is.
        for (Puzzle.Entry e : placed) for (int i : e.cells) if (r.solution[i].length() > 1 && !r.solution[i].equals(p.fixedToken(i))) p.setManualToken(i, r.solution[i]);
        if (!p.acceptsFill(r.solution)) throw new IllegalArgumentException("The fill does not match the grid and its locked letters.");
        int replaced = p.applyFill(r.solution);
        for (int k = 0; k < placed.size(); k++) {
            Puzzle.Entry e = placed.get(k);
            for (int i : e.cells) if (p.manual[i] == ' ') p.setManualToken(i, r.solution[i]);
            p.declined.remove(words.get(k).word());
            if (lock && !p.locked(e)) p.lock(e);
        }
        return replaced;
    }

    // ----- Where the words stand now (Puzzle Quality)

    /** How one required word stands in the grid as shown. */
    public static final class Status {
        public final Word word;
        /** The answer that shows the word within its limit, or null. */
        public final Puzzle.Entry at;
        /** An answer that shows the word outside its limit, or null. */
        public final Puzzle.Entry elsewhere;
        Status(Word word, Puzzle.Entry at, Puzzle.Entry elsewhere) { this.word = word; this.at = at; this.elsewhere = elsewhere; }
        public boolean present() { return at != null; }
    }

    public static List<Status> status(Puzzle p) {
        List<Status> out = new ArrayList<>(); List<Puzzle.Entry> entries = p.required.isEmpty() ? Collections.<Puzzle.Entry>emptyList() : p.entries();
        Map<String, List<Puzzle.Entry>> shown = new HashMap<>();
        for (Puzzle.Entry e : entries) { String word = p.displayedWord(e); if (!shown.containsKey(word)) shown.put(word, new ArrayList<Puzzle.Entry>()); shown.get(word).add(e); }
        for (Word w : p.required) {
            Puzzle.Entry at = null, elsewhere = null; List<Puzzle.Entry> found = shown.get(w.word());
            if (found != null) for (Puzzle.Entry e : found) { if (!w.allows(e)) { if (elsewhere == null) elsewhere = e; } else if (at == null) at = e; }
            out.add(new Status(w, at, elsewhere));
        }
        return out;
    }

    /** Required words that the grid as shown does not hold within their limits. */
    public static List<String> missing(Puzzle p) {
        List<String> out = new ArrayList<>();
        for (Status s : status(p)) if (!s.present()) out.add(s.word.word());
        return out;
    }

    /**
     * Rows for Puzzle Quality (QualityScreen.Host.themeRows): each required word with its place, or
     * as missing, and the lines of the list that are not answers. open goes to the Required Words
     * screen.
     */
    public static List<QualityOverview.Item> qualityRows(Puzzle p, Runnable open) {
        List<QualityOverview.Item> out = new ArrayList<>(); boolean complete = p.complete();
        for (Status s : status(p)) {
            String word = s.word.word(), kind = "Required word" + (s.word.custom ? " · custom" : "") + (s.word.limit.isEmpty() ? "" : " · limit " + s.word.limitLabel());
            if (s.at != null) out.add(new QualityOverview.Item(CheckState.PASSED, QualityOverview.Basis.RULE, word + " · " + s.at.label(), kind + (p.locked(s.at) ? " · locked" : "")).ref(s.at.number, s.at.across, word));
            else if (s.elsewhere != null) out.add(new QualityOverview.Item(CheckState.PROBLEM, QualityOverview.Basis.RULE, word + " is outside its limit", kind).ref(s.elsewhere.number, s.elsewhere.across, word).action("Required words", open));
            else out.add(new QualityOverview.Item(complete ? CheckState.PROBLEM : CheckState.INCOMPLETE, QualityOverview.Basis.RULE, word + " is not in the grid", kind).action("Required words", open));
        }
        List<String> unread = unread(p);
        if (!unread.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < unread.size() && i < 3; i++) names.append(i > 0 ? ", " : "").append(unread.get(i));
            if (unread.size() > 3) names.append(" +").append(unread.size() - 3);
            out.add(new QualityOverview.Item(CheckState.INCOMPLETE, QualityOverview.Basis.FACT, unread.size() == 1 ? "1 list line is not an answer" : unread.size() + " list lines are not answers", names.toString()).action("Required words", open));
        }
        return out;
    }

    /** A few words for the Quality row's summary: "4 of 5 required words in the grid"; null without a list. */
    public static String qualityNote(Puzzle p) {
        if (p.required.isEmpty() && unread(p).isEmpty()) return null;
        int total = p.required.size(), present = total - missing(p).size(), unread = unread(p).size();
        String words = total == 0 ? "" : present == total ? (total == 1 ? "1 required word in the grid" : "All " + total + " required words in the grid") : present + " of " + total + " required words in the grid";
        return words + (unread > 0 ? (words.isEmpty() ? "" : " · ") + unread + (unread == 1 ? " list line to fix" : " list lines to fix") : "");
    }

    // ----- Saving

    /** Copies the list, the words and the options from one puzzle to another. */
    public static void copy(Puzzle from, Puzzle to) {
        if (from == to) return;
        to.requiredText = from.requiredText; to.required.clear(); to.required.addAll(from.required); to.requiredOptions.set(from.requiredOptions);
    }

    /** Writes the list into a project. Nothing is written for a puzzle without one, so such a project reads exactly as before. */
    public static void encode(Puzzle p, JSONObject data) throws Exception {
        if (!p.requiredText.isEmpty()) data.put("requiredText", p.requiredText);
        if (!p.required.isEmpty()) {
            JSONArray list = new JSONArray();
            for (Word w : p.required) {
                JSONObject o = new JSONObject().put("text", w.text).put("tokens", new JSONArray(w.tokens));
                if (w.custom) o.put("custom", true);
                if (!w.limit.isEmpty()) o.put("limit", w.limit);
                list.put(o);
            }
            data.put("requiredWords", list);
        }
        if (!p.requiredOptions.standard()) data.put("requiredOptions", p.requiredOptions.encode());
    }

    /**
     * Reads the list from a project. A word is kept only when its line is still in the text and its
     * squares are well formed; the same answer is kept once. A project from 1.0 has none of these
     * fields and reads as an empty list.
     */
    public static void decode(JSONObject data, Puzzle p) {
        String text = data.optString("requiredText", "");
        p.requiredText = text.length() > TEXT_LIMIT ? text.substring(0, TEXT_LIMIT) : text;
        p.required.clear(); p.requiredOptions.set(new Options()); p.requiredOptions.decode(data.optJSONObject("requiredOptions"));
        Set<String> lines = new HashSet<>(lines(p.requiredText)), seen = new HashSet<>();
        JSONArray list = data.optJSONArray("requiredWords");
        for (int i = 0; list != null && i < list.length() && p.required.size() < WORD_LIMIT; i++) {
            JSONObject o = list.optJSONObject(i); JSONArray held = o == null ? null : o.optJSONArray("tokens");
            if (held == null || held.length() < 3 || held.length() > 21 || !lines.contains(o.optString("text"))) continue;
            String[] tokens = new String[held.length()]; boolean valid = true;
            for (int k = 0; k < tokens.length; k++) { tokens[k] = held.optString(k, ""); if (!tokens[k].matches("[A-Z]{1,12}")) valid = false; }
            if (!valid) continue;
            Word w = new Word(o.optString("text"), tokens, o.optBoolean("custom"), o.optString("limit", ""));
            if (seen.add(w.word())) p.required.add(w);
        }
    }

    /** Bounds on what is read from a file. The engine's own bound on a list is shown on the screen. */
    static final int TEXT_LIMIT = 20000, WORD_LIMIT = 400;
}
