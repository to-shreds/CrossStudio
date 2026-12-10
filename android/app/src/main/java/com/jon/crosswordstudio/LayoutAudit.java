package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Reader of layout-audit.json, written by engine/tools/gallery-audit.mjs: what the host audit found
 * for each catalog layout under each vocabulary profile, and the checked starter fills. Pure model
 * code (no views). Data it cannot read, or that was made for other blocks, is ignored, and the
 * catalog's own reference fill is then the fallback. A starter is only a suggestion: the engine
 * validates it again under the user's exclusions and ratings, and loading one is never a cold solve.
 */
public final class LayoutAudit {
    public static final String FORMAT = "crossstudio-layout-audit";
    public static final int VERSION = 1;
    /** Vocabulary profile names, as the engine and the audit file spell them. */
    public static final String FAMILIAR = "familiar", CURATED = "curated", CLEAN = "clean", BROADER = "broader";

    /** QUALIFIED and FILLED have a checked fill behind them. UNFILLED says nothing about the layout. */
    public enum State { QUALIFIED, FILLED, UNCHECKED, UNFILLED, IMPOSSIBLE }

    /** What is known about one layout under one profile. */
    public static final class Verdict {
        public final State state;
        /** For FILLED: the letters the fill lacks ("" when none) and its count of repeated-word families. */
        public final String missing; public final int repeats;
        /** True when the audit has nothing current for the layout and the catalog's own starter stands in. */
        public final boolean fallback;
        Verdict(State state, String missing, int repeats, boolean fallback) { this.state = state; this.missing = missing; this.repeats = repeats; this.fallback = fallback; }
        /** A checked fill exists, so the default gallery view lists the layout. */
        public boolean fills() { return state == State.QUALIFIED || state == State.FILLED; }

        /**
         * The compact mark on a gallery card: a symbol and a few words, never color alone. The symbols
         * are ones the app already shows elsewhere (the check mark, and the cross of "15 × 15").
         */
        public String mark() {
            switch (state) {
                case QUALIFIED: return "✓ All 26 letters · no repeats";
                case FILLED:
                    if (fallback) return "✓ Starter fill";
                    return "✓ Fills" + (missing.isEmpty() ? "" : missing.length() > 6 ? " · " + missing.length() + " letters short" : " · no " + spaced(missing, " "))
                        + (repeats > 0 ? " · " + repeats + (repeats == 1 ? " repeat" : " repeats") : "");
                case IMPOSSIBLE: return "× No fill exists";
                case UNFILLED: return "? No fill found";
                default: return "? Not tested";
            }
        }

        /** The same fact for a screen reader. */
        public String spoken() {
            switch (state) {
                case QUALIFIED: return "Verified fill with all 26 letters and no repeated words";
                case FILLED:
                    if (fallback) return "Catalog starter fill, not tested with this word list";
                    return "Verified fill" + (missing.isEmpty() ? "" : ", missing " + spaced(missing, ", ")) + (repeats > 0 ? ", " + repeats + (repeats == 1 ? " repeated word" : " repeated words") : "");
                case IMPOSSIBLE: return "Proved impossible to fill with this word list";
                case UNFILLED: return "No fill found in testing";
                default: return "Not tested with this word list";
            }
        }
    }

    private static final class Fill { final List<String> valid = new ArrayList<>(); String[] rows; boolean catalog, qualifies; int repeats; }
    private static final class Entry { String geometry, states; final List<Fill> fills = new ArrayList<>(); }
    private static final Verdict UNCHECKED = new Verdict(State.UNCHECKED, "", 0, false), UNFILLED = new Verdict(State.UNFILLED, "", 0, false),
        IMPOSSIBLE = new Verdict(State.IMPOSSIBLE, "", 0, false), QUALIFIED = new Verdict(State.QUALIFIED, "", 0, false);

    private List<String> profiles = Collections.emptyList();
    private Map<String, Entry> entries = Collections.emptyMap();
    private boolean pilot, checkedStartersOnly;

    private LayoutAudit() { }
    public static LayoutAudit empty() { return new LayoutAudit(); }

