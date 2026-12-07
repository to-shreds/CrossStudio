package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Optional, per-answer historical references. No archive or provider credential is bundled. */
public final class ReferenceTools {
    private static final int INK = 0xff132d32, TEAL = 0xff16736b, MUTED = 0xff546569;
    private static final Map<String,List<ClueRow>> CACHE = new LinkedHashMap<String,List<ClueRow>>(32, .75f, true) {
        private static final long serialVersionUID = 1L;
        @Override protected boolean removeEldestEntry(Map.Entry<String,List<ClueRow>> entry) { return size() > 32; }
    };
    private ReferenceTools() { }

    public static final class ClueRow {
        public final String text;
        public final boolean nyt;
        public final int year, uses;
        public ClueRow(String text, boolean nyt, int year, int uses) { this.text = text; this.nyt = nyt; this.year = year; this.uses = uses; }
    }

    public static void show(Context context, String answer, String currentClue) {
        String word = answer == null ? "" : answer;
        if (!word.matches("[A-Z]{2,100}")) { new AlertDialog.Builder(context).setTitle("Finish the answer first").setMessage("Clue history looks up a complete answer, including all letters in rebus squares.").setPositiveButton("OK", null).show(); return; }
        LinearLayout content = column(context); content.setPadding(dp(context, 16), dp(context, 6), dp(context, 16), dp(context, 8));
        TextView source = text(context, "Historical clues from Crosshare / the Ginsberg database. The archive can be incomplete or dated; a missing match does not prove a clue is unique.", 12, MUTED); content.addView(source);
        CheckBox nyt = new CheckBox(context); nyt.setText("NYT clues only"); nyt.setTextColor(INK); nyt.setChecked(true); content.addView(nyt);
        TextView status = text(context, "Looking up “" + word + "”…", 14, TEAL); status.setPadding(0, dp(context, 7), 0, dp(context, 7)); content.addView(status);
        ScrollView scroll = new ScrollView(context); LinearLayout rows = column(context); scroll.addView(rows);
        int screenHeight = (int)(context.getResources().getDisplayMetrics().heightPixels / context.getResources().getDisplayMetrics().density);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, dp(context, Math.min(310, Math.max(110, screenHeight - 310)))));
        TextView privacy = text(context, "Only this answer is sent to Crosshare. Your draft clue stays on this device for the wording comparison.", 11, MUTED); privacy.setPadding(0, dp(context, 7), 0, 0); content.addView(privacy);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Clue history: " + word).setView(content)
            .setPositiveButton("Close", null).setNeutralButton("XWord Info", (d, w) -> open(context, "https://www.xwordinfo.com/Finder?w=" + Uri.encode(word))).create();
        AtomicBoolean open = new AtomicBoolean(true); dialog.setOnDismissListener(d -> open.set(false)); dialog.show();
        AtomicReference<List<ClueRow>> loaded = new AtomicReference<>();
        nyt.setOnCheckedChangeListener((button, checked) -> { if (loaded.get() != null) render(context, loaded.get(), currentClue, checked, rows, status); });
        Handler ui = new Handler(Looper.getMainLooper());
        Thread worker = new Thread(() -> {
            try {
                List<ClueRow> result; synchronized (CACHE) { result = CACHE.get(word); }
                if (result == null) { result = fetch(word); synchronized (CACHE) { CACHE.put(word, result); } }
                final List<ClueRow> data = result;
                ui.post(() -> { if (!open.get()) return; loaded.set(data); render(context, data, currentClue, nyt.isChecked(), rows, status); });
            } catch (Exception error) {
                ui.post(() -> { if (!open.get()) return; status.setText("Clue history is unavailable right now."); rows.removeAllViews(); rows.addView(text(context, "You can still write and save clues offline. Try again later or open XWord Info for a separate answer-history search.", 14, INK)); });
            }
        }, "clue-history"); worker.setDaemon(true); worker.start();
    }

    public static List<ClueRow> parse(String json) throws Exception {
        JSONArray data = new JSONArray(json); if (data.length() > 5000) throw new IllegalArgumentException("Too many reference rows");
        List<ClueRow> result = new ArrayList<>(); Set<String> seen = new HashSet<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i); if (row == null || !(row.opt("c") instanceof String) || !(row.opt("n") instanceof Boolean)) continue;
            String clue = row.getString("c").trim(); int year = row.optInt("y", 0), uses = row.optInt("f", 0);
            if (clue.isEmpty() || clue.length() > 2000 || year < 1900 || year > 2200 || uses < 0) continue;
            String key = clue + "\n" + row.getBoolean("n"); if (seen.add(key)) result.add(new ClueRow(clue, row.getBoolean("n"), year, uses));
        }
        return Collections.unmodifiableList(result);
    }

    static List<ClueRow> fetch(String word) throws Exception {
        if (!word.matches("[A-Z]{2,100}")) throw new IllegalArgumentException("Invalid answer");
        HttpURLConnection connection = (HttpURLConnection)new URL("https://crosshare.org/api/clues/" + word).openConnection();
        connection.setRequestMethod("GET"); connection.setConnectTimeout(10000); connection.setReadTimeout(15000); connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json"); connection.setRequestProperty("User-Agent", "CrosswordStudio/0.2 (single-answer clue reference)");
        try {
            if (connection.getResponseCode() != 200) throw new IllegalStateException("Reference service unavailable");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count, total = 0;
                while ((count = input.read(buffer)) != -1) { total += count; if (total > 2_000_000) throw new IllegalArgumentException("Reference response is too large"); output.write(buffer, 0, count); }
                return parse(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally { connection.disconnect(); }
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
    private static Set<String> tokens(String value) { return new HashSet<>(Arrays.asList(normalizedWording(value).split(" +"))); }

    private static void render(Context context, List<ClueRow> all, String draft, boolean nytOnly, LinearLayout rows, TextView status) {
        rows.removeAllViews(); List<ClueRow> filtered = new ArrayList<>(); int matches = 0, similar = 0, newest = 0;
        for (ClueRow row : all) if (!nytOnly || row.nyt) { filtered.add(row); if (sameWording(draft, row.text)) matches++; else if (similarity(draft, row.text) >= .6) similar++; newest = Math.max(newest, row.year); }
        String comparison = normalizedWording(draft).isEmpty() ? "Write a clue to compare its wording." : matches > 0 ? matches + " matching wording result" + (matches == 1 ? "" : "s") + " (case and punctuation ignored)." : similar > 0 ? similar + " similar wording result" + (similar == 1 ? "" : "s") + "; review for yourself." : "No matching wording in these returned references.";
        status.setText(filtered.size() + (nytOnly ? " NYT" : " historical") + " clues" + (newest == 0 ? "" : "  •  Latest returned year: " + newest) + "\n" + comparison);
        Collections.sort(filtered, Comparator.comparingDouble((ClueRow row) -> sameWording(draft, row.text) ? 2 : similarity(draft, row.text)).reversed().thenComparing(Comparator.comparingInt((ClueRow row) -> row.uses).reversed()));
        if (filtered.isEmpty()) rows.addView(text(context, nytOnly && !all.isEmpty() ? "No returned clues are marked NYT. Turn off the filter to see other sources." : "No clues were returned for this answer.", 14, INK));
        appendRows(context, filtered, draft, rows, 0);
    }
    private static void appendRows(Context context, List<ClueRow> items, String draft, LinearLayout rows, int start) {
        int end = Math.min(start + 80, items.size());
        for (int i = start; i < end; i++) {
            ClueRow item = items.get(i); String flag = sameWording(draft, item.text) ? "MATCHING WORDING  •  " : similarity(draft, item.text) >= .6 ? "SIMILAR WORDING  •  " : "";
            TextView value = text(context, item.text, 16, INK); value.setPadding(0, dp(context, 10), 0, dp(context, 3)); value.setTextIsSelectable(true); if (!flag.isEmpty()) value.setTypeface(null, Typeface.BOLD); rows.addView(value);
            rows.addView(text(context, flag + (item.nyt ? "NYT included" : "Other source") + "  •  Last seen " + item.year + "  •  " + item.uses + " uses", 11, MUTED));
        }
        if (end < items.size()) { Button more = new Button(context); more.setText("Show more references"); more.setAllCaps(false); rows.addView(more); more.setOnClickListener(v -> { rows.removeView(more); appendRows(context, items, draft, rows, end); }); }
    }
    private static void open(Context context, String url) { try { context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (ActivityNotFoundException error) { Toast.makeText(context, "No browser is available to open this reference.", Toast.LENGTH_LONG).show(); } }
    private static LinearLayout column(Context c) { LinearLayout layout = new LinearLayout(c); layout.setOrientation(LinearLayout.VERTICAL); return layout; }
    private static TextView text(Context c, String value, int size, int color) { TextView t = new TextView(c); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private static int dp(Context c, int value) { return (int)(value * c.getResources().getDisplayMetrics().density + .5f); }
}
