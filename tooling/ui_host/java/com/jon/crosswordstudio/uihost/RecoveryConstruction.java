package com.jon.crosswordstudio.uihost;

import com.jon.crosswordstudio.*;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

/** Exercise the actual gallery opening path and constructor controls with the production assets. */
final class RecoveryConstruction {
    private static final long WAIT = 120000;
    private static final String NYT = "36 layouts · 15 × 15 · 0 hidden · Curated list · New York Times · themeless";

    private static void require(boolean test, String detail) { if (!test) throw new UiHost.Failure(detail); }
    private static Puzzle active(UiHost ui) throws Exception { return (Puzzle)Scenarios.field(ui.activity(), "puzzle"); }
    private static void record(String name, JSONArray data) throws Exception {
        Files.write(new File(System.getProperty("uihost.out"), name + ".json").toPath(), data.toString().getBytes(StandardCharsets.UTF_8));
    }
    private static Method fromTemplate(UiHost ui) throws Exception {
        Method method = ui.activity().getClass().getDeclaredMethod("fromTemplate", JSONObject.class);
        method.setAccessible(true); return method;
    }

    static void gallery(UiHost ui) throws Exception {
        JSONObject saved = new JSONObject().put("size",15).put("publisher",1).put("kind",2).put("showAll",false).put("starterOnly",true);
        ui.pref("studio","galleryFilter",saved.toString()).launch().waitForFill(WAIT);
        ui.menu("Layout gallery"); ui.findContaining("23 layouts · 15 × 15 · 13 hidden");
        ui.tap("Show all"); ui.findContaining(NYT); ui.snapshot("nyt-themeless");
        ui.tap("‹ Grid").relaunch().menu("Layout gallery"); ui.findContaining(NYT);
        ui.tap(ui.findContaining("Use layout ")); ui.waitForFill(WAIT);
        Puzzle opened = active(ui); require(opened.size == 15 && opened.themeless && opened.profile().equals("curated"), "Wrong puzzle opened");
        require(opened.entries().size() <= 72, "NYT themeless limit changed");
        // Simulate an interrupted/missing audit. The same activity must offer a way out of the saved filter.
        java.lang.reflect.Field field = ui.activity().getClass().getDeclaredField("layoutAudit"); field.setAccessible(true); field.set(ui.activity(), LayoutAudit.empty());
        ui.pref("studio","galleryFilter",saved.toString()).menu("Layout gallery");
        ui.findContaining("0 layouts · 15 × 15 · 36 hidden"); ui.find("Reset filters"); ui.tap("Show all"); ui.findContaining(NYT);
        ui.tap("‹ Grid"); saved.put("maxWords",5).put("favoritesOnly",true); ui.pref("studio","galleryFilter",saved.toString()).menu("Layout gallery");
        ui.findContaining("No favorite matches"); ui.tap("Reset filters"); ui.findContaining("162 layouts · 15 × 15 · 0 hidden");
    }

