package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Required words: the model (RequiredWords), the puzzle fields, saving, and the list in every fill
 * request. Part one needs no engine. Part two runs the scenes of the Required Words screen with
 * the app's own request code against answers of the real engine: tests/RequiredEngineCheck.java
 * runs the same scenes live (production word list, embedded V8) and records the exchange in
 * tests/fixtures/required/exchange-15.json, which is replayed here. A request that differs from
 * the recorded one fails the replay.
 */
public final class RequiredWordsTest {
    static int assertions;
    static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }

    /** The engine as the Required Words screen and the construction screen meet it. */
    interface Engine extends FillFlowTest.Engine {
        /** requiredCheck: reads a list against a grid; starts nothing. */
        JSONObject check(JSONObject command) throws Exception;
        /**
         * Every answer of one required-word search, in order (requiredStart, then requiredStep).
         * stopAfterSteps: the constructor pressed Cancel after that many steps; 0 lets it end.
         */
        List<JSONObject> plan(JSONObject command, int stopAfterSteps) throws Exception;
    }

    interface Log { void line(String text); }

    static final int[] RANGE = { 68, 78 };

    /**
     * The Required Words screen without its views: what RequiredWordsScreen and MainActivity do
     * with the model, line for line. A change there is repeated here.
     */
    static final class Bench {
        final Engine engine; final FillSettings settings; final WordRatings ratings; final JSONArray catalog;
        Puzzle p; final EditHistory edits = new EditHistory();
        JSONObject sent; RequiredWords.Check check; RequiredWords.Snapshot last;
        Bench(Engine engine, FillSettings settings, WordRatings ratings, Puzzle p, JSONArray catalog) { this.engine = engine; this.settings = settings; this.ratings = ratings; this.p = p; this.catalog = catalog; }
        JSONObject options() throws Exception { return settings.engineOptions(p, ratings); }
        /** The list was edited: saved at once, then read by the engine. */
        RequiredWords.Check type(String text) throws Exception {
            RequiredWords.edit(p, text);
            sent = RequiredWords.command(p, options(), RequiredWords.Search.anywhere(), catalog, RANGE);
            check = RequiredWords.check(engine.check(sent));
            RequiredWords.accept(p, text, check);
            return check;
        }
        /** One of the search buttons. */
        RequiredWords.Snapshot search(RequiredWords.Search search, int stopAfterSteps) throws Exception {
            RequiredWords.Basis basis = new RequiredWords.Basis(p);
            sent = RequiredWords.command(p, options(), search, catalog, RANGE);
            RequiredWords.Snapshot snap = null;
            for (JSONObject answer : engine.plan(sent, stopAfterSteps)) snap = RequiredWords.snapshot(answer, basis);
            if (stopAfterSteps > 0) snap = snap.stopped();
            return last = snap;
        }
        /** Apply: one Undo step, then the fill. */
        int apply(RequiredWords.Result r) {
            Puzzle next = p.copy();
            int replaced = RequiredWords.apply(next, r, p.requiredOptions.lockOnApply);
            edits.remember(p); p = next;
            return replaced;
        }
        boolean undo(boolean forward) { Puzzle previous = edits.restore(p, forward); if (previous == null) return false; p = previous; return true; }
    }

    static String words(Puzzle p) { StringBuilder s = new StringBuilder(); for (RequiredWords.Word w : p.required) s.append(s.length() > 0 ? " " : "").append(w.word()); return s.toString(); }
    static String[] strings(JSONArray a) { return LockModelTest.strings(a); }
    static Puzzle.Entry entry(Puzzle p, int number, boolean across) { for (Puzzle.Entry e : p.entries()) if (e.number == number && e.across == across) return e; return null; }
    static void type(Puzzle p, Puzzle.Entry e, String word) { LockModelTest.type(p, e, word); }

    /** Checked apart from the model: every word of the list is a whole answer of the result's own grid, where the result says. */
    static boolean holdsAll(Puzzle p, RequiredWords.Result r) {
        Puzzle grid = new Puzzle(r.width);
        for (int i = 0; i < r.cells.length; i++) grid.blocks[i] = ".".equals(r.cells[i]);
        for (RequiredWords.Word w : p.required) {
            RequiredWords.Placement at = r.placement(w.word());
            if (at == null || at.cells.length != w.tokens.length) return false;
            Puzzle.Entry e = grid.entryAt(at.cells[0], at.across);
            if (e == null || !Arrays.equals(e.cells, at.cells) || e.number != at.number) return false;
            for (int k = 0; k < at.cells.length; k++) if (!w.tokens[k].equals(r.solution[at.cells[k]])) return false;
            if (!w.allows(e)) return false;
        }
        return r.placements.size() == p.required.size();
    }
    static boolean distinct(List<RequiredWords.Result> results) {
        Set<String> seen = new HashSet<>();
        for (RequiredWords.Result r : results) if (!seen.add(Arrays.toString(r.solution))) return false;
        return true;
    }
    static boolean keeps(String[] hard, RequiredWords.Result r) {
        for (int i = 0; i < hard.length; i++) if (!" ".equals(hard[i]) && !hard[i].equals(r.solution[i]) && !(".".equals(hard[i]) && ".".equals(r.cells[i]))) return false;
        return true;
    }
    static String describe(RequiredWords.Snapshot s) {
        StringBuilder out = new StringBuilder(s.state).append(s.reason.isEmpty() ? "" : " (" + s.reason + ")").append(", ").append(s.results.size()).append(" fills");
        for (RequiredWords.Result r : s.results) out.append(" | ").append(r.places()).append(" [").append(r.summary()).append("]");
        for (String reason : s.reasons()) out.append(" | ").append(reason);
        for (RequiredWords.Relax relax : s.relaxations) out.append(" | offer: ").append(relax.label());
        return out.toString();
    }
    static Set<String> answers(Puzzle p) { Set<String> out = new HashSet<>(); for (Puzzle.Entry e : p.entries()) out.add(p.displayedWord(e)); return out; }

    // ----- part one: the model without an engine -----

    static JSONObject line(int index, String text, String word, String[] tokens, boolean custom, String code, String message) throws Exception {
        JSONObject e = new JSONObject().put("index", index).put("text", text).put("word", word == null ? JSONObject.NULL : word).put("valid", code == null).put("custom", custom);
        if (tokens != null) e.put("tokens", new JSONArray(tokens)).put("length", tokens.length).put("letters", word.length());
        e.put("problems", code == null ? new JSONArray() : new JSONArray().put(new JSONObject().put("code", code).put("message", message)));
        return e;
    }
    static String[] letters(String word) { String[] out = new String[word.length()]; for (int i = 0; i < out.length; i++) out[i] = word.substring(i, i + 1); return out; }
    static JSONObject reading(JSONObject... entries) throws Exception {
        boolean valid = true; for (JSONObject e : entries) valid &= e.getBoolean("valid");
        return new JSONObject().put("ok", true).put("state", valid ? "ready" : "invalid_input").put("maxWords", 40).put("entries", new JSONArray(Arrays.asList(entries))).put("diagnostics", new JSONArray());
    }

    static void model(String root) throws Exception {
        Puzzle p = FillFlowTest.layout(EngineRows.ROWS);
        check(p.requiredText.isEmpty() && p.required.isEmpty() && p.requiredOptions.current() && RequiredWords.qualityRows(p, null).isEmpty() && RequiredWords.qualityNote(p) == null, "A new puzzle has no list");
        check(RequiredWords.lines(" A \r\n\r\nb c\n\n  \rD").equals(Arrays.asList("A", "b c", "D")) && RequiredWords.lines(null).isEmpty(), "Lines are split at any line end, trimmed, and empty ones are skipped");

        // The engine's reading becomes the words; nothing is read here.
        String text = "JUKEBOX\nquiz show\n[STAR]WARS\nR2D2\n";
        RequiredWords.edit(p, text);
        check(p.requiredText.equals(text) && p.required.isEmpty() && RequiredWords.unread(p).size() == 4, "A typed list is kept as typed, and no line is a required word before the engine has read it");
        JSONObject answer = reading(line(0, "JUKEBOX", "JUKEBOX", letters("JUKEBOX"), false, null, null), line(1, "quiz show", "QUIZSHOW", letters("QUIZSHOW"), true, null, null),
            line(2, "[STAR]WARS", "STARWARS", new String[] { "STAR", "W", "A", "R", "S" }, false, null, null), line(3, "R2D2", null, null, false, "bad_characters", "Entry 4 (\"R2D2\") has characters an answer cannot hold: 2."));
        RequiredWords.Check c = RequiredWords.check(answer);
        check(c.ok && !c.ready() && c.words() == 3 && c.custom() == 1 && c.toFix() == 1 && c.countLine().equals("4 of 40 · 1 custom · 1 to fix") && c.problems().equals(Arrays.asList("Entry 4 (\"R2D2\") has characters an answer cannot hold: 2.")) && c.customWords().equals(Arrays.asList("QUIZSHOW")), "The count line and the problems are the engine's reading: " + c.countLine() + " " + c.problems());
        check(!RequiredWords.accept(p, "another text", c) && p.required.isEmpty(), "An answer for an older text is ignored");
        check(RequiredWords.accept(p, text, c) && words(p).equals("JUKEBOX QUIZSHOW STARWARS") && !RequiredWords.accept(p, text, c), "The valid lines become the required words, once");
        RequiredWords.Word rebus = p.required.get(2);
        check(rebus.squares() == 5 && rebus.rebus() && rebus.canonical().equals("[STAR]WARS") && rebus.word().equals("STARWARS") && p.required.get(1).custom && p.required.get(1).text.equals("quiz show"), "A word keeps the squares the engine gave it");
        check(RequiredWords.unread(p).equals(Arrays.asList("R2D2")), "A line the engine cannot read stays in the list and is no required word");
        check(RequiredWords.check(null).countLine().equals("The list could not be checked.") && !RequiredWords.check(null).ok && !RequiredWords.accept(p, text, RequiredWords.check(null)) && p.required.size() == 3, "A failed check changes nothing");
        check(!RequiredWords.check(new JSONObject().put("ok", false).put("state", "error").put("error", "Unknown control.")).ok, "A refused check is not a reading");
        // A reading with malformed squares is not trusted.
        JSONObject odd = reading(line(0, "JUKEBOX", "JUKEBOX", new String[] { "J", "u", "K" }, false, null, null));
        check(RequiredWords.check(odd).words() == 0, "Squares that are not capital letters are not accepted as an answer");

        // Limits.
        check(RequiredWords.limit("17A").equals("17A") && RequiredWords.limit("D").equals("D") && RequiredWords.limit("0A").isEmpty() && RequiredWords.limit("17").isEmpty() && RequiredWords.limit(null).isEmpty() && RequiredWords.limit("1234A").isEmpty(), "A limit is a direction or one numbered answer");
        RequiredWords.limit(p, p.required.get(0), "D"); RequiredWords.limit(p, p.required.get(1), "16A");
        RequiredWords.Word down = p.required.get(0), pinned = p.required.get(1);
        check(down.direction() == 1 && down.pin() == 0 && down.limitLabel().equals("Down") && pinned.direction() == 0 && pinned.pin() == 16 && pinned.limitLabel().equals("16 Across") && rebus.limitLabel().equals("Any"), "Limit labels");
        Puzzle.Entry a16 = entry(p, 16, true), d1 = entry(p, 1, false);
        check(pinned.allows(a16) && !pinned.allows(d1) && !pinned.allows(entry(p, 1, true)) && down.allows(d1) && !down.allows(a16) && rebus.allows(a16) && rebus.allows(d1), "A limit allows only its answers");
        check(RequiredWords.accept(p, text, c) == false && p.required.get(0).limit.equals("D") && p.required.get(1).limit.equals("16A"), "A new reading keeps each word's limit");

        // Requests.
        FillSettings settings = FillSettings.from(null); WordRatings ratings = new WordRatings(null, null, Arrays.asList("ESNE"));
        p.setProfile(Puzzle.DEFAULT_PROFILE);
        JSONObject options = settings.engineOptions(p, ratings);
        JSONObject plan = RequiredWords.command(p, options, RequiredWords.Search.anywhere(), null, null);
        JSONArray sent = plan.getJSONArray("words");
        check(sent.length() == 4 && sent.getJSONObject(0).getString("word").equals("JUKEBOX") && sent.getJSONObject(0).getString("direction").equals("down") && sent.getJSONObject(1).getString("word").equals("quiz show")
            && sent.getJSONObject(1).getJSONObject("pin").getInt("number") == 16 && sent.getJSONObject(1).getJSONObject("pin").getString("direction").equals("across") && sent.getString(2).equals("[STAR]WARS") && sent.getString(3).equals("R2D2"), "The planner gets every line as typed, with each word's limit: " + sent);
        check(plan.getString("scope").equals("current") && plan.getInt("width") == 15 && plan.getString("symmetric").equals("off") && plan.getString("spread").equals("off") && plan.getString("direction").equals("either") && !plan.getBoolean("avoidIntersections") && !plan.getBoolean("preserveOrder")
            && plan.getInt("maxResults") == 3 && Arrays.equals(strings(plan.getJSONArray("cells")), p.hardCells()) && !plan.has("solver") && !plan.has("budgetMs") && !plan.has("op") && plan.has("policy") && plan.getJSONArray("banned").toString().equals(options.getJSONArray("banned").toString()) && plan.getString("profile").equals("curated"), "The planner request: the current grid with its locks, the puzzle's vocabulary and requirements, the engine's own allowances");
        p.requiredOptions.exact = true; p.requiredOptions.direction = RequiredWords.DOWN; p.requiredOptions.noCrossings = true; p.requiredOptions.keepOrder = true;
        JSONObject both = RequiredWords.command(p, options, RequiredWords.Search.both(p.requiredOptions), null, null);
        check(both.getString("symmetric").equals("exact") && both.getString("spread").equals("prefer") && both.getString("direction").equals("down") && both.getBoolean("avoidIntersections") && both.getBoolean("preserveOrder"), "The controls combine");
        check(RequiredWords.Search.symmetric(new RequiredWords.Options()).symmetric.equals("prefer") && RequiredWords.Search.symmetric(p.requiredOptions).symmetric.equals("exact") && RequiredWords.Search.spread().spread && RequiredWords.Search.anywhere().symmetric.equals("off") && !RequiredWords.Search.anywhere().spread, "Symmetric prefers pairs unless exact is chosen");
        check(RequiredWords.Search.anywhere().label().equals("Anywhere") && RequiredWords.Search.spread().label().equals("Spread out") && new RequiredWords.Search("prefer", false).label().equals("Symmetric") && new RequiredWords.Search("exact", true).label().equals("Symmetric (exact) + spread"), "Search names");
        p.requiredOptions.set(new RequiredWords.Options());
        p.requiredOptions.scope = RequiredWords.GENERATE; p.requiredOptions.size = 21;
        JSONArray catalog = new JSONArray().put(new JSONObject().put("id", "a").put("size", 15).put("rows", new JSONArray(EngineRows.ROWS))).put(new JSONObject().put("id", "b").put("size", 21).put("rows", new JSONArray().put("x")));
        JSONObject fresh = RequiredWords.command(p, options, RequiredWords.Search.anywhere(), catalog, new int[] { 130, 140 });
        check(fresh.getString("scope").equals("generate") && fresh.getInt("width") == 21 && fresh.getInt("height") == 21 && !fresh.has("cells") && fresh.getJSONArray("wordRange").toString().equals("[130,140]") && fresh.getJSONArray("knownLayouts").length() == 1 && fresh.getJSONArray("knownLayouts").getJSONObject(0).getString("id").equals("b")
            && fresh.getJSONArray("words").getString(1).equals("quiz show") && fresh.getJSONArray("words").getJSONObject(0).getString("direction").equals("down"), "New layouts: the chosen size, no grid, the gallery layouts of that size as known, directions kept and pins left out (they name answers of the grid on screen)");
        p.requiredOptions.set(new RequiredWords.Options());

        // Fill requests: every 1.1 search carries the list in the engine's own reading.
        JSONObject stage1 = FillRequest.start(p, options, FillRequest.Kind.STAGE1, true);
        JSONArray required = stage1.getJSONArray("required");
        check(required.length() == 3 && required.getJSONObject(0).toString().equals(new JSONObject().put("word", "JUKEBOX").put("direction", "down").toString()) && required.getJSONObject(1).getString("word").equals("QUIZSHOW") && required.getJSONObject(1).getJSONObject("pin").getInt("number") == 16 && required.getString(2).equals("[STAR]WARS"), "A fill request sends the words as the engine read them, never a line it could not read: " + required);
        for (FillRequest.Kind kind : FillRequest.Kind.values()) check(FillRequest.start(p, options, kind, false).getJSONArray("required").toString().equals(required.toString()), kind + " carries the list");
        check(FillRequest.deep(p, settings, ratings, false).getJSONArray("required").toString().equals(required.toString()), "Deep search carries the list");
        Puzzle none = p.copy(); RequiredWords.edit(none, "");
        check(none.required.isEmpty() && !FillRequest.start(none, options, FillRequest.Kind.STAGE1, true).has("required") && !FillRequest.key(stage1).equals(FillRequest.key(FillRequest.start(none, options, FillRequest.Kind.STAGE1, true))), "Without a list nothing is added, and the list is part of the request's key");
        Puzzle fewer = p.copy(); RequiredWords.edit(fewer, "JUKEBOX\nquiz show\n");
        check(words(fewer).equals("JUKEBOX QUIZSHOW") && Arrays.equals(fewer.cells(), p.cells()) && FillRequest.start(fewer, options, FillRequest.Kind.NEW_FILL, false).getJSONArray("required").length() == 2 && words(p).equals("JUKEBOX QUIZSHOW STARWARS"), "A removed line stops being required at once, and nothing else changes");
        JSONObject legacy = FillSettings.from(LockModelTest.LEGACY).engineOptions(p, ratings);
        for (FillRequest.Kind kind : FillRequest.Kind.values()) {
            JSONObject request = FillRequest.start(p, legacy, kind, true);
            if (kind == FillRequest.Kind.FILL_MISSING)
                check(request.getJSONArray("required").toString().equals(required.toString()), "Fill missing enforces the required words even on Legacy / fast");
            else check(request.toString().equals(FillRequest.start(none, legacy, kind, true).toString()) && !request.has("required"), "Legacy / fast keeps the 0.4.1 command: " + kind);
        }
        check(!RequiredWords.command(p, legacy, RequiredWords.Search.anywhere(), null, null).has("policy"), "The placement search under Legacy / fast asks for no requirements");

        // Improve and Repair: the engine's planners do not read the list, so the answers that hold a required word are held.
        Puzzle q = FillFlowTest.layout(EngineRows.ROWS); q.setProfile(Puzzle.DEFAULT_PROFILE);
        RequiredWords.edit(q, "QUIZSHOW\nZEBRA\n");
        RequiredWords.accept(q, q.requiredText, RequiredWords.check(reading(line(0, "QUIZSHOW", "QUIZSHOW", letters("QUIZSHOW"), false, null, null), line(1, "ZEBRA", "ZEBRA", letters("ZEBRA"), false, null, null))));
        String[] fill = new String[q.manual.length]; for (int i = 0; i < fill.length; i++) fill[i] = q.blocks[i] ? "." : "E";
        Puzzle.Entry sixteen = entry(q, 16, true); for (int k = 0; k < 8; k++) fill[sixteen.cells[k]] = "QUIZSHOW".substring(k, k + 1);
        q.setWitness(fill);
        JSONObject improve = FillRequest.improve(q, settings, ratings, null);
        String[] held = strings(improve.getJSONArray("cells")); boolean only = true;
        for (int i = 0; i < held.length; i++) only &= sixteen.contains(i) ? held[i].equals(fill[i]) : held[i].equals(q.hardCells()[i]);
        check(only && Arrays.equals(q.hardCells(), FillFlowTest.layout(EngineRows.ROWS).hardCells()) && q.lockTokens.isEmpty(), "Improve holds the answer that shows a required word, for this request only; nothing is locked");
        check(Arrays.equals(strings(FillRequest.improve(FillFlowTest.layout(EngineRows.ROWS), settings, ratings, null).getJSONArray("cells")), FillFlowTest.layout(EngineRows.ROWS).hardCells()), "Without a list Improve holds only the locks, as before");
        type(q, sixteen, "QUIZSHOW"); type(q, entry(q, 1, true), "EEEEEE");
        JSONObject repair = FillRequest.repair(q, new RepairPlan.Settings(), options, false);
        Set<Integer> guarded = new HashSet<>(); JSONArray list = repair.getJSONArray("protectedCells"); for (int i = 0; i < list.length(); i++) guarded.add(list.getInt(i));
        Set<Integer> expected = new HashSet<>(); for (int i : sixteen.cells) expected.add(i);
        check(guarded.equals(expected), "Repair may not change an entered required word; other entered letters stay changeable: " + guarded);
        Puzzle plain = q.copy(); RequiredWords.edit(plain, "");
        check(FillRequest.repair(plain, new RepairPlan.Settings(), options, false).similar(RepairPlan.request(plain, new RepairPlan.Settings(), options, false)), "Without a list the Repair request is unchanged");

        // Where the words stand (Puzzle Quality).
        List<RequiredWords.Status> status = RequiredWords.status(q);
        check(status.size() == 2 && status.get(0).present() && status.get(0).at.key().equals(sixteen.key()) && !status.get(1).present() && RequiredWords.missing(q).equals(Arrays.asList("ZEBRA")), "Each word is present with its place, or missing");
        final int[] opened = { 0 };
        List<QualityOverview.Item> rows = RequiredWords.qualityRows(q, () -> opened[0]++);
        check(rows.size() == 2 && rows.get(0).state == CheckState.PASSED && rows.get(0).title.equals("QUIZSHOW · 16 Across") && rows.get(0).detail.equals("Required word") && rows.get(0).refs.size() == 1 && rows.get(0).actions.isEmpty(), "A present word is a passed row with its place: " + rows.get(0).title + " / " + rows.get(0).detail);
        check(rows.get(1).state == CheckState.PROBLEM && rows.get(1).title.equals("ZEBRA is not in the grid") && rows.get(1).actions.size() == 1 && RequiredWords.qualityNote(q).equals("1 of 2 required words in the grid"), "A missing word of a complete grid is a problem, with the way to the list: " + rows.get(1).title);
        Puzzle open = q.copy(); open.suggestion = null; open.warmSolution = null;
        check(RequiredWords.qualityRows(open, null).get(1).state == CheckState.INCOMPLETE, "In a grid that is not complete a missing word is not a failure yet");
        RequiredWords.limit(q, q.required.get(0), "D");
        rows = RequiredWords.qualityRows(q, null);
        check(rows.get(0).state == CheckState.PROBLEM && rows.get(0).title.equals("QUIZSHOW is outside its limit") && rows.get(0).detail.equals("Required word · limit Down") && RequiredWords.missing(q).size() == 2, "A word that stands where its limit excludes it does not count as placed");
        RequiredWords.limit(q, q.required.get(0), ""); q.lock(sixteen); RequiredWords.edit(q, q.requiredText + "R2D2\nAB\n");
        rows = RequiredWords.qualityRows(q, null);
        check(rows.size() == 3 && rows.get(0).detail.equals("Required word · locked") && rows.get(2).state == CheckState.INCOMPLETE && rows.get(2).title.equals("2 list lines are not answers") && rows.get(2).detail.equals("R2D2, AB") && RequiredWords.qualityNote(q).equals("1 of 2 required words in the grid · 2 list lines to fix"), "Lines that are not answers are listed: " + RequiredWords.qualityNote(q));

        // Undo keeps the list, like every other authoring detail.
        EditHistory history = new EditHistory(); Puzzle u = FillFlowTest.layout(EngineRows.ROWS);
        history.remember(u); Puzzle edited = u.copy(); edited.setManualToken(0, "A"); RequiredWords.edit(edited, "JUKEBOX\n");
        RequiredWords.accept(edited, edited.requiredText, RequiredWords.check(reading(line(0, "JUKEBOX", "JUKEBOX", letters("JUKEBOX"), false, null, null))));
        edited.requiredOptions.exact = true;
        Puzzle back = history.restore(edited, false);
        check(back != null && back.manual[0] == ' ' && back.requiredText.equals("JUKEBOX\n") && words(back).equals("JUKEBOX") && back.requiredOptions.exact, "Undo restores the grid and leaves the list as it is now");

        saving(root);
    }

    static void saving(String root) throws Exception {
        Puzzle p = FillFlowTest.layout(EngineRows.ROWS); p.title = "Saved list";
        String text = "JUKEBOX\n  quiz show \n[STAR]WARS\nzebra\nR2D2\n";
        RequiredWords.edit(p, text);
        RequiredWords.accept(p, text, RequiredWords.check(reading(line(0, "JUKEBOX", "JUKEBOX", letters("JUKEBOX"), false, null, null), line(1, "quiz show", "QUIZSHOW", letters("QUIZSHOW"), true, null, null),
            line(2, "[STAR]WARS", "STARWARS", new String[] { "STAR", "W", "A", "R", "S" }, false, null, null), line(3, "zebra", "ZEBRA", letters("ZEBRA"), false, null, null), line(4, "R2D2", null, null, false, "bad_characters", "x"))));
        RequiredWords.limit(p, p.required.get(0), "D"); RequiredWords.limit(p, p.required.get(1), "16A");
        p.requiredOptions.scope = RequiredWords.GENERATE; p.requiredOptions.size = 21; p.requiredOptions.direction = RequiredWords.ACROSS; p.requiredOptions.exact = true; p.requiredOptions.noCrossings = true; p.requiredOptions.keepOrder = true; p.requiredOptions.lockOnApply = true;
        JSONObject saved = ProjectStore.encode(p);
        Puzzle r = ProjectStore.decode(new JSONObject(saved.toString()));
        check(r.requiredText.equals(text) && r.required.size() == 4, "The list is saved as typed and comes back");
        for (int i = 0; i < 4; i++) { RequiredWords.Word a = p.required.get(i), b = r.required.get(i); check(a.text.equals(b.text) && Arrays.equals(a.tokens, b.tokens) && a.custom == b.custom && a.limit.equals(b.limit), "Word " + i + " round-trips with its squares, its custom mark and its limit"); }
        RequiredWords.Options o = r.requiredOptions;
        check(!o.current() && o.size == 21 && o.direction.equals("across") && o.exact && o.noCrossings && o.keepOrder && o.lockOnApply, "The screen's choices round-trip");
        check(ProjectStore.encode(r).similar(new JSONObject(saved.toString())), "Saving again writes the same project");
        check(FillRequest.start(r, FillSettings.from(null).engineOptions(r, new WordRatings(null, null, null)), FillRequest.Kind.STAGE1, true).getJSONArray("required").toString().equals(FillRequest.start(p, FillSettings.from(null).engineOptions(p, new WordRatings(null, null, null)), FillRequest.Kind.STAGE1, true).getJSONArray("required").toString()), "After a restart the next fill carries the same list");
        Puzzle copy = p.copy();
        check(copy.requiredText.equals(text) && words(copy).equals(words(p)) && copy.requiredOptions.exact && copy.required != p.required && copy.requiredOptions != p.requiredOptions, "A copy of the puzzle has its own list");

        // A puzzle without a list writes none of the fields.
        Puzzle bare = FillFlowTest.layout(EngineRows.ROWS); JSONObject empty = ProjectStore.encode(bare);
        check(!empty.has("requiredText") && !empty.has("requiredWords") && !empty.has("requiredOptions"), "A puzzle without a list writes no list fields");

        // A 1.0 project: an empty list, and saved back without loss.
        for (String name : new String[] { "project-1.0.0-15.json", "project-1.0.0-21.json" }) {
            JSONObject old = new JSONObject(new String(Files.readAllBytes(new File(root, "tests/fixtures/lock-migration/" + name).toPath()), StandardCharsets.UTF_8));
            Puzzle opened = ProjectStore.decode(new JSONObject(old.toString())); JSONObject again = ProjectStore.encode(opened);
            check(opened.requiredText.isEmpty() && opened.required.isEmpty() && opened.requiredOptions.current() && !again.has("requiredText") && !again.has("requiredWords") && !again.has("requiredOptions"), name + ": a 1.0 project opens with an empty list");
            // Left out: the lock migration's own fields (LockModelTest covers them), and acceptedWords, where
            // the 21 x 21 fixture holds a 24-letter word that the reader has always dropped.
            for (String key : LockModelTest.keys(old)) if (!key.equals("version") && !key.equals("lockModel") && !key.equals("entryLocks") && !key.equals("acceptedWords")) check(again.has(key) && (String.valueOf(again.get(key)).equals(String.valueOf(old.get(key))) || again.get(key) instanceof JSONObject && ((JSONObject) again.get(key)).similar(old.get(key)) || again.get(key) instanceof JSONArray && ((JSONArray) again.get(key)).similar(old.get(key))), name + ": \"" + key + "\" is saved back as it was");
            // The same project with a list added, saved and opened again, still holds everything.
            RequiredWords.edit(opened, "JUKEBOX\n"); RequiredWords.accept(opened, "JUKEBOX\n", RequiredWords.check(reading(line(0, "JUKEBOX", "JUKEBOX", letters("JUKEBOX"), false, null, null))));
            Puzzle reopened = ProjectStore.decode(ProjectStore.encode(opened));
            check(words(reopened).equals("JUKEBOX") && Arrays.equals(reopened.cells(), opened.cells()) && reopened.lockTokens.keySet().equals(opened.lockTokens.keySet()), name + ": with a list added it still round-trips");
        }

        // What is read from a file is checked.
        JSONObject tampered = new JSONObject(saved.toString());
        tampered.put("requiredWords", new JSONArray().put(new JSONObject().put("text", "JUKEBOX").put("tokens", new JSONArray(letters("JUKEBOX"))).put("limit", "nonsense"))
            .put(new JSONObject().put("text", "JUKEBOX").put("tokens", new JSONArray(letters("JUKEBOX")))).put(new JSONObject().put("text", "not a line").put("tokens", new JSONArray(letters("ZEBRA"))))
            .put(new JSONObject().put("text", "zebra").put("tokens", new JSONArray().put("z").put("E").put("B"))).put(new JSONObject().put("text", "zebra").put("tokens", new JSONArray().put("Z").put("E"))).put("text").put(new JSONObject().put("text", "zebra")));
        tampered.put("requiredOptions", new JSONObject().put("scope", "elsewhere").put("direction", "sideways").put("size", 99));
        Puzzle t = ProjectStore.decode(tampered);
        check(words(t).equals("JUKEBOX") && t.required.get(0).limit.isEmpty() && t.requiredOptions.current() && t.requiredOptions.direction.equals("either") && t.requiredOptions.size == 15, "A word that is malformed, repeated or not on a line of the list is not read; unknown choices fall back to the defaults");

        // Exports: the standard IPUZ fields and the PUZ file do not change with the list.
        Puzzle with = p.copy(), without = p.copy(); RequiredWords.edit(without, ""); without.requiredOptions.set(new RequiredWords.Options());
        JSONObject a = ProjectStore.ipuz(with), b = ProjectStore.ipuz(without);
        JSONObject inside = a.getJSONObject("org.crosswordstudio.project");
        check(inside.getString("requiredText").equals(text) && !b.getJSONObject("org.crosswordstudio.project").has("requiredText"), "The project block inside an IPUZ export carries the list, as it carries every project field");
        a.remove("org.crosswordstudio.project"); b.remove("org.crosswordstudio.project");
        check(a.similar(b), "Every standard IPUZ field is the same with and without a list");
        Puzzle imported = ProjectStore.importFile(ProjectStore.ipuz(with));
        check(imported.requiredText.equals(text) && words(imported).equals(words(p)) && imported.requiredOptions.exact, "An IPUZ export of the app imports with its list");
        // The outer grid was changed outside the app: the list still comes along.
        Puzzle complete = with.copy(); String[] fill = new String[complete.manual.length]; for (int i = 0; i < fill.length; i++) fill[i] = complete.blocks[i] ? "." : "E";
        complete.setWitness(fill);
        Puzzle listless = complete.copy(); RequiredWords.edit(listless, ""); listless.requiredOptions.set(new RequiredWords.Options());
        check(Arrays.equals(PuzFormat.encode(SubmissionBridge.fromPuzzle(complete)), PuzFormat.encode(SubmissionBridge.fromPuzzle(listless))), "The PUZ export is the same with and without a list");
        JSONObject changed = ProjectStore.ipuz(complete); changed.getJSONArray("solution").getJSONArray(0).put(1, "A");
        Puzzle outer = ProjectStore.importFile(changed);
        check(outer.fixedToken(1).equals("A") && outer.requiredText.equals(text) && words(outer).equals(words(p)) && outer.requiredOptions.exact, "An IPUZ whose answers were changed elsewhere keeps the list");
    }

    /** The grid of the scenes: open-15-2 of the layout catalog, as in tests/EngineFlowCheck.java. */
    static final class EngineRows {
        static final String[] ROWS = { "......#.....###", "......#......##", "......#........", "...#...#...#...", "....#.....#....", ".....#...#.....", "###.....#......", "...#.......#...", "......#.....###", ".....#...#.....", "....#.....#....", "...#...#...#...", "........#......", "##......#......", "###.....#......" };
    }

    // ----- part two: the scenes, run against the real engine (live or recorded) -----

    /**
     * The scenes of the Required Words workflow. Every check holds for any correct engine; what the
     * engine found is logged, and the replay compares the log with the recording.
     */
    static void scenes(Engine engine, String[] rows, Map<String, Object> prefs, List<String> excluded, JSONArray catalog, Log log) throws Exception {
        FillSettings settings = FillSettings.from(prefs);
        WordRatings ratings = new WordRatings(null, null, excluded);
        Puzzle start = FillFlowTest.layout(rows); start.setProfile(Puzzle.DEFAULT_PROFILE);
        int n = start.manual.length;
        String ratingsBefore = ratings.engineOptions(start, true).toString();

        // 1. A pasted list with every kind of line.
        Bench b = new Bench(engine, settings, ratings, start.copy(), catalog);
        String pasted = "JUKEBOX\n  quiz show \n[STAR]WARS\nZEBRA\nzebra\nAB\nR2D2\nANTIDISESTABLISHMENTARIANISM\nQuiz-Jock!\nMOON[LIGHT\nCAFÉS\n\n";
        RequiredWords.Check c = b.type(pasted);
        check(b.sent.getJSONArray("words").length() == 11 && b.sent.getJSONArray("words").getString(1).equals("quiz show") && b.sent.getJSONArray("words").getString(10).equals("CAFÉS"), "Scene 1: every line goes to the engine as typed");
        check(c.ok && !c.ready() && !c.impossible() && c.maxWords == 40 && c.lines.size() == 11, "Scene 1: the engine read eleven lines and gave its bound of 40: " + c.state + " " + c.lines.size() + " " + c.maxWords);
        check(words(b.p).equals("JUKEBOX QUIZSHOW STARWARS ZEBRA QUIZJOCK CAFES"), "Scene 1: spaces, punctuation, case and accents are the engine's to read: " + words(b.p));
        RequiredWords.Word rebus = RequiredWords.word(b.p, "[STAR]WARS"), custom = RequiredWords.word(b.p, "Quiz-Jock!");
        check(rebus != null && rebus.squares() == 5 && rebus.tokens[0].equals("STAR") && rebus.rebus() && custom != null && custom.custom && !RequiredWords.word(b.p, "JUKEBOX").custom && c.customWords().equals(Arrays.asList("QUIZJOCK")), "Scene 1: a rebus square counts as one square, and an answer outside the word list is marked custom");
        String[] codes = { "", "", "", "", "duplicate", "too_short", "bad_characters", "too_long", "", "bad_rebus", "" };
        for (int i = 0; i < codes.length; i++) check(c.lines.get(i).code.equals(codes[i]) && c.lines.get(i).valid == codes[i].isEmpty() && (codes[i].isEmpty() || !c.lines.get(i).problem.isEmpty()), "Scene 1: line " + (i + 1) + " is read as \"" + codes[i] + "\": " + c.lines.get(i).code);
        check(c.countLine().equals("11 of 40 · 1 custom · 5 to fix") && c.problems().size() == 5 && c.problems().get(0).startsWith("5 · ") && RequiredWords.unread(b.p).size() == 5, "Scene 1: the count line and one problem per line: " + c.countLine() + " " + c.problems());
        check(ratings.engineOptions(start, true).toString().equals(ratingsBefore) && b.p.rejected.isEmpty() && b.p.acceptedWords.isEmpty() && Arrays.equals(b.p.cells(), start.cells()), "Scene 1: a custom answer changes no rating, no word list and no letter");
        RequiredWords.Snapshot refused = b.search(RequiredWords.Search.anywhere(), 0);
        check(refused.refused() && !refused.proven() && !refused.ranOut() && refused.results.isEmpty() && refused.headline().equals("! Cannot search") && words(b.p).split(" ").length == 6, "Scene 1: the engine refuses to search a list with lines it cannot read; no line is dropped for it");
        log.line("1 pasted list: " + c.countLine() + " | " + c.problems());

        // 2. Lines removed and fixed.
        String fixed = "JUKEBOX\nquiz show\nZEBRA\nCAFÉS\n";
        check(RequiredWords.edit(b.p, fixed) && words(b.p).equals("JUKEBOX QUIZSHOW ZEBRA CAFES"), "Scene 2: removing a line releases its word at once, before the engine is asked");
        c = b.type(fixed);
        check(c.ready() && c.countLine().equals("4 of 40") && c.problems().isEmpty() && words(b.p).equals("JUKEBOX QUIZSHOW ZEBRA CAFES") && RequiredWords.unread(b.p).isEmpty(), "Scene 2: the list is ready: " + c.countLine());
        for (RequiredWords.Line line : c.lines) check(line.homes > 0, "Scene 2: " + line.word + " has answers it may use");
        log.line("2 fixed list: " + c.countLine());

        // 3. Anywhere, on the current grid, with words of mixed length.
        String[] before = b.p.cells();
        RequiredWords.Snapshot any = b.search(RequiredWords.Search.anywhere(), 0);
        check(b.sent.getString("scope").equals("current") && Arrays.equals(strings(b.sent.getJSONArray("cells")), b.p.hardCells()) && b.sent.getJSONArray("words").getString(1).equals("quiz show") && b.sent.getInt("maxResults") == 3, "Scene 3: the search is for the current grid and the list as typed");
        check(!any.searching && any.state.equals("complete") && !any.results.isEmpty() && any.results.size() <= 3 && distinct(any.results) && !any.proven() && !any.ranOut(), "Scene 3: checked fills came back: " + describe(any));
        for (RequiredWords.Result r : any.results) {
            check(holdsAll(b.p, r) && keeps(b.p.hardCells(), r) && r.current() && !r.stale(b.p), "Scene 3: every word is a whole answer where the result says");
            check(r.places().split(" · ").length == 4 && r.summary().matches("[✓!] Pangram \\d+/26.* · Repeats \\d+ · Quality \\d+ · Paired \\d/4 · Spread \\d+%") && r.requiredCells().size() >= 20, "Scene 3: one line says where the words went and how the fill measures: " + r.places() + " / " + r.summary());
            check(r.report != null && r.qualifies == r.report.qualifies && r.summary().startsWith(r.qualifies ? "✓" : "!"), "Scene 3: the line starts with whether the fill meets the requirements");
        }
        check(Arrays.equals(b.p.cells(), before) && b.p.suggestion == null && b.edits.undoSteps() == 0, "Scene 3: nothing in the puzzle changed");
        check(any.headline().matches("[1-3] fills? · \\d+:\\d\\d( · \\d provisional)?"), "Scene 3: the headline counts the fills: " + any.headline());
        log.line("3 anywhere: " + describe(any));

        // 4. Apply, Undo, Redo.
        RequiredWords.Result chosen = any.results.get(0);
        int replaced = b.apply(chosen);
        check(replaced == 0 && b.edits.undoSteps() == 1 && b.p.complete() && Arrays.equals(b.p.shownCells(), chosen.solution), "Scene 4: Apply shows the checked fill and is one Undo step");
        for (RequiredWords.Word w : b.p.required) {
            RequiredWords.Placement at = chosen.placement(w.word()); Puzzle.Entry e = b.p.entryAt(at.cells[0], at.across);
            check(w.word().equals(b.p.enteredWord(e)) && !b.p.locked(e) && !b.p.themePlacements.containsKey(e.key()), "Scene 4: " + w.word() + " is entered, not locked and not a theme answer");
        }
        check(b.p.acceptedWords.isEmpty() && b.p.lockTokens.isEmpty() && b.p.themePlacements.isEmpty() && b.p.manualCount() == chosen.requiredCells().size() && RequiredWords.missing(b.p).isEmpty(), "Scene 4: only the required answers are entered; the rest is a suggestion, and nothing is recorded as kept automatic fill");
        check(chosen.stale(b.p), "Scene 4: once applied, the results are for a grid that has changed");
        Puzzle applied = b.p;
        check(b.undo(false) && Arrays.equals(b.p.cells(), before) && b.p.suggestion == null && words(b.p).equals("JUKEBOX QUIZSHOW ZEBRA CAFES"), "Scene 4: Undo returns the grid; the list stays");
        check(b.undo(true) && Arrays.equals(b.p.cells(), applied.cells()) && Arrays.equals(b.p.shownCells(), chosen.solution), "Scene 4: Redo applies it again");
        log.line("4 applied " + chosen.places() + ", undone, redone");

        // 5. Inclusion afterwards: the construction screen's own flow, with the list in every request.
        FillFlowTest.Desk d = new FillFlowTest.Desk(engine, settings, ratings, b.p);
        d.flow.choose(); d.requestFill();
        JSONObject first = d.sent.get(0);
        check(first.getJSONArray("required").toString().equals("[\"JUKEBOX\",\"QUIZSHOW\",\"ZEBRA\",\"CAFES\"]") && first.getBoolean("settle") && first.getInt("solver") == 2, "Scene 5: the background request carries the list: " + first.optJSONArray("required"));
        check(FillRequest.settled(d.firstAnswer) && Arrays.equals(d.puzzle.shownCells(), chosen.solution) && d.sent.size() == 1, "Scene 5: the applied fill holds every word, so the engine keeps it");
        d.explicit(FillRequest.Kind.NEW_FILL, 0);
        JSONObject reroll = d.sent.get(1);
        check(reroll.getJSONArray("required").length() == 4 && reroll.getBoolean("reroll") && Arrays.equals(strings(reroll.getJSONArray("cells")), d.puzzle.hardCells()), "Scene 5: New fill carries the list and holds only the locks");
        check(d.puzzle.complete() && RequiredWords.missing(d.puzzle).isEmpty() && answers(d.puzzle).containsAll(Arrays.asList("JUKEBOX", "QUIZSHOW", "ZEBRA", "CAFES")), "Scene 5: after New fill every required word is still a whole answer");
        boolean moved = !Arrays.equals(d.puzzle.shownCells(), chosen.solution);
        StringBuilder places = new StringBuilder(); for (RequiredWords.Status s : RequiredWords.status(d.puzzle)) places.append(places.length() > 0 ? ", " : "").append(s.word.word()).append(" ").append(s.at.label());
        log.line("5 New fill " + (d.applied ? "applied a " + (moved ? "different" : "same") + " fill" : "applied nothing (" + d.flow.label() + ")") + ": " + places);
        // Removing a word removes the constraint and nothing else.
        String[] shown = d.puzzle.shownCells(), entered = d.puzzle.cells();
        check(RequiredWords.edit(d.puzzle, "JUKEBOX\nquiz show\nCAFÉS\n") && words(d.puzzle).equals("JUKEBOX QUIZSHOW CAFES") && Arrays.equals(d.puzzle.cells(), entered) && Arrays.equals(d.puzzle.shownCells(), shown), "Scene 5: removing a line changes no letter");
        int sentBefore = d.sent.size();
        d.requestFill();
        check(d.sent.get(sentBefore).getJSONArray("required").toString().equals("[\"JUKEBOX\",\"QUIZSHOW\",\"CAFES\"]") && !FillRequest.key(d.sent.get(sentBefore)).equals(FillRequest.key(first)), "Scene 5: the next request carries the shorter list");
        check(Arrays.equals(d.puzzle.shownCells(), shown) || RequiredWords.missing(d.puzzle).isEmpty(), "Scene 5: the fill on screen still holds the remaining words");
        log.line("5 after removing ZEBRA: " + d.flow.label());

        // 6. A list on a grid that was never searched for placements: the background fill includes it.
        Puzzle bare = start.copy(); RequiredWords.copy(d.puzzle, bare); RequiredWords.limit(bare, RequiredWords.word(bare, "JUKEBOX"), "39A"); RequiredWords.limit(bare, RequiredWords.word(bare, "CAFÉS"), "D");
        FillFlowTest.Desk g = new FillFlowTest.Desk(engine, settings, ratings, bare);
        g.requestFill();
        JSONArray carried = g.sent.get(0).getJSONArray("required");
        check(carried.getJSONObject(0).getJSONObject("pin").getInt("number") == 39 && carried.getJSONObject(0).getJSONObject("pin").getString("direction").equals("across") && carried.getString(1).equals("QUIZSHOW") && carried.getJSONObject(2).getString("direction").equals("down"), "Scene 6: each word's limit goes with it: " + carried);
        check(g.puzzle.suggestion != null && g.puzzle.complete() && RequiredWords.missing(g.puzzle).isEmpty() && g.puzzle.manualCount() == 0 && g.edits.undoSteps() == 0, "Scene 6: the background fill holds every word within its limit, and enters nothing");
        List<RequiredWords.Status> stand = RequiredWords.status(g.puzzle);
        check(stand.get(0).at.number == 39 && stand.get(0).at.across && !stand.get(2).at.across, "Scene 6: JUKEBOX is at 39 Across and CAFES is a Down answer");
        log.line("6 background fill with a list: " + g.flow.label() + ", JUKEBOX " + stand.get(0).at.label() + ", QUIZSHOW " + stand.get(1).at.label() + ", CAFES " + stand.get(2).at.label());

        // 7. Symmetric, exact, with pairs of equal length.
        Bench s = new Bench(engine, settings, ratings, start.copy(), catalog);
        check(s.type("QUIZSHOW\nSHRAPNEL\nCOSMIC\nALERTS\n").ready(), "Scene 7: the list is ready");
        s.p.requiredOptions.exact = true;
        RequiredWords.Snapshot exact = s.search(RequiredWords.Search.symmetric(s.p.requiredOptions), 0);
        check(s.sent.getString("symmetric").equals("exact") && exact.state.equals("complete") && !exact.results.isEmpty(), "Scene 7: exact symmetry with two pairs has fills: " + describe(exact));
        for (RequiredWords.Result r : exact.results) check(holdsAll(s.p, r) && r.pairedWords == 4 && r.words == 4 && r.unpaired().isEmpty() && r.summary().contains("Paired 4/4"), "Scene 7: every word stands opposite a partner: " + r.places());
        log.line("7 exact pairs: " + describe(exact));

        // 8. Symmetric (preferred) with lengths that cannot all pair; then exact, which is proved impossible.
        check(s.type("JUKEBOX\nQUIZSHOW\nZEBRA\n").ready(), "Scene 8: the list is ready");
        s.p.requiredOptions.exact = false;
        RequiredWords.Snapshot prefer = s.search(RequiredWords.Search.symmetric(s.p.requiredOptions), 0);
        check(s.sent.getString("symmetric").equals("prefer") && prefer.state.equals("complete") && !prefer.results.isEmpty(), "Scene 8: preferred symmetry accepts words without a partner: " + describe(prefer));
        for (RequiredWords.Result r : prefer.results) check(holdsAll(s.p, r) && r.pairedWords < 3 && !r.unpaired().isEmpty() && r.summary().contains("Paired " + r.pairedWords + "/3"), "Scene 8: the line says how many are paired: " + r.summary());
        s.p.requiredOptions.exact = true;
        RequiredWords.Search exactSearch = RequiredWords.Search.symmetric(s.p.requiredOptions);
        RequiredWords.Snapshot unpairable = s.search(exactSearch, 0);
        check(unpairable.proven() && !unpairable.ranOut() && unpairable.results.isEmpty() && unpairable.headline().equals("× Proved impossible") && unpairable.reasons().size() == 1 && unpairable.reasons().get(0).contains("QUIZSHOW") && unpairable.diagnostics.get(0).type.equals("symmetry_unpairable"), "Scene 8: exact symmetry is proved impossible, with the words that have no partner: " + describe(unpairable));
        check(unpairable.relaxations.size() == 1 && unpairable.relaxations.get(0).label().equals("Prefer symmetry") && unpairable.relaxations.get(0).determined, "Scene 8: the engine's suggestion is offered");
        RequiredWords.Search lifted = unpairable.relaxations.get(0).lift(s.p, exactSearch);
        check(lifted.symmetric.equals("prefer") && !s.p.requiredOptions.exact && words(s.p).equals("JUKEBOX QUIZSHOW ZEBRA"), "Scene 8: taking it changes the symmetry choice and never the list");
        log.line("8 preferred: " + describe(prefer)); log.line("8 exact: " + describe(unpairable));

        // 9. Spread out, and symmetric with spread.
        check(s.type("JUKEBOX\nQUIZSHOW\nZEBRA\nCAFES\n").ready(), "Scene 9: the list is ready");
        RequiredWords.Snapshot spread = s.search(RequiredWords.Search.spread(), 0);
        check(s.sent.getString("spread").equals("prefer") && s.sent.getString("symmetric").equals("off") && spread.state.equals("complete") && !spread.results.isEmpty(), "Scene 9: Spread out has fills: " + describe(spread));
        for (RequiredWords.Result r : spread.results) check(holdsAll(s.p, r) && r.spread > 0 && r.spread <= 1 && r.summary().contains("Spread " + Math.round(r.spread * 100) + "%"), "Scene 9: the spread is on the line");
        RequiredWords.Snapshot both = s.search(RequiredWords.Search.both(s.p.requiredOptions), 0);
        check(s.sent.getString("spread").equals("prefer") && s.sent.getString("symmetric").equals("prefer") && both.state.equals("complete") && !both.results.isEmpty(), "Scene 9: the two combine: " + describe(both));
        for (RequiredWords.Result r : both.results) check(holdsAll(s.p, r), "Scene 9: every word is a whole answer");
        log.line("9 spread: " + describe(spread)); log.line("9 symmetric + spread: " + describe(both));

        // 10. Down only.
        check(s.type("NHLTEAM\nCARROT\nZEBRA\n").ready(), "Scene 10: the list is ready");
        s.p.requiredOptions.direction = RequiredWords.DOWN;
        RequiredWords.Snapshot downs = s.search(RequiredWords.Search.anywhere(), 0);
        check(s.sent.getString("direction").equals("down") && downs.state.equals("complete") && !downs.results.isEmpty(), "Scene 10: Down only has fills: " + describe(downs));
        for (RequiredWords.Result r : downs.results) { check(holdsAll(s.p, r), "Scene 10: every word is a whole answer"); for (RequiredWords.Placement at : r.placements) check(!at.across, "Scene 10: " + at.label() + " is a Down answer"); }
        s.p.requiredOptions.direction = RequiredWords.EITHER;
        log.line("10 down only: " + describe(downs));

        // 11. A word's own direction and pin; no crossings; list order.
        check(s.type("JUKEBOX\nQUIZSHOW\nZEBRA\nCAFES\n").ready(), "Scene 11: the list is ready");
        RequiredWords.limit(s.p, RequiredWords.word(s.p, "JUKEBOX"), "D"); RequiredWords.limit(s.p, RequiredWords.word(s.p, "QUIZSHOW"), "16A");
        RequiredWords.Snapshot own = s.search(RequiredWords.Search.anywhere(), 0);
        check(own.state.equals("complete") && !own.results.isEmpty(), "Scene 11: limits on single words have fills: " + describe(own));
        for (RequiredWords.Result r : own.results) check(holdsAll(s.p, r) && !r.placement("JUKEBOX").across && r.placement("QUIZSHOW").number == 16 && r.placement("QUIZSHOW").across, "Scene 11: JUKEBOX is Down and QUIZSHOW is at 16 Across: " + r.places());
        RequiredWords.limit(s.p, RequiredWords.word(s.p, "JUKEBOX"), "16A"); RequiredWords.limit(s.p, RequiredWords.word(s.p, "QUIZSHOW"), "");
        RequiredWords.Snapshot misfit = s.search(RequiredWords.Search.anywhere(), 0);
        check(misfit.proven() && misfit.diagnostics.get(0).type.equals("required_no_slot") && misfit.diagnostics.get(0).because.equals("pin") && misfit.diagnostics.get(0).word.equals("JUKEBOX") && misfit.relaxations.size() == 1 && misfit.relaxations.get(0).label().equals("Remove pins"), "Scene 11: a pin on an answer of another length is proved impossible, and removing pins is offered: " + describe(misfit));
        RequiredWords.limit(s.p, RequiredWords.word(s.p, "ZEBRA"), "D");
        misfit.relaxations.get(0).lift(s.p, RequiredWords.Search.anywhere());
        check(RequiredWords.word(s.p, "JUKEBOX").limit.isEmpty() && RequiredWords.word(s.p, "ZEBRA").limit.equals("D") && s.p.required.size() == 4, "Scene 11: taking it removes the pins, keeps the directions and the words");
        RequiredWords.limit(s.p, RequiredWords.word(s.p, "ZEBRA"), "");
        s.p.requiredOptions.noCrossings = true;
        RequiredWords.Snapshot apart = s.search(RequiredWords.Search.anywhere(), 0);
        check(s.sent.getBoolean("avoidIntersections") && apart.state.equals("complete") && !apart.results.isEmpty(), "Scene 11: no crossings has fills: " + describe(apart));
        for (RequiredWords.Result r : apart.results) { check(holdsAll(s.p, r) && r.intersections == 0, "Scene 11: no two required words share a square"); int squares = 0; for (RequiredWords.Placement at : r.placements) squares += at.cells.length; check(r.requiredCells().size() == squares, "Scene 11: counted apart from the engine"); }
        s.p.requiredOptions.noCrossings = false; s.p.requiredOptions.keepOrder = true;
        RequiredWords.Snapshot ordered = s.search(RequiredWords.Search.anywhere(), 0);
        check(s.sent.getBoolean("preserveOrder") && (ordered.proven() || ordered.state.equals("complete")), "Scene 11: list order is either met or proved impossible: " + describe(ordered));
        if (ordered.proven()) check(ordered.relaxations.size() == 1 && ordered.relaxations.get(0).label().equals("Any order") && ordered.relaxations.get(0).lift(s.p, RequiredWords.Search.anywhere()) != null && !s.p.requiredOptions.keepOrder, "Scene 11: the engine names list order as what stands in the way");
        else for (RequiredWords.Result r : ordered.results) { int lastAt = -1; for (RequiredWords.Word w : s.p.required) { int at = r.placement(w.word()).cells[0]; check(at >= lastAt, "Scene 11: the words stand in list order"); lastAt = at; } }
        s.p.requiredOptions.keepOrder = false;
        log.line("11 own limits: " + describe(own)); log.line("11 wrong pin: " + describe(misfit)); log.line("11 no crossings: " + describe(apart)); log.line("11 list order: " + describe(ordered));

        // 12. A custom phrase and a rebus.
        Bench r12 = new Bench(engine, settings, ratings, start.copy(), catalog);
        c = r12.type("quiz jock\n[STAR]WARS\nZEBRA\n");
        check(c.ready() && c.countLine().equals("3 of 40 · 1 custom") && c.customWords().equals(Arrays.asList("QUIZJOCK")), "Scene 12: the custom answer is counted as such: " + c.countLine());
        RequiredWords.Snapshot special = r12.search(RequiredWords.Search.anywhere(), 0);
        check(special.state.equals("complete") && !special.results.isEmpty(), "Scene 12: a custom phrase and a rebus have fills: " + describe(special));
        for (RequiredWords.Result r : special.results) check(holdsAll(r12.p, r) && r.placement("QUIZJOCK").custom && !r.placement("ZEBRA").custom && r.placement("STARWARS").cells.length == 5 && r.solution[r.placement("STARWARS").cells[0]].equals("STAR"), "Scene 12: STAR is one square, and QUIZJOCK is marked custom: " + r.places());
        RequiredWords.Result star = special.results.get(0); int square = star.placement("STARWARS").cells[0];
        r12.apply(star);
        check("STAR".equals(r12.p.rebus[square]) && r12.p.hardCells()[square].equals("STAR") && r12.p.complete() && RequiredWords.missing(r12.p).isEmpty() && r12.p.lockTokens.isEmpty(), "Scene 12: applied, the rebus square is an entered rebus square, which every search keeps");
        check(ratings.engineOptions(r12.p, true).toString().equals(ratingsBefore) && r12.p.acceptedWords.isEmpty() && r12.p.rejected.isEmpty(), "Scene 12: the custom answer is in this puzzle only");
        FillFlowTest.Desk rd = new FillFlowTest.Desk(engine, settings, ratings, r12.p);
        rd.flow.choose(); rd.requestFill();
        check(rd.sent.get(0).getJSONArray("required").toString().equals("[\"QUIZJOCK\",\"[STAR]WARS\",\"ZEBRA\"]") && rd.sent.get(0).getJSONArray("cells").getString(square).equals("STAR") && FillRequest.settled(rd.firstAnswer), "Scene 12: the next request carries both and the engine keeps the fill: " + rd.sent.get(0).getJSONArray("required"));
        rd.explicit(FillRequest.Kind.NEW_FILL, 0);
        check(rd.puzzle.complete() && RequiredWords.missing(rd.puzzle).isEmpty() && "STAR".equals(rd.puzzle.rebus[square]) && answers(rd.puzzle).containsAll(Arrays.asList("QUIZJOCK", "STARWARS", "ZEBRA")), "Scene 12: New fill keeps the custom answer and the rebus answer");
        log.line("12 custom and rebus: " + describe(special)); log.line("12 New fill afterwards: " + (rd.applied ? "applied" : "applied nothing (" + rd.flow.label() + ")"));

        // 13. Forty words, and one more.
        List<Puzzle.Entry> entries = new ArrayList<>(applied.entries());
        Collections.sort(entries, new Comparator<Puzzle.Entry>() { public int compare(Puzzle.Entry x, Puzzle.Entry y) { return x.cells.length != y.cells.length ? y.cells.length - x.cells.length : x.across != y.across ? (x.across ? -1 : 1) : x.number - y.number; } });
        StringBuilder forty = new StringBuilder(); Set<String> taken = new HashSet<>();
        for (Puzzle.Entry e : entries) { String word = applied.displayedWord(e); if (taken.size() < 40 && taken.add(word)) forty.append(word).append('\n'); }
        Bench f = new Bench(engine, settings, ratings, start.copy(), catalog);
        c = f.type(forty.toString());
        check(c.ready() && c.countLine().startsWith("40 of 40") && f.p.required.size() == 40, "Scene 13: forty words are read: " + c.countLine());
        RequiredWords.Snapshot many = f.search(RequiredWords.Search.anywhere(), 0);
        check(!many.searching && !many.proven() && !many.refused() && (many.ranOut() || !many.results.isEmpty()), "Scene 13: a search with forty words ends with fills or says that its allowance ran out (a fill exists: the words come from one): " + many.state);
        for (RequiredWords.Result r : many.results) check(holdsAll(f.p, r) && r.placements.size() == 40, "Scene 13: all forty are whole answers");
        log.line("13 forty words: " + many.state + (many.reason.isEmpty() ? "" : " (" + many.reason + ")") + ", " + many.results.size() + " fills" + (many.results.isEmpty() ? "" : " [" + many.results.get(0).summary() + "]"));
        String one = null; for (Puzzle.Entry e : entries) if (one == null && !taken.contains(applied.displayedWord(e))) one = applied.displayedWord(e);
        c = f.type(forty + one + "\n");
        check(!c.ready() && c.countLine().startsWith("41 of 40") && c.problems().size() == 1 && c.problems().get(0).contains("40") && c.problems().get(0).contains("41") && f.p.required.size() == 41, "Scene 13: the engine's bound is shown, and no line is cut off: " + c.countLine() + " " + c.problems());
        RequiredWords.Snapshot over = f.search(RequiredWords.Search.anywhere(), 0);
        check(over.refused() && over.results.isEmpty() && over.reasons().size() == 1 && over.reasons().get(0).contains("at most 40") && f.p.required.size() == 41, "Scene 13: the engine refuses the search and says why; the list is as typed: " + describe(over));
        log.line("13 forty-one: " + c.countLine() + " | " + c.problems());

        // 14. An allowance that ran out is not a proof.
        c = f.type(forty.toString());
        JSONObject options = f.options();
        RequiredWords.Basis basis = new RequiredWords.Basis(f.p);
        // The allowance is cut to 300 ms for this scene only, so that it runs out; the app sends none and the engine uses its own.
        JSONObject brief = RequiredWords.command(f.p, options, RequiredWords.Search.anywhere(), catalog, RANGE).put("budgetMs", 300);
        RequiredWords.Snapshot out = null; for (JSONObject answer : engine.plan(brief, 0)) out = RequiredWords.snapshot(answer, basis);
        check(out.ranOut() && !out.proven() && !out.refused() && out.results.isEmpty() && out.headline().matches("\\? No fill in \\d+:\\d\\d · not a proof") && out.reasons().size() == 1 && out.reasons().get(0).contains("does not prove") && out.diagnostics.get(0).type.equals("budget_exhausted") && f.p.required.size() == 40, "Scene 14: the allowance ran out, and that is what is said: " + describe(out));
        // A proof, by contrast: no answer of nine squares exists in this grid.
        c = f.type("JUKEBOXES\nZEBRA\n");
        check(c.ok && c.impossible() && !c.ready() && c.problems().size() == 1 && c.problems().get(0).equals("JUKEBOXES has no answer of 9 letters to go in.") && c.diagnostics.get(0).type.equals("required_no_slot") && c.diagnostics.get(0).because.equals("length") && words(f.p).equals("JUKEBOXES ZEBRA"), "Scene 14: the check already holds the proof, and the word stays on the list: " + c.problems());
        RequiredWords.Snapshot proof = f.search(RequiredWords.Search.anywhere(), 0);
        check(proof.proven() && !proof.ranOut() && proof.headline().equals("× Proved impossible") && proof.reasons().equals(Arrays.asList("JUKEBOXES has no answer of 9 letters to go in.")) && proof.relaxations.isEmpty(), "Scene 14: the search reports the same proof and offers nothing that would drop the word: " + describe(proof));
        log.line("14 ran out: " + out.headline().replaceAll("\\d+:\\d\\d", "m:ss") + " | " + out.reasons().get(0).replaceAll("\\(.*?\\)", "(...)")); log.line("14 proved: " + describe(proof));

        // 15. Locks and placed theme answers are kept; letters that are only entered are not binding.
        Bench k = new Bench(engine, settings, ratings, start.copy(), catalog);
        Puzzle.Entry a1 = entry(k.p, 1, true), a61 = entry(k.p, 61, true), typed = entry(k.p, 1, false);
        String themeWord = applied.displayedWord(a61), lockWord = applied.displayedWord(a1);
        type(k.p, a1, lockWord); k.p.lock(a1);
        type(k.p, a61, themeWord); check(k.p.placeTheme(a61, themeWord), "Scene 15: a theme answer is placed");
        String loose = lockWord.substring(0, 1) + "ZZ"; for (int i = 1; i < 3; i++) k.p.setManualToken(typed.cells[i], loose.substring(i, i + 1));
        String[] hard = k.p.hardCells(), cellsBefore = k.p.cells();
        check(k.type("JUKEBOX\nZEBRA\nCAFES\n").ready(), "Scene 15: the list is ready");
        RequiredWords.Snapshot locked = k.search(RequiredWords.Search.anywhere(), 0);
        check(Arrays.equals(strings(k.sent.getJSONArray("cells")), hard) && k.sent.getJSONArray("cells").getString(typed.cells[1]).equals(" "), "Scene 15: the request holds the locks and the theme answer, not the typed letters");
        check(locked.state.equals("complete") && !locked.results.isEmpty(), "Scene 15: fills came back: " + describe(locked));
        for (RequiredWords.Result r : locked.results) check(holdsAll(k.p, r) && keeps(hard, r), "Scene 15: every fill keeps the locked answer and the theme answer");
        Map<String, String[]> locksBefore = new java.util.TreeMap<>(k.p.lockTokens);
        int gone = k.apply(locked.results.get(0));
        check(gone >= 1 && k.p.locked(a1) && k.p.locked(a61) && k.p.themePlacements.size() == 1 && themeWord.equals(k.p.themePlacements.get(a61.key())) && k.p.lockTokens.keySet().equals(locksBefore.keySet()) && lockWord.equals(k.p.enteredWord(a1)) && themeWord.equals(k.p.enteredWord(a61)), "Scene 15: applied, the lock and the theme placement are as they were, and typed letters that did not fit were replaced (" + gone + ")");
        for (RequiredWords.Word w : k.p.required) { RequiredWords.Placement at = locked.results.get(0).placement(w.word()); check(!k.p.locked(k.p.entryAt(at.cells[0], at.across)) && !k.p.themePlacements.containsValue(w.word()), "Scene 15: " + w.word() + " is not locked and is no theme answer"); }
        check(k.undo(false) && Arrays.equals(k.p.cells(), cellsBefore) && k.p.lockTokens.keySet().equals(locksBefore.keySet()), "Scene 15: Undo brings back the typed letters");
        // Lock on Apply.
        k.p.requiredOptions.lockOnApply = true;
        check(!locked.results.get(0).stale(k.p), "Scene 15: after Undo the results are for the grid on screen again");
        k.apply(locked.results.get(0));
        for (RequiredWords.Word w : k.p.required) { RequiredWords.Placement at = locked.results.get(0).placement(w.word()); check(k.p.locked(k.p.entryAt(at.cells[0], at.across)), "Scene 15: with Lock on Apply " + w.word() + " is locked"); }
        check(k.p.themePlacements.size() == 1 && k.p.acceptedWords.isEmpty() && k.p.lockTokens.size() == 5, "Scene 15: locking makes no theme answer and records no kept automatic fill");
        check(k.undo(false) && k.p.lockTokens.keySet().equals(locksBefore.keySet()), "Scene 15: Undo removes those locks with the letters");
        k.p.requiredOptions.lockOnApply = false;
        // A word locked where its own limit excludes it.
        check(k.type(lockWord + "\nZEBRA\n").ok, "Scene 15: the list is read");
        RequiredWords.limit(k.p, RequiredWords.word(k.p, lockWord), "D");
        RequiredWords.Snapshot elsewhere = k.search(RequiredWords.Search.anywhere(), 0);
        check(elsewhere.proven() && elsewhere.diagnostics.get(0).type.equals("required_locked_elsewhere") && elsewhere.reasons().get(0).contains("1 Across") && elsewhere.relaxations.size() == 1 && elsewhere.relaxations.get(0).label().equals("Free word directions"), "Scene 15: a word locked where its limit excludes it is proved impossible, and freeing the direction is offered: " + describe(elsewhere));
        elsewhere.relaxations.get(0).lift(k.p, RequiredWords.Search.anywhere());
        check(RequiredWords.word(k.p, lockWord).limit.isEmpty() && k.p.locked(a1), "Scene 15: taking it frees the word's direction; the lock stays");
        log.line("15 with a lock and a theme answer: " + describe(locked)); log.line("15 locked elsewhere: " + describe(elsewhere));

        // 16. Stale results.
        Bench t = new Bench(engine, settings, ratings, start.copy(), catalog);
        check(t.type("JUKEBOX\nZEBRA\n").ready(), "Scene 16: the list is ready");
        RequiredWords.Snapshot found = t.search(RequiredWords.Search.anywhere(), 0);
        RequiredWords.Result kept = found.results.get(0);
        check(found.current(t.p) && !kept.stale(t.p), "Scene 16: fresh results are for the puzzle as it is");
        Puzzle probe = t.p.copy(); RequiredWords.edit(probe, "JUKEBOX\n");
        check(kept.stale(probe) && !found.current(probe) && refuses(probe, kept), "Scene 16: after a line is removed the results are stale and cannot be applied");
        probe = t.p.copy(); RequiredWords.limit(probe, RequiredWords.word(probe, "ZEBRA"), "D");
        check(kept.stale(probe) && refuses(probe, kept), "Scene 16: after a word's limit changes they are stale");
        probe = t.p.copy(); probe.setManualToken(typed.cells[0], "Q");
        check(kept.stale(probe) && refuses(probe, kept), "Scene 16: after a letter is typed they are stale");
        probe = t.p.copy(); probe.setBlock(7 * 15 + 7, true);
        check(kept.stale(probe) && refuses(probe, kept), "Scene 16: after a block changes they are stale");
        probe = t.p.copy(); probe.title = "Renamed"; probe.setClue(a1, "A clue", "");
        check(!kept.stale(probe), "Scene 16: a title or a clue does not make them stale");
        // A result that is not what it says is refused, and the puzzle is untouched.
        probe = t.p.copy(); RequiredWords.edit(probe, "JUKEBOX\nZEBRA\nCAFES\n");
        RequiredWords.accept(probe, probe.requiredText, RequiredWords.check(reading(line(0, "JUKEBOX", "JUKEBOX", letters("JUKEBOX"), false, null, null), line(1, "ZEBRA", "ZEBRA", letters("ZEBRA"), false, null, null), line(2, "CAFES", "CAFES", letters("CAFES"), false, null, null))));
        check(refuses(probe, kept), "Scene 16: a fill found for a shorter list is refused");
        log.line("16 stale results are refused");

        // 17. Cancel.
        check(f.type(forty.toString()).ready(), "Scene 17: the list is ready");
        RequiredWords.Snapshot stopped = f.search(RequiredWords.Search.anywhere(), 1);
        check(!stopped.searching && stopped.cancelled() && !stopped.proven() && !stopped.ranOut() && stopped.headline().startsWith("Stopped · ") && stopped.reasons().isEmpty(), "Scene 17: Cancel ends the search at once and claims nothing: " + stopped.headline());
        RequiredWords.Snapshot after = t.search(RequiredWords.Search.anywhere(), 0);
        check(after.state.equals("complete") && !after.results.isEmpty() && holdsAll(t.p, after.results.get(0)), "Scene 17: the next search runs as usual");
        log.line("17 cancelled: " + stopped.headline());

        // 18. New layouts.
        Bench w = new Bench(engine, settings, ratings, start.copy(), catalog);
        w.p.title = "Carried"; w.p.author = "A. Constructor";
        check(w.type("TOKENING\nSTEPONTO\nMEDICAL\n").ready(), "Scene 18: the list is ready");
        RequiredWords.limit(w.p, RequiredWords.word(w.p, "MEDICAL"), "39A");
        w.p.requiredOptions.scope = RequiredWords.GENERATE; w.p.requiredOptions.size = 15;
        RequiredWords.Snapshot built = w.search(RequiredWords.Search.anywhere(), 0);
        check(w.sent.getString("scope").equals("generate") && !w.sent.has("cells") && w.sent.getJSONArray("knownLayouts").length() == catalog.length() && w.sent.getJSONArray("words").getString(2).equals("MEDICAL"), "Scene 18: the request asks for new layouts and leaves the pin out");
        check(!built.proven() && (built.ranOut() || !built.results.isEmpty()), "Scene 18: new layouts end with fills or with an allowance that ran out, never with a proof: " + built.state);
        String[] untouched = w.p.cells();
        for (RequiredWords.Result r : built.results) {
            check(r.generated && !r.current() && r.width == 15 && refuses(w.p.copy(), r), "Scene 18: a fill of a new layout cannot be applied to the grid on screen");
            Puzzle made = RequiredWords.open(w.p, r, false);
            check(made != w.p && made.size == 15 && made.complete() && Arrays.equals(made.shownCells(), r.solution) && RequiredWords.missing(made).isEmpty() && words(made).equals("TOKENING STEPONTO MEDICAL") && made.requiredOptions.current() && RequiredWords.word(made, "MEDICAL").limit.isEmpty()
                && made.title.equals("Carried") && made.author.equals("A. Constructor") && made.curated == w.p.curated && !made.id.equals(w.p.id) && made.lockTokens.isEmpty() && made.themePlacements.isEmpty() && made.structuralIssue() == null, "Scene 18: it opens as a new puzzle with its blocks, the fill, the list and the vocabulary");
            for (RequiredWords.Word word : made.required) { RequiredWords.Placement at = r.placement(word.word()); check(word.word().equals(made.enteredWord(made.entryAt(at.cells[0], at.across))), "Scene 18: " + word.word() + " is entered in the new puzzle"); }
        }
        check(Arrays.equals(w.p.cells(), untouched) && !w.p.requiredOptions.current() && RequiredWords.word(w.p, "MEDICAL").limit.equals("39A"), "Scene 18: the puzzle that was searched for is untouched");
        log.line("18 new layouts: " + built.state + (built.reason.isEmpty() ? "" : " (" + built.reason + ")") + ", " + built.results.size() + " fills" + (built.results.isEmpty() ? "" : " | " + built.results.get(0).name + ": " + built.results.get(0).places()));

        // 19. Legacy / fast: the placement search runs, without requirements; later fills of that kind do not read the list.
        Bench l = new Bench(engine, FillSettings.from(LockModelTest.LEGACY), ratings, start.copy(), catalog);
        l.p.setProfile(Puzzle.FAMILIAR);
        check(l.type("JUKEBOX\nZEBRA\n").ready() && !l.sent.has("policy") && !l.sent.has("solver"), "Scene 19: the check under Legacy / fast carries no requirements");
        RequiredWords.Snapshot plain = l.search(RequiredWords.Search.anywhere(), 0);
        check(plain.state.equals("complete") && !plain.results.isEmpty() && holdsAll(l.p, plain.results.get(0)) && plain.results.get(0).qualifies && plain.results.get(0).summary().startsWith("✓ "), "Scene 19: fills come back and nothing is required of them: " + describe(plain));
        l.apply(plain.results.get(0));
        JSONObject legacy = FillRequest.start(l.p, l.options(), FillRequest.Kind.STAGE1, true);
        check(!legacy.has("required") && !legacy.has("policy") && Arrays.equals(strings(legacy.getJSONArray("cells")), l.p.cells()) && RequiredWords.missing(l.p).isEmpty(), "Scene 19: the 0.4.1 request has no list; the applied words are entered letters, which its background fill holds");
        log.line("19 legacy: " + describe(plain));
    }

    static boolean refuses(Puzzle p, RequiredWords.Result r) {
        String[] cells = p.cells(); char[] suggestion = p.suggestion; int locks = p.lockTokens.size();
        try { RequiredWords.apply(p, r, false); return false; }
        catch (IllegalStateException | IllegalArgumentException refused) { return Arrays.equals(cells, p.cells()) && p.suggestion == suggestion && p.lockTokens.size() == locks; }
    }

    /** The recorded exchange: answers come from the file, and each request the app builds is compared with the one that was really sent. */
    static final class Recorded implements Engine {
        private final JSONArray calls; private int at;
        Recorded(JSONArray calls) { this.calls = calls; }
        private JSONObject next(String kind, JSONObject sent, String field) throws Exception {
            RequiredWordsTest.check(at < calls.length(), "The app sends a request the recording does not hold (call " + (at + 1) + ")");
            JSONObject call = calls.getJSONObject(at++);
            RequiredWordsTest.check(kind.equals(call.getString("kind")), "Call " + at + " is a " + kind + " now and was a " + call.getString("kind") + " when it was recorded");
            JSONObject was = call.getJSONObject(field);
            if (!sent.similar(was)) {
                Set<String> keys = new java.util.TreeSet<>(LockModelTest.keys(sent)); keys.addAll(LockModelTest.keys(was)); StringBuilder differ = new StringBuilder();
                for (String key : keys) if (!sent.has(key) || !was.has(key) || !String.valueOf(sent.get(key)).equals(String.valueOf(was.get(key))) && !(sent.get(key) instanceof JSONObject && ((JSONObject) sent.get(key)).similar(was.get(key))) && !(sent.get(key) instanceof JSONArray && ((JSONArray) sent.get(key)).similar(was.get(key)))) differ.append(differ.length() > 0 ? ", " : "").append(key);
                RequiredWordsTest.check(false, "Call " + at + " (" + kind + "): the app's request differs from the recorded one in " + differ + ". Record again with tests/RequiredEngineCheck.java after a deliberate change.");
            }
            assertions++;
            return call;
        }
        private static List<JSONObject> list(JSONArray answers) throws Exception { List<JSONObject> out = new ArrayList<>(); for (int i = 0; i < answers.length(); i++) out.add(answers.getJSONObject(i)); return out; }
        public JSONObject check(JSONObject command) throws Exception { return next("check", command, "command").getJSONObject("answer"); }
        public List<JSONObject> plan(JSONObject command, int stopAfterSteps) throws Exception {
            JSONObject call = next("plan", command, "command");
            RequiredWordsTest.check(call.getInt("stopAfterSteps") == stopAfterSteps, "Call " + at + ": the search is stopped as it was when recorded");
            return list(call.getJSONArray("answers"));
        }
        public List<JSONObject> answers(JSONObject command, long stopAfterMs) throws Exception { return list(next("start", command, "command").getJSONArray("answers")); }
        public JSONObject ask(JSONObject question) throws Exception { return next("ask", question, "question").getJSONObject("answer"); }
        boolean finished() { return at == calls.length(); }
    }

    static void recorded(String root) throws Exception {
        File file = new File(root, "tests/fixtures/required/exchange-15.json");
        JSONObject fixture = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        Recorded engine = new Recorded(fixture.getJSONArray("calls"));
        List<String> lines = new ArrayList<>();
        scenes(engine, strings(fixture.getJSONArray("rows")), FillFlowTest.prefs(fixture.getJSONObject("prefs")), Arrays.asList(strings(fixture.getJSONArray("excluded"))), fixture.getJSONArray("catalog"), lines::add);
        check(engine.finished(), "Every recorded call was replayed");
        JSONArray was = fixture.getJSONArray("log");
        check(was.length() == lines.size(), "The replay runs the same scenes as the recording");
        for (int i = 0; i < lines.size(); i++) check(lines.get(i).equals(was.getString(i)), "Scene line " + (i + 1) + " differs from the recording: " + lines.get(i));
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";
        model(root);
        int own = assertions;
        recorded(root);
        System.out.println("PASS RequiredWordsTest: " + own + " assertions on the model and saving, " + (assertions - own) + " on the recorded engine exchange.");
    }
}
