package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;

/** Round-trip checks exercise fixed-versus-suggested preservation and invalid imports. */
public final class ProjectFormatTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        for (int size : new int[] {5, 9, 11, 15, 21}) {
            Puzzle p = new Puzzle(size); p.title = "A constructor’s puzzle"; p.manual[0] = 'S'; p.minScore = 40; p.rejected.add("ESNE");
            String[] cached = new String[size * size]; Arrays.fill(cached, "A"); cached[0] = "S";
            // A serialization-only fixture; vocabulary validity is separately tested by the engine.
            p.setWitness(cached);
            Puzzle restored = ProjectStore.decode(new JSONObject(ProjectStore.encode(p).toString()));
            check(restored.size == size && restored.manualCount() == 1, "Gray suggestions must not become fixed on restore");
            check(restored.suggestion == null && restored.warmSolution != null, "Unverified restored cache stays invisible");
            check(restored.rejected.contains("ESNE") && restored.minScore == 40, "Word preferences preserved");
            check(restored.familiarOnly, "Familiarity preference preserved independently of score");
            check(restored.title.equals(p.title), "Unicode title preserved");
            check(restored.publicationProfile.equals(p.publicationProfile) && restored.pangramMode.equals(p.pangramMode), "Print profile and pangram override survive");
            Puzzle imported = ProjectStore.importFile(ProjectStore.ipuz(p));
            check(imported.manualCount() == 1, "Our IPUZ extension preserves construction state");
            JSONObject externallyEdited = ProjectStore.ipuz(p);
            externallyEdited.getJSONArray("solution").getJSONArray(0).put(1, "Z");
            Puzzle latest = ProjectStore.importFile(externallyEdited);
            check(latest.manual[1] == 'Z' && latest.manualCount() == size * size, "Visible external edits override a stale construction extension");
            JSONObject plain = ProjectStore.ipuz(p); plain.remove("org.crosswordstudio.project");
            Puzzle ordinary = ProjectStore.importFile(plain);
            check(ordinary.manualCount() == size * size, "External completed solution is imported as fixed answers");
            ordinary.manual[1] = ' ';
            check(!ProjectStore.ipuz(ordinary).has("solution"), "Incomplete imported grid never exports an older complete source solution");
            plain.put("clues", new JSONObject().put("Across", new JSONArray().put(new JSONArray().put(1).put("A clue that must survive"))).put("Down", new JSONArray()));
            ordinary = ProjectStore.importFile(plain);
            Puzzle clueRestored = ProjectStore.decode(ProjectStore.encode(ordinary));
            check(ProjectStore.ipuz(clueRestored).getJSONObject("clues").getJSONArray("Across").getJSONArray(0).getString(1).equals("A clue that must survive"), "Unchanged imported clues survive project and IPUZ round trips");
            clueRestored.manual[1] = 'Z';
            boolean safeRefusal = false;
            try { ProjectStore.ipuz(clueRestored); } catch (IllegalArgumentException ex) { safeRefusal = true; }
            check(safeRefusal && ProjectStore.encode(clueRestored).has("importedIpuz"), "Changed clue-bearing export is restricted without losing source clues");
            plain.getJSONArray("solution").getJSONArray(0).put(1, 0);
            check(ProjectStore.importFile(plain).manualCount() == size * size - 1, "Partial external IPUZ accepts a blank solution cell");
            p.suggestion = null; p.warmSolution = null;
            JSONObject partial = ProjectStore.ipuz(p);
            check(!partial.has("solution"), "Partial project never fabricates a finished IPUZ solution");
            JSONObject broken = ProjectStore.encode(p); broken.put("size", 13);
            boolean rejected = false; try { ProjectStore.decode(broken); } catch (IllegalArgumentException ex) { rejected = true; }
            check(rejected, "Unsupported imported size rejected before replacing current puzzle");
            broken = ProjectStore.encode(p); broken.getJSONArray("cells").put(0, "<script>");
            rejected = false; try { ProjectStore.decode(broken); } catch (IllegalArgumentException ex) { rejected = true; }
            check(rejected, "Invalid imported cells rejected");
            broken = ProjectStore.encode(p); broken.put("cachedSolution", new JSONArray().put("S"));
            check(ProjectStore.decode(broken).warmSolution == null, "Wrong-size cached witness ignored");
        }
        System.out.println("PASS: " + assertions + " project and IPUZ regression checks, all five sizes.");
    }
}
