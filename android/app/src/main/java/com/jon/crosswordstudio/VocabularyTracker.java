package com.jon.crosswordstudio;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Optional, local filler-reuse tracking across Jon's own saved puzzles (off by default). Each saved
 * puzzle contributes its automatically filled answers once, whatever how often it autosaves; typed
 * answers and theme answers are never counted. An answer used in at least the threshold number of
 * other saved puzzles becomes a mild preference against reuse in automatic fill, never an exclusion
 * and never a change to word ratings. Nothing leaves the device.
 */
public final class VocabularyTracker {
    /** Puzzle id to its counted answers, as last saved. */
    private final Map<String, Set<String>> index = new TreeMap<>();

    /** The answers a puzzle contributes: automatic (not fully typed) complete answers, minus theme answers. */
    public static Set<String> contribution(Puzzle p) {
        Set<String> out = new TreeSet<>();
        if (p.vocabularyOptOut) return out;
        Set<String> theme = new HashSet<>(); for (Puzzle.ThemeWord w : p.themeWords) theme.add(Puzzle.normalizeWord(w.answer));
        for (Puzzle.Entry e : p.entries()) {
            boolean automatic = false; for (int i : e.cells) if (p.manual[i] == ' ') automatic = true;
            String word = p.displayedWord(e);
            if (word.contains(" ") || word.length() < 3 || theme.contains(word)) continue;
            if (automatic || p.acceptedWords.contains(word)) out.add(word);
        }
        return out;
    }

    public void record(Puzzle p) { Set<String> words = contribution(p); if (words.isEmpty()) index.remove(p.id); else index.put(p.id, words); }
    public void forget(String id) { index.remove(id); }
    public void clear() { index.clear(); }
    public boolean isEmpty() { return index.isEmpty(); }
    public int puzzles() { return index.size(); }

    /** Drops puzzles that are no longer saved (deleted or replaced). */
    public void retain(Collection<String> savedIds) { index.keySet().retainAll(new HashSet<>(savedIds)); }

    /** Distinct other saved puzzles using each answer. */
    public Map<String, Integer> counts(String excludeId) {
        Map<String, Integer> counts = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : index.entrySet()) if (!e.getKey().equals(excludeId)) for (String w : e.getValue()) counts.merge(w, 1, Integer::sum);
        return counts;
    }

    /** Answers used in at least threshold other saved puzzles; empty for a puzzle that opted out. */
    public Set<String> overused(Puzzle p, int threshold) {
        Set<String> out = new TreeSet<>();
        if (p.vocabularyOptOut) return out;
        for (Map.Entry<String, Integer> e : counts(p.id).entrySet()) if (e.getValue() >= threshold) out.add(e.getKey());
        return out;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try { for (Map.Entry<String, Set<String>> e : index.entrySet()) o.put(e.getKey(), new JSONArray(e.getValue())); }
        catch (Exception impossible) { throw new IllegalStateException(impossible); }
        return o;
    }

    public static VocabularyTracker fromJson(JSONObject o) {
        VocabularyTracker t = new VocabularyTracker();
        if (o == null) return t;
        Iterator<String> keys = o.keys();
        while (keys.hasNext() && t.index.size() < 5000) {
            String id = keys.next(); JSONArray a = o.optJSONArray(id); if (a == null) continue;
            Set<String> words = new TreeSet<>();
            for (int i = 0; i < a.length() && i < 400; i++) { String w = Puzzle.normalizeWord(a.optString(i)); if (w.length() >= 3 && w.length() <= 21) words.add(w); }
            if (!words.isEmpty()) t.index.put(id, words);
        }
        return t;
    }
}
