package com.jon.crosswordstudio.uihost;

import android.widget.EditText;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The screens tooling/ui_shots.sh can render. Each scenario starts from a fresh install (no saved
 * puzzle, default settings) on the device it is given, drives the real app and writes snapshots.
 *
 * To add one, add an add(...) call to the static block below. A scenario reads like the steps a
 * person takes: open a saved project or not, launch, tap a label, snapshot. Controls are named by
 * their visible text or content description; when one is missing the scenario stops with
 * "control not found: NAME" and the labels that are on screen, and the other scenarios still run.
 * Give tap() several names when a control may carry an older or a newer label.
 * See UiHost for everything a scenario can do.
 */
public final class Scenarios {
    public interface Scenario { void run(UiHost ui) throws Exception; }

    static final class Entry {
        final String about; final Scenario scenario;
        Entry(String about, Scenario scenario) { this.about = about; this.scenario = scenario; }
    }

    /** How long a scenario lets the engine take before it gives up. */
    private static final long FILL_MS = 120000, ENGINE_MS = 180000;
    /** A scenario whose name starts with this tests the harness itself and runs only when it is named. */
    public static final String SELFTEST = "selftest-";
    private static final Map<String, Entry> ALL = new LinkedHashMap<>();

    private static void add(String name, String about, Scenario scenario) { ALL.put(name, new Entry(about, scenario)); }
    /** True when a label on screen contains this text. */
    private static boolean shows(UiHost ui, String part) { for (String label : ui.labels()) if (label.contains(part)) return true; return false; }

