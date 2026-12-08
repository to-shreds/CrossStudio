package com.jon.crosswordstudio;

import org.json.JSONObject;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

/** 1.0 settings: Advanced default migration, explicit choices, puzzle overrides and the legacy path. */
public final class FillSettingsTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static TreeSet<String> keys(JSONObject o) { TreeSet<String> k = new TreeSet<>(); java.util.Iterator<String> it = o.keys(); while (it.hasNext()) k.add(it.next()); return k; }

    public static void main(String[] args) throws Exception {
        WordRatings ratings = new WordRatings(null, null, Arrays.asList("ESNE"));
        for (int size : new int[] {15, 21}) {
            // Fresh install: nothing stored, so every 1.0 default applies.
            FillSettings fresh = FillSettings.from(new HashMap<String, Object>());
            Puzzle p = new Puzzle(size);
            FillSettings.Resolved r = fresh.resolve(p);
            check(r.advanced, "A clean install uses Advanced fill");
            check(FillSettings.REQUIRE.equals(r.pangram) && FillSettings.REQUIRE.equals(r.duplication) && FillSettings.BALANCED.equals(r.intensity), "Pangram and repetition are required by default with Balanced search");
            JSONObject options = fresh.engineOptions(p, ratings);
            check(options.optBoolean("advanced") && options.has("policy"), "Default options carry Advanced and the policy");
            JSONObject policy = options.getJSONObject("policy");
            check(policy.getString("pangram").equals("require") && policy.getString("duplication").equals("require") && policy.getString("rareLetters").equals("JKQVXZ") && policy.getInt("rareTarget") == 2, "Default policy values");
            check(policy.getLong("budgetMs") == 30000, "Balanced allowance defaults to 30 s");

            // Upgrade from 0.4.x without an explicit choice: the old implicit Standard default is not a choice.
            Map<String, Object> upgraded = new HashMap<>(); upgraded.put("defaultBansAdded", true); upgraded.put("repairAutoOffer", true); upgraded.put("repairBudget", 40);
            FillSettings u = FillSettings.from(upgraded);
            check(u.resolve(p).advanced, "An upgrade with no stored fill choice uses Advanced");
            check(u.repairHighlight, "The 0.4.1 auto-offer choice becomes the Repair highlight");

            // An explicit Standard choice stored by 0.4.x is kept, in both directions.
            Map<String, Object> standard = new HashMap<>(); standard.put("advancedFill", false);
            check(!FillSettings.from(standard).resolve(p).advanced, "An explicit Standard choice is preserved");
            Map<String, Object> adv = new HashMap<>(); adv.put("advancedFill", true);
            check(FillSettings.from(adv).resolve(p).advanced, "An explicit Advanced choice is preserved");

            // Per-puzzle overrides win in both directions and survive the project format.
            p.fillMode = "standard"; check(!fresh.resolve(p).advanced, "Always Standard here overrides the Advanced default");
            p.fillMode = "advanced"; check(FillSettings.from(standard).resolve(p).advanced, "Always Advanced here overrides a Standard default");
            p.fillMode = "default"; p.pangramMode = "off"; p.duplicationMode = "prefer"; p.intensityMode = "best";
            p.allowedRepeats.add("SET"); p.waivers.add("pangram"); p.acceptedWords.add("OREO");
            r = fresh.resolve(p);
            check(r.pangram.equals("off") && r.duplication.equals("prefer") && r.intensity.equals("best") && r.budgetSeconds == 60, "Puzzle overrides resolve");
            Puzzle back = ProjectStore.decode(new JSONObject(ProjectStore.encode(p).toString()));
            check(back.pangramMode.equals("off") && back.duplicationMode.equals("prefer") && back.intensityMode.equals("best"), "Overrides round-trip through the project file");
            check(back.allowedRepeats.contains("SET") && back.waivers.contains("pangram") && back.acceptedWords.contains("OREO"), "Allowed repeats, waivers and accepted words round-trip");
            check(back.copy().allowedRepeats.contains("SET") && back.copy().intensityMode.equals("best"), "Copies keep the overrides");
            JSONObject policy2 = fresh.engineOptions(p, ratings).getJSONObject("policy");
            check(policy2.getJSONArray("allowedRepeats").getString(0).equals("SET"), "Allowed repeats reach the engine");

            // A project without the new fields reads as "follow all puzzles" and writes none of them.
            Puzzle plain = new Puzzle(size);
            JSONObject encoded = ProjectStore.encode(plain);
            for (String k : new String[] { "pangramMode", "duplicationMode", "intensityMode", "allowedRepeats", "waivers", "acceptedWords" }) check(!encoded.has(k), "Unused 1.0 field is not written: " + k);
            Puzzle decoded = ProjectStore.decode(encoded);
            check(decoded.pangramMode.equals("default") && decoded.intensityMode.equals("default"), "Old projects follow the global settings");
            JSONObject damaged = ProjectStore.encode(plain).put("pangramMode", "always").put("intensityMode", "turbo");
            Puzzle safe = ProjectStore.decode(damaged);
            check(safe.pangramMode.equals("default") && safe.intensityMode.equals("default"), "Unknown override values fall back to following the setting");

            // Legacy / fast: Standard, both policies off and Balanced send exactly the 0.4.1 command.
            Map<String, Object> legacy = new HashMap<>(); legacy.put("advancedFill", false); legacy.put("pangramPolicy", "off"); legacy.put("duplicationPolicy", "off"); legacy.put("searchIntensity", "balanced");
            FillSettings l = FillSettings.from(legacy);
            check(l.resolve(plain).legacy(), "Legacy configuration is recognized");
            check(keys(l.engineOptions(plain, ratings)).equals(new TreeSet<>(Arrays.asList("banned", "familiarOnly", "minScore"))), "Legacy options carry only the 0.3.0 fields");
            check(keys(l.engineOptions(plain, ratings)).equals(keys(ratings.engineOptions(plain, false))), "Legacy options equal the 0.4.1 options");
            // Quick with policies off is not legacy: it stops at the first fill.
            plain.intensityMode = "quick";
            check(!l.resolve(plain).legacy() && l.engineOptions(plain, ratings).getJSONObject("policy").getString("intensity").equals("quick"), "Quick sends a policy even with requirements off");

            // Damaged values fail safe to the defaults.
            Map<String, Object> bad = new HashMap<>(); bad.put("pangramPolicy", "maybe"); bad.put("searchIntensity", 5); bad.put("rareLetters", "j-q!"); bad.put("quickSeconds", 7); bad.put("advancedFill", "yes");
            FillSettings b = FillSettings.from(bad);
            check(b.pangram.equals("require") && b.intensity.equals("balanced") && b.rareLetters.equals("JQ") && b.quickSeconds == 20 && b.advanced, "Damaged settings fall back safely");
        }
        System.out.println("FillSettingsTest passed " + assertions + " assertions");
    }
}
