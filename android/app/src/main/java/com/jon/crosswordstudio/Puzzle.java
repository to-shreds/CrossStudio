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

/** Authoritative construction state. Suggested letters are always separate. */
public final class Puzzle {
    public final int size;
    public final boolean[] blocks;
    public final char[] manual;
    public final String[] rebus;
    public final boolean[] circles;
    public char[] suggestion;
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
    public String importedIpuz;
    public long modified = System.currentTimeMillis();
    /** Words rejected for this puzzle only. They never become global ratings on their own. */
    public final Set<String> rejected = new LinkedHashSet<>();
    /** Advanced fill override: "default" follows the app setting, or "standard" / "advanced". */
    public String fillMode = "default";
    /** A pre-0.4.0 project's copy of the old global ban list; read once on import, never saved. */
    public final Set<String> legacyBans = new LinkedHashSet<>();
    /** Per-answer repair locks keyed by Entry.key(): true protects, false lets repair change the
     * answer's typed letters. An answer without a lock follows the app-wide protection defaults. */
    public final Map<String, Boolean> entryLocks = new java.util.TreeMap<>();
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

    public Puzzle(int size) {
        if (size != 15 && size != 21) throw new IllegalArgumentException("Choose a 15 × 15 or 21 × 21 grid.");
        this.size = size;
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
        p.suggestion = suggestion == null ? null : suggestion.clone();
        p.warmSolution = warmSolution == null ? null : warmSolution.clone();
        p.id = id; p.title = title; p.selected = selected; p.across = across;
        p.symmetry = symmetry; p.minScore = minScore; p.modified = modified;
        p.familiarOnly = familiarOnly; p.importedIpuz = importedIpuz;
        p.rejected.addAll(rejected); p.fillMode = fillMode; p.entryLocks.putAll(entryLocks);
        p.pangramMode = pangramMode; p.duplicationMode = duplicationMode; p.intensityMode = intensityMode;
        p.allowedRepeats.addAll(allowedRepeats); p.waivers.addAll(waivers); p.acceptedWords.addAll(acceptedWords); p.overused.addAll(overused); p.dismissed.addAll(dismissed); p.vocabularyOptOut = vocabularyOptOut;
        p.author = author; p.email = email; p.phone = phone; p.address = address; p.copyright = copyright;
        p.notes = notes; p.themeDescription = themeDescription; p.publicationProfile = publicationProfile;
        for (Map.Entry<String,Clue> c : clues.entrySet()) p.clues.put(c.getKey(), c.getValue().copy());
        for (ThemeWord w : themeWords) p.themeWords.add(new ThemeWord(w.answer, w.revealer));
        p.revealerPosition = revealerPosition; p.themesAcrossOnly = themesAcrossOnly; p.themeSymmetry = themeSymmetry; p.aiAssisted = aiAssisted; p.themeless = themeless;
        p.targetDay=targetDay; p.difficulty=difficulty; p.fileSurname=fileSurname;
        return p;
    }

    public boolean advanced(boolean appSetting) {
        return "advanced".equals(fillMode) || !"standard".equals(fillMode) && appSetting;
    }

    public static String fillMode(String value) {
        return "standard".equals(value) || "advanced".equals(value) ? value : "default";
    }

    public String[] cells() {
        String[] cells = new String[manual.length];
        for (int i = 0; i < cells.length; i++) cells[i] = fixedToken(i);
        return cells;
    }

    /** Grid undo must not erase clues or authoring work saved on another screen. */
    public void preserveAuthoringFrom(Puzzle latest) {
        targetDay=latest.targetDay; difficulty=latest.difficulty; fileSurname=latest.fileSurname;
        title = latest.title; author = latest.author; email = latest.email; phone = latest.phone; address = latest.address;
        copyright = latest.copyright; notes = latest.notes; themeDescription = latest.themeDescription; publicationProfile = latest.publicationProfile;
        revealerPosition = latest.revealerPosition; themesAcrossOnly = latest.themesAcrossOnly; themeSymmetry = latest.themeSymmetry;
        aiAssisted = latest.aiAssisted; themeless = latest.themeless;
        clues.clear(); for (Map.Entry<String,Clue> clue : latest.clues.entrySet()) clues.put(clue.getKey(), clue.getValue().copy());
        themeWords.clear(); for (ThemeWord word : latest.themeWords) themeWords.add(new ThemeWord(word.answer, word.revealer));
        entryLocks.clear(); entryLocks.putAll(latest.entryLocks);
        dismissed.clear(); dismissed.addAll(latest.dismissed);
    }

    public String fixedToken(int cell) {
        if (blocks[cell]) return ".";
        if (manual[cell] == ' ') return " ";
        return rebus[cell] == null ? Character.toString(manual[cell]) : rebus[cell];
    }

    public String displayedToken(int cell) {
        String fixed = fixedToken(cell);
        if (!" ".equals(fixed) || suggestion == null) return fixed;
        return warmSolution != null && warmSolution.length == manual.length ? warmSolution[cell] : Character.toString(suggestion[cell]);
    }

    public void setManualToken(int cell, String value) {
        if (value == null || value.trim().isEmpty()) { manual[cell] = ' '; rebus[cell] = null; return; }
        String token = normalizeWord(value);
        if (!token.matches("[A-Z]{1,12}")) throw new IllegalArgumentException("A square accepts 1 to 12 letters.");
        if (blocks[cell]) throw new IllegalArgumentException("Select a white square first.");
        manual[cell] = token.charAt(0); rebus[cell] = token.length() > 1 ? token : null;
    }

    public Clue clue(Entry entry) { return clues.get(entry.key()); }
    public void setClue(Entry entry, String text, String answerSignature) {
        Clue previous = clues.get(entry.key());
        Clue next = new Clue(text == null ? "" : text, answerSignature == null ? "" : answerSignature);
        if (previous != null) next.source = previous.source;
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
        public Clue(String text, String answer) { this.text = text; this.answer = answer; }
        public Clue copy() { Clue c = new Clue(text, answer); c.source = source; return c; }
    }
    public static final class ThemeWord {
        public String answer;
        public boolean revealer;
        public ThemeWord(String answer, boolean revealer) { this.answer = answer; this.revealer = revealer; }
    }

    public List<Entry> entries() {
        List<Entry> result = new ArrayList<>();
        int number = 0;
        for (int i = 0; i < manual.length; i++) {
            if (blocks[i]) continue;
            int x = i % size, y = i / size;
            boolean startsAcross = x == 0 || blocks[i - 1];
            boolean startsDown = y == 0 || blocks[i - size];
            if (startsAcross || startsDown) number++;
            if (startsAcross) result.add(new Entry(number, true, run(i, true)));
            if (startsDown) result.add(new Entry(number, false, run(i, false)));
        }
        return result;
    }

    private int[] run(int start, boolean isAcross) {
        List<Integer> ids = new ArrayList<>();
        int step = isAcross ? 1 : size;
        for (int i = start; i < manual.length && !blocks[i] && (!isAcross || i / size == start / size); i += step) ids.add(i);
        int[] out = new int[ids.size()];
        for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
        return out;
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

    public void setBlock(int cell, boolean block) {
        blocks[cell] = block; manual[cell] = ' '; rebus[cell] = null; circles[cell] = false;
        if (symmetry) { int mirror = manual.length - cell - 1; blocks[mirror] = block; manual[mirror] = ' '; rebus[mirror] = null; circles[mirror] = false; }
        suggestion = null;
        warmSolution = null;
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
        suggestion = s;
        warmSolution = values.clone();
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
