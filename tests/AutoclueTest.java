package com.jon.crosswordstudio;

import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

public final class AutoclueTest {
    static int checks;
    static void check(boolean ok,String message) { checks++; if (!ok) throw new AssertionError(message); }
    static ReferenceTools.ClueRow row(String text,int uses,double average,boolean nyt) {
        return new ReferenceTools.ClueRow(text,nyt,2024,uses,(average+1)*uses);
    }
    static Autoclue.Draft plan(Puzzle p,String only,int day,Autoclue.Mode mode,boolean fallback,boolean replace) {
        return new Autoclue.Draft(p,only,day,mode,fallback,replace,new Random(31));
    }
    static void finish(Autoclue.Draft draft, Autoclue.Cache cache) { while(draft.step(cache)) { } }
    static void difficulty() throws Exception {
        String json="[{\"c\":\"Fruit\",\"n\":true,\"d\":15,\"f\":6,\"y\":2018},{\"c\":\"Older row\",\"n\":false,\"f\":2,\"y\":1994}]";
        List<ReferenceTools.ClueRow> parsed=ReferenceTools.parse(json);
        check(parsed.get(0).weekday().equals("Wed"),"half-step rounding");
        check(parsed.get(1).day()==-1,"missing aggregate remains unknown");
        for(int i=0;i<6;i++) {
            ReferenceTools.ClueRow r=row("Example",4,i,true);
            check(r.day()==i && r.weekday().equals(Autoclue.DAYS[i]),"exact bucket "+i);
            check(ReferenceText.meta(r,true,0).contains(r.weekday())&&ReferenceText.spoken(r,0).contains("estimated "+r.weekday()),"display and spoken label");
        }
        for(double v:new double[]{-1,5.5,9,Double.NaN,Double.POSITIVE_INFINITY})
            check(row("Out of range",2,v,true).day()==-1,"invalid average "+v);
        check(row("Zero count",0,2,true).day()==-1,"zero count");
        check(Autoclue.target("Thursday")==3 && Autoclue.target("Sunday")==-1,"Sunday requires a choice");
        ReferenceTools.ClueRow old=parsed.get(1);
        check(ReferenceText.meta(old,true,0).equals("Other · 1994 · ×2"),"existing year, count, and source");
    }
    static void selection() {
        List<ReferenceTools.ClueRow> rows=Arrays.asList(row("Fruit in a lunchbox",20,2,true),row("Orchard yield",2,2.04,true),
            row("Teacher's gift",9,2.45,true),row("Not marked",50,2,false),row("Green apple",100,2,true),
            row("See 4-Down",80,2,true),row("Letters in shaded squares",90,2,true),row("Already used",90,2,true),row("Earlier fruit",30,0,true),row("Unknown",50,9,true));
        Set<String> used=Collections.singleton("already used");
        check(Autoclue.choose(rows,"APPLE",2,Autoclue.Mode.MOST,false,used,new Random(8)).uses==20,"most used safe exact");
        check(Autoclue.choose(rows,"APPLE",2,Autoclue.Mode.LEAST,false,used,new Random(8)).uses==2,"least used safe exact");
        Set<String> balanced=new HashSet<>(),any=new HashSet<>();
        for(int i=0;i<100;i++) {
            ReferenceTools.ClueRow a=Autoclue.choose(rows,"APPLE",2,Autoclue.Mode.BALANCED,false,used,new Random(i));
            check(a.day()==2 && a.nyt && !a.text.contains("Down"),"safe balanced draw");
            check(a==Autoclue.choose(rows,"APPLE",2,Autoclue.Mode.BALANCED,false,used,new Random(i)),"seed reproducibility");
            balanced.add(a.text); any.add(Autoclue.choose(rows,"APPLE",2,Autoclue.Mode.RANDOM,false,used,new Random(i)).text);
        }
        check(balanced.size()==2 && any.size()==3,"real diversity among strong vs all matching candidates");
        for(Autoclue.Mode mode:Autoclue.Mode.values()) {
            check(Autoclue.choose(rows,"APPLE",3,mode,false,used,new Random(1))==null,"fallback off");
            check(Autoclue.choose(rows,"APPLE",3,mode,true,used,new Random(1)).day()==2,"nearest known NYT");
        }
    }
    static Puzzle grid(int size) {
        Puzzle p=new Puzzle(size); Arrays.fill(p.blocks,true); String[] rows={"CAT","ARE","TEN"};
        for(int y=0;y<3;y++) for(int x=0;x<3;x++){int i=y*size+x;p.blocks[i]=false;p.setManualToken(i,rows[y].substring(x,x+1));}
        p.selectFirstOpen(); return p;
    }
    static void workflow(int size) throws Exception {
        Puzzle p=grid(size); List<Puzzle.Entry> entries=p.entries(); Puzzle.Entry authored=entries.get(0);
        p.setClue(authored,"My retained draft","OLD"); p.clue(authored).source="My notebook"; p.lock(authored);
        String[] cells=p.shownCells(), locks=p.lockedTokens();
        Set<String> requests=new HashSet<>();
        Autoclue.Cache cache=answer->{check(requests.add(answer),"cache read deduplicated: "+answer);
            return Arrays.asList(row("Shared wording",2,1,true),row("Hint for "+answer.length()+" letters "+(int)answer.charAt(0),3,answer.equals("TEN")?2:1,true));};
        Autoclue.Draft d=plan(p,null,1,Autoclue.Mode.MOST,true,false); finish(d,cache);
        check(d.exact>0&&d.nearby>0&&d.preserved==1&&d.unavailable>0,"exact, nearest, duplicate and retained counts "+d.counts());
        Set<String> selected=new HashSet<>(); for(Autoclue.Pick pick:d.picks) selected.add(pick.row.text);
        check(d.picks.size()==selected.size(),"unique wording");
        check(p.clues.size()==1,"preview leaves puzzle intact");
        EditHistory edits=new EditHistory(); check(d.apply(p,edits) && edits.undoSteps()==1 && !d.apply(p,edits),"one reversible Apply");
        check(Arrays.equals(cells,p.shownCells())&&Arrays.equals(locks,p.lockedTokens()),"answers and locks preserved");
        Puzzle reopened=ProjectStore.decode(ProjectStore.encode(p));
        check(reopened.clue(authored).source.equals("My notebook")&&reopened.clueNeedsReview(authored),"retained author source and stale signature");
        Autoclue.Pick pick=d.picks.get(0); check(reopened.clues.get(pick.key).historical() && reopened.clues.get(pick.key).historyDay==pick.row.day(),"historical provenance persisted");
        Puzzle exportable=reopened.copy();
        exportable.setClue(authored,exportable.clue(authored).text,exportable.displayedWord(authored));
        check(ProjectStore.importFile(ProjectStore.ipuz(exportable)).clues.get(pick.key).historical(),"embedded IPUZ retains historical source");
        JSONObject external=ProjectStore.ipuz(exportable);
        external.getJSONArray("solution").getJSONArray(0).put(0,"Z");
        check(ProjectStore.importFile(external).clues.get(pick.key).historical(),"external grid edit retains historical provenance");
        java.io.File store=java.nio.file.Files.createTempDirectory("crossstudio-history-").toFile();
        PuzzleHistory history=new PuzzleHistory(store,System::currentTimeMillis);
        history.checkpoint(reopened,"Clued draft",true,false,5);
        PuzzleHistory.Item checkpoint=history.list(reopened.id).get(0);
        Puzzle changed=reopened.copy(); changed.clues.clear();
        Puzzle restored=history.prepareRestore(changed,checkpoint,5);
        check(restored.clues.get(pick.key).historical() && restored.clueNeedsReview(authored),"restore from pinned history");
        check(SubmissionProfiles.preflight(SubmissionBridge.fromPuzzle(reopened),SubmissionProfiles.Publisher.NYT).errors.toString().contains("historical clue"),"submission preflight");
        Puzzle.Entry edited=null; for(Puzzle.Entry e:entries) if(e.key().equals(pick.key)) edited=e;
        p.setClue(edited,"Independently written wording",p.displayedWord(edited));
        edits.restore(p,false); check(p.clues.size()==2 && p.clue(edited).text.startsWith("Independently"),"undo protects later manual work");
        edits.restore(p,true); check(p.clues.size()==1+d.picks.size() && p.clue(edited).text.startsWith("Independently"),"redo preserves authoring");
        Autoclue.Draft protect=plan(reopened,authored.key(),1,Autoclue.Mode.RANDOM,true,false); finish(protect,a->Collections.emptyList());
        check(protect.preserved==1&&protect.picks.isEmpty(),"new clue protects authored entry");
        Autoclue.Cache other=a->Collections.singletonList(row("Different wording",9,1,true));
        Autoclue.Draft reroll=plan(reopened,pick.key,1,Autoclue.Mode.MOST,false,false); finish(reroll,other);
        check(reroll.picks.size()==1 && reroll.apply(reopened,new EditHistory()),"one generated clue can reroll");
        check(reopened.clue(authored).text.equals("My retained draft"),"reroll leaves authored clue");
        Autoclue.Draft replace=plan(reopened,authored.key(),1,Autoclue.Mode.MOST,false,true); finish(replace,a->Collections.singletonList(row("Another option",2,1,true)));
        EditHistory replaced=new EditHistory();check(replace.apply(reopened,replaced),"explicit replacement");
        replaced.restore(reopened,false);check(reopened.clue(authored).answer.equals("OLD") && reopened.clueNeedsReview(authored),"replacement undo restores review signature");
        Autoclue.Draft stale=plan(p,null,1,Autoclue.Mode.RANDOM,true,true);finish(stale,other);
        check(!stale.matches(grid(size)),"puzzle switch"); p.setManualToken(size*2+2," "); check(!stale.apply(p,new EditHistory()),"stale edit refused");
        Autoclue.Draft partial=plan(p,null,1,Autoclue.Mode.RANDOM,false,true);finish(partial,a->null);
        check(partial.incomplete==2 && partial.unavailable==4&&partial.picks.isEmpty(),"partial grid with empty cache");
        Autoclue.Draft cancelled=plan(p,null,1,Autoclue.Mode.RANDOM,true,true); cancelled.cancel(); check(!cancelled.step(a->{throw new AssertionError("cancelled cache access");}) && !cancelled.apply(p,new EditHistory()),"cancel");
    }
    public static void main(String[] args) throws Exception {
        difficulty(); selection(); workflow(15); workflow(21);
        System.out.println("PASS AutoclueTest: "+checks+" checks of weekday math, safety, diversity, privacy, provenance and reversible selection.");
    }
}
