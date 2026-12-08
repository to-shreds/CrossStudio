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

/** 1.0 model checks: shared publisher rules, gallery filters, test-solve isolation, vocabulary tracking, saved review state. */
public final class OnePointZeroTest {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static boolean contains(List<String> list, String text) { for (String s : list) if (s.contains(text)) return true; return false; }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args.length > 0 ? args[0] : ".");
        rules();
        JSONArray catalog = new JSONObject(new String(Files.readAllBytes(root.resolve("fixtures/layout-catalog.json")), StandardCharsets.UTF_8)).getJSONArray("templates");
        galleryMatchesSubmissionDesk(catalog);
        filters(catalog);
        solve(catalog);
        vocabulary(catalog);
        saved();
        System.out.println("PASS OnePointZeroTest: " + assertions + " assertions");
    }

    static void rules() {
        SubmissionProfiles.Publisher NYT = SubmissionProfiles.Publisher.NYT, WSJ = SubmissionProfiles.Publisher.WSJ, LAT = SubmissionProfiles.Publisher.LAT;
        check(PublisherRules.fit(NYT, 15, false, 78) == PublisherRules.Fit.FITS && PublisherRules.fit(NYT, 15, false, 79) == PublisherRules.Fit.EXCEPTION, "NYT themed 78");
        check(PublisherRules.fit(NYT, 15, true, 72) == PublisherRules.Fit.FITS && PublisherRules.fit(NYT, 15, true, 73) == PublisherRules.Fit.EXCEPTION, "NYT themeless 72");
        check(PublisherRules.fit(NYT, 21, false, 140) == PublisherRules.Fit.FITS && PublisherRules.fit(NYT, 21, false, 144) == PublisherRules.Fit.EXCEPTION, "NYT Sunday 140, above is an exception");
        check(PublisherRules.fit(WSJ, 21, false, 140) == PublisherRules.Fit.FITS && PublisherRules.fit(WSJ, 21, false, 141) == PublisherRules.Fit.EXCEPTION
            && PublisherRules.fit(WSJ, 21, false, 144) == PublisherRules.Fit.EXCEPTION && PublisherRules.fit(WSJ, 21, false, 145) == PublisherRules.Fit.OVER, "WSJ 140 normal, 144 exceptional");
        check(PublisherRules.fit(WSJ, 15, true, 70) == PublisherRules.Fit.UNKNOWN, "WSJ themeless has no invented cap");
        check(PublisherRules.fit(WSJ, 15, false, 79) == PublisherRules.Fit.OVER, "WSJ daily 78");
        check(PublisherRules.fit(LAT, 21, false, 144) == PublisherRules.Fit.FITS && PublisherRules.fit(LAT, 21, false, 145) == PublisherRules.Fit.OVER, "LAT Sunday 144");
        check(PublisherRules.fit(LAT, 15, true, 73) == PublisherRules.Fit.OVER, "LAT themeless 72");
        check(!PublisherRules.rebusAllowed(LAT) && PublisherRules.rebusAllowed(NYT) && PublisherRules.rebusAllowed(WSJ), "LAT one letter per square");
        check(PublisherRules.fit(SubmissionProfiles.Publisher.GENERAL, 21, false, 200) == PublisherRules.Fit.FITS, "General has no word limit");
        check(!PublisherRules.explain(NYT, 15, false, 80).contains("pangram"), "No pangram is attributed to a publisher");
    }

    static SubmissionData filled(JSONObject t, boolean themeless) throws Exception {
        int n = t.getInt("size"); SubmissionData d = new SubmissionData(n); JSONArray rows = t.getJSONArray("rows");
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) d.cells[y * n + x] = rows.getString(y).charAt(x) == '#' ? "." : "A";
        d.themeless = themeless; return d;
    }

    /** The gallery's publisher outcome equals the submission desk's word-count outcome for every layout. */
    static void galleryMatchesSubmissionDesk(JSONArray catalog) throws Exception {
        int compared = 0;
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject t = catalog.getJSONObject(i);
            for (int pub = 1; pub <= 3; pub++) for (int kind = 1; kind <= 2; kind++) {
                LayoutFilter f = new LayoutFilter(); f.size = t.getInt("size"); f.publisher = pub; f.kind = kind;
                SubmissionProfiles.Publisher p = f.target(); boolean themeless = kind == 2;
                SubmissionProfiles.Report r = SubmissionProfiles.preflight(filled(t, themeless), p);
                check(r.words == LayoutFilter.words(t), "catalog word count matches the desk for " + t.getString("id"));
                PublisherRules.Fit fit = f.fit(t);
                if (p == SubmissionProfiles.Publisher.NYT) check((fit == PublisherRules.Fit.EXCEPTION) == contains(r.exceptions, "exceeds the usual"), "NYT " + t.getString("id"));
                if (p == SubmissionProfiles.Publisher.WSJ) {
                    check((fit == PublisherRules.Fit.OVER) == contains(r.errors, "maximum"), "WSJ over " + t.getString("id"));
                    check((fit == PublisherRules.Fit.EXCEPTION) == contains(r.warnings, "141–144"), "WSJ exception " + t.getString("id"));
                    if (themeless && f.size == 15) check(fit == PublisherRules.Fit.UNKNOWN && contains(r.warnings, "Check with the editor"), "WSJ themeless unknown " + t.getString("id"));
                }
                if (p == SubmissionProfiles.Publisher.LAT) check((fit == PublisherRules.Fit.OVER) == contains(r.errors, "maximum is"), "LAT " + t.getString("id"));
                check(f.matches(t) == (fit != PublisherRules.Fit.OVER && fit != PublisherRules.Fit.EXCEPTION && kindOk(f, t)), "gallery keeps exactly the fitting layouts " + t.getString("id"));
                compared++;
            }
        }
        check(compared >= 6 * 48, "every layout compared");
    }
    static boolean kindOk(LayoutFilter f, JSONObject t) { return !(f.kind == 1 && LayoutFilter.kindOf(t).equals("themeless")) && !(f.kind == 2 && LayoutFilter.kindOf(t).equals("themed")); }

    static void filters(JSONArray catalog) throws Exception {
        LayoutFilter f = new LayoutFilter(); f.size = 15;
        int all15 = f.apply(catalog).size(); check(all15 > 0, "15 x 15 layouts exist");
        f.minWords = 999; check(f.apply(catalog).isEmpty(), "an impossible filter gives an empty result, not an error");
        f.reset(); check(f.apply(catalog).size() == all15 && f.size == 15, "reset restores every layout and keeps the size");
        f.size = 21; f.publisher = 1; List<JSONObject> nyt = f.apply(catalog);
        for (JSONObject t : nyt) check(LayoutFilter.words(t) <= 140, "NYT Sunday filter keeps 140 or fewer by default");
        f.includeExceptions = true; check(f.apply(catalog).size() >= nyt.size(), "exceptions are opt-in");
        boolean any144 = false; for (JSONObject t : f.apply(catalog)) if (LayoutFilter.words(t) > 140) any144 = true;
        check(any144, "141 to 144 word Sunday layouts appear only with exceptions on");
        f.reset(); f.size = 21; f.publisher = 3; for (JSONObject t : f.apply(catalog)) check(LayoutFilter.words(t) <= 144, "LAT Sunday 144");
        // Ties resolve by the stable identifier, so the same filter always gives the same order.
        f.reset(); f.size = 15; f.sort = 1; List<JSONObject> a = f.apply(catalog), b = f.apply(catalog);
        for (int i = 0; i < a.size(); i++) check(a.get(i).getString("id").equals(b.get(i).getString("id")), "stable order");
        for (int i = 1; i < a.size(); i++) {
            int w0 = LayoutFilter.words(a.get(i - 1)), w1 = LayoutFilter.words(a.get(i));
            check(w0 < w1 || w0 == w1 && a.get(i - 1).getString("id").compareTo(a.get(i).getString("id")) < 0, "ascending words, ties by id");
        }
        f.sort = 0; f.starterOnly = true; for (JSONObject t : f.apply(catalog)) check(LayoutFilter.starter(t), "starter-only filter");
        f.starterOnly = false; String first = f.apply(catalog).get(0).getString("id"); f.favorites.add(first); f.favoritesOnly = true;
        check(f.apply(catalog).size() == 1, "favorites only");
        f.used("x"); f.used(first); check(f.recent.get(0).equals(first), "recent list keeps the newest first");
        LayoutFilter g = LayoutFilter.fromJson(new JSONObject(f.toJson().toString()), 21);
        check(g.size == 15 && g.favoritesOnly && g.favorites.contains(first) && g.recent.get(0).equals(first), "filters and favorites persist");
        g.chooseDay(7); check(g.size == 21, "Sunday selects 21 x 21");
        g.chooseDay(1); check(g.size == 15, "a weekday selects 15 x 15");
        f.reset(); f.size = 15; f.minThemeSlot = 15;
        for (JSONObject t : f.apply(catalog)) { int n = 0; for (int s : LayoutFilter.themeSlots(t)) if (s >= 15) n++; check(n >= 2, "theme slot filter"); }
        int labelled = 0; for (int i = 0; i < catalog.length(); i++) { String label = LayoutFilter.fillLabel(catalog.getJSONObject(i)); check(!label.contains("guaranteed") && !label.isEmpty(), "fill labels never promise a fill"); labelled++; }
        check(labelled == catalog.length(), "every layout has a fill label");
    }

    static Puzzle puzzleFrom(JSONObject t, boolean typed) throws Exception {
        int n = t.getInt("size"); Puzzle p = new Puzzle(n); JSONArray rows = t.getJSONArray("rows"), witness = t.getJSONArray("referenceSolutionRows");
        String[] values = new String[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int i = y * n + x; p.blocks[i] = rows.getString(y).charAt(x) == '#'; values[i] = p.blocks[i] ? "." : String.valueOf(witness.getString(y).charAt(x)); }
        if (typed) { for (int i = 0; i < values.length; i++) if (!p.blocks[i]) p.setManualToken(i, values[i]); }
        else p.setWitness(values);
        return p;
    }

    static JSONObject starter(JSONArray catalog, int size) throws Exception {
        for (int i = 0; i < catalog.length(); i++) { JSONObject t = catalog.getJSONObject(i); if (t.getInt("size") == size && LayoutFilter.starter(t)) return t; }
        throw new AssertionError("no starter of size " + size);
    }

    static void solve(JSONArray catalog) throws Exception {
        for (int size : new int[] { 15, 21 }) {
            Puzzle p = puzzleFrom(starter(catalog, size), true);
            int rebusCell = -1; for (int i = 0; i < p.manual.length; i++) if (!p.blocks[i]) { rebusCell = i; break; }
            p.setManualToken(rebusCell, "STAR"); p.circles[rebusCell + 1] = !p.blocks[rebusCell + 1];
            Puzzle.Entry first = p.entries().get(0); p.setClue(first, "A clue", p.displayedWord(first));
            String before = ProjectStore.encode(p).toString();
            SolveSession s = new SolveSession(p);
            check(SolveSession.ready(p), "complete grid can be test-solved");
            check(s.filled() == 0 && !s.full(), "the solve starts blank");
            for (int i = 0; i < s.entries.length; i++) if (!s.blocks[i]) s.enter(i, s.solution[i]);
            check(s.full() && s.solved(), "every right token solves it " + size);
            s.enter(rebusCell, "S"); check(!s.solved() && s.wrong(Arrays.asList(rebusCell)).contains(rebusCell), "a rebus square needs every letter");
            s.enter(rebusCell, "star"); check(s.correct(rebusCell), "rebus entry is case-insensitive");
            int other = rebusCell + 1; while (s.blocks[other]) other++;
            String right = s.solution[other]; s.enter(other, right.equals("Q") ? "Z" : "Q");
            check(s.wrong(Arrays.asList(other)).size() == 1 && !s.solved(), "a wrong letter is found by check");
            List<Integer> blankOnes = new ArrayList<>(); int third = other + 1; while (s.blocks[third]) third++; s.enter(third, ""); blankOnes.add(third);
            check(s.wrong(blankOnes).isEmpty(), "empty squares are not marked wrong");
            s.reveal(Arrays.asList(other)); check(s.correct(other) && s.revealed[other] && s.everRevealed, "reveal fills the right token");
            s.enter(other, "Q"); check(s.correct(other), "a revealed square stays revealed");
            JSONObject saved = s.toJson();
            SolveSession again = new SolveSession(p); check(again.restore(saved) && again.correct(other) && again.revealed[other], "progress restores for the same grid");
            Puzzle changed = p.copy(); changed.setManualToken(third, s.solution[third].equals("A") ? "B" : "A");
            check(!new SolveSession(changed).restore(saved), "progress for a different grid is discarded");
            s.reset(); check(s.filled() == 0 && !s.everRevealed, "reset clears only the solve");
            Puzzle display = s.displayPuzzle(p); display.setManualToken(third, "Z");
            check(ProjectStore.encode(p).toString().equals(before), "solving, checking, revealing and resetting never change the construction " + size);
        }
    }

    static void vocabulary(JSONArray catalog) throws Exception {
        JSONObject t = starter(catalog, 15);
        Puzzle a = puzzleFrom(t, false), b = puzzleFrom(t, false), typed = puzzleFrom(t, true);
        a.id = "a"; b.id = "b"; typed.id = "typed";
        Puzzle.Entry e0 = a.entries().get(0); String word = a.displayedWord(e0);
        b.themeWords.add(new Puzzle.ThemeWord(word, false));
        VocabularyTracker v = new VocabularyTracker();
        v.record(a); v.record(a); v.record(a); v.record(b); v.record(typed);
        check(VocabularyTracker.contribution(typed).isEmpty(), "answers typed by hand are never counted");
        check(!VocabularyTracker.contribution(b).contains(word) && VocabularyTracker.contribution(a).contains(word), "theme answers are not counted");
        Puzzle current = puzzleFrom(t, false); current.id = "current";
        check(v.counts("current").get(word) == 1, "repeated saves of one puzzle count once");
        String shared = a.displayedWord(a.entries().get(1));
        check(v.counts("current").get(shared) == 2, "two puzzles using an answer count twice");
        check(v.overused(current, 2).contains(shared) && !v.overused(current, 3).contains(shared), "threshold applies to other puzzles");
        check(!v.counts("a").containsKey(word), "a puzzle does not count against itself");
        current.vocabularyOptOut = true; check(v.overused(current, 1).isEmpty(), "per-puzzle opt-out gets no reuse preference");
        a.vocabularyOptOut = true; v.record(a); check(v.counts("current").get(shared) == null || v.counts("current").get(shared) == 1, "an opted-out puzzle stops counting");
        v.retain(Arrays.asList("b")); check(v.puzzles() == 1, "deleted puzzles drop out");
        VocabularyTracker w = VocabularyTracker.fromJson(new JSONObject(v.toJson().toString())); check(w.puzzles() == 1 && w.counts("x").equals(v.counts("x")), "index persists");
        w.clear(); check(w.isEmpty(), "clear forgets the counts");
    }

    static void saved() throws Exception {
        Puzzle p = new Puzzle(15); p.dismissed.add("weak:OREO"); p.dismissed.add("cross:17"); p.vocabularyOptOut = true;
        Puzzle back = ProjectStore.decode(ProjectStore.encode(p));
        check(back.dismissed.equals(p.dismissed) && back.vocabularyOptOut, "dismissed advisories and the tracking opt-out are saved");
        JSONObject legacy = ProjectStore.encode(new Puzzle(15)); check(!legacy.has("dismissedAdvisories") && !legacy.has("vocabularyOptOut"), "nothing new is written when unused");
        JSONObject forged = ProjectStore.encode(p); forged.put("dismissedAdvisories", new JSONArray().put("bad key with spaces").put("near:SET"));
        check(ProjectStore.decode(forged).dismissed.size() == 1, "malformed advisory keys are ignored");
    }
}
