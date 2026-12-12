package com.jon.crosswordstudio;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Crossword Studio 2.0: the CrossWeb interface, packaged in the APK and shown in a WebView at
 * the app's own origin ({@link StudioRoutes}). It works offline; only clue history and the
 * solving archives use the network, through fixed native routes.
 *
 * Native functions are reachable only through the message channel ({@link StudioBridge}) that
 * this activity posts to its own origin after each page load. No Java object is injected into the
 * page, file and content URLs are off, other sites open in the browser, and the page cannot open
 * windows. Complete Puzzle searches run in {@link CompleteJobService} and continue when this
 * activity closes; the interface reconnects to them when it opens again.
 *
 * The 1.x interface ({@link MainActivity}) stays installed beside it, with its data untouched.
 */
public final class StudioActivity extends Activity implements CompleteJobService.Observer {
    private static final String TAG = "StudioActivity";
    private static final int REQUEST_SAVE = 21, REQUEST_OPEN = 22, REQUEST_NOTIFY = 23, REQUEST_CLUE = 24;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newFixedThreadPool(2);
    private FrameLayout frame;
    private WebView web;
    /** The separate page being printed, kept while the print dialog lays it out. */
    private WebView printing;
    private StudioRoutes routes;
    private SolveSource sources;
    private final ClueHistoryProxy clueHistory = new ClueHistoryProxy();
    private StudioBridge bridge;
    private WebMessagePort port;
    private ValueCallback<Uri[]> pendingFile;
    private byte[] pendingSave;
    private StudioBridge.Done<String> pendingSaveDone;
    private StudioBridge.Done<Boolean> pendingNotify;
    private StudioBridge.Done<JSONObject> pendingClue;
    private StudioBridge.Done<Exception> pendingClueFailed;
    private String pendingOpenJob;
    private boolean destroyed;
    private static boolean workersRouted;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            routes = new StudioRoutes(dataFiles());
            try (InputStream registry = getAssets().open("solving/routes.json")) { sources = SolveSource.read(registry); }
        } catch (Exception missing) { throw new IllegalStateException("The 2.0 interface is missing from this build.", missing); }
        bridge = new StudioBridge(new BridgeHost());
        frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFFF4F5F1);
        if (Build.VERSION.SDK_INT >= 30) {
            // Drawn edge to edge (required from Android 15); the interface stays clear of the bars, cutouts and keyboard.
            getWindow().setDecorFitsSystemWindows(false);
            frame.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(frame);
        CompleteJobService.observe(this);
        pendingOpenJob = getIntent().getStringExtra(CompleteJobService.EXTRA_OPEN_JOB);
        PackageInfo provider = WebView.getCurrentWebViewPackage();
        if (provider == null || !StudioRoutes.webViewSupported(provider.versionName)) { needWebView(provider); return; }
        try { createWebView(); }
        catch (RuntimeException missing) { Log.w(TAG, "No usable WebView", missing); web = null; frame.removeAllViews(); needWebView(null); }
    }

    /**
     * The interface needs a current Android System WebView (see {@link StudioRoutes#MIN_WEBVIEW}). On a
     * device whose WebView is missing or older, say so plainly and offer the update and Classic, instead
     * of a blank page. Nothing is changed; the puzzles stay where they are.
     */
    private void needWebView(PackageInfo provider) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        column.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(this);
        title.setText("Crossword Studio needs a newer Android System WebView");
        title.setTextSize(20); title.setTextColor(0xFF1D2521);
        TextView body = new TextView(this);
        body.setText((provider == null ? "No Android System WebView is available on this device."
            : "This device has version " + provider.versionName + "; version " + StudioRoutes.MIN_WEBVIEW + " or later is needed.")
            + " Your puzzles are safe. Until the WebView is updated, use Crossword Studio Classic.");
        body.setTextSize(16); body.setTextColor(0xFF1D2521); body.setPadding(0, pad / 2, 0, pad);
        final String webview = provider == null ? "com.google.android.webview" : provider.packageName;
        Button update = new Button(this);
        update.setText("Update Android System WebView");
        update.setAllCaps(false);
        update.setOnClickListener(view -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + webview))); }
            catch (ActivityNotFoundException noStore) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + webview)).addCategory(Intent.CATEGORY_BROWSABLE)); }
                catch (ActivityNotFoundException none) { Log.w(TAG, "No store or browser to update the WebView"); }
            }
        });
        Button classic = new Button(this);
        classic.setText("Open Crossword Studio Classic");
        classic.setAllCaps(false);
        classic.setOnClickListener(view -> startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        column.addView(title); column.addView(body); column.addView(update); column.addView(classic);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        frame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    }

    /** The offline files the interface reads from its root: {@code web/manifest.json}, written when the APK is built. */
    private Map<String, String> dataFiles() throws Exception {
        try (InputStream input = getAssets().open("web/manifest.json")) {
            JSONObject data = new JSONObject(ProjectStore.read(input, 1_000_000)).getJSONObject("data");
            Map<String, String> files = new HashMap<>();
            for (Iterator<String> names = data.keys(); names.hasNext(); ) {
                String name = names.next();
                files.put(name, data.getJSONObject(name).getString("asset"));
            }
            return files;
        }
    }

    /**
     * WebView can send a dedicated Worker's subresource requests here instead of to the page's
     * WebViewClient (WebView 124, QA 48929946133). The client is process-wide and can run off
     * the UI thread. Capture only the immutable routes and application assets, never an Activity,
     * WebView, document grant or bridge. Both outlive a renderer restart or Activity recreation.
     */
    private static synchronized void routeWorkers(StudioRoutes routes, AssetManager assets) {
        if (workersRouted) return;
        ServiceWorkerController controller = ServiceWorkerController.getInstance();
        ServiceWorkerWebSettings settings = controller.getServiceWorkerWebSettings();
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccess(false);
        controller.setServiceWorkerClient(new ServiceWorkerClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                StudioRoutes.Route route = routes.workerRoute(request.getMethod(), request.getUrl().toString());
                if (route.kind != StudioRoutes.Kind.ASSET) return refused(route.status);
                try { return assetResponse(route, assets); }
                catch (java.io.IOException missing) { return refused(404); }
            }
        });
        workersRouted = true;
    }

    private void createWebView() {
        routeWorkers(routes, getApplicationContext().getAssets());
        web = new WebView(this);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setTextZoom(100);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        frame.addView(web, new FrameLayout.LayoutParams(-1, -1));
        web.loadUrl(StudioRoutes.START);
    }

    private final class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (StudioRoutes.HOST.equals(uri.getAuthority()) && "https".equals(uri.getScheme())) return false;
            // Links to other sites open in the browser, never in the interface's WebView.
            if ("https".equals(uri.getScheme()) && request.hasGesture()) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)); }
                catch (ActivityNotFoundException none) { Log.w(TAG, "No browser for a link"); }
            }
            return true;
        }
        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            return respond(request);
        }
        @Override public void onPageFinished(WebView view, String url) {
            // Only the interface page gets the channel; the solving pages at /solving/ never do.
            if (view != web) return;
            if (StudioRoutes.interfacePage(url)) connect(); else closePort();
        }
        @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // The page's renderer ended (memory pressure or a crash): start a fresh one; saved work is in storage.
            Log.w(TAG, "The interface's renderer ended; reloading.");
            if (view == web) {
                closePort();
                frame.removeView(web);
                web.destroy();
                web = null;
                if (!destroyed) createWebView();
            }
            return true;
        }
    }

    private static WebResourceResponse assetResponse(StudioRoutes.Route route, AssetManager assets) throws java.io.IOException {
        return new WebResourceResponse(route.mime, route.text() ? "UTF-8" : null, 200, "OK", route.headers, assets.open(route.asset));
    }

    private WebResourceResponse respond(WebResourceRequest request) {
        StudioRoutes.Route route = routes.route(request.getMethod(), request.getUrl().toString());
        try {
            switch (route.kind) {
                case ASSET:
                    return assetResponse(route, getAssets());
                case CLUE_HISTORY: {
                    ClueHistoryProxy.Reply reply = clueHistory.handle(route.query);
                    Map<String, String> headers = new HashMap<>(route.headers);
                    if (reply.retryAfterSeconds > 0) headers.put("Retry-After", String.valueOf(reply.retryAfterSeconds));
                    return new WebResourceResponse("application/json", "UTF-8", reply.status, reason(reply.status), headers,
                        new ByteArrayInputStream(reply.body.getBytes(StandardCharsets.UTF_8)));
                }
                case CLUE_FILE: {
                    // The kept clue file's content, streamed from its document; nothing is copied into the app.
                    String kept = keptClueFile();
                    InputStream content = kept == null ? null : getContentResolver().openInputStream(Uri.parse(kept));
                    if (content == null) return refused(404);
                    return new WebResourceResponse(route.mime, null, 200, "OK", route.headers, content);
                }
                case SOLVE_SOURCE: {
                    Uri uri = request.getUrl();
                    SolveSource.Result result = sources.fetch(uri.getQueryParameter("route"), uri.getQueryParameter("arg"));
                    return new WebResourceResponse(result.mime, null, result.status, reason(result.status), result.headers, new ByteArrayInputStream(result.body));
                }
                default: return refused(route.status);
            }
        } catch (Exception unavailable) {
            Log.w(TAG, "Could not serve " + route, unavailable);
            return refused(404);
        }
    }
    private static WebResourceResponse refused(int status) {
        return new WebResourceResponse("text/plain", "UTF-8", status, reason(status), Collections.singletonMap("Cache-Control", "no-store"), new ByteArrayInputStream(new byte[0]));
    }
    private static String reason(int status) {
        switch (status) {
            case 200: return "OK"; case 400: return "Bad Request"; case 403: return "Forbidden"; case 404: return "Not Found";
            case 405: return "Method Not Allowed"; case 413: return "Payload Too Large"; case 429: return "Too Many Requests";
            case 502: return "Bad Gateway"; case 503: return "Service Unavailable"; case 504: return "Gateway Timeout";
            default: return "Error";
        }
    }

    /** A fresh channel for the page that just loaded; the previous page's port is closed. */
    private void connect() {
        closePort();
        WebMessagePort[] channel = web.createWebMessageChannel();
        port = channel[0];
        final WebMessagePort mine = port;
        mine.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
            @Override public void onMessage(WebMessagePort source, WebMessage message) {
                // Only the page now shown at this origin, on the port it was given, is answered.
                if (mine != port || web == null || !StudioRoutes.interfacePage(web.getUrl())) return;
                bridge.receive(message.getData());
            }
        }, main);
        bridge.connected();
        web.postWebMessage(new WebMessage(StudioBridge.HANDSHAKE, new WebMessagePort[] { channel[1] }), Uri.parse(StudioRoutes.ORIGIN));
        if (pendingOpenJob != null) { bridge.openJob(pendingOpenJob); pendingOpenJob = null; }
    }
    private void closePort() {
        if (port != null) { try { port.close(); } catch (Exception ignored) { } port = null; }
    }

    private final class BridgeHost implements StudioBridge.Host {
        @Override public String versionName() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception unknown) { return ""; }
        }
        @Override public int versionCode() {
            try { return (int) getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); } catch (Exception unknown) { return 0; }
        }
        @Override public void saveFile(String name, String mime, byte[] bytes, StudioBridge.Done<String> done) {
            if (pendingSaveDone != null) throw new IllegalStateException("Another file is waiting to be saved.");
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, name);
            pendingSave = bytes; pendingSaveDone = done;
            try { startActivityForResult(intent, REQUEST_SAVE); }
            catch (ActivityNotFoundException none) { pendingSave = null; pendingSaveDone = null; throw new IllegalStateException("This device has no file picker."); }
        }
        @Override public void enableNotifications(StudioBridge.Done<Boolean> done) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                if (pendingNotify != null) pendingNotify.done(false);
                pendingNotify = done;
                requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, REQUEST_NOTIFY);
                return;
            }
            done.done(manager.areNotificationsEnabled());
        }
        @Override public CompleteJobStore jobStore() { return CompleteJobService.store(StudioActivity.this); }
        @Override public String runningJob() { return CompleteJobService.runningJob(); }
        @Override public void startJob(String id) { CompleteJobService.request(StudioActivity.this, CompleteJobService.ACTION_START, id, 0); }
        @Override public void controlJob(String id, String value) {
            CompleteJobService.request(StudioActivity.this, "pause".equals(value) ? CompleteJobService.ACTION_PAUSE : CompleteJobService.ACTION_STOP, id, 0);
        }
        @Override public void exit() { moveTaskToBack(true); }
        @Override public void print(String title, String html, StudioBridge.Done<String> done) {
            if (printing != null) { printing.destroy(); printing = null; }
            final WebView page = new WebView(StudioActivity.this);
            WebSettings settings = page.getSettings();
            // The page is the interface's own print layout: it needs no script, file or network.
            settings.setJavaScriptEnabled(false);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setBlockNetworkLoads(true);
            page.setWebViewClient(new WebViewClient() {
                boolean opened;
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    return new WebResourceResponse("text/plain", "utf-8", 403, "Refused", java.util.Collections.<String, String>emptyMap(), new java.io.ByteArrayInputStream(new byte[0]));
                }
                @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
                @Override public void onPageFinished(WebView view, String url) {
                    if (opened || view != printing || destroyed) return;
                    opened = true;
                    try {
                        PrintManager manager = (PrintManager) getSystemService(PRINT_SERVICE);
                        PrintAttributes attributes = new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build();
                        manager.print(title, view.createPrintDocumentAdapter(title), attributes);
                        done.done("shown");
                    } catch (RuntimeException unavailable) {
                        Log.w(TAG, "Printing is unavailable", unavailable);
                        done.done("unavailable");
                    }
                }
            });
            // Kept until the next print or until the activity ends, while the print dialog uses it.
            printing = page;
            page.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
        }
        @Override public LegacyData legacy() {
            java.util.List<String> bans = LegacyData.none();
            try (InputStream input = getAssets().open("default-exclusions.txt")) { bans = LegacyData.bans(ProjectStore.read(input, 1_000_000)); }
            catch (Exception missing) { Log.w(TAG, "Default exclusions not found; 1.x bans are kept in full."); }
            return new LegacyData(getFilesDir(), getSharedPreferences("studio", MODE_PRIVATE).getAll(), bans,
                getSharedPreferences("vocabulary", MODE_PRIVATE).getAll());
        }
        @Override public void recordMigration(int version, String summary) {
            // A separate preferences file: the 1.x "studio" preferences are never written by 2.0.
            getSharedPreferences("studio2", MODE_PRIVATE).edit().putInt("legacyMigration", version)
                .putLong("legacyMigrationAt", System.currentTimeMillis()).putString("legacyMigrationSummary", summary).apply();
        }
        @Override public void background(Runnable task) { if (!work.isShutdown()) work.execute(task); }
        // The Ginsberg clue file the app keeps (KeptClueFile): chosen as in 1.x, with a persistable read grant.
        @Override public JSONObject clueFile() {
            String kept = keptClueFile();
            if (kept == null) return null;
            try { return describeClueFile(Uri.parse(kept)); }
            catch (Exception unreadable) { Log.w(TAG, "The kept clue file cannot be read", unreadable); return null; }
        }
        @Override public void chooseClueFile(StudioBridge.Done<JSONObject> done, StudioBridge.Done<Exception> failed) {
            if (pendingClue != null) throw new IllegalStateException("The file picker is already open.");
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            pick.putExtra(Intent.EXTRA_LOCAL_ONLY, true);
            String current = keptClueFile();
            pick.putExtra(DocumentsContract.EXTRA_INITIAL_URI, current != null ? Uri.parse(current)
                : DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"));
            pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            pendingClue = done; pendingClueFailed = failed;
            try { startActivityForResult(pick, REQUEST_CLUE); }
            catch (ActivityNotFoundException none) { pendingClue = null; pendingClueFailed = null; throw new IllegalStateException("This device has no file picker."); }
        }
        @Override public void forgetClueFile() { keepClueFile(null); }
        // The 1.x theme assistant's saved connection, shared with Classic (preferences crossword_ai_gateway).
        @Override public String themeStatus() { return ThemeAssistant.connectionLabel(StudioActivity.this); }
        @Override public void themeConnect(StudioBridge.Done<String> done) {
            ThemeAssistant.settings(StudioActivity.this, () -> { }, () -> done.done(ThemeAssistant.connectionLabel(StudioActivity.this)));
        }
        @Override public void themeAsk(JSONObject request, StudioBridge.Done<JSONObject> done, StudioBridge.Done<Exception> failed) {
            // A request can take a minute and a half: on its own thread, as in 1.x, so other requests are not held up.
            Thread worker = new Thread(() -> {
                try { done.done(ThemeAssistant.ask(StudioActivity.this, request)); }
                catch (Exception error) { failed.done(error); }
            }, "theme-assistant");
            worker.setDaemon(true);
            worker.start();
        }
        @Override public void send(final String message) {
            main.post(() -> {
                WebMessagePort target = port;
                if (target != null && !destroyed) target.postMessage(new WebMessage(message));
            });
        }
        @Override public long now() { return System.currentTimeMillis(); }
    }

    private final class Chrome extends WebChromeClient {
        @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (pendingFile != null) pendingFile.onReceiveValue(null);
            pendingFile = callback;
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(intent, REQUEST_OPEN); }
            catch (ActivityNotFoundException missing) { pendingFile.onReceiveValue(null); pendingFile = null; }
            return true;
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_OPEN && pendingFile != null) {
            Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
            pendingFile.onReceiveValue(uri != null && "content".equals(uri.getScheme()) ? new Uri[] { uri } : null);
            pendingFile = null;
        } else if (request == REQUEST_CLUE && pendingClue != null) {
            final StudioBridge.Done<JSONObject> done = pendingClue;
            final StudioBridge.Done<Exception> failed = pendingClueFailed;
            pendingClue = null; pendingClueFailed = null;
            final Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
            // Cancelled: the kept file stays as it was.
            if (uri == null) { done.done(null); return; }
            if (!"content".equals(uri.getScheme())) { failed.done(new IllegalArgumentException("Choose a document on this device.")); return; }
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            catch (SecurityException refused) { failed.done(new IllegalStateException("Android did not let the app keep this file. Choose it again, or choose another.")); return; }
            keepClueFile(uri.toString());
            work.execute(() -> {
                JSONObject kept;
                try { kept = describeClueFile(uri); }
                catch (Exception unreadable) { main.post(() -> failed.done(new IllegalStateException("The chosen file cannot be read."))); return; }
                main.post(() -> done.done(kept));
            });
        } else if (request == REQUEST_SAVE && pendingSaveDone != null) {
            final StudioBridge.Done<String> done = pendingSaveDone;
            final byte[] bytes = pendingSave;
            pendingSaveDone = null; pendingSave = null;
            final Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
            if (uri == null) { done.done("cancelled"); return; }
            work.execute(() -> {
                String outcome;
                try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                    if (output == null) throw new java.io.IOException("The file could not be opened.");
                    output.write(bytes);
                    outcome = "saved";
                } catch (Exception error) {
                    Log.w(TAG, "File not saved", error);
                    outcome = "cancelled";
                }
                final String reported = outcome;
                main.post(() -> done.done(reported));
            });
        }
    }

    private SharedPreferences studio2() { return getSharedPreferences("studio2", MODE_PRIVATE); }
    /** The kept clue file's URI, while the app still holds a read grant for it; otherwise null. */
    private String keptClueFile() {
        String kept = KeptClueFile.current(studio2().getAll(), getSharedPreferences("studio", MODE_PRIVATE).getAll());
        if (kept == null) return null;
        Uri uri = Uri.parse(kept);
        for (UriPermission grant : getContentResolver().getPersistedUriPermissions())
            if (grant.isReadPermission() && uri.equals(grant.getUri())) return kept;
        return null;
    }
    /** Keeps {@code uri} in 2.0's own preferences (null disconnects), then releases 2.0's earlier grant unless Classic uses it. */
    private void keepClueFile(String uri) {
        String released = KeptClueFile.released(studio2().getAll(), getSharedPreferences("studio", MODE_PRIVATE).getAll(), uri);
        studio2().edit().putString(KeptClueFile.PREF, uri == null ? "" : uri).commit();
        if (released == null) return;
        try { getContentResolver().releasePersistableUriPermission(Uri.parse(released), Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (SecurityException gone) { /* The document provider already revoked the grant. */ }
    }
    private JSONObject describeClueFile(Uri uri) throws Exception {
        String name = null;
        long size = -1;
        try (android.database.Cursor row = getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE }, null, null, null)) {
            if (row != null && row.moveToFirst()) {
                if (!row.isNull(0)) name = row.getString(0);
                if (!row.isNull(1)) size = row.getLong(1);
            }
        }
        if (size < 0) {
            // A provider that does not report the size: count it once.
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new java.io.IOException("The clue file cannot be opened.");
                byte[] buffer = new byte[64 * 1024];
                size = 0;
                for (int read; (read = input.read(buffer)) > 0; ) size += read;
            }
        }
        return KeptClueFile.describe(name, size);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_NOTIFY || pendingNotify == null) return;
        StudioBridge.Done<Boolean> done = pendingNotify;
        pendingNotify = null;
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        done.done(granted && getSystemService(NotificationManager.class).areNotificationsEnabled());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String job = intent.getStringExtra(CompleteJobService.EXTRA_OPEN_JOB);
        if (job == null) return;
        if (port != null) bridge.openJob(job); else pendingOpenJob = job;
    }

    @Override public void changed(String jobId, String viewJson, boolean ended) { bridge.jobChanged(jobId, viewJson, ended); }

    @Override public void onBackPressed() {
        // The interface closes its open dialog, or asks to leave; a page that does not answer is left at once.
        if (port == null && web != null && web.canGoBack()) { web.goBack(); return; }
        if (port == null || bridge.backPending()) { super.onBackPressed(); return; }
        bridge.back();
    }

    @Override protected void onPause() {
        bridge.pause();
        if (web != null) web.onPause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }
    @Override protected void onDestroy() {
        destroyed = true;
        CompleteJobService.unobserve(this);
        if (pendingFile != null) pendingFile.onReceiveValue(null);
        closePort();
        if (web != null) { frame.removeView(web); web.destroy(); web = null; }
        if (printing != null) { printing.destroy(); printing = null; }
        work.shutdown();
        super.onDestroy();
    }
}
