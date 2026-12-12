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
        return new Autoclue.Draft(p,only,day,mode,fallback,replace ? Autoclue.Scope.ALL : only!=null ? Autoclue.Scope.GENERATED : Autoclue.Scope.EMPTY,replace,new Random(31));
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
        Puzzle typed=reopened.copy(); Puzzle.Clue original=typed.clue(edited);
        typed.setClue(edited,original.text+"!",original.answer);
        typed.setClue(edited,original.text,original.answer);
        typed=ProjectStore.decode(ProjectStore.encode(typed));
        check(!typed.clue(edited).autoclued(),"retyped wording stays manual after reopen");
        Autoclue.Draft generated=new Autoclue.Draft(typed,null,1,Autoclue.Mode.MOST,true,Autoclue.Scope.GENERATED,false,new Random(1));
        finish(generated,other);
        for(Autoclue.Pick selectedPick:generated.picks) check(!selectedPick.key.equals(edited.key()) && !selectedPick.key.equals(authored.key()),"generated scope preserves manual and changed-answer clues");
        Autoclue.Draft guarded=new Autoclue.Draft(typed,authored.key(),1,Autoclue.Mode.MOST,true,Autoclue.Scope.ALL,false,new Random(1));
        finish(guarded,other); check(guarded.preserved==1,"all scope alone cannot replace changed-answer draft");
        Autoclue.Draft stale=plan(p,null,1,Autoclue.Mode.RANDOM,true,true);finish(stale,other);
        check(!stale.matches(grid(size)),"puzzle switch"); p.setManualToken(size*2+2," "); check(!stale.apply(p,new EditHistory()),"stale edit refused");
        Autoclue.Draft partial=plan(p,null,1,Autoclue.Mode.RANDOM,false,true);finish(partial,a->null);
        check(partial.incomplete==2 && partial.unavailable==4&&partial.picks.isEmpty(),"partial grid with empty cache");
        Autoclue.Draft cancelled=plan(p,null,1,Autoclue.Mode.RANDOM,true,true); cancelled.cancel(); check(!cancelled.step(a->{throw new AssertionError("cancelled cache access");}) && !cancelled.apply(p,new EditHistory()),"cancel");
    }
    static Puzzle complete(String root,String id) throws Exception {
        byte[] raw=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(root,"fixtures","layout-catalog.json"));
        JSONArray layouts=new JSONObject(new String(raw,java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("templates");
        for(int n=0;n<layouts.length();n++) {
            JSONObject item=layouts.getJSONObject(n);
            if(!id.equals(item.getString("id"))) continue;
            Puzzle p=new Puzzle(item.getInt("size")); JSONArray rows=item.getJSONArray("referenceSolutionRows");
            for(int y=0;y<p.size;y++) for(int x=0;x<p.size;x++) {
                int cell=y*p.size+x; char letter=rows.getString(y).charAt(x);
                p.blocks[cell]=letter=='#'; if(!p.blocks[cell]) p.setManualToken(cell,String.valueOf(letter));
            }
            p.selectFirstOpen(); check(p.complete(),"checked complete fixture"); return p;
        }
        throw new AssertionError(id);
    }
    static final class ControlledSource implements ReferenceLookup.Transport {
        long now; int open,maxOpen,cancelled;
        final LinkedHashMap<String,ReferenceLookup.Receiver> pending=new LinkedHashMap<>();
        final List<String> answers=new ArrayList<>(); final List<Long> times=new ArrayList<>();
        final Map<String,Integer> numbers=new HashMap<>();
        final ReferenceLookup lookup;
        ControlledSource(boolean permitsPuzzle) {
            lookup=new ReferenceLookup(()->now,this,channel->false,3,12,permitsPuzzle);
        }
        public ReferenceLookup.Cancelable fetch(String url,ReferenceLookup.Receiver receiver) {
            String answer=ReferenceLookup.answerOf(url);
            check(ReferenceLookup.url(answer).equals(url),"only one answer in request");
            check(!pending.containsKey(answer),"no duplicate in-flight request");
            open++; maxOpen=Math.max(open,maxOpen);
            check(open<=ReferenceLookup.MAX_BATCH_IN_FLIGHT,"bounded requests");
            answers.add(answer); times.add(now); numbers.put(answer,answers.size()); pending.put(answer,receiver);
            return ()->{ if(pending.remove(answer)!=null) {cancelled++;open--;} };
        }
        String first() { return pending.keySet().iterator().next(); }
        void reply(String answer) {
            ReferenceLookup.Receiver receiver=pending.remove(answer);open--;
            int n=numbers.get(answer);
            receiver.rows(Arrays.asList(row("Synthetic reference number "+n,5,n%2==0?3:2,true),row("Alternate wording number "+n,2,2,true)));
        }
        void reply() { reply(first()); }
        void replyAll() {
            List<String> keys=new ArrayList<>(pending.keySet()); Collections.reverse(keys);
            for(String answer:keys) reply(answer);
        }
        void fail(String answer,int status,long retryAfter) {
            ReferenceLookup.Receiver receiver=pending.remove(answer);open--;receiver.failed(status,retryAfter);
        }
        void nextBatch(AutoclueRetrieval run) {
            int ticks=0;
            while(pending.isEmpty()) {
                long wait=run.advance();check(wait>=0 && ++ticks<500,"next batch starts");
                now+=Math.max(1,wait);
            }
        }
        void finish(AutoclueRetrieval run) {
            int ticks=0;long wait;
            while((wait=run.advance())>=0) {
                check(++ticks<5000,"retrieval terminates");
                now+=Math.max(1,wait);replyAll();
            }
        }
    }
    static void emptyCache(String root,String id,int entries) throws Exception {
        Puzzle p=complete(root,id);check(p.entries().size()==entries && p.clues.isEmpty(),"empty historical and authored clues");
        ControlledSource net=new ControlledSource(true);check(net.lookup.cachedAnswers()==0,"cold source");
        Autoclue.Draft d=plan(p,null,3,Autoclue.Mode.MOST,true,false);
        AutoclueRetrieval run=new AutoclueRetrieval(d,net.lookup);
        check(run.advance()>=0 && !net.pending.isEmpty() && d.picks.isEmpty(),"retrieval in progress before first response");
        net.finish(run);
        Set<String> unique=new LinkedHashSet<>();for(Puzzle.Entry e:p.entries())unique.add(p.displayedWord(e));
        check(net.answers.equals(new ArrayList<>(unique)) && net.maxOpen==10,"exactly the distinct complete answers were sent");
        check(net.times.get(9).equals(net.times.get(0)) && net.now<10000,"ten requests admitted immediately and cold batch is not artificially paced");
        check(d.exact>0 && d.nearby>0 && d.picks.size()==entries && p.clues.isEmpty(),"populated empty-cache preview "+d.counts());
        EditHistory edits=new EditHistory();check(d.apply(p,edits)&&edits.undoSteps()==1,"single batch");
        Puzzle reopened=ProjectStore.decode(ProjectStore.encode(p));
        for(Autoclue.Pick pick:d.picks)check(reopened.clues.get(pick.key).historical()&&reopened.clues.get(pick.key).historyDay==pick.row.day(),"restored provenance");
        edits.restore(p,false);check(p.clues.isEmpty(),"batch undo");edits.restore(p,true);check(p.clues.size()==entries,"batch redo");
        System.out.println("Controlled empty-cache "+id+": "+d.counts()+", "+net.answers.size()+" distinct requests");
    }
    static void retrievalFailures(String root) throws Exception {
        Puzzle p=complete(root,"original-15-1"); Puzzle.Entry first=p.entries().get(0),second=p.entries().get(1);
        ControlledSource restricted=new ControlledSource(false);
        Autoclue.Draft offline=plan(p,null,2,Autoclue.Mode.MOST,true,false);
        restricted.finish(new AutoclueRetrieval(offline,restricted.lookup));
        check(offline.notFetched==70 && offline.sourceFailures==0 && offline.counts().contains("70 unavailable") && restricted.answers.isEmpty(),"source permission preserved");
        Autoclue.Draft one=plan(p,first.key(),2,Autoclue.Mode.MOST,true,false);
        restricted.finish(new AutoclueRetrieval(one,restricted.lookup));
        check(one.exact==1 && restricted.answers.size()==1 && restricted.maxOpen==1,"single answer lookup");

        ControlledSource net=new ControlledSource(true);
        net.lookup.request("history",p.displayedWord(first),false,null);net.reply();
        p.setClue(second,"My saved clue",p.displayedWord(second));
        Autoclue.Draft d=plan(p,null,2,Autoclue.Mode.MOST,true,false);
        AutoclueRetrieval run=new AutoclueRetrieval(d,net.lookup);
        run.advance();
        check(d.preserved==1 && d.picks.size()==1 && net.answers.size()==11,"kept and cached answers skipped");
        net.fail(net.first(),429,1200000);net.replyAll();net.finish(run);
        check(d.sourceFailures==1 && d.lookupPaused && d.picks.size()==10 && net.answers.size()==11 && net.lookup.pausedFor()>=1199000,"long Retry-After stops further work and preserves batch successes");
        Autoclue.Draft paused=plan(p,null,2,Autoclue.Mode.MOST,true,false);
        net.finish(new AutoclueRetrieval(paused,net.lookup));
        check(paused.lookupPaused && paused.sourceFailures==0 && paused.notFetched>0 && net.answers.size()==11,"shared service hold distinguishes unattempted answers");

        ControlledSource slow=new ControlledSource(true);
        d=plan(p,null,2,Autoclue.Mode.MOST,true,false);run=new AutoclueRetrieval(d,slow.lookup);
        run.advance();check(slow.pending.size()==10,"initial ten");
        String retry=slow.first();slow.fail(retry,503,2000);slow.replyAll();long firstFailure=slow.now;
        slow.nextBatch(run);
        check(slow.pending.size()==5 && slow.pending.containsKey(retry) && slow.now-firstFailure>=2000,"retry only the missed answer in a smaller batch after Retry-After");
        slow.fail(retry,0,0);slow.replyAll();long secondFailure=slow.now;
        slow.nextBatch(run);
        check(slow.pending.size()==2 && slow.pending.containsKey(retry) && slow.now-secondFailure>=3000,"second retry slows to two");
        slow.replyAll();slow.finish(run);
        check(d.picks.size()==69 && d.sourceFailures==0 && !d.lookupPaused && Collections.frequency(slow.answers,retry)==3 && p.clues.size()==1,"retry recovery keeps successful answers and authored wording");
        check(new HashSet<>(slow.answers).size()+2==slow.answers.size(),"successful histories never fetched again");

        ControlledSource noNet=new ControlledSource(true);
        d=plan(p,null,2,Autoclue.Mode.MOST,true,false);run=new AutoclueRetrieval(d,noNet.lookup);
        for(int width:new int[]{10,5,2}) {
            noNet.nextBatch(run);check(noNet.pending.size()==width,"bounded retry width "+width);
            for(String answer:new ArrayList<>(noNet.pending.keySet())) noNet.fail(answer,0,0);
        }
        noNet.finish(run);
        check(d.sourceFailures==10 && d.lookupPaused && noNet.answers.size()==17 && p.clues.size()==1,"outage stops after two retry rounds without touching authored work");

        ControlledSource denial=new ControlledSource(true);
        d=plan(p,null,2,Autoclue.Mode.MOST,true,false);run=new AutoclueRetrieval(d,denial.lookup);
        run.advance();denial.fail(denial.first(),403,0);denial.replyAll();denial.finish(run);
        check(d.lookupPaused && denial.answers.size()==10 && d.picks.size()==9,"access denial stops rather than retrying");

        ControlledSource cancel=new ControlledSource(true);
        d=plan(p,null,2,Autoclue.Mode.MOST,true,false);run=new AutoclueRetrieval(d,cancel.lookup);run.advance();
        ReferenceLookup.Receiver late=cancel.pending.values().iterator().next();run.cancel();
        late.rows(Collections.singletonList(row("Too late",1,2,true)));
        check(run.advance()<0 && cancel.cancelled==10 && cancel.open==0 && d.picks.isEmpty() && !d.apply(p,new EditHistory()),"cancel all in-flight requests and ignore late completion");
        Autoclue.Draft resumed=plan(p,null,2,Autoclue.Mode.MOST,true,false);
        cancel.finish(new AutoclueRetrieval(resumed,cancel.lookup));
        check(resumed.picks.size()==69 && cancel.maxOpen==10,"new preview works after cancellation");

        Puzzle duplicates=grid(15);ControlledSource repeated=new ControlledSource(true);
        d=plan(duplicates,null,2,Autoclue.Mode.MOST,true,false);
        repeated.finish(new AutoclueRetrieval(d,repeated.lookup));
        check(repeated.answers.size()==3 && duplicates.entries().size()==6,"repeated answers deduplicated");
        ControlledSource none=new ControlledSource(true);d=plan(p,first.key(),2,Autoclue.Mode.MOST,false,false);
        run=new AutoclueRetrieval(d,none.lookup);run.advance();
        String key=none.first();ReferenceLookup.Receiver receiver=none.pending.remove(key);none.open--;receiver.rows(Collections.emptyList());none.finish(run);
        check(d.counts().contains("1 unavailable") && d.notFetched==0 && d.sourceFailures==0,"empty successful history differs from failure");
    }
    static void localFile(String root,String id,int count) throws Exception {
        Puzzle p=complete(root,id);Autoclue.Draft d=plan(p,null,2,Autoclue.Mode.MOST,true,false);
        java.nio.file.Path file=java.nio.file.Paths.get(root,"build/autoclue-fixtures/AutoclueCheck.cluedata");
        int[] opens={0};GinsbergClueFile.Opener source=()->{opens[0]++;return java.nio.file.Files.newInputStream(file);};
        Map<String,List<ReferenceTools.ClueRow>> rows=GinsbergClueFile.read(source,d.neededAnswers(),null);
        finish(d,rows::get);check(opens[0]==2 && d.exact>0 && d.nearby>0 && d.picks.size()==count,"cold local file "+id+" "+d.counts());
        for(Autoclue.Pick pick:d.picks) check(pick.row.uses==3 && pick.row.year==2021 && pick.row.nyt && pick.row.text.startsWith("Controlled"),"real aggregation, provenance and theme exclusion");
        EditHistory history=new EditHistory();check(d.apply(p,history),"local batch applies");
        Puzzle reopened=ProjectStore.decode(ProjectStore.encode(p));
        check(reopened.clues.size()==count && reopened.clues.values().stream().allMatch(Puzzle.Clue::historical),"offline batch persists");
        Autoclue.Draft allKept=plan(reopened,null,2,Autoclue.Mode.MOST,true,false);
        GinsbergClueFile.read(source,allKept.neededAnswers(),null);check(opens[0]==2,"all clues kept: no file access");
        Autoclue.Draft single=plan(reopened,d.picks.get(0).key,2,Autoclue.Mode.MOST,true,false);
        Map<String,List<ReferenceTools.ClueRow>> one=GinsbergClueFile.read(source,single.neededAnswers(),null);finish(single,one::get);
        check(one.size()==1 && single.picks.size()==1 && single.picks.get(0).row.text.startsWith("Alternate"),"cold single local reroll");
        history.restore(p,false);check(p.clues.isEmpty(),"offline batch undo");history.restore(p,true);check(p.clues.size()==count,"offline batch redo");
        System.out.println("Offline clue-file "+id+": "+d.counts());
        byte[] good=java.nio.file.Files.readAllBytes(file);
        for(int n:new int[]{1,6,good.length-1}) {
            try { GinsbergClueFile.read(()->new java.io.ByteArrayInputStream(good,0,n),d.neededAnswers(),null);throw new AssertionError("truncated file accepted"); }
            catch(java.io.IOException expected) { check(true,"truncated data rejected before Apply"); }
        }
        Thread.currentThread().interrupt();
        try { GinsbergClueFile.read(source,d.neededAnswers(),null);throw new AssertionError("cancelled read continued"); }
        catch(java.io.InterruptedIOException expected) { check(true,"file cancellation"); }
        finally {Thread.interrupted();}
    }
    static void unsignedFileFields(String root) throws Exception {
        java.nio.file.Path file=java.nio.file.Paths.get(root,"build/autoclue-fixtures/UnsignedFields.cluedata");
        Map<String,List<ReferenceTools.ClueRow>> rows=GinsbergClueFile.read(
                ()->java.nio.file.Files.newInputStream(file),Collections.singleton("APPLE"),null);
        List<ReferenceTools.ClueRow> clues=rows.get("APPLE");
        check(clues!=null && clues.size()==3,"all unsigned source rows survive");
        check(clues.stream().anyMatch(row->row.uses==65535 && row.day()==0),"upper frequency boundary stays Monday");
        check(clues.stream().anyMatch(row->row.uses==10000 && row.day()==5),"high aggregate difficulty stays Saturday");
        check(clues.stream().anyMatch(row->row.uses==360000000 && row.day()==5),"combined difficulty can exceed a signed integer");
    }
    public static void main(String[] args) throws Exception {
        difficulty(); selection(); workflow(15); workflow(21);
        emptyCache(args[0],"original-15-1",70); emptyCache(args[0],"original-21-4",144); retrievalFailures(args[0]);
        localFile(args[0],"original-15-1",70);localFile(args[0],"original-21-4",144);unsignedFileFields(args[0]);
        System.out.println("PASS AutoclueTest: "+checks+" checks of weekday math, safety, diversity, privacy, provenance and reversible selection.");
    }
}
