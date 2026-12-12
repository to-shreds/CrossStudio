package com.jon.crosswordstudio;

import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/** A finite dictionary with two known completions. The oracle enumerates the two grids without calling the solver. */
public final class LocalConstructionCheck {
    private static final String[] ROWS = {"ABCDEF", "GHIJKL", "MNOPQR"};
    private static int checks, revision;
    private static V8Runtime runtime;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
    private static Puzzle board(int size) {
        Puzzle p = new Puzzle(size);
        Arrays.fill(p.blocks, true);
        for (int y=0; y<3; y++) for (int x=0; x<6; x++) p.blocks[y*size+x] = false;
        p.selectFirstOpen(); p.curated = false; p.familiarOnly = false;
        return p;
    }
    private static String[] witness(Puzzle p, boolean improved) {
        String[] out = p.cells();
        for (int y=0; y<3; y++) for (int x=0; x<6; x++) out[y*p.size+x] = ROWS[y].substring(x,x+1);
        if (improved) out[0] = "S";
        return out;
    }
    private static JSONObject call(JSONObject request) throws Exception {
        JSONObject answer = new JSONObject(runtime.getExecutor("CrosswordEngine.command(" + JSONObject.quote(request.toString()) + ")").executeString());
        check(answer.optBoolean("ok"), request.optString("op")+": "+answer.optString("error"));
        return answer;
    }
    private static JSONObject run(JSONObject spec, String op, String step) throws Exception {
        JSONObject result = call(spec.put("op",op).put("revision",++revision).put("seed",11));
        long until = System.nanoTime()+8000000000L;
        while (result.optBoolean("searching") && System.nanoTime()<until)
            result = call(new JSONObject().put("op",step).put("revision",revision).put("budgetMs",18));
        check(!result.optBoolean("searching"), op+" timed out in test");
        return result;
    }
    private static final WordRatings ratings = new WordRatings(null,null,null);
    private static FillSettings settings() {
        FillSettings s = new FillSettings();
        s.advanced=false; s.pangram="off"; s.duplication="off"; return s;
    }
    private static void missing(int size, boolean legacy, boolean kept) throws Exception {
        Puzzle p=board(size); String[] full=witness(p,false); p.setWitness(full);
        p.selected=size*2; p.lock(p.selectedEntry());
        p.setClue(p.selectedEntry(),"Retained draft",p.displayedWord(p.selectedEntry()));
        if (kept) p.keepAll();
        p.eraseToken(3); p.eraseToken(4); p.eraseToken(size+4);
        String[] retained=p.shownCells(), manual=p.cells();
        check(p.suggestion==null && " ".equals(retained[3]) && "A".equals(retained[0]),"edited partial");
        p=ProjectStore.decode(ProjectStore.encode(p));
        check(Arrays.equals(p.shownCells(),retained) && Arrays.equals(p.cells(),manual),"draft reopened with provenance");
        FillFlow flow=new FillFlow(); EditHistory history=new EditHistory();
        FillSettings s=settings(); if (!legacy) s.pangram="prefer";
        final Puzzle owner=p;
        FillFlow.Options options=kind->s.engineOptions(owner,ratings);
        JSONObject background=flow.background(p,options);
        check(background.getBoolean("inspectDraft"),"background inspect only");
        flow.receive(p,run(background,"start","step"),history);
        check(Arrays.equals(retained,p.shownCells()) && history.undoSteps()==0,"background left draft alone");
        JSONObject command=flow.explicit(p,options,FillRequest.Kind.FILL_MISSING);
        check(command.has("policy")!=legacy,"expected engine path");
        check(!command.has("warmSolution") && command.getJSONArray("cells").getString(3).equals(" "),"erasure survives");
        JSONObject result=run(command,"start","step");
        check(Arrays.equals(full,FillRequest.solution(result)),"engine reached known completion: "+result.optString("state"));
        check(flow.receive(p,result,history)==FillFlow.Next.DONE && flow.changed(),"apply missing");
        check(Arrays.equals(full,p.shownCells()) && Arrays.equals(manual,p.cells()) && history.undoSteps()==1,"one edit; gray stays gray");
        Puzzle prior=history.restore(p,false);
        check(Arrays.equals(prior.shownCells(),retained) && prior.locked(prior.selectedEntry()),"undo partial and lock");
        check(Arrays.equals(history.restore(prior,true).shownCells(),full) && p.clue(p.selectedEntry()).text.equals("Retained draft"),"redo and clue");
        prior.setManualToken(3,"Z");
        flow.explicit(prior,options,FillRequest.Kind.FILL_MISSING);
        flow.receive(prior,result,history);
        check(!flow.changed() && prior.fixedToken(3).equals("Z"),"foreign witness refused");
        JSONObject fail=run(flow.explicit(prior,options,FillRequest.Kind.FILL_MISSING),"start","step");
        flow.receive(prior,fail,history);
        check(!flow.changed() && prior.suggestion==null && prior.fixedToken(3).equals("Z"),"incompatible input unchanged");
    }
    private static void rebusRequired(int n) throws Exception {
        Puzzle p=board(n); String[] full=witness(p,false);
        int rebus=n*2+5; full[rebus]="RR";
        p.setManualToken(rebus,"RR");
        // The rebus changes two answers that the constructor deliberately supplies.
        for(int y=0;y<3;y++) p.setManualToken(y*n+5,full[y*n+5]);
        p.selected=2*n; for(int x=0;x<6;x++)p.setManualToken(p.selected+x,full[p.selected+x]);
        p.lock(p.selectedEntry()); p.setWitness(full); p.eraseToken(3);
        p.required.add(new RequiredWords.Word("ABCDEF",new String[]{"A","B","C","D","E","F"},false,"A"));
        FillFlow flow=new FillFlow(); EditHistory h=new EditHistory();
        JSONObject spec=flow.explicit(p,k->settings().engineOptions(p,ratings),FillRequest.Kind.FILL_MISSING);
        JSONObject answer=run(spec,"start","step");
        flow.receive(p,answer,h);
        check(Arrays.equals(full,p.shownCells()) && p.locked(p.selectedEntry()) && "RR".equals(p.fixedToken(rebus)),"required word and shared rebus");
        Puzzle old=h.restore(p,false);
        check(!old.complete() && old.required.size()==1 && old.locked(old.selectedEntry()),"undo retains required word and rebus");
    }

