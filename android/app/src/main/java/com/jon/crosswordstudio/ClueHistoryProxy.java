package com.jon.crosswordstudio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The 2.0 interface's {@code /api/clue-history}, answered in the app as the private web
 * deployment answers it (CrossWeb api/clue-history.ts): one complete uppercase answer per
 * request, sent to the clue service's single-answer address and nothing else. Responses are
 * cached for a day; the service's rate limits are respected and repeated failures pause lookups
 * briefly. No puzzle, answer list, draft clue or address is ever accepted.
 */
final class ClueHistoryProxy {
    interface Opener { HttpURLConnection open(URL url) throws IOException; }
    interface Clock { long now(); }
    static final class Reply {
        final int status; final String body; final int retryAfterSeconds;
        Reply(int status, String body, int retryAfterSeconds) { this.status = status; this.body = body; this.retryAfterSeconds = retryAfterSeconds; }
    }
    private static final Pattern ANSWER = Pattern.compile("[A-Z]{2,100}");
    static final int MAX_BYTES = 2_000_000;
    private static final long CACHE_MS = 86_400_000L;
    private static final int CACHE_ENTRIES = 150, CACHE_BYTES = 16_000_000, PER_MINUTE = 160, MAX_CONCURRENT = 10;
    private static final class Pending { final CountDownLatch done = new CountDownLatch(1); Reply reply; }
    private static final class Cached { final String body; final int bytes; final long expires; Cached(String b, int n, long e) { body = b; bytes = n; expires = e; } }

    private final String endpoint;
    private final Opener opener;
    private final Clock clock;
    private final int timeoutMs;
    private final LinkedHashMap<String, Cached> cache = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, Pending> pending = new HashMap<>();
    private final ArrayDeque<Long> starts = new ArrayDeque<>();
    private int cachedBytes, failures;
    private long pausedUntil;

    ClueHistoryProxy() { this(ReferenceLookup.BASE, url -> (HttpURLConnection) url.openConnection(), System::currentTimeMillis, 15000); }
    ClueHistoryProxy(String endpoint, Opener opener, Clock clock, int timeoutMs) {
        this.endpoint = endpoint; this.opener = opener; this.clock = clock; this.timeoutMs = timeoutMs;
    }

    static Reply failure(int status, String message, int retryAfterSeconds) {
        return new Reply(status, new JSONObject(java.util.Collections.singletonMap("error", message)).toString(), retryAfterSeconds);
    }

    /** Answers one request given its raw query string. Blocks while the service answers; never throws. */
    Reply handle(String rawQuery) {
        String answer = answerOf(rawQuery);
        if (answer == null) return failure(400, "Provide one complete uppercase answer.", 0);
        Pending mine, theirs;
        synchronized (this) {
            long now = clock.now();
            Cached hit = cache.get(answer);
            if (hit != null && hit.expires > now) return new Reply(200, hit.body, 0);
            if (hit != null) remove(answer);
            theirs = pending.get(answer);
            if (theirs == null) {
                if (pausedUntil > now) return failure(503, "The clue source is temporarily paused.", seconds(pausedUntil - now));
                while (!starts.isEmpty() && starts.peekFirst() <= now - 60_000) starts.pollFirst();
                if (starts.size() >= PER_MINUTE) return failure(429, "Too many clue lookups. Try again shortly.", Math.max(1, seconds(starts.peekFirst() + 60_000 - now)));
                if (pending.size() >= MAX_CONCURRENT) return failure(503, "Clue lookups are busy. Try again shortly.", 2);
                starts.addLast(now);
                mine = new Pending();
                pending.put(answer, mine);
            } else mine = null;
        }
        if (theirs != null) {
            try { theirs.done.await(); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return failure(502, "Clue history is unavailable. Try again later.", 0); }
            return theirs.reply;
        }
        Reply reply = retrieve(answer);
        synchronized (this) { pending.remove(answer); }
        mine.reply = reply; mine.done.countDown();
        return reply;
    }

    /** The answer of a query that has exactly one parameter, {@code answer}, holding 2 to 100 capital letters. */
    static String answerOf(String rawQuery) {
        if (rawQuery == null || rawQuery.indexOf('&') >= 0 || !rawQuery.startsWith("answer=")) return null;
        String answer = rawQuery.substring("answer=".length());
        return ANSWER.matcher(answer).matches() ? answer : null;
    }

    private Reply retrieve(String answer) {
        HttpURLConnection connection = null;
        boolean timedOut = false;
        try {
            // The same check every clue request passes: the service's address and one complete answer.
            String checked = ReferenceLookup.answerOf(ReferenceLookup.BASE + answer);
            connection = opener.open(new URL(endpoint + checked));
            connection.setRequestMethod("GET"); connection.setConnectTimeout(timeoutMs); connection.setReadTimeout(timeoutMs);
            connection.setInstanceFollowRedirects(false); connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json"); connection.setRequestProperty("User-Agent", ReferenceTools.USER_AGENT);
            int status = connection.getResponseCode();
            if (status == 429 || status == 503) {
                long delay = retryAfter(connection.getHeaderField("Retry-After"), status);
                synchronized (this) { pausedUntil = Math.max(pausedUntil, clock.now() + delay); }
                return failure(status, "The clue source is temporarily unavailable.", seconds(delay));
            }
            // Authentication, a challenge, a redirect or any other failure is never worked around.
            if (status != 200) throw new IOException("source status " + status);
            if (connection.getContentLengthLong() > MAX_BYTES) throw new IOException("source size");
            byte[] bytes;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count, total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) throw new IOException("source size");
                    output.write(buffer, 0, count);
                }
                bytes = output.toByteArray();
            }
            String body = new String(bytes, StandardCharsets.UTF_8);
            new JSONArray(body); // the service answers with a list; anything else is a failure
            synchronized (this) { remember(answer, body, bytes.length); failures = 0; }
            return new Reply(200, body, 0);
        } catch (SocketTimeoutException timeout) {
            timedOut = true;
        } catch (Exception error) {
            // No usable answer: the network or the service, not this answer.
        } finally {
            if (connection != null) connection.disconnect();
        }
        synchronized (this) {
            failures++;
            if (failures >= 3) pausedUntil = Math.max(pausedUntil, clock.now() + 15_000);
        }
        return timedOut ? failure(504, "Clue history timed out. Try again.", 0) : failure(502, "Clue history is unavailable. Try again later.", 0);
    }

    private long retryAfter(String raw, int status) {
        if (raw != null && raw.trim().matches("[0-9]{1,7}")) return Math.min(3_600_000L, Long.parseLong(raw.trim()) * 1000);
        return status == 429 ? 30_000 : 3_000;
    }
    private static int seconds(long ms) { return (int) Math.max(1, (ms + 999) / 1000); }
    private void remember(String answer, String body, int bytes) {
        remove(answer);
        cache.put(answer, new Cached(body, bytes, clock.now() + CACHE_MS));
        cachedBytes += bytes;
        Iterator<Map.Entry<String, Cached>> oldest = cache.entrySet().iterator();
        while ((cache.size() > CACHE_ENTRIES || cachedBytes > CACHE_BYTES) && oldest.hasNext()) {
            cachedBytes -= oldest.next().getValue().bytes; oldest.remove();
        }
    }
    private void remove(String answer) { Cached old = cache.remove(answer); if (old != null) cachedBytes -= old.bytes; }
}
