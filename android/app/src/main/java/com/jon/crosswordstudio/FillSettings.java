package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Global fill defaults and this-puzzle overrides. Pure Java over a snapshot of the app's
 * SharedPreferences ("studio"), so host tests exercise the same migration rules as the app.
 *
 * Four independent controls: vocabulary scoring (Standard or Advanced), search intensity
 * (Quick, Balanced or Best quality), and two personal editorial policies (pangram and
 * repetition), each Off, Prefer or Require. A key that was never stored takes the 1.0 default;
 * a stored value is an explicit choice and is kept exactly.
 */
public final class FillSettings {
    public static final String OFF = "off", PREFER = "prefer", REQUIRE = "require";
    public static final String QUICK = "quick", BALANCED = "balanced", BEST = "best";
    /** Deep search is an explicit action on the grid, never a stored intensity for background fill. */
    public static final String DEEP = "deep";
    public static final String DEFAULT_RARE = "JKQVXZ";

    /** Absent in 0.4.x unless the constructor changed it; 1.0 makes Advanced the default. */
    public boolean advanced = true;
    public String pangram = REQUIRE, duplication = REQUIRE, intensity = BALANCED;
    public String rareLetters = DEFAULT_RARE;
    public int rareTarget = 2;
    public boolean doublePangram;
    public int quickSeconds = 20, balancedSeconds = 30, bestSeconds = 60;
    public boolean repairHighlight, keyboardAtStart = true;
    public boolean vocabularyTracking;
    public int vocabularyThreshold = 3;

    public static FillSettings from(Map<String, ?> prefs) {
        FillSettings s = new FillSettings();
        if (prefs == null) return s;
        Object advanced = prefs.get("advancedFill");
        if (advanced instanceof Boolean) s.advanced = (Boolean) advanced;
        s.pangram = level(string(prefs, "pangramPolicy"), REQUIRE);
        s.duplication = level(string(prefs, "duplicationPolicy"), REQUIRE);
        s.intensity = intensity(string(prefs, "searchIntensity"), BALANCED);
        s.rareLetters = letters(string(prefs, "rareLetters"));
        s.rareTarget = clamp(integer(prefs, "rareTarget", 2), 1, 3);
        s.doublePangram = bool(prefs, "doublePangram", false);
        s.quickSeconds = seconds(integer(prefs, "quickSeconds", 20), 20);
        s.balancedSeconds = seconds(integer(prefs, "balancedSeconds", 30), 30);
        s.bestSeconds = seconds(integer(prefs, "bestSeconds", 60), 60);
        // 0.4.1 stored "repairAutoOffer"; it now only highlights the Repair button, never opens anything.
        s.repairHighlight = bool(prefs, "repairAutoOffer", false);
        s.keyboardAtStart = bool(prefs, "keyboardAtStart", true);
        s.vocabularyTracking = bool(prefs, "vocabularyTracking", false);
        s.vocabularyThreshold = clamp(integer(prefs, "vocabularyThreshold", 3), 2, 10);
        return s;
    }