    private static void navigation(int n) {
        for (boolean across:new boolean[]{true,false}) {
            Puzzle p=board(n);p.setWitness(witness(p,false));p.across=across;
            for (Puzzle.Entry e:p.entries()) if (e.across==across) p.selected=e.cells[0];
            Puzzle old=p.copy(), expected=p.copy();expected.nextEntry(1);
            EditHistory h=new EditHistory();
            check(p.keepAndAdvance(h) && p.selected==expected.selected && p.across==across && p.lockTokens.isEmpty(),"navigation wraps");
            Puzzle undo=h.restore(p,false);
            check(undo.selected==old.selected && Arrays.equals(undo.cells(),old.cells()),"undo acceptance and wrap");
            p.selected=old.selected; check(!p.keepAndAdvance(h),"already kept entry");
            p.lock(p.selectedEntry());check(!p.keepAndAdvance(h),"locked entry");
        }
    }
    private static void planners(int n) throws Exception {
        Puzzle p=board(n); String[] base=witness(p,false), better=witness(p,true);
        p.setWitness(base);p.selected=2*n;p.lock(p.selectedEntry()); p.selected=0;
        p.setManualToken(0,"Z");p.suggestion=null;
        RepairPlan.Settings settings=new RepairPlan.Settings();
        JSONObject repair=run(FillRequest.repair(p,settings,settings().engineOptions(p,ratings),false),"repairStart","repairStep");
        check(repair.getJSONArray("proposals").length()>0,"positive repair");
        RepairPlan.Proposal fix=new RepairPlan.Proposal(p.cells(),RepairPlan.protectedCells(p),repair.getJSONArray("proposals").getJSONObject(0));
        check(fix.changedCells.equals(Collections.singleton(0)) && (Arrays.equals(base,fix.solution)||Arrays.equals(better,fix.solution)),"one-square repair");
        EditHistory history=new EditHistory();history.remember(p);fix.apply(p);
        check(Arrays.equals(p.shownCells(),fix.solution) && history.restore(p,false).fixedToken(0).equals("Z"),"repair apply / undo");

        p.setManualToken(0," ");p.setWitness(base);
        List<Integer> region=new ArrayList<>(); // Actual 5 x 5 neighborhood clipped at the upper left.
        for (int y=0;y<3;y++) for(int x=0;x<3;x++) region.add(y*n+x);
        JSONObject spec=FillRequest.improve(p,settings(),ratings,region).put("budgetMs",600);
        JSONObject result=run(spec,"improveStart","improveStep");
        JSONObject winner=null;
        for(int i=0;i<result.getJSONArray("proposals").length();i++) {
            JSONObject a=result.getJSONArray("proposals").getJSONObject(i); if(a.optBoolean("better")) winner=a;
        }
        check(winner!=null,"positive scoped improvement "+result.optString("state"));
        FillProposal proposal=new FillProposal(p,FillRequest.solution(winner),FillReport.of(winner.optJSONObject("policy")));
        check(Arrays.equals(proposal.values,better) && proposal.changedCells.equals(Collections.singleton(0)),"independent better witness and scope");
        history.remember(p);proposal.apply(p);Puzzle prior=history.restore(p,false);
        check(Arrays.equals(prior.shownCells(),base) && Arrays.equals(p.shownCells(),better) && !p.lockTokens.isEmpty(),"improve apply / undo");
    }
    private static void smallGrids() throws Exception {
        for(int size:new int[]{5,9,11}) {
            Puzzle p=new Puzzle(size);p.curated=false;p.familiarOnly=false;p.pangramMode="off";
            Random random=new Random(430+size);
            String[] full=new String[size*size];
            for(int i=0;i<full.length;i++)full[i]=String.valueOf((char)('A'+random.nextInt(26)));
            LinkedHashSet<String> dictionary=new LinkedHashSet<>();
            for(Puzzle.Entry entry:p.entries()){
                StringBuilder word=new StringBuilder();for(int cell:entry.cells)word.append(full[cell]);
                dictionary.add(word.toString());
            }
            check(dictionary.size()==size*2,"distinct small-grid witness entries");
            StringBuilder text=new StringBuilder();for(String word:dictionary)text.append(word).append(";90\n");
            call(new JSONObject().put("op","loadDictionary").put("text",text.toString().trim()));
            int hole=size+1;
            for(int i=0;i<full.length;i++)if(i!=hole)p.setManualToken(i,full[i]);
            p.selected=hole;
            EditHistory edits=new EditHistory();FillFlow flow=new FillFlow();
            JSONObject spec=flow.explicit(p,k->settings().engineOptions(p,ratings),FillRequest.Kind.FILL_MISSING);
            JSONObject result=run(spec,"start","step");
            check(Arrays.equals(full,FillRequest.solution(result)),"exact small-grid completion "+size);
            flow.receive(p,result,edits);
            check(Arrays.equals(full,p.shownCells()) && p.manualCount()==full.length-1 && edits.undoSteps()==1,"small-grid fill preserves typed letters "+size);
            check(edits.restore(p,false).displayedToken(hole).equals(" "),"small-grid Undo restores hole");
        }
    }
    public static void main(String[] args) throws Exception {
        System.setProperty("javet.lib.loading.type","custom");
        System.setProperty("javet.lib.loading.path",new File(".build-tools/javet-host").getAbsolutePath());
        try(V8Runtime v=V8Host.getV8Instance().createV8Runtime()) {
            runtime=v; v.getExecutor(new String(Files.readAllBytes(Paths.get("engine/dist/crossword-engine.js")),"UTF-8")).executeVoid();
            call(new JSONObject().put("op","loadDictionary").put("text","ABCDEF;50\nGHIJKL;50\nMNOPQR;50\nAGM;50\nBHN;50\nCIO;50\nDJP;50\nEKQ;50\nFLR;50\nSBCDEF;90\nSGM;90"));
            for(int n:new int[]{15,21}) {
                for(boolean legacy:new boolean[]{true,false}) for(boolean kept:new boolean[]{true,false}) missing(n,legacy,kept);
                navigation(n);rebusRequired(n);planners(n);
            }
            smallGrids();
        }
        System.out.println("PASS LocalConstructionCheck: 8 retained-corner completions, both navigation directions, 2 one-square repairs and 2 strictly better regional fills, with apply and undo; small-grid 5/9/11 exact fill and undo.");
    }
}
