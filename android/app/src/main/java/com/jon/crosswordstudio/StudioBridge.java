package com.jon.crosswordstudio;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The native end of the 2.0 interface's message channel (CrossWeb src/platform/android). The
 * activity creates a message channel after each page load at its own origin and posts one end to
 * the page; every request arrives here as JSON text {@code {id, method, params}} and is answered
 * {@code {id, result}} or {@code {id, error}}. Native events go out as {@code {event, data}}.
 *
 * Only the methods below exist. None runs code or reads or writes a path the page names: files are
 * saved only where the user picks in the system dialog, and Complete Puzzle states are kept by job id
 * in the service's own store. The kept clue file is a document the user picks in the system dialog
 * ({@code clues.choose}); the page reads it only from the shell's own route. Only {@code themes.ask}
 * reaches the network: it sends a theme request, checked to be exactly the 1.x ThemeAssistant
 * request, to the managed gateway the user saved, with the token kept in Android Keystore; the page
 * never sees the token.
 *
 * Calls arrive on the main thread; slow work goes to {@link Host#background}. Plain Java, so the
 * protocol is tested on the host.
 */
final class StudioBridge {
    static final String HANDSHAKE = "crossstudio-bridge/1";
    /** Requests above this many characters are refused (a saved file of about 48 MB). */
    static final int MAX_MESSAGE = 64 * 1024 * 1024;
    static final int MAX_PRINT = 4 * 1024 * 1024;
    private static final long PROGRESS_INTERVAL_MS = 200;

    interface Done<T> { void done(T value); }
    /** What the bridge needs from Android. */
    interface Host {
        String versionName();
        int versionCode();
        /** Asks the user where to save; answers "saved" or "cancelled". Throws when a save is already waiting. */
        void saveFile(String name, String mime, byte[] bytes, Done<String> done);
        void enableNotifications(Done<Boolean> done);
        CompleteJobStore jobStore();
        /** The job the service runs now, or null. */
        String runningJob();
        void startJob(String id) throws Exception;
        void controlJob(String id, String value);
        /**
         * Lays out a self-contained page in a separate WebView with scripts and network off, then
         * opens Android printing for it (printers and Save as PDF). Answers once the dialog is open.
         */
        void print(String title, String html, Done<String> done);
        /** Leaves the interface (the back gesture with nothing left to close). */
        void exit();
        /** The 1.x app's data, read only. */
        LegacyData legacy();
        /** Notes in the app's own preferences that the interface brought the 1.x data in. */
        void recordMigration(int version, String summary);
        void background(Runnable work);
        /** Posts a message to the page, from any thread. */
        void send(String message);
        /** The 1.x theme assistant's connection label (ThemeAssistant.connectionLabel). */
        String themeStatus();
        /** Opens the 1.x Managed AI connection dialog; answers the label once the dialog closes. */
        void themeConnect(Done<String> done);
        /** Sends a checked theme request to the managed gateway on a thread of its own (ThemeAssistant.ask). */
        void themeAsk(JSONObject request, Done<JSONObject> done, Done<Exception> failed);
        /** The clue file kept now ({@link KeptClueFile#describe}), or null when there is none or it cannot be read. Called in the background. */
        JSONObject clueFile() throws Exception;
        /** Opens the system file picker; answers the newly kept file, or null when nothing was chosen. Throws when the picker is already open. */
        void chooseClueFile(Done<JSONObject> done, Done<Exception> failed);
        /** Stops keeping the clue file (KeptClueFile); the document is untouched. */
        void forgetClueFile();
        long now();
    }

    private final Host host;
    private final Set<String> discardWhenEnded = Collections.synchronizedSet(new HashSet<String>());
    private volatile String starting;
    private boolean backPending;
    private long progressAt;

    StudioBridge(Host host) { this.host = host; }

    /** One message from the page. Malformed messages are ignored; failed requests are answered with an error. */
    void receive(String raw) {
        if (raw == null || raw.length() > MAX_MESSAGE) return;
        final long id;
        final String method;
        final JSONObject params;
        try {
            JSONObject message = new JSONObject(raw);
            id = message.getLong("id");
            method = message.getString("method");
            JSONObject given = message.optJSONObject("params");
            params = given == null ? new JSONObject() : given;
        } catch (Exception malformed) { return; }
        try { dispatch(id, method, params); }
        catch (Exception error) { fail(id, error); }
    }

    private void dispatch(final long id, String method, final JSONObject params) throws Exception {
        switch (method) {
            case "app.info": {
                JSONObject info = new JSONObject().put("versionName", host.versionName()).put("versionCode", host.versionCode());
                reply(id, info);
                return;
            }
            case "app.exit": backPending = false; host.exit(); reply(id, JSONObject.NULL); return;
            case "app.backHandled": backPending = false; reply(id, JSONObject.NULL); return;
            case "files.save": {
                String name = params.getString("name"), mime = params.optString("mime", "application/octet-stream");
                // Letters with accents and apostrophes are allowed (an NYT PDF is named Surname_Title.pdf); never a path, a control character or more than 255 bytes.
                if (!name.matches("[\\p{L}\\p{M}\\p{N} ._()'\u2019-]{1,255}") || name.startsWith(".") || name.getBytes(StandardCharsets.UTF_8).length > 255) throw new IllegalArgumentException("Choose a simpler file name.");
                if (!mime.matches("[a-z]+/[a-z0-9.+-]{1,60}")) mime = "application/octet-stream";
                byte[] bytes = Base64.getDecoder().decode(params.getString("base64"));
                host.saveFile(name, mime, bytes, outcome -> reply(id, outcome));
                return;
            }
            case "notifications.enable": host.enableNotifications(granted -> reply(id, granted)); return;
            case "jobs.list": host.background(() -> {
                try {
                    CompleteJobStore store = host.jobStore();
                    String running = active();
                    JSONArray list = new JSONArray();
                    for (String job : store.ids()) {
                        if (discardWhenEnded.contains(job)) continue;
                        String state = store.read(job);
                        list.put(new JSONObject().put("id", job).put("running", job.equals(running)).put("state", state == null ? JSONObject.NULL : state));
                    }
                    reply(id, list);
                } catch (Exception error) { fail(id, error); }
            }); return;
            case "jobs.run": {
                final String job = jobId(params);
                final String state = params.getString("state");
                JSONObject parsed = new JSONObject(state);
                if (!job.equals(parsed.optString("id"))) throw new IllegalArgumentException("The search does not match its id.");
                String running = active();
                // Reconnecting never starts a second copy, and only one search runs at a time.
                if (job.equals(running)) { reply(id, JSONObject.NULL); return; }
                if (running != null) throw new IllegalStateException("Another Complete Puzzle search is running.");
                starting = job;
                discardWhenEnded.remove(job);
                host.background(() -> {
                    try {
                        host.jobStore().write(job, state);
                        host.startJob(job);
                        reply(id, JSONObject.NULL);
                    } catch (Exception error) { starting = null; fail(id, error); }
                });
                return;
            }
            case "jobs.control": {
                String job = jobId(params), value = params.getString("value");
                if (!"pause".equals(value) && !"stop".equals(value)) throw new IllegalArgumentException("Unknown control.");
                if (job.equals(active())) host.controlJob(job, value);
                reply(id, JSONObject.NULL);
                return;
            }
            case "jobs.discard": {
                final String job = jobId(params);
                if (job.equals(active())) {
                    // Stop it; its file goes when the service lets go of it.
                    discardWhenEnded.add(job);
                    host.controlJob(job, "stop");
                    reply(id, JSONObject.NULL);
                    return;
                }
                host.background(() -> { host.jobStore().delete(job); reply(id, JSONObject.NULL); });
                return;
            }
            // The 1.x data, read once by the interface to bring it in; nothing here changes it.
            case "legacy.inventory": host.background(() -> {
                try { reply(id, host.legacy().inventory()); } catch (Exception error) { fail(id, error); }
            }); return;
            case "legacy.project": {
                final String project = params.getString("id");
                host.background(() -> { try { reply(id, host.legacy().project(project)); } catch (Exception error) { fail(id, error); } });
                return;
            }
            case "legacy.checkpoint": {
                final String project = params.getString("puzzleId"), file = params.getString("file");
                host.background(() -> { try { reply(id, host.legacy().checkpoint(project, file)); } catch (Exception error) { fail(id, error); } });
                return;
            }
            case "print.html": {
                String title = params.optString("title", "Crossword").replaceAll("[^A-Za-z0-9 ._()-]+", "-");
                if (title.isEmpty() || title.length() > 120) title = "Crossword";
                String html = params.getString("html");
                if (html.length() > MAX_PRINT) throw new IllegalArgumentException("This page is too large to print.");
                host.print(title, html, outcome -> reply(id, outcome));
                return;
            }
            case "legacy.complete": {
                String summary = params.optString("summary", "");
                host.recordMigration(params.getInt("version"), summary.length() > 2000 ? summary.substring(0, 2000) : summary);
                reply(id, JSONObject.NULL);
                return;
            }
            case "themes.status": reply(id, host.themeStatus()); return;
            case "themes.connect": host.themeConnect(label -> reply(id, label)); return;
            case "themes.ask": {
                JSONObject request = params.getJSONObject("request");
                ThemeAssistant.checkRequest(request);
                host.themeAsk(request, answer -> reply(id, answer), error -> fail(id, error));
                return;
            }
            // The Ginsberg clue file the app keeps, as 1.x did; the page reads its content from /api/clue-file.
            case "clues.file": host.background(() -> {
                try { reply(id, host.clueFile()); } catch (Exception error) { fail(id, error); }
            }); return;
            case "clues.choose": host.chooseClueFile(file -> reply(id, file), error -> fail(id, error)); return;
            case "clues.forget": host.forgetClueFile(); reply(id, JSONObject.NULL); return;
            default: throw new IllegalArgumentException("Unknown request " + method + ".");
        }
    }

    /** From the service (main thread): a progress view, the final view ({@code ended}), or null when the search failed. */
    void jobChanged(final String job, String viewJson, boolean ended) {
        if (job.equals(starting) && (ended || viewJson == null)) starting = null;
        if (discardWhenEnded.contains(job)) {
            if (ended || viewJson == null) host.background(() -> { host.jobStore().delete(job); discardWhenEnded.remove(job); });
            return;
        }
        try {
            if (viewJson == null) {
                event("jobs.error", new JSONObject().put("id", job).put("message", "The search stopped unexpectedly. Its last checkpoint is kept."));
            } else if (!ended) {
                long now = host.now();
                if (now - progressAt < PROGRESS_INTERVAL_MS) return;
                progressAt = now;
                event("jobs.progress", new JSONObject().put("id", job).put("view", new JSONObject(viewJson)));
            } else {
                host.background(() -> {
                    try {
                        String state = host.jobStore().read(job);
                        if (state == null) event("jobs.error", new JSONObject().put("id", job).put("message", "The search result was not found."));
                        else event("jobs.finished", new JSONObject().put("id", job).put("state", state));
                    } catch (Exception error) { /* the page reads the store when it reconnects */ }
                });
            }
        } catch (Exception ignored) { /* a view the page cannot use is skipped */ }
    }

    /** Asks the page to close what is open; it answers app.backHandled, or app.exit when nothing is. */
    void back() { backPending = true; try { event("app.back", new JSONObject()); } catch (Exception ignored) { } }
    /** A new page has its channel: nothing it was asked before is waiting. */
    void connected() { backPending = false; }
    /** True while the page has not answered the last back gesture. */
    boolean backPending() { return backPending; }
    /** The app is going to the background: the page saves pending edits now. */
    void pause() { try { event("app.pause", new JSONObject()); } catch (Exception ignored) { } }
    /** A notification asked to show a search's result. */
    void openJob(String job) { try { event("app.openJob", new JSONObject().put("id", job)); } catch (Exception ignored) { } }

    private String active() {
        String running = host.runningJob();
        return running != null ? running : starting;
    }
    private static String jobId(JSONObject params) throws Exception {
        String job = params.getString("id");
        if (!CompleteJobStore.validId(job)) throw new IllegalArgumentException("Invalid search id.");
        return job;
    }
    private void event(String name, JSONObject data) throws Exception {
        host.send(new JSONObject().put("event", name).put("data", data).toString());
    }
    private void reply(long id, Object result) {
        try { host.send(new JSONObject().put("id", id).put("result", result == null ? JSONObject.NULL : result).toString()); }
        catch (Exception ignored) { }
    }
    private void fail(long id, Exception error) {
        String message = error.getMessage() == null || error.getMessage().isEmpty() ? "The app could not do that." : error.getMessage();
        try { host.send(new JSONObject().put("id", id).put("error", message).toString()); } catch (Exception ignored) { }
    }
}
