package com.jon.crosswordstudio;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The 2.0 shell's native rules on the host: what the interface's origin serves and refuses
 * (StudioRoutes), the native clue-history route (ClueHistoryProxy, with a stand-in connection so
 * nothing leaves the host), and the message channel's protocol (StudioBridge, with a stand-in for
 * Android and a real job store in a temporary folder). No Android classes run.
 */
public final class StudioShellTest {
    private static int checks;
    private static void check(boolean valid, String message) { checks++; if (!valid) throw new AssertionError(message); }
    private static void same(Object expected, Object actual, String message) {
        checks++;
        if (!(expected == null ? actual == null : expected.equals(actual))) throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
    }

    public static void main(String[] args) throws Exception {
        routes();
        clueHistory();
        bridge();
        themes();
        clueFiles();
        legacy();
        System.out.println("PASS StudioShellTest " + checks + " checks");
    }

    private static String repeat(String text, int times) { StringBuilder out = new StringBuilder(); for (int i = 0; i < times; i++) out.append(text); return out.toString(); }

    private static void routes() {
        Map<String, String> data = new HashMap<>();
        data.put("wordlist.txt", "wordlist.txt");
        data.put("repeat-rules.txt", "web/repeat-rules.txt");
        StudioRoutes routes = new StudioRoutes(data);
        String o = StudioRoutes.ORIGIN;
        StudioRoutes.Route page = routes.route("GET", o + "/");
        same(StudioRoutes.Kind.ASSET, page.kind, "The interface page is served");
        same("web/index.html", page.asset, "from the packaged bundle");
        same("text/html", page.mime, "as HTML");
        check(page.headers.get("Content-Security-Policy").contains("connect-src 'self'"), "The page may connect only to its own origin");
        check(page.headers.get("Content-Security-Policy").contains("script-src 'self';"), "and run only its own scripts");
        same("web/index.html", routes.route("GET", o + "/index.html").asset, "/index.html is the same page");
        StudioRoutes.Route script = routes.route("GET", o + "/assets/index-ChKh8-NS.js");
        same("web/assets/index-ChKh8-NS.js", script.asset, "Bundle scripts are served");
        same("text/javascript", script.mime, "as JavaScript (module scripts need it)");
        check(script.headers.get("Cache-Control").contains("immutable"), "Hashed bundle files are cached");
        same("application/json", routes.route("GET", o + "/assets/layout-catalog-Cr4NEpWx.json").mime, "Catalogs are JSON");
        same("wordlist.txt", routes.route("GET", o + "/wordlist.txt?data=b5f9ea0484d985ce").asset, "Vocabulary is served from the asset it shares with 1.x, whatever the query");
        same("web/repeat-rules.txt", routes.route("GET", o + "/repeat-rules.txt").asset, "Interface-only data is served from web/");
        same("solving/app.js", routes.route("GET", o + "/solving/app.js").asset, "The solving tools are served");
        same(StudioRoutes.Kind.CLUE_HISTORY, routes.route("GET", o + "/api/clue-history?answer=APPLE").kind, "Clue history is answered natively");
        same("answer=APPLE", routes.route("GET", o + "/api/clue-history?answer=APPLE").query, "with its raw query");
        same(StudioRoutes.Kind.SOLVE_SOURCE, routes.route("GET", o + "/api/solve-source?route=prince-index&arg=true").kind, "Solving archives are answered natively");
        StudioRoutes.Route kept = routes.route("GET", o + "/api/clue-file");
        same(StudioRoutes.Kind.CLUE_FILE, kept.kind, "The kept clue file is answered natively");
        same("application/octet-stream", kept.mime, "as bytes");
        same("private, no-store", kept.headers.get("Cache-Control"), "and never cached");
        same(null, routes.route("GET", o + "/api/clue-file?uri=content://other/doc").query, "No query names another document");
        same(405, routes.route("POST", o + "/api/clue-file").status, "and it is only read");
        same(404, routes.route("GET", o + "/api/clue-file/x").status, "No path below it");
        // Worker requests share the page's strict origin, method and path checks, but no native APIs.
        same("wordlist.txt", routes.workerRoute("GET", o + "/wordlist.txt?data=b5f9ea0484d985ce").asset, "Offline Worker vocabulary");
        same("text/javascript", routes.workerRoute("GET", o + "/assets/crossword.worker-BbjorIOH.js").mime, "Worker module");
        same(405, routes.workerRoute("POST", o + "/wordlist.txt").status, "Worker only reads");
        for (String denied : new String[] { "http://" + StudioRoutes.HOST + "/wordlist.txt", o + ":8443/wordlist.txt",
                o + ".invalid/wordlist.txt", o + "@example.org/wordlist.txt", "file:///wordlist.txt", "content://files/wordlist.txt",
                o + "/%2e%2e/wordlist.txt", o + "/assets/../wordlist.txt", o + "/unlisted.txt",
                o + "/api/clue-history?answer=APPLE", o + "/api/solve-source", o + "/api/clue-file" }) {
            same(StudioRoutes.Kind.REFUSED, routes.workerRoute("GET", denied).kind, "Worker denied " + denied);
        }
        // Refusals.
        same(403, routes.route("GET", "https://example.com/").status, "Another site is refused");
        same(403, routes.route("GET", "https://crosshare.org/api/clues/APPLE").status, "The page cannot reach the clue service directly");
        same(403, routes.route("GET", "http://" + StudioRoutes.HOST + "/").status, "Plain HTTP is refused");
        same(403, routes.route("GET", "https://" + StudioRoutes.HOST + ":8443/").status, "Another port is refused");
        same(405, routes.route("POST", o + "/api/clue-history?answer=APPLE").status, "Only GET is served");
        same(404, routes.route("GET", o + "/assets/../AndroidManifest.xml").status, "No path escapes the bundle");
        same(404, routes.route("GET", o + "/assets/%2e%2e/x.js").status, "Encoded paths are refused");
        same(404, routes.route("GET", o + "/solving/routes.json").status, "The solving registry is not served");
        same(404, routes.route("GET", o + "/web/manifest.json").status, "The asset folders are not reachable by name");
        same(404, routes.route("GET", o + "/complete-job-runtime.js").status, "Other packaged assets are not served");
        same(404, routes.route("GET", o + "/assets/sub/x.js").status, "No subfolders");
        same(404, routes.route("GET", o + "/data/wordlist.txt").status, "Only the listed root files");
        // Help and credits shows the notices for the runtime only the app adds.
        same("licenses/runtime/JAVET-LICENSE.txt", routes.route("GET", o + "/licenses/JAVET-LICENSE.txt").asset, "The Javet notice is served");
        same("licenses/runtime/V8-LICENSE.txt", routes.route("GET", o + "/licenses/V8-LICENSE.txt").asset, "The V8 notice is served");
        same("licenses/unorm-LICENSE.md", routes.route("GET", o + "/licenses/unorm-LICENSE.md").asset, "The unorm notice is served");
        same("text/plain", routes.route("GET", o + "/licenses/V8-LICENSE.txt").mime, "as text");
        same(404, routes.route("GET", o + "/licenses/AGPL-3.0.txt").status, "Only the listed notices");
        same(404, routes.route("GET", o + "/licenses/runtime/V8-LICENSE.txt").status, "by their listed names");
        for (String file : StudioRoutes.HOST_NOTICES.values()) {
            java.io.File built = new java.io.File(file.startsWith("licenses/runtime/") ? "tooling/licenses/" + file.substring("licenses/runtime/".length()) : "shared/crossweb/" + file.substring("licenses/".length()));
            check(built.isFile(), "The packaged notice " + file + " has a source");
        }
        // The WebView the interface needs (structuredClone: Chromium 98).
        check(StudioRoutes.webViewSupported("98.0.4758.101") && StudioRoutes.webViewSupported("143.0.7499.34") && StudioRoutes.webViewSupported("124"), "A current WebView runs the interface");
        check(!StudioRoutes.webViewSupported("83.0.4103.106") && !StudioRoutes.webViewSupported("97.0.4692.98"), "Android 11's built-in WebView does not");
        check(!StudioRoutes.webViewSupported(null) && !StudioRoutes.webViewSupported("") && !StudioRoutes.webViewSupported("dev") && !StudioRoutes.webViewSupported("9999999.1"), "nor an unreadable version");
        // Only the interface page itself is given the native channel.
        check(StudioRoutes.interfacePage(o + "/") && StudioRoutes.interfacePage(o + "/index.html") && StudioRoutes.interfacePage(o + "/?job=1"), "The interface page gets the channel");
        check(!StudioRoutes.interfacePage(o + "/solving/index.html"), "A solving page does not");
        check(!StudioRoutes.interfacePage("http://" + StudioRoutes.HOST + "/") && !StudioRoutes.interfacePage("https://example.com/")
            && !StudioRoutes.interfacePage(o + ":8443/") && !StudioRoutes.interfacePage(null) && !StudioRoutes.interfacePage("::"), "nor any other origin");
    }

