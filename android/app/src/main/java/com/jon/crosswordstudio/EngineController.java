package com.jon.crosswordstudio;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.exceptions.JavetTerminatedException;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicLong;

/** Owns one embedded V8 runtime on a background thread. No network or WebView. */
public final class EngineController {
    public interface Listener { void update(long revision, JSONObject result); }
    public interface CandidateListener { void result(long revision, JSONObject result); }
    public interface ThemeListener { void update(long revision, JSONObject result); }
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("Crossword fill");
    private final Handler worker;
    private final Listener listener;
    private final Context context;
    private final AtomicLong versions = new AtomicLong();
    private volatile Request latest;
    private volatile ThemeRequest latestTheme;
    private volatile V8Runtime runtime;
    private volatile boolean evaluatingStep;
    private volatile long evaluatingRevision;
    private boolean ready, closed, qualityLoaded;
    private long runningRevision, beganAt, firstFillAt;
    private int serial;
    private JSONObject lastResult;
    private final Runnable begin = () -> startLatest();
    private final Runnable step = () -> searchStep();
    private final Runnable themeBegin = () -> startThemeLatest();
    private final Runnable themeStep = () -> searchThemeStep();

    /** A planner search: theme placement or repair. Both run on the one serialized worker. */
    private static final class ThemeRequest {
        final long revision; final JSONObject spec; final ThemeListener listener; final String op;
        ThemeRequest(long revision, JSONObject spec, ThemeListener listener, String op) { this.revision = revision; this.spec = spec; this.listener = listener; this.op = op; }
    }

    /** One fill search: the prepared start command (see {@link FillRequest}) and the overall time limit. */
    private static final class Request {
        final long revision;
        final JSONObject command;
        final long limitMs;
        Request(long revision, JSONObject command, long limitMs) { this.revision = revision; this.command = command; this.limitMs = limitMs; }
    }

    public EngineController(Context context, Listener listener) {
        this.context = context.getApplicationContext(); this.listener = listener;
        thread.start(); worker = new Handler(thread.getLooper());
        worker.post(() -> initialize());
    }

    private void initialize() {
        try {
            runtime = V8Host.getV8Instance().createV8Runtime();
            try (InputStream input = context.getAssets().open("crossword-engine.js")) {
                runtime.getExecutor(ProjectStore.read(input, 2000000)).executeVoid();
            }
            String words;
            try (InputStream input = context.getAssets().open("wordlist.txt")) { words = ProjectStore.read(input, 15000000); }
            Request initial = latest;
            JSONObject load = new JSONObject().put("op", "loadDictionary").put("text", words);
            try (InputStream input = context.getAssets().open("familiar-tokens.txt")) { load.put("familiarTokens", ProjectStore.read(input, 15000000)); }
            try (InputStream input = context.getAssets().open("familiar-exceptions.txt")) { load.put("familiarExceptions", ProjectStore.read(input, 1000000)); }
            // The Curated vocabulary's reviewed rules are small and always loaded, so a puzzle can switch to it at any time.
            try (InputStream input = context.getAssets().open("curated-rules.txt")) { load.put("curatedRules", ProjectStore.read(input, 1000000)); }
            boolean quality = false;
            if (initial != null) {
                JSONObject first = initial.command;
                load.put("minScore", first.getInt("minScore")).put("banned", first.getJSONArray("banned")).put("familiarOnly", first.getBoolean("familiarOnly"));
                // When the first search needs the word-quality inputs anyway (Advanced, repeated-word checks or
                // Curated), they are read in the same call, so the first vocabulary is built once and is the one
                // that search asks for.
                quality = needsQuality(first);
                if (quality) {
                    qualityInputs(load);
                    if (first.has("profile")) load.put("profile", first.getString("profile"));
                    if (first.optBoolean("advanced")) load.put("advanced", true);
                    if (first.has("ratings")) load.put("ratings", first.getJSONObject("ratings"));
                }
            }
            JSONObject loaded = call(load);
            if (!loaded.optBoolean("ok", false)) throw new IllegalStateException(loaded.optString("error", "The dictionary could not be loaded."));
            if (quality) qualityLoaded = true;
            ready = true;
            if (latestTheme != null) startThemeLatest(); else startLatest();
        } catch (Throwable error) { fail(versions.get(), "The offline filler could not start.", error); }
    }

