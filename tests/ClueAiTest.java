package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;

/** Regression checks for clue provenance, remote-input boundaries, and data-preserving theme proposals. */
public final class ClueAiTest {
    private static int checks;
    private interface Checked { void run() throws Exception; }
    private static void check(boolean valid, String message) { checks++; if (!valid) throw new AssertionError(message); }
    private static void rejects(Checked action, String message) throws Exception { boolean rejected = false; try { action.run(); } catch (Exception expected) { rejected = true; } check(rejected, message); }
    private static JSONObject example() throws Exception {
        JSONArray entries = new JSONArray()
            .put(new JSONObject().put("answer", "ALPHABETSOUP").put("explanation", "Letters in a familiar phrase.").put("revealer", false))
            .put(new JSONObject().put("answer", "MIXEDLETTERS").put("explanation", "Proposed wordplay revealer.").put("revealer", true));
        return new JSONObject().put("summary", "An idea to review.").put("ideas", new JSONArray().put(new JSONObject().put("title", "Letter play").put("mechanism", "Explore familiar letter phrases.").put("entries", entries).put("concerns", new JSONArray().put("Review consistency before placing."))));
    }
    public static void main(String[] args) throws Exception {
        check(ReferenceTools.sameWording("A writer’s desk?", "A WRITER'S DESK"), "Wording comparison normalizes case, apostrophes and punctuation");
        check(!ReferenceTools.sameWording("", ""), "Empty drafts are never reported as original or matching");
        check(!ReferenceTools.sameWording("Ocean current", "Current ocean"), "Wording order matters for exact comparisons");
        check(ReferenceTools.similarity("A garden filled with flowers", "A garden filled with roses") >= .6, "Substantially overlapping wording receives a review hint");
        check(ReferenceTools.similarity("Flower garden", "Flower bed") == 0, "Very short clues avoid weak overlap warnings");
        List<ReferenceTools.ClueRow> rows = ReferenceTools.parse("[{\"c\":\"A synthetic clue\",\"n\":true,\"f\":2,\"y\":2020},{\"c\":\"A synthetic clue\",\"n\":true,\"f\":2,\"y\":2020},{\"c\":4,\"n\":true,\"y\":2020},{\"c\":\"Another synthetic clue\",\"n\":false,\"f\":1,\"y\":2021}]");
        check(rows.size() == 2 && rows.get(0).nyt && !rows.get(1).nyt, "Reference parser preserves NYT flags while rejecting malformed and duplicate rows");
        rejects(() -> ReferenceTools.parse("{\"clues\":[]}"), "Wrong reference response shape rejected");

        for (int size : new int[] {15,21}) {
            Puzzle p = new Puzzle(size); Puzzle.Entry entry = p.entries().get(0);
            for (int cell : entry.cells) p.setManualToken(cell, "A");
            p.setClue(entry, "Synthetic test clue", p.displayedWord(entry)); p.clue(entry).source = "https://example.test/source";
            check(!p.clueNeedsReview(entry), "Fresh clue matches its answer");
            p.setManualToken(entry.cells[0], "B"); check(p.clueNeedsReview(entry), "Changing an answer marks its clue for review");
            p.setClue(entry, "Edited synthetic clue", p.clue(entry).answer);
            check(p.clueNeedsReview(entry), "Editing the clue does not silently approve the changed answer");
            check(p.clue(entry).source.equals("https://example.test/source"), "Editing preserves factual source notes");
            Puzzle copied = p.copy(); copied.clue(entry).source = "Other source";
            check(p.clue(entry).source.equals("https://example.test/source"), "Undo copies do not alias clue source records");
            String key = entry.key(); p.symmetry = false; p.setBlock(entry.cells[2], true);
            check(p.clues.containsKey(key), "Earlier layout clue survives as a retained draft");
            check(p.entries().stream().noneMatch(e -> e.key().equals(key)), "Changed topology does not silently transfer old clues by number");
            p = new Puzzle(size); p.title = "Private title"; p.email = "private@example.test"; p.themeDescription = "Letter play";
            p.themeWords.add(new Puzzle.ThemeWord("ALPHABETSOUP", false));
            JSONObject body = ThemeAssistant.requestBody(p, "Propose a coherent theme", false);
            check(body.getString("task").equals("crossword-themes") && body.getBoolean("consent"), "Theme request explicitly scopes and consents to AI task");
            check(!body.toString().contains("private@example.test") && !body.toString().contains("Private title"), "AI request excludes submission contact information and title");
            check(new JSONObject(body.getString("context")).getInt("gridSize") == size, "AI receives the actual supported grid size");
            ThemeAssistant.ThemeResult ideas = ThemeAssistant.parseResult(example(), size);
            check(ideas.ideas.size() == 1 && ideas.ideas.get(0).words.get(1).revealer, "Theme output preserves the explicit revealer");
        }
        JSONObject unknown = example(); unknown.put("grid", new JSONArray()); rejects(() -> ThemeAssistant.parseResult(unknown, 15), "AI output cannot supply a grid or unknown fields");
        JSONObject duplicate = example(); JSONArray de = duplicate.getJSONArray("ideas").getJSONObject(0).getJSONArray("entries"); de.getJSONObject(1).put("answer", "ALPHABETSOUP"); rejects(() -> ThemeAssistant.parseResult(duplicate, 15), "Duplicate theme answers rejected");
        JSONObject noReveal = example(); noReveal.getJSONArray("ideas").getJSONObject(0).getJSONArray("entries").getJSONObject(1).put("revealer", false); rejects(() -> ThemeAssistant.parseResult(noReveal, 15), "A theme must identify one revealer");
        JSONObject longWord = example(); longWord.getJSONArray("ideas").getJSONObject(0).getJSONArray("entries").getJSONObject(0).put("answer", "ABCDEFGHIJKLMNOP"); rejects(() -> ThemeAssistant.parseResult(longWord, 15), "Overlength entries rejected for 15x15");
        check(ThemeAssistant.parseResult(longWord, 21).ideas.size() == 1, "A 16-letter entry is accepted for 21x21");
        JSONObject wrongType = example(); wrongType.getJSONArray("ideas").getJSONObject(0).getJSONArray("entries").getJSONObject(1).put("revealer", "true"); rejects(() -> ThemeAssistant.parseResult(wrongType, 15), "Revealer string coercion rejected");
        check(ThemeAssistant.validateEndpoint(ThemeAssistant.DEFAULT_ENDPOINT).equals(ThemeAssistant.DEFAULT_ENDPOINT), "Default managed endpoint accepted");
        Puzzle raw = new Puzzle(15); raw.themeWords.add(new Puzzle.ThemeWord("Silver lining", false)); raw.revealerPosition = "center";
        JSONObject normalized = new JSONObject(ThemeAssistant.requestBody(raw, "Critique this theme", true, 21).getString("context"));
        check(normalized.getInt("gridSize") == 21 && normalized.getJSONArray("entries").getJSONObject(0).getString("answer").equals("SILVERLINING"), "AI uses the selected target size and normalizes manually entered phrases");
        check(normalized.getString("revealerPosition").equals("middle"), "Center placement maps to the managed AI contract");
        raw.revealerPosition = "bottomRight";
        check(new JSONObject(ThemeAssistant.requestBody(raw, "Critique this theme", true).getString("context")).getString("revealerPosition").equals("bottom-right"), "Bottom-right placement maps to the managed AI contract");
        for (String url : new String[] {"http://example.test/api/assist", "https://token@example.test/api/assist", "https://example.test/api/assist?token=secret", "https://example.test/api/arcade-setup", "https://example.test/api/assist#fragment"}) rejects(() -> ThemeAssistant.validateEndpoint(url), "Unsafe or incompatible gateway endpoint rejected");
        System.out.println("PASS: " + checks + " clue and theme AI contract checks.");
    }
}