    /** Never throws. Text that is not a version 1 audit gives an empty audit; an entry or fill it cannot read is left out. */
    public static LayoutAudit parse(String json) {
        LayoutAudit a = new LayoutAudit();
        try {
            JSONObject o = new JSONObject(json);
            if (!FORMAT.equals(o.optString("format")) || o.optInt("version") != VERSION) return a;
            JSONArray names = o.optJSONArray("profiles"); JSONObject layouts = o.optJSONObject("layouts");
            if (names == null || layouts == null) return a;
            List<String> profiles = new ArrayList<>(); for (int i = 0; i < names.length(); i++) profiles.add(names.optString(i));
            Map<String, Entry> entries = new HashMap<>();
            for (Iterator<String> ids = layouts.keys(); ids.hasNext();) { String id = ids.next(); Entry e = entry(layouts.optJSONObject(id), profiles.size()); if (e != null) entries.put(id, e); }
            a.checkedStartersOnly = o.optBoolean("checkedStartersOnly");
            a.profiles = profiles; a.entries = entries; a.pilot = o.optBoolean("pilot");
        } catch (Exception unreadable) { return new LayoutAudit(); }
        return a;
    }

    private static Entry entry(JSONObject o, int profileCount) {
        if (o == null) return null;
        Entry e = new Entry(); e.geometry = o.optString("g"); e.states = o.optString("s");
        if (!e.geometry.matches("[0-9a-f]{8}") || e.states.length() != profileCount || !e.states.matches("[qfui-]*")) return null;
        JSONArray fills = o.optJSONArray("fills");
        if (fills != null) for (int i = 0; i < fills.length(); i++) { Fill f = fill(fills.optJSONObject(i)); if (f != null) e.fills.add(f); }
        return e;
    }

    private static Fill fill(JSONObject o) {
        JSONArray valid = o == null ? null : o.optJSONArray("valid");
        if (valid == null) return null;
        Fill f = new Fill(); for (int i = 0; i < valid.length(); i++) f.valid.add(valid.optString(i));
        f.catalog = o.optBoolean("catalog"); f.repeats = Math.max(0, o.optInt("repeats")); f.qualifies = o.optBoolean("qualifies") && f.repeats == 0;
        JSONArray rows = o.optJSONArray("rows");
        if (rows == null) return f.catalog ? f : null;
        f.rows = new String[rows.length()]; for (int i = 0; i < rows.length(); i++) f.rows[i] = rows.optString(i);
        return f;
    }

    /** How many layouts the audit holds an entry for, and whether it is only a pilot run. */
    public int size() { return entries.size(); }
    public boolean pilot() { return pilot; }

    /** A layout's blocks in eight hex digits: FNV-1a over its rows joined by "/", exactly as the audit tool computes it. */
    public static String fingerprint(JSONArray rows) {
        int h = 0x811c9dc5;
        for (int y = 0; y < rows.length(); y++) {
            if (y > 0) h = (h ^ '/') * 16777619;
            String row = rows.optString(y);
            for (int x = 0; x < row.length(); x++) h = (h ^ row.charAt(x)) * 16777619;
        }
        return String.format(Locale.ROOT, "%08x", h);
    }

    /** The profile name for a puzzle's vocabulary settings as 1.0 stores them. */
    public static String profile(boolean familiarOnly, int minScore) { return familiarOnly ? FAMILIAR : minScore == 50 ? CLEAN : BROADER; }

    public static String label(String profile) {
        return CURATED.equals(profile) ? "Curated" : CLEAN.equals(profile) ? "Clean" : BROADER.equals(profile) ? "Broader" : "Familiar";
    }

    /** The entry made for exactly these blocks, or null: an entry for other blocks is stale and is not used. */
    private Entry entry(JSONObject t) {
        Entry e = entries.get(t.optString("id")); JSONArray rows = t.optJSONArray("rows");
        return e != null && rows != null && e.geometry.equals(fingerprint(rows)) ? e : null;
    }

    /** Broader holds every Clean word, so a fill checked for Clean serves it; nothing else is known about Broader. */
    private int column(String profile) { return profiles.indexOf(BROADER.equals(profile) ? CLEAN : profile); }

    /** The first fill valid for the profile (the audit lists the best first) whose rows fit the layout. */
    private static Fill best(Entry e, String name, JSONObject t) {
        for (Fill f : e.fills) if (f.valid.contains(name) && rowsOf(f, t) != null) return f;
        return null;
    }

