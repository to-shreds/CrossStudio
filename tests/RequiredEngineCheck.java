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
 * Runs the scenes of RequiredWordsTest against the real engine in the embedded V8 runtime the phone
 * uses, with the production word list: the app's own request code (RequiredWords, FillRequest,
 * FillFlow) sends every command, and the engine's real answers drive the model. With "record" it
 * also writes the exchange to tests/fixtures/required/exchange-15.json, which RequiredWordsTest
 * replays in the host suite without an engine.
 *
 * It is not part of tests/run_java.py: the searches depend on the machine's speed. Run it after
 * `node engine/build.mjs` and `bash tooling/cloud_session.sh compile`:
 *
 *   java -cp build/model-regressions:.build-tools/json-20240303.jar:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar \
 *        com.jon.crosswordstudio.RequiredEngineCheck . [record]
 */
public final class RequiredEngineCheck {
    /** The engine, driven the way EngineController drives it: one serialized caller, searches in steps of 18 ms. */
    static final class Live implements RequiredWordsTest.Engine, AutoCloseable {
        private final String root; private final V8Runtime runtime;
        private final String rules;
        private boolean loaded, qualityLoaded; private long revision;
        final JSONArray calls = new JSONArray(); long searches, searchMs;

        Live(String root) throws Exception { this(root, "data/curated-rules.txt"); }
        Live(String root, String rules) throws Exception {
            this.root = root; this.rules = rules;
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
        /**
         * EngineController.initialize. first is the fill request waiting when the engine starts, or
         * null when the first thing asked is a list check or a placement search: the dictionary is
         * then loaded without a vocabulary, and each request selects its own.
         */
        private void load(JSONObject first) throws Exception {
            JSONObject load = new JSONObject().put("op", "loadDictionary").put("text", read("data/wordlist.txt")).put("familiarTokens", read("data/familiar-tokens.txt"))
                .put("familiarExceptions", read("data/familiar-exceptions.txt")).put("curatedRules", read(rules));
            boolean quality = false;
            if (first != null) {
                load.put("minScore", first.getInt("minScore")).put("banned", first.getJSONArray("banned")).put("familiarOnly", first.getBoolean("familiarOnly"));
                quality = EngineController.needsQuality(first);
                if (quality) {
                    qualityInputs(load);
                    if (first.has("profile")) load.put("profile", first.getString("profile"));
                    if (first.optBoolean("advanced")) load.put("advanced", true);
                    if (first.has("ratings")) load.put("ratings", first.getJSONObject("ratings"));
                }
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

        /** EngineController.requiredCheck. */
        public JSONObject check(JSONObject command) throws Exception {
            if (!loaded) load(null);
            if (EngineController.needsQuality(command)) ensureQuality();
            JSONObject answer = call(new JSONObject(command.toString()).put("op", "requiredCheck"));
            calls.put(new JSONObject().put("kind", "check").put("command", new JSONObject(command.toString())).put("answer", answer));
            return answer;
        }

        /**
         * EngineController.submitRequired: requiredStart, then requiredStep until the search ends.
         * The seed is fixed so that a run can be repeated; the app sends a fresh one. With
         * stopAfterSteps the caller stops asking, as EngineController.pause does.
         */
        public List<JSONObject> plan(JSONObject command, int stopAfterSteps) throws Exception {
            if (!loaded) load(null);
            if (EngineController.needsQuality(command)) ensureQuality();
            long rev = ++revision, began = System.currentTimeMillis(); int seed = 7000 + (int) rev, steps = 0;
            List<JSONObject> out = new ArrayList<>();
            JSONObject result = call(new JSONObject(command.toString()).put("op", "requiredStart").put("revision", rev).put("seed", seed));
            out.add(result);
            while (result.optBoolean("searching", false) && (stopAfterSteps == 0 || steps < stopAfterSteps)) {
                result = call(new JSONObject().put("op", "requiredStep").put("revision", rev).put("budgetMs", 18));
                out.add(result); steps++;
                if (System.currentTimeMillis() - began > 240000) throw new IllegalStateException("A required-word search ran past four minutes.");
            }
            searches++; searchMs += System.currentTimeMillis() - began;
            // The recording keeps the first answer and the last, each exactly as the engine gave it.
            List<JSONObject> kept = new ArrayList<>(); kept.add(out.get(0)); if (out.size() > 1) kept.add(out.get(out.size() - 1));
            calls.put(new JSONObject().put("kind", "plan").put("seed", seed).put("stopAfterSteps", stopAfterSteps).put("steps", steps).put("command", new JSONObject(command.toString())).put("answers", new JSONArray(kept)));
            return kept;
        }

        /** EngineController.startLatest and searchStep, with a fixed seed. */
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
                if (stopAfterMs > 0 && now - began >= stopAfterMs && searching && !budgetUsed) break;
            }
            searches++; searchMs += System.currentTimeMillis() - began;
            List<JSONObject> kept = compact(out);
            calls.put(new JSONObject().put("kind", "start").put("seed", seed).put("command", new JSONObject(command.toString())).put("answers", new JSONArray(kept)));
            return kept;
        }

        public JSONObject ask(JSONObject question) throws Exception {
            JSONObject answer = call(new JSONObject(question.toString()).put("revision", revision));
            calls.put(new JSONObject().put("kind", "ask").put("question", new JSONObject(question.toString())).put("answer", answer));
            return answer;
        }

        /**
         * What the recording keeps of one fill search, to stay small: the first answer, the first
         * with a fill, one from the middle and the last, each exactly as the engine gave it. The
         * live run reads the same answers, so both runs see the same exchange.
         */
        private static List<JSONObject> compact(List<JSONObject> answers) {
            List<JSONObject> distinct = new ArrayList<>(); String last = null;
            for (int i = 0; i < answers.size(); i++) {
                JSONObject a = answers.get(i);
                String key = a.optString("state") + a.optBoolean("searching") + a.optBoolean("paused") + a.optString("phase") + a.optString("policyState") + String.valueOf(a.opt("solution")) + String.valueOf(a.opt("diagnostics")) + String.valueOf(a.opt("policyDiagnostics"));
                if (!key.equals(last) || i == answers.size() - 1) distinct.add(a);
                last = key;
            }
            int firstFill = -1; for (int i = 0; i < distinct.size() && firstFill < 0; i++) if (distinct.get(i).optJSONArray("solution") != null) firstFill = i;
            int end = distinct.size() - 1, middle = firstFill < 0 ? -1 : (firstFill + end) / 2;
            List<JSONObject> out = new ArrayList<>();
            for (int i = 0; i <= end; i++) if (i == 0 || i == firstFill || i == middle || i == end) out.add(distinct.get(i));
            return out;
        }
        public void close() throws Exception { runtime.close(); }
    }

