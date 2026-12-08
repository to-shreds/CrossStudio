package com.jon.crosswordstudio;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONObject;

public final class HistoryTest {
    private static int checks;
    private static void check(boolean test, String detail) { if (!test) throw new AssertionError(detail); checks++; }
    private interface Work { void run() throws Exception; }
    private static void rejects(Work work, String detail) throws Exception {
        try { work.run(); } catch (java.io.IOException expected) { checks++; return; }
        throw new AssertionError(detail);
    }
    private static Puzzle example(int size) {
        Puzzle p=new Puzzle(size);
        p.targetDay="Thursday";p.difficulty="Hard";p.fileSurname="de Winter";p.title="Winter puzzle";p.author="Example";p.email="a@example.invalid";p.address="1 Example Road";
        p.blocks[4]=true;p.circles[0]=true;p.setManualToken(0,"STAR");p.setManualToken(1,"T");
        p.themeWords.add(new Puzzle.ThemeWord("[STAR]T",true));
        p.notes="Constructor notes";p.themeDescription="Winter";p.publicationProfile="nyt";
        p.revealerPosition="center";p.themesAcrossOnly=false;p.themeSymmetry=true;p.aiAssisted=true;p.themeless=true;
        p.familiarOnly=false;p.minScore=40;p.rejected.add("ESNE");p.symmetry=false;p.selected=1;p.across=false;
        Puzzle.Clue clue=new Puzzle.Clue("Author draft","OLD");clue.source="Reference";
        p.clues.put("retained-geometry",clue);p.importedIpuz="{\"custom\":true}";
        return p;
    }
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory("crossstudio-history").toFile();
        AtomicLong now=new AtomicLong(100000);
        PuzzleHistory h=new PuzzleHistory(root,now::get);
        for(int size:new int[]{15,21}) {
            for(int min:PuzzleHistory.INTERVALS) {
                Puzzle p=example(size);
                h.automatic(p,0,10);check(h.list(p.id).isEmpty(),"off");
                h.automatic(p,min,10);check(h.list(p.id).size()==1,"initial snapshot");
                p.notes="Changed";now.addAndGet(min*60000L-1);
                check(h.automatic(p,min,10)==1 && h.list(p.id).size()==1,"interval boundary");
                now.incrementAndGet();h.automatic(p,min,10);check(h.list(p.id).size()==2,"due without another edit");
                now.addAndGet(min*60000L);p.selected=3;p.modified++;
                h.automatic(p,min,10);check(h.list(p.id).size()==2,"ignore cursor and timestamps");
                p.notes="No automatic capture";h.automatic(p,0,10);check(h.list(p.id).size()==2,"off preserves existing history");
            }
            Puzzle p=example(size);
            JSONObject before=ProjectStore.encode(p);
            h.checkpoint(p,"First draft",true,false,2);
            PuzzleHistory.Item pinned=h.list(p.id).get(0);
            check(pinned.pinned && pinned.label().equals("First draft"),"name and pin");
            p.title="After";p.notes="Revision";p.blocks[4]=false;p.setManualToken(0,"X");p.clues.clear();p.themeWords.clear();p.circles[0]=false;
            for(int i=0;i<5;i++){p.notes="revision "+i;now.addAndGet(3);h.checkpoint(p,"Draft "+i,false,false,2);}
            check(h.list(p.id).size()==3,"bounded ordinary retention, pins survive");
            JSONObject current=ProjectStore.encode(p);
            Puzzle restored=h.prepareRestore(p,pinned,2);
            check(before.similar(ProjectStore.encode(restored)),"all project fields recovered for "+size);
            check(restored.suggestion==null,"old suggestions never visible on decode");
            PuzzleHistory reopened=new PuzzleHistory(root,now::get);
            List<PuzzleHistory.Item> list=reopened.list(p.id);
            check(list.get(0).label().equals("Before restore"),"backup survives process restart");
            check(ProjectStore.encode(reopened.preview(p.id,list.get(0))).similar(current),"reversal preserves the entire displaced project");
            now.addAndGet(500000);reopened.automatic(restored,1,1);reopened.trim(p.id,1);
            check(reopened.list(p.id).size()==3,"reserved rollback and pinned history survive trimming");
            Puzzle other=example(size);check(reopened.list(other.id).isEmpty(),"projects isolated");
            rejects(()->reopened.preview(other.id,pinned),"cross-puzzle read");
            Files.write(new File(pinned.file.getParentFile(),"pending-interrupted.tmp").toPath(),new byte[]{0,1});
            check(reopened.list(p.id).size()==3,"partial writes ignored after restart");
            byte[] good=Files.readAllBytes(pinned.file.toPath());good[good.length-2]^=1;Files.write(pinned.file.toPath(),good);
            rejects(()->reopened.prepareRestore(p,pinned,2),"checksum corruption");
            check(ProjectStore.encode(p).similar(current),"failed restore leaves live puzzle untouched");
            PuzzleHistory.Item another=reopened.list(p.id).get(0);reopened.pin(p.id,another,true,1);
            check(reopened.list(p.id).get(0).pinned,"pin survives reopen");
            reopened.pin(p.id,reopened.list(p.id).get(0),false,1);check(!reopened.list(p.id).get(0).pinned,"unpin");
        }
        Puzzle invalid=new Puzzle(15);invalid.id="../invalid";rejects(()->h.list(invalid.id),"unsafe id");
        System.out.println("PASS: "+checks+" history checks including intervals, retention, rollback, interrupted writes and project isolation.");
    }
}
