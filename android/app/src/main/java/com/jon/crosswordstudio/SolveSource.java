package com.jon.crosswordstudio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

/**
 * The solving tools' {@code /api/solve-source}: one GET to one of the fixed puzzle archives in
 * solving/routes.json, with an argument that route's pattern allows. Shared by the solving screen
 * and the 2.0 interface, which serve it at the same origin.
 */
final class SolveSource {
    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final class Result {
        final int status; final String mime; final Map<String, String> headers; final byte[] body;
        Result(int status, String mime, Map<String, String> headers, byte[] body) { this.status = status; this.mime = mime; this.headers = headers; this.body = body; }
        static Result error(int status) { return new Result(status, "text/plain", Collections.<String, String>emptyMap(), new byte[0]); }
    }
    private final JSONObject routes;
    SolveSource(JSONObject routes) { this.routes = routes; }
    static SolveSource read(InputStream registry) throws Exception {
        return new SolveSource(new JSONObject(new String(bytes(registry), java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** {@code name} and {@code arg} are the decoded query parameters {@code route} and {@code arg}. */
    Result fetch(String name, String arg) {
        try {
            JSONObject spec = name == null ? null : routes.optJSONObject(name);
            if (spec == null || arg == null || arg.length() > 160 || !arg.matches(spec.getString("arg"))) return Result.error(400);
            String encoded = URLEncoder.encode(arg, "UTF-8").replace("+", "%20");
            URL target = new URL(spec.getString("template").replace("{}", encoded));
            HttpURLConnection http = (HttpURLConnection) target.openConnection();
            try {
                http.setInstanceFollowRedirects(false);
                http.setConnectTimeout(8000); http.setReadTimeout(12000);
                http.setRequestProperty("User-Agent", "CrossStudio/1.2 (personal crossword solving)");
                int status = http.getResponseCode();
                if (status != 200) return Result.error(status >= 400 && status < 600 ? status : 502);
                if (http.getContentLengthLong() > MAX_BYTES) return Result.error(413);
                Map<String, String> headers = new HashMap<>();
                String pages = http.getHeaderField("X-WP-TotalPages");
                if (pages != null && pages.matches("[0-9]+")) headers.put("X-WP-TotalPages", pages);
                headers.put("Cache-Control", "no-store");
                try (InputStream input = http.getInputStream()) {
                    String mime = name.endsWith("-file") || "beq-legacy".equals(name) ? "application/octet-stream"
                        : "greene-index".equals(name) ? "text/plain" : "application/json";
                    return new Result(200, mime, headers, bytes(input));
                }
            } finally { http.disconnect(); }
        } catch (Exception unavailable) { return Result.error(502); }
    }
    static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int n;
        while ((n = in.read(buffer)) != -1) {
            if (out.size() + n > MAX_BYTES) throw new IOException("Puzzle source response too large");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
}
