package com.jon.crosswordstudio;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Complete Puzzle checkpoints in app-private storage, one file per job. A write goes to a
 * temporary file that is synced and then renamed over the old one, so a crash leaves either the
 * previous checkpoint or the new one, never a partial file. Writes made while a job runs are
 * throttled; the final state of a job is always written.
 */
final class CompleteJobStore {
    static final long SAVE_INTERVAL_MS = 3000;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,80}");
    private static final int MAX_BYTES = 64 * 1024 * 1024;
    private final File dir;
    private long savedAt;

    CompleteJobStore(File dir) { this.dir = dir; }

    static boolean validId(String id) { return id != null && ID.matcher(id).matches(); }
    private File file(String id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid job id.");
        return new File(dir, id + ".json");
    }

    synchronized void write(String id, String stateJson) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        File target = file(id), temporary = new File(dir, id + ".json.tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(stateJson.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }
        if (!temporary.renameTo(target)) throw new IOException("Cannot replace " + target);
        savedAt = System.currentTimeMillis();
    }
    /** Writes unless a checkpoint was written within the save interval; returns whether it wrote. */
    synchronized boolean writeThrottled(String id, String stateJson, long now) throws IOException {
        if (now - savedAt < SAVE_INTERVAL_MS) return false;
        write(id, stateJson); return true;
    }
    synchronized String read(String id) throws IOException {
        File source = file(id);
        if (!source.isFile()) return null;
        if (source.length() > MAX_BYTES) throw new IOException("Checkpoint too large.");
        return new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8);
    }
    synchronized boolean delete(String id) { return file(id).delete(); }
    synchronized List<String> ids() {
        String[] names = dir.list();
        List<String> ids = new ArrayList<>();
        if (names == null) return ids;
        Arrays.sort(names);
        for (String name : names) {
            if (!name.endsWith(".json")) continue;
            String id = name.substring(0, name.length() - 5);
            if (validId(id)) ids.add(id);
        }
        return ids;
    }
}
