package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Optional historical clue references, one answer at a time. No archive or provider credential is
 * bundled. This class holds the response parser, the local wording comparison, the network
 * transport, the two opt-in settings with their one disclosure, and the full-history window.
 * Queueing, caching and ranking are in {@link ReferenceLookup}.
 */
public final class ReferenceTools {
    private static final int INK = 0xff132d32;
    static final String PREFS = "studio";
    /** Opt-in, off by default: look up each complete answer opened in the clue workshop. */
    public static final String AUTO = "clueRefsAuto";
    /** Opt-in, off by default: a reference line for the selected row of All clues. */
    public static final String LIST = "clueRefsList";
    /** Lookup channels: one per view that can be waiting for an answer. */
    static final String WORKSHOP = "workshop", ROWS = "list", WINDOW = "window";
    /** A response with more rows keeps its most used rows. */
    public static final int MAX_ROWS = 5000;
    private static final int MAX_BYTES = 2000000;
    private static final String USER_AGENT = "CrosswordStudio/1.1 (single-answer clue reference)";
    private static ReferenceLookup shared;
    private ReferenceTools() { }

    public static final class ClueRow {
        public final String text;
        public final boolean nyt;
        public final int year, uses;
        public ClueRow(String text, boolean nyt, int year, int uses) { this.text = text; this.nyt = nyt; this.year = year; this.uses = uses; }
    }

