package com.jon.crosswordstudio;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

public final class ProjectBackupTest {
    static int checks;
    static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    interface Work{void run()throws Exception;}
    static void rejects(Work w,String label)throws Exception{
        try{w.run();}catch(Exception expected){checks++;return;}throw new AssertionError(label);
    }
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("native-backup-test").toFile();
        PuzzleHistory history=new PuzzleHistory(dir,()->1000L);
        List<Puzzle> puzzles=new ArrayList<>();
        for(int size:new int[]{5,9,11,15,21}){
            Puzzle p=new Puzzle(size);p.title="Puzzle "+size;p.setManualToken(0,"STAR");p.circles[0]=true;
            Puzzle.Entry e=p.entries().get(0);p.setClue(e,"Authored draft",p.displayedWord(e));
            history.checkpoint(p,"First draft",true,false,10);
            p.setManualToken(1,"A");history.importCheckpoint(p,"Second draft",false,true,2000L);
            puzzles.add(p);
        }
        byte[] bytes=ProjectBackup.encode(puzzles,history);
        List<ProjectBackup.Project> decoded=ProjectBackup.decode(bytes);
        check(decoded.size()==5,"All supported dimensions included");
        for(int i=0;i<5;i++){
            ProjectBackup.Project x=decoded.get(i);
            check(ProjectStore.encode(x.puzzle).similar(ProjectStore.encode(puzzles.get(i))),"Full saved project roundtrip");
            check(x.checkpoints.size()==2 && x.checkpoints.get(0).time==2000 && x.checkpoints.get(0).beforeRestore && x.checkpoints.get(1).pinned,"Checkpoint metadata roundtrip");
            check(x.checkpoints.get(1).puzzle.fixedToken(0).equals("STAR") && x.checkpoints.get(1).puzzle.fixedToken(1).equals(" "),"Pinned draft preserved");
        }
        Map<String,Puzzle> written=new LinkedHashMap<>();
        for(Puzzle p:puzzles)written.put(p.id,p.copy());
        ProjectBackup.restore(decoded,p->{if(written.putIfAbsent(p.id,p)!=null)throw new IOException("collision");},written::remove,history);
        check(written.size()==10,"Restore creates five copies without replacing originals");
        for(Puzzle p:puzzles)check(ProjectStore.encode(p).similar(ProjectStore.encode(written.get(p.id))),"Original unchanged");
        for(Puzzle p:written.values())if(puzzles.stream().noneMatch(x->x.id.equals(p.id))){
            List<PuzzleHistory.Item> items=history.list(p.id);
            check(items.size()==2 && items.get(1).pinned && items.get(0).time()==2000,"Copied history belongs to new ID");
            check(history.preview(p.id,items.get(1)).id.equals(p.id),"Checkpoint internal identifier remapped");
        }
        Set<String> originalIds=new HashSet<>(written.keySet());
        int[] n={0};
        rejects(()->ProjectBackup.restore(decoded,p->{if(++n[0]==2)throw new IOException("simulated save failure");written.put(p.id,p);},written::remove,history),"Failed restore");
        check(written.keySet().equals(originalIds),"Rollback removes only this operation's copies");
        JSONObject bad=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
        bad.getJSONArray("projects").getJSONObject(0).put("sha256","wrong");
        rejects(()->ProjectBackup.decode(bad.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),"Corrupted backup refused");
        JSONObject duplicate=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
        JSONArray arr=duplicate.getJSONArray("projects");arr.put(arr.getJSONObject(0));
        rejects(()->ProjectBackup.decode(duplicate.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),"Duplicate source IDs refused");
        System.out.println("PASS ProjectBackupTest: "+checks+" checks");
    }
}
