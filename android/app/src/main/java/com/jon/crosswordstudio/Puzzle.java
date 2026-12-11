package com.jon.crosswordstudio;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative construction state. Three kinds of letters (CrossStudio 1.1): suggested letters are
 * the engine's current fill and are always separate; entered letters (typed, chosen or kept) live in
 * {@link #manual} and {@link #rebus}; locked letters are entered letters under an answer lock. Only
 * locks are durable hard constraints: an explicit search may replace every other letter.
 */
public final class Puzzle {
    public final int size;
    public final boolean[] blocks;
    public final char[] manual;
    public final String[] rebus;
    public final boolean[] circles;
    public char[] suggestion;
    // Gray letters retained after erasing part of a fill. A draft is never a checked solution.
    char[] draftSuggestions;
    void beginDraft() {
        if (draftSuggestions == null) {
            draftSuggestions = new char[manual.length];
            Arrays.fill(draftSuggestions, ' ');
            if (suggestion != null) for (int i = 0; i < manual.length; i++)
                if (!blocks[i] && manual[i] == ' ') draftSuggestions[i] = suggestion[i];
        }
        suggestion = null;
    }
    public void eraseToken(int cell) {
        if (blocks[cell] || " ".equals(displayedToken(cell))) return;
        if (!locksAgainst(cell, " ").isEmpty()) throw new IllegalStateException("Unlock the answer before changing this square.");
        beginDraft();
        setManualToken(cell, " ");
    }

    public String[] warmSolution;
    public String id = UUID.randomUUID().toString();
    public String title = "Untitled";
    public String author = "", email = "", phone = "", address = "", copyright = "", notes = "", themeDescription = "";
    public String targetDay = "Unspecified", difficulty = "Unspecified", fileSurname = "";
    public String publicationProfile = "nyt";
    public final Map<String, Clue> clues = new LinkedHashMap<>();
    public final List<ThemeWord> themeWords = new ArrayList<>();
    public String revealerPosition = "either";
    public boolean themesAcrossOnly = true;
    public boolean themeSymmetry = true;
    public boolean aiAssisted;
    public boolean themeless;
    public int selected;
    public boolean across = true;
    public boolean symmetry = true;
    public int minScore = 50;
    public boolean familiarOnly = true;
    /** Vocabulary profiles. Familiar, Clean and Broader are the 1.0 pairs of minScore and familiarOnly. */
    public static final String FAMILIAR = "familiar", CURATED = "curated", CLEAN = "clean", BROADER = "broader";
    /** The profile of a fresh install's first puzzle. Every other new puzzle inherits the current puzzle's profile. */
    public static final String DEFAULT_PROFILE = CURATED;
    /** True when this puzzle uses the Curated vocabulary; minScore and familiarOnly then keep the Familiar values. */
    public boolean curated;
    public String importedIpuz;
    public long modified = System.currentTimeMillis();
    /** Words rejected for this puzzle only. They never become global ratings on their own. */
    public final Set<String> rejected = new LinkedHashSet<>();
    /** Advanced fill override: "default" follows the app setting, or "standard" / "advanced". */
    public String fillMode = "default";
    public String buttonLayout = "";
    /** A pre-0.4.0 project's copy of the old global ban list; read once on import, never saved. */
    public final Set<String> legacyBans = new LinkedHashSet<>();
    /** Explicit lock choices keyed by Entry.key(): true locks the answer; false is an explicit unlock,
     * which overrides the default lock of a placed theme answer and is never silently undone. */
    public final Map<String, Boolean> entryLocks = new java.util.TreeMap<>();
    /** The exact tokens each lock captured (rebus included), keyed by Entry.key(), one per square of the
     * answer. An answer is locked exactly when it has an entry here. A null element marks a square that
     * a lock migrated from a partly typed 1.0 answer does not cover. */
    public final Map<String, String[]> lockTokens = new java.util.TreeMap<>();
    /** Deliberate theme placements, kept apart from lock state: Entry.key() to the normalized theme answer
     * or revealer placed there by a theme plan, a generated layout or the 1.0 migration. A placed theme
     * answer is locked by default; a word that is only in the planning list has no entry here. */
    public final Map<String, String> themePlacements = new java.util.TreeMap<>();
    /** Transient, never saved: words removed with Delete word, declined for this puzzle until it is closed.
     * Copied with Undo snapshots and sent to the engine with the other exclusions. */
    public final Set<String> declined = new java.util.TreeSet<>();
    /** 1.0 per-puzzle overrides: "default" follows the setting for all puzzles. */
    public String pangramMode = "default", duplicationMode = "default", intensityMode = "default";
    /** Repetition families the constructor deliberately allows in this puzzle (for example a theme's shared word). */
    public final Set<String> allowedRepeats = new java.util.TreeSet<>();
    /** Personal requirements knowingly waived for this puzzle's kept fill ("pangram", "duplication"). */
    public final Set<String> waivers = new java.util.TreeSet<>();
    /** Answers the constructor kept from automatic fill (Keep word / Keep entire fill); provenance for vocabulary tracking. */
    public final Set<String> acceptedWords = new java.util.TreeSet<>();
    /** True when this puzzle is left out of vocabulary tracking (neither counted nor penalized). */
    public boolean vocabularyOptOut;
    /** Quality advisories the constructor dismissed for this puzzle (stable advisory keys). */
    public final Set<String> dismissed = new java.util.TreeSet<>();
    /** Transient, never saved: answers vocabulary tracking marks as overused in other saved puzzles. */
    public final Set<String> overused = new java.util.TreeSet<>();
    /** Required words (1.1): the list as typed, the lines the engine read as answers, and the screen's choices. See RequiredWords. */
    public String requiredText = "";
    public final List<RequiredWords.Word> required = new ArrayList<>();
    public final RequiredWords.Options requiredOptions = new RequiredWords.Options();

    public static boolean supportsSize(int size) { return size == 5 || size == 9 || size == 11 || standardSize(size); }
    public static boolean standardSize(int size) { return size == 15 || size == 21; }

    public Puzzle(int size) {
        if (!supportsSize(size)) throw new IllegalArgumentException("Choose a 5, 9, 11, 15 or 21 square grid.");
        this.size = size;
        if (!standardSize(size)) publicationProfile = "general";
        if (size == 5) pangramMode = FillSettings.PREFER;
        blocks = new boolean[size * size];
        manual = new char[size * size];
        rebus = new String[size * size];
        circles = new boolean[size * size];
        Arrays.fill(manual, ' ');
    }

    public Puzzle copy() {
        Puzzle p = new Puzzle(size);
        System.arraycopy(blocks, 0, p.blocks, 0, blocks.length);
        System.arraycopy(manual, 0, p.manual, 0, manual.length);
        System.arraycopy(rebus, 0, p.rebus, 0, rebus.length);
        System.arraycopy(circles, 0, p.circles, 0, circles.length);
        p.draftSuggestions = draftSuggestions == null ? null : draftSuggestions.clone();
        p.suggestion = suggestion == null ? null : suggestion.clone();
        p.warmSolution = warmSolution == null ? null : warmSolution.clone();
        p.id = id; p.title = title; p.selected = selected; p.across = across;
        p.symmetry = symmetry; p.minScore = minScore; p.modified = modified;
        p.familiarOnly = familiarOnly; p.importedIpuz = importedIpuz;
        p.buttonLayout = buttonLayout; p.rejected.addAll(rejected); p.fillMode = fillMode; p.entryLocks.putAll(entryLocks);
        for (Map.Entry<String,String[]> lock : lockTokens.entrySet()) p.lockTokens.put(lock.getKey(), lock.getValue().clone());
        p.themePlacements.putAll(themePlacements); p.declined.addAll(declined); p.curated = curated;
        p.pangramMode = pangramMode; p.duplicationMode = duplicationMode; p.intensityMode = intensityMode;
        p.allowedRepeats.addAll(allowedRepeats); p.waivers.addAll(waivers); p.acceptedWords.addAll(acceptedWords); p.overused.addAll(overused); p.dismissed.addAll(dismissed); p.vocabularyOptOut = vocabularyOptOut;
        p.author = author; p.email = email; p.phone = phone; p.address = address; p.copyright = copyright;
        p.notes = notes; p.themeDescription = themeDescription; p.publicationProfile = publicationProfile;
        for (Map.Entry<String,Clue> c : clues.entrySet()) p.clues.put(c.getKey(), c.getValue().copy());
        for (ThemeWord w : themeWords) p.themeWords.add(new ThemeWord(w.answer, w.revealer));
        p.revealerPosition = revealerPosition; p.themesAcrossOnly = themesAcrossOnly; p.themeSymmetry = themeSymmetry; p.aiAssisted = aiAssisted; p.themeless = themeless;
        p.targetDay=targetDay; p.difficulty=difficulty; p.fileSurname=fileSurname;
        RequiredWords.copy(this, p);
        return p;
    }

    public boolean advanced(boolean appSetting) {
        return "advanced".equals(fillMode) || !"standard".equals(fillMode) && appSetting;
    }

    public static String fillMode(String value) {
        return "standard".equals(value) || "advanced".equals(value) ? value : "default";
    }

    /** Every entered letter, locked or not: the saved grid, and the temporary scope of a background fill. */
    public String[] cells() {
        String[] cells = new String[manual.length];
        for (int i = 0; i < cells.length; i++) cells[i] = fixedToken(i);
        return cells;
    }

    /** Grid undo must not erase clues or authoring work saved on another screen. Lock state is not
     * taken from the latest puzzle: locks, their tokens and theme placements travel with the letters
     * they protect, so Undo and Redo restore them together with the grid. */
    public void preserveAuthoringFrom(Puzzle latest) {
        buttonLayout = latest.buttonLayout;
        targetDay=latest.targetDay; difficulty=latest.difficulty; fileSurname=latest.fileSurname;
        title = latest.title; author = latest.author; email = latest.email; phone = latest.phone; address = latest.address;
        copyright = latest.copyright; notes = latest.notes; themeDescription = latest.themeDescription; publicationProfile = latest.publicationProfile;
        revealerPosition = latest.revealerPosition; themesAcrossOnly = latest.themesAcrossOnly; themeSymmetry = latest.themeSymmetry;
        aiAssisted = latest.aiAssisted; themeless = latest.themeless;
        clues.clear(); for (Map.Entry<String,Clue> clue : latest.clues.entrySet()) clues.put(clue.getKey(), clue.getValue().copy());
        themeWords.clear(); for (ThemeWord word : latest.themeWords) themeWords.add(new ThemeWord(word.answer, word.revealer));
        dismissed.clear(); dismissed.addAll(latest.dismissed);
        RequiredWords.copy(latest, this);
    }

    public String fixedToken(int cell) {
        if (blocks[cell]) return ".";
        if (manual[cell] == ' ') return " ";
        return rebus[cell] == null ? Character.toString(manual[cell]) : rebus[cell];
    }

    public String displayedToken(int cell) {
        String fixed = fixedToken(cell);
        if (!" ".equals(fixed)) return fixed;
        if (draftSuggestions != null) return Character.toString(draftSuggestions[cell]);
        if (suggestion == null) return fixed;
        return warmSolution != null && warmSolution.length == manual.length ? warmSolution[cell] : Character.toString(suggestion[cell]);
    }

    /** Sets or clears an entered letter. A locked square keeps its exact token: changing it is refused
     * until the answer is unlocked, so no caller can release a lock silently. */
    public void setManualToken(int cell, String value) {
        boolean clear = value == null || value.trim().isEmpty();
        String token = clear ? " " : normalizeWord(value);
        if (!clear && !token.matches("[A-Z]{1,12}")) throw new IllegalArgumentException("A square accepts 1 to 12 letters.");
        if (!clear && blocks[cell]) throw new IllegalArgumentException("Select a white square first.");
        String held = lockTokens.isEmpty() ? null : lockedTokens()[cell];
        if (held != null && !held.equals(token)) throw new IllegalStateException("Unlock the answer before changing this square.");
        if (draftSuggestions != null) draftSuggestions[cell] = ' ';
        if (clear) { manual[cell] = ' '; rebus[cell] = null; return; }
        manual[cell] = token.charAt(0); rebus[cell] = token.length() > 1 ? token : null;
    }

    public Clue clue(Entry entry) { return clues.get(entry.key()); }
    public void setClue(Entry entry, String text, String answerSignature) {
        Clue previous = clues.get(entry.key());
        Clue next = new Clue(text == null ? "" : text, answerSignature == null ? "" : answerSignature);
        if (previous != null) { next.source = previous.source; next.copyHistory(previous);
            if (!previous.historyText.isEmpty() && (!previous.text.equals(next.text) || !previous.answer.equals(next.answer))) next.historyEdited = true; }
        clues.put(entry.key(), next);
    }
    public boolean clueNeedsReview(Entry entry) {
        Clue c = clue(entry); return c != null && !c.text.trim().isEmpty() && (!c.answer.equals(displayedWord(entry)) || c.answer.contains(" "));
    }
    public boolean complete() {
        for (int i = 0; i < manual.length; i++) if (!blocks[i] && !displayedToken(i).matches("[A-Z]{1,12}")) return false;
        return true;
    }
    public int blockCount() { int count = 0; for (boolean b : blocks) if (b) count++; return count; }

    public static final class Clue {
        public String text, answer, source = "";
        public String historyText = "";
        public int historyDay = -1, historyYear, historyUses;
        boolean historyEdited;
        boolean autoclued() { return !historyEdited && !historyText.isEmpty() && text.equals(historyText); }
        void copyHistory(Clue c) { historyEdited=c.historyEdited || !c.historyText.isEmpty() && !text.equals(c.text); historyText=c.historyText; historyDay=c.historyDay; historyYear=c.historyYear; historyUses=c.historyUses; }
        boolean historical() { return !historyText.isEmpty() && (ReferenceTools.sameWording(text,historyText) || ReferenceTools.similarity(text,historyText)>=0.75); }
        static boolean same(Clue a, Clue b) { return a==b || a!=null && b!=null && a.text.equals(b.text) && a.answer.equals(b.answer) && a.source.equals(b.source)
            && a.historyEdited==b.historyEdited && a.historyText.equals(b.historyText) && a.historyDay==b.historyDay && a.historyYear==b.historyYear && a.historyUses==b.historyUses; }
        public Clue(String text, String answer) { this.text = text; this.answer = answer; }
        public Clue copy() { Clue c = new Clue(text, answer); c.source = source; c.copyHistory(this); return c; }
    }
    public static final class ThemeWord {
        public String answer;
        public boolean revealer;
        public ThemeWord(String answer, boolean revealer) { this.answer = answer; this.revealer = revealer; }
    }

    public List<Entry> entries() { return entries(blocks); }

    /** The numbered answers of a block layout of this size. */
    private List<Entry> entries(boolean[] grid) {
        List<Entry> result = new ArrayList<>();
        int number = 0;
        for (int i = 0; i < manual.length; i++) {
            if (grid[i]) continue;
            int x = i % size, y = i / size;
            boolean startsAcross = x == 0 || grid[i - 1];
            boolean startsDown = y == 0 || grid[i - size];
            if (startsAcross || startsDown) number++;
            if (startsAcross) result.add(new Entry(number, true, run(grid, i, true)));
            if (startsDown) result.add(new Entry(number, false, run(grid, i, false)));
        }
        return result;
    }

    private int[] run(boolean[] grid, int start, boolean isAcross) {
        List<Integer> ids = new ArrayList<>();
        int step = isAcross ? 1 : size;
        for (int i = start; i < manual.length && !grid[i] && (!isAcross || i / size == start / size); i += step) ids.add(i);
        int[] out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
        return out;
    }

    /** The answer with this stable key, or null when the layout no longer has it. */
    public Entry entry(String key) {
        for (Entry e : entries()) if (e.key().equals(key)) return e;
        return null;
    }

    public Entry entryAt(int cell, boolean isAcross) {
        for (Entry e : entries()) if (e.across == isAcross && e.contains(cell)) return e;
        return null;
    }

    public Entry selectedEntry() {
        for (Entry e : entries()) if (e.across == across && e.contains(selected)) return e;
        return null;
    }

    public String pattern(Entry e) {
        StringBuilder s = new StringBuilder();
        for (int i : e.cells) { String t = fixedToken(i); s.append(t.equals(" ") ? "·" : t.length() > 1 ? "[" + t + "]" : t); }
        return s.toString();
    }

    public String displayedWord(Entry e) {
        StringBuilder s = new StringBuilder();
        for (int i : e.cells) s.append(displayedToken(i));
        return s.toString();
    }

    public void selectFirstOpen() {
        for (int i = 0; i < manual.length; i++) if (!blocks[i]) { selected = i; return; }
        selected = 0;
    }

    public void moveWithinEntry(int delta) {
        Entry e = selectedEntry();
        if (e == null) return;
        for (int i = 0; i < e.cells.length; i++) if (e.cells[i] == selected) {
            int next = i + delta;
            if (next >= 0 && next < e.cells.length) selected = e.cells[next];
            return;
        }
    }

    public void nextEntry(int delta) {
        List<Entry> list = new ArrayList<>();
        for (Entry e : entries()) if (e.across == across) list.add(e);
        if (list.isEmpty()) return;
        for (int i = 0; i < list.size(); i++) if (list.get(i).contains(selected)) {
            selected = list.get((i + delta + list.size()) % list.size()).cells[0];
            return;
        }
        selected = list.get(0).cells[0];
    }

    /** Toggles a block (and its mirror with symmetry). A change that would cut, extend or alter a locked
     * answer is refused until that answer is unlocked; see {@link #locksBrokenByBlock}. */
    public void setBlock(int cell, boolean block) {
        if (!locksBrokenByBlock(cell, block).isEmpty()) throw new IllegalStateException("Unlock the answer before changing its squares.");
        blocks[cell] = block; manual[cell] = ' '; rebus[cell] = null; circles[cell] = false;
        if (symmetry) { int mirror = manual.length - cell - 1; blocks[mirror] = block; manual[mirror] = ' '; rebus[mirror] = null; circles[mirror] = false; }
        suggestion = null;
        warmSolution = null;
        draftSuggestions = null;
    }

    public int manualCount() {
        int n = 0; for (int i = 0; i < manual.length; i++) if (!blocks[i] && manual[i] != ' ') n++;
        return n;
    }

    /** Reject stale or structurally conflicting results before any UI update. */
    public boolean acceptsWitness(String[] values) {
        if (values == null || values.length != manual.length) return false;
        for (int i = 0; i < values.length; i++) {
            String v = values[i];
            if (blocks[i]) { if (!".".equals(v) && !"#".equals(v)) return false; }
            else if (v == null || !v.matches("[A-Z]{1,12}") || (manual[i] != ' ' && !fixedToken(i).equals(v)) || (manual[i] == ' ' && v.length() != 1)) return false;
        }
        return true;
    }

    public void setWitness(String[] values) {
        if (!acceptsWitness(values)) throw new IllegalArgumentException("A fill conflicted with the current puzzle.");
        char[] s = new char[values.length];
        for (int i = 0; i < values.length; i++) s[i] = values[i].charAt(0);
        draftSuggestions = null;
        suggestion = s;
        warmSolution = values.clone();
    }

    // ----- CrossStudio 1.1 answer locks -----

    /** The token each locked square must keep, or null where no lock holds the square. A square stays
     * locked while any locked answer through it holds a token there. */
    public String[] lockedTokens() {
        String[] out = new String[manual.length];
        if (lockTokens.isEmpty()) return out;
        for (Entry e : entries()) {
            String[] tokens = lockTokens.get(e.key());
            if (tokens == null || tokens.length != e.cells.length) continue;
            for (int k = 0; k < tokens.length; k++) if (tokens[k] != null && out[e.cells[k]] == null) out[e.cells[k]] = tokens[k];
        }
        return out;
    }

    /** True when a lock holds this square. Read per square while the grid is drawn, so it looks only
     * at the two answers through the square instead of listing every answer. */
    public boolean lockedCell(int cell) {
        if (lockTokens.isEmpty() || cell < 0 || cell >= manual.length || blocks[cell]) return false;
        return held(cell, true) || held(cell, false);
    }

    private boolean held(int cell, boolean isAcross) {
        int step = isAcross ? 1 : size, start = cell;
        while (isAcross ? start % size > 0 && !blocks[start - 1] : start >= size && !blocks[start - size]) start -= step;
        StringBuilder key = new StringBuilder(isAcross ? "A:" : "D:"); int at = -1, n = 0;
        for (int i = start; i < manual.length && !blocks[i] && (!isAcross || i / size == start / size); i += step) { if (i == cell) at = n; key.append(i).append(','); n++; }
        String[] tokens = lockTokens.get(key.toString());
        return tokens != null && tokens.length == n && at >= 0 && tokens[at] != null;
    }

    /** True when the answer is under a lock: an explicit one, or a placed theme answer's default lock. */
    public boolean locked(Entry e) { return e != null && lockTokens.containsKey(e.key()); }

    /** Only a complete answer can be locked: every square shows a letter, entered or suggested. */
    public boolean lockable(Entry e) {
        if (e == null) return false;
        for (int i : e.cells) if (!displayedToken(i).matches("[A-Z]{1,12}")) return false;
        return true;
    }

    /** Locked answers whose lock holds this square. */
    public List<Entry> locksAt(int cell) {
        List<Entry> out = new ArrayList<>();
        if (lockTokens.isEmpty()) return out;
        for (Entry e : entries()) {
            String[] tokens = lockTokens.get(e.key());
            if (tokens == null || tokens.length != e.cells.length) continue;
            for (int k = 0; k < tokens.length; k++) if (e.cells[k] == cell && tokens[k] != null) out.add(e);
        }
        return out;
    }

    /** Locked answers that would have to be unlocked before this square can hold the given token
     * (null or blank clears it). Entering the token a lock already holds needs no unlock. */
    public List<Entry> locksAgainst(int cell, String value) {
        String token = value == null || value.trim().isEmpty() ? " " : normalizeWord(value);
        List<Entry> out = new ArrayList<>();
        for (Entry e : locksAt(cell)) {
            String[] tokens = lockTokens.get(e.key());
            for (int k = 0; k < tokens.length; k++) if (e.cells[k] == cell && !token.equals(tokens[k])) out.add(e);
        }
        return out;
    }

    /** Locked answers that a block change at this square (and at its mirror, with symmetry) would cut,
     * extend or alter. They must be unlocked on purpose before the layout changes. */
    public List<Entry> locksBrokenByBlock(int cell, boolean block) {
        List<Entry> out = new ArrayList<>();
        if (lockTokens.isEmpty()) return out;
        boolean[] next = blocks.clone(); int mirror = manual.length - cell - 1;
        next[cell] = block; if (symmetry) next[mirror] = block;
        Set<String> after = new java.util.HashSet<>(); for (Entry e : entries(next)) after.add(e.key());
        for (Entry e : entries()) {
            String[] tokens = lockTokens.get(e.key());
            if (tokens == null || tokens.length != e.cells.length) continue;
            boolean broken = !after.contains(e.key());
            // setBlock also clears the letter of the square it touches, even when the square stays white.
            for (int k = 0; k < tokens.length && !broken; k++) if (tokens[k] != null && (e.cells[k] == cell || symmetry && e.cells[k] == mirror)) broken = true;
            if (broken) out.add(e);
        }
        return out;
    }

    /** "12 Across", "12 Across and 3 Down" or "12 Across, 3 Down and 5 Down": the answers an unlock
     * confirmation names. */
    public static String names(List<Entry> list) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < list.size(); i++) s.append(i == 0 ? "" : i == list.size() - 1 ? " and " : ", ").append(list.get(i).label());
        return s.toString();
    }

    /** Locked answers that must be unlocked before this answer can take the given tokens, one per
     * square (null or blank clears a square). Each lock is listed once. */
    public List<Entry> locksAgainst(Entry e, String[] tokens) {
        List<Entry> out = new ArrayList<>(); Set<String> seen = new java.util.HashSet<>();
        for (int k = 0; k < e.cells.length; k++) for (Entry lock : locksAgainst(e.cells[k], tokens[k])) if (seen.add(lock.key())) out.add(lock);
        return out;
    }

    /** Keep word: the letters this answer shows become entered letters. Provenance is recorded when any
     * of them came from automatic fill. Keeping never locks and never rates. False when incomplete. */
    public boolean canKeep(Entry e) {
        return suggestion != null && e != null && !locked(e) && enteredWord(e) == null && lockable(e);
    }

    public boolean keepAndAdvance(EditHistory history) {
        Entry e = selectedEntry();
        if (!canKeep(e)) return false;
        history.remember(this);
        keep(e);
        nextEntry(1);
        return true;
    }

    public boolean keep(Entry e) {
        if (!lockable(e)) return false;
        boolean auto = false; for (int i : e.cells) if (manual[i] == ' ') auto = true;
        String word = displayedWord(e);
        if (auto) acceptedWords.add(word);
        for (int i : e.cells) if (manual[i] == ' ') { manual[i] = displayedToken(i).charAt(0); rebus[i] = null; }
        declined.remove(word);
        return true;
    }

    /** Keep entire fill: every suggested letter becomes an entered letter, with the same provenance
     * record as Keep word for each answer that held one. Nothing is locked. False when no fill is shown. */
    public boolean keepAll() {
        if (suggestion == null || !complete()) return false;
        for (Entry e : entries()) { boolean auto = false; for (int i : e.cells) if (manual[i] == ' ') auto = true; if (auto) { String word = displayedWord(e); acceptedWords.add(word); declined.remove(word); } }
        for (int i = 0; i < manual.length; i++) if (!blocks[i] && manual[i] == ' ') { manual[i] = displayedToken(i).charAt(0); rebus[i] = null; }
        return true;
    }

    /** Locks a complete answer: its suggested letters first become entered, then the exact tokens shown
     * are captured. Every square of the answer is then hard, shared crossings included. */
    public void lock(Entry e) {
        if (!lockable(e)) throw new IllegalStateException("Only a complete answer can be locked.");
        keep(e);
        String[] tokens = new String[e.cells.length];
        for (int k = 0; k < tokens.length; k++) tokens[k] = fixedToken(e.cells[k]);
        lockTokens.put(e.key(), tokens); entryLocks.put(e.key(), Boolean.TRUE);
    }

    /** Unlocks an answer. Its letters stay entered. Unlocking a placed theme answer is recorded as an
     * explicit override, so the default theme lock never comes back by itself. */
    public void unlock(Entry e) {
        if (e == null) return;
        String key = e.key();
        if (lockTokens.remove(key) == null) return;
        if (themePlacements.containsKey(key)) entryLocks.put(key, Boolean.FALSE); else entryLocks.remove(key);
    }

    /** True while the lock choice for this answer is an explicit unlock of a placed theme answer. */
    public boolean themeUnlocked(Entry e) { return e != null && themePlacements.containsKey(e.key()) && Boolean.FALSE.equals(entryLocks.get(e.key())); }

    /** Records a deliberate theme placement (a theme plan or a generated layout) and locks it by default.
     * The answer must be fully entered in this entry. An explicit unlock of the same answer in the same
     * entry stays in force; a new placement locks. False when the entry does not hold the answer. */
    public boolean placeTheme(Entry e, String answer) {
        String word = normalizeWord(answer == null ? "" : answer);
        if (e == null || word.isEmpty() || !word.equals(enteredWord(e))) return false;
        String key = e.key();
        boolean same = word.equals(themePlacements.get(key));
        themePlacements.put(key, word);
        if (same && Boolean.FALSE.equals(entryLocks.get(key))) return true;
        if (!Boolean.TRUE.equals(entryLocks.get(key))) entryLocks.remove(key);
        String[] tokens = new String[e.cells.length];
        for (int k = 0; k < tokens.length; k++) tokens[k] = fixedToken(e.cells[k]);
        lockTokens.put(key, tokens);
        return true;
    }

    /** The answer's entered letters as one word, or null while any square has no entered letter. */
    public String enteredWord(Entry e) {
        StringBuilder s = new StringBuilder();
        for (int i : e.cells) { if (manual[i] == ' ') return null; s.append(fixedToken(i)); }
        return s.toString();
    }

    /** What every search must keep: blocks, locked tokens, and entered rebus tokens. A rebus square is
     * part of the grid's geometry (no search can create or resize one), so it stays without locking
     * the rest of its answer. Every other square is open, whether its letter was typed, kept or suggested. */
    public String[] hardCells() {
        String[] out = new String[manual.length], held = lockedTokens();
        for (int i = 0; i < out.length; i++) out[i] = blocks[i] ? "." : held[i] != null ? held[i] : manual[i] != ' ' && rebus[i] != null ? rebus[i] : " ";
        return out;
    }

    /** Entered letters that an explicit search may replace: every entered square that is not hard. */
    public java.util.TreeSet<Integer> replaceableCells() {
        java.util.TreeSet<Integer> out = new java.util.TreeSet<>(); String[] hard = hardCells();
        for (int i = 0; i < manual.length; i++) if (!blocks[i] && manual[i] != ' ' && " ".equals(hard[i])) out.add(i);
        return out;
    }

    /** The letters now on screen as a warm start: entered letters, and the last checked fill elsewhere.
     * A search may keep or replace any of them; they carry no preference. */
    public String[] hints() {
        String[] out = new String[manual.length];
        boolean warm = warmSolution != null && warmSolution.length == manual.length;
        for (int i = 0; i < out.length; i++) {
            if (blocks[i]) out[i] = ".";
            else if (manual[i] != ' ') out[i] = fixedToken(i);
            else out[i] = warm && warmSolution[i] != null && warmSolution[i].matches("[A-Z]") ? warmSolution[i] : " ";
        }
        return out;
    }

    /** Exactly what the grid shows: blocks, entered letters and visible suggestions, blank elsewhere. */
    public String[] shownCells() {
        String[] out = new String[manual.length];
        for (int i = 0; i < out.length; i++) out[i] = displayedToken(i);
        return out;
    }

    /** True when a checked fill for the locked letters only can be applied: blocks and hard squares
     * match, and every other square holds one letter. */
    public boolean acceptsFill(String[] values) {
        if (values == null || values.length != manual.length) return false;
        String[] hard = hardCells();
        for (int i = 0; i < values.length; i++) {
            String v = values[i];
            if (blocks[i]) { if (!".".equals(v) && !"#".equals(v)) return false; }
            else if (v == null || !v.matches("[A-Z]{1,12}") || (" ".equals(hard[i]) ? v.length() != 1 : !hard[i].equals(v))) return false;
        }
        return true;
    }

    /** Entered squares a fill would replace. */
    public java.util.TreeSet<Integer> changedCells(String[] values) {
        java.util.TreeSet<Integer> out = new java.util.TreeSet<>();
        if (values == null || values.length != manual.length) return out;
        for (int i = 0; i < manual.length; i++) if (!blocks[i] && manual[i] != ' ' && !fixedToken(i).equals(values[i])) out.add(i);
        return out;
    }

    /** Answers with an entered letter that a fill would replace: what "changes N answers" counts. */
    public List<Entry> changedEntries(String[] values) {
        java.util.TreeSet<Integer> cells = changedCells(values); List<Entry> out = new ArrayList<>();
        if (cells.isEmpty()) return out;
        for (Entry e : entries()) for (int i : e.cells) if (cells.contains(i)) { out.add(e); break; }
        return out;
    }

    /** Applies a fill found with only the locked letters held (a stage 2 proposal, New fill, Deep search,
     * an alternative, an improvement). Entered letters the fill agrees with stay entered; unlocked
     * entered letters that differ are replaced and become suggestions. Returns how many were replaced. */
    public int applyFill(String[] values) {
        if (!acceptsFill(values)) throw new IllegalArgumentException("A fill conflicted with the locked letters.");
        int replaced = 0; String[] held = lockedTokens();
        // A locked square always shows its captured token.
        for (int i = 0; i < manual.length; i++) if (held[i] != null && !blocks[i]) { manual[i] = held[i].charAt(0); rebus[i] = held[i].length() > 1 ? held[i] : null; }
        for (int i = 0; i < manual.length; i++) if (!blocks[i] && manual[i] != ' ' && !fixedToken(i).equals(values[i])) { manual[i] = ' '; rebus[i] = null; replaced++; }
        setWitness(values);
        return replaced;
    }

    /** How many squares Delete word would clear in this answer: every square that shows a letter and
     * that neither a lock nor an entered rebus holds. Zero means there is nothing to delete. */
    public int deletable(Entry e) {
        if (e == null) return 0;
        String[] held = lockedTokens(); int n = 0;
        for (int i : e.cells) if (held[i] == null && !(manual[i] != ' ' && rebus[i] != null) && !" ".equals(displayedToken(i))) n++;
        return n;
    }

    /** Delete word: clears every square of the answer that no lock holds, so locked crossing letters
     * stay, and declines the removed word for the rest of the session so the next search does not put
     * it straight back. An entered rebus square is part of the grid's geometry and stays, as it does
     * in every search; it is removed in the rebus dialog or with the delete key. A locked answer must
     * be unlocked first. Returns the number of squares cleared. */
    public int deleteWord(Entry e) {
        if (e == null) return 0;
        if (locked(e)) throw new IllegalStateException("Unlock the answer before deleting it.");
        if (deletable(e) == 0) return 0;
        String word = lockable(e) ? displayedWord(e) : null;
        beginDraft();
        String[] held = lockedTokens(); int cleared = 0;
        for (int i : e.cells) if (held[i] == null && !(manual[i] != ' ' && rebus[i] != null)) {
            if (!" ".equals(displayedToken(i))) cleared++;
            draftSuggestions[i] = ' ';
            manual[i] = ' '; rebus[i] = null;
        }
        if (cleared > 0) {
            // The fill that held the removed word is no longer shown; it stays behind only as a hint.
            suggestion = null;
            if (word != null && word.length() >= 3 && word.length() <= 21) declined.add(word);
        }
        return cleared;
    }

    /** A declined word that the constructor has entered again is no longer declined. */
    public void reviveEntered() {
        if (declined.isEmpty()) return;
        for (Entry e : entries()) { String word = enteredWord(e); if (word != null) declined.remove(word); }
    }

    /** One-time migration of a project saved by 1.0 or earlier. Explicit true locks stay locks and
     * capture the letters entered then (a partly typed answer locks only the squares that have
     * letters); explicit false values stay; each planning-list theme answer that is exactly one fully
     * entered answer becomes a recorded placement, locked unless it was explicitly unlocked. Nothing
     * else is inferred and no letter changes. */
    public void migrateLocks() {
        lockTokens.clear(); themePlacements.clear();
        Map<String, Entry> byKey = new java.util.HashMap<>(); for (Entry e : entries()) byKey.put(e.key(), e);
        for (java.util.Iterator<Map.Entry<String,Boolean>> it = entryLocks.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String,Boolean> lock = it.next();
            if (!lock.getValue()) continue;
            Entry e = byKey.get(lock.getKey()); String[] tokens = e == null ? null : new String[e.cells.length]; boolean any = false;
            if (e != null) for (int k = 0; k < tokens.length; k++) if (manual[e.cells[k]] != ' ') { tokens[k] = fixedToken(e.cells[k]); any = true; }
            // A lock on an answer that no longer exists, or that has no letters, protected nothing in 1.0.
            if (!any) it.remove(); else lockTokens.put(lock.getKey(), tokens);
        }
        Set<String> seen = new java.util.HashSet<>();
        for (ThemeWord theme : themeWords) {
            String word = normalizeWord(theme.answer == null ? "" : theme.answer);
            if (word.isEmpty() || !seen.add(word)) continue;
            Entry only = null; int matches = 0;
            for (Entry e : byKey.values()) if (word.equals(enteredWord(e))) { only = e; matches++; }
            // No match, or several: the placement is not identifiable, so nothing is recorded or locked.
            if (matches != 1) continue;
            themePlacements.put(only.key(), word);
            if (!entryLocks.containsKey(only.key())) {
                String[] tokens = new String[only.cells.length];
                for (int k = 0; k < tokens.length; k++) tokens[k] = fixedToken(only.cells[k]);
                lockTokens.put(only.key(), tokens);
            }
        }
    }

    /** Drops every lock whose captured tokens no longer match the entered letters, or whose answer no
     * longer exists (a hand-edited file, or a grid changed outside the app). Letters never change.
     * Returns the keys of the dropped locks. */
    public List<String> reconcileLocks() {
        List<String> dropped = new ArrayList<>();
        Map<String, Entry> byKey = new java.util.HashMap<>(); for (Entry e : entries()) byKey.put(e.key(), e);
        for (java.util.Iterator<Map.Entry<String,String[]>> it = lockTokens.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String,String[]> lock = it.next(); Entry e = byKey.get(lock.getKey()); String[] tokens = lock.getValue();
            boolean holds = e != null && tokens != null && tokens.length == e.cells.length, any = false;
            for (int k = 0; holds && k < tokens.length; k++) if (tokens[k] != null) { any = true; if (!tokens[k].equals(fixedToken(e.cells[k]))) holds = false; }
            if (holds && any && !Boolean.FALSE.equals(entryLocks.get(lock.getKey()))) continue;
            it.remove(); dropped.add(lock.getKey());
            if (Boolean.TRUE.equals(entryLocks.get(lock.getKey()))) entryLocks.remove(lock.getKey());
        }
        // An explicit lock without captured tokens is not a lock.
        for (java.util.Iterator<Map.Entry<String,Boolean>> it = entryLocks.entrySet().iterator(); it.hasNext();) {
            Map.Entry<String,Boolean> lock = it.next();
            if (lock.getValue() && !lockTokens.containsKey(lock.getKey())) { it.remove(); if (!dropped.contains(lock.getKey())) dropped.add(lock.getKey()); }
        }
        return dropped;
    }

    /** How one planning-list theme answer stands in the grid. Data for the quality screen; reading it
     * never changes a lock. */
    public static final class ThemeStatus {
        public final String answer;
        public final boolean revealer;
        /** The entry the answer was deliberately placed in, or null when it is only in the planning list. */
        public final String placedKey;
        /** True when the placement is locked; unlocked is true when it was explicitly unlocked. */
        public final boolean locked, unlocked;
        /** Every answer of the grid that shows this word now. */
        public final List<Entry> shown;
        ThemeStatus(String answer, boolean revealer, String placedKey, boolean locked, boolean unlocked, List<Entry> shown) {
            this.answer = answer; this.revealer = revealer; this.placedKey = placedKey; this.locked = locked; this.unlocked = unlocked; this.shown = shown;
        }
        public boolean placed() { return placedKey != null; }
        /** Placed on purpose and no longer anywhere in the grid. */
        public boolean missing() { return placedKey != null && shown.isEmpty(); }
        /** Never placed and shown by several answers: nothing is guessed, so nothing is locked. */
        public boolean ambiguous() { return placedKey == null && shown.size() > 1; }
    }

    public List<ThemeStatus> themeStatus() {
        List<ThemeStatus> out = new ArrayList<>(); List<Entry> all = entries(); Set<String> seen = new java.util.HashSet<>();
        for (ThemeWord theme : themeWords) {
            String word = normalizeWord(theme.answer == null ? "" : theme.answer);
            if (word.isEmpty() || !seen.add(word)) continue;
            String placed = null;
            for (Map.Entry<String,String> at : themePlacements.entrySet()) if (at.getValue().equals(word)) { placed = at.getKey(); if (lockTokens.containsKey(placed)) break; }
            List<Entry> shown = new ArrayList<>();
            for (Entry e : all) if (word.equals(displayedWord(e))) shown.add(e);
            out.add(new ThemeStatus(word, theme.revealer, placed, placed != null && lockTokens.containsKey(placed), placed != null && Boolean.FALSE.equals(entryLocks.get(placed)), shown));
        }
        return out;
    }

    /** Theme answers that were placed on purpose and are no longer in the grid. */
    public List<String> missingThemeAnswers() {
        List<String> out = new ArrayList<>();
        for (ThemeStatus status : themeStatus()) if (status.missing()) out.add(status.answer);
        return out;
    }

    // ----- Vocabulary profile -----

    public String profile() { return curated ? CURATED : familiarOnly ? FAMILIAR : minScore == 50 ? CLEAN : BROADER; }

    public void setProfile(String profile) {
        if (!FAMILIAR.equals(profile) && !CURATED.equals(profile) && !CLEAN.equals(profile) && !BROADER.equals(profile)) throw new IllegalArgumentException("Unknown vocabulary profile.");
        curated = CURATED.equals(profile);
        minScore = BROADER.equals(profile) ? 40 : 50;
        familiarOnly = curated || FAMILIAR.equals(profile);
    }

    /** A new puzzle starts with the vocabulary of the puzzle it was created from. */
    public void inheritVocabulary(Puzzle from) { minScore = from.minScore; familiarOnly = from.familiarOnly; curated = from.curated; }

    public static String profileName(String profile) {
        return CURATED.equals(profile) ? "Curated" : CLEAN.equals(profile) ? "Clean" : BROADER.equals(profile) ? "Broader" : "Familiar";
    }

    public boolean stillMatchesSuggestion() {
        if (suggestion == null || suggestion.length != manual.length) return false;
        for (int i = 0; i < manual.length; i++) {
            if (blocks[i] != (suggestion[i] == '.' || suggestion[i] == '#')) return false;
            if (!blocks[i] && manual[i] != ' ' && !fixedToken(i).equals(displayedSuggestion(i))) return false;
        }
        return true;
    }

    private String displayedSuggestion(int cell) {
        return warmSolution != null && warmSolution.length == manual.length ? warmSolution[cell] : Character.toString(suggestion[cell]);
    }

    public String structuralIssue() {
        int open = manual.length;
        for (boolean b : blocks) if (b) open--;
        if (open == 0) return "Add some white squares to begin.";
        for (Entry e : entries()) if (e.cells.length < 3) return e.label() + " has fewer than three squares. Adjust the blocks.";
        boolean[] seen = new boolean[manual.length];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < manual.length; i++) if (!blocks[i]) { q.add(i); seen[i] = true; break; }
        int reached = 0;
        while (!q.isEmpty()) {
            int i = q.removeFirst(); reached++;
            int x = i % size, y = i / size;
            int[] neighbors = { x > 0 ? i - 1 : -1, x < size - 1 ? i + 1 : -1, y > 0 ? i - size : -1, y < size - 1 ? i + size : -1 };
            for (int k : neighbors) if (k >= 0 && !seen[k] && !blocks[k]) { seen[k] = true; q.add(k); }
        }
        if (reached != open) return "Some white squares are disconnected. Join the sections before filling.";
        return null;
    }

    public static String normalizeWord(String text) {
        return text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
    }

    public static final class Entry {
        public final int number;
        public final boolean across;
        public final int[] cells;
        Entry(int number, boolean across, int[] cells) { this.number = number; this.across = across; this.cells = cells; }
        public boolean contains(int cell) { for (int i : cells) if (i == cell) return true; return false; }
        public String label() { return number + (across ? " Across" : " Down"); }
        public String key() {
            StringBuilder s = new StringBuilder(across ? "A:" : "D:");
            for (int i : cells) s.append(i).append(',');
            return s.toString();
        }
    }
}
