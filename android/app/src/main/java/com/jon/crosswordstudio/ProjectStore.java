package com.jon.crosswordstudio;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Atomic projects preserve entered tokens, answer locks, draft clues, and separate provisional fill.
 * A project written by 1.1 carries the marker "lockModel": 1. A project without it was saved by 1.0
 * or earlier, and its locks are migrated once when it is read (see Puzzle.migrateLocks); the marker
 * written by the next save keeps the migration from running again.
 */
public final class ProjectStore {
    public static final int FILE_LIMIT = 2000000;
    private final Context context;
    private final File directory;
    public ProjectStore(Context context) {
        this.context = context;
        directory = new File(context.getFilesDir(), "puzzles");
        if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Could not create the puzzle folder.");
    }
    public long lastSave(Puzzle puzzle) {
        return new File(directory, puzzle.id + ".json").lastModified();
    }
    public synchronized void save(Puzzle puzzle) throws Exception { write(puzzle, true); }
    synchronized void saveCopy(Puzzle puzzle) throws Exception {
        if (!puzzle.id.matches("[A-Za-z0-9-]{1,80}")) throw new IllegalArgumentException("Invalid puzzle identifier.");
        File file = new File(directory, puzzle.id + ".json");
        if (file.exists() || new File(file.getPath()+".bak").exists() || new File(file.getPath()+".new").exists()) throw new java.io.IOException("A restored project already exists.");
        try { write(puzzle, false); } catch (Exception error) { new AtomicFile(file).delete(); throw error; }
    }
    synchronized void deleteCopy(String id) {
        if (id.matches("[A-Za-z0-9-]{1,80}")) new AtomicFile(new File(directory,id+".json")).delete();
    }
    private void write(Puzzle puzzle, boolean select) throws Exception {
        if (!puzzle.id.matches("[A-Za-z0-9-]{1,80}")) throw new IllegalArgumentException("Invalid puzzle identifier.");
        AtomicFile file = new AtomicFile(new File(directory, puzzle.id + ".json"));
        FileOutputStream output = null;
        try {
            byte[] bytes = encode(puzzle).toString().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > FILE_LIMIT) throw new java.io.IOException("Project exceeds the local save limit");
            output = file.startWrite(); output.write(bytes); output.getFD().sync(); file.finishWrite(output); output = null;
            try (InputStream saved = file.openRead()) {
                if (!java.util.Arrays.equals(bytes, readBytes(saved, FILE_LIMIT))) throw new java.io.IOException("Saved project verification failed");
            }
            android.content.SharedPreferences prefs = context.getSharedPreferences("studio", 0);
            if (select && !puzzle.id.equals(prefs.getString("current", "")) && !prefs.edit().putString("current", puzzle.id).commit())
                throw new java.io.IOException("Could not save the current puzzle selection");
        } catch (Exception error) { if (output != null) file.failWrite(output); throw error; }
    }
    public Puzzle current() throws Exception {
        String id = context.getSharedPreferences("studio", 0).getString("current", "");
        if (id == null || !id.matches("[A-Za-z0-9-]{1,80}")) return null;
        File file = new File(directory, id + ".json");
        if (!file.exists() && !new File(file.getPath() + ".bak").exists()) return null;
        try (InputStream input = new AtomicFile(file).openRead()) { return decode(new JSONObject(read(input, FILE_LIMIT))); }
    }
    public synchronized List<Puzzle> list() {
        try { return readList(false); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    synchronized List<Puzzle> listStrict() throws Exception { return readList(true); }
    private List<Puzzle> readList(boolean strict) throws Exception {
        List<Puzzle> puzzles = new ArrayList<>(); File[] files = directory.listFiles();
        java.util.Set<String> projects = new java.util.HashSet<>();
        if (strict && files == null) throw new java.io.IOException("Could not list saved puzzles.");
        if (files != null) for (File file : files) {
            String name = file.getName();
            if (name.endsWith(".json.bak")) name = name.substring(0, name.length() - 4);
            if (name.endsWith(".json")) projects.add(name);
        }
        for (String name : projects) {
            File file = new File(directory, name);
            try (InputStream input = new AtomicFile(file).openRead()) { puzzles.add(decode(new JSONObject(read(input, FILE_LIMIT)))); }
            catch (Exception error) { if (strict) throw new java.io.IOException("Could not back up " + file.getName(),error); android.util.Log.w("CrosswordStudio", "Could not read saved puzzle " + file.getName(), error); }
        }
        Collections.sort(puzzles, (a,b) -> Long.compare(b.modified, a.modified)); return puzzles;
    }
    public static JSONObject encode(Puzzle p) throws Exception {
        JSONObject data = new JSONObject().put("format", "crossword-studio").put("version", 2).put("id", p.id)
            .put("title", p.title).put("size", p.size).put("cells", new JSONArray(p.cells()))
            .put("selected", p.selected).put("across", p.across).put("symmetry", p.symmetry)
            .put("minScore", p.minScore).put("modified", p.modified).put("familiarOnly", p.familiarOnly);
        // 0.4.0 stores only this puzzle's own rejections; the global ratings are not copied into projects.
        if (!p.rejected.isEmpty()) data.put("rejected", new JSONArray(p.rejected));
        if (!p.buttonLayout.isEmpty()) data.put("buttonLayout", p.buttonLayout);
        if (!"default".equals(p.fillMode)) data.put("fillMode", p.fillMode);
        // 1.0 fields are written only when set, so a project that uses none reads exactly as in 0.4.1.
        if (p.size==5 || !"default".equals(p.pangramMode)) data.put("pangramMode", p.pangramMode);
        if (!"default".equals(p.duplicationMode)) data.put("duplicationMode", p.duplicationMode);
        if (!"default".equals(p.intensityMode)) data.put("intensityMode", p.intensityMode);
        if (!p.allowedRepeats.isEmpty()) data.put("allowedRepeats", new JSONArray(p.allowedRepeats));
        if (!p.waivers.isEmpty()) data.put("waivers", new JSONArray(p.waivers));
        if (!p.acceptedWords.isEmpty()) data.put("acceptedWords", new JSONArray(p.acceptedWords));
        if (!p.dismissed.isEmpty()) data.put("dismissedAdvisories", new JSONArray(p.dismissed));
        if (p.vocabularyOptOut) data.put("vocabularyOptOut", true);
        if (!p.entryLocks.isEmpty()) { JSONObject locks = new JSONObject(); for (java.util.Map.Entry<String,Boolean> e : p.entryLocks.entrySet()) locks.put(e.getKey(), e.getValue().booleanValue()); data.put("entryLocks", locks); }
        // 1.1: the lock model marker, the tokens each lock captured, deliberate theme placements and the Curated profile.
        data.put("lockModel", LOCK_MODEL);
        if (!p.lockTokens.isEmpty()) {
            JSONObject held = new JSONObject();
            for (java.util.Map.Entry<String,String[]> e : p.lockTokens.entrySet()) { JSONArray tokens = new JSONArray(); for (String token : e.getValue()) tokens.put(token == null ? JSONObject.NULL : token); held.put(e.getKey(), tokens); }
            data.put("lockTokens", held);
        }
        if (!p.themePlacements.isEmpty()) { JSONObject placed = new JSONObject(); for (java.util.Map.Entry<String,String> e : p.themePlacements.entrySet()) placed.put(e.getKey(), e.getValue()); data.put("themePlacements", placed); }
        if (p.curated) data.put("profile", Puzzle.CURATED);
        // 1.1: the required words. Written only when the puzzle has a list.
        RequiredWords.encode(p, data);
        data.put("targetDay",p.targetDay).put("difficulty",p.difficulty).put("fileSurname",p.fileSurname);
        data.put("author", p.author).put("email", p.email).put("phone", p.phone).put("address", p.address)
            .put("copyright", p.copyright).put("notes", p.notes).put("themeDescription", p.themeDescription).put("publicationProfile", p.publicationProfile)
            .put("revealerPosition", p.revealerPosition).put("themesAcrossOnly", p.themesAcrossOnly).put("themeSymmetry", p.themeSymmetry).put("aiAssisted", p.aiAssisted).put("themeless", p.themeless);
        JSONArray circles = new JSONArray(); for (int i = 0; i < p.circles.length; i++) if (p.circles[i]) circles.put(i); data.put("circles", circles);
        JSONObject clues = new JSONObject();
        for (Map.Entry<String,Puzzle.Clue> item : p.clues.entrySet()) {
            Puzzle.Clue c=item.getValue();
            JSONObject value=new JSONObject().put("text",c.text).put("answer",c.answer).put("source",c.source);
            if(!c.historyText.isEmpty()) value.put("historyText",c.historyText).put("historyDay",c.historyDay).put("historyYear",c.historyYear).put("historyUses",c.historyUses);
            if (c.historyEdited) value.put("historyEdited",true);
            clues.put(item.getKey(),value);
        }
        data.put("clues",clues);
        JSONArray themes = new JSONArray(); for (Puzzle.ThemeWord w : p.themeWords) themes.put(new JSONObject().put("answer", w.answer).put("revealer", w.revealer)); data.put("themeWords", themes);
        if (p.importedIpuz != null) data.put("importedIpuz", new JSONObject(p.importedIpuz));
        if (p.draftSuggestions != null) data.put("draftSuggestions", new String(p.draftSuggestions));
        if (p.warmSolution != null) data.put("cachedSolution", new JSONArray(p.warmSolution));
        return data;
    }
    public static Puzzle decode(JSONObject data) throws Exception {
        int version = data.optInt("version");
        if (!"crossword-studio".equals(data.optString("format")) || version < 1 || version > 2) throw new IllegalArgumentException("This is not a supported Crossword Studio project.");
        Puzzle p = new Puzzle(data.getInt("size")); JSONArray cells = data.getJSONArray("cells");
        if (cells.length() != p.size * p.size) throw new IllegalArgumentException("The saved grid has the wrong number of squares.");
        for (int i = 0; i < cells.length(); i++) {
            String token = cells.getString(i);
            if (token.equals(".") || token.equals("#")) p.blocks[i] = true;
            else if (token.equals(" ") || token.matches("[A-Z]{1,12}")) p.setManualToken(i, token);
            else throw new IllegalArgumentException("The saved grid contains an unsupported square.");
        }
        String id = data.optString("id", p.id); if (id.matches("[A-Za-z0-9-]{1,80}")) p.id = id;
        p.title = data.optString("title", "Untitled");
        p.selected = Math.max(0, Math.min(p.manual.length - 1, data.optInt("selected", 0)));
        p.across = data.optBoolean("across", true); p.symmetry = data.optBoolean("symmetry", true);
        p.minScore = data.optInt("minScore", 50) == 40 ? 40 : 50; p.familiarOnly = data.optBoolean("familiarOnly", p.minScore == 50);
        // A project keeps exactly the vocabulary it was saved with; only an explicit Curated choice sets this.
        p.curated = Puzzle.CURATED.equals(data.optString("profile"));
        p.modified = data.optLong("modified", System.currentTimeMillis());
        p.targetDay=data.optString("targetDay","Unspecified"); p.difficulty=data.optString("difficulty","Unspecified"); p.fileSurname=data.optString("fileSurname");
        p.author = data.optString("author"); p.email = data.optString("email"); p.phone = data.optString("phone"); p.address = data.optString("address");
        p.copyright = data.optString("copyright"); p.notes = data.optString("notes"); p.themeDescription = data.optString("themeDescription");
        p.publicationProfile = data.optString("publicationProfile", Puzzle.standardSize(p.size) ? "nyt" : "general"); p.revealerPosition = data.optString("revealerPosition", "either");
        p.themesAcrossOnly = data.optBoolean("themesAcrossOnly", true); p.themeSymmetry = data.optBoolean("themeSymmetry", true); p.aiAssisted = data.optBoolean("aiAssisted"); p.themeless = data.optBoolean("themeless");
        JSONArray circles = data.optJSONArray("circles"); if (circles != null) for (int i = 0; i < circles.length(); i++) { int at = circles.getInt(i); if (at >= 0 && at < p.circles.length && !p.blocks[at]) p.circles[at] = true; }
        JSONObject clueData = data.optJSONObject("clues"); if (clueData != null) {
            java.util.Iterator<String> keys = clueData.keys(); while (keys.hasNext()) { String key = keys.next(); JSONObject c = clueData.optJSONObject(key); if (c != null) { Puzzle.Clue clue = new Puzzle.Clue(c.optString("text"), c.optString("answer")); clue.source = c.optString("source");
                clue.historyText=c.optString("historyText"); clue.historyEdited=c.optBoolean("historyEdited") || !clue.historyText.isEmpty() && !clue.historyText.equals(clue.text); clue.historyDay=c.optInt("historyDay",-1);
                clue.historyYear=c.optInt("historyYear"); clue.historyUses=c.optInt("historyUses"); p.clues.put(key, clue); } }
        }
        JSONArray themes = data.optJSONArray("themeWords"); if (themes != null) for (int i = 0; i < themes.length(); i++) { JSONObject w = themes.getJSONObject(i); p.themeWords.add(new Puzzle.ThemeWord(w.optString("answer"), w.optBoolean("revealer"))); }
        JSONObject original = data.optJSONObject("importedIpuz"); if (original != null) { original = new JSONObject(original.toString()); original.remove("org.crosswordstudio.project"); p.importedIpuz = original.toString(); }
        words(data.optJSONArray("rejected"), p.rejected);
        // Before 0.4.0 every project carried a copy of the global ban list. It is kept aside so
        // an import can honor it for that puzzle without changing anyone's global ratings.
        words(data.optJSONArray("banned"), p.legacyBans);
        p.buttonLayout = data.optString("buttonLayout", "");
        p.fillMode = Puzzle.fillMode(data.optString("fillMode", "default"));
        p.pangramMode = FillSettings.override(data.optString("pangramMode", p.size == 5 ? FillSettings.PREFER : "default"), false);
        p.duplicationMode = FillSettings.override(data.optString("duplicationMode", "default"), false);
        p.intensityMode = FillSettings.override(data.optString("intensityMode", "default"), true);
        repeats(data.optJSONArray("allowedRepeats"), p.allowedRepeats);
        JSONArray waived = data.optJSONArray("waivers"); if (waived != null) for (int i = 0; i < waived.length(); i++) { String w = waived.optString(i); if (w.equals("pangram") || w.equals("duplication")) p.waivers.add(w); }
        words(data.optJSONArray("acceptedWords"), p.acceptedWords);
        p.vocabularyOptOut = data.optBoolean("vocabularyOptOut", false);
        JSONArray dismissed = data.optJSONArray("dismissedAdvisories");
        if (dismissed != null) for (int i = 0; i < dismissed.length() && p.dismissed.size() < 500; i++) { String key = dismissed.optString(i); if (key.matches("[a-z]+:[A-Z0-9:,/]{1,80}")) p.dismissed.add(key); }
        locks(data.optJSONObject("entryLocks"), p);
        if (data.optInt("lockModel", 0) >= LOCK_MODEL) {
            lockTokens(data.optJSONObject("lockTokens"), p); placements(data.optJSONObject("themePlacements"), p);
            // A lock whose tokens no longer match the saved letters cannot hold; letters never change here.
            p.reconcileLocks();
        } else p.migrateLocks();
        RequiredWords.decode(data, p);
        JSONArray cached = data.optJSONArray("cachedSolution"); if (cached != null && cached.length() == p.manual.length) {
            String[] witness = new String[cached.length()]; boolean valid = true;
            for (int i = 0; i < witness.length; i++) { witness[i] = cached.optString(i, ""); if (!witness[i].matches("[A-Z]{1,12}|[.#]")) valid = false; }
            if (valid) p.warmSolution = witness;
        }
        String draft = data.optString("draftSuggestions", "");
        if (draft.length() == p.manual.length && draft.matches("[ A-Z]+")) {
            p.draftSuggestions = draft.toCharArray();
            for (int i = 0; i < p.manual.length; i++) if (p.blocks[i] || p.manual[i] != ' ') p.draftSuggestions[i] = ' ';
        }
        if (version == 1 && original != null) {
            Puzzle source = parseIpuz(original);
            for (Map.Entry<String,Puzzle.Clue> c : source.clues.entrySet()) p.clues.put(c.getKey(), c.getValue().copy());
            // Version one retained these fields only inside its original IPUZ.
            // A new explicit project field, including an intentional blank, wins.
            if (!data.has("title")) p.title = source.title;
            if (!data.has("author")) p.author = source.author;
            if (!data.has("copyright")) p.copyright = source.copyright;
            if (!data.has("notes")) p.notes = source.notes;
        }
        return p;
    }
    /** The saved lock model. Projects without this marker are migrated once on reading. */
    public static final int LOCK_MODEL = 1;
    private static final String ENTRY_KEY = "[AD]:(\\d+,){3,21}";

    /** Keeps only well-formed answer keys; a lock that no longer names an answer is harmless. */
    private static void locks(JSONObject locks, Puzzle p) {
        if (locks == null) return;
        java.util.Iterator<String> keys = locks.keys();
        while (keys.hasNext()) { String key = keys.next(); Object value = locks.opt(key); if (key.matches(ENTRY_KEY) && value instanceof Boolean) p.entryLocks.put(key, (Boolean) value); }
    }
    /** Captured lock tokens: one token (or null) per square of the answer the key names. */
    private static void lockTokens(JSONObject held, Puzzle p) {
        if (held == null) return;
        java.util.Iterator<String> keys = held.keys();
        while (keys.hasNext()) {
            String key = keys.next(); JSONArray list = held.optJSONArray(key);
            if (!key.matches(ENTRY_KEY) || list == null || list.length() != key.split(",").length) continue;
            String[] tokens = new String[list.length()]; boolean valid = true;
            for (int i = 0; i < tokens.length; i++) {
                if (list.isNull(i)) continue;
                tokens[i] = list.optString(i, ""); if (!tokens[i].matches("[A-Z]{1,12}")) valid = false;
            }
            if (valid) p.lockTokens.put(key, tokens);
        }
    }
    private static void placements(JSONObject placed, Puzzle p) {
        if (placed == null) return;
        java.util.Iterator<String> keys = placed.keys();
        while (keys.hasNext()) { String key = keys.next(); String word = Puzzle.normalizeWord(placed.optString(key, "")); if (key.matches(ENTRY_KEY) && !word.isEmpty() && word.length() <= 252) p.themePlacements.put(key, word); }
    }

    private static void words(JSONArray list, java.util.Set<String> target) throws Exception {
        if (list == null) return;
        if (list.length() > 20000) throw new IllegalArgumentException("This project has too many exclusions.");
        for (int i = 0; i < list.length(); i++) { String word = Puzzle.normalizeWord(list.getString(i)); if (!word.isEmpty() && word.length() <= 21) target.add(word); }
    }
    /** Allowed repetition families are normalized words, at most 200 per puzzle. */
    private static void repeats(JSONArray list, java.util.Set<String> target) {
        if (list == null) return;
        for (int i = 0; i < list.length() && target.size() < 200; i++) { String key = Puzzle.normalizeWord(list.optString(i)); if (key.length() >= 2 && key.length() <= 21) target.add(key); }
    }
    private static String limited(String text, int length) { return text.length() <= length ? text : text.substring(0, length); }

    public static JSONObject ipuz(Puzzle p) throws Exception {
        for (Puzzle.Entry e : p.entries()) if (p.clueNeedsReview(e)) throw new IllegalArgumentException("Review clues whose answers changed before exporting IPUZ. Export project keeps every draft safely.");
        JSONObject result = p.importedIpuz == null ? new JSONObject() : new JSONObject(p.importedIpuz);
        result.remove("org.crosswordstudio.project");
        result.put("version", "http://ipuz.org/v2").put("kind", new JSONArray().put("http://ipuz.org/crossword#1"))
            .put("title", p.title).put("author", p.author).put("copyright", p.copyright).put("notes", p.notes)
            .put("dimensions", new JSONObject().put("width", p.size).put("height", p.size));
        int[] numbers = new int[p.manual.length]; for (Puzzle.Entry e : p.entries()) numbers[e.cells[0]] = e.number;
        JSONArray grid = new JSONArray(), solution = new JSONArray(), across = new JSONArray(), down = new JSONArray();
        for (int y = 0; y < p.size; y++) {
            JSONArray line = new JSONArray(), answers = new JSONArray();
            for (int x = 0; x < p.size; x++) {
                int i = y * p.size + x; Object value = p.blocks[i] ? "#" : numbers[i];
                if (p.circles[i] && !p.blocks[i]) value = new JSONObject().put("cell", value).put("style", new JSONObject().put("shapebg", "circle"));
                line.put(value); answers.put(p.blocks[i] ? "#" : p.displayedToken(i));
            }
            grid.put(line); solution.put(answers);
        }
        for (Puzzle.Entry e : p.entries()) { Puzzle.Clue clue = p.clue(e); (e.across ? across : down).put(new JSONArray().put(e.number).put(clue == null ? "" : clue.text)); }
        result.put("puzzle", grid).put("clues", new JSONObject().put("Across", across).put("Down", down));
        if (p.complete()) result.put("solution", solution); else result.remove("solution");
        result.put("org.crosswordstudio.project", encode(p)); return result;
    }

    public static Puzzle importFile(JSONObject data) throws Exception {
        if (data.has("format")) return decode(data);
        Puzzle embedded = null;
        if (data.has("org.crosswordstudio.project")) {
            try { embedded = decode(data.getJSONObject("org.crosswordstudio.project")); } catch (Exception invalidExtension) { /* Outer IPUZ may still be valid. */ }
            if (embedded != null && embeddedMatches(data, embedded)) {
                JSONObject original = new JSONObject(data.toString()); original.remove("org.crosswordstudio.project");
                embedded.importedIpuz = original.toString(); visibleMetadata(data, embedded, embedded);
                Puzzle outer = parseIpuz(original);
                for (Map.Entry<String,Puzzle.Clue> c : outer.clues.entrySet()) {
                    Puzzle.Clue old = embedded.clues.get(c.getKey());
                    if (old == null || !old.text.equals(c.getValue().text)) {
                        Puzzle.Clue edited=c.getValue().copy();
                        if (old!=null) { edited.copyHistory(old); edited.source=old.source; }
                        embedded.clues.put(c.getKey(),edited);
                    }
                }
                System.arraycopy(outer.circles, 0, embedded.circles, 0, outer.circles.length);
                return embedded;
            }
        }
        Puzzle p = parseIpuz(data);
        if (embedded != null) {
            // The outer grid is authoritative, but changing an answer does not
            // discard the constructor's contact details or drafting preferences.
            p.id = embedded.id; p.email = embedded.email; p.phone = embedded.phone; p.address = embedded.address;
            p.targetDay = embedded.targetDay; p.difficulty = embedded.difficulty; p.fileSurname = embedded.fileSurname;
            p.themeDescription = embedded.themeDescription; p.publicationProfile = embedded.publicationProfile;
            p.revealerPosition = embedded.revealerPosition; p.themesAcrossOnly = embedded.themesAcrossOnly;
            p.themeSymmetry = embedded.themeSymmetry; p.aiAssisted = embedded.aiAssisted; p.themeless = embedded.themeless;
            p.symmetry = embedded.symmetry; p.inheritVocabulary(embedded);
            p.rejected.addAll(embedded.rejected); p.legacyBans.addAll(embedded.legacyBans); p.fillMode = embedded.fillMode; p.buttonLayout = embedded.buttonLayout; p.entryLocks.putAll(embedded.entryLocks);
            // Locks and theme placements come along where the outer grid still holds their exact letters.
            // A locked answer that was changed outside the app cannot keep its lock; no letter is changed back.
            for (Map.Entry<String,String[]> lock : embedded.lockTokens.entrySet()) p.lockTokens.put(lock.getKey(), lock.getValue().clone());
            p.themePlacements.putAll(embedded.themePlacements); p.reconcileLocks();
            for (Puzzle.ThemeWord word : embedded.themeWords) p.themeWords.add(new Puzzle.ThemeWord(word.answer, word.revealer));
            RequiredWords.copy(embedded, p);
            visibleMetadata(data, p, embedded);
            for (Map.Entry<String,Puzzle.Clue> c : p.clues.entrySet()) {
                Puzzle.Clue old = embedded.clues.get(c.getKey());
                if (old != null) c.getValue().copyHistory(old);
                if (old != null && old.text.equals(c.getValue().text)) {
                    c.getValue().answer = old.answer; c.getValue().source = old.source;
                }
            }
            java.util.Set<String> active = new java.util.HashSet<>(); for (Puzzle.Entry entry : p.entries()) active.add(entry.key());
            for (Map.Entry<String,Puzzle.Clue> old : embedded.clues.entrySet()) if (!active.contains(old.getKey())) p.clues.put(old.getKey(), old.getValue().copy());
        }
        return p;
    }
    private static void visibleMetadata(JSONObject outer, Puzzle target, Puzzle fallback) {
        target.title = limited(outer.has("title") ? outer.optString("title", "") : fallback.title, 100);
        target.author = outer.has("author") ? outer.optString("author", "") : fallback.author;
        target.copyright = outer.has("copyright") ? outer.optString("copyright", "") : fallback.copyright;
        target.notes = outer.has("notes") ? outer.optString("notes", "") : fallback.notes;
    }
    private static Puzzle parseIpuz(JSONObject data) throws Exception {
        JSONObject dimensions = data.optJSONObject("dimensions");
        if (dimensions == null || dimensions.optInt("width") != dimensions.optInt("height")) throw new IllegalArgumentException("Choose a square 5 × 5, 9 × 9, 11 × 11, 15 × 15 or 21 × 21 project or IPUZ file.");
        Puzzle p = new Puzzle(dimensions.getInt("width")); JSONArray rows = data.getJSONArray("puzzle"), solution = data.optJSONArray("solution");
        if (rows.length() != p.size || solution != null && solution.length() != p.size) throw new IllegalArgumentException("The imported grid has the wrong height.");
        for (int y = 0; y < p.size; y++) {
            JSONArray row = rows.getJSONArray(y), answers = solution == null ? null : solution.getJSONArray(y);
            if (row.length() != p.size || answers != null && answers.length() != p.size) throw new IllegalArgumentException("The imported grid has the wrong width.");
            for (int x = 0; x < p.size; x++) {
                Object value = row.get(x); JSONObject style = null;
                if (value instanceof JSONObject) { style = ((JSONObject)value).optJSONObject("style"); value = ((JSONObject)value).opt("cell"); }
                if (value == null || value == JSONObject.NULL) throw new IllegalArgumentException("Shaped grids are not supported.");
                int cell = y * p.size + x; p.blocks[cell] = value.toString().equals("#");
                if (style != null && !p.blocks[cell]) p.circles[cell] = "circle".equals(style.optString("shapebg"));
                if (answers != null && !p.blocks[cell]) {
                    String answer = answers.isNull(x) ? "" : answers.get(x).toString().toUpperCase(java.util.Locale.ROOT);
                    if (answer.equals("0") || answer.trim().isEmpty()) continue;
                    if (!answer.matches("[A-Z]{1,12}")) throw new IllegalArgumentException("A square must contain 1 to 12 letters.");
                    p.setManualToken(cell, answer);
                }
            }
        }
        p.title = limited(data.optString("title", "Imported puzzle"), 100); p.author = data.optString("author"); p.copyright = data.optString("copyright"); p.notes = data.optString("notes");
        JSONObject original = new JSONObject(data.toString()); original.remove("org.crosswordstudio.project"); p.importedIpuz = original.toString();
        JSONObject clues = data.optJSONObject("clues"); if (clues != null) for (Puzzle.Entry e : p.entries()) {
            JSONArray section = clues.optJSONArray(e.across ? "Across" : "Down"); if (section == null) continue;
            for (int i = 0; i < section.length(); i++) {
                JSONArray clue = section.optJSONArray(i);
                if (clue != null && clue.length() >= 2 && clue.optInt(0, -1) == e.number) p.setClue(e, clue.optString(1), p.displayedWord(e));
            }
        }
        p.selectFirstOpen(); return p;
    }
    private static boolean embeddedMatches(JSONObject data, Puzzle embedded) {
        try {
            Puzzle outer = parseIpuz(data); if (outer.size != embedded.size) return false;
            boolean withSolution = data.has("solution");
            for (int i = 0; i < outer.manual.length; i++) {
                if (outer.blocks[i] != embedded.blocks[i]) return false;
                if (withSolution && !outer.blocks[i]) {
                    String expected = embedded.draftSuggestions != null ? embedded.displayedToken(i) : embedded.manual[i] != ' ' ? embedded.fixedToken(i) : embedded.warmSolution == null ? " " : embedded.warmSolution[i];
                    if (!expected.equals(outer.fixedToken(i))) return false;
                }
            }
            return true;
        } catch (Exception error) { return false; }
    }
    public static String read(InputStream input, int limit) throws Exception { return new String(readBytes(input, limit), StandardCharsets.UTF_8); }
    public static byte[] readBytes(InputStream input, int limit) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int n;
        while ((n = input.read(buffer)) != -1) { if (bytes.size() + n > limit) throw new IllegalArgumentException("That file is larger than this app supports."); bytes.write(buffer, 0, n); }
        return bytes.toByteArray();
    }
}
