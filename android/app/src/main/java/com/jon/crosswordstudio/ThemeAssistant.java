package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Theme creativity through Jon's managed gateway; exact placement remains the fill solver's job. */
public final class ThemeAssistant {
    public static final String DEFAULT_ENDPOINT = "https://jon-apps-ai.vercel.app/api/assist";
    public static final String TASK = "crossword-themes";
    private static final String SETTINGS = "crossword_ai_gateway", KEY_ALIAS = "crossword-studio-gateway-v1";
    private static final int INK = 0xff132d32, TEAL = 0xff16736b, MUTED = 0xff546569;
    private ThemeAssistant() { }

    public interface Host {
        Puzzle getPuzzle();
        /** Save an undo snapshot, set the theme words, and open the ordinary theme placement workflow. */
        void onThemeChosen(ThemeIdea idea);
    }
    public static final class ThemeIdea {
        public final String title, mechanism;
        public final List<Puzzle.ThemeWord> words;
        public final List<String> explanations, concerns;
        ThemeIdea(String title, String mechanism, List<Puzzle.ThemeWord> words, List<String> explanations, List<String> concerns) {
            this.title = title; this.mechanism = mechanism; this.words = words; this.explanations = explanations; this.concerns = concerns;
        }
    }
    public static final class ThemeResult {
        public final String summary;
        public final List<ThemeIdea> ideas;
        ThemeResult(String summary, List<ThemeIdea> ideas) { this.summary = summary; this.ideas = ideas; }
    }