    /**
     * Starts a fill search. The command comes from {@link FillRequest#start}: the grid, the letters
     * that hold, the hints and the options of {@link FillSettings#engineOptions}. It replaces any
     * search still running.
     */
    public long submit(JSONObject command, long limitMs) throws Exception {
        long revision = versions.incrementAndGet();
        latestTheme = null; worker.removeCallbacks(themeBegin); worker.removeCallbacks(themeStep);
        latest = new Request(revision, new JSONObject(command.toString()), limitMs);
        interruptStaleStep(revision);
        worker.removeCallbacks(begin); worker.removeCallbacks(step);
        worker.postDelayed(begin, 90);
        return revision;
    }

    public void pause() {
        long revision = versions.incrementAndGet(); latest = null; latestTheme = null;
        interruptStaleStep(revision);
        worker.removeCallbacks(begin); worker.removeCallbacks(step);
        worker.removeCallbacks(themeBegin); worker.removeCallbacks(themeStep);
    }

    public long submitTheme(JSONObject spec, ThemeListener listener) { return submitPlanner(spec, listener, "theme"); }

    /** Improve fill proposals for the exact grid and fill in the spec. Nothing is applied by the engine. */
    public long submitImprove(JSONObject spec, ThemeListener listener) { return submitPlanner(spec, listener, "improve"); }

    /**
     * A read-only question about the current fill search (alternatives or a policy report). It is
     * answered only while that search's revision is still the newest, so stale answers never arrive.
     */
    public void query(long revision, JSONObject command, CandidateListener callback) {
        worker.post(() -> {
            if (!ready || closed || revision != runningRevision || revision != versions.get()) return;
            try {
                JSONObject result = call(new JSONObject(command.toString()).put("revision", revision));
                main.post(() -> { if (!closed && revision == versions.get()) callback.result(revision, result); });
            } catch (Throwable error) { android.util.Log.e("CrosswordStudio", "Engine query failed", error); }
        });
    }

    /**
     * A stateless, read-only review for the Quality screen: the quality review of one complete
     * grid, or, when the command names the wordFamilies operation, the repeated-word check of the
     * complete answers of a partly filled grid. It loads the word-quality inputs if needed and
     * never changes or restarts the fill search.
     */
    public void review(JSONObject command, CandidateListener callback) {
        worker.post(() -> {
            if (!ready || closed) { main.post(() -> callback.result(-1, null)); return; }
            try {
                ensureQuality();
                JSONObject request = new JSONObject(command.toString());
                if (!"wordFamilies".equals(request.optString("op"))) request.put("op", "qualityReview");
                JSONObject result = call(request);
                main.post(() -> { if (!closed) callback.result(0, result); });
            } catch (Throwable error) {
                android.util.Log.e("CrosswordStudio", "Quality review failed", error);
                main.post(() -> { if (!closed) callback.result(-1, null); });
            }
        });
    }

    /** Repair proposals for the exact grid in the spec. Nothing is applied by the engine. */
    public long submitRepair(JSONObject spec, ThemeListener listener) { return submitPlanner(spec, listener, "repair"); }

    /** Required words: fills that hold every word of the list (see {@link RequiredWords#command}). Nothing is applied by the engine. */
    public long submitRequired(JSONObject spec, ThemeListener listener) { return submitPlanner(spec, listener, "required"); }

    /**
     * A stateless reading of a required-word list against the grid in the command (requiredCheck).
     * It starts nothing and leaves a running search alone; the command carries the vocabulary of
     * the puzzle, which is the one any search of that puzzle runs with. The answer is null when it
     * could not run.
     */
    public void requiredCheck(JSONObject command, CandidateListener callback) {
        worker.post(() -> {
            if (!ready || closed) { main.post(() -> callback.result(-1, null)); return; }
            try {
                if (needsQuality(command)) ensureQuality();
                JSONObject result = call(new JSONObject(command.toString()).put("op", "requiredCheck"));
                main.post(() -> { if (!closed) callback.result(0, result); });
            } catch (Throwable error) {
                android.util.Log.e("CrosswordStudio", "Required words check failed", error);
                main.post(() -> { if (!closed) callback.result(-1, null); });
            }
        });
    }

