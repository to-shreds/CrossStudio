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

    static {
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
        add("settings", "Settings, page by page, and one drop-down list open", ui -> {
            ui.project("daily-15").launch().settle();
            ui.menu("Settings");
            ui.snapshotPages("settings", 12);
            ui.scrollTo("Search intensity").tap("Search intensity, this puzzle");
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
