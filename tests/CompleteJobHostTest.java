package com.jon.crosswordstudio;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The Android background search on a desktop JVM: CompleteJobRunner and CompleteJobStore (the
 * classes the service uses), real Javet V8, CrossWeb's compiled runtime from shared/crossweb, the
 * app's vocabulary from data/, and a local stand-in for the clue source. No Android classes run.
 */
public final class CompleteJobHostTest {
    static final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    static final AtomicInteger inFlight = new AtomicInteger(), peak = new AtomicInteger();
    static String noHistory, rateLimited;

    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    static String read(String path) throws java.io.IOException { return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8); }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";
        System.setProperty("javet.lib.loading.type", "custom");
        System.setProperty("javet.lib.loading.path", new File(root, ".build-tools/javet-host").getAbsolutePath());
        JSONObject fixture = new JSONObject(read(root + "/tests/fixtures/complete-job/original-15-1.json"));
        noHistory = fixture.getString("noHistory"); rateLimited = fixture.getString("rateLimited");
        String job = fixture.getJSONObject("job").toString();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(16, task -> { Thread t = new Thread(task, "stand-in-clues"); t.setDaemon(true); return t; });
        server.setExecutor(pool);
        server.createContext("/api/clues/", exchange -> {
            int now = inFlight.incrementAndGet(); peak.accumulateAndGet(now, Math::max);
            try {
                String answer = exchange.getRequestURI().getPath().substring("/api/clues/".length());
                int call = calls.computeIfAbsent(answer, key -> new AtomicInteger()).incrementAndGet();
                check(exchange.getRequestURI().getQuery() == null, "query sent");
                check("application/json".equals(exchange.getRequestHeaders().getFirst("Accept")), "Accept header");
                check(exchange.getRequestHeaders().getFirst("Cookie") == null, "cookie sent");
                Thread.sleep(20);
                byte[] body; int status = 200;
                if (answer.equals(rateLimited) && call == 1) { status = 429; body = new byte[0]; exchange.getResponseHeaders().add("Retry-After", "1"); }
                else if (answer.equals(noHistory)) body = "[]".getBytes(StandardCharsets.UTF_8);
                else {
                    StringBuilder text = new StringBuilder("Test wording");
                    for (char c : answer.toCharArray()) text.append(c == answer.charAt(0) ? " " : ".").append((int) c);
                    body = new JSONArray().put(new JSONObject().put("c", text.toString()).put("n", true).put("y", 2024).put("f", 2).put("d", 6)).toString().getBytes(StandardCharsets.UTF_8);
                }
                exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
                try (OutputStream out = exchange.getResponseBody()) { out.write(body); }
            } catch (Exception error) { exchange.sendResponseHeaders(500, -1); }
            finally { inFlight.decrementAndGet(); exchange.close(); }
        });
        server.start();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/clues/";
        CompleteJobRunner.Assets assets = name -> read(root + (CompleteJobRunner.RUNTIME.equals(name) ? "/shared/crossweb/" : "/data/") + name);
        File dir = Files.createTempDirectory("complete-jobs").toFile();
        CompleteJobStore store = new CompleteJobStore(dir);
        JSONObject evidence = new JSONObject();
        try {
            // 1. A whole job: rate limit retried, an answer without history excluded for this search only.
            long started = System.currentTimeMillis();
            String finalState;
            final int[] checkpoints = {0}, progress = {0}, written = {0};
            try (CompleteJobRunner runner = new CompleteJobRunner(endpoint, url -> (HttpURLConnection) url.openConnection())) {
                JSONObject ready = runner.open(assets);
                check(ready.getInt("entries") > 100000, "vocabulary loaded");
                check(fixture.getString("engineSha256").equals(ready.getString("engineSha256")), "engine matches fixture");
                evidence.put("engineStartupMs", ready.getInt("startupMs")).put("entries", ready.getInt("entries"));
                store.write("android-host-1", job);
                finalState = runner.run(job, new CompleteJobRunner.Listener() {
                    public void checkpoint(CompleteJobRunner source) {
                        checkpoints[0]++;
                        try { if (store.writeThrottled("android-host-1", source.checkpointJson(), System.currentTimeMillis())) written[0]++; }
                        catch (Exception error) { throw new RuntimeException(error); }
                    }
                    public void progress(String view) { progress[0]++; }
                });
                store.write("android-host-1", finalState);
            }
            JSONObject done = new JSONObject(finalState);
            check("complete".equals(done.getString("status")), "status " + done.getString("status") + ": " + done.optString("message"));
            check(done.getJSONArray("exclusions").length() == 1 && noHistory.equals(done.getJSONArray("exclusions").getString(0)), "exclusions " + done.getJSONArray("exclusions"));
            check(calls.get(rateLimited).get() == 2, "rate-limited answer asked twice");
            check(calls.get(noHistory).get() == 1, "no-history answer asked once");
            check(peak.get() <= 10, "at most ten requests in flight, saw " + peak.get());
            JSONObject best = done.getJSONObject("best").getJSONObject("summary");
            check(best.getBoolean("complete") && best.getBoolean("hardOk"), "best is complete");
            check(new JSONObject(store.read("android-host-1")).getString("status").equals("complete"), "final state written");
            check(written[0] >= 1 && written[0] <= checkpoints[0], "checkpoints throttled");
            evidence.put("complete", new JSONObject().put("status", "complete").put("elapsedMs", System.currentTimeMillis() - started)
                .put("requests", calls.values().stream().mapToInt(AtomicInteger::get).sum()).put("peakInFlight", peak.get())
                .put("clued", best.getInt("clued") + "/" + best.getInt("answers")).put("exclusions", done.getJSONArray("exclusions"))
                .put("checkpointsEmitted", checkpoints[0]).put("checkpointsWritten", written[0]).put("progressUpdates", progress[0]));

            // 2. The process dies mid-search; a new runtime continues from the file without asking again.
            calls.clear();
            store.write("android-host-2", job.replace("\"android-host-1\"", "\"android-host-2\""));
            try (CompleteJobRunner runner = new CompleteJobRunner(endpoint, url -> (HttpURLConnection) url.openConnection())) {
                runner.open(assets);
                runner.run(store.read("android-host-2"), new CompleteJobRunner.Listener() {
                    public void checkpoint(CompleteJobRunner source) {
                        try {
                            String state = source.checkpointJson();
                            if ("repair".equals(new JSONObject(state).getString("step"))) {
                                // As if written by the throttle just before the process was killed, still marked running.
                                store.write("android-host-2", state);
                                throw new IllegalStateException("killed");
                            }
                        } catch (IllegalStateException killed) { throw killed; }
                        catch (Exception error) { throw new RuntimeException(error); }
                    }
                    public void progress(String view) { }
                });
                throw new AssertionError("The search should have been killed.");
            } catch (IllegalStateException killed) { check("killed".equals(killed.getMessage()), "killed: " + killed.getMessage()); }
            int before = calls.values().stream().mapToInt(AtomicInteger::get).sum();
            check("running".equals(new JSONObject(store.read("android-host-2")).getString("status")), "checkpoint left running");
            calls.clear();
            try (CompleteJobRunner runner = new CompleteJobRunner(endpoint, url -> (HttpURLConnection) url.openConnection())) {
                runner.open(assets);
                String state = runner.markInterrupted(store.read("android-host-2"), "Interrupted when the app was closed.");
                check("paused".equals(new JSONObject(state).getString("status")), "marked interrupted");
                state = runner.prepareResume(state, 0);
                String resumed = runner.run(state, new CompleteJobRunner.Listener() {
                    public void checkpoint(CompleteJobRunner source) { }
                    public void progress(String view) { }
                });
                JSONObject after = new JSONObject(resumed);
                check("complete".equals(after.getString("status")), "resumed status " + after.getString("status"));
                int again = calls.values().stream().mapToInt(AtomicInteger::get).sum();
                check(again < before, "resumed search reused cached lookups (" + again + " vs " + before + ")");
                evidence.put("recovered", new JSONObject().put("status", "complete").put("requestsBeforeKill", before).put("requestsAfterResume", again));
            }

            // 3. Pause from another thread (the notification's Pause), then stop keeps the best result.
            try (CompleteJobRunner runner = new CompleteJobRunner(endpoint, url -> (HttpURLConnection) url.openConnection())) {
                runner.open(assets);
                final boolean[] asked = {false};
                String paused = runner.run(job.replace("\"android-host-1\"", "\"android-host-3\""), new CompleteJobRunner.Listener() {
                    public void checkpoint(CompleteJobRunner source) { }
                    public void progress(String view) { if (!asked[0]) { asked[0] = true; new Thread(() -> runner.control("pause")).start(); } }
                });
                check("paused".equals(new JSONObject(paused).getString("status")), "paused status " + new JSONObject(paused).getString("status"));
                check("stopped".equals(new JSONObject(runner.markStopped(paused)).getString("status")), "stopped after pause");
                evidence.put("pauseStop", true);
            }
            check(store.ids().contains("android-host-1") && store.ids().contains("android-host-2"), "store lists jobs");
            check(!CompleteJobStore.validId("../x") && !CompleteJobStore.validId(""), "job ids validated");
        } finally {
            server.stop(0); pool.shutdownNow();
            for (File file : dir.listFiles()) file.delete();
            dir.delete();
        }
        System.out.println("V8_COMPLETE_JOB_VERIFIED " + evidence);
    }
}