    private long submitPlanner(JSONObject spec, ThemeListener listener, String op) {
        long revision = versions.incrementAndGet(); latest = null;
        latestTheme = new ThemeRequest(revision, spec, listener, op); interruptStaleStep(revision);
        worker.removeCallbacks(begin); worker.removeCallbacks(step); worker.removeCallbacks(themeBegin); worker.removeCallbacks(themeStep);
        worker.post(themeBegin); return revision;
    }
    private void startThemeLatest() {
        ThemeRequest request = latestTheme;
        if (!ready || closed || request == null || request.revision != versions.get()) return;
        try {
            runningRevision = request.revision;
            if (needsQuality(request.spec)) ensureQuality();
            JSONObject command = new JSONObject(request.spec.toString()).put("op", request.op + "Start").put("revision", request.revision);
            JSONObject result = call(command); emitTheme(request, result);
            if (result.optBoolean("searching")) worker.post(themeStep);
        } catch (Throwable error) {
            if (error instanceof JavetTerminatedException) { restartAfterCancellation(); return; }
            themeError(request, error);
        }
    }
    private void searchThemeStep() {
        ThemeRequest request = latestTheme;
        if (closed || request == null || request.revision != versions.get()) return;
        try {
            JSONObject result; evaluatingRevision = request.revision; evaluatingStep = true;
            try { result = call(new JSONObject().put("op", request.op + "Step").put("revision", request.revision).put("budgetMs", 18)); }
            finally { evaluatingStep = false; }
            if (request.revision != versions.get()) return;
            emitTheme(request, result);
            if (result.optBoolean("searching")) worker.postDelayed(themeStep, 2);
        } catch (Throwable error) {
            evaluatingStep = false;
            if (error instanceof JavetTerminatedException) { restartAfterCancellation(); return; }
            themeError(request, error);
        }
    }
    private void emitTheme(ThemeRequest request, JSONObject result) {
        main.post(() -> { if (!closed && latestTheme == request && request.revision == versions.get()) request.listener.update(request.revision, result); });
    }
    private void themeError(ThemeRequest request, Throwable error) {
        try { emitTheme(request, new JSONObject().put("state", "error").put("searching", false).put("error", error.getMessage() == null ? ("repair".equals(request.op) ? "Repair search failed." : "required".equals(request.op) ? "Required words search failed." : "Theme search failed.") : error.getMessage())); }
        catch (Exception ignored) { }
    }

    private void interruptStaleStep(long revision) {
        V8Runtime current = runtime;
        if (current != null && evaluatingStep && evaluatingRevision < revision) {
            try { current.terminateExecution(); } catch (Throwable ignored) { }
        }
    }

    private void startLatest() {
        if (!ready || closed) return;
        Request request = latest;
        if (request == null || request.revision != versions.get()) return;
        if (runningRevision == request.revision) return;
        worker.removeCallbacks(step);
        runningRevision = request.revision; beganAt = SystemClock.elapsedRealtime(); firstFillAt = 0; serial = -1;
        try {
            if (needsQuality(request.command)) ensureQuality();
            JSONObject command = new JSONObject(request.command.toString()).put("op", "start").put("revision", request.revision)
                .put("seed", (int) (System.nanoTime() & 0x7fffffff));
            lastResult = call(command);
            emit(request.revision, lastResult);
            if (lastResult.optBoolean("searching", false)) worker.post(step);
        } catch (Throwable error) {
            if (error instanceof JavetTerminatedException) { restartAfterCancellation(); return; }
            fail(request.revision, "The fill search stopped unexpectedly. Your entries are saved.", error);
        }
    }

    private void searchStep() {
        Request request = latest;
        if (closed || request == null || request.revision != runningRevision || request.revision != versions.get()) { startLatest(); return; }
        try {
            JSONObject result;
            evaluatingRevision = request.revision; evaluatingStep = true;
            try { result = call(new JSONObject().put("op", "step").put("revision", request.revision).put("budgetMs", 18)); }
            finally { evaluatingStep = false; }
            if (request.revision != versions.get()) { startLatest(); return; }
            lastResult = result;
            long now = SystemClock.elapsedRealtime();
            if (!result.isNull("solution") && result.optJSONArray("solution") != null && firstFillAt == 0) firstFillAt = now;
            int nextSerial = result.optInt("resultSerial", 0);
            boolean searching = result.optBoolean("searching", false);
            // The 0.4.1 path keeps optimizing for 10 s after the first fill. The 1.0 search modes
            // carry their own allowance inside the engine, so only the overall limit applies.
            boolean legacy = !request.command.has("policy");
            boolean budgetUsed = now - beganAt >= request.limitMs || legacy && firstFillAt > 0 && now - firstFillAt >= 10000;
            if (budgetUsed && searching) { result.put("paused", true); result.put("searching", false); }
            if (nextSerial != serial || !searching || budgetUsed || result.optInt("steps") % 16 == 0) {
                serial = nextSerial; emit(request.revision, result);
            }
            if (searching && !budgetUsed) worker.postDelayed(step, 2);
        } catch (Throwable error) {
            evaluatingStep = false;
            if (error instanceof JavetTerminatedException) { restartAfterCancellation(); return; }
            if (request.revision != versions.get()) { startLatest(); return; }
            fail(request.revision, "The fill search stopped unexpectedly. Your entries are saved.", error);
        }
    }

