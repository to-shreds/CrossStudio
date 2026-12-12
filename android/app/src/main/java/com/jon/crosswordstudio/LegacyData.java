package com.jon.crosswordstudio;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The 1.x app's data as the 2.0 interface reads it once, to bring it in (CrossWeb
 * src/platform/android/legacyImport.ts). Only reads: no file is written, renamed or deleted, so
 * the Classic interface keeps working with exactly what it had.
 *
 * - Projects are files/puzzles/&lt;id&gt;.json, written by {@link ProjectStore} through
 *   AtomicFile; where an interrupted write left &lt;id&gt;.json.bak, that copy is the good one, as
 *   AtomicFile itself would read it (without AtomicFile's repair, which renames files).
 * - History is files/history/&lt;id&gt;/&lt;time&gt;-&lt;uuid&gt;.snap|pin ({@link PuzzleHistory}):
 *   a length-prefixed JSON header, then the project. The body is checked against the header's hash.
 * - Word ratings, the history settings and the fill settings ({@link FillSettings}) are in the
 *   "studio" preferences. Default exclusions that 1.x copied into its list are left out: 2.0
 *   applies them anyway. A fill setting 1.x never stored is left out, so 2.0 uses the same default.
 * - The look ({@link Appearance}, {@link ClueAppearance}) and the button layout are in the same
 *   preferences; each is passed under its 1.x name and type, only when 1.x stored it, for 2.0 to
 *   check and map.
 * - Vocabulary tracking's index is in the "vocabulary" preferences ({@link VocabularyTracker}); its
 *   settings are fill settings.
 * - The layout gallery's saved filter, favorites and recent layouts are "galleryFilter" in the
 *   "studio" preferences ({@link LayoutFilter}), passed as {@link LayoutFilter#fromJson} reads them.
 *
 * Plain Java, so it is tested on the host.
 */
final class LegacyData {
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9-]{1,80}");
    private static final Pattern CHECKPOINT = Pattern.compile("[0-9]{19}-[0-9a-f-]{36}\\.(snap|pin)");
    /** The keys {@link FillSettings#from} reads for the settings of all puzzles. */
    static final String[] FILL_KEYS = { "advancedFill", "pangramPolicy", "duplicationPolicy", "searchIntensity", "rareLetters",
        "rareTarget", "doublePangram", "quickSeconds", "balancedSeconds", "bestSeconds", "keyboardAtStart",
        "vocabularyTracking", "vocabularyThreshold" };
    /** The keys of the look and of the button layout, with the type 1.x stores: {@link Appearance#ITEMS}, the All clues list, the layout. */
    static final Map<String, Class<?>> APPEARANCE_KEYS = appearanceKeys();
    private final File puzzles, history;
    private final Map<String, ?> studio, vocabulary;
    private final Set<String> defaultBans;

    LegacyData(File filesDir, Map<String, ?> studio, Collection<String> defaultBans) { this(filesDir, studio, defaultBans, Collections.emptyMap()); }
    LegacyData(File filesDir, Map<String, ?> studio, Collection<String> defaultBans, Map<String, ?> vocabulary) {
        puzzles = new File(filesDir, "puzzles");
        history = new File(filesDir, "history");
        this.studio = studio;
        this.defaultBans = new TreeSet<>(defaultBans);
        this.vocabulary = vocabulary == null ? Collections.emptyMap() : vocabulary;
    }

    JSONObject inventory() throws Exception {
        JSONArray projects = new JSONArray(), checkpoints = new JSONArray();
        for (String id : projectIds()) {
            File file = projectFile(id);
            projects.put(new JSONObject().put("id", id).put("modified", file.lastModified()).put("bytes", file.length()));
            File dir = new File(history, id);
            String[] names = dir.list();
            if (names == null) continue;
            List<String> files = new ArrayList<>();
            for (String name : names) if (CHECKPOINT.matcher(name).matches()) files.add(name);
            Collections.sort(files, Collections.reverseOrder());
            for (String name : files) checkpoints.put(new JSONObject().put("puzzleId", id).put("file", name));
        }
        Object current = studio.get("current");
        JSONObject words = new JSONObject()
            .put("preferred", words("preferredWords", false))
            .put("discouraged", words("discouragedWords", false))
            .put("banned", words("banned", true));
        JSONObject settings = new JSONObject()
            .put("minutes", number("historyMinutes", 5))
            .put("limit", number("historyLimit", 100));
        JSONObject fill = new JSONObject();
        for (String key : FILL_KEYS) {
            Object value = studio.get(key);
            if (value instanceof Boolean || value instanceof Integer || value instanceof String) fill.put(key, value);
        }
        JSONObject appearance = new JSONObject();
        for (Map.Entry<String, Class<?>> key : APPEARANCE_KEYS.entrySet()) {
            Object value = studio.get(key.getKey());
            if (key.getValue().isInstance(value) && !(value instanceof String && ((String) value).length() > 20_000)) appearance.put(key.getKey(), value);
        }
        JSONObject out = new JSONObject().put("version", 1).put("projects", projects).put("checkpoints", checkpoints)
            .put("current", current instanceof String && ID.matcher((String) current).matches() ? current : JSONObject.NULL)
            .put("words", words).put("history", settings).put("fill", fill).put("appearance", appearance);
        JSONObject tracked = vocabularyIndex();
        if (tracked != null) out.put("vocabulary", tracked);
        JSONObject gallery = galleryFilter();
        if (gallery != null) out.put("gallery", gallery);
        return out;
    }

    /** The gallery's saved filter as 1.x reads it, or null when 1.x never saved one or it cannot be read. */
    private JSONObject galleryFilter() {
        Object saved = studio.get("galleryFilter");
        if (!(saved instanceof String) || ((String) saved).length() > 200_000) return null;
        try { return LayoutFilter.fromJson(new JSONObject((String) saved), 15).toJson(); }
        catch (Exception unreadable) { return null; }
    }

    /**
     * The vocabulary tracking index ("vocabulary" preferences: index, indexed), read within the limits
     * {@link VocabularyTracker#fromJson} keeps; null when 1.x never stored one or it cannot be read.
     */
    private JSONObject vocabularyIndex() {
        Object index = vocabulary.get("index");
        if (!(index instanceof String) || ((String) index).length() > 4_000_000) return null;
        try {
            return new JSONObject().put("indexed", Boolean.TRUE.equals(vocabulary.get("indexed")))
                .put("index", VocabularyTracker.fromJson(new JSONObject((String) index)).toJson());
        } catch (Exception unreadable) { return null; }
    }

    private static Map<String, Class<?>> appearanceKeys() {
        Map<String, Class<?>> keys = new LinkedHashMap<>();
        for (Appearance.Item item : Appearance.ITEMS) keys.put(item.key, item.color ? String.class : Integer.class);
        keys.put(ClueAppearance.DENSITY, String.class);
        for (String key : new String[] { ClueAppearance.FONT_SP, ClueAppearance.ROW_PAD_DP, ClueAppearance.ROW_HEIGHT_DP }) keys.put(key, Integer.class);
        keys.put(Appearance.CLUE_LEGACY_COMPACT, Boolean.class);
        keys.put("buttonLayout", String.class);
        keys.put("customButtons", String.class);
        return Collections.unmodifiableMap(keys);
    }

    String project(String id) throws IOException {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("Invalid puzzle identifier.");
        File file = projectFile(id);
        if (!file.isFile()) throw new IOException("That 1.x puzzle was not found.");
        if (file.length() > ProjectStore.FILE_LIMIT) throw new IOException("That 1.x puzzle is larger than 1.x saves.");
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    JSONObject checkpoint(String id, String name) throws Exception {
        if (id == null || !ID.matcher(id).matches() || name == null || !CHECKPOINT.matcher(name).matches())
            throw new IllegalArgumentException("Invalid checkpoint.");
        File file = new File(new File(history, id), name);
        if (!file.isFile()) throw new IOException("That checkpoint was not found.");
        if (file.length() > ProjectStore.FILE_LIMIT + 9000) throw new IOException("That checkpoint is too large.");
        try (DataInputStream input = new DataInputStream(new FileInputStream(file))) {
            int length = input.readInt();
            if (length < 2 || length > 8192) throw new IOException("Damaged checkpoint header.");
            byte[] head = new byte[length];
            input.readFully(head);
            JSONObject header = new JSONObject(new String(head, StandardCharsets.UTF_8));
            byte[] body = readRest(input);
            // As 1.x's own preview: the hash is required and must match.
            if (!header.optString("sha256", "").equals(sha256(body))) throw new IOException("Damaged checkpoint.");
            return new JSONObject().put("time", header.optLong("time")).put("name", header.optString("name", "Checkpoint"))
                .put("pinned", name.endsWith(".pin")).put("beforeRestore", header.optBoolean("beforeRestore"))
                .put("body", new String(body, StandardCharsets.UTF_8));
        }
    }

    private List<String> projectIds() {
        String[] names = puzzles.list();
        TreeSet<String> ids = new TreeSet<>();
        if (names != null) for (String name : names) {
            String id = name.endsWith(".json.bak") ? name.substring(0, name.length() - 9) : name.endsWith(".json") ? name.substring(0, name.length() - 5) : null;
            if (id != null && ID.matcher(id).matches()) ids.add(id);
        }
        return new ArrayList<>(ids);
    }
    /** The copy AtomicFile would read: the backup when an interrupted write left one. */
    private File projectFile(String id) {
        File backup = new File(puzzles, id + ".json.bak");
        return backup.isFile() ? backup : new File(puzzles, id + ".json");
    }
    private JSONArray words(String key, boolean withoutDefaults) {
        Object value = studio.get(key);
        TreeSet<String> words = new TreeSet<>();
        if (value instanceof Set) for (Object word : (Set<?>) value) {
            if (!(word instanceof String)) continue;
            String clean = Puzzle.normalizeWord((String) word);
            if (clean.isEmpty() || withoutDefaults && defaultBans.contains(clean)) continue;
            words.add(clean);
        }
        return new JSONArray(words);
    }
    private int number(String key, int fallback) {
        Object value = studio.get(key);
        return value instanceof Integer ? (Integer) value : fallback;
    }
    private static byte[] readRest(DataInputStream input) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int n;
        while ((n = input.read(buffer)) != -1) {
            if (out.size() + n > ProjectStore.FILE_LIMIT) throw new IOException("That checkpoint is too large.");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
    static String sha256(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest) hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return hex.toString();
    }
    /** The default exclusions exactly as 1.x added them (MainActivity.initializeDefaultBans). */
    static List<String> bans(String text) {
        List<String> words = new ArrayList<>();
        for (String line : text.split("\\r?\\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String word = Puzzle.normalizeWord(line);
            if (word.length() >= 3 && word.length() <= 21) words.add(word);
        }
        return words;
    }
    static List<String> none() { return Arrays.asList(); }
}
