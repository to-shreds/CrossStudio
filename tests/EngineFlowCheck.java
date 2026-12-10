package com.jon.crosswordstudio;

import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the scenes of FillFlowTest against the real engine in the embedded V8 runtime the phone
 * uses, with the production word list: the app's own request code (FillRequest, FillFlow) sends
 * every command, and the engine's real answers drive the grid. With "record" it also writes the
 * exchange to tests/fixtures/fill-flow/exchange-15.json, which FillFlowTest replays in the host
 * suite without an engine.
 *
 * It is not part of tests/run_java.py: the searches depend on the machine's speed. Run it after
 * `node engine/build.mjs` and `bash tooling/cloud_session.sh compile`:
 *
 *   java -cp build/model-regressions:.build-tools/json-20240303.jar:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar \
 *        com.jon.crosswordstudio.EngineFlowCheck . [record | 21]
 *
 * With "21" the scenes run on the first verified 21 x 21 layout of the catalog (not recorded, and
 * without scene 14, whose letters belong to the 15 x 15 layout).
 */
public final class EngineFlowCheck {
    /** open-15-2 of the layout catalog, and themed-daily-15-014 with the three locked answers of the benchmark case locked-conflict-15-1. */
    static final String[] ROWS = { "......#.....###", "......#......##", "......#........", "...#...#...#...", "....#.....#....", ".....#...#.....", "###.....#......", "...#.......#...", "......#.....###", ".....#...#.....", "....#.....#....", "...#...#...#...", "........#......", "##......#......", "###.....#......" };
    /**
     * open-15-2 with letters entered so that 1 Across can only be ADIDAS while 4 Down, which then
     * reads D, D, A, has no word. Each answer alone still has words, so only the search finds it.
     * The letters come from a fill the engine made, with the first row changed.
     */
    static final String[] KNOT = { "ADI.AS#.....###", "WANDER#......##", "INCASE#........", "NGO#SA.#...#...", "GIR.#S....#....", "SNE..#...#.....", "###.....#......", "...#.......#...", "......#.....###", ".....#...#.....", "....#.....#....", "...#...#...#...", "........#......", "##......#......", "###.....#......" };
    static final String[] CONFLICT = { "......##...#...", ".......#...#...", ".......#...#...", "GAMESETANDMATCH", "##...#...##...#", "...###......###", "....#...#......", "SHOWERWITHGIFTS", "......#...#....", "###......###...", "#...##...#...##", "TEMPORARYTATTOO", "...#...#.......", "...#...#.......", "...#...##......" };

    /** The engine, driven the way EngineController drives it: start, then steps of 18 ms until the search ends or its limit is reached. */
    static final class Live implements FillFlowTest.Engine, AutoCloseable {
        private final String root; private final V8Runtime runtime;
        private boolean loaded, qualityLoaded; private long revision;
        final JSONArray calls = new JSONArray(); long searches, searchMs;