    /** A connection that answers as configured and records what was asked. */
    static final class Fake extends HttpURLConnection {
        int status = 200; String body = "[]"; String retryAfter; long length = -1; boolean timeout;
        final Map<String, String> sent = new HashMap<>();
        Fake(URL url) { super(url); }
        @Override public void connect() { }
        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
        @Override public void setRequestProperty(String key, String value) { sent.put(key, value); }
        @Override public int getResponseCode() throws IOException { if (timeout) throw new SocketTimeoutException("slow"); return status; }
        @Override public String getHeaderField(String name) { return "Retry-After".equalsIgnoreCase(name) ? retryAfter : null; }
        @Override public long getContentLengthLong() { return length; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)); }
    }

    private static void clueHistory() throws Exception {
        final List<String> urls = new ArrayList<>();
        final Fake[] next = new Fake[1];
        final long[] now = { 1_000_000 };
        ClueHistoryProxy proxy = new ClueHistoryProxy("https://clues.invalid/", url -> {
            urls.add(url.toString());
            Fake fake = new Fake(url);
            if (next[0] != null) { fake.status = next[0].status; fake.body = next[0].body; fake.retryAfter = next[0].retryAfter; fake.length = next[0].length; fake.timeout = next[0].timeout; }
            return fake;
        }, () -> now[0], 1000);
        String body = "[{\"c\":\"Fruit\",\"a\":\"APPLE\"}]";
        next[0] = new Fake(new URL("https://x.invalid/")); next[0].body = body;
        ClueHistoryProxy.Reply reply = proxy.handle("answer=APPLE");
        same(200, reply.status, "A complete answer is looked up");
        same(body, reply.body, "and the service's list is passed through unchanged");
        same("https://clues.invalid/APPLE", urls.get(0), "Only the answer is sent");
        same(200, proxy.handle("answer=APPLE").status, "A repeated lookup is answered");
        same(1, urls.size(), "from the cache");
        for (String query : new String[] { null, "", "answer=apple", "answer=A", "answer=APPLE&x=1", "x=1&answer=APPLE", "answer=APP%20LE", "answer=" + repeat("A", 101), "puzzle=APPLE" })
            same(400, proxy.handle(query).status, "Refused: " + query);
        same(1, urls.size(), "Refused requests never reach the service");
        next[0].body = "{\"not\":\"a list\"}";
        same(502, proxy.handle("answer=PEAR").status, "An answer that is not a list is a failure");
        next[0].body = repeat("x", ClueHistoryProxy.MAX_BYTES + 1);
        same(502, proxy.handle("answer=PLUM").status, "An oversized answer is a failure");
        next[0].body = "[]"; next[0].status = 302;
        same(502, proxy.handle("answer=FIG").status, "A redirect is never followed");
        // Three failures in a row pause lookups for a while.
        same(503, proxy.handle("answer=KIWI").status, "After repeated failures lookups pause");
        now[0] += 16_000;
        next[0].status = 429; next[0].retryAfter = "40";
        ClueHistoryProxy.Reply limited = proxy.handle("answer=KIWI");
        same(429, limited.status, "The service's rate limit is passed on");
        same(40, limited.retryAfterSeconds, "with its wait");
        ClueHistoryProxy.Reply paused = proxy.handle("answer=LIME");
        same(503, paused.status, "and respected for every answer");
        check(paused.retryAfterSeconds > 0 && paused.retryAfterSeconds <= 40, "with the time left");
        now[0] += 41_000;
        next[0].status = 200; next[0].timeout = true;
        same(504, proxy.handle("answer=LIME").status, "A timeout is reported as one");
        next[0].timeout = false;
        now[0] += 16_000;
        same(200, proxy.handle("answer=LIME").status, "Lookups resume");
        now[0] += 86_400_001L;
        int before = urls.size();
        proxy.handle("answer=APPLE");
        same(before + 1, urls.size(), "A day-old answer is looked up again");
        // Concurrent requests for one answer share one lookup.
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger opened = new AtomicInteger();
        final ClueHistoryProxy slow = new ClueHistoryProxy("https://clues.invalid/", url -> {
            opened.incrementAndGet();
            try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            return new Fake(url);
        }, System::currentTimeMillis, 1000);
        final int[] statuses = new int[3];
        Thread[] threads = new Thread[3];
        for (int i = 0; i < 3; i++) { final int n = i; threads[i] = new Thread(() -> statuses[n] = slow.handle("answer=GRAPE").status); threads[i].start(); }
        Thread.sleep(200); release.countDown();
        for (Thread thread : threads) thread.join(5000);
        same(1, opened.get(), "Simultaneous requests for one answer make one lookup");
        check(statuses[0] == 200 && statuses[1] == 200 && statuses[2] == 200, "and all are answered");
        Fake sentHeaders = new Fake(new URL("https://x.invalid/"));
        new ClueHistoryProxy("https://clues.invalid/", url -> sentHeaders, System::currentTimeMillis, 1000).handle("answer=MELON");
        same(ReferenceTools.USER_AGENT, sentHeaders.sent.get("User-Agent"), "The app's own agent is named");
        same(2, sentHeaders.sent.size(), "and no other header than Accept is sent");
    }

    /** Android as the bridge sees it. */
    static final class Host implements StudioBridge.Host {
        final List<String> sent = new ArrayList<>();
        final List<String> started = new ArrayList<>(), controls = new ArrayList<>();
        String running; boolean exited; long now = 10_000;
        String savedName, savedMime; byte[] savedBytes; StudioBridge.Done<String> saveDone;
        final CompleteJobStore store;
        Host(File dir) { store = new CompleteJobStore(dir); }
        @Override public String versionName() { return "2.0.0"; }
        @Override public int versionCode() { return 13; }
        @Override public void saveFile(String name, String mime, byte[] bytes, StudioBridge.Done<String> done) {
            if (saveDone != null) throw new IllegalStateException("Another file is waiting to be saved.");
            savedName = name; savedMime = mime; savedBytes = bytes; saveDone = done;
        }
        @Override public void enableNotifications(StudioBridge.Done<Boolean> done) { done.done(true); }
        @Override public CompleteJobStore jobStore() { return store; }
        @Override public String runningJob() { return running; }
        @Override public void startJob(String id) { started.add(id); running = id; }
        @Override public void controlJob(String id, String value) { controls.add(id + ":" + value); }
        @Override public void exit() { exited = true; }
        String printTitle, printHtml; StudioBridge.Done<String> printDone;
        @Override public void print(String title, String html, StudioBridge.Done<String> done) { printTitle = title; printHtml = html; printDone = done; }
        @Override public void background(Runnable work) { work.run(); }
        @Override public void send(String message) { sent.add(message); }
        @Override public long now() { return now; }
        LegacyData legacy; int migration; String migrationSummary;
        @Override public LegacyData legacy() { return legacy; }
        @Override public void recordMigration(int version, String summary) { migration = version; migrationSummary = summary; }
        String themeLabel = "Not connected"; StudioBridge.Done<String> connectDone; final List<JSONObject> asked = new ArrayList<>();
        JSONObject themeAnswer; Exception themeFailure;
        @Override public String themeStatus() { return themeLabel; }
        @Override public void themeConnect(StudioBridge.Done<String> done) { connectDone = done; }
        @Override public void themeAsk(JSONObject request, StudioBridge.Done<JSONObject> done, StudioBridge.Done<Exception> failed) {
            asked.add(request); if (themeFailure != null) failed.done(themeFailure); else done.done(themeAnswer);
        }
        JSONObject keptClue; Exception keptFailure; StudioBridge.Done<JSONObject> clueDone; StudioBridge.Done<Exception> clueFailed; int forgets;
        @Override public JSONObject clueFile() throws Exception { if (keptFailure != null) throw keptFailure; return keptClue; }
        @Override public void chooseClueFile(StudioBridge.Done<JSONObject> done, StudioBridge.Done<Exception> failed) {
            if (clueDone != null) throw new IllegalStateException("The file picker is already open.");
            clueDone = done; clueFailed = failed;
        }
        @Override public void forgetClueFile() { forgets++; keptClue = null; }
        JSONObject last() { return new JSONObject(sent.get(sent.size() - 1)); }
    }
    /** The request CrossWeb's assistantRequest builds (src/features/themes/assistant.test.ts). */
    static JSONObject themeRequest() {
        String context = "{\"gridSize\":15,\"mode\":\"brainstorm\",\"themeDescription\":\"Hidden animals\",\"revealerPosition\":\"bottom-right\","
            + "\"preferFamiliar\":true,\"entries\":[{\"answer\":\"CATNAP\",\"revealer\":false},{\"answer\":\"HIDDENPETS\",\"revealer\":true}]}";
        return new JSONObject().put("task", "crossword-themes").put("instruction", "Animals hiding in phrases").put("context", context).put("consent", true);
    }

    /** The 1.x theme assistant through the bridge: the label, the connection dialog and Ask AI with checked requests only. */
    private static void themes() throws Exception {
        Host host = new Host(Files.createTempDirectory("studio-themes").toFile());
        StudioBridge bridge = new StudioBridge(host);
        bridge.receive(call(1, "themes.status", new JSONObject()));
        same("Not connected", host.last().getString("result"), "themes.status answers the 1.x connection label");
        bridge.receive(call(2, "themes.connect", new JSONObject()));
        int before = host.sent.size();
        check(host.connectDone != null && host.sent.size() == before, "themes.connect waits for the connection dialog to close");
        host.themeLabel = "Configured, not verified yet"; host.connectDone.done(host.themeLabel);
        same(2L, host.last().getLong("id"), "and then answers");
        same("Configured, not verified yet", host.last().getString("result"), "with the new label");

        host.themeAnswer = new JSONObject().put("result", new JSONObject().put("summary", "One idea")).put("provider", "Managed AI").put("model", "");
        JSONObject request = themeRequest();
        bridge.receive(call(3, "themes.ask", new JSONObject().put("request", request)));
        same(1, host.asked.size(), "A request in the 1.x shape is sent");
        same(request.toString(), host.asked.get(0).toString(), "exactly as the page built it");
        same("One idea", host.last().getJSONObject("result").getJSONObject("result").getString("summary"), "and the gateway's answer comes back");
        same(15, ThemeAssistant.checkRequest(request), "The target size is read from the request");

        java.util.List<JSONObject> refused = new ArrayList<>();
        refused.add(themeRequest().put("consent", false));
        refused.add(themeRequest().put("task", "chat"));
        refused.add(themeRequest().put("grid", "secret"));
        refused.add(themeRequest().put("instruction", " "));
        refused.add(themeRequest().put("instruction", repeat("x", 2501)));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("gridSize", 11).toString()));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("clues", "all of them").toString()));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("mode", "chat").toString()));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("preferFamiliar", false).toString()));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("entries",
            new JSONArray().put(new JSONObject().put("answer", "cat nap").put("revealer", false))).toString()));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("entries",
            new JSONArray().put(new JSONObject().put("answer", "CAT").put("revealer", false).put("cells", "0,1,2"))).toString()));
        JSONArray many = new JSONArray(); for (int i = 0; i < 13; i++) many.put(new JSONObject().put("answer", "CAT").put("revealer", false));
        refused.add(themeRequest().put("context", new JSONObject(themeRequest().getString("context")).put("entries", many).toString()));
        refused.add(themeRequest().put("context", "not json"));
        long id = 10;
        for (JSONObject bad : refused) {
            bridge.receive(call(id, "themes.ask", new JSONObject().put("request", bad)));
            same(id, host.last().getLong("id"), "A refused request is answered");
            check(host.last().has("error"), "with an error: " + bad);
            id++;
        }
        same(1, host.asked.size(), "and nothing else is sent to the gateway");

        host.themeFailure = new IllegalStateException("The gateway did not accept the access token. Enter your existing managed gateway credential in Gateway connection.");
        bridge.receive(call(40, "themes.ask", new JSONObject().put("request", themeRequest())));
        same("The gateway did not accept the access token. Enter your existing managed gateway credential in Gateway connection.", host.last().getString("error"),
            "A gateway failure reaches the page as its 1.x message");
    }

    /** K6: the kept clue file through the bridge, and which document is kept and which grant may be released. */
    private static void clueFiles() throws Exception {
        Host host = new Host(Files.createTempDirectory("studio-clues").toFile());
        StudioBridge bridge = new StudioBridge(host);
        bridge.receive(call(1, "clues.file", new JSONObject()));
        check(host.last().isNull("result"), "No clue file is kept at first");
        host.keptClue = KeptClueFile.describe("ginsberg.cluedata", 1234);
        bridge.receive(call(2, "clues.file", new JSONObject()));
        same("ginsberg.cluedata", host.last().getJSONObject("result").getString("name"), "The kept file is named");
        same(1234L, host.last().getJSONObject("result").getLong("size"), "with its size");
        host.keptFailure = new IllegalStateException("Unreadable");
        bridge.receive(call(3, "clues.file", new JSONObject()));
        check(host.last().has("error"), "A failure is answered as an error");
        host.keptFailure = null;

        int before = host.sent.size();
        bridge.receive(call(4, "clues.choose", new JSONObject()));
        check(host.clueDone != null && host.sent.size() == before, "clues.choose waits for the picker");
        bridge.receive(call(5, "clues.choose", new JSONObject()));
        same(5L, host.last().getLong("id"), "A second picker while one is open");
        same("The file picker is already open.", host.last().getString("error"), "is refused");
        StudioBridge.Done<JSONObject> chosen = host.clueDone; host.clueDone = null;
        chosen.done(null);
        same(4L, host.last().getLong("id"), "A cancelled picker is answered");
        check(host.last().isNull("result"), "with nothing chosen");
        bridge.receive(call(6, "clues.choose", new JSONObject()));
        host.clueDone.done(KeptClueFile.describe("new.cluedata", 99)); host.clueDone = null;
        same("new.cluedata", host.last().getJSONObject("result").getString("name"), "A chosen file is answered");
        bridge.receive(call(7, "clues.choose", new JSONObject()));
        host.clueFailed.done(new IllegalStateException("Android did not let the app keep this file. Choose it again, or choose another.")); host.clueDone = null;
        same("Android did not let the app keep this file. Choose it again, or choose another.", host.last().getString("error"), "A refused grant is reported");
        bridge.receive(call(8, "clues.forget", new JSONObject()));
        same(1, host.forgets, "clues.forget stops keeping the file");
        check(host.last().isNull("result"), "and answers");

        java.util.Map<String, Object> studio = new java.util.HashMap<>(), studio2 = new java.util.HashMap<>();
        same(null, KeptClueFile.current(studio2, studio), "Nothing chosen anywhere: no file");
        studio.put(AutoclueDialog.FILE_PREF, "content://docs/classic");
        same("content://docs/classic", KeptClueFile.current(studio2, studio), "Until 2.0 chooses, the file chosen in Classic is used");
        same(null, KeptClueFile.released(studio2, studio, "content://docs/mine"), "Choosing in 2.0 never releases Classic's grant");
        studio2.put(KeptClueFile.PREF, "content://docs/mine");
        same("content://docs/mine", KeptClueFile.current(studio2, studio), "2.0's own choice comes first");
        same(null, KeptClueFile.released(studio2, studio, "content://docs/mine"), "Choosing the same document again releases nothing");
        same("content://docs/mine", KeptClueFile.released(studio2, studio, "content://docs/other"), "Choosing another releases 2.0's earlier grant");
        same("content://docs/mine", KeptClueFile.released(studio2, studio, null), "and so does disconnecting");
        studio.put(AutoclueDialog.FILE_PREF, "content://docs/mine");
        same(null, KeptClueFile.released(studio2, studio, null), "unless Classic now uses the same document");
        studio2.put(KeptClueFile.PREF, "");
        same(null, KeptClueFile.current(studio2, studio), "Disconnected in 2.0: no file, and Classic's is not taken up again");
        same(null, KeptClueFile.released(studio2, studio, "content://docs/next"), "and there is no grant of 2.0's to release");
        same("Clue file", KeptClueFile.describe(null, -1).getString("name"), "A provider without a name gets a plain one");
        same(0L, KeptClueFile.describe(null, -1).getLong("size"), "and an unknown size is not negative");
        same("abc", KeptClueFile.describe("a\u0000b\nc\u2028", 1).getString("name"), "Control characters are dropped from names");
        same(200, KeptClueFile.describe(repeat("n", 300), 1).getString("name").length(), "Names are capped");
    }

    private static String call(long id, String method, JSONObject params) { return new JSONObject().put("id", id).put("method", method).put("params", params).toString(); }

    private static void bridge() throws Exception {
        File dir = Files.createTempDirectory("studio-bridge").toFile();
        Host host = new Host(dir);
        StudioBridge bridge = new StudioBridge(host);
        bridge.receive(call(1, "app.info", new JSONObject()));
        same(1L, host.last().getLong("id"), "Answers carry the request id");
        same("2.0.0", host.last().getJSONObject("result").getString("versionName"), "app.info reports the version");
        bridge.receive("not json"); bridge.receive(new JSONObject().put("method", "app.info").toString()); bridge.receive(null);
        same(1, host.sent.size(), "Malformed messages are ignored");
        bridge.receive(call(2, "files.read", new JSONObject().put("path", "/data")));
        same("Unknown request files.read.", host.last().getString("error"), "Only the listed methods exist");
        // Saving a file goes through the system dialog only.
        String text = "{\"title\":\"ÉTÉ “quoted”\"}";
        bridge.receive(call(3, "files.save", new JSONObject().put("name", "Puzzle.json").put("mime", "application/json")
            .put("base64", Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)))));
        same("Puzzle.json", host.savedName, "The suggested name reaches the dialog");
        same(text, new String(host.savedBytes, StandardCharsets.UTF_8), "and the bytes arrive intact");
        bridge.receive(call(4, "files.save", new JSONObject().put("name", "Other.json").put("base64", "")));
        same("Another file is waiting to be saved.", host.last().getString("error"), "One save at a time");
        host.saveDone.done("saved"); host.saveDone = null;
        same("saved", host.last().getString("result"), "The outcome is reported");
        same(3L, host.last().getLong("id"), "to the request that asked");
        for (String bad : new String[] { "../x.json", ".hidden", "a/b.json", "", "a\\b.json", "a\u0000b.json", "line\nbreak.pdf", "é".repeat(128) + ".pdf" }) {
            bridge.receive(call(5, "files.save", new JSONObject().put("name", bad).put("base64", "")));
            check(host.last().has("error") && host.saveDone == null, "A path, a control character or an overlong name is refused: " + bad);
        }
        // An NYT submission PDF keeps the constructor's surname as written.
        for (String good : new String[] { "López_Deskacceptance.pdf", "O’Brien_Ups-Downs-draft.pdf", "d'Arc_Title.pdf" }) {
            bridge.receive(call(5, "files.save", new JSONObject().put("name", good).put("base64", "")));
            same(good, host.savedName, "A name with accents or an apostrophe reaches the dialog: " + good);
            host.saveDone.done("saved"); host.saveDone = null;
        }
        bridge.receive(call(6, "files.save", new JSONObject().put("name", "x.puz").put("mime", "text/html; charset=x").put("base64", "")));
        same("application/octet-stream", host.savedMime, "An unusual type is saved as plain bytes");
        host.saveDone = null;
        // Printing hands the page to Android printing with a plain job name.
        String page = "<!doctype html><title>Print</title><p>ÉTÉ “quoted”</p>";
        bridge.receive(call(7, "print.html", new JSONObject().put("title", "My Puzzle/../x-puzzle").put("html", page)));
        same("My Puzzle-..-x-puzzle", host.printTitle, "A job name keeps only plain characters");
        same(page, host.printHtml, "and the page arrives intact");
        host.printDone.done("shown");
        same("shown", host.last().getString("result"), "The dialog's opening is reported");
        same(7L, host.last().getLong("id"), "to the request that asked");
        host.printHtml = null;
        StringBuilder huge = new StringBuilder(); while (huge.length() <= StudioBridge.MAX_PRINT) huge.append("<p>xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx</p>");
        bridge.receive(call(8, "print.html", new JSONObject().put("title", "Big").put("html", huge.toString())));
        check(host.last().has("error") && host.printHtml == null, "A page over the limit is refused");
        bridge.receive(call(9, "print.html", new JSONObject().put("title", "").put("html", "<p>x</p>")));
        same("Crossword", host.printTitle, "An empty job name becomes Crossword");
        // Complete Puzzle searches.
        String state = new JSONObject().put("id", "job-1").put("version", 1).put("status", "running").toString();
        bridge.receive(call(10, "jobs.run", new JSONObject().put("id", "job-1").put("state", state)));
        same("[job-1]", host.started.toString(), "A search is written and started");
        same(state, host.store.read("job-1"), "with the page's state");
        bridge.receive(call(11, "jobs.run", new JSONObject().put("id", "job-1").put("state", state)));
        same(1, host.started.size(), "Asking again for the running search never starts a copy");
        check(host.last().isNull("result"), "and is answered");
        bridge.receive(call(12, "jobs.run", new JSONObject().put("id", "job-2").put("state", state.replace("job-1", "job-2"))));
        same("Another Complete Puzzle search is running.", host.last().getString("error"), "One search at a time");
        bridge.receive(call(13, "jobs.run", new JSONObject().put("id", "job-3").put("state", state)));
        check(host.last().has("error") && host.store.read("job-3") == null, "A state for another id is refused");
        bridge.receive(call(14, "jobs.run", new JSONObject().put("id", "../x").put("state", state)));
        same("Invalid search id.", host.last().getString("error"), "Ids cannot name a path");
        bridge.receive(call(15, "jobs.list", new JSONObject()));
        JSONArray list = host.last().getJSONArray("result");
        same(1, list.length(), "The store's searches are listed");
        check(list.getJSONObject(0).getBoolean("running") && list.getJSONObject(0).getString("state").equals(state), "with whether each runs and its state");
        bridge.receive(call(16, "jobs.control", new JSONObject().put("id", "job-1").put("value", "pause")));
        same("[job-1:pause]", host.controls.toString(), "Pause reaches the service");
        bridge.receive(call(17, "jobs.control", new JSONObject().put("id", "job-1").put("value", "delete")));
        check(host.last().has("error"), "Unknown controls are refused");
        // Events: throttled progress, the final state from the store, failures.
        int sent = host.sent.size();
        bridge.jobChanged("job-1", "{\"status\":\"running\",\"message\":\"a\"}", false);
        bridge.jobChanged("job-1", "{\"status\":\"running\",\"message\":\"b\"}", false);
        same(sent + 1, host.sent.size(), "Progress is sent at most five times a second");
        JSONObject progress = host.last();
        same("jobs.progress", progress.getString("event"), "as a progress event");
        same("a", progress.getJSONObject("data").getJSONObject("view").getString("message"), "carrying the view");
        String done = new JSONObject().put("id", "job-1").put("version", 1).put("status", "paused").toString();
        host.store.write("job-1", done); host.running = null;
        bridge.jobChanged("job-1", "{\"status\":\"paused\"}", true);
        same("jobs.finished", host.last().getString("event"), "The end is reported");
        same(done, host.last().getJSONObject("data").getString("state"), "with the stored final state");
        bridge.jobChanged("job-1", null, true);
        same("jobs.error", host.last().getString("event"), "A failure is reported");
        bridge.receive(call(18, "jobs.discard", new JSONObject().put("id", "job-1")));
        check(host.store.read("job-1") == null, "Discarding removes a search that is not running");
        // Discarding a running search stops it and removes it once the service lets go.
        host.started.clear(); host.controls.clear();
        bridge.receive(call(19, "jobs.run", new JSONObject().put("id", "job-4").put("state", state.replace("job-1", "job-4"))));
        bridge.receive(call(20, "jobs.discard", new JSONObject().put("id", "job-4")));
        same("[job-4:stop]", host.controls.toString(), "A running search is stopped first");
        bridge.receive(call(21, "jobs.list", new JSONObject()));
        same(0, host.last().getJSONArray("result").length(), "and no longer listed");
        sent = host.sent.size();
        host.running = null;
        bridge.jobChanged("job-4", "{\"status\":\"stopped\"}", true);
        same(sent, host.sent.size(), "Its end is not reported");
        check(host.store.read("job-4") == null, "and its file is removed");
        // Back and pause.
        bridge.back();
        check(bridge.backPending() && host.last().getString("event").equals("app.back"), "Back asks the page first");
        bridge.receive(call(30, "app.backHandled", new JSONObject()));
        check(!bridge.backPending() && !host.exited, "The page closed a dialog");
        bridge.back();
        bridge.receive(call(31, "app.exit", new JSONObject()));
        check(host.exited && !bridge.backPending(), "or asked to leave");
        bridge.back(); bridge.connected();
        check(!bridge.backPending(), "A new page has nothing pending");
        bridge.pause();
        same("app.pause", host.last().getString("event"), "Going to the background asks the page to save");
        bridge.openJob("job-9");
        same("job-9", host.last().getJSONObject("data").getString("id"), "A notification opens its search");
        for (File file : dir.listFiles()) file.delete();
        dir.delete();
    }
    /** Every file under a folder with its size, time and hash: reading the 1.x data must change none of them. */
    private static Map<String, String> snapshot(File root) throws Exception {
        Map<String, String> files = new java.util.TreeMap<>();
        java.util.ArrayDeque<File> pending = new java.util.ArrayDeque<>();
        pending.add(root);
        while (!pending.isEmpty()) {
            File file = pending.poll();
            File[] children = file.listFiles();
            if (children != null) { for (File child : children) pending.add(child); continue; }
            files.put(root.toPath().relativize(file.toPath()).toString(), file.length() + ":" + file.lastModified() + ":" + LegacyData.sha256(Files.readAllBytes(file.toPath())));
        }
        return files;
    }
    private static void write(File file, String text) throws Exception {
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
    private static Puzzle puzzle(String id, int size, String title) {
        Puzzle p = new Puzzle(size);
        p.id = id; p.title = title; p.setManualToken(0, "STAR");
        return p;
    }

    /** The 1.x data as 1.x wrote it, read for the 2.0 interface without changing anything. */
    private static void legacy() throws Exception {
        File files = Files.createTempDirectory("studio-legacy").toFile();
        File puzzles = new File(files, "puzzles"), history = new File(files, "history");
        String a = ProjectStore.encode(puzzle("a-1", 15, "Alpha")).toString();
        write(new File(puzzles, "a-1.json"), a);
        // An interrupted 1.x write leaves the good copy in .json.bak; AtomicFile would read that one.
        write(new File(puzzles, "b-2.json"), "{\"half\":");
        String b = ProjectStore.encode(puzzle("b-2", 5, "Bravo")).toString();
        write(new File(puzzles, "b-2.json.bak"), b);
        String c = ProjectStore.encode(puzzle("c-3", 21, "Charlie")).toString();
        write(new File(puzzles, "c-3.json.bak"), c);
        write(new File(puzzles, "notes.txt"), "not a project");
        write(new File(puzzles, "bad name.json"), "{}");
        write(new File(puzzles, "d-4.json.new"), "{}");
        long[] clock = { 1_700_000_000_000L };
        PuzzleHistory saved = new PuzzleHistory(history, () -> clock[0]);
        Puzzle first = puzzle("a-1", 15, "Alpha draft");
        saved.checkpoint(first, "First draft", true, false, 10);
        clock[0] += 60_000; first.title = "Alpha second";
        saved.checkpoint(first, "Second", false, false, 10);
        clock[0] += 60_000; first.title = "Alpha damaged";
        saved.checkpoint(first, "Damaged", false, false, 10);
        List<PuzzleHistory.Item> items = saved.list("a-1");
        same(3, items.size(), "1.x wrote three checkpoints");
        File damaged = items.get(0).file;
        byte[] bytes = Files.readAllBytes(damaged.toPath());
        bytes[bytes.length - 2] ^= 1;
        Files.write(damaged.toPath(), bytes);
        write(new File(history, "a-1/pending-1.tmp"), "partial");
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("current", "b-2");
        prefs.put("preferredWords", new java.util.HashSet<>(java.util.Arrays.asList("APPLE", "BEE")));
        prefs.put("discouragedWords", new java.util.HashSet<>(java.util.Arrays.asList("ERNE")));
        prefs.put("banned", new java.util.HashSet<>(java.util.Arrays.asList("ABC", "XYZZY", "MYBAN")));
        prefs.put("historyMinutes", 10);
        prefs.put("historyLimit", 50);
        prefs.put("defaultBansAdded", true);
        prefs.put("pangramPolicy", "prefer");
        prefs.put("advancedFill", false);
        prefs.put("rareTarget", 3);
        prefs.put("bestSeconds", 90);
        prefs.put("keyboardAtStart", false);
        prefs.put("clueDensity", "roomy");
        prefs.put("clueFontSp", 18);
        prefs.put("clueListCompact", true);
        prefs.put("gridBlock", "#000000");
        prefs.put("gridLetterPct", 90);
        prefs.put("gridLight", 7);
        prefs.put("buttonLayout", "Word Review");
        prefs.put("customButtons", "[{\"name\":\"Mine\",\"top\":\"UNDO\",\"bottom\":\"KEEP\"}]");
        List<String> defaults = LegacyData.bans("# comment\nabc\n\nxyzzy \nNO\n");
        same("[ABC, XYZZY]", defaults.toString(), "Default exclusions are read as 1.x added them (comments and short lines skipped)");
        Map<String, String> before = snapshot(files);
        prefs.put("vocabularyTracking", true);
        prefs.put("vocabularyThreshold", 4);
        Map<String, Object> vocabularyPrefs = new HashMap<>();
        vocabularyPrefs.put("index", "{\"a-1\":[\"stone\",\"ab\",\"TONES\"],\"b-2\":\"bad\"}");
        vocabularyPrefs.put("indexed", true);
        LegacyData data = new LegacyData(files, prefs, defaults, vocabularyPrefs);

        JSONObject inventory = data.inventory();
        same(1, inventory.getInt("version"), "The inventory is versioned");
        JSONArray projects = inventory.getJSONArray("projects");
        same(3, projects.length(), "Every 1.x project is listed, and nothing else in the folder");
        same("a-1", projects.getJSONObject(0).getString("id"), "in a stable order");
        same((long) c.getBytes(StandardCharsets.UTF_8).length, projects.getJSONObject(2).getLong("bytes"), "A project's size is that of the copy that will be read");
        same("b-2", inventory.getString("current"), "The project open in 1.x is named");
        JSONArray checkpoints = inventory.getJSONArray("checkpoints");
        same(3, checkpoints.length(), "Only finished checkpoint files are listed");
        same(items.get(0).file.getName(), checkpoints.getJSONObject(0).getString("file"), "newest first");
        same("a-1", checkpoints.getJSONObject(2).getString("puzzleId"), "each with its project");
        JSONObject words = inventory.getJSONObject("words");
        same("[\"APPLE\",\"BEE\"]", words.getJSONArray("preferred").toString(), "Preferred words come across");
        same("[\"ERNE\"]", words.getJSONArray("discouraged").toString(), "Discouraged words come across");
        same("[\"MYBAN\"]", words.getJSONArray("banned").toString(), "Banned words come across without the defaults 1.x copied in");
        same(10, inventory.getJSONObject("history").getInt("minutes"), "History timing comes across");
        same(50, inventory.getJSONObject("history").getInt("limit"), "History limit comes across");
        JSONObject fill = inventory.getJSONObject("fill");
        same("prefer", fill.getString("pangramPolicy"), "The fill settings come across under their 1.x names");
        same(false, fill.getBoolean("advancedFill"), "with their stored types");
        same(3, fill.getInt("rareTarget"), "including the rare-letter target");
        same(90, fill.getInt("bestSeconds"), "and the allowances");
        same(false, fill.getBoolean("keyboardAtStart"), "Whether the keys show at first comes across");
        same(true, fill.getBoolean("vocabularyTracking"), "Vocabulary tracking comes across");
        same(4, fill.getInt("vocabularyThreshold"), "with its threshold");
        same(7, fill.length(), "Only fill settings 1.x stored come across");
        JSONObject tracked = inventory.getJSONObject("vocabulary");
        same(true, tracked.getBoolean("indexed"), "The vocabulary index comes across with its indexed mark");
        same("{\"a-1\":[\"STONE\",\"TONES\"]}", tracked.getJSONObject("index").toString(), "read within the 1.x limits");
        same(false, new LegacyData(files, prefs, defaults).inventory().has("vocabulary"), "No index is passed when 1.x stored none");
        vocabularyPrefs.put("index", "not json");
        same(false, new LegacyData(files, prefs, defaults, vocabularyPrefs).inventory().has("vocabulary"), "nor when it cannot be read");
        same(false, inventory.has("gallery"), "No gallery filter is passed when 1.x saved none");
        prefs.put("galleryFilter", "{\"size\":21,\"publisher\":1,\"kind\":9,\"day\":7,\"sort\":8,\"maxWords\":144,\"starterOnly\":true,"
            + "\"favorites\":[\"sunday-21-4\"],\"recent\":[\"sunday-21-4\",\"themed-15-2\"]}");
        JSONObject gallery = new LegacyData(files, prefs, defaults).inventory().getJSONObject("gallery");
        same(21, gallery.getInt("size"), "The gallery filter comes across");
        same(2, gallery.getInt("kind"), "as 1.x reads it, a choice out of range kept within the list");
        same(144, gallery.getInt("maxWords"), "with its limits");
        same("[\"sunday-21-4\"]", gallery.getJSONArray("favorites").toString(), "its favorites");
        same("[\"sunday-21-4\",\"themed-15-2\"]", gallery.getJSONArray("recent").toString(), "and its recent layouts");
        prefs.put("galleryFilter", "{not json");
        same(false, new LegacyData(files, prefs, defaults).inventory().has("gallery"), "An unreadable gallery filter is left out");
        prefs.remove("galleryFilter");
        JSONObject look = inventory.getJSONObject("appearance");
        same("roomy", look.getString("clueDensity"), "The All clues list look comes across under its 1.x names");
        same(18, look.getInt("clueFontSp"), "with its stored types");
        same(true, look.getBoolean("clueListCompact"), "including the 1.0 Compact switch");
        same("#000000", look.getString("gridBlock"), "The grid colors come across");
        same(90, look.getInt("gridLetterPct"), "and the grid sizes");
        same("Word Review", look.getString("buttonLayout"), "The button layout comes across");
        same(true, look.getString("customButtons").contains("Mine"), "with the custom layouts");
        same(false, look.has("gridLight"), "A value of the wrong type is left out");
        same(7, look.length(), "Only look settings 1.x stored come across");

        same(a, data.project("a-1"), "A project is read byte for byte");
        same(b, data.project("b-2"), "An interrupted write is read from its good copy");
        same(c, data.project("c-3"), "A project that exists only as its good copy is read");
        for (String bad : new String[] { "../x", "a/b", "", "bad name" }) {
            try { data.project(bad); throw new AssertionError("A bad id was read: " + bad); } catch (IllegalArgumentException refused) { checks++; }
        }
        try { data.project("zz-9"); throw new AssertionError("A missing project was read"); } catch (IOException missing) { checks++; }

        JSONObject second = data.checkpoint("a-1", items.get(1).file.getName());
        same("Second", second.getString("name"), "A checkpoint keeps its name");
        check(!second.getBoolean("pinned") && !second.getBoolean("beforeRestore"), "and its kind");
        same(1_700_000_060_000L, second.getLong("time"), "and its time");
        same("Alpha second", new JSONObject(second.getString("body")).getString("title"), "and its project");
        same(saved.preview("a-1", items.get(1)).title, new JSONObject(second.getString("body")).getString("title"), "as 1.x itself reads it");
        check(data.checkpoint("a-1", items.get(2).file.getName()).getBoolean("pinned"), "A pinned checkpoint stays pinned");
        try { data.checkpoint("a-1", damaged.getName()); throw new AssertionError("A damaged checkpoint was read"); } catch (IOException refused) { checks++; }
        for (String bad : new String[] { "../a-1.json", "pending-1.tmp", items.get(1).file.getName() + "/x" }) {
            try { data.checkpoint("a-1", bad); throw new AssertionError("A bad name was read: " + bad); } catch (IllegalArgumentException refused) { checks++; }
        }
        try { data.checkpoint("b-2", items.get(1).file.getName()); throw new AssertionError("Another project's checkpoint was read"); } catch (IOException missing) { checks++; }

        // The same, through the channel.
        Host host = new Host(Files.createTempDirectory("studio-legacy-jobs").toFile());
        host.legacy = data;
        StudioBridge bridge = new StudioBridge(host);
        bridge.receive(call(40, "legacy.inventory", new JSONObject()));
        same(3, host.last().getJSONObject("result").getJSONArray("projects").length(), "The page receives the inventory");
        bridge.receive(call(41, "legacy.project", new JSONObject().put("id", "b-2")));
        same(b, host.last().getString("result"), "and each project");
        bridge.receive(call(42, "legacy.checkpoint", new JSONObject().put("puzzleId", "a-1").put("file", items.get(1).file.getName())));
        same("Second", host.last().getJSONObject("result").getString("name"), "and each checkpoint");
        bridge.receive(call(43, "legacy.checkpoint", new JSONObject().put("puzzleId", "a-1").put("file", "../../puzzles/a-1.json")));
        check(host.last().has("error"), "A path is refused through the channel too");
        bridge.receive(call(44, "legacy.project", new JSONObject().put("id", "../../shared_prefs/studio")));
        check(host.last().has("error"), "The channel cannot read other app files");
        bridge.receive(call(45, "legacy.complete", new JSONObject().put("version", 1).put("summary", repeat("x", 3000))));
        same(1, host.migration, "Completion is recorded natively");
        same(2000, host.migrationSummary.length(), "with a bounded summary");
        same(before, snapshot(files), "Reading the 1.x data changed no file, name or time");
    }
}