    public static String level(String value, String fallback) {
        return OFF.equals(value) || PREFER.equals(value) || REQUIRE.equals(value) ? value : fallback;
    }
    public static String intensity(String value, String fallback) {
        return QUICK.equals(value) || BALANCED.equals(value) || BEST.equals(value) ? value : fallback;
    }
    /** A per-puzzle choice: "default" follows the setting for all puzzles. */
    public static String override(String value, boolean intensity) {
        if (value == null) return "default";
        return intensity ? (intensity(value, null) == null ? "default" : value) : (level(value, null) == null ? "default" : value);
    }
    public static String letters(String value) {
        if (value == null) return DEFAULT_RARE;
        TreeSet<Character> set = new TreeSet<>();
        for (char c : value.toUpperCase(Locale.ROOT).toCharArray()) if (c >= 'A' && c <= 'Z') set.add(c);
        if (set.isEmpty()) return DEFAULT_RARE;
        StringBuilder out = new StringBuilder(); for (char c : set) out.append(c); return out.toString();
    }
    public static int seconds(int value, int fallback) {
        return value == 10 || value == 20 || value == 30 || value == 45 || value == 60 || value == 90 || value == 120 ? value : fallback;
    }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private static String string(Map<String, ?> m, String k) { Object v = m.get(k); return v instanceof String ? (String) v : null; }
    private static boolean bool(Map<String, ?> m, String k, boolean d) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : d; }
    private static int integer(Map<String, ?> m, String k, int d) { Object v = m.get(k); return v instanceof Integer ? (Integer) v : d; }

    /** The effective choices for one puzzle. */
    public static final class Resolved {
        public boolean advanced;
        public String pangram, duplication, intensity, rareLetters;
        public int rareTarget, budgetSeconds;
        public boolean doublePangram;
        /** True when nothing new is active: the engine then runs exactly the 0.4.1 path. */
        public boolean legacy() { return OFF.equals(pangram) && OFF.equals(duplication) && BALANCED.equals(intensity); }
        public boolean policiesOff() { return OFF.equals(pangram) && OFF.equals(duplication); }
        public String summary() {
            StringBuilder s = new StringBuilder(advanced ? "Advanced" : "Standard");
            s.append(" · ").append(intensityLabel(intensity));
            if (REQUIRE.equals(pangram)) s.append(" · pangram required"); else if (PREFER.equals(pangram)) s.append(" · pangram preferred");
            if (REQUIRE.equals(duplication)) s.append(" · no repeats"); else if (PREFER.equals(duplication)) s.append(" · few repeats");
            return s.toString();
        }
    }

    public Resolved resolve(Puzzle p) {
        Resolved r = new Resolved();
        r.advanced = p.advanced(advanced);
        r.pangram = "default".equals(p.pangramMode) ? pangram : level(p.pangramMode, pangram);
        r.duplication = "default".equals(p.duplicationMode) ? duplication : level(p.duplicationMode, duplication);
        r.intensity = "default".equals(p.intensityMode) ? intensity : intensity(p.intensityMode, intensity);
        r.rareLetters = rareLetters; r.rareTarget = rareTarget; r.doublePangram = doublePangram;
        r.budgetSeconds = QUICK.equals(r.intensity) ? quickSeconds : BEST.equals(r.intensity) ? bestSeconds : balancedSeconds;
        return r;
    }

    /**
     * Engine options: vocabulary, exclusions, ratings and Advanced from {@link WordRatings}, plus
     * a "policy" object only when a new control is active. Every request that carries a policy runs
     * the 1.1 solver ("solver": 2). With pangram and repetition Off and Balanced intensity (the
     * Legacy / fast path) there is no policy and no solver field: the options are exactly the
     * 0.4.1 options and the earlier search runs.
     */
    public JSONObject engineOptions(Puzzle p, WordRatings ratings) throws Exception {
        Resolved r = resolve(p);
        JSONObject options = ratings.engineOptions(p, r.advanced);
        if (!r.legacy()) options.put("policy", policy(p, r)).put("solver", 2);
        return options;
    }

    /** Deep search allowance: 180 seconds on a 15 x 15 grid, 300 seconds on a 21 x 21 grid. */
    public static int deepSeconds(int size) { return size > 15 ? 300 : 180; }

    /**
     * Options for the explicit Deep search: this puzzle's vocabulary and requirement levels with
     * intensity deep and the Deep allowance, always on the 1.1 solver.
     */
    public JSONObject deepOptions(Puzzle p, WordRatings ratings) throws Exception {
        Resolved r = resolve(p);
        JSONObject options = ratings.engineOptions(p, r.advanced);
        options.put("policy", policy(p, r).put("intensity", DEEP).put("budgetMs", deepSeconds(p.size) * 1000L)).put("solver", 2);
        return options;
    }

    public static JSONObject policy(Puzzle p, Resolved r) throws Exception {
        JSONObject policy = new JSONObject().put("pangram", r.pangram).put("duplication", r.duplication)
            .put("intensity", r.intensity).put("rareLetters", r.rareLetters).put("rareTarget", r.rareTarget)
            .put("budgetMs", r.budgetSeconds * 1000L);
        if (r.doublePangram) policy.put("doublePangram", true);
        if (!p.allowedRepeats.isEmpty()) policy.put("allowedRepeats", new JSONArray(p.allowedRepeats));
        if (!p.overused.isEmpty()) policy.put("overused", new JSONArray(p.overused));
        return policy;
    }

    public static String levelLabel(String level) {
        return REQUIRE.equals(level) ? "Require" : PREFER.equals(level) ? "Prefer" : "Off";
    }
    public static String intensityLabel(String intensity) {
        return QUICK.equals(intensity) ? "Quick" : BEST.equals(intensity) ? "Best quality" : "Balanced";
    }
}
