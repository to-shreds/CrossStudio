package com.jon.crosswordstudio;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Versioned, bounded native backup. Import validates every item before writing any copies. */
final class ProjectBackup {
    static final int LIMIT=32*1024*1024;
    private static final int MAX_PROJECTS=500, MAX_CHECKPOINTS=5000;
    private ProjectBackup() {}
    static final class Checkpoint {
        final Puzzle puzzle;final String name;final boolean pinned,beforeRestore;final long time;
        Checkpoint(Puzzle p,String n,boolean pin,boolean before,long t){puzzle=p;name=n;pinned=pin;beforeRestore=before;time=t;}
    }
    static final class Project {
        final Puzzle puzzle;final List<Checkpoint> checkpoints;
        Project(Puzzle p,List<Checkpoint> h){puzzle=p;checkpoints=h;}
    }
    private static String hash(String body)throws Exception{
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
        StringBuilder s=new StringBuilder(64);for(byte b:digest)s.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));return s.toString();
    }
    private static JSONObject pack(Puzzle p)throws Exception{
        String body=ProjectStore.encode(p).toString();
        if(body.getBytes(StandardCharsets.UTF_8).length>ProjectStore.FILE_LIMIT)throw new IOException("Project exceeds backup limit.");
        return new JSONObject().put("body",body).put("sha256",hash(body));
    }
    static byte[] encode(List<Puzzle> puzzles,PuzzleHistory history)throws Exception{
        if(puzzles.size()>MAX_PROJECTS)throw new IOException("Too many puzzles for one backup.");
        JSONArray all=new JSONArray();int count=0;long size=0;Set<String> ids=new HashSet<>();
        for(Puzzle p:puzzles){
            if(!ids.add(p.id))throw new IOException("Duplicate saved puzzle identifier.");
            JSONObject entry=pack(p);JSONArray snapshots=new JSONArray();
            for(PuzzleHistory.Item item:history.list(p.id)){
                if(++count>MAX_CHECKPOINTS)throw new IOException("Too many checkpoints for one backup.");
                JSONObject checkpoint=pack(history.preview(p.id,item)).put("name",item.label()).put("time",item.time()).put("pinned",item.pinned).put("beforeRestore",item.header.optBoolean("beforeRestore"));
                size+=checkpoint.toString().getBytes(StandardCharsets.UTF_8).length;if(size>LIMIT)throw new IOException("Backup exceeds 32 MB.");
                snapshots.put(checkpoint);
            }
            size+=entry.toString().getBytes(StandardCharsets.UTF_8).length;if(size>LIMIT)throw new IOException("Backup exceeds 32 MB.");
            all.put(entry.put("checkpoints",snapshots));
        }
        byte[] bytes=new JSONObject().put("format","crossword-studio-backup").put("version",1).put("projects",all).toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>LIMIT)throw new IOException("Backup exceeds 32 MB.");return bytes;
    }
    private static Puzzle unpack(JSONObject item)throws Exception{
        String body=item.getString("body");if(body.getBytes(StandardCharsets.UTF_8).length>ProjectStore.FILE_LIMIT||!hash(body).equals(item.getString("sha256")))throw new IOException("Damaged backup project.");
        JSONObject data=new JSONObject(body);
        if(!data.optString("id").matches("[A-Za-z0-9-]{1,80}"))throw new IOException("Invalid backup identifier.");
        return ProjectStore.decode(data);
    }
    static List<Project> decode(byte[] bytes)throws Exception{
        if(bytes.length>LIMIT)throw new IOException("Backup exceeds 32 MB.");
        JSONObject root=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(!"crossword-studio-backup".equals(root.optString("format"))||root.optInt("version")!=1)throw new IOException("Not a supported native Crossword Studio backup.");
        JSONArray all=root.getJSONArray("projects");if(all.length()>MAX_PROJECTS)throw new IOException("Too many puzzles.");
        List<Project> projects=new ArrayList<>();Set<String> ids=new HashSet<>();int count=0;
        for(int i=0;i<all.length();i++){
            JSONObject entry=all.getJSONObject(i);Puzzle p=unpack(entry);
            if(!ids.add(p.id))throw new IOException("Duplicate puzzle identifier.");
            JSONArray items=entry.getJSONArray("checkpoints");List<Checkpoint> checkpoints=new ArrayList<>();
            for(int k=0;k<items.length();k++){
                if(++count>MAX_CHECKPOINTS)throw new IOException("Too many checkpoints.");
                JSONObject item=items.getJSONObject(k);Puzzle snapshot=unpack(item);String name=item.getString("name");long time=item.getLong("time");
                if(!snapshot.id.equals(p.id)||snapshot.size!=p.size||name.trim().isEmpty()||name.length()>100||time<0)throw new IOException("Invalid checkpoint.");
                checkpoints.add(new Checkpoint(snapshot,name,item.getBoolean("pinned"),item.getBoolean("beforeRestore"),time));
            }
            projects.add(new Project(p,checkpoints));
        }return projects;
    }
    interface CopyWriter { void write(Puzzle puzzle) throws Exception; }
    interface CopyRemover { void remove(String id) throws Exception; }
    static void restore(List<Project> projects,ProjectStore store,PuzzleHistory history)throws Exception{
        restore(projects,store::saveCopy,store::deleteCopy,history);
    }
    static void restore(List<Project> projects,CopyWriter writer,CopyRemover remover,PuzzleHistory history)throws Exception{
        List<String> written=new ArrayList<>();
        try{
            for(Project item:projects){
                Puzzle p=item.puzzle.copy();p.id=UUID.randomUUID().toString();
                // Write only fresh IDs; never modify the current selection or an existing puzzle.
                writer.write(p);written.add(p.id);
                for(int k=item.checkpoints.size()-1;k>=0;k--){
                    Checkpoint c=item.checkpoints.get(k);Puzzle copy=c.puzzle.copy();copy.id=p.id;
                    history.importCheckpoint(copy,c.name,c.pinned,c.beforeRestore,c.time);
                }
            }
        }catch(Exception e){
            for(String id:written)try{remover.remove(id);history.deleteCopiedHistory(id);}catch(Exception cleanup){e.addSuppressed(cleanup);}
            throw e;
        }
    }
}