    static void onlineClues(UiHost ui) throws Exception {
        File file=new File(System.getProperty("uihost.projects"),"../../../build/autoclue-fixtures/AutoclueCheck.crossword.json");
        ui.projectJson(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8)).pref("studio","autoclueDay",3).launch().waitForEngine(WAIT);
        java.lang.reflect.Field shared=ReferenceTools.class.getDeclaredField("shared");
        shared.setAccessible(true); Object old=shared.get(null);
        java.util.Set<String> sent=new java.util.LinkedHashSet<>();
        long[] last={-1};
        ReferenceLookup.Transport source=(url,receiver)->{
            String answer=ReferenceLookup.answerOf(url); long now=android.os.SystemClock.elapsedRealtime();
            require(url.equals(ReferenceLookup.url(answer)) && sent.add(answer),"duplicate or malformed answer");
            require(last[0]<0 || now-last[0]>=2200,"requests too close"); last[0]=now;
            int n=sent.size(); receiver.rows(java.util.Collections.singletonList(
                new ReferenceTools.ClueRow("Synthetic online wording "+n,true,2020,3,n%2==0?12:9)));
            return ()->{};
        };
        try {
            shared.set(null,new ReferenceLookup(android.os.SystemClock::elapsedRealtime,source,c->false));
            Puzzle p=active(ui); require(p.clues.isEmpty() && p.entries().size()==70,"cold 70-entry project");
            ui.menu("Autoclue"); ui.findContaining("Autoclue sends eligible answers");
            // A background recheck can finish while a constructor is choosing difficulty.
            String[] before=p.shownCells();
            Method checkFill=ui.activity().getClass().getDeclaredMethod("requestFill");
            checkFill.setAccessible(true); checkFill.invoke(ui.activity());
            require(java.util.Arrays.equals(before,p.shownCells()) && p.clues.isEmpty(),"background check changed this fixture");
            require(sent.isEmpty(),"requests before preview"); ui.tap("Allow nearest difficulty").tap("Find clues");
            ui.findContaining("Checking clue history");
            org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(java.time.Duration.ofSeconds(180));
            ui.waitForText("Autoclue applied",10000); ui.findContaining("35 exact · 35 nearest");
            require(sent.size()==70 && p.clues.size()==70,"all 70 answers applied on completion");
            ui.snapshot("online-clue-applied"); ui.tap("Done"); require(p.clues.size()==70,"70 applied");
            ui.tap("Undo"); require(p.clues.isEmpty(),"one undo restored all entries");
            ui.tap("Redo").relaunch(); require(active(ui).clues.size()==70,"all 70 survived redo and restart");
        } finally { shared.set(null,old); }
    }

    static void clueFile(UiHost ui) throws Exception {
        File fixtures=new File(System.getProperty("uihost.projects"),"../../../build/autoclue-fixtures");
        String project=new String(Files.readAllBytes(new File(fixtures,"AutoclueCheck.crossword.json").toPath()),StandardCharsets.UTF_8);
        ui.projectJson(project).pref("studio","autoclueDay",3).launch().waitForEngine(WAIT);
        Puzzle p=active(ui); require(p.complete() && p.entries().size()==70 && p.clues.isEmpty(),"cold 70-entry puzzle");
        java.lang.reflect.Field shared=ReferenceTools.class.getDeclaredField("shared"); shared.setAccessible(true); Object old=shared.get(null);
        shared.set(null,new ReferenceLookup(()->0,(url,r)->{ throw new UiHost.Failure("Unexpected network request"); },c->false,150,30000,false));
        try {
            ui.menu("Autoclue").tap("Find clues").waitForText("Autoclue finished",10000); ui.findContaining("70 unavailable"); ui.tap("Done");
            ui.menu("Autoclue").tap("Clue file…");
            org.robolectric.shadows.ShadowActivity.IntentForResult pick=org.robolectric.Shadows.shadowOf(ui.activity()).getNextStartedActivityForResult();
            require(pick!=null && android.content.Intent.ACTION_OPEN_DOCUMENT.equals(pick.intent.getAction()) && pick.intent.getBooleanExtra(android.content.Intent.EXTRA_LOCAL_ONLY,false),"local-only document selection");
            android.net.Uri initial=pick.intent.getParcelableExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI);
            require(initial!=null && "primary:Download".equals(android.provider.DocumentsContract.getDocumentId(initial)),"unindexed local clue files need a browsable starting folder");
            android.net.Uri uri=android.net.Uri.parse("content://test-documents/cluedata");
            byte[] binary=Files.readAllBytes(new File(fixtures,"AutoclueCheck.cluedata").toPath());
            org.robolectric.Shadows.shadowOf(ui.activity().getContentResolver()).registerInputStreamSupplier(uri,()->new java.io.ByteArrayInputStream(binary));
            org.robolectric.android.controller.ActivityController<?> controller=(org.robolectric.android.controller.ActivityController<?>)Scenarios.field(ui,"controller");
            controller.pause();
            Method receive=ui.activity().getClass().getDeclaredMethod("onActivityResult",int.class,int.class,android.content.Intent.class);receive.setAccessible(true);
            receive.invoke(ui.activity(),pick.requestCode,android.app.Activity.RESULT_OK,new android.content.Intent().setData(uri));
            controller.resume();
            ui.waitForText("Review clues before applying",10000).tap("Review clues before applying").tap("Allow nearest difficulty").tap("Preview").waitForText("Autoclue preview",15000);
            require(p.clues.isEmpty(),"preview modified the puzzle"); ui.findContaining("0 unavailable"); ui.snapshot("cold-clue-file"); ui.tap("Apply").tap("Done");
            require(p.clues.size()==70,"file failed to populate all 70 entries");
            ui.tap("Undo");require(p.clues.isEmpty(),"undo whole batch");ui.tap("Redo");require(p.clues.size()==70,"redo whole batch");
            ui.relaunch();p=active(ui);require(p.clues.size()==70,"all clues persisted");
            byte[] exported = ProjectStore.encode(p).toString(2).getBytes(StandardCharsets.UTF_8);
            ui.menu("Export project");
            org.robolectric.shadows.ShadowActivity.IntentForResult save = org.robolectric.Shadows.shadowOf(ui.activity()).getNextStartedActivityForResult();
            require(android.content.Intent.ACTION_CREATE_DOCUMENT.equals(save.intent.getAction()),"export did not open the system picker");
            File destination = File.createTempFile("autoclue-export-", ".json", ui.activity().getCacheDir());
            ui.relaunch();
            receive.invoke(ui.activity(),save.requestCode,android.app.Activity.RESULT_OK,new android.content.Intent().setData(android.net.Uri.fromFile(destination)));
            require(Arrays.equals(exported,Files.readAllBytes(destination.toPath())),"recreated activity lost the prepared export");
            p=active(ui);
            Puzzle.Entry selected=p.selectedEntry(); String previous=p.clue(selected).text;
            ui.menu("Individual clues").tap("New clue").tap("Fill empty clues only").tap("Fill empty and replace Autoclued clues").tap("Preview").waitForText("Autoclue preview",15000).tap("Apply");
            require(!p.clue(selected).text.equals(previous) && p.clues.size()==70,"single cold local reroll");
        } finally {shared.set(null,old);}
    }

    static void starters(UiHost ui) throws Exception {
        ui.launch().waitForFill(WAIT).waitForEngine(WAIT);
        Puzzle current = active(ui); String original = current.profile();
        JSONArray catalog = (JSONArray)Scenarios.field(ui.activity(), "layouts");
        LayoutAudit audit = (LayoutAudit)Scenarios.field(ui.activity(), "layoutAudit");
        Method open = fromTemplate(ui); JSONArray requests = new JSONArray();
        for (String profile : new String[]{"familiar","curated","clean","broader"}) {
            current.setProfile(profile);
            for (int i=0; i<catalog.length(); i++) {
                JSONObject item=catalog.getJSONObject(i); Puzzle p=(Puzzle)open.invoke(ui.activity(),item);
                require((p.warmSolution!=null)==audit.verdict(item,profile).fills(),profile+" "+item.getString("id"));
                if(p.warmSolution==null) continue;
                p.inheritVocabulary(current);
                requests.put(new JSONObject().put("id",item.getString("id")).put("profile",profile)
                    .put("cells",new JSONArray(p.cells())).put("starter",new JSONArray(p.hints())));
            }
        }
        current.setProfile(original); record("opened-starters",requests); ui.menu("Layout gallery"); ui.snapshot("checked-openings");
    }

    static void construct(UiHost ui, String id) throws Exception {
        ui.launch().waitForFill(WAIT).waitForEngine(WAIT);
        JSONArray catalog = (JSONArray)Scenarios.field(ui.activity(), "layouts"); JSONObject layout = null;
        for (int i=0;i<catalog.length();i++) if(id.equals(catalog.getJSONObject(i).getString("id"))) layout=catalog.getJSONObject(i);
        require(layout!=null,id); Puzzle fresh=(Puzzle)fromTemplate(ui).invoke(ui.activity(),layout);
        // Enter the ordinary new-puzzle path with no cached solution or typed square.
        fresh.warmSolution=null; fresh.setProfile("curated");
        Method open=ui.activity().getClass().getDeclaredMethod("openNewPuzzle",Puzzle.class); open.setAccessible(true); open.invoke(ui.activity(),fresh);
        ui.waitForFill(WAIT).waitForEngine(WAIT); Puzzle p=active(ui);
        require(p.id.equals(fresh.id)&&p.complete()&&p.manualCount()==0&&p.profile().equals("curated"),id+" cold");
        JSONArray stages=new JSONArray(); String[] cold=p.shownCells(); stages.put(new JSONArray(cold));
        ui.tap("New fill").waitForEngine(WAIT); require(p.complete()&&!Arrays.equals(cold,p.shownCells()),id+" New fill"); stages.put(new JSONArray(p.shownCells()));
        ui.tap("Keep word").waitForEngine(WAIT); int hole=p.selected; ui.tap("⌫");
        String[] retained=p.shownCells(); require(" ".equals(retained[hole]),id+" deletion");
        ui.relaunch(); p=active(ui); require(Arrays.equals(retained,p.shownCells()),id+" reopened partial puzzle");
        ui.tap("Fill missing").waitForEngine(WAIT); require(p.complete(),id+" Fill missing"); String[] completed=p.shownCells();
        for(int i=0;i<retained.length;i++) if(i!=hole) require(retained[i].equals(completed[i]),id+" changed retained square "+i);
        stages.put(new JSONArray(completed)); ui.snapshot(id+"-refilled"); ui.tap("Undo").waitForEngine(WAIT);
        require(Arrays.equals(retained,active(ui).shownCells()),id+" Undo"); record(id+"-construction",stages);
    }
}