    /** The state of a layout under a profile, with what a checked fill misses. Never null. */
    public Verdict verdict(JSONObject t, String profile) {
        if (t == null) return UNCHECKED;
        Entry e = entry(t); int column = column(profile);
        if (e == null || column < 0) return !checkedStartersOnly && catalogRows(t) != null && t.optBoolean("fillVerified") ? new Verdict(State.FILLED, "", 0, true) : UNCHECKED;
        char s = e.states.charAt(column); Fill f = best(e, profiles.get(column), t);
        if (s == 'q' || s == 'f') {
            // A state without its fill is not trusted, and the letters are counted here, not read.
            if (f == null) return UNCHECKED;
            String missing = missing(rowsOf(f, t));
            return s == 'q' && f.qualifies && missing.isEmpty() ? QUALIFIED : new Verdict(State.FILLED, missing, f.repeats, false);
        }
        if (f != null || BROADER.equals(profile)) return UNCHECKED;
        return s == 'i' ? IMPOSSIBLE : s == 'u' ? UNFILLED : UNCHECKED;
    }

    /**
     * The fill to suggest when this layout opens under this profile, as one token per square ("." for
     * a block), or null. The best checked fill that agrees with the layout's demonstration letters;
     * failing that, the catalog's reference fill, which the engine then accepts or replaces.
     */
    public String[] starter(JSONObject t, String profile) {
        if (t == null) return null;
        Entry e = entry(t); int column = column(profile);
        if (e != null && column >= 0) for (Fill f : e.fills) {
            if (!f.valid.contains(profiles.get(column))) continue;
            String[] rows = rowsOf(f, t);
            if (rows != null && agrees(rows, t.optJSONArray("manualRows"))) return tokens(rows);
        }
        if (checkedStartersOnly) return null;
        String[] own = catalogRows(t);
        return own == null ? null : tokens(own);
    }

    private static String[] catalogRows(JSONObject t) {
        JSONArray own = t.optJSONArray("referenceSolutionRows"), layout = t.optJSONArray("rows");
        if (own == null || layout == null) return null;
        String[] rows = new String[own.length()]; for (int i = 0; i < rows.length; i++) rows[i] = own.optString(i);
        return fits(rows, layout) ? rows : null;
    }

    /** A fill's rows for this layout, or null when they are missing or do not fit its blocks. */
    private static String[] rowsOf(Fill f, JSONObject t) {
        if (f.catalog) return catalogRows(t);
        JSONArray layout = t.optJSONArray("rows");
        return layout != null && fits(f.rows, layout) ? f.rows : null;
    }

    /** Every open square holds one letter and every block is a block. */
    static boolean fits(String[] rows, JSONArray layout) {
        if (rows == null || rows.length != layout.length()) return false;
        for (int y = 0; y < rows.length; y++) {
            String row = rows[y], blocks = layout.optString(y);
            if (row == null || row.length() != blocks.length()) return false;
            for (int x = 0; x < row.length(); x++) { char c = row.charAt(x); if (blocks.charAt(x) == '#' ? c != '#' : c < 'A' || c > 'Z') return false; }
        }
        return true;
    }

    private static boolean agrees(String[] rows, JSONArray typed) {
        if (typed == null) return true;
        for (int y = 0; y < rows.length && y < typed.length(); y++) {
            String row = typed.optString(y);
            for (int x = 0; x < row.length() && x < rows[y].length(); x++) { char c = row.charAt(x); if (c >= 'A' && c <= 'Z' && rows[y].charAt(x) != c) return false; }
        }
        return true;
    }

    static String missing(String[] rows) {
        boolean[] seen = new boolean[26];
        for (String row : rows) for (int x = 0; x < row.length(); x++) { char c = row.charAt(x); if (c >= 'A' && c <= 'Z') seen[c - 'A'] = true; }
        StringBuilder s = new StringBuilder(); for (int i = 0; i < 26; i++) if (!seen[i]) s.append((char) ('A' + i));
        return s.toString();
    }

    private static String[] tokens(String[] rows) {
        List<String> out = new ArrayList<>();
        for (String row : rows) for (int x = 0; x < row.length(); x++) out.add(row.charAt(x) == '#' ? "." : Character.toString(row.charAt(x)));
        return out.toArray(new String[0]);
    }

    private static String spaced(String letters, String between) {
        StringBuilder s = new StringBuilder(); for (int i = 0; i < letters.length(); i++) { if (i > 0) s.append(between); s.append(letters.charAt(i)); }
        return s.toString();
    }
}
