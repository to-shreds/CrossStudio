package com.jon.crosswordstudio;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The 1.1 menu: six headings, closed on opening, one open at a time, and every action the 1.0
 * menu offered still offered and routed. The menu's views are not built here (no screen in a
 * model suite); the routes are read from MainActivity.menuAction's source.
 */
public final class MenuTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }

    /**
     * Every action of the 1.0.0 menu (MainActivity.showMenu at v1.0.0, six groups, 29 actions) with
     * the label it has now. Four were renamed by the lock model work of 1.1 and do the same job.
     */
    private static final String[][] ONE_POINT_ZERO = {
        { "Saved puzzles", "Saved puzzles" }, { "New 15 × 15 puzzle", "New 15 × 15 puzzle" }, { "New 21 × 21 puzzle", "New 21 × 21 puzzle" },
        { "Layout gallery", "Layout gallery" }, { "Rename / save", "Rename / save" }, { "Puzzle history / checkpoints", "Puzzle history / checkpoints" },
        { "Rebus / circle this square", "Rebus / circle this square" }, { "Symmetry: on", "Symmetry: on" }, { "Clear this entry", "Delete word" },
        { "Keep entire suggested fill", "Keep entire fill" }, { "Theme workshop / word placement", "Theme workshop / word placement" },
        { "Improve fill", "Improve fill" }, { "Improve around this square", "Improve around this square" }, { "Alternative fills", "Alternative fills" },
        { "Repair workshop", "Repair workshop" }, { "Search longer", "Deep search" }, { "New fill", "New fill" }, { "Word ratings", "Word ratings" },
        { "Protected answers", "Locked answers" },
        { "Puzzle quality", "Puzzle quality" }, { "Submission preview", "Submission preview" }, { "Test solve", "Test solve" }, { "Submission suite / PDF / PUZ", "Submission suite / PDF / PUZ" },
        { "Export project", "Export project" }, { "Export IPUZ", "Export IPUZ" }, { "Import project / IPUZ / PUZ", "Import project / IPUZ / PUZ" },
        { "Settings", "Settings" }, { "How to use", "How to use" }, { "About / credits", "About / credits" },
    };

    /** Narration taken off the screens in 1.1 (the start of each text is enough to find it). */
    private static final String[] REMOVED = {
        "Your construction desk", "your construction is not changed", "Solved! Every square is right.", "Puzzle saved.", "Vocabulary tracking cleared.",
        "Checkpoint restored. Your previous puzzle is in history.", "Enter all letters for this one square.", "Editor view: answers shown. Read only.",
        "Solver view: no answers are shown. Read only.", "Enter your theme answers. The placement search tests", "Only complete, checked plans will appear below.",
        "Prepare a puzzle, check the selected publication", "Exports use a snapshot of the displayed answer grid.", "The ZIP contains the crossword file",
        "is the default for every puzzle. “This puzzle” overrides it here only.", "These are your own construction standards, not publisher rules.",
        "Use your existing managed AI gateway. Provider selection", "Red: changes · Blue: locked", "tap to stop allowing", "This shows every answer in the test solve.",
    };

    /** Counts the "Menu > Heading" routes named in a text and checks each against the menu; " > Action" after a heading must be one of its actions. */
    private static int routes(String text, String where) {
        int count = 0;
        for (int at = text.indexOf("Menu > "); at >= 0; at = text.indexOf("Menu > ", at + 1)) {
            String rest = text.substring(at + 7); int group = -1;
            for (int g = 0; g < MenuModel.GROUPS.length; g++) if (rest.startsWith(MenuModel.GROUPS[g])) group = g;
            check(group >= 0, where + " names a menu heading that exists: Menu > " + rest.substring(0, Math.min(30, rest.length())));
            count++;
            rest = rest.substring(MenuModel.GROUPS[group].length());
            if (!rest.startsWith(" > ")) continue;
            rest = rest.substring(3); boolean found = group == 1 && rest.startsWith("Required words");
            for (String item : MenuModel.items(group, true)) if (rest.startsWith(MenuModel.stays(item) ? "Symmetry" : item)) found = true;
            check(found, where + " names an action that is under " + MenuModel.GROUPS[group] + ": " + rest.substring(0, Math.min(40, rest.length())));
        }
        return count;
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";

        // The six headings of the plan, in its order.
        check(Arrays.equals(MenuModel.GROUPS, new String[] { "Puzzles", "Construction", "Fill & repair", "Clues & review", "Import & export", "Settings & help" }), "The menu has the six headings of the plan, in order");

        // What is offered, and under which heading.
        Map<String, String> offered = new LinkedHashMap<>();
        for (boolean symmetry : new boolean[] { true, false }) {
            Map<String, String> now = new LinkedHashMap<>();
            for (int g = 0; g < MenuModel.GROUPS.length; g++) {
                String[] items = MenuModel.items(g, symmetry);
                check(items.length > 0, MenuModel.GROUPS[g] + " has actions");
                for (String item : items) {
                    check(!item.trim().isEmpty() && item.equals(item.trim()), "An action has a plain label: [" + item + "]");
                    check(item.indexOf('\u2014') < 0, "No em dash in a label: " + item);
                    check(now.put(item, MenuModel.GROUPS[g]) == null, "An action is offered once: " + item);
                }
                check(Arrays.equals(items, MenuModel.items(g, symmetry)) && items != MenuModel.items(g, symmetry), "A group's actions are the same on every reading, and a caller cannot change them");
            }
            check(now.containsKey(MenuModel.symmetryLabel(symmetry)) && !now.containsKey(MenuModel.symmetryLabel(!symmetry)) && !now.containsKey(MenuModel.SYMMETRY), "The symmetry switch shows the puzzle's state: " + symmetry);
            if (symmetry) offered = now;
        }
        check(MenuModel.symmetryLabel(true).equals("Symmetry: on") && MenuModel.symmetryLabel(false).equals("Symmetry: off"), "The symmetry labels are the 1.0 labels");
        check(MenuModel.stays("Symmetry: on") && MenuModel.stays("Symmetry: off"), "The switch leaves the menu open");

        // Every 1.0 action is still offered.
        check(ONE_POINT_ZERO.length == 29, "The 1.0 menu had 29 actions");
        Set<String> seen = new LinkedHashSet<>();
        for (String[] action : ONE_POINT_ZERO) {
            check(seen.add(action[0]), "The 1.0 list names each action once: " + action[0]);
            check(offered.containsKey(action[1]), "The 1.0 action \"" + action[0] + "\" is still offered, as \"" + action[1] + "\"");
        }
        // Both sizes of a new puzzle, and the direct routes 1.1 adds.
        check("Puzzles".equals(offered.get("New 15 × 15 puzzle")) && "Puzzles".equals(offered.get("New 21 × 21 puzzle")), "Both sizes of a new puzzle are under Puzzles");
        check("Clues & review".equals(offered.get("All clues")) && "Clues & review".equals(offered.get("Individual clues")), "Both clue views are direct actions under Clues & review");
        check("Clues & review".equals(offered.get("Puzzle quality")) && "Clues & review".equals(offered.get("Submission preview")) && "Clues & review".equals(offered.get("Test solve")) && "Clues & review".equals(offered.get("Submission suite / PDF / PUZ")), "The review and submission actions moved under Clues & review");
        check("Settings & help".equals(offered.get("Settings")) && "Settings & help".equals(offered.get("Appearance")) && "Settings & help".equals(offered.get("How to use")) && "Settings & help".equals(offered.get("About / credits")), "Settings, Appearance, help and credits are under Settings & help");
        check("Fill & repair".equals(offered.get("New fill")) && "Fill & repair".equals(offered.get("Deep search")) && "Fill & repair".equals(offered.get("Repair workshop")), "The searches are under Fill & repair");
        check("Construction".equals(offered.get("Delete word")) && "Construction".equals(offered.get("Theme workshop / word placement")), "Construction keeps its actions");

        // Routes: every offered action has a case in MainActivity.menuAction, and every case is offered.
        String code = new String(Files.readAllBytes(Paths.get(root, "android/app/src/main/java/com/jon/crosswordstudio/MainActivity.java")), StandardCharsets.UTF_8);
        int from = code.indexOf("private void menuAction(String item) {");
        check(from > 0, "MainActivity has menuAction");
        int to = code.indexOf("\n    }\n", from);
        check(to > from, "menuAction ends");
        String routing = code.substring(from, to);
        check(routing.contains("if (MenuModel.stays(item))"), "menuAction handles the symmetry switch");
        Set<String> cases = new LinkedHashSet<>();
        Matcher m = Pattern.compile("case \"([^\"]+)\":\\s*(\\S[^\\n]*)").matcher(routing);
        while (m.find()) {
            check(cases.add(m.group(1)), "One case for each action: " + m.group(1));
            check(!m.group(2).trim().equals("break;"), "The case does something: " + m.group(1));
        }
        for (String item : offered.keySet()) check(MenuModel.stays(item) || cases.contains(item), "An offered action has a route in menuAction: " + item);
        for (String route : cases) check(offered.containsKey(route), "A route in menuAction is offered in the menu: " + route);
        check(cases.size() == offered.size() - 1, "Routes and actions agree: " + cases.size() + " cases, " + offered.size() + " actions with the switch");
        // Required words: its screen is built separately. Once MainActivity has it, the menu must offer it under Construction.
        if (code.contains("void showRequiredWords(")) check("Construction".equals(offered.get("Required words")), "Required words is offered under Construction once its screen exists");
        // The menu is drawn from the model and has no title of its own.
        check(code.contains("MenuModel.items(group, puzzle.symmetry)") && code.contains("new MenuModel()"), "MainActivity draws the menu from MenuModel");
        check(!code.contains("Your construction desk"), "The narrating menu title is gone");

        // Help and the quick start name menu routes as "Menu > Heading > Action". Each must be a real route.
        int helpFrom = code.indexOf("private void help() {"), helpTo = code.indexOf("private String versionName()");
        check(helpFrom > 0 && helpTo > helpFrom, "MainActivity has help()");
        String help = code.substring(helpFrom, helpTo);
        String guide = new String(Files.readAllBytes(Paths.get(root, "docs/QUICK-START.md")), StandardCharsets.UTF_8);
        int routes = routes(help, "Help") + routes(guide, "QUICK-START.md");
        check(routes >= 10, "Help and the quick start name menu routes: " + routes);
        for (String heading : MenuModel.GROUPS) check(guide.contains("| " + heading + " | "), "The quick start's menu table has the heading " + heading);
        for (int g = 0; g < MenuModel.GROUPS.length; g++) {
            // The table row of a heading lists its actions in the menu's order. "Required words" may be listed before its screen is merged.
            String start = "| " + MenuModel.GROUPS[g] + " | "; int at = guide.indexOf(start), end = guide.indexOf(" |\n", at);
            check(at >= 0 && end > at, "The quick start's menu table has a row for " + MenuModel.GROUPS[g]);
            List<String> listed = new ArrayList<>(Arrays.asList(guide.substring(at + start.length(), end).split(", ")));
            if (!offered.containsKey("Required words")) listed.remove("Required words");
            List<String> actual = new ArrayList<>();
            for (String item : MenuModel.items(g, true)) actual.add(MenuModel.stays(item) ? "Symmetry" : item);
            check(listed.equals(actual), "The quick start lists the actions of " + MenuModel.GROUPS[g] + " as the menu has them: " + listed + " against " + actual);
        }
        // Help does not lean on colors (Appearance changes them), and the narration taken off the screens stays off.
        for (String color : new String[] { "Dark letters", "Gray letters", "amber", " red ", " blue " }) check(!help.contains(color) && !guide.contains(color), "Help and the quick start do not describe a mark by its color: " + color.trim());
        check(help.indexOf('\u2014') < 0 && guide.indexOf('\u2014') < 0, "No em dash in Help or the quick start");
        StringBuilder app = new StringBuilder();
        try (java.util.stream.Stream<java.nio.file.Path> files = Files.list(Paths.get(root, "android/app/src/main/java/com/jon/crosswordstudio"))) {
            for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) files::iterator) if (file.toString().endsWith(".java")) app.append(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        }
        for (String gone : REMOVED) check(app.indexOf(gone) < 0, "A removed text is back in the app: " + gone);

        // The accordion: closed at first, at most one heading open, a second tap closes.
        int groups = MenuModel.GROUPS.length;
        check(new MenuModel().open() == -1, "Every heading is closed when the menu opens");
        for (int a = 0; a < groups; a++) for (int b = 0; b < groups; b++) for (int c = 0; c < groups; c++) {
            MenuModel model = new MenuModel();
            check(model.toggle(a) == a && model.open() == a, "A tap opens a heading");
            int second = model.toggle(b);
            check(second == (a == b ? -1 : b) && model.open() == second, "A tap on another heading opens it and closes the first; a tap on the open one closes it");
            int third = model.toggle(c);
            check(third == (second == c ? -1 : c) && model.open() == third && third >= -1 && third < groups, "Never more than one heading is open");
        }
        for (int bad : new int[] { -1, groups }) {
            boolean refused = false; try { new MenuModel().toggle(bad); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "A heading that does not exist is refused: " + bad);
        }

        // Room, computed from the drawing sizes (not measured on a screen). A 412 x 915 dp phone leaves
        // 867 dp between the bars. In the host render the window was 108 dp taller than the list
        // computed here (its margins, the Close row, the list's padding and pixel rounding).
        int around = 108, room = 915 - 24 - 24 - around; List<String> lines = new ArrayList<>();
        check(MenuModel.heightDp(-1, false) == groups * (MenuModel.HEADING_DP + MenuModel.GAP_DP), "Closed, the menu is six headings tall");
        check(MenuModel.heightDp(-1, false) <= 640 - 24 - 24 - around, "Closed, the six headings fit a 360 x 640 dp phone: " + MenuModel.heightDp(-1, false) + " dp");
        check(MenuModel.heightDp(-1, true) <= 412 - 24 - 24 - around, "Closed, the six headings fit a 915 x 412 dp landscape screen: " + MenuModel.heightDp(-1, true) + " dp");
        for (int g = 0; g < groups; g++) {
            int h = MenuModel.heightDp(g, false);
            check(h == MenuModel.heightDp(-1, false) + MenuModel.items(g, true).length * (MenuModel.ITEM_DP + MenuModel.GAP_DP), "An open heading adds its actions: " + MenuModel.GROUPS[g]);
            check(h <= room, MenuModel.GROUPS[g] + " open fits a 412 x 915 dp phone without scrolling: " + h + " of " + room + " dp");
            lines.add(MenuModel.GROUPS[g] + " " + MenuModel.items(g, true).length + " actions, " + h + " dp");
        }
        check(MenuModel.headingDp(false) >= 48 && MenuModel.headingDp(true) >= 40 && MenuModel.ITEM_DP >= 44, "Headings and actions keep their touch targets (48 dp, 40 dp in landscape, 44 dp)");
        // One more action under Construction (Required words) must still fit.
        check(MenuModel.heightDp(1, false) + MenuModel.ITEM_DP + MenuModel.GAP_DP <= room, "Construction has room for one more action");

        System.out.println("Menu, computed from the drawing sizes (not measured on a screen): closed " + MenuModel.heightDp(-1, false) + " dp (" + MenuModel.heightDp(-1, true) + " dp in landscape); open: " + String.join("; ", lines) + "; room on 412 x 915 dp about " + room + " dp.");
        System.out.println("PASS MenuTest: " + assertions + " assertions; " + offered.size() + " actions under " + groups + " headings, " + ONE_POINT_ZERO.length + " of them from 1.0");
    }
}