    private void restartAfterCancellation() {
        // A cancellation can arrive just after an old step ends. It must never
        // turn the newest edit into a permanent error.
        runningRevision = 0;
        worker.removeCallbacks(step); worker.removeCallbacks(begin);
        worker.removeCallbacks(themeStep); worker.removeCallbacks(themeBegin);
        if (!closed && latestTheme != null) worker.post(themeBegin);
        else if (!closed && latest != null) worker.post(begin);
    }

    /**
     * Words that fit one answer. cells are the letters to match (see {@link FillRequest#candidateCells}),
     * whichever search is running; null matches the letters that search was started with.
     */
    public void candidates(long revision, int cell, boolean across, String[] cells, CandidateListener callback) {
        worker.post(() -> {
            if (!ready || closed || revision != runningRevision || revision != versions.get()) return;
            try {
                JSONObject command = new JSONObject().put("op", "candidates").put("revision", revision).put("cell", cell)
                    .put("direction", across ? 0 : 1).put("limit", 100);
                if (cells != null) command.put("cells", new JSONArray(cells));
                JSONObject result = call(command);
                main.post(() -> { if (!closed && revision == versions.get()) callback.result(revision, result); });
            } catch (Throwable error) { fail(revision, "Word suggestions could not be loaded.", error); }
        });
    }

    /** Advanced scoring, repeated-word checks and the Curated vocabulary all read the word-quality data. */
    static boolean needsQuality(JSONObject options) {
        JSONObject policy = options.optJSONObject("policy");
        return options.optBoolean("advanced") || policy != null && !"off".equals(policy.optString("duplication", "off")) || Puzzle.CURATED.equals(options.optString("profile"));
    }

    /** The word-quality inputs, for the dictionary load or for a later loadQuality call. */
    private void qualityInputs(JSONObject load) throws Exception {
        try (InputStream input = context.getAssets().open("quality-tokens.txt")) { load.put("qualityTokens", ProjectStore.read(input, 5000000)); }
        try (InputStream input = context.getAssets().open("phrase-lemmas.txt")) { load.put("phraseLemmas", ProjectStore.read(input, 5000000)); }
        try (InputStream input = context.getAssets().open("score-corrections.txt")) { load.put("scoreCorrections", ProjectStore.read(input, 1000000)); }
    }

    /** The word-quality data is read only when Advanced fill, repeated-word checks or Curated are first used. */
    private void ensureQuality() throws Exception {
        if (qualityLoaded) return;
        JSONObject load = new JSONObject().put("op", "loadQuality");
        qualityInputs(load);
        try (InputStream input = context.getAssets().open("familiar-tokens.txt")) { load.put("familiarTokens", ProjectStore.read(input, 15000000)); }
        try (InputStream input = context.getAssets().open("familiar-exceptions.txt")) { load.put("familiarExceptions", ProjectStore.read(input, 1000000)); }
        JSONObject loaded = call(load);
        if (!loaded.optBoolean("ok", false)) throw new IllegalStateException(loaded.optString("error", "The Advanced fill data could not be loaded."));
        qualityLoaded = true;
    }

    private JSONObject call(JSONObject command) throws Exception {
        String script = "CrosswordEngine.command(" + JSONObject.quote(command.toString()) + ")";
        String answer = runtime.getExecutor(script).executeString();
        return new JSONObject(answer);
    }

    private void emit(long revision, JSONObject data) {
        main.post(() -> { if (!closed && revision == versions.get()) listener.update(revision, data); });
    }

    private void fail(long revision, String message, Throwable error) {
        android.util.Log.e("CrosswordStudio", message, error);
        try { emit(revision, new JSONObject().put("state", "error").put("message", message).put("detail", error.getClass().getSimpleName())); }
        catch (Exception ignored) { }
    }

    public void close() {
        pause(); closed = true;
        worker.post(() -> { try { if (runtime != null) runtime.close(); } catch (Exception ignored) {} finally { thread.quitSafely(); } });
    }
}