    public static void show(Context context, Host host) {
        show(context, host, host.getPuzzle().size);
    }
    /** A new-layout search may target a different size from the active puzzle. */
    public static void show(Context context, Host host, int gridSize) {
        if (gridSize != 15 && gridSize != 21) throw new IllegalArgumentException("Choose a 15 × 15 or 21 × 21 grid.");
        Puzzle openedPuzzle = host.getPuzzle(); String puzzleId = openedPuzzle.id;
        LinearLayout content = column(context); content.setPadding(dp(context, 16), dp(context, 5), dp(context, 16), dp(context, 8));
        TextView connection = text(context, connectionLabel(context), 13, TEAL); content.addView(connection);
        Button settings = button(context, "Gateway connection", () -> settings(context, () -> connection.setText(connectionLabel(context)))); content.addView(settings);
        Spinner mode = new Spinner(context); mode.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, new String[] { "Brainstorm a theme", "Critique and improve my theme" })); content.addView(mode);
        EditText request = new EditText(context); request.setTextSize(16); request.setMinLines(2); request.setMaxLines(5); request.setHint("Theme idea, wordplay, or words you want to use…");
        request.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE); request.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2500) });
        if (!openedPuzzle.themeDescription.isEmpty()) request.setText(openedPuzzle.themeDescription); content.addView(request);
        TextView note = text(context, "Ask AI sends your brief and theme words through your managed AI gateway.", 12, MUTED); content.addView(note);
        TextView status = text(context, "", 13, TEAL); status.setPadding(0, dp(context, 7), 0, dp(context, 7)); content.addView(status);
        Button generate = button(context, "Ask AI", () -> { }); content.addView(generate);
        LinearLayout results = column(context); content.addView(results);
        ScrollView scroll = new ScrollView(context); scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Theme assistant · " + gridSize + " × " + gridSize)
            .setView(scroll).setNegativeButton("Close", null).setNeutralButton("Copy brief", null).create();
        AtomicBoolean alive = new AtomicBoolean(true); dialog.setOnDismissListener(d -> alive.set(false)); dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            String brief = makeBrief(host.getPuzzle(), request.getText().toString(), mode.getSelectedItemPosition() == 1, gridSize);
            ClipboardManager clipboard = (ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) { clipboard.setPrimaryClip(ClipData.newPlainText("Crossword theme brief", brief)); if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show(); }
        });
        generate.setOnClickListener(v -> {
            String instruction = request.getText().toString().trim();
            if (instruction.isEmpty()) { request.setError("Describe a theme or what you want to explore."); return; }
            if (!host.getPuzzle().id.equals(puzzleId)) { status.setText("The active puzzle changed. Reopen the theme assistant for that puzzle."); return; }
            String token;
            try { token = readToken(context); } catch (Exception error) { status.setText("The saved connection could not be unlocked. Re-enter your existing gateway access token in Gateway connection."); return; }
            if (token.isEmpty()) { status.setText("Connect your managed gateway first."); settings(context, () -> connection.setText(connectionLabel(context))); return; }
            String endpoint = preferences(context).getString("endpoint", DEFAULT_ENDPOINT);
            JSONObject payload;
            try { payload = requestBody(host.getPuzzle(), instruction, mode.getSelectedItemPosition() == 1, gridSize); }
            catch (Exception error) { status.setText("Check the theme words and try again."); return; }
            generate.setEnabled(false); settings.setEnabled(false); status.setText("Asking AI…"); results.removeAllViews();
            Handler ui = new Handler(Looper.getMainLooper());
            Thread worker = new Thread(() -> {
                try {
                    JSONObject response = callGateway(endpoint, token, payload); ThemeResult parsed = parseResult(response.getJSONObject("result"), gridSize);
                    String provider = safeMetadata(response.optString("provider", "Managed AI")), model = safeMetadata(response.optString("model", ""));
                    ui.post(() -> {
                        if (!alive.get()) return;
                        preferences(context).edit().putBoolean("last_request_ok", true).apply(); connection.setText("Connected on the last request  •  " + provider + (model.isEmpty() ? "" : " / " + model));
                        generate.setEnabled(true); settings.setEnabled(true); status.setText(parsed.summary);
                        renderIdeas(context, parsed, results, idea -> {
                            if (!host.getPuzzle().id.equals(puzzleId)) { Toast.makeText(context, "The active puzzle changed. Reopen the assistant.", Toast.LENGTH_LONG).show(); return; }
                            Runnable apply = () -> { host.onThemeChosen(idea); dialog.dismiss(); };
                            if (!host.getPuzzle().themeWords.isEmpty()) new AlertDialog.Builder(context).setTitle("Use this theme set?").setMessage("This replaces the theme-word list.").setPositiveButton("Use theme set", (d, w) -> apply.run()).setNegativeButton("Keep current", null).show();
                            else apply.run();
                        });
                    });
                } catch (Exception error) {
                    String message = error instanceof GatewayFailure ? error.getMessage() : "The gateway could not complete this request. Check the connection and try again. Your puzzle has not changed.";
                    ui.post(() -> { if (!alive.get()) return; preferences(context).edit().putBoolean("last_request_ok", false).apply(); generate.setEnabled(true); settings.setEnabled(true); connection.setText(connectionLabel(context)); status.setText(message); });
                }
            }, "theme-assistant"); worker.setDaemon(true); worker.start();
        });
    }

    public static JSONObject requestBody(Puzzle puzzle, String instruction, boolean critique) throws Exception {
        return requestBody(puzzle, instruction, critique, puzzle.size);
    }
    public static JSONObject requestBody(Puzzle puzzle, String instruction, boolean critique, int gridSize) throws Exception {
        if (gridSize != 15 && gridSize != 21) throw new IllegalArgumentException("Invalid grid size");
        if (instruction == null || instruction.trim().isEmpty() || instruction.length() > 2500) throw new IllegalArgumentException("Invalid brief");
        JSONObject source = new JSONObject().put("gridSize", gridSize).put("mode", critique ? "critique" : "brainstorm")
            .put("themeDescription", puzzle.themeDescription.length() > 2000 ? puzzle.themeDescription.substring(0, 2000) : puzzle.themeDescription)
            .put("revealerPosition", normalizePosition(puzzle.revealerPosition)).put("preferFamiliar", true);
        JSONArray entries = new JSONArray();
        if (puzzle.themeWords.size() > 12) throw new IllegalArgumentException("Too many theme entries");
        for (Puzzle.ThemeWord word : puzzle.themeWords) entries.put(new JSONObject().put("answer", Puzzle.normalizeWord(word.answer)).put("revealer", word.revealer));
        source.put("entries", entries);
        return new JSONObject().put("task", TASK).put("instruction", instruction.trim()).put("context", source.toString()).put("consent", true);
    }

    /**
     * The 2.0 interface's request (CrossWeb assistantRequest), accepted only in the exact shape
     * requestBody builds: this task, a brief, the theme context with nothing more, and consent.
     * Returns the target grid size.
     */
    static int checkRequest(JSONObject request) throws Exception {
        exactKeys(request, "task", "instruction", "context", "consent");
        if (!TASK.equals(request.opt("task")) || !Boolean.TRUE.equals(request.opt("consent"))) throw new IllegalArgumentException("Invalid theme request.");
        requiredString(request, "instruction", 2500);
        Object raw = request.get("context");
        if (!(raw instanceof String) || ((String) raw).length() > 16000) throw new IllegalArgumentException("Invalid theme request.");
        JSONObject context = new JSONObject((String) raw);
        exactKeys(context, "gridSize", "mode", "themeDescription", "revealerPosition", "preferFamiliar", "entries");
        Object size = context.get("gridSize");
        int gridSize = size instanceof Integer ? (Integer) size : 0;
        if (gridSize != 15 && gridSize != 21) throw new IllegalArgumentException("Choose a 15 × 15 or 21 × 21 grid.");
        Object mode = context.get("mode"), description = context.get("themeDescription"), position = context.get("revealerPosition");
        if (!"brainstorm".equals(mode) && !"critique".equals(mode)) throw new IllegalArgumentException("Invalid theme request.");
        if (!(description instanceof String) || ((String) description).length() > 2000) throw new IllegalArgumentException("Invalid theme request.");
        if (!"middle".equals(position) && !"bottom-right".equals(position) && !"either".equals(position)) throw new IllegalArgumentException("Invalid theme request.");
        if (!Boolean.TRUE.equals(context.get("preferFamiliar"))) throw new IllegalArgumentException("Invalid theme request.");
        JSONArray entries = context.getJSONArray("entries");
        if (entries.length() > 12) throw new IllegalArgumentException("Too many theme entries");
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i); exactKeys(entry, "answer", "revealer");
            Object answer = entry.get("answer");
            if (!(answer instanceof String) || !((String) answer).matches("[A-Z]{0,40}") || !(entry.get("revealer") instanceof Boolean)) throw new IllegalArgumentException("Check the theme words and try again.");
        }
        return gridSize;
    }

    /**
     * Ask AI for the 2.0 interface, as the 1.x dialog does it: the saved connection, the same request
     * and the same checks on the reply. Answers {result, provider, model}. Blocks; never on the main thread.
     */
    static JSONObject ask(Context context, JSONObject request) throws Exception {
        int gridSize = checkRequest(request);
        String token;
        try { token = readToken(context); }
        catch (Exception error) { throw new GatewayFailure("The saved connection could not be unlocked. Re-enter your existing gateway access token in Gateway connection."); }
        if (token.isEmpty()) throw new GatewayFailure("Connect your managed gateway first: choose Gateway connection.");
        String endpoint = preferences(context).getString("endpoint", DEFAULT_ENDPOINT);
        try {
            JSONObject response = callGateway(endpoint, token, request);
            JSONObject result = response.getJSONObject("result");
            parseResult(result, gridSize);
            preferences(context).edit().putBoolean("last_request_ok", true).apply();
            return new JSONObject().put("result", result).put("provider", safeMetadata(response.optString("provider", "Managed AI"))).put("model", safeMetadata(response.optString("model", "")));
        } catch (Exception error) {
            preferences(context).edit().putBoolean("last_request_ok", false).apply();
            if (error instanceof GatewayFailure) throw error;
            throw new GatewayFailure("The gateway could not complete this request. Check the connection and try again. Your puzzle has not changed.");
        }
    }

    /** Strict client validation complements the gateway; model output never writes the grid. */
    public static ThemeResult parseResult(JSONObject result, int gridSize) throws Exception {
        if (gridSize != 15 && gridSize != 21) throw new IllegalArgumentException("Invalid grid size");
        exactKeys(result, "summary", "ideas"); String summary = requiredString(result, "summary", 1500);
        JSONArray ideas = result.getJSONArray("ideas"); if (ideas.length() < 1 || ideas.length() > 4) throw new IllegalArgumentException("Invalid idea count");
        List<ThemeIdea> parsed = new ArrayList<>();
        for (int i = 0; i < ideas.length(); i++) {
            JSONObject idea = ideas.getJSONObject(i); exactKeys(idea, "title", "mechanism", "entries", "concerns");
            String title = requiredString(idea, "title", 120), mechanism = requiredString(idea, "mechanism", 1200);
            JSONArray entries = idea.getJSONArray("entries"); if (entries.length() < 2 || entries.length() > 10) throw new IllegalArgumentException("Invalid theme entries");
            List<Puzzle.ThemeWord> words = new ArrayList<>(); List<String> explanations = new ArrayList<>(); Set<String> used = new HashSet<>(); int revealers = 0;
            for (int j = 0; j < entries.length(); j++) {
                JSONObject entry = entries.getJSONObject(j); exactKeys(entry, "answer", "explanation", "revealer");
                String answer = requiredString(entry, "answer", gridSize); if (!answer.matches("[A-Z]{3," + gridSize + "}") || !used.add(answer) || !(entry.opt("revealer") instanceof Boolean)) throw new IllegalArgumentException("Invalid theme answer");
                boolean revealer = entry.getBoolean("revealer"); if (revealer) revealers++;
                words.add(new Puzzle.ThemeWord(answer, revealer)); explanations.add(requiredString(entry, "explanation", 500));
            }
            if (revealers != 1) throw new IllegalArgumentException("Each theme needs one revealer");
            JSONArray rawConcerns = idea.getJSONArray("concerns"); if (rawConcerns.length() > 8) throw new IllegalArgumentException("Too many concerns");
            List<String> concerns = new ArrayList<>();
            for (int j = 0; j < rawConcerns.length(); j++) { Object value = rawConcerns.get(j); if (!(value instanceof String) || ((String)value).isEmpty() || ((String)value).length() > 500) throw new IllegalArgumentException("Invalid concern"); concerns.add((String)value); }
            parsed.add(new ThemeIdea(title, mechanism, words, explanations, concerns));
        }
        return new ThemeResult(summary, parsed);
    }

    private interface Selection { void choose(ThemeIdea idea); }
    private static void renderIdeas(Context context, ThemeResult result, LinearLayout layout, Selection select) {
        layout.removeAllViews();
        for (ThemeIdea idea : result.ideas) {
            TextView title = text(context, idea.title, 19, INK); title.setTypeface(null, Typeface.BOLD); title.setPadding(0, dp(context, 12), 0, dp(context, 5)); layout.addView(title);
            layout.addView(text(context, idea.mechanism, 14, INK));
            for (int i = 0; i < idea.words.size(); i++) {
                Puzzle.ThemeWord word = idea.words.get(i); TextView answer = text(context, word.answer + " (" + word.answer.length() + ")" + (word.revealer ? "  •  REVEALER" : ""), 15, TEAL);
                answer.setPadding(0, dp(context, 8), 0, dp(context, 2)); answer.setTypeface(null, Typeface.BOLD); layout.addView(answer); layout.addView(text(context, idea.explanations.get(i), 13, MUTED));
            }
            for (String concern : idea.concerns) { TextView concernView = text(context, "Review: " + concern, 13, 0xff855b14); concernView.setPadding(0, dp(context, 6), 0, 0); layout.addView(concernView); }
            TextView validation = text(context, "Not checked: placement, fill, facts, originality.", 12, MUTED); validation.setPadding(0, dp(context, 8), 0, 0); layout.addView(validation);
            layout.addView(button(context, "Use this theme set", () -> select.choose(idea)));
        }
    }

    private static JSONObject callGateway(String endpoint, String token, JSONObject payload) throws Exception {
        endpoint = validateEndpoint(endpoint); HttpURLConnection connection = (HttpURLConnection)new URL(endpoint).openConnection();
        connection.setRequestMethod("POST"); connection.setConnectTimeout(12000); connection.setReadTimeout(90000); connection.setInstanceFollowRedirects(false); connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8"); connection.setRequestProperty("Accept", "application/json"); connection.setRequestProperty("Authorization", "Bearer " + token);
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8); connection.setFixedLengthStreamingMode(body.length);
        try {
            try (OutputStream output = connection.getOutputStream()) { output.write(body); }
            int code = connection.getResponseCode();
            if (code != 200) {
                String message = code == 401 ? "The gateway did not accept the access token. Enter your existing managed gateway credential in Gateway connection."
                    : code == 400 ? "The gateway rejected the theme request. Check that the crossword-themes integration is deployed and the theme words fit this grid."
                    : code == 403 ? "This gateway did not allow the request. Check that the connection uses the private /api/assist endpoint."
                    : code == 429 ? "The managed AI request limit has been reached. Try again later."
                    : code == 503 ? "AI is paused, unconfigured, or temporarily unavailable in the managed gateway. Check its routing settings."
                    : code == 422 ? "The AI provider declined this request. Revise the theme brief before trying again."
                    : "The managed AI providers could not return a valid theme. Try again later or revise the brief.";
                throw new GatewayFailure(message);
            }
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count, total = 0;
                while ((count = input.read(buffer)) != -1) { total += count; if (total > 100000) throw new GatewayFailure("The gateway returned an oversized response. Nothing was applied."); output.write(buffer, 0, count); }
                return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally { connection.disconnect(); }
    }

    public static String validateEndpoint(String endpoint) throws Exception {
        if (endpoint == null || endpoint.length() > 2048) throw new IllegalArgumentException("Invalid gateway URL");
        URI uri = new URI(endpoint.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null || !"/api/assist".equals(uri.getPath())) throw new IllegalArgumentException("Use an HTTPS gateway URL ending in /api/assist.");
        return uri.toASCIIString();
    }

    public static void settings(Context context, Runnable changed) { settings(context, changed, null); }
    /** As settings, and closed (when given) runs once the dialog closes: saved, forgotten or cancelled. */
    static void settings(Context context, Runnable changed, Runnable closed) {
        SharedPreferences prefs = preferences(context); LinearLayout content = column(context); content.setPadding(dp(context, 18), dp(context, 7), dp(context, 18), dp(context, 6));
        EditText endpoint = new EditText(context); endpoint.setText(prefs.getString("endpoint", DEFAULT_ENDPOINT)); endpoint.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI); endpoint.setSingleLine(true); endpoint.setTextSize(14); endpoint.setHint("Managed gateway URL"); content.addView(endpoint);
        EditText token = new EditText(context); token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); token.setSingleLine(true); token.setHint(hasToken(context) ? "Existing access token saved; leave blank to keep" : "Existing gateway access token"); token.setTextSize(14); token.setFilters(new InputFilter[] { new InputFilter.LengthFilter(250) }); content.addView(token);
        TextView details = text(context, "A gateway access token, not a provider key. It is stored encrypted on this device and is never exported.", 12, MUTED); content.addView(details);
        TextView error = text(context, "", 13, 0xff855b14); content.addView(error);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Managed AI connection").setView(content).setPositiveButton("Save connection", null).setNegativeButton("Cancel", null).setNeutralButton("Forget", null).create(); dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String url = validateEndpoint(endpoint.getText().toString()), value = token.getText().toString().trim();
                boolean changedEndpoint = !url.equals(prefs.getString("endpoint", DEFAULT_ENDPOINT));
                if (value.isEmpty() && (changedEndpoint || !hasToken(context))) { error.setText("Enter the existing access token for this gateway."); return; }
                if (!value.isEmpty()) { if (!value.matches("[!-~]{24,250}")) { error.setText("The gateway access token must be 24 to 250 characters without spaces."); return; } saveToken(context, value); }
                prefs.edit().putString("endpoint", url).putBoolean("last_request_ok", false).apply(); changed.run(); dialog.dismiss();
            } catch (Exception failure) { error.setText("The connection could not be saved. Use an HTTPS URL ending in /api/assist and check that device security is available."); }
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> { prefs.edit().clear().apply(); try { KeyStore keys = KeyStore.getInstance("AndroidKeyStore"); keys.load(null); keys.deleteEntry(KEY_ALIAS); } catch (Exception ignored) { } changed.run(); dialog.dismiss(); });
        if (closed != null) dialog.setOnDismissListener(d -> closed.run());
    }

    private static boolean hasToken(Context context) { return preferences(context).contains("encrypted_token") && preferences(context).contains("token_iv"); }
    static String connectionLabel(Context context) { if (!hasToken(context)) return "Not connected"; return preferences(context).getBoolean("last_request_ok", false) ? "Connected on the last request" : "Configured, not verified yet"; }
    private static SharedPreferences preferences(Context context) { return context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE); }
    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null); if (store.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry)store.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); return generator.generateKey();
    }
    private static void saveToken(Context context, String token) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        boolean saved = preferences(context).edit().putString("encrypted_token", Base64.encodeToString(encrypted, Base64.NO_WRAP)).putString("token_iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).commit();
        if (!saved) throw new IllegalStateException("Connection storage unavailable");
    }
    private static String readToken(Context context) throws Exception {
        if (!hasToken(context)) return ""; SharedPreferences prefs = preferences(context); Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(prefs.getString("token_iv", ""), Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(prefs.getString("encrypted_token", ""), Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
    private static String makeBrief(Puzzle p, String request, boolean critique, int gridSize) {
        StringBuilder brief = new StringBuilder((critique ? "Critique and improve" : "Brainstorm") + " an American newspaper crossword theme for a " + gridSize + " × " + gridSize + " grid.\n\n" + request.trim() + "\n\nPrefer familiar, idiomatic words and phrases. Include one revealer, intended for the middle or lower-right. Explain the mechanism, lengths and any weak entries. Do not claim a theme is original or a grid can be filled; the construction solver will check placement and fill.\n");
        for (Puzzle.ThemeWord word : p.themeWords) brief.append("\n").append(word.answer).append(" (").append(word.answer.length()).append(")").append(word.revealer ? " [revealer]" : "");
        return brief.toString();
    }
    private static String normalizePosition(String value) { if ("middle".equals(value) || "center".equals(value)) return "middle"; if ("bottom-right".equals(value) || "bottom".equals(value) || "bottomRight".equals(value)) return "bottom-right"; return "either"; }
    private static String safeMetadata(String value) { return value.replaceAll("[^A-Za-z0-9 .:/_-]", "").substring(0, Math.min(value.replaceAll("[^A-Za-z0-9 .:/_-]", "").length(), 100)); }
    private static void exactKeys(JSONObject object, String... names) {
        Set<String> expected = new HashSet<>(Arrays.asList(names)); if (object.length() != expected.size()) throw new IllegalArgumentException("Unexpected response fields");
        Iterator<String> keys = object.keys(); while (keys.hasNext()) if (!expected.contains(keys.next())) throw new IllegalArgumentException("Unexpected response fields");
    }
    private static String requiredString(JSONObject object, String field, int maximum) throws Exception { Object value = object.get(field); if (!(value instanceof String) || ((String)value).trim().isEmpty() || ((String)value).length() > maximum) throw new IllegalArgumentException("Invalid " + field); return (String)value; }
    private static final class GatewayFailure extends Exception { private static final long serialVersionUID = 1L; GatewayFailure(String message) { super(message); } }
    private static LinearLayout column(Context context) { LinearLayout layout = new LinearLayout(context); layout.setOrientation(LinearLayout.VERTICAL); return layout; }
    private static TextView text(Context context, String value, int size, int color) { TextView view = new TextView(context); view.setText(value); view.setTextSize(size); view.setTextColor(color); return view; }
    private static Button button(Context context, String value, Runnable action) { Button view = new Button(context); view.setText(value); view.setAllCaps(false); view.setTextColor(TEAL); view.setTextSize(14); view.setOnClickListener(v -> action.run()); return view; }
    private static int dp(Context context, int value) { return (int)(value * context.getResources().getDisplayMetrics().density + .5f); }
}