    static {
        add("autoclue-online", "No-file 70-entry preview, pacing, apply, Undo, redo and restart", RecoveryConstruction::onlineClues);
        add("autoclue-file", "Cold 70-entry offline clue-file preview, batch Apply, Undo, redo, restart and individual reroll", RecoveryConstruction::clueFile);
        add("recovery-gallery", "Open the NYT themeless gallery and recover from empty saved filters", RecoveryConstruction::gallery);
        add("recovery-starters", "Open every checked layout with the active profile", RecoveryConstruction::starters);
        for(String id:new String[]{"themeless-15-001","open-15-2","original-21-4"})
            add("construction-"+id, "Cold fill, New Fill, restart and Fill Missing on "+id, ui -> RecoveryConstruction.construct(ui,id));
        add("fill-missing", "Keep and advance, erase a suggested square, fill the hole and undo through the actual controls", ui -> {
            ui.launch().waitForFill(FILL_MS).waitForEngine(ENGINE_MS);
            java.lang.reflect.Field model = ui.activity().getClass().getDeclaredField("puzzle"); model.setAccessible(true);
            com.jon.crosswordstudio.Puzzle p = (com.jon.crosswordstudio.Puzzle)model.get(ui.activity());
            com.jon.crosswordstudio.Puzzle next = p.copy(); next.nextEntry(1);
            ui.tap("Keep word");
            if (p.selected != next.selected) throw new UiHost.Failure("Keep did not advance");
            ui.waitForEngine(ENGINE_MS);
            String[] retained = p.shownCells();
            int hole = p.selected;
            ui.tap("⌫");
            if (!" ".equals(p.displayedToken(hole))) throw new UiHost.Failure("The square was not erased");
            ui.tap("Fill missing").waitForEngine(ENGINE_MS);
            if (!p.complete()) throw new UiHost.Failure("Known-solvable grid did not complete");
            for (int i=0; i<retained.length; i++) if (i!=hole && !retained[i].equals(p.displayedToken(i)))
                throw new UiHost.Failure("Fill missing changed retained square "+i);
            ui.tap("Undo").waitForEngine(ENGINE_MS);
            p=(com.jon.crosswordstudio.Puzzle)model.get(ui.activity());
            if (!" ".equals(p.displayedToken(hole))) throw new UiHost.Failure("Undo did not restore the hole");
            ui.menu("Fill missing").waitForEngine(ENGINE_MS);
            if (!p.complete()) throw new UiHost.Failure("Fill missing menu action did not complete the puzzle");
            ui.snapshot("fill-missing");
        });
        add("grid-15", "Main screen on a fresh install: the default 15 x 15 puzzle once the engine has settled on a fill", ui -> {
            ui.launch().waitForFill(FILL_MS).waitForEngine(ENGINE_MS);
            ui.snapshot("grid-15");
        });
        add("grid-15-typed", "Main screen after typing PLANET into 1 Across of the fresh puzzle, and the answer actions (long press)", ui -> {
            ui.launch().waitForFill(FILL_MS);
            // The first square is already selected, and a second tap on the selected square turns the
            // direction, so the scenario goes there by way of its neighbor.
            ui.tapCell(0, 1).tapCell(0, 0).type("PLANET");
            ui.waitForFillOrGiveUp(60000);
            ui.snapshot("grid-15-typed");
            ui.longPressCell(0, 0);
            ui.snapshot("grid-15-answer-actions");
        });
        add("grid-21", "Main screen with a saved 21 x 21 project whose squares are all filled", ui -> {
            ui.project("sunday-21").launch().waitForEngine(ENGINE_MS);
            ui.snapshot("grid-21");
        });
        add("new-21", "New 21 x 21 puzzle: the layout gallery, then the chosen layout after up to 45 s of search", ui -> {
            ui.launch();
            ui.menu("New 21 × 21 puzzle");
            ui.snapshot("new-21-layouts");
            ui.tap("Use this layout");
            ui.waitForFillOrGiveUp(45000);
            ui.snapshot("new-21-grid");
        });
        add("menu", "The menu over the main screen: every heading closed, then each heading open in turn, then Appearance opened from it", ui -> {
            ui.project("daily-15").launch().settle();
            ui.tap("Menu");
            ui.snapshot("menu-closed");
            String[] headings = { "Puzzles", "Construction", "Fill & repair", "Clues & review", "Import & export", "Settings & help" };
            String[] firstAction = { "Saved puzzles", "Rebus / circle this square", "New fill", "All clues", "Export project", "Settings" };
            for (int i = 0; i < headings.length; i++) {
                ui.tap(headings[i]);
                // One heading open at a time: its first action is on screen and the previous heading's is gone.
                if (!ui.has(firstAction[i])) throw new UiHost.Failure(headings[i] + " did not open: " + firstAction[i] + " is not shown.");
                if (i > 0 && ui.has(firstAction[i - 1])) throw new UiHost.Failure(headings[i - 1] + " stayed open under " + headings[i] + ".");
                ui.snapshotPages("menu-" + (i + 1) + "-" + headings[i].toLowerCase(java.util.Locale.ROOT).replace(" & ", "-"), 4);
                if (i == 1) {
                    // The symmetry switch shows its new state in place and leaves the menu open; a second tap puts it back.
                    ui.tap("Symmetry: on");
                    if (!ui.has("Symmetry: off") || ui.windows() < 2) throw new UiHost.Failure("The symmetry switch did not show its new state in the open menu.");
                    ui.snapshot("menu-2-construction-symmetry-off");
                    ui.tap("Symmetry: off");
                    if (!ui.has("Symmetry: on")) throw new UiHost.Failure("The symmetry switch did not switch back.");
                }
            }
            // A second tap on the open heading closes it again.
            ui.tap(headings[headings.length - 1]);
            if (ui.has(firstAction[firstAction.length - 1])) throw new UiHost.Failure("The open heading did not close on a second tap.");
            ui.snapshot("menu-closed-again");
            // The route 1.1 adds: Settings & help > Appearance opens the Appearance screen and closes the menu.
            ui.tap(headings[headings.length - 1]);
            ui.tap("Appearance");
            ui.settle();
            if (ui.windows() != 1 || !ui.has("Reset all")) throw new UiHost.Failure("Appearance did not open from the menu.");
            ui.snapshot("menu-appearance");
        });
        add("button-layouts", "Apply every grid arrangement and check the native preview, unchanged selection and search revision", ui -> {
            ui.project(ui.device().landscape ? "sunday-21" : "daily-15").launch().waitForEngine(ENGINE_MS);
            java.lang.reflect.Field model=ui.activity().getClass().getDeclaredField("puzzle"), revision=ui.activity().getClass().getDeclaredField("revision");
            model.setAccessible(true); revision.setAccessible(true);
            com.jon.crosswordstudio.Puzzle p=(com.jon.crosswordstudio.Puzzle)model.get(ui.activity());
            String[] cells=p.shownCells(); int selected=p.selected; long initial=revision.getLong(ui.activity());
            String previous="Classic";
            for(String name:new String[]{"Compact","Construction","Word Review","Clue Editing","Bottom Controls","Top Controls","Expanded","Classic"}) {
                ui.menu("Button layout").tap(previous+"  ▾");
                chooseListItem(ui,name);
                if (!shows(ui,name+" preview, "+p.size+" by "+p.size)) throw new UiHost.Failure("Missing render for "+name);
                ui.snapshot("preview-"+name.replace(' ','-'));
                ui.tap("Apply");
                if (!java.util.Arrays.equals(cells,p.shownCells()) || p.selected!=selected || initial!=revision.getLong(ui.activity())) throw new UiHost.Failure("Layout changed the puzzle or started a search");
                ui.snapshot("grid-"+name.replace(' ','-')); previous=name;
            }
            ui.menu("Button layout").tap("This puzzle").tap("Inherit · Classic  ▾").tap("Compact").tap("Apply");
            if(!"Compact".equals(p.buttonLayout)) throw new UiHost.Failure("Local layout did not persist");
            ui.menu("Button layout").tap("This puzzle").tap("Reset").tap("Apply");
            if(!p.buttonLayout.isEmpty()) throw new UiHost.Failure("Reset did not inherit");
            ui.menu("Button layout").tap("Customize").enterText("Layout name","Personal review");
            ui.tap("Fill missing").tap("Move below grid");
            ui.scrollTo("Save").tap("Save").tap("Apply");
            String saved=ui.activity().getSharedPreferences("studio",0).getString("customButtons","");
            if(!saved.contains("Personal review")) throw new UiHost.Failure("Named custom layout was lost");
            ui.menu("Button layout").tap("Reset").tap("Apply");
        });
        add("autoclue", "Single-answer history, weekday filters, cached batch Apply, Undo and an empty-cache individual reroll", ui -> {
            ui.project("daily-15").pref("studio","autoclueDay",3).launch().waitForEngine(ENGINE_MS);
            com.jon.crosswordstudio.Puzzle p=(com.jon.crosswordstudio.Puzzle)field(ui.activity(),"puzzle");
            com.jon.crosswordstudio.Puzzle.Entry chosen=null;
            for(com.jon.crosswordstudio.Puzzle.Entry e:p.entries()) if(p.clue(e)==null && p.displayedWord(e).matches("[A-Z]+")) { chosen=e; break; }
            if(chosen==null) throw new UiHost.Failure("No complete unclued entry for fixture");
            p.selected=chosen.cells[0]; p.across=chosen.across; String answer=p.displayedWord(chosen);
            final java.util.List<String> sent=new java.util.ArrayList<>();
            com.jon.crosswordstudio.ReferenceLookup.Transport transport=(url,response)->{
                sent.add(url);
                try { response.rows(com.jon.crosswordstudio.ReferenceTools.parse("[{\"c\":\"Synthetic reference one\",\"n\":true,\"d\":36,\"f\":12,\"y\":2018},{\"c\":\"Synthetic reference two\",\"n\":true,\"d\":9,\"f\":3,\"y\":2002}]")); } catch(Exception problem){ throw new RuntimeException(problem); }
                return ()->{};
            };
            com.jon.crosswordstudio.ReferenceLookup mock=new com.jon.crosswordstudio.ReferenceLookup(()->0,transport,channel->false);
            java.lang.reflect.Field shared=com.jon.crosswordstudio.ReferenceTools.class.getDeclaredField("shared"); shared.setAccessible(true); Object old=shared.get(null); shared.set(null,mock);
            try {
                ui.menu("Grid controls"); chooseListItem(ui,"References");
                ui.tap("Any difficulty").tap("Wed").tap("Most used").tap("Hardest first");
                if(!shows(ui,"Wed · 2018 · ×12")) throw new UiHost.Failure("No weekday on historical reference");
                ui.snapshot("weekday-history"); ui.tap("Close");
                ui.menu("All clues").tap("Autoclue").tap("Review clues before applying").tap("Preview");
                ui.waitFor("Autoclue preview",10000,()->ui.has("Autoclue preview"));
                if(p.clue(chosen)!=null) throw new UiHost.Failure("Preview changed a clue");
                ui.snapshot("autoclue-preview"); ui.tap("Apply").tap("Done");
                if(p.clue(chosen)==null || p.clue(chosen).historyDay!=2) throw new UiHost.Failure("The selection was not applied");
                String first=p.clue(chosen).text;
                ui.tap("‹ Grid").tap("Undo");
                if(p.clue(chosen)!=null) throw new UiHost.Failure("Autoclue Undo left its clue");
                shared.set(null,new com.jon.crosswordstudio.ReferenceLookup(()->0,transport,channel->false));
                ui.tap("Redo").menu("Individual clues").tap("New clue").tap("Fill empty clues only").tap("Fill empty and replace Autoclued clues").tap("Preview");
                ui.waitFor("reroll preview",10000,()->ui.has("Autoclue preview")); ui.tap("Apply");
                if(p.clue(chosen).text.equals(first)) throw new UiHost.Failure("New clue repeated its own wording");
                if(!sent.equals(java.util.Arrays.asList(com.jon.crosswordstudio.ReferenceLookup.BASE+answer,com.jon.crosswordstudio.ReferenceLookup.BASE+answer))) throw new UiHost.Failure("Unexpected transport requests "+sent.size());
            } finally { shared.set(null,old); }
        });
        add("settings-routes", "Every accordion group, explicit equal override, reset, appearance and keyboard-hidden layout preview", ui -> {
            ui.project("daily-15").launch().waitForEngine(ENGINE_MS);
            ui.tap("Hide keys").menu("Button layout").tap("Cancel");
            ui.menu("Settings");
            String[][] groups={{"Fill & search","Word scoring"},{"Word lists & ratings","Word ratings"},{"Pangram & repeats","Recommended defaults"},{"Repair & locks","Changes per repair"},{"Appearance & button layouts","Button layout"},{"Keyboard & navigation","Show the typing keys when the grid opens"},{"Clues & references","Clue reference source and privacy"},{"History & autosave","History"},{"AI & connections","Theme AI connection"},{"Help & credits","About / credits"}};
            for(String[] g:groups) {
                ui.scrollTo(g[0]+", collapsed").tap(g[0]+", collapsed");
                ui.scrollTo(g[1]); if(!ui.has(g[1])) throw new UiHost.Failure("Missing setting "+g[1]);
            }
            ui.scrollTo("Fill & search, collapsed").tap("Fill & search, collapsed");
            ui.scrollTo("Show inherited puzzle settings").tap("Show inherited puzzle settings");
            ui.scrollTo("Word scoring, this puzzle").tap("Word scoring, this puzzle").tap("Advanced");
            ui.scrollTo("Hide inherited puzzle settings").tap("Hide inherited puzzle settings");
            if(!ui.has("Word scoring, this puzzle")) throw new UiHost.Failure("Equal explicit override disappeared");
            ui.tap("Word scoring, this puzzle").tap("Inherit · Advanced");
            if(ui.has("Word scoring, this puzzle")) throw new UiHost.Failure("Reset did not restore inheritance");
            ui.scrollTo("Appearance & button layouts, collapsed").tap("Appearance & button layouts, collapsed");
            ui.tap("Appearance").scrollTo("Button layout").tap("Button layout").tap("Cancel").tap("‹ Settings");
            if(!ui.has("Appearance & button layouts, expanded")) throw new UiHost.Failure("Settings lost its open section");
            ui.snapshot("settings-return");
        });
        add("settings", "Settings, page by page, and one drop-down list open", ui -> {
            ui.project("daily-15").launch().settle();
            ui.menu("Settings");
            ui.snapshotPages("settings", 12);
            if (ui.has("Search intensity")) throw new UiHost.Failure("A section was expanded on entry");
            ui.tap("Fill & search, collapsed");
            if (ui.has("Search intensity, this puzzle")) throw new UiHost.Failure("An inherited override was shown");
            ui.scrollTo("Show inherited puzzle settings").tap("Show inherited puzzle settings");
            ui.scrollTo("Search intensity, this puzzle").tap("Search intensity, this puzzle");
            ui.waitFor("the drop-down list", 10000, () -> ui.windows() > 1);
            ui.settle().snapshot("settings-options");
        });
        add("help", "How to use, page by page, then About / credits, both opened from the menu", ui -> {
            ui.project("daily-15").launch().settle();
            ui.menu("How to use");
            ui.snapshotPages("help", 12);
            ui.tap("Done");
            ui.menu("About / credits");
            ui.snapshotPages("credits", 8);
        });
        add("words", "The word list for the selected entry of the fresh 15 x 15 puzzle", ui -> {
            ui.launch().waitForFill(FILL_MS);
            ui.tap("Words");
            ui.waitFor("the word list", 20000, () -> ui.windows() > 1);
            ui.settle().snapshot("words");
        });
        add("all-clues", "All Clues for the saved 15 x 15 project (clues written, missing and to review), also with a 300 dp keyboard", ui -> {
            ui.project("daily-15").pref("studio", "clueView", "all").launch().settle();
            openAllClues(ui);
            ui.snapshot("all-clues");
            // A keyboard comes up because a field has the focus, and the screen then keeps that field in view.
            if (ui.has("Clue for 1 Across")) ui.focus("Clue for 1 Across");
            ui.keyboard(300).snapshot("all-clues-keyboard");
        });
        add("clue", "The single-clue view for the saved 15 x 15 project, also with a 300 dp keyboard", ui -> {
            ui.project("daily-15").pref("studio", "clueView", "one").launch().settle();
            ui.tap("Clues");
            // A screen full of clue fields is the list; the single view is one tap away from it.
            if (ui.count(EditText.class) >= 5) ui.tap("One at a time", "Individual clues", "One clue");
            ui.snapshot("clue");
            ui.focus(ui.first(EditText.class));
            ui.keyboard(300).snapshot("clue-keyboard");
        });
        add("quality", "Puzzle Quality for the saved 15 x 15 project, page by page", ui -> {
            ui.project("daily-15").launch().settle();
            ui.menu("Puzzle quality", "Puzzle Quality");
            ui.waitForEngine(ENGINE_MS).settle();
            ui.snapshotPages("quality", 12);
        });
        add("repeats", "Main screen with a fill that has a clear repeat and two possible ones: the marks on the grid, then the Repeats drill-down", ui -> {
            ui.project("repeats-15").launch().waitForEngine(ENGINE_MS);
            // The live check asks the engine a moment after the grid has stopped changing.
            ui.pause(900).waitForEngine(ENGINE_MS).settle();
            ui.snapshot("repeats");
            ui.tap(ui.findContaining("Repeats:"));
            ui.snapshot("repeats-drilldown");
        });
        add("repeats-live", "Check: the repeat marks on the grid follow Dismiss, Allow in this puzzle, Undo, a typed letter and a deleted letter", ui -> {
            ui.project("repeats-15").launch().waitForEngine(ENGINE_MS);
            // AGE is a clear repeat (42 Down AGEONE, 47 Across AGE); OVER and ONE are possible ones.
            java.util.Set<Integer> none = new java.util.TreeSet<>(), age = squares(ui, "42D", "47A"), over = squares(ui, "2D", "14A"), one = squares(ui, "13D", "42D", "56A", "58A");
            if (age.size() != 8 || over.size() != 14 || one.size() != 25) throw new UiHost.Failure("The repeats-15 project is not the grid this check was written for: " + age.size() + ", " + over.size() + " and " + one.size() + " squares");
            marks(ui, "at the start", age, less(both(over, one), age));
            // An answer in the list selects it on the grid; Improve around goes on from that answer.
            ui.tap(ui.findContaining("Repeats:"));
            ui.tap("47A AGE");
            if (ui.windows() != 1 || !"47A".equals(selected(ui))) throw new UiHost.Failure("A tap on 47A AGE in the Repeats list left " + ui.windows() + " windows and " + selected(ui) + " selected");
            ui.tap(ui.findContaining("Repeats:"));
            ui.tap("Improve around 14A");
            if (!ui.has("Improve which area?") || !"14A".equals(selected(ui))) throw new UiHost.Failure("Improve around 14A did not ask for the area around 14 Across; selected " + selected(ui));
            ui.back();
            ui.tap(ui.findContaining("Repeats:"));
            ui.tap("Dismiss");
            marks(ui, "after Dismiss on OVER", age, less(one, age));
            ui.tap("Allow in this puzzle");
            marks(ui, "after Allow in this puzzle on AGE", none, one);
            ui.snapshot("repeats-live-allowed");
            ui.tap("Close");
            ui.tap("Undo");
            marks(ui, "after Undo of the allowance", age, less(one, age));
            ui.tapCell(10, 0).type("X");
            marks(ui, "after X typed over the A of AGE", none, one);
            ui.tap("Undo");
            marks(ui, "after Undo of the typed letter", age, less(one, age));
            ui.tapCell(10, 0).tap("Delete letter. Long press deletes the word.");
            // The grid is now partly filled. The engine may propose the A again; the marks follow what is on screen.
            ui.pause(900).waitForEngine(ENGINE_MS);
            Object puzzle = field(ui.activity(), "puzzle");
            boolean back = false;
            for (Object entry : (java.util.List<?>) call(puzzle, "entries")) if (field(entry, "number").equals(47) && (Boolean) field(entry, "across")) back = "AGE".equals(puzzle.getClass().getMethod("displayedWord", entry.getClass()).invoke(puzzle, entry));
            marks(ui, "after the A of AGE was deleted" + (back ? " and proposed again" : ""), back ? age : none, back ? less(one, age) : one);
            ui.snapshot("repeats-live-deleted");
        });
        add("keys-21", "Check: a 21 x 21 grid on a small phone starts with the typing keys hidden; Show keys brings them and that choice stands", ui -> {
            ui.project("sunday-21").launch().waitForEngine(ENGINE_MS);
            boolean small = !ui.device().landscape && ui.device().heightDp < 700;
            if (small && !ui.has("Show keys")) throw new UiHost.Failure("On " + ui.device().name + " the 21 x 21 grid started with the keys on screen");
            if (!small && !ui.has("Hide keys")) throw new UiHost.Failure("On " + ui.device().name + " the keys were hidden without being asked");
            if (small) ui.tap("Show keys");
            if (!ui.has("Hide keys") || !ui.has("Q")) throw new UiHost.Failure("Show keys did not bring the keys");
            ui.snapshot("keys-21-shown");
            // The grid is small with the keys shown, and the app must not hide them again on its own.
            ui.tapCell(0, 0).type("A").settle();
            if (!ui.has("Hide keys")) throw new UiHost.Failure("The keys the constructor asked for were hidden again after a letter");
            ui.tap("Hide keys");
            if (!ui.has("Show keys") || ui.has("Q")) throw new UiHost.Failure("Hide keys did not hide the keys");
            ui.snapshot("keys-21-hidden");
        });
        add("status-long", "Main screen with a fill that misses six letters: the status row, then the Pangram drill-down", ui -> {
            ui.project("missing-15").launch().waitForEngine(ENGINE_MS);
            ui.pause(900).waitForEngine(ENGINE_MS).settle();
            ui.snapshot("status-long");
            ui.tap(ui.findContaining("Pangram:"));
            ui.snapshot("status-long-drilldown");
        });
        add("delete-key", "Check: a long press on the delete key clears the selected answer once, in one Undo step, and the release deletes nothing more; Delete word does the same", ui -> {
            ui.launch().waitForFill(FILL_MS);
            ui.tapCell(0, 1).tapCell(0, 0).type("PLANET");
            ui.waitForFillOrGiveUp(60000);
            ui.waitForEngine(ENGINE_MS).settle();
            for (String how : new String[] { "a long press on the delete key", "Delete word" }) {
                Object puzzle = field(ui.activity(), "puzzle"), edits = field(ui.activity(), "edits");
                Object entry = call(puzzle, "selectedEntry");
                String word = (String) puzzle.getClass().getMethod("displayedWord", entry.getClass()).invoke(puzzle, entry);
                int[] cells = (int[]) field(entry, "cells");
                int entered = entered(puzzle, cells), steps = (Integer) call(edits, "undoSteps"), selected = (Integer) field(puzzle, "selected");
                if (entered != 6 || selected == cells[0]) throw new UiHost.Failure("Before " + how + ": expected the six typed letters of 1 Across and the cursor past its first square, found " + entered + " letters, cursor at " + selected);
                if (how.equals("Delete word")) ui.tap("Delete word"); else ui.longPress("Delete letter. Long press deletes the word.");
                Object after = field(ui.activity(), "puzzle");
                int left = entered(after, cells), stepsAfter = (Integer) call(edits, "undoSteps"), selectedAfter = (Integer) field(after, "selected");
                if (left != 0) throw new UiHost.Failure(how + " left " + left + " of the answer's entered letters");
                if (stepsAfter != steps + 1) throw new UiHost.Failure(how + " took " + (stepsAfter - steps) + " Undo steps, not one");
                if (selectedAfter != selected) throw new UiHost.Failure(how + " moved the cursor from " + selected + " to " + selectedAfter + ": the release of the key acted as a second tap");
                boolean declined = ((java.util.Set<?>) field(after, "declined")).contains(word), rejected = ((java.util.Set<?>) field(after, "rejected")).contains(word);
                if (word.matches("[A-Z]{3,21}") && !declined) throw new UiHost.Failure(how + " did not decline " + word + " for the next search");
                if (rejected) throw new UiHost.Failure(how + " left " + word + " out of the puzzle for good; the removal is for this session only");
                ui.waitForFillOrGiveUp(60000);
                ui.snapshot(how.equals("Delete word") ? "delete-word" : "delete-key");
                ui.tap("Undo");
                Object undone = field(ui.activity(), "puzzle");
                if (entered(undone, cells) != 6) throw new UiHost.Failure("One Undo after " + how + " did not bring the six letters back");
                if (((java.util.Set<?>) field(undone, "declined")).contains(word)) throw new UiHost.Failure("Undo after " + how + " kept " + word + " declined");
                ui.waitForFillOrGiveUp(60000);
                ui.waitForEngine(ENGINE_MS).settle();
            }
        });
        add("required", "Required words for the saved 15 x 15 project: the empty screen, a pasted list with a line to fix, the fills of an Anywhere search, More, a proof with the engine's suggestion, the grid after Apply, the rows in Puzzle Quality, and the saved list after a restart with Legacy / fast set", ui -> {
            ui.project("daily-15-noclues").launch().settle();
            ui.menu("Required words");
            ui.snapshot("required-empty");
            ui.enterText("One answer per line", "JUKEBOX\nquiz show\n[STAR]WARS\nzebra\nZEBRA\nR2D2\nQuiz-Jock!");
            ui.waitFor("the engine's reading of the list", ENGINE_MS, () -> shows(ui, "7 of 40"));
            ui.settle().snapshot("required-list");
            // A field with text is no longer found by its hint, so the second entry names no label: it is the only field.
            ui.enterText(null, "JUKEBOX\nquiz show\nZEBRA\nCAFÉS");
            ui.waitFor("the engine's reading of the list", ENGINE_MS, () -> shows(ui, "4 of 40"));
            ui.tap("Anywhere");
            ui.waitFor("the fills", FILL_MS, () -> ui.has("Apply fill 1") && !ui.has("Cancel"));
            ui.settle().snapshotPages("required-results", 4);
            ui.tap("More. Collapsed", "More");
            ui.settle().snapshotPages("required-more", 4);
            // Exact symmetry with these lengths has a proof against it; the engine's suggestion then searches again.
            ui.tap("Exact symmetry, off");
            ui.tap("Symmetric");
            ui.waitForText("× Proved impossible", FILL_MS);
            ui.settle().scrollTo("× Proved impossible").snapshot("required-proof");
            ui.tap("Prefer symmetry");
            ui.waitFor("the fills", FILL_MS, () -> ui.has("Apply fill 1") && !ui.has("Cancel"));
            ui.settle();
            ui.scrollTo("Apply fill 1").tap("Apply fill 1");
            ui.waitForEngine(ENGINE_MS).settle();
            ui.snapshot("required-applied");
            // Puzzle Quality then names each required word with its place.
            ui.menu("Puzzle quality");
            ui.waitForEngine(ENGINE_MS).settle();
            ui.tap(ui.findContaining("Theme and Required Words")).settle();
            // A word that is in the grid is a passed row, and those open with one more tap.
            ui.tap(ui.findContaining("Show passed checks")).settle();
            android.view.View row = ui.findContaining("JUKEBOX · ");
            row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight()), true);
            ui.settle().snapshot("required-quality");
            // After closing the app the list is still there, and with Legacy / fast set the screen says what that fill does not do.
            ui.pref("studio", "pangramPolicy", "off").pref("studio", "duplicationPolicy", "off").pref("studio", "searchIntensity", "balanced");
            ui.relaunch().settle();
            ui.menu("Required words");
            ui.waitFor("the engine's reading of the saved list", ENGINE_MS, () -> shows(ui, "4 of 40"));
            ui.settle().snapshot("required-legacy");
        });
        add("required-options", "Required words, the paths behind More: a word limited to Down, Lock on Apply, the preview and Apply from it, Undo, the list afterwards, a search for new layouts that is cancelled and run again, and a fill opened as a new puzzle", ui -> {
            ui.project("daily-15-noclues").launch().settle();
            ui.menu("Required words");
            ui.enterText("One answer per line", "TOKENING\nSTEPONTO\nMEDICAL");
            ui.waitFor("the engine's reading of the list", ENGINE_MS, () -> shows(ui, "3 of 40"));
            ui.tap("More. Collapsed");
            ui.tap("MEDICAL, limit Any. Change");
            ui.settle().snapshot("required-word");
            ui.tap("Down");
            ui.waitFor("the limit on the word", ENGINE_MS, () -> ui.has("MEDICAL, limit Down. Change"));
            ui.tap("Lock on Apply, off");
            ui.tap("Spread out");
            ui.waitFor("the fills", FILL_MS, () -> ui.has("Apply fill 1") && !ui.has("Cancel"));
            ui.settle().tap(ui.findContaining("Fill 1. "));
            ui.settle().snapshot("required-preview");
            ui.tap("Apply");
            ui.waitForEngine(ENGINE_MS).settle();
            ui.snapshot("required-locked");
            // Undo takes the fill and its locks back; the list and the limit stay.
            ui.tap("Undo").settle();
            ui.snapshot("required-undone");
            ui.menu("Required words");
            ui.waitFor("the engine's reading of the list after Undo", ENGINE_MS, () -> shows(ui, "3 of 40"));
            ui.tap("More. Collapsed");
            ui.find("MEDICAL, limit Down. Change");
            ui.tap("New 15 × 15, off");
            ui.waitFor("the engine's reading of the list for new layouts", ENGINE_MS, () -> shows(ui, "3 of 40"));
            ui.scrollTo("Anywhere").tap("Anywhere");
            ui.waitFor("the search to run", FILL_MS, () -> ui.has("Cancel"));
            ui.tap("Cancel");
            ui.settle().snapshot("required-cancelled");
            ui.tap("Search again");
            ui.waitFor("the search for new layouts to end", 2 * FILL_MS, () -> !ui.has("Cancel"));
            ui.settle().snapshotPages("required-new", 3);
            if (ui.has("Open fill 1 as new puzzle")) {
                ui.scrollTo("Open fill 1 as new puzzle").tap("Open fill 1 as new puzzle");
                ui.waitForEngine(ENGINE_MS).settle();
                ui.snapshot("required-opened");
            }
        });
        add("lock-manager", "Check: Locked answers locks the word it lists; when the fill on screen is cleared while the dialog is open, Save locks nothing and the app keeps running", ui -> {
            ui.launch().waitForFill(FILL_MS).waitForEngine(ENGINE_MS).settle();
            Object puzzle = field(ui.activity(), "puzzle");
            Object first = null;
            for (Object entry : (java.util.List<?>) call(puzzle, "entries")) if (field(entry, "number").equals(1) && (Boolean) field(entry, "across")) first = entry;
            String key = (String) call(first, "key"), word = (String) puzzle.getClass().getMethod("displayedWord", first.getClass()).invoke(puzzle, first);
            ui.menu("Locked answers");
            ui.snapshot("lock-manager");
            ui.tap("1 Across  " + word).tap("Save");
            java.util.Map<?, ?> tokens = (java.util.Map<?, ?>) field(field(ui.activity(), "puzzle"), "lockTokens");
            if (!tokens.containsKey(key) || !word.equals(String.join("", (String[]) tokens.get(key)))) throw new UiHost.Failure("Save did not lock 1 Across with the listed word " + word + ": " + tokens.keySet());
            ui.tap("Undo").waitForEngine(ENGINE_MS).settle();
            if (!((java.util.Map<?, ?>) field(field(ui.activity(), "puzzle"), "lockTokens")).isEmpty()) throw new UiHost.Failure("Undo did not take the lock back");
            // The race of review finding R1: the first answer of a new background request did not settle and cleared the fill while the dialog was open.
            ui.menu("Locked answers");
            ui.tap("1 Across  " + word);
            field(ui.activity(), "puzzle").getClass().getField("suggestion").set(field(ui.activity(), "puzzle"), null);
            ui.tap("Save");
            if (ui.activity().isFinishing() || ui.activity().isDestroyed()) throw new UiHost.Failure("The app ended after Save");
            if (!((java.util.Map<?, ?>) field(field(ui.activity(), "puzzle"), "lockTokens")).isEmpty()) throw new UiHost.Failure("Save locked an answer whose listed word is no longer shown");
            ui.snapshot("lock-manager-changed");
        });
        add("keep-fill", "Check: Keep entire fill keeps the fill it asked about; when a background fill replaces it while the question is open, nothing is kept", ui -> {
            ui.launch().waitForFill(FILL_MS).waitForEngine(ENGINE_MS).settle();
            // Review finding R2: a stage 1 search may replace the fill on screen while the question is open.
            ui.menu("Keep entire fill");
            ui.snapshot("keep-fill");
            Object puzzle = field(ui.activity(), "puzzle");
            boolean[] blocks = (boolean[]) field(puzzle, "blocks"); String[] other = new String[blocks.length];
            for (int i = 0; i < other.length; i++) other[i] = blocks[i] ? "." : String.valueOf((char) ('A' + (i * 7 + 3) % 26));
            puzzle.getClass().getMethod("setWitness", String[].class).invoke(puzzle, (Object) other);
            int before = (Integer) call(puzzle, "manualCount"), steps = (Integer) call(field(ui.activity(), "edits"), "undoSteps");
            ui.tap("Keep fill", "Keep anyway");
            Object after = field(ui.activity(), "puzzle");
            if ((Integer) call(after, "manualCount") != before || (Integer) call(field(ui.activity(), "edits"), "undoSteps") != steps || !((java.util.Set<?>) field(after, "waivers")).isEmpty())
                throw new UiHost.Failure("Keep entire fill kept a fill that replaced the one it asked about: " + call(after, "manualCount") + " entered letters, was " + before);
            // Asked again about the fill now on screen, it keeps it, in one Undo step.
            ui.waitForEngine(ENGINE_MS).settle();
            puzzle = field(ui.activity(), "puzzle");
            if (field(puzzle, "suggestion") == null) { ui.snapshot("keep-fill-none"); return; }
            ui.menu("Keep entire fill");
            steps = (Integer) call(field(ui.activity(), "edits"), "undoSteps");
            ui.tap("Keep fill", "Keep anyway");
            Object kept = field(ui.activity(), "puzzle");
            int open = 0; for (boolean b : (boolean[]) field(kept, "blocks")) if (!b) open++;
            if ((Integer) call(kept, "manualCount") != open || (Integer) call(field(ui.activity(), "edits"), "undoSteps") != steps + 1) throw new UiHost.Failure("Keep entire fill did not keep the fill on screen in one Undo step");
            ui.snapshot("keep-fill-kept");
        });
        add("clue-rows", "Measurement: rows of All Clues that are fully visible, with and without a 300 dp keyboard, for each density", ui -> {
            // Each line: what is set in the "studio" preferences before the app starts. clueListCompact is
            // the 1.0 switch; clueDensity is the 1.1 key (a build that does not read a key shows its default).
            String[][] variants = { { "default", null, null }, { "clueListCompact=true", "clueListCompact", "true" },
                { "clueDensity=dense", "clueDensity", "dense" }, { "clueDensity=normal", "clueDensity", "normal" }, { "clueDensity=roomy", "clueDensity", "roomy" } };
            boolean launched = false;
            for (String project : new String[] { "daily-15", "daily-15-noclues" }) {
                for (String[] variant : variants) {
                    if (launched) ui.close();
                    ui.pref("studio", "clueListCompact", null).pref("studio", "clueDensity", null).pref("studio", "clueView", "all");
                    if (variant[1] != null) ui.pref("studio", variant[1], variant[1].equals("clueListCompact") ? (Object) Boolean.valueOf(variant[2]) : variant[2]);
                    ui.project(project).launch().settle(); launched = true;
                    openAllClues(ui);
                    String note = (project.equals("daily-15") ? "46 of 78 clues written" : "no clues written") + ", " + variant[0];
                    ui.keyboard(0).measureRows("clue-rows", note);
                    ui.snapshot("clue-rows-" + (project.equals("daily-15") ? "written-" : "empty-") + variant[0].replace('=', '-'));
                    ui.keyboard(300).measureRows("clue-rows", note);
                }
            }
        });
        add(SELFTEST + "missing", "Harness self-test: taps a control that does not exist and must fail with \"control not found\"", ui -> {
            ui.project("daily-15").launch().settle();
            ui.snapshot("selftest-missing-before");
            ui.tap("No such control", "Nor this one");
        });
        add(SELFTEST + "popup", "Harness self-test: a drop-down list (a popup window) is captured over the screen it belongs to", ui -> {
            ui.project("daily-15").pref("studio", "clueView", "all").launch().settle();
            openAllClues(ui);
            ui.tap("Show clues");
            ui.waitFor("the drop-down list", 10000, () -> ui.windows() > 1);
            ui.settle().snapshot("selftest-popup");
        });
        add(SELFTEST + "crash", "Harness self-test: ends the JVM in the middle of a scenario; the scenarios after it must still run", ui -> {
            ui.project("daily-15").launch().settle();
            ui.snapshot("selftest-crash-before");
            System.out.flush();
            Runtime.getRuntime().halt(3);
        });
    }

    // What the delete-key and repeats-live checks read of the app's state: the puzzle, its Undo history and the grid's marks.
    private static void chooseListItem(UiHost ui,String name) {
        android.widget.ListView choices=ui.first(android.widget.ListView.class);
        if(!ui.has(name) && choices!=null) for(int i=0;i<choices.getCount();i++) {
            if(name.equals(choices.getItemAtPosition(i).toString())) { choices.setSelection(i); ui.settle(); break; }
        }
        ui.tap(name);
    }

    static Object field(Object owner, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field field = owner.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(owner);
    }
    private static Object call(Object owner, String name) throws ReflectiveOperationException {
        java.lang.reflect.Method method = owner.getClass().getMethod(name); method.setAccessible(true); return method.invoke(owner);
    }
    /** Every square of the named answers ("42D", "47A") of the puzzle on screen. */
    private static java.util.Set<Integer> squares(UiHost ui, String... answers) throws ReflectiveOperationException {
        Object puzzle = field(ui.activity(), "puzzle"); java.util.Set<Integer> out = new java.util.TreeSet<>();
        for (Object entry : (java.util.List<?>) call(puzzle, "entries")) {
            String name = field(entry, "number") + ((Boolean) field(entry, "across") ? "A" : "D");
            if (java.util.Arrays.asList(answers).contains(name)) for (int cell : (int[]) field(entry, "cells")) out.add(cell);
        }
        return out;
    }
    /** The selected answer of the puzzle on screen, as "47A". */
    private static String selected(UiHost ui) throws ReflectiveOperationException {
        Object entry = call(field(ui.activity(), "puzzle"), "selectedEntry");
        return entry == null ? "nothing" : field(entry, "number") + ((Boolean) field(entry, "across") ? "A" : "D");
    }
    private static java.util.Set<Integer> both(java.util.Set<Integer> a, java.util.Set<Integer> b) { java.util.Set<Integer> out = new java.util.TreeSet<>(a); out.addAll(b); return out; }
    private static java.util.Set<Integer> less(java.util.Set<Integer> a, java.util.Set<Integer> b) { java.util.Set<Integer> out = new java.util.TreeSet<>(a); out.removeAll(b); return out; }
    /** The squares the grid view itself holds as marked: "strictCells" for clear repeats, "advisoryCells" for possible ones. */
    private static java.util.Set<Integer> drawn(UiHost ui, String which) throws ReflectiveOperationException {
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        for (int cell : (int[]) field(field(ui.activity(), "grid"), which)) out.add(cell);
        return out;
    }
    /** Waits for these marks, then checks that they are still there once the live check and the engine have come to rest. */
    private static void marks(UiHost ui, String when, java.util.Set<Integer> strict, java.util.Set<Integer> advisory) throws ReflectiveOperationException {
        String problem = null;
        try { ui.waitFor("the repeat marks " + when, 30000, () -> drawn(ui, "strictCells").equals(strict) && drawn(ui, "advisoryCells").equals(advisory)); }
        catch (UiHost.Failure late) { problem = "never appeared"; }
        if (problem == null) { ui.pause(900).waitForEngine(ENGINE_MS); if (!drawn(ui, "strictCells").equals(strict) || !drawn(ui, "advisoryCells").equals(advisory)) problem = "did not stay"; }
        if (problem != null) throw new UiHost.Failure("The repeat marks " + when + " " + problem + ". Clear repeats: " + drawn(ui, "strictCells") + ", expected " + strict + ". Possible repeats: " + drawn(ui, "advisoryCells") + ", expected " + advisory);
    }
    private static int entered(Object puzzle, int[] cells) throws ReflectiveOperationException {
        char[] manual = (char[]) field(puzzle, "manual"); int count = 0;
        for (int cell : cells) if (manual[cell] != ' ') count++;
        return count;
    }

    /** Opens the All Clues list from the main screen, whichever clue view the build opens first. */
    private static void openAllClues(UiHost ui) {
        ui.tap("Clues");
        if (ui.count(EditText.class) < 5) ui.tap("All clues", "All Clues");
    }

    private Scenarios() { }

    public static Map<String, String> list() {
        Map<String, String> names = new LinkedHashMap<>();
        for (Map.Entry<String, Entry> entry : ALL.entrySet()) names.put(entry.getKey(), entry.getValue().about);
        return names;
    }

    /** Splits "scenario@device" and checks both halves; returns { scenario, device words }. */
    public static String[] parse(String spec) {
        int at = spec.indexOf('@');
        String name = at < 0 ? spec : spec.substring(0, at), device = at < 0 ? "phone" : spec.substring(at + 1);
        if (!ALL.containsKey(name)) throw new IllegalArgumentException("Unknown scenario \"" + name + "\". Known: " + String.join(", ", ALL.keySet()));
        Device.parse(device);
        return new String[] { name, device };
    }

    /** Runs one "scenario@device" and fails unless it wrote at least one snapshot. */
    static void run(String spec, File out) throws Exception {
        String[] parts = parse(spec);
        Entry entry = ALL.get(parts[0]);
        long start = System.nanoTime();
        System.out.println("SCENARIO " + spec + ": " + entry.about);
        UiHost ui = UiHost.open(spec, Device.parse(parts[1]), out);
        try {
            try { entry.scenario.run(ui); }
            catch (Throwable error) {
                // One line a person can act on; the stack trace follows only for an unexpected error.
                System.out.println("FAILED " + spec + ": " + (error instanceof UiHost.Failure ? error.getMessage() : error.toString()));
                ui.failureSnapshot(parts[0]);
                throw error;
            }
            if (ui.snapshots().isEmpty()) throw new UiHost.Failure("Scenario " + spec + " wrote no snapshot.");
        } finally { ui.close(); }
        System.out.println("DONE " + spec + " in " + (System.nanoTime() - start) / 100000000L / 10.0 + " s");
    }
}
