package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.LongSupplier;

/** One immutable, independently readable project per checkpoint. Pinning is an atomic rename. */
final class PuzzleHistory {
    static final int[] INTERVALS = {1, 5, 10, 15, 30};
    static final int[] LIMITS = {10, 25, 50, 100, 200};
    private final File root;
    private final LongSupplier clock;
    PuzzleHistory(File root, LongSupplier clock) { this.root = root; this.clock = clock; }

    static final class Item {
        final File file;
        final JSONObject header;
        final boolean pinned;
        Item(File file, JSONObject header) {
            this.file = file; this.header = header;
            pinned = file.getName().endsWith(".pin");
        }
        String label() { return header.optString("name", "Unreadable checkpoint"); }
        long time() { return header.optLong("time"); }
    }

    private File folder(String id) throws IOException {
        if (!id.matches("[A-Za-z0-9-]{1,80}")) throw new IOException("Invalid puzzle identifier");
        return new File(root, id);
    }
    private static JSONObject header(DataInputStream input) throws Exception {
        int length = input.readInt();
        if (length < 2 || length > 8192) throw new IOException("Damaged checkpoint header");
        byte[] data = new byte[length];
        input.readFully(data);
        return new JSONObject(new String(data, StandardCharsets.UTF_8));
    }
    synchronized List<Item> list(String id) throws Exception {
        File dir = folder(id);
        if (!dir.exists()) return new ArrayList<>();
        File[] files = dir.listFiles((d, name) -> name.matches("[0-9]{19}-[0-9a-f-]{36}\\.(snap|pin)"));
        if (files == null) throw new IOException("Could not read puzzle history");
        Arrays.sort(files, Collections.reverseOrder());
        List<Item> result = new ArrayList<>();
        for (File f : files) {
            JSONObject info;
            try (DataInputStream in = new DataInputStream(new FileInputStream(f))) { info = header(in); }
            catch (Exception damaged) { info = new JSONObject(); }
            result.add(new Item(f, info));
        }
        return result;
    }
    private static String hash(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest) hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return hex.toString();
    }
    private static String canonical(Object value) throws Exception {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject)value;
            List<String> keys = new ArrayList<>();
            Iterator<String> it = object.keys();
            while (it.hasNext()) keys.add(it.next());
            Collections.sort(keys);
            List<String> fields = new ArrayList<>();
            for (String key : keys) fields.add(JSONObject.quote(key) + "=" + canonical(object.get(key)));
            return "{" + String.join(",", fields) + "}";
        }
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray)value;
            List<String> fields = new ArrayList<>();
            for (int i=0; i<array.length(); i++) fields.add(canonical(array.get(i)));
            return "[" + String.join(",", fields) + "]";
        }
        return value instanceof String ? JSONObject.quote((String)value) : String.valueOf(value);
    }
    private String fingerprint(JSONObject project, Puzzle p) throws Exception {
        for (String key : new String[]{"modified","cachedSolution","selected","across"}) project.remove(key);
        project.remove("banned");
        project.put("rejected", new JSONArray(new TreeSet<String>(p.rejected)));
        return hash(canonical(project).getBytes(StandardCharsets.UTF_8));
    }

    /** Returns the next delay. The foreground timer and exit flush use the same persisted clock. */
    synchronized long automatic(Puzzle p, int minutes, int limit) throws Exception {
        if (minutes == 0) return 0;
        long interval = minutes * 60000L;
        List<Item> items = list(p.id);
        if (!items.isEmpty()) {
            long age = clock.getAsLong() - items.get(0).time();
            if (age >= 0 && age < interval) return interval - age;
        }
        write(p, "Automatic checkpoint", false, false, true, limit, items);
        return interval;
    }
    synchronized void checkpoint(Puzzle p, String name, boolean pinned, boolean beforeRestore, int limit) throws Exception {
        if (name.trim().isEmpty() || name.length()>100) throw new IOException("Use a checkpoint name of 1–100 characters");
        write(p, name.trim(), pinned, beforeRestore, false, limit, list(p.id));
    }
    private void write(Puzzle p, String name, boolean pinned, boolean backup, boolean automatic, int limit, List<Item> items) throws Exception {
        write(p,name,pinned,backup,automatic,limit,items,null);
    }
    synchronized void importCheckpoint(Puzzle p,String name,boolean pinned,boolean beforeRestore,long time) throws Exception {
        write(p,name,pinned,beforeRestore,false,Integer.MAX_VALUE,list(p.id),time);
    }
    synchronized void deleteCopiedHistory(String id) throws IOException {
        File dir=folder(id); if(!dir.exists()) return;
        File[] files=dir.listFiles(); if(files==null)throw new IOException("Could not list copied history.");
        for(File file:files)Files.deleteIfExists(file.toPath()); Files.deleteIfExists(dir.toPath());
    }
    private void write(Puzzle p, String name, boolean pinned, boolean backup, boolean automatic, int limit, List<Item> items, Long restoreTime) throws Exception {
        JSONObject project = ProjectStore.encode(p);
        byte[] body = project.toString().getBytes(StandardCharsets.UTF_8);
        if (body.length > ProjectStore.FILE_LIMIT) throw new IOException("Project exceeds the checkpoint size limit");
        String fingerprint = fingerprint(project, p);
        if (automatic && !items.isEmpty() && fingerprint.equals(items.get(0).header.optString("fingerprint"))) return;
        long now = restoreTime == null ? clock.getAsLong() : restoreTime, order = now;
        if (!items.isEmpty()) order = Math.max(now, Long.parseLong(items.get(0).file.getName().substring(0,19)) + 1);
        File dir = folder(p.id);
        Files.createDirectories(dir.toPath());
        File target = new File(dir, String.format(Locale.ROOT,"%019d-%s.%s",order,UUID.randomUUID(),pinned ? "pin" : "snap"));
        JSONObject info = new JSONObject().put("time",now).put("name",name).put("sha256",hash(body))
                .put("fingerprint",fingerprint).put("beforeRestore",backup).put("fixed",p.manualCount()).put("clues",p.clues.size());
        byte[] meta = info.toString().getBytes(StandardCharsets.UTF_8);
        File temp = File.createTempFile("pending-", ".tmp", dir);
        try {
            try (FileOutputStream stream = new FileOutputStream(temp); DataOutputStream out = new DataOutputStream(stream)) {
                out.writeInt(meta.length); out.write(meta); out.write(body); out.flush(); stream.getFD().sync();
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp.toPath()); }
        items.add(0, new Item(target, info));
        prune(items, limit);
    }

    synchronized Puzzle preview(String id, Item item) throws Exception {
        if (!item.file.getParentFile().equals(folder(id))) throw new IOException("This checkpoint belongs to another puzzle");
        try (DataInputStream in = new DataInputStream(new FileInputStream(item.file))) {
            JSONObject info = header(in);
            byte[] body = ProjectStore.readBytes(in, ProjectStore.FILE_LIMIT);
            if (!hash(body).equals(info.getString("sha256"))) throw new IOException("This checkpoint is damaged");
            JSONObject data = new JSONObject(new String(body,StandardCharsets.UTF_8));
            if (!id.equals(data.getString("id"))) throw new IOException("The saved puzzle identifier differs");
            return ProjectStore.decode(data);
        }
    }
    synchronized Puzzle prepareRestore(Puzzle current, Item target, int limit) throws Exception {
        Puzzle restored = preview(current.id, target);
        checkpoint(current, "Before restore", false, true, limit);
        return restored;
    }
    synchronized void pin(String id, Item item, boolean pinned, int limit) throws Exception {
        if (!folder(id).equals(item.file.getParentFile())) throw new IOException("Wrong puzzle");
        if (item.pinned != pinned) {
            String stem = item.file.getName().split("\\.")[0];
            Files.move(item.file.toPath(), new File(folder(id),stem + (pinned ? ".pin" : ".snap")).toPath(), StandardCopyOption.ATOMIC_MOVE);
        }
        trim(id, limit);
    }
    synchronized void trimAll(int limit) throws Exception {
        if (!root.exists()) return;
        File[] projects = root.listFiles(File::isDirectory);
        if (projects == null) throw new IOException("Could not list local history");
        for (File dir : projects) trim(dir.getName(), limit);
    }
    synchronized void trim(String id, int limit) throws Exception { prune(list(id), limit); }
    private void prune(List<Item> newestFirst, int limit) throws IOException {
        if (limit < 1) throw new IOException("History retention must be positive");
        boolean backedUp = false;
        int ordinary = 0;
        for (Item item : newestFirst) {
            if (item.pinned || !item.header.has("sha256")) continue;
            if (!backedUp && item.header.optBoolean("beforeRestore")) { backedUp = true; continue; }
            if (++ordinary > limit) Files.deleteIfExists(item.file.toPath());
        }
    }
}
