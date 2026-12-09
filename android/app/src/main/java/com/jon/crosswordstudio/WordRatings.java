package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * One global list of personal word ratings. It always applies to automatic fill and
 * never to answers the constructor types. Excluded answers are never filled
 * automatically; Discouraged answers are used only when nothing else completes the
 * grid; Preferred answers are tried first. A word rejected in one puzzle is stored on
 * that puzzle and never becomes a rating here on its own.
 */
public final class WordRatings {
    public enum Rating { PREFERRED, NEUTRAL, DISCOURAGED, EXCLUDED }

    private final Set<String> preferred = new TreeSet<>(), discouraged = new TreeSet<>(), excluded = new TreeSet<>();

    public WordRatings(Collection<String> preferred, Collection<String> discouraged, Collection<String> excluded) {
        // Excluded wins over Discouraged, which wins over Preferred, so a damaged store fails safe.
        if (excluded != null) for (String word : excluded) add(this.excluded, word);
        if (discouraged != null) for (String word : discouraged) if (!this.excluded.contains(Puzzle.normalizeWord(word))) add(this.discouraged, word);
        if (preferred != null) for (String word : preferred) {
            String w = Puzzle.normalizeWord(word);
            if (!this.excluded.contains(w) && !this.discouraged.contains(w)) add(this.preferred, w);
        }
    }

    private static void add(Set<String> target, String word) {
        String w = Puzzle.normalizeWord(word == null ? "" : word);
        if (valid(w)) target.add(w);
    }

    public static boolean valid(String word) { return word != null && word.length() >= 3 && word.length() <= 21 && word.matches("[A-Z]+"); }

    public Rating rating(String word) {
        String w = Puzzle.normalizeWord(word);
        if (excluded.contains(w)) return Rating.EXCLUDED;
        if (discouraged.contains(w)) return Rating.DISCOURAGED;
        if (preferred.contains(w)) return Rating.PREFERRED;
        return Rating.NEUTRAL;
    }

    /** Returns the normalized word, or throws if it cannot be rated. */
    public String set(String word, Rating rating) {
        String w = Puzzle.normalizeWord(word == null ? "" : word);
        if (!valid(w)) throw new IllegalArgumentException("Enter a word or phrase with 3 to 21 letters.");
        preferred.remove(w); discouraged.remove(w); excluded.remove(w);
        if (rating == Rating.PREFERRED) preferred.add(w);
        else if (rating == Rating.DISCOURAGED) discouraged.add(w);
        else if (rating == Rating.EXCLUDED) excluded.add(w);
        return w;
    }

    public Set<String> preferred() { return new LinkedHashSet<>(preferred); }
    public Set<String> discouraged() { return new LinkedHashSet<>(discouraged); }
    public Set<String> excluded() { return new LinkedHashSet<>(excluded); }
    public int size() { return preferred.size() + discouraged.size() + excluded.size(); }

    public static String label(Rating rating) {
        switch (rating) {
            case PREFERRED: return "Preferred";
            case DISCOURAGED: return "Discouraged";
            case EXCLUDED: return "Excluded";
            default: return "Neutral";
        }
    }

    /**
     * The fill options sent with every automatic search. With Advanced off and no
     * Preferred or Discouraged ratings the command carries exactly the 0.3.0 fields, so
     * Standard fill runs unchanged. A puzzle on the Curated vocabulary adds "profile": "curated".
     * The exclusions are the Excluded ratings, this puzzle's saved exclusions and the words declined
     * with Delete word in this session; the three stay separate everywhere else.
     */
    public JSONObject engineOptions(Puzzle p, boolean advanced) throws Exception {
        Set<String> banned = new TreeSet<>(excluded);
        for (String word : p.rejected) { String w = Puzzle.normalizeWord(word); if (valid(w)) banned.add(w); }
        for (String word : p.declined) { String w = Puzzle.normalizeWord(word); if (valid(w)) banned.add(w); }
        JSONObject options = new JSONObject().put("minScore", p.minScore).put("banned", new JSONArray(banned)).put("familiarOnly", p.familiarOnly);
        if (p.curated) options.put("profile", Puzzle.CURATED);
        if (advanced) options.put("advanced", true);
        Set<String> up = new TreeSet<>(preferred), down = new TreeSet<>(discouraged);
        up.removeAll(banned); down.removeAll(banned);
        if (!up.isEmpty() || !down.isEmpty()) options.put("ratings", new JSONObject().put("preferred", new JSONArray(up)).put("discouraged", new JSONArray(down)));
        return options;
    }
}
