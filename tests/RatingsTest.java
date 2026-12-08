package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Personal ratings, per-puzzle rejections, the Advanced override and their project migration. */
public final class RatingsTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static Set<String> keys(JSONObject o) { Set<String> k = new TreeSet<>(); java.util.Iterator<String> it = o.keys(); while (it.hasNext()) k.add(it.next()); return k; }
    private static Set<String> strings(JSONArray a) throws Exception { Set<String> s = new TreeSet<>(); for (int i = 0; i < a.length(); i++) s.add(a.getString(i)); return s; }

    public static void main(String[] args) throws Exception {
        // A damaged store fails safe: Excluded beats Discouraged beats Preferred.
        WordRatings r = new WordRatings(Arrays.asList("ice tea", "ALOE", "OREO"), Arrays.asList("aloe", "ESNE"), Arrays.asList("oreo", "x"));
        check(r.rating("OREO") == WordRatings.Rating.EXCLUDED && r.rating("ALOE") == WordRatings.Rating.DISCOURAGED, "Strongest rating wins on load");
        check(r.rating("ICETEA") == WordRatings.Rating.PREFERRED && r.rating("Ice-Tea") == WordRatings.Rating.PREFERRED, "Phrases are normalized");
        check(r.rating("X") == WordRatings.Rating.NEUTRAL && r.size() == 4, "Words shorter than three letters are not stored");
        check(r.set("aloe", WordRatings.Rating.PREFERRED).equals("ALOE") && r.rating("ALOE") == WordRatings.Rating.PREFERRED && !r.discouraged().contains("ALOE"), "A word has exactly one rating");
        r.set("ALOE", WordRatings.Rating.NEUTRAL);
        check(r.rating("ALOE") == WordRatings.Rating.NEUTRAL && r.size() == 3, "Neutral removes a rating");
        boolean refused = false; try { r.set("ab", WordRatings.Rating.EXCLUDED); } catch (IllegalArgumentException expected) { refused = true; }
        check(refused, "Invalid words cannot be rated");

        for (int size : new int[] {15, 21}) {
            // Standard with no Preferred or Discouraged ratings sends exactly the 0.3.0 fields.
            WordRatings standard = new WordRatings(null, null, Arrays.asList("ESNE", "ANOA"));
            Puzzle p = new Puzzle(size); p.minScore = 50; p.familiarOnly = true;
            JSONObject options = standard.engineOptions(p, false);
            check(keys(options).equals(new TreeSet<>(Arrays.asList("banned", "familiarOnly", "minScore"))), "Standard options carry only the 0.3.0 fields");
            check(strings(options.getJSONArray("banned")).equals(new TreeSet<>(Arrays.asList("ANOA", "ESNE"))), "Excluded words are banned");

            // A per-puzzle rejection is banned for this puzzle and never becomes a rating.
            p.rejected.add("OLEO");
            options = standard.engineOptions(p, false);
            check(strings(options.getJSONArray("banned")).contains("OLEO") && standard.rating("OLEO") == WordRatings.Rating.NEUTRAL, "Rejection is local to the puzzle");
            check(standard.engineOptions(new Puzzle(size), false).getJSONArray("banned").length() == 2, "Another puzzle is unaffected by the rejection");

            // Advanced and ratings appear only when used, and banned words are never rated upward.
            WordRatings personal = new WordRatings(Arrays.asList("ICETEA", "OLEO"), Collections.singletonList("ALOE"), Collections.singletonList("ESNE"));
            options = personal.engineOptions(p, true);
            check(options.getBoolean("advanced"), "Advanced flag is sent");
            JSONObject ratings = options.getJSONObject("ratings");
            check(strings(ratings.getJSONArray("preferred")).equals(Collections.singleton("ICETEA")), "A word rejected here is not preferred here");
            check(strings(ratings.getJSONArray("discouraged")).equals(Collections.singleton("ALOE")), "Discouraged words are sent");
            check(!personal.engineOptions(new Puzzle(size), false).has("advanced"), "Advanced is absent when off");

            // Fill method override.
            p.fillMode = "default"; check(!p.advanced(false) && p.advanced(true), "Default follows the app setting");
            p.fillMode = "standard"; check(!p.advanced(true), "Standard override wins");
            p.fillMode = "advanced"; check(p.advanced(false), "Advanced override wins");
            check(Puzzle.fillMode("bogus").equals("default") && Puzzle.fillMode("advanced").equals("advanced"), "Unknown modes fall back to the app setting");
            check(p.copy().fillMode.equals("advanced") && p.copy().rejected.contains("OLEO"), "Copies keep the override and rejections");

            // New projects store no global list, only their own choices.
            Puzzle fresh = new Puzzle(size);
            JSONObject encoded = ProjectStore.encode(fresh);
            check(!encoded.has("banned") && !encoded.has("rejected") && !encoded.has("fillMode") && encoded.getInt("version") == 2, "Untouched projects add no new fields and keep version two");
            Puzzle restored = ProjectStore.decode(new JSONObject(ProjectStore.encode(p).toString()));
            check(restored.fillMode.equals("advanced") && restored.rejected.equals(new HashSet<>(Collections.singleton("OLEO"))) && restored.legacyBans.isEmpty(), "Override and rejections round-trip");
            Puzzle viaIpuz = ProjectStore.importFile(ProjectStore.ipuz(p));
            check(viaIpuz.fillMode.equals("advanced") && viaIpuz.rejected.contains("OLEO"), "IPUZ extension keeps the override and rejections");

            // A 0.3.0 project carried a copy of the global ban list. It is set aside, not applied as rejections.
            JSONObject legacy = ProjectStore.encode(fresh); legacy.put("banned", new JSONArray(Arrays.asList("ESNE", "anoa", "ZZZQ")));
            Puzzle old = ProjectStore.decode(legacy);
            check(old.rejected.isEmpty() && old.legacyBans.equals(new HashSet<>(Arrays.asList("ESNE", "ANOA", "ZZZQ"))) && old.fillMode.equals("default"), "Legacy bans are set aside on decode");
            check(!ProjectStore.encode(old).has("banned"), "Legacy bans are never written back");
            JSONObject embedded = ProjectStore.ipuz(fresh); embedded.getJSONObject("org.crosswordstudio.project").put("banned", new JSONArray(Collections.singletonList("ESNE")));
            embedded.remove("solution");
            check(ProjectStore.importFile(embedded).legacyBans.contains("ESNE"), "Legacy bans inside an IPUZ extension are set aside too");
        }
        System.out.println("Ratings, rejection, Advanced override and migration checks: " + assertions + " assertions passed");
    }
}
