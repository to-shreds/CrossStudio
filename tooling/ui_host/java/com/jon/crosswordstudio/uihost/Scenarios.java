package com.jon.crosswordstudio.uihost;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The screens tooling/ui_shots.sh can render. Each scenario starts from a fresh install (no saved
 * puzzle, default settings) on the device it is given, drives the real app and writes snapshots.
 *
 * To add one, add a line to the static block below. A scenario reads like the steps a person
 * takes: tap a label, wait, snapshot. See UiHost for everything a scenario can do.
 */
public final class Scenarios {
    public interface Scenario { void run(UiHost ui) throws Exception; }

    static final class Entry {
        final String about; final Scenario scenario;
        Entry(String about, Scenario scenario) { this.about = about; this.scenario = scenario; }
    }

    /** How long a scenario lets the engine take before it gives up. */
    private static final long FILL_MS = 120000, ENGINE_MS = 180000, SCREEN_MS = 20000;
    private static final Map<String, Entry> ALL = new LinkedHashMap<>();

    private static void add(String name, String about, Scenario scenario) { ALL.put(name, new Entry(about, scenario)); }

    static {
        add("grid-15", "Main screen: the default 15 x 15 puzzle once the engine has settled on a fill", ui -> {
            ui.launch().waitForFill(FILL_MS).waitForEngine(ENGINE_MS);
            ui.snapshot("grid-15");
        });
        add("menu", "The menu dialog over the main screen, at its top and scrolled to its end", ui -> {
            ui.launch().waitForFill(FILL_MS);
            ui.tap("Menu").waitForText("Your construction desk", SCREEN_MS);
            ui.snapshot("menu");
            ui.scrollTo("About / credits");
            ui.snapshot("menu-end");
        });
        add("settings", "Settings, page by page", ui -> {
            ui.launch();
            ui.tap("Menu").tap("Settings").waitForText("Fill method and search", SCREEN_MS);
            ui.snapshotPages("settings", 10);
        });
        add("all-clues", "All clues for the filled 15 x 15 puzzle", ui -> {
            ui.prefs("studio").edit().putString("clueView", "all").commit();
            ui.launch().waitForFill(FILL_MS);
            ui.tap("Clues").waitForText("One at a time", SCREEN_MS);
            ui.snapshot("all-clues");
        });
        add("quality", "Puzzle quality for the filled 15 x 15 puzzle, page by page", ui -> {
            ui.launch().waitForFill(FILL_MS);
            ui.tap("Menu").tap("Puzzle quality").waitForText("‹ Grid", SCREEN_MS);
            ui.waitFor("the fill review", SCREEN_MS, () -> !ui.has("Checking the current fill…")).waitForEngine(ENGINE_MS);
            ui.snapshotPages("quality", 10);
        });
        add("grid-21", "The layout gallery at 21 x 21, then the main screen with the first layout filled", ui -> {
            ui.launch();
            ui.tap("Menu").tap("New 21 × 21 puzzle").waitForText("Use this layout", SCREEN_MS);
            ui.snapshot("layouts-21");
            ui.tap("Use this layout").waitForText("Menu", SCREEN_MS);
            ui.waitForFill(ENGINE_MS).waitForEngine(ENGINE_MS);
            ui.snapshot("grid-21");
        });
        add("typed", "Main screen after typing an answer: fixed letters, and the fill searched again around them", ui -> {
            ui.launch().waitForFill(FILL_MS);
            ui.tapCell(0, 0).type("PLANET");
            ui.waitForFill(FILL_MS);
            ui.snapshot("typed");
        });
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
            catch (Throwable error) { ui.failureSnapshot(parts[0]); throw error; }
            if (ui.snapshots().isEmpty()) throw new UiHost.Failure("Scenario " + spec + " wrote no snapshot.");
        } finally { ui.close(); }
        System.out.println("DONE " + spec + " in " + (System.nanoTime() - start) / 100000000L / 10.0 + " s");
    }
}