    /** Actual app commands with the current editorial vocabulary, both sizes and checked starters. */
    private static void current(String root, Map<String,Object> prefs) throws Exception {
        try (Live engine = new Live(root)) {
            JSONArray catalog=new JSONObject(engine.read("fixtures/layout-catalog.json")).getJSONArray("templates");
            LayoutAudit audit=LayoutAudit.parse(engine.read("fixtures/layout-audit.json"));
            java.util.List<String> excluded=new java.util.ArrayList<>();
            for(String word:engine.read("data/default-exclusions.txt").split("\\s+")) if(word.matches("[A-Z]+")) excluded.add(word);
            for(String id:new String[]{"open-15-2","original-21-4"}) {
                JSONObject t=LayoutAuditTest.catalogLayout(catalog,id);
                Puzzle p=FillFlowTest.layout(FillFlowTest.rows(t.getJSONArray("rows"))); p.setProfile(Puzzle.CURATED);
                String[] witness=audit.starter(t,p.profile()); p.setWitness(witness); p.keepAll();
                java.util.LinkedHashSet<String> words=new java.util.LinkedHashSet<>();
                for(Puzzle.Entry e:p.entries()) if(words.size()<4) words.add(p.displayedWord(e));
                for(Puzzle.Entry e:p.entries()) p.lock(e);
                RequiredWordsTest.Bench b=new RequiredWordsTest.Bench(engine,FillSettings.from(prefs),new WordRatings(null,null,excluded),p,catalog);
                if (!b.type(String.join("\n",words)).ready()) throw new AssertionError("Current list check "+id);
                RequiredWords.Snapshot plans=b.search(RequiredWords.Search.anywhere(),0);
                if(plans.results.isEmpty() || !RequiredWordsTest.holdsAll(p,plans.results.get(0))) throw new AssertionError("Current placement "+id+" "+plans.headline());
                b.apply(plans.results.get(0)); if(!java.util.Arrays.equals(b.p.shownCells(),witness)||!b.undo(false)||!b.undo(true)) throw new AssertionError("Current apply or undo "+id);
                System.out.println("PASS current Curated "+id+" list check, verified placement with four required answers, preserved locks, Apply, Undo and Redo.");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : "."; boolean record = args.length > 1 && args[1].equals("record");
        // Quick search with its default allowance keeps a run short; everything else is the fresh-install default.
        Map<String, Object> prefs = new LinkedHashMap<>(); prefs.put("searchIntensity", "quick"); prefs.put("quickSeconds", 20);
        current(root,prefs);
        long began = System.currentTimeMillis();
        try (Live engine = new Live(root,"tests/fixtures/vocabulary-1.1.0/curated-rules.txt")) {
            List<String> excluded = new ArrayList<>();
            for (String line : engine.read("data/default-exclusions.txt").split("\\r?\\n")) { line = line.trim(); if (!line.isEmpty() && !line.startsWith("#")) { String word = Puzzle.normalizeWord(line); if (word.length() >= 3 && word.length() <= 21) excluded.add(word); } }
            // The gallery layouts a new layout must differ from: the first four of 15 x 15 keep the recording small.
            JSONArray all = new JSONObject(engine.read("fixtures/layout-catalog.json")).getJSONArray("templates"), catalog = new JSONArray();
            for (int i = 0; i < all.length() && catalog.length() < 4; i++) {
                JSONObject t = all.getJSONObject(i);
                if (t.optInt("size", t.optInt("width")) == 15 && t.optJSONArray("rows") != null) catalog.put(new JSONObject().put("id", t.getString("id")).put("size", 15).put("rows", t.getJSONArray("rows")));
            }
            String[] rows = RequiredWordsTest.EngineRows.ROWS;
            List<String> lines = new ArrayList<>();
            java.io.PrintStream out = new java.io.PrintStream(System.out, true, "UTF-8");
            RequiredWordsTest.scenes(engine, rows, prefs, excluded, catalog, text -> { lines.add(text); out.println(text); });
            System.out.println("PASS RequiredEngineCheck: " + RequiredWordsTest.assertions + " checks against the real engine, " + engine.searches + " searches in " + engine.searchMs / 1000 + " s, " + (System.currentTimeMillis() - began) / 1000 + " s in all.");
            if (record) {
                JSONObject fixture = new JSONObject().put("note", "Recorded by tests/RequiredEngineCheck.java: the commands the app's request code sent to the real engine (production word list, embedded V8) and the answers it gave. Replayed by tests/RequiredWordsTest.java. Record again after a change to the requests or the scenes.")
                    .put("rows", new JSONArray(rows)).put("prefs", new JSONObject(prefs)).put("excluded", new JSONArray(excluded)).put("catalog", catalog).put("log", new JSONArray(lines)).put("calls", engine.calls);
                File file = new File(root, "tests/fixtures/required/exchange-15.json"); file.getParentFile().mkdirs();
                Files.write(file.toPath(), (fixture.toString() + "\n").getBytes(StandardCharsets.UTF_8));
                System.out.println("Recorded " + engine.calls.length() + " calls, " + file.length() + " bytes: " + file);
            }
        }
    }
}
