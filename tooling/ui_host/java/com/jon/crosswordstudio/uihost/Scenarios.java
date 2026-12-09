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
        add("menu", "The menu over the main screen, page by page", ui -> {
            ui.project("daily-15").launch().settle();
            ui.tap("Menu");
            ui.snapshotPages("menu", 12);
        });
        add("settings", "Settings, page by page", ui -> {
            ui.project("daily-15").launch().settle();
            ui.menu("Settings");
            ui.snapshotPages("settings", 12);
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
