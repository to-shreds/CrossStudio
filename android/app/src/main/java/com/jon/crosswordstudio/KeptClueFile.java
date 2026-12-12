package com.jon.crosswordstudio;

import java.util.Map;
import org.json.JSONObject;

/**
 * Which Ginsberg clue file the 2.0 interface keeps (K6). 1.x keeps the file the user picked as a
 * document URI with a persistable read grant, in the {@code studio} preferences under
 * {@link AutoclueDialog#FILE_PREF}. 2.0 keeps its own choice in {@code studio2} under {@link #PREF}
 * and never writes {@code studio}: until a file is chosen or disconnected in 2.0, it uses the file
 * chosen in Classic, read only.
 *
 * Grants belong to the package, so both interfaces share them. 2.0 releases a grant only for a
 * document it chose itself and that Classic does not use. Plain Java, tested on the host.
 */
final class KeptClueFile {
    /** 2.0's choice in {@code studio2}: a content URI, or empty once disconnected in 2.0. */
    static final String PREF = "clueFile";
    private KeptClueFile() { }

    /** The document the interface reads: 2.0's own choice, else Classic's, else null. */
    static String current(Map<String, ?> studio2, Map<String, ?> studio) {
        Object own = studio2.get(PREF);
        if (own instanceof String) return ((String) own).isEmpty() ? null : (String) own;
        return legacy(studio);
    }

    /**
     * The grant to release when 2.0 moves from its own earlier choice to {@code next} (null when the
     * file is disconnected), or null when every grant stays: there was no earlier 2.0 choice, it is
     * the same document, or Classic uses it.
     */
    static String released(Map<String, ?> studio2, Map<String, ?> studio, String next) {
        Object own = studio2.get(PREF);
        if (!(own instanceof String) || ((String) own).isEmpty() || own.equals(next) || own.equals(legacy(studio))) return null;
        return (String) own;
    }

    /** What the page is told of the kept file: its name, without control characters, and its size in bytes. */
    static JSONObject describe(String name, long size) throws Exception {
        String shown = name == null ? "" : name.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", "").trim();
        if (shown.isEmpty()) shown = "Clue file";
        if (shown.length() > 200) shown = shown.substring(0, 200);
        return new JSONObject().put("name", shown).put("size", Math.max(0, size));
    }

    private static String legacy(Map<String, ?> studio) {
        Object chosen = studio.get(AutoclueDialog.FILE_PREF);
        return chosen instanceof String && !((String) chosen).isEmpty() ? (String) chosen : null;
    }
}