        Live(String root) throws Exception {
            this.root = root;
            System.setProperty("javet.lib.loading.type", "custom");
            System.setProperty("javet.lib.loading.path", new File(root, ".build-tools/javet-host").getAbsolutePath());
            runtime = V8Host.getV8Instance().createV8Runtime();
            runtime.getExecutor(read("engine/dist/crossword-engine.js")).executeVoid();
        }
        String read(String path) throws Exception { return new String(Files.readAllBytes(new File(root, path).toPath()), StandardCharsets.UTF_8); }
        private JSONObject call(JSONObject command) throws Exception {
            return new JSONObject(runtime.getExecutor("CrosswordEngine.command(" + JSONObject.quote(command.toString()) + ")").executeString());
        }
        private void qualityInputs(JSONObject load) throws Exception {
            load.put("qualityTokens", read("data/quality-tokens.txt")).put("phraseLemmas", read("data/phrase-lemmas.txt")).put("scoreCorrections", read("data/score-corrections.txt"));
        }
        /** EngineController.initialize: the dictionary is built for the first request. */
        private void load(JSONObject first) throws Exception {
            JSONObject load = new JSONObject().put("op", "loadDictionary").put("text", read("data/wordlist.txt")).put("familiarTokens", read("data/familiar-tokens.txt"))
                .put("familiarExceptions", read("data/familiar-exceptions.txt")).put("curatedRules", read("data/curated-rules.txt"))
                .put("minScore", first.getInt("minScore")).put("banned", first.getJSONArray("banned")).put("familiarOnly", first.getBoolean("familiarOnly"));
            boolean quality = EngineController.needsQuality(first);
            if (quality) {
                qualityInputs(load);
                if (first.has("profile")) load.put("profile", first.getString("profile"));
                if (first.optBoolean("advanced")) load.put("advanced", true);
                if (first.has("ratings")) load.put("ratings", first.getJSONObject("ratings"));
            }
            JSONObject answer = call(load);
            if (!answer.optBoolean("ok", false)) throw new IllegalStateException(answer.optString("error", "The dictionary could not be loaded."));
            if (quality) qualityLoaded = true;
            loaded = true;
        }
        /** EngineController.ensureQuality. */
        private void ensureQuality() throws Exception {
            if (qualityLoaded) return;
            JSONObject load = new JSONObject().put("op", "loadQuality"); qualityInputs(load);
            load.put("familiarTokens", read("data/familiar-tokens.txt")).put("familiarExceptions", read("data/familiar-exceptions.txt"));
            JSONObject answer = call(load);
            if (!answer.optBoolean("ok", false)) throw new IllegalStateException(answer.optString("error", "The word-quality data could not be loaded."));
            qualityLoaded = true;
        }

        /** EngineController.startLatest and searchStep, with a fixed seed so that a run can be repeated. */
        public List<JSONObject> answers(JSONObject command, long stopAfterMs) throws Exception {
            if (!loaded) load(command);
            if (EngineController.needsQuality(command)) ensureQuality();
            long rev = ++revision, began = System.currentTimeMillis(), firstFillAt = 0, limitMs = FillRequest.limitMs(command);
            int seed = 7000 + (int) rev, serial = -1; boolean legacy = !command.has("policy");
            List<JSONObject> out = new ArrayList<>();
            JSONObject result = call(new JSONObject(command.toString()).put("op", "start").put("revision", rev).put("seed", seed));
            out.add(result);
            while (result.optBoolean("searching", false)) {
                result = call(new JSONObject().put("op", "step").put("revision", rev).put("budgetMs", 18));
                long now = System.currentTimeMillis();
                if (!result.isNull("solution") && result.optJSONArray("solution") != null && firstFillAt == 0) firstFillAt = now;
                int nextSerial = result.optInt("resultSerial", 0); boolean searching = result.optBoolean("searching", false);
                boolean budgetUsed = now - began >= limitMs || legacy && firstFillAt > 0 && now - firstFillAt >= 10000;
                if (budgetUsed && searching) { result.put("paused", true); result.put("searching", false); }
                if (nextSerial != serial || !searching || budgetUsed || result.optInt("steps") % 16 == 0) { serial = nextSerial; out.add(result); }
                // The constructor pressed Stop: the controller pauses and no further answer arrives.
                if (stopAfterMs > 0 && now - began >= stopAfterMs && searching && !budgetUsed) break;
            }
            searches++; searchMs += System.currentTimeMillis() - began;
            calls.put(new JSONObject().put("kind", "start").put("seed", seed).put("command", new JSONObject(command.toString())).put("answers", compact(out)));
            return out;
        }

        /** EngineController.query and candidates: a question about the search that ran last. */
        public JSONObject ask(JSONObject question) throws Exception {
            JSONObject answer = call(new JSONObject(question.toString()).put("revision", revision));
            calls.put(new JSONObject().put("kind", "ask").put("question", new JSONObject(question.toString())).put("answer", answer));
            return answer;
        }

