package com.jon.crosswordstudio;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The gallery's use of the layout audit (CrossStudio 1.1): reading layout-audit.json, the state and
 * starter of a layout under each vocabulary profile, data that is stale or malformed, and the
 * gallery's listing and order as pure functions. Model code only; nothing here draws a screen.
 */
public final class LayoutAuditTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static void same(Object actual, Object expected, String message) { check(expected == null ? actual == null : expected.equals(actual), message + ": expected " + expected + ", got " + actual); }

    // A 5 x 6 open layout with two known fills: P has all 26 letters, N lacks Y and Z.
    static final String[] OPEN = {"......", "......", "......", "......", "......"};
    static final String[] P = {"ABCDEF", "GHIJKL", "MNOPQR", "STUVWX", "YZBDAC"};
    static final String[] N = {"ABCDEF", "GHIJKL", "MNOPQR", "STUVWX", "CAEBFD"};
    // The same shape with two corner blocks, and a fill for it that lacks eight letters.
    static final String[] CORNERS = {"#.....", "......", "......", "......", ".....#"};
    static final String[] C = {"#BCDEF", "GHIJKL", "MNOPQR", "GHIJKL", "MNOPQ#"};

    static JSONObject layout(String id, int words, String[] rows) throws Exception {
        return new JSONObject().put("id", id).put("name", id).put("size", 15).put("width", 6).put("height", 5).put("rows", new JSONArray(Arrays.asList(rows)))
            .put("metrics", new JSONObject().put("wordCount", words).put("blocks", 0).put("maxLength", 6).put("threeLetterWords", 0).put("themeCapacity", 0));
    }
    static JSONObject withStarter(JSONObject t, String[] rows) throws Exception { return t.put("fillVerified", true).put("referenceSolutionRows", new JSONArray(Arrays.asList(rows))); }
    static JSONObject fill(String valid, String[] rows) throws Exception {
        JSONObject f = new JSONObject().put("valid", new JSONArray(Arrays.asList(valid.split(","))));
        return rows == null ? f.put("catalog", true) : f.put("rows", new JSONArray(Arrays.asList(rows)));
    }
    static JSONObject entry(String[] rows, String states, JSONObject... fills) throws Exception {
        JSONObject e = new JSONObject().put("g", LayoutAudit.fingerprint(new JSONArray(Arrays.asList(rows)))).put("s", states);
        if (fills.length > 0) e.put("fills", new JSONArray(Arrays.asList(fills)));
        return e;
    }
    static JSONObject file(JSONObject layouts) throws Exception {
        return new JSONObject().put("format", "crossstudio-layout-audit").put("version", 1).put("profiles", new JSONArray(Arrays.asList("familiar", "curated", "clean"))).put("layouts", layouts);
    }
    static LayoutAudit.State state(LayoutAudit a, JSONObject t, String profile) { return a.verdict(t, profile).state; }
    static String text(String[] tokens) { return tokens == null ? null : String.join("", tokens); }
    static String ids(List<JSONObject> list) { StringBuilder s = new StringBuilder(); for (JSONObject t : list) s.append(s.length() > 0 ? "," : "").append(t.optString("id")); return s.toString(); }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args.length > 0 ? args[0] : ".");
        fingerprints();
        statesAndStarters();
        staleAndMalformed();
        marks();
        listing();
        JSONArray catalog = new JSONObject(new String(Files.readAllBytes(root.resolve("fixtures/layout-catalog.json")), StandardCharsets.UTF_8)).getJSONArray("templates");
        shipped(catalog, new String(Files.readAllBytes(root.resolve("fixtures/layout-audit.json")), StandardCharsets.UTF_8));
        System.out.println("PASS LayoutAuditTest: " + assertions + " assertions");
    }

    /** The values on the right were printed by fingerprint() of engine/tools/gallery-audit.mjs for the same rows. */
    static void fingerprints() throws Exception {
        same(LayoutAudit.fingerprint(new JSONArray(Arrays.asList(OPEN))), "265912a1", "open 5 x 6");
        same(LayoutAudit.fingerprint(new JSONArray(Arrays.asList(CORNERS))), "2a8d1b17", "5 x 6 with corner blocks");
        same(LayoutAudit.fingerprint(new JSONArray()), "811c9dc5", "no rows");
        same(LayoutAudit.fingerprint(new JSONArray().put("#")), "260c9112", "one block");
    }

    static void statesAndStarters() throws Exception {
        JSONObject five = withStarter(layout("five", 70, OPEN), N), even = layout("even", 70, OPEN), twin = withStarter(layout("twin", 70, OPEN), N), bare = layout("bare", 70, OPEN);
        JSONObject demo = withStarter(layout("demo", 70, OPEN), N).put("manualRows", new JSONArray(Arrays.asList("......", "......", "......", "......", "CAEBFD")));
        LayoutAudit a = LayoutAudit.parse(file(new JSONObject()
            .put("five", entry(OPEN, "fiq", fill("clean", P).put("from", "clean@1").put("qualifies", true), fill("familiar,clean", N).put("from", "familiar@1").put("missing", "YZ").put("repeats", 2)))
            .put("even", entry(OPEN, "iiu"))
            .put("twin", entry(OPEN, "f-f", fill("familiar,clean", null).put("from", "catalog").put("missing", "YZ")))
            .put("bare", entry(OPEN, "---"))
            .put("demo", entry(OPEN, "q-q", fill("familiar,clean", P).put("qualifies", true), fill("clean", null)))).toString());
        same(a.size(), 5, "five entries"); check(!a.pilot(), "not marked as a pilot");
        // One state per layout and profile, and the fill that backs it.
        same(state(a, five, "familiar"), LayoutAudit.State.FILLED, "five familiar"); same(a.verdict(five, "familiar").missing, "YZ", "what the fill lacks");
        same(a.verdict(five, "familiar").repeats, 2, "repeat count"); check(!a.verdict(five, "familiar").fallback, "from the audit, not the catalog");
        same(state(a, five, "curated"), LayoutAudit.State.IMPOSSIBLE, "five curated");
        same(state(a, five, "clean"), LayoutAudit.State.QUALIFIED, "five clean");
        same(state(a, even, "familiar"), LayoutAudit.State.IMPOSSIBLE, "even familiar"); same(state(a, even, "clean"), LayoutAudit.State.UNFILLED, "even clean");
        same(state(a, twin, "familiar"), LayoutAudit.State.FILLED, "twin familiar"); same(state(a, twin, "curated"), LayoutAudit.State.UNCHECKED, "twin curated");
        for (String profile : new String[] {"familiar", "curated", "clean", "broader"}) same(state(a, bare, profile), LayoutAudit.State.UNCHECKED, "bare " + profile);
        check(a.verdict(five, "clean").fills() && a.verdict(five, "familiar").fills() && !a.verdict(five, "curated").fills() && !a.verdict(even, "clean").fills() && !a.verdict(bare, "clean").fills(), "fills() is true only with a checked fill");
        // The starter is the best fill valid for the profile, as tokens with "." for a block.
        same(text(a.starter(five, "clean")), String.join("", P), "clean starts from the pangram fill");
        same(text(a.starter(five, "familiar")), String.join("", N), "familiar starts from the fill valid for it");
        same(a.starter(five, "clean").length, 30, "one token per square");
        same(text(a.starter(twin, "familiar")), String.join("", N), "a fill kept in the catalog is read from the catalog");
        // No checked fill for the profile: the catalog's reference rows remain the fallback hint, and the state does not claim them.
        same(text(a.starter(five, "curated")), String.join("", N), "catalog rows as fallback hint");
        same(a.starter(even, "clean"), null, "no starter"); same(a.starter(bare, "familiar"), null, "no starter without any fill");
        // Profile fallback. Broader holds every Clean word: Clean's fills serve it, and nothing else is known about it.
        same(state(a, five, "broader"), LayoutAudit.State.QUALIFIED, "broader uses the clean fill"); same(text(a.starter(five, "broader")), String.join("", P), "broader starter");
        same(state(a, twin, "broader"), LayoutAudit.State.FILLED, "broader, filled");
        same(state(a, even, "broader"), LayoutAudit.State.UNCHECKED, "unfilled under Clean says nothing about Broader");
        JSONObject dead = layout("dead", 70, OPEN);
        LayoutAudit b = LayoutAudit.parse(file(new JSONObject().put("dead", entry(OPEN, "iii"))).toString());
        same(state(b, dead, "clean"), LayoutAudit.State.IMPOSSIBLE, "impossible under clean"); same(state(b, dead, "broader"), LayoutAudit.State.UNCHECKED, "impossible under Clean is not a proof for Broader");
        // A profile the file does not know falls back to the catalog's own starter.
        same(state(a, five, "experimental"), LayoutAudit.State.UNCHECKED, "a catalog hint was never checked for an unknown profile");
        same(state(a, even, "experimental"), LayoutAudit.State.UNCHECKED, "unknown profile, no starter"); same(text(a.starter(five, "experimental")), String.join("", N), "unknown profile starter");
        // A layout that opens with demonstration letters is offered only a starter that agrees with them.
        same(state(a, demo, "clean"), LayoutAudit.State.QUALIFIED, "the state is about the blocks");
        same(text(a.starter(demo, "clean")), String.join("", N), "the starter agrees with the typed letters");
        same(text(a.starter(demo, "familiar")), String.join("", N), "no agreeing checked fill: the catalog rows");
        // The profile names of 1.0 puzzle settings.
        same(LayoutAudit.profile(true, 50), "familiar", "familiar"); same(LayoutAudit.profile(false, 50), "clean", "clean"); same(LayoutAudit.profile(false, 40), "broader", "broader");
        same(LayoutAudit.label("curated"), "Curated", "label"); same(LayoutAudit.label("broader"), "Broader", "label");
        same(state(a, null, "clean"), LayoutAudit.State.UNCHECKED, "no layout"); same(a.starter(null, "clean"), null, "no layout, no starter");
    }

    static void staleAndMalformed() throws Exception {
        JSONObject five = withStarter(layout("five", 70, OPEN), N), bare = layout("bare", 70, OPEN);
        // Text that is not an audit this reader knows: an empty audit, and the catalog decides.
        String good = file(new JSONObject().put("five", entry(OPEN, "qqq", fill("familiar,curated,clean", P).put("qualifies", true)))).toString();
        same(state(LayoutAudit.parse(good), five, "curated"), LayoutAudit.State.QUALIFIED, "the well-formed file is read");
        check(good.contains("\"version\":1") && good.contains("crossstudio-layout-audit"), "the two edits below change the text");
        String listed = file(new JSONObject()).put("layouts", new JSONArray().put(entry(OPEN, "qqq", fill("familiar,curated,clean", P).put("qualifies", true)))).toString();
        for (String bad : new String[] {null, "", "not json", "[]", "{}", good.substring(0, good.length() / 2), good.replace("\"version\":1", "\"version\":2"),
                good.replace("crossstudio-layout-audit", "something-else"), listed, "{\"format\":\"crossstudio-layout-audit\",\"version\":1,\"profiles\":7,\"layouts\":{}}"}) {
            LayoutAudit a = LayoutAudit.parse(bad);
            same(a.size(), 0, "nothing is read from: " + bad);
            same(state(a, five, "curated"), LayoutAudit.State.UNCHECKED, "catalog alone gives no current profile verdict");
            same(state(a, bare, "curated"), LayoutAudit.State.UNCHECKED, "no evidence, no claim");
            same(a.starter(five, "curated"), null, "no unchecked starter offered for an unreadable audit"); same(a.starter(bare, "curated"), null, "nothing to offer");
        }
        same(LayoutAudit.empty().size(), 0, "empty audit");
        // An entry made for other blocks is stale: the layout falls back to the catalog and no state is claimed from it.
        JSONObject moved = withStarter(layout("five", 70, CORNERS), C);
        LayoutAudit a = LayoutAudit.parse(good);
        same(state(a, moved, "curated"), LayoutAudit.State.UNCHECKED, "stale geometry cannot certify a fill");
        same(text(a.starter(moved, "curated")), ".BCDEFGHIJKLMNOPQRGHIJKLMNOPQ.", "stale entry: the layout's own rows, blocks as dots");
        same(state(a, layout("five", 70, CORNERS), "curated"), LayoutAudit.State.UNCHECKED, "stale entry and no catalog starter");
        // Entries the reader cannot trust are left out one by one; the others stay.
        JSONObject layouts = new JSONObject()
            .put("ok", entry(OPEN, "f-f", fill("familiar,clean", N)))
            .put("short", entry(OPEN, "qq", fill("familiar,clean", P).put("qualifies", true)))
            .put("letters", entry(OPEN, "qXq", fill("familiar,clean", P).put("qualifies", true)))
            .put("nokey", new JSONObject().put("s", "qqq"))
            .put("text", "qqq");
        a = LayoutAudit.parse(file(layouts).toString());
        same(a.size(), 1, "one usable entry of five");
        same(state(a, layout("ok", 70, OPEN), "familiar"), LayoutAudit.State.FILLED, "the good entry is used");
        for (String id : new String[] {"short", "letters", "nokey", "text"}) same(state(a, layout(id, 70, OPEN), "familiar"), LayoutAudit.State.UNCHECKED, "bad entry " + id);
        // Fills that do not fit the layout are skipped, and a state is never trusted without its fill.
        String[] wide = {"ABCDEFG", "GHIJKL", "MNOPQR", "STUVWX", "YZBDAC"}, lower = {"abcdef", "GHIJKL", "MNOPQR", "STUVWX", "YZBDAC"}, blocked = {"#BCDEF", "GHIJKL", "MNOPQR", "STUVWX", "YZBDAC"}, four = {"ABCDEF", "GHIJKL", "MNOPQR", "STUVWX"};
        for (String[] rows : new String[][] {wide, lower, blocked, four}) {
            a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "qqq", fill("familiar,curated,clean", rows).put("qualifies", true)))).toString());
            same(state(a, layout("x", 70, OPEN), "curated"), LayoutAudit.State.UNCHECKED, "a fill that does not fit is not a fill: " + rows[0]);
            same(a.starter(layout("x", 70, OPEN), "curated"), null, "and is not offered");
        }
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(CORNERS, "qqq", fill("familiar,curated,clean", P).put("qualifies", true)))).toString());
        same(state(a, layout("x", 70, CORNERS), "curated"), LayoutAudit.State.UNCHECKED, "letters where the layout has blocks are not a fill"); same(a.starter(layout("x", 70, CORNERS), "curated"), null, "and are not offered");
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "qqq", fill("familiar,curated,clean", wide).put("qualifies", true), fill("curated", N)))).toString());
        same(state(a, layout("x", 70, OPEN), "curated"), LayoutAudit.State.FILLED, "the next fill that fits is used"); same(a.verdict(layout("x", 70, OPEN), "curated").missing, "YZ", "its letters are counted here");
        same(state(a, layout("x", 70, OPEN), "familiar"), LayoutAudit.State.UNCHECKED, "but only for the profiles it is valid for");
        // A fill that is said to qualify but lacks letters is shown for what it is.
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "qqq", fill("familiar,curated,clean", N).put("qualifies", true)))).toString());
        same(state(a, layout("x", 70, OPEN), "clean"), LayoutAudit.State.FILLED, "letters are counted, not believed"); same(a.verdict(layout("x", 70, OPEN), "clean").missing, "YZ", "counted letters");
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "qqq", fill("familiar,curated,clean", P).put("qualifies", true).put("repeats", 1)))).toString());
        same(state(a, layout("x", 70, OPEN), "clean"), LayoutAudit.State.FILLED, "a fill with a repeat does not qualify");
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "fff", fill("familiar,curated,clean", P).put("qualifies", true)))).toString());
        same(state(a, layout("x", 70, OPEN), "clean"), LayoutAudit.State.FILLED, "the weaker of the state and the fill"); same(a.verdict(layout("x", 70, OPEN), "clean").missing, "", "nothing missing");
        // A state that contradicts its fills is not trusted either way.
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "iii", fill("familiar,curated,clean", P).put("qualifies", true))).put("y", entry(OPEN, "qqq"))).toString());
        same(state(a, layout("x", 70, OPEN), "clean"), LayoutAudit.State.UNCHECKED, "impossible, yet a fill: not trusted");
        same(state(a, layout("y", 70, OPEN), "clean"), LayoutAudit.State.UNCHECKED, "qualified, yet no fill: not trusted");
        // A fill kept in the catalog needs the catalog to still hold it.
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "fff", fill("familiar,curated,clean", null)))).toString());
        same(state(a, layout("x", 70, OPEN), "clean"), LayoutAudit.State.UNCHECKED, "catalog fill gone"); same(state(a, withStarter(layout("x", 70, OPEN), N), "clean"), LayoutAudit.State.FILLED, "catalog fill present");
        a = LayoutAudit.parse(file(new JSONObject().put("x", entry(OPEN, "fff", new JSONObject().put("rows", new JSONArray(Arrays.asList(N))), new JSONObject().put("valid", new JSONArray().put("clean"))))).toString());
        same(state(a, layout("x", 70, OPEN), "clean"), LayoutAudit.State.UNCHECKED, "a fill without profiles or without rows is dropped");
    }

    static void marks() {
        LayoutAudit.Verdict[] all = {
            new LayoutAudit.Verdict(LayoutAudit.State.QUALIFIED, "", 0, false), new LayoutAudit.Verdict(LayoutAudit.State.FILLED, "JQ", 1, false),
            new LayoutAudit.Verdict(LayoutAudit.State.FILLED, "", 0, true), new LayoutAudit.Verdict(LayoutAudit.State.UNCHECKED, "", 0, false),
            new LayoutAudit.Verdict(LayoutAudit.State.UNFILLED, "", 0, false), new LayoutAudit.Verdict(LayoutAudit.State.IMPOSSIBLE, "", 0, false)};
        List<String> seen = new ArrayList<>(), heard = new ArrayList<>();
        for (LayoutAudit.Verdict v : all) {
            String mark = v.mark(), spoken = v.spoken();
            // A symbol and words, so the state never rests on color; and a plain sentence for a screen reader.
            // The cross was U+2715 at first. It is now U+00D7, which the app already draws ("15 × 15"): no
            // device was at hand to confirm that every phone has a glyph for U+2715. The check is as strict.
            check(mark.matches("[✓×?] \\S.*") && mark.length() <= 40, "a symbol, then a few words: " + mark);
            check(spoken.matches("[A-Z][A-Za-z0-9 ,]+"), "spoken text has no symbols: " + spoken);
            check(!seen.contains(mark) && !heard.contains(spoken), "every state reads differently: " + mark);
            check(!mark.contains("guarantee") && !spoken.contains("guarantee"), "no promise");
            seen.add(mark); heard.add(spoken);
        }
        same(all[0].mark(), "✓ All 26 letters · no repeats", "qualified");
        same(all[1].mark(), "✓ Fills · no J Q · 1 repeat", "filled, with what it misses");
        same(all[1].spoken(), "Verified fill, missing J, Q, 1 repeated word", "filled, spoken");
        same(new LayoutAudit.Verdict(LayoutAudit.State.FILLED, "", 3, false).mark(), "✓ Fills · 3 repeats", "repeats only");
        same(new LayoutAudit.Verdict(LayoutAudit.State.FILLED, "JKQVXYZ", 0, false).mark(), "✓ Fills · 7 letters short", "many letters stay compact");
        same(all[5].mark(), "× No fill exists", "impossible"); same(all[4].mark(), "? No fill found", "unfilled"); same(all[3].mark(), "? Not tested", "unchecked");
        // An unfilled layout is never described as impossible.
        check(!all[4].spoken().toLowerCase().contains("impossible") && !all[4].mark().contains("No fill exists"), "unfilled is not a proof");
    }

    static void listing() throws Exception {
        // Six layouts of one size; the word counts make the other sorts visible.
        JSONObject qualified = layout("q", 76, OPEN), filled = layout("f", 72, OPEN), unchecked = layout("n", 70, OPEN), unfilled = layout("u", 74, OPEN), impossible = layout("i", 68, OPEN), second = layout("a", 78, OPEN);
        JSONArray catalog = new JSONArray(Arrays.asList(impossible, unfilled, unchecked, filled, qualified, second));
        LayoutAudit a = LayoutAudit.parse(file(new JSONObject()
            .put("q", entry(OPEN, "qqq", fill("familiar,curated,clean", P).put("qualifies", true)))
            .put("a", entry(OPEN, "qqq", fill("familiar,curated,clean", P).put("qualifies", true)))
            .put("f", entry(OPEN, "fff", fill("familiar,curated,clean", N)))
            .put("n", entry(OPEN, "---")).put("u", entry(OPEN, "uuu")).put("i", entry(OPEN, "iiq", fill("clean", P).put("qualifies", true)))).toString());
        check(LayoutFilter.tier(LayoutAudit.State.QUALIFIED) < LayoutFilter.tier(LayoutAudit.State.FILLED) && LayoutFilter.tier(LayoutAudit.State.FILLED) < LayoutFilter.tier(LayoutAudit.State.UNCHECKED)
            && LayoutFilter.tier(LayoutAudit.State.UNCHECKED) == LayoutFilter.tier(LayoutAudit.State.UNFILLED) && LayoutFilter.tier(LayoutAudit.State.UNFILLED) < LayoutFilter.tier(LayoutAudit.State.IMPOSSIBLE), "order of the states");
        LayoutFilter f = new LayoutFilter(); f.size = 15;
        LayoutFilter.Listing defaultList = f.list(catalog, a, "curated");
        same(ids(defaultList.shown), "a,q,f,n,u,i", "all structural matches appear by default, verified first");
        f.starterOnly = true;
        LayoutFilter.Listing d = f.list(catalog, a, "curated");
        same(ids(d.shown), "a,q,f", "checked only"); same(d.hidden, 3, "hidden count");
        // The count line says how many are shown and how many are held back. It still begins as in 1.0
        // ("N layouts · 15 × 15"), which the device smoke script reads.
        same(f.countLine(d, "curated"), "3 layouts · 15 × 15 · 3 hidden · Curated list · sorted by recommended", "count line, default view");
        // Show all: everything comes back, impossible layouts last; nothing is ever removed.
        f.starterOnly = false; LayoutFilter.Listing all = f.list(catalog, a, "curated");
        same(ids(all.shown), "a,q,f,n,u,i", "show all, recommended order"); same(all.hidden, 0, "nothing hidden");
        same(f.countLine(all, "curated"), "6 layouts · 15 × 15 · 0 hidden · Curated list · sorted by recommended", "count line, show all");
        same(all.shown.size(), f.apply(catalog).size(), "show all lists what the filters alone match");
        // The list follows the active profile.
        f.starterOnly = true; same(ids(f.list(catalog, a, "clean").shown), "a,i,q,f", "under Clean the fifth layout has a qualifying fill");
        same(f.list(catalog, a, "clean").hidden, 2, "hidden under Clean");
        // The other sorts keep their own order within what is shown.
        f.sort = 1; same(ids(f.list(catalog, a, "curated").shown), "f,q,a", "fewest words"); f.starterOnly = false; same(ids(f.list(catalog, a, "curated").shown), "i,n,f,u,q,a", "fewest words, all");
        f.sort = 2; same(ids(f.list(catalog, a, "curated").shown), "a,q,u,f,n,i", "most words, all");
        f.sort = 8; f.favorites.add("u"); f.favorites.add("f"); same(ids(f.list(catalog, a, "curated").shown), "f,u,a,q,n,i", "favorites first, then recommended");
        f.favoritesOnly = true; f.starterOnly = true; d = f.list(catalog, a, "curated"); same(ids(d.shown), "f", "favorites only, verified"); same(d.hidden, 1, "one favorite is hidden");
        f.favoritesOnly = false; f.favorites.clear(); f.sort = 0;
        // Other filters still decide first: a layout they exclude is neither shown nor counted as hidden.
        f.maxWords = 73; d = f.list(catalog, a, "curated"); same(ids(d.shown), "f", "word filter"); same(d.hidden, 2, "hidden within the filter"); f.maxWords = 0;
        f.publisher = 1; f.kind = 2; d = f.list(catalog, a, "curated"); same(ids(d.shown), "f", "NYT themeless keeps 72 words or fewer"); same(d.hidden, 2, "hidden within the publisher limit");
        same(f.countLine(d, "curated"), "1 layout · 15 × 15 · 2 hidden · Curated list · New York Times · themeless · sorted by recommended", "count line with a publisher and a type");
        f.publisher = 0; f.kind = 0; f.size = 21; d = f.list(catalog, a, "curated"); same(d.shown.size() + d.hidden, 0, "another size");
        same(f.countLine(d, "familiar"), "0 layouts · 21 × 21 · 0 hidden · Familiar list · sorted by recommended", "count line of an empty list"); f.size = 15;
        f.starterOnly = true; d = f.list(catalog, a, "curated"); same(ids(d.shown), "a,q,f", "starter only"); same(d.hidden, 3, "unverified matches are counted");
        check(LayoutFilter.fromJson(f.toJson(), 15).starterOnly, "verified only persists");
        f.reset(); check(!f.starterOnly && f.size == 15, "reset returns to all layouts");
        same(ids(f.list(catalog, a, "curated").shown), "a,q,f,n,u,i", "reset includes unknown and impossible with their own marks");
        JSONArray plain = new JSONArray(Arrays.asList(withStarter(layout("s", 70, OPEN), N), layout("t", 70, OPEN)));
        d = f.list(plain, LayoutAudit.empty(), "curated"); same(d.shown.size(), 2, "no audit still shows all structural matches");
        f.starterOnly = true; d = f.list(plain, LayoutAudit.empty(), "curated"); same(d.hidden, 2, "a catalog hint is not a checked starter"); same(d.shown.size(), 0, "honest empty checked view");
    }

    /** The packaged audit against the packaged catalog: whatever run produced it, it must be consistent with the layouts. */
    static void shipped(JSONArray catalog, String text) throws Exception {
        check(text.length() < 500000, "the audit file stays well under 500 KB: " + text.length());
        LayoutAudit a = LayoutAudit.parse(text);
        same(a.size(), catalog.length(), "an entry for every catalog layout");
        same(LayoutAudit.fingerprint(catalogLayout(catalog, "open-15-4").getJSONArray("rows")), "ac2953d5", "the tool's fingerprint of open-15-4");
        int[] sizes = {15, 21}; String[] profiles = {"familiar", "curated", "clean", "broader"};
        int verified = 0, qualified = 0;
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject t = catalog.getJSONObject(i); int n = t.getInt("size");
            for (String profile : profiles) {
                LayoutAudit.Verdict v = a.verdict(t, profile); String[] starter = a.starter(t, profile);
                check(!v.fallback, "no stale entry: " + t.getString("id"));
                if (starter != null) {
                    same(starter.length, n * n, "starter size " + t.getString("id"));
                    for (int c = 0; c < starter.length; c++) check(starter[c].equals(".") == (t.getJSONArray("rows").getString(c / n).charAt(c % n) == '#') && starter[c].matches("[A-Z.]"), "starter fits the blocks of " + t.getString("id"));
                }
                if (v.fills()) { verified++; check(starter != null, "a verified layout has a starter: " + t.getString("id") + " " + profile); }
                if (v.state == LayoutAudit.State.QUALIFIED && !t.has("manualRows")) {
                    qualified++; boolean[] seen = new boolean[26]; for (String s : starter) if (!s.equals(".")) seen[s.charAt(0) - 'A'] = true;
                    for (boolean b : seen) check(b, "a qualifying starter has all 26 letters: " + t.getString("id") + " " + profile);
                }
            }
        }
        check(verified > 0 && qualified > 0, "the file holds verified layouts");
        // The reader and the tool agree: the states read here are the ones the tool counted when it wrote
        // the file. Broader reads Clean's checked fills and knows nothing else.
        JSONObject counts = new JSONObject(text).getJSONObject("counts");
        LayoutAudit.State[] states = {LayoutAudit.State.QUALIFIED, LayoutAudit.State.FILLED, LayoutAudit.State.UNFILLED, LayoutAudit.State.IMPOSSIBLE, LayoutAudit.State.UNCHECKED};
        String[] letters = {"q", "f", "u", "i", "-"};
        for (String profile : profiles) {
            int[] n = new int[states.length];
            for (int i = 0; i < catalog.length(); i++) { LayoutAudit.State s = a.verdict(catalog.getJSONObject(i), profile).state; for (int k = 0; k < states.length; k++) if (states[k] == s) n[k]++; }
            JSONObject told = counts.getJSONObject(profile.equals("broader") ? "clean" : profile);
            for (int k = 0; k < states.length; k++) {
                if (profile.equals("broader")) same(n[k], k < 2 ? told.getInt(letters[k]) : k < 4 ? 0 : told.getInt("u") + told.getInt("i") + told.getInt("-"), "Broader reads Clean's fills: " + states[k]);
                else same(n[k], told.getInt(letters[k]), "the reader's count of " + states[k] + " under " + profile + " is the tool's");
            }
        }
        for (boolean persisted : new boolean[]{false, true}) for (LayoutAudit sample : new LayoutAudit[]{a, LayoutAudit.empty()}) {
            JSONObject saved = new JSONObject().put("size",15).put("publisher",1).put("kind",2).put("showAll",false).put("starterOnly",persisted);
            LayoutFilter filters = LayoutFilter.fromJson(saved,21);
            LayoutFilter.Listing matches = filters.list(catalog,sample,"curated");
            int checked = sample == a ? 23 : 0;
            same(matches.shown.size(),persisted ? checked : 36,"reported NYT themeless listing");
            same(matches.hidden,persisted ? 36-checked : 0,"all structural matches accounted for");
            filters.starterOnly = false;
            same(filters.list(catalog,sample,"curated").shown.size(),36,"reveal unverified without altering NYT limit");
            filters.favoritesOnly = true; filters.maxWords = 68; filters.favorites.add("themeless-15-001");
            LayoutFilter restored = LayoutFilter.fromJson(filters.toJson(),21);
            same(ids(restored.list(catalog,sample,"curated").shown),"themeless-15-001","favorite, type and numeric filter survive");
            restored.maxWords = 5; same(restored.list(catalog,sample,"curated").shown.size(),0,"impossible numeric filter is preserved");
        }
        // The gallery opens on a list that is not empty, and Show all returns every layout of the size.
        for (int size : sizes) for (String profile : profiles) {
            LayoutFilter f = new LayoutFilter(); f.size = size; f.starterOnly = true; LayoutFilter.Listing d = f.list(catalog, a, profile);
            check(!d.shown.isEmpty(), "default list for " + size + " " + profile);
            for (JSONObject t : d.shown) check(a.verdict(t, profile).fills(), "the default list holds only verified layouts");
            for (int i = 1; i < d.shown.size(); i++) check(LayoutFilter.tier(a.verdict(d.shown.get(i - 1), profile).state) <= LayoutFilter.tier(a.verdict(d.shown.get(i), profile).state), "both requirements first");
            f.starterOnly = false; int total = f.apply(catalog).size(); same(d.shown.size() + d.hidden, total, "shown plus hidden is everything that matches");
            f.starterOnly = false; LayoutFilter.Listing all = f.list(catalog, a, profile); same(all.shown.size(), total, "show all"); same(all.hidden, 0, "none hidden");
            for (int i = 1; i < all.shown.size(); i++) check(LayoutFilter.tier(a.verdict(all.shown.get(i - 1), profile).state) <= LayoutFilter.tier(a.verdict(all.shown.get(i), profile).state), "verified layouts lead the full list and impossible ones end it");
        }
    }

    static JSONObject catalogLayout(JSONArray catalog, String id) throws Exception {
        for (int i = 0; i < catalog.length(); i++) if (catalog.getJSONObject(i).getString("id").equals(id)) return catalog.getJSONObject(i);
        throw new AssertionError("no layout " + id);
    }
}