    /** The app's one lookup queue and in-memory cache. Main thread only. */
    static ReferenceLookup lookup(Context context) {
        if (shared == null) {
            final SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS, 0);
            final Handler main = new Handler(Looper.getMainLooper());
            final ReferenceLookup lookup = new ReferenceLookup(() -> SystemClock.elapsedRealtime(), new Http(main), channel -> {
                String key = WORKSHOP.equals(channel) ? AUTO : ROWS.equals(channel) ? LIST : null;
                return key != null && prefs.getBoolean(key, false);
            });
            final Runnable pump = () -> lookup.pump();
            lookup.setWaker(delay -> { main.removeCallbacks(pump); main.postDelayed(pump, delay); });
            shared = lookup;
        }
        return shared;
    }

    public static boolean automatic(Context context, String key) { return context.getSharedPreferences(PREFS, 0).getBoolean(key, false); }

    /**
     * Switches one of the two automatic reference settings. Turning one on shows its disclosure
     * once, at that moment, and saves only when the constructor agrees. Turning one off saves at
     * once and abandons its lookups. changed runs afterwards either way, so the caller can show
     * the setting as it now stands.
     */
    public static void setAutomatic(Context context, String key, boolean on, Runnable changed) {
        final SharedPreferences prefs = context.getSharedPreferences(PREFS, 0);
        final boolean rows = LIST.equals(key);
        if (!on) {
            prefs.edit().putBoolean(key, false).apply();
            lookup(context).optOut(rows ? ROWS : WORKSHOP);
            if (changed != null) changed.run();
            return;
        }
        if (prefs.getBoolean(key, false)) { if (changed != null) changed.run(); return; }
        new AlertDialog.Builder(context).setTitle(rows ? "NYT reference line in All clues" : "Automatic NYT clue references")
            .setMessage((rows ? "The answer of the clue row you select" : "Each complete answer you open in the clue workshop")
                + " is sent to crosshare.org, in the address of an HTTPS request, to fetch its historical clues. Draft clues and the grid are not sent.")
            .setPositiveButton("Turn on", (dialog, which) -> prefs.edit().putBoolean(key, true).apply())
            .setNegativeButton("Cancel", null)
            .setOnDismissListener(dialog -> { if (changed != null) changed.run(); }).show();
    }

    /** Source, coverage and privacy details, shown only when asked for (here and from Settings). */
    public static void about(Context context) {
        TextView body = new TextView(context); body.setTextSize(14); body.setTextColor(INK);
        int pad = (int) (20 * context.getResources().getDisplayMetrics().density + .5f); body.setPadding(pad, pad / 2, pad, pad / 2);
        body.setText("Source. Historical clues come from Crosshare (crosshare.org) / the Ginsberg database. NYT marks a clue the source lists as having appeared in the NYT. The year is when the source last saw that wording, and × is its count of uses, in any publication.\n\n"
            + "What is sent. A lookup is one HTTPS request with the answer in its address. Crosshare also receives ordinary request details such as your IP address. Draft clues, the grid and other puzzle data are not sent. Wording is compared on this device.\n\n"
            + "What is kept. Up to " + ReferenceLookup.CACHE_ANSWERS + " looked-up answers stay in memory until the app closes. Nothing is saved to storage.\n\n"
            + "Limits. The archive can be incomplete or dated. A clue that is not listed is not shown to be new or original.\n\n"
            + "XWord Info opens that site's own page for the answer in your browser.");
        ScrollView scroll = new ScrollView(context); scroll.addView(body);
        new AlertDialog.Builder(context).setTitle("Clue references").setView(scroll).setPositiveButton("Done", null).show();
    }

    /** The full returned history for one complete answer, with the NYT filter and the wording comparison. */
    public static void show(Context context, String answer, String currentClue) {
        if (!ReferenceLookup.valid(answer)) { Toast.makeText(context, "Finish the answer first.", Toast.LENGTH_SHORT).show(); return; }
        ReferencePanel panel = new ReferencePanel(context, WINDOW, true);
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density + .5f); panel.setPadding(pad, pad / 4, pad, pad / 2);
        ScrollView scroll = new ScrollView(context); scroll.addView(panel);
        new AlertDialog.Builder(context).setTitle("Clue history: " + answer).setView(scroll).setPositiveButton("Close", null).show();
        panel.show(answer, currentClue, false, true);
    }

    static void openXwordInfo(Context context, String answer) {
        if (!ReferenceLookup.valid(answer)) return;
        try { context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.xwordinfo.com/Finder?w=" + Uri.encode(answer)))); }
        catch (ActivityNotFoundException error) { Toast.makeText(context, "No browser is available to open this reference.", Toast.LENGTH_LONG).show(); }
    }

    /**
     * Reads a response. Malformed and duplicate rows are skipped. A response with more than
     * {@link #MAX_ROWS} usable rows keeps its most used rows, so a very common answer still has
     * references and memory stays bounded.
     */
    public static List<ClueRow> parse(String json) throws Exception {
        JSONArray data = new JSONArray(json);
        List<ClueRow> result = new ArrayList<>(); Set<String> seen = new HashSet<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i); if (row == null || !(row.opt("c") instanceof String) || !(row.opt("n") instanceof Boolean)) continue;
            String clue = row.getString("c").trim(); int year = row.optInt("y", 0), uses = row.optInt("f", 0);
            if (clue.isEmpty() || clue.length() > 2000 || year < 1900 || year > 2200 || uses < 0) continue;
            String key = clue + "\n" + row.getBoolean("n"); if (seen.add(key)) result.add(new ClueRow(clue, row.getBoolean("n"), year, uses));
        }
        if (result.size() > MAX_ROWS) result = ReferenceLookup.top(result, false, MAX_ROWS);
        return Collections.unmodifiableList(result);
    }

    /** How long the service asked callers to wait, in milliseconds: its Retry-After seconds, and at least five minutes for "too many requests". */
    static long retryAfterMs(int status, String header) {
        long wait = 0;
        if (header != null && header.trim().matches("\\d{1,7}")) wait = Long.parseLong(header.trim()) * 1000L;
        if (status == 429) wait = Math.max(wait, 300000L);
        return wait;
    }

    private static final class Unavailable extends Exception {
        private static final long serialVersionUID = 1L;
        final long retryAfterMs;
        Unavailable(long retryAfterMs) { super("Reference service unavailable"); this.retryAfterMs = retryAfterMs; }
    }

    /** One HTTPS GET. The address, which ends in the answer, is the only thing that differs between requests. */
    static List<ClueRow> fetch(String url, AtomicReference<HttpURLConnection> open) throws Exception {
        ReferenceLookup.answerOf(url);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        if (open != null) open.set(connection);
        connection.setRequestMethod("GET"); connection.setConnectTimeout(10000); connection.setReadTimeout(15000); connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json"); connection.setRequestProperty("User-Agent", USER_AGENT);
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new Unavailable(retryAfterMs(status, connection.getHeaderField("Retry-After")));
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count, total = 0;
                while ((count = input.read(buffer)) != -1) { total += count; if (total > MAX_BYTES) throw new IllegalArgumentException("Reference response is too large"); output.write(buffer, 0, count); }
                return parse(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally { if (open != null) open.set(null); connection.disconnect(); }
    }

    /** Runs requests on at most two background threads and reports each result on the main thread. */
    private static final class Http implements ReferenceLookup.Transport {
        private final Handler main;
        private final ThreadPoolExecutor pool;
        Http(Handler main) {
            this.main = main;
            pool = new ThreadPoolExecutor(ReferenceLookup.MAX_IN_FLIGHT, ReferenceLookup.MAX_IN_FLIGHT, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(), task -> {
                Thread thread = new Thread(task, "clue-history"); thread.setDaemon(true); return thread;
            });
            pool.allowCoreThreadTimeOut(true);
        }
        @Override public ReferenceLookup.Cancelable fetch(final String url, final ReferenceLookup.Receiver receiver) {
            final AtomicBoolean canceled = new AtomicBoolean();
            final AtomicReference<HttpURLConnection> open = new AtomicReference<>();
            pool.execute(() -> {
                if (canceled.get()) return;
                try {
                    final List<ClueRow> rows = ReferenceTools.fetch(url, open);
                    main.post(() -> { if (!canceled.get()) receiver.rows(rows); });
                } catch (Exception error) {
                    final long wait = error instanceof Unavailable ? ((Unavailable) error).retryAfterMs : 0;
                    main.post(() -> { if (!canceled.get()) receiver.failed(wait); });
                }
            });
            return () -> {
                canceled.set(true);
                final HttpURLConnection connection = open.getAndSet(null);
                if (connection == null) return;
                // Closing a socket is not main-thread work.
                Thread closer = new Thread(() -> connection.disconnect(), "clue-history-cancel"); closer.setDaemon(true); closer.start();
            };
        }
    }

    /** Text comparison is deliberately local and is not an originality classifier. */
    public static String normalizedWording(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[‘’']", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
    public static boolean sameWording(String draft, String reference) { String a = normalizedWording(draft); return !a.isEmpty() && a.equals(normalizedWording(reference)); }
    public static double similarity(String draft, String reference) {
        Set<String> a = tokens(draft), b = tokens(reference); if (a.size() < 3 || b.size() < 3) return 0;
        Set<String> union = new HashSet<>(a); union.addAll(b); a.retainAll(b); return (double)a.size() / union.size();
    }
    private static Set<String> tokens(String value) { return wordSet(normalizedWording(value)); }
    static Set<String> wordSet(String normalized) { return new HashSet<>(Arrays.asList(normalized.split(" +"))); }

    /**
     * The same two rules as {@link #sameWording} and {@link #similarity}, for comparing one draft
     * with many references whose wording is already normalized: 2 for the same wording, 1 for
     * similar wording (at least 0.6 of the words shared), 0 otherwise.
     */
    static int wordingKind(String draftNormal, Set<String> draftWords, String referenceNormal) {
        if (draftNormal.isEmpty()) return 0;
        if (draftNormal.equals(referenceNormal)) return 2;
        if (draftWords.size() < 3) return 0;
        Set<String> words = wordSet(referenceNormal); if (words.size() < 3) return 0;
        int shared = 0; for (String word : draftWords) if (words.contains(word)) shared++;
        return (double) shared / (draftWords.size() + words.size() - shared) >= .6 ? 1 : 0;
    }
}
