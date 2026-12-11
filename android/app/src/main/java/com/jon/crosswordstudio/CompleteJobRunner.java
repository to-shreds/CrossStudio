package com.jon.crosswordstudio;

import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Runs Complete Puzzle jobs in a Javet V8 runtime that this object owns, apart from any WebView.
 * The runtime holds CrossWeb's compiled Complete Puzzle runtime and construction engine
 * (complete-job-runtime.js, the same orchestration the browser Worker runs). This class is its
 * event loop: it delivers timers, clue responses and control changes, and reads back requests,
 * checkpoints and progress. Nothing else is exposed to the script: no Java objects are bound into
 * V8, and the only network access is a GET of one answer's clue history, checked here before it is
 * made. Every V8 call happens on the thread that calls {@link #open} and {@link #run}.
 *
 * No Android classes are used, so the host harness (tooling/V8CompleteJobTest.java) runs this same
 * class on a desktop JVM.
 */
final class CompleteJobRunner implements AutoCloseable {
    /** The clue service's address is defined once, in ReferenceLookup; requests are checked there too. */
    static final String CLUE_BASE = ReferenceLookup.BASE;
    static final String USER_AGENT = ReferenceTools.USER_AGENT;
    static final String RUNTIME = "complete-job-runtime.js";
    static final String[] DATA = {"wordlist.txt", "familiar-tokens.txt", "familiar-exceptions.txt", "curated-rules.txt",
        "quality-tokens.txt", "phrase-lemmas.txt", "score-corrections.txt", "default-exclusions.txt"};
    private static final int MAX_BYTES = 2000000, MAX_IN_FLIGHT = 10;

    interface Assets { String read(String name) throws IOException; }
    interface Listener {
        /** A new checkpoint exists; {@link CompleteJobRunner#checkpointJson} returns it. Called on the job thread. */
        void checkpoint(CompleteJobRunner runner);
        void progress(String viewJson);
    }
    interface Opener { HttpURLConnection open(URL url) throws IOException; }

    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private final ScheduledExecutorService timers = Executors.newSingleThreadScheduledExecutor(daemon("complete-timer"));
    private final ThreadPoolExecutor http = new ThreadPoolExecutor(MAX_IN_FLIGHT, MAX_IN_FLIGHT, 30, TimeUnit.SECONDS,
        new LinkedBlockingQueue<Runnable>(), daemon("complete-clues"));
    private final ConcurrentHashMap<Integer, AtomicReference<HttpURLConnection>> requests = new ConcurrentHashMap<>();
    private final String endpoint;
    private final Opener opener;
    private V8Runtime runtime;
    private volatile boolean closed;

    /** endpoint replaces {@link #CLUE_BASE} for the actual request; the app passes CLUE_BASE itself. */
    CompleteJobRunner(String endpoint, Opener opener) {
        this.endpoint = endpoint; this.opener = opener;
        http.allowCoreThreadTimeOut(true);
    }
    CompleteJobRunner() { this(CLUE_BASE, url -> (HttpURLConnection) url.openConnection()); }

    private static ThreadFactory daemon(String name) {
        return task -> { Thread thread = new Thread(task, name); thread.setDaemon(true); return thread; };
    }

    /** Creates the runtime and loads the engine with its vocabulary; returns the engine's report. */
    JSONObject open(Assets assets) throws Exception {
        runtime = V8Host.getV8Instance().createV8Runtime();
        runtime.getExecutor(assets.read(RUNTIME)).executeVoid();
        // An object literal of quoted texts, so the vocabulary is escaped once, not twice.
        StringBuilder script = new StringBuilder("CrossStudioJob.initialize({");
        for (int i = 0; i < DATA.length; i++) {
            if (i > 0) script.append(',');
            script.append(JSONObject.quote(DATA[i])).append(':').append(JSONObject.quote(assets.read(DATA[i])));
        }
        return new JSONObject(call(script.append("})").toString()));
    }
    private String call(String script) throws Exception {
        if (closed) throw new IllegalStateException("The job runtime is closed.");
        String result = runtime.getExecutor(script).executeString();
        runtime.await();
        return result;
    }
    private void exec(String script) throws Exception {
        if (closed) throw new IllegalStateException("The job runtime is closed.");
        runtime.getExecutor(script).executeVoid();
        runtime.await();
    }

    /** The shared lifecycle rules (src/jobs/complete/lifecycle.ts), each taking and returning a checkpoint. */
    String view(String stateJson) throws Exception { return call("CrossStudioJob.view(" + JSONObject.quote(stateJson) + ")"); }
    String markInterrupted(String stateJson, String message) throws Exception {
        return call("CrossStudioJob.markInterrupted(" + JSONObject.quote(stateJson) + "," + JSONObject.quote(message) + ")");
    }
    String markHostFailure(String stateJson, String cause) throws Exception {
        return call("CrossStudioJob.markHostFailure(" + JSONObject.quote(stateJson) + "," + JSONObject.quote(cause) + ")");
    }
    String prepareResume(String stateJson, long extraMs) throws Exception {
        return call("CrossStudioJob.prepareResume(" + JSONObject.quote(stateJson) + "," + extraMs + ")");
    }
    String markStopped(String stateJson) throws Exception { return call("CrossStudioJob.markStopped(" + JSONObject.quote(stateJson) + ")"); }
    /** The latest checkpoint of the running job. Job thread only. */
    String checkpointJson() throws Exception { return call("CrossStudioJob.checkpointJson()"); }

    /** Pause or stop the running job. Any thread. */
    void control(String value) {
        if (!"run".equals(value) && !"pause".equals(value) && !"stop".equals(value)) throw new IllegalArgumentException(value);
        events.offer("{\"type\":\"control\",\"value\":\"" + value + "\"}");
    }

    /**
     * Runs or continues a job from its checkpoint until it completes, is exhausted, reaches its
     * time limit, loses its clue source, fails, or is paused or stopped. Returns the final state.
     */
    String run(String stateJson, Listener listener) throws Exception {
        events.clear();
        exec("CrossStudioJob.start(" + JSONObject.quote(stateJson) + ")");
        for (;;) {
            JSONArray out = new JSONArray(call("CrossStudioJob.drainOutbox()"));
            for (int i = 0; i < out.length(); i++) {
                JSONObject message = out.getJSONObject(i);
                switch (message.getString("type")) {
                    case "timer": schedule(message.getInt("id"), message.getLong("ms")); break;
                    case "http": fetch(message.getInt("id"), message.getString("url")); break;
                    case "abortHttp": abort(message.getInt("id")); break;
                    case "checkpoint": listener.checkpoint(this); break;
                    case "progress": listener.progress(message.getJSONObject("view").toString()); break;
                    case "finished": cancelAll(); return message.getString("state");
                    case "error": cancelAll(); throw new IllegalStateException(message.getString("message"));
                    default: throw new IllegalStateException("Unknown runtime message " + message.getString("type"));
                }
            }
            String event = events.poll(1, TimeUnit.SECONDS);
            if (closed) throw new IllegalStateException("The job runtime is closed.");
            if (event == null) {
                if (!"true".equals(call("String(CrossStudioJob.running())"))) throw new IllegalStateException("The search ended without a result.");
                continue;
            }
            exec("CrossStudioJob.deliver(" + JSONObject.quote(event) + ")");
        }
    }

    private void schedule(int id, long ms) {
        final String event = "{\"type\":\"timer\",\"id\":" + id + "}";
        if (ms <= 0) events.offer(event);
        else timers.schedule(() -> { events.offer(event); }, ms, TimeUnit.MILLISECONDS);
    }
    /** One HTTP result as the runtime reads it (src/platform/android/jobRuntime.ts). */
    static final class Reply {
        final int id; int status; String retryAfter, body, error;
        Reply(int id) { this.id = id; }
        String json() {
            StringBuilder out = new StringBuilder("{\"type\":\"http\",\"id\":").append(id).append(",\"status\":").append(status);
            if (retryAfter != null) out.append(",\"retryAfter\":").append(JSONObject.quote(retryAfter));
            if (body != null) out.append(",\"body\":").append(JSONObject.quote(body));
            if (error != null) out.append(",\"error\":").append(JSONObject.quote(error));
            return out.append('}').toString();
        }
    }
    private void fetch(final int id, String url) {
        final Reply reply = new Reply(id);
        final String target;
        // Only the service's address followed by one complete answer is ever requested.
        try { target = endpoint + ReferenceLookup.answerOf(url); }
        catch (IllegalArgumentException refused) { reply.error = "refused"; events.offer(reply.json()); return; }
        final AtomicReference<HttpURLConnection> connection = new AtomicReference<>();
        requests.put(id, connection);
        http.execute(() -> {
            if (!requests.containsKey(id)) return;
            attempt(target, connection, reply);
            if (requests.remove(id) != null) events.offer(reply.json());
        });
    }
    private void abort(int id) {
        AtomicReference<HttpURLConnection> connection = requests.remove(id);
        HttpURLConnection open = connection == null ? null : connection.getAndSet(null);
        if (open != null) open.disconnect();
    }
    private void cancelAll() { for (Integer id : requests.keySet()) abort(id); }

    /** One GET for one answer: two fixed headers, no body, no cookies, no redirects. Never throws. */
    private void attempt(String url, AtomicReference<HttpURLConnection> open, Reply reply) {
        HttpURLConnection connection = null;
        try {
            connection = opener.open(new URL(url));
            open.set(connection);
            connection.setRequestMethod("GET"); connection.setConnectTimeout(10000); connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false); connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json"); connection.setRequestProperty("User-Agent", USER_AGENT);
            int status = connection.getResponseCode();
            reply.status = status;
            if (status != 200) { reply.retryAfter = connection.getHeaderField("Retry-After"); return; }
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count, total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) { reply.error = "too-large"; return; }
                    output.write(buffer, 0, count);
                }
                reply.body = new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (SocketTimeoutException timeout) {
            reply.status = 0; reply.error = "timeout";
        } catch (IOException | RuntimeException error) {
            // No response, or one that broke off: the network, not this answer.
            reply.status = 0; reply.error = "network";
        } finally {
            open.set(null);
            if (connection != null) connection.disconnect();
        }
    }

    @Override public void close() {
        closed = true;
        timers.shutdownNow(); http.shutdownNow(); cancelAll();
        if (runtime != null) {
            try { runtime.close(); } catch (Exception ignored) { }
            runtime = null;
        }
    }
}
