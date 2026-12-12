package com.jon.crosswordstudio;

import java.net.URI;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What the 2.0 interface's origin serves. The interface is CrossWeb's compiled bundle, packaged in
 * the APK; every request the WebView makes is answered here and nothing is loaded from anywhere
 * else:
 *
 * - {@code /} and {@code /index.html}: the interface page; {@code /assets/*}: its scripts,
 *   styles and catalogs; {@code /solving/*}: the solving tools.
 * - {@code /<name>}: the offline vocabulary and notices listed in {@code web/manifest.json}.
 * - {@code /api/clue-history} and {@code /api/solve-source}: answered natively, the same
 *   single-answer and fixed-route requests the private web deployment answers.
 * - Any other host, method or path is refused.
 *
 * Plain Java, so the rules are tested on the host.
 */
final class StudioRoutes {
    static final String HOST = "appassets.androidplatform.net";
    static final String ORIGIN = "https://" + HOST;
    static final String START = ORIGIN + "/";

    /**
     * The oldest Android System WebView (Chromium major version) the interface runs in. The bundle is
     * built for ES2022 and calls structuredClone, which arrived in Chromium 98.
     */
    static final int MIN_WEBVIEW = 98;
    static boolean webViewSupported(String versionName) {
        if (versionName == null) return false;
        int end = 0;
        while (end < versionName.length() && end < 6 && Character.isDigit(versionName.charAt(end))) end++;
        return end > 0 && end < 6 && Integer.parseInt(versionName.substring(0, end)) >= MIN_WEBVIEW;
    }

    /** Whether a URL is the interface page itself (the one page given the native channel), not a solving page. */
    static boolean interfacePage(String url) {
        if (url == null) return false;
        try {
            URI uri = new URI(url);
            String path = uri.getRawPath();
            return "https".equals(uri.getScheme()) && HOST.equals(uri.getRawAuthority())
                && ("/".equals(path) || "/index.html".equals(path));
        } catch (Exception malformed) { return false; }
    }
    enum Kind { ASSET, CLUE_HISTORY, SOLVE_SOURCE, CLUE_FILE, REFUSED }

    static final class Route {
        final Kind kind; final int status; final String asset, mime, query;
        final Map<String, String> headers;
        private Route(Kind kind, int status, String asset, String mime, String query, Map<String, String> headers) {
            this.kind = kind; this.status = status; this.asset = asset; this.mime = mime; this.query = query; this.headers = headers;
        }
        static Route refused(int status) { return new Route(Kind.REFUSED, status, null, "text/plain", null, Collections.<String, String>emptyMap()); }
        boolean text() { return mime.startsWith("text/") || mime.equals("application/json") || mime.equals("image/svg+xml"); }
        @Override public String toString() { return kind + " " + status + (asset == null ? "" : " " + asset + " " + mime); }
    }

    /**
     * The interface may reach only this origin. Scripts are the bundle's own files; workers are
     * module scripts from the same origin; styles include React's inline style attributes.
     */
    static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
        + "img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; worker-src 'self'; manifest-src 'self'; "
        + "object-src 'none'; base-uri 'none'; form-action 'none'; frame-src 'none'; frame-ancestors 'none'";
    static final Map<String, String> HOST_NOTICES;
    static {
        Map<String, String> notices = new java.util.LinkedHashMap<>();
        notices.put("JAVET-LICENSE.txt", "licenses/runtime/JAVET-LICENSE.txt");
        notices.put("V8-LICENSE.txt", "licenses/runtime/V8-LICENSE.txt");
        notices.put("unorm-LICENSE.md", "licenses/unorm-LICENSE.md");
        HOST_NOTICES = Collections.unmodifiableMap(notices);
    }
    private static final Pattern BUNDLE_FILE = Pattern.compile("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)*\\.(js|css|json|wasm|svg|png|woff2|txt)");
    private static final Pattern SOLVING_FILE = Pattern.compile("[a-z]+\\.(html|js|css)");
    private final Map<String, String> data;

    /** {@code data}: each offline file the interface fetches from its root, and where it is in the APK's assets. */
    StudioRoutes(Map<String, String> data) { this.data = Collections.unmodifiableMap(new HashMap<>(data)); }

    /** The process-wide Worker client serves only packaged files. Never proxy APIs or fall through to DNS. */
    Route workerRoute(String method, String url) {
        Route route = route(method, url);
        return route.kind == Kind.ASSET || route.kind == Kind.REFUSED ? route : Route.refused(403);
    }

    Route route(String method, String url) {
        if (!"GET".equals(method)) return Route.refused(405);
        URI uri;
        try { uri = new URI(url); } catch (Exception invalid) { return Route.refused(400); }
        if (!"https".equals(uri.getScheme()) || !HOST.equals(uri.getRawAuthority())) return Route.refused(403);
        String path = uri.getRawPath();
        if (path == null || path.isEmpty() || path.contains("%") || path.contains("..") || path.contains("//")) return Route.refused(404);
        if ("/api/clue-history".equals(path)) return new Route(Kind.CLUE_HISTORY, 200, null, "application/json", uri.getRawQuery(), noStore());
        if ("/api/solve-source".equals(path)) return new Route(Kind.SOLVE_SOURCE, 200, null, "application/json", uri.getRawQuery(), noStore());
        // The content of the clue file the app keeps (KeptClueFile), read from its document each time; no query names a file.
        if ("/api/clue-file".equals(path)) return new Route(Kind.CLUE_FILE, 200, null, "application/octet-stream", null, noStore());
        if ("/".equals(path) || "/index.html".equals(path)) {
            Map<String, String> headers = base("no-cache");
            headers.put("Content-Security-Policy", CONTENT_SECURITY_POLICY);
            headers.put("Referrer-Policy", "no-referrer");
            return asset("web/index.html", "index.html", headers);
        }
        if (path.startsWith("/assets/")) {
            String name = path.substring("/assets/".length());
            // Bundle file names carry their content hash, so they never change.
            if (BUNDLE_FILE.matcher(name).matches()) return asset("web/assets/" + name, name, base("max-age=31536000, immutable"));
            return Route.refused(404);
        }
        if (path.startsWith("/solving/")) {
            String name = path.substring("/solving/".length());
            if (SOLVING_FILE.matcher(name).matches()) return asset("solving/" + name, name, base("no-cache"));
            return Route.refused(404);
        }
        if (path.startsWith("/licenses/")) {
            // The notices for code only the app adds (the background runtime), shown in Help and credits.
            String location = HOST_NOTICES.get(path.substring("/licenses/".length()));
            return location == null ? Route.refused(404) : asset(location, location, base("no-cache"));
        }
        String name = path.substring(1);
        String location = data.get(name);
        // The page asks for vocabulary with its content hash in the query, so the cache follows the data.
        if (location != null) return asset(location, name, base("no-cache"));
        return Route.refused(404);
    }

    private static Route asset(String location, String name, Map<String, String> headers) {
        return new Route(Kind.ASSET, 200, location, mime(name), null, headers);
    }
    private static Map<String, String> base(String cache) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", cache);
        headers.put("X-Content-Type-Options", "nosniff");
        return headers;
    }
    private static Map<String, String> noStore() {
        Map<String, String> headers = base("private, no-store");
        return headers;
    }
    static String mime(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".html")) return "text/html";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "text/javascript";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".md")) return "text/markdown";
        if (lower.endsWith(".wasm")) return "application/wasm";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }
}