        /**
         * What the recording keeps of one search, to stay small: the first answer, the first answer
         * with a fill, one improvement from the middle and the last answer, each exactly as the
         * engine gave it. The answers left out are progress counters and intermediate improvements;
         * the replay must still end every scene in the state the live run logged, and checks that.
         */
        private static JSONArray compact(List<JSONObject> answers) {
            List<JSONObject> distinct = new ArrayList<>(); String last = null;
            for (int i = 0; i < answers.size(); i++) {
                JSONObject a = answers.get(i);
                String key = a.optString("state") + a.optBoolean("searching") + a.optBoolean("paused") + a.optString("phase") + a.optString("policyState") + String.valueOf(a.opt("solution")) + String.valueOf(a.opt("diagnostics")) + String.valueOf(a.opt("policyDiagnostics"));
                if (!key.equals(last) || i == answers.size() - 1) distinct.add(a);
                last = key;
            }
            int firstFill = -1; for (int i = 0; i < distinct.size() && firstFill < 0; i++) if (distinct.get(i).optJSONArray("solution") != null) firstFill = i;
            int end = distinct.size() - 1, middle = firstFill < 0 ? -1 : (firstFill + end) / 2;
            JSONArray out = new JSONArray();
            for (int i = 0; i <= end; i++) if (i == 0 || i == firstFill || i == middle || i == end) out.put(distinct.get(i));
            return out;
        }
        public void close() throws Exception { runtime.close(); }
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : "."; boolean record = args.length > 1 && args[1].equals("record"), sunday = args.length > 1 && args[1].equals("21");
        // Quick search with its default allowance keeps a run short; everything else is the fresh-install default.
        Map<String, Object> prefs = new LinkedHashMap<>(); prefs.put("searchIntensity", "quick"); prefs.put("quickSeconds", 20);
        long began = System.currentTimeMillis();
        try (Live engine = new Live(root)) {
            List<String> excluded = new ArrayList<>();
            for (String line : engine.read("data/default-exclusions.txt").split("\\r?\\n")) { line = line.trim(); if (!line.isEmpty() && !line.startsWith("#")) { String word = Puzzle.normalizeWord(line); if (word.length() >= 3 && word.length() <= 21) excluded.add(word); } }
            String[] rows = ROWS;
            String[] legacyStarter = null;
            if (sunday) {
                JSONArray catalog = new JSONObject(engine.read("fixtures/layout-catalog.json")).getJSONArray("templates");
                for (int i = 0; i < catalog.length() && rows == ROWS; i++) {
                    JSONObject layout = catalog.getJSONObject(i);
                    if (layout.optInt("size") == 21 && layout.optBoolean("fillVerified")) { rows = FillFlowTest.rows(layout.getJSONArray("rows")); legacyStarter = LayoutAudit.parse(engine.read("fixtures/layout-audit.json")).starter(layout, Puzzle.FAMILIAR); System.out.println("Layout " + layout.getString("id")); }
                }
            }
            List<String> lines = new ArrayList<>();
            java.io.PrintStream out = new java.io.PrintStream(System.out, true, "UTF-8");
            FillFlowTest.scenes(engine, rows, CONFLICT, sunday ? null : KNOT, prefs, excluded, text -> { lines.add(text); out.println(text); }, legacyStarter);
            System.out.println("PASS EngineFlowCheck: " + FillFlowTest.assertions + " checks against the real engine, " + engine.searches + " searches in " + engine.searchMs / 1000 + " s, " + (System.currentTimeMillis() - began) / 1000 + " s in all.");
            if (record) {
                JSONObject fixture = new JSONObject().put("note", "Recorded by tests/EngineFlowCheck.java: the commands the app's request code sent to the real engine (production word list, embedded V8) and the answers it gave. Replayed by tests/FillFlowTest.java. Record again after a change to the requests or the scenes.")
                    .put("rows", new JSONArray(ROWS)).put("conflictRows", new JSONArray(CONFLICT)).put("knotRows", new JSONArray(KNOT)).put("prefs", new JSONObject(prefs)).put("excluded", new JSONArray(excluded)).put("log", new JSONArray(lines)).put("calls", engine.calls);
                File file = new File(root, "tests/fixtures/fill-flow/exchange-15.json"); file.getParentFile().mkdirs();
                Files.write(file.toPath(), (fixture.toString() + "\n").getBytes(StandardCharsets.UTF_8));
                System.out.println("Recorded " + engine.calls.length() + " calls, " + file.length() + " bytes: " + file);
            }
        }
    }
}
