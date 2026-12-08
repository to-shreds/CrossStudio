package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Puzzle Quality: one compact list of what needs attention. Facts (counted from the grid) are kept
 * apart from heuristics (word-frequency advisories), and Jon's own requirements apart from publisher
 * rules. Nothing here is a difficulty, obscurity or originality score.
 */
public final class QualityScreen extends LinearLayout {
    public interface Host {
        void back();
        void showEntry(Puzzle.Entry entry);
        void openClue(Puzzle.Entry entry);
        void openAllClues();
        void improveAround(Puzzle.Entry entry);
        void improveFill();
        void allowRepeat(String key);
        void dismiss(String key);
        void undismissAll();
        void submission();
    }

    private static final int INK = 0xff132d32, PAPER = 0xfff4f5f1, TEAL = 0xff16736b, MUTED = 0xff546569, AMBER = 0xff855b14, RED = 0xff9b2c1f;
    private final Host host; private final Puzzle p; private final LinearLayout body;
    private final FillSettings.Resolved rules; private final SubmissionProfiles.Report preflight; private final SubmissionProfiles.Publisher publisher;
    private int hidden;

    public QualityScreen(Context context, Puzzle puzzle, FillSettings.Resolved rules, SubmissionProfiles.Publisher publisher, SubmissionProfiles.Report preflight, Host host) {
        super(context); this.host = host; this.p = puzzle; this.rules = rules; this.publisher = publisher; this.preflight = preflight;
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(INK);
        Button back = button("‹ Grid", host::back); back.setTextColor(0xffffffff); header.addView(back, new LayoutParams(dp(80), dp(48)));
        TextView title = label("Puzzle quality", 20, 0xffffffff); title.setTypeface(null, Typeface.BOLD); header.addView(title, new LayoutParams(0, -2, 1)); addView(header);
        ScrollView scroll = new ScrollView(context); body = new LinearLayout(context); body.setOrientation(VERTICAL); body.setPadding(dp(14), dp(6), dp(14), dp(16));
        scroll.addView(body); addView(scroll, new LayoutParams(-1, 0, 1));
        body.addView(label("Checking the current fill…", 14, MUTED));
    }

    /** Called with the engine's review of the displayed complete fill; null when there is none or the review failed. */
    public void show(JSONObject review, boolean failed) {
        body.removeAllViews(); hidden = 0;
        note("Facts are counted from the grid. Advisories are heuristics from word-frequency data and can be wrong; dismiss any that do not apply. Your requirements are separate from publisher rules.");
        if (review == null) {
            heading("Fill");
            item("Fact", failed ? "The fill review could not run. The theme, clue and publisher checks below still apply." : "There is no complete fill to review yet. Type or keep answers, or let automatic fill finish, then open Quality again.", null, null);
        } else {
            requirements(review);
            fill(review);
        }
        theme();
        clues(review);
        publisher();
        if (hidden > 0) { TextView t = label(hidden + " dismissed advisor" + (hidden == 1 ? "y is" : "ies are") + " hidden.", 13, MUTED); body.addView(t); body.addView(action("Show dismissed again", host::undismissAll)); }
    }

    private void requirements(JSONObject review) {
        JSONObject policy = review.optJSONObject("policy"); if (policy == null) return;
        heading("Your requirements");
        JSONObject pg = policy.optJSONObject("pangram");
        if (pg != null) {
            JSONArray missing = pg.optJSONArray("missing");
            String mode = FillSettings.levelLabel(rules.pangram);
            if (missing == null || missing.length() == 0) item("Fact", "Pangram: all 26 letters appear (" + mode + ").", null, null);
            else item(FillSettings.REQUIRE.equals(rules.pangram) ? "Requirement" : "Fact", "Missing letters: " + join(missing) + " (pangram " + mode.toLowerCase(Locale.ROOT) + ")" + (p.waivers.contains("pangram") ? ". You kept this fill without a pangram." : "."), "Improve fill", host::improveFill);
            JSONObject rare = pg.optJSONObject("rare"); if (rare != null && rare.length() > 0) {
                StringBuilder s = new StringBuilder("Rare letters (target " + pg.optInt("rareTarget", 2) + " each): ");
                java.util.Iterator<String> keys = rare.keys(); boolean first = true;
                while (keys.hasNext()) { String k = keys.next(); if (!first) s.append(", "); first = false; s.append(k).append(' ').append(rare.optInt(k)); }
                item("Fact", s.toString() + ". A preference, never a requirement.", null, null);
            }
            if (pg.has("doubleMissing")) { JSONArray dm = pg.optJSONArray("doubleMissing"); item("Fact", dm == null || dm.length() == 0 ? "Double pangram: every letter appears at least twice." : "Letters appearing fewer than twice: " + join(dm) + ".", null, null); }
        }
        JSONObject dup = policy.optJSONObject("duplication");
        if (dup != null && review.optBoolean("model", true)) {
            JSONArray strict = dup.optJSONArray("strict"), advisory = dup.optJSONArray("advisory"), intentional = dup.optJSONArray("intentional");
            if ((strict == null || strict.length() == 0)) item("Fact", "No clear repeated words (" + FillSettings.levelLabel(rules.duplication).toLowerCase(Locale.ROOT) + ").", null, null);
            for (int i = 0; strict != null && i < strict.length(); i++) pair(strict.optJSONObject(i), FillSettings.REQUIRE.equals(rules.duplication) ? "Requirement" : "Repeat", true);
            for (int i = 0; advisory != null && i < advisory.length(); i++) pair(advisory.optJSONObject(i), "Advisory", false);
            for (int i = 0; intentional != null && i < intentional.length(); i++) {
                JSONObject v = intentional.optJSONObject(i); if (v == null) continue;
                item("Fact", "You typed both " + pairText(v) + ", so this repeat is treated as intentional.", null, null);
            }
        } else if (dup != null) item("Fact", "Repeated-word checks need the word-quality data, which could not be loaded.", null, null);
    }

    private void pair(JSONObject v, String kind, boolean strict) {
        if (v == null) return;
        String key = (strict ? "repeat:" : "near:") + v.optString("key");
        if (!strict && p.dismissed.contains(key)) { hidden++; return; }
        JSONArray answers = v.optJSONArray("answers"); Puzzle.Entry target = answers == null ? null : entryFor(answers.optJSONObject(answers.length() - 1));
        String why = strict ? "They share " + v.optString("key") + " (same word or form)." : "They may share " + v.optString("key") + "; the split or relationship is uncertain.";
        LinearLayout box = item(kind, pairText(v) + ". " + why, target == null ? null : "Show", target == null ? null : () -> host.showEntry(target));
        LinearLayout actions = row();
        if (target != null) actions.addView(action("Improve around it", () -> host.improveAround(target)));
        actions.addView(action("Allow in this puzzle", () -> host.allowRepeat(v.optString("key"))));
        if (!strict) actions.addView(action("Dismiss", () -> host.dismiss(key)));
        box.addView(actions);
    }

    private void fill(JSONObject review) {
        heading("Fill advisories (heuristics)");
        JSONArray answers = review.optJSONArray("answers"); if (answers == null) return;
        int total = answers.length(), threes = review.optInt("threeLetter");
        JSONObject policy = review.optJSONObject("policy");
        JSONArray weak = policy == null ? null : policy.optJSONArray("weakAnswers");
        if (policy != null && !policy.isNull("averageValue")) item("Fact", "Automatic answers average " + policy.optDouble("averageValue") + " on the " + (policy.optString("valueKind").equals("quality") ? "Advanced quality" : "source score") + " scale. Typed answers are not scored.", null, null);
        int shown = 0;
        for (int i = 0; weak != null && i < weak.length() && shown < 8; i++) {
            String w = weak.optString(i), key = "weak:" + w;
            if (p.dismissed.contains(key)) { hidden++; continue; }
            Puzzle.Entry e = entryForWord(answers, w); shown++;
            LinearLayout box = item("Advisory", w + " scores low for automatic fill.", e == null ? null : "Show", e == null ? null : () -> host.showEntry(e));
            LinearLayout actions = row(); if (e != null) actions.addView(action("Improve around it", () -> host.improveAround(e)));
            actions.addView(action("Dismiss", () -> host.dismiss(key))); box.addView(actions);
        }
        JSONArray crossings = review.optJSONArray("crossings");
        for (int i = 0; crossings != null && i < crossings.length(); i++) {
            JSONObject c = crossings.optJSONObject(i); if (c == null) continue;
            JSONArray pairIdx = c.optJSONArray("answers"); if (pairIdx == null) continue;
            JSONObject a = answers.optJSONObject(pairIdx.optInt(0)), b = answers.optJSONObject(pairIdx.optInt(1)); if (a == null || b == null) continue;
            String key = "cross:" + c.optInt("cell");
            if (p.dismissed.contains(key)) { hidden++; continue; }
            Puzzle.Entry e = entryFor(a);
            int cell = c.optInt("cell");
            LinearLayout box = item("Advisory", "Two uncommon answers cross at row " + (cell / p.size + 1) + ", column " + (cell % p.size + 1) + ": " + a.optString("word") + " and " + b.optString("word")
                + ". Uncommon words are often names or specialist terms, but the data cannot tell which. Check that the shared letter can be worked out.", e == null ? null : "Show", e == null ? null : () -> host.showEntry(e));
            LinearLayout actions = row(); if (e != null) actions.addView(action("Improve around it", () -> host.improveAround(e)));
            actions.addView(action("Dismiss", () -> host.dismiss(key))); box.addView(actions);
        }
        int share = total == 0 ? 0 : Math.round(threes * 100f / total);
        item(share > (p.size == 21 ? 30 : 28) ? "Advisory" : "Fact", threes + " three-letter answers (" + share + "% of " + total + ")." + (share > (p.size == 21 ? 30 : 28) ? " That is a high share; editors often prefer fewer short answers." : ""), null, null);
        int abbr = review.optInt("abbreviations"), partials = review.optInt("partials");
        if (abbr + partials > 0) item("Advisory", abbr + " likely abbreviation" + (abbr == 1 ? "" : "s") + " (no vowels) and " + partials + " likely partial phrase" + (partials == 1 ? "" : "s") + ", by simple pattern rules.", null, null);
    }

    private void theme() {
        if (p.themeWords.isEmpty() && p.themeless) return;
        heading("Theme");
        if (p.themeWords.isEmpty()) { item("Fact", "No theme answers are listed. Add them in the theme workshop, or mark the puzzle themeless in the submission suite.", null, null); return; }
        Set<String> placed = new HashSet<>(); for (Puzzle.Entry e : p.entries()) placed.add(p.displayedWord(e).replace(" ", ""));
        List<String> missing = new ArrayList<>(); boolean revealer = false;
        for (Puzzle.ThemeWord w : p.themeWords) { String a = Puzzle.normalizeWord(w.answer); if (!placed.contains(a)) missing.add(a); if (w.revealer) revealer = true; }
        item(missing.isEmpty() ? "Fact" : "Requirement", missing.isEmpty() ? "All " + p.themeWords.size() + " theme answers are in the grid." : "Theme answers not in the grid: " + String.join(", ", missing) + ".", null, null);
        if (!revealer) item("Fact", "No revealer is marked.", null, null);
    }

    private void clues(JSONObject review) {
        heading("Clues");
        int written = 0, stale = 0, total = 0, blanks = 0, questions = 0, words = 0; Map<String, List<String>> wording = new HashMap<>();
        List<String> containsAnswer = new ArrayList<>(), terseRare = new ArrayList<>();
        Map<String, Double> zipf = new HashMap<>();
        JSONArray answers = review == null ? null : review.optJSONArray("answers");
        for (int i = 0; answers != null && i < answers.length(); i++) { JSONObject a = answers.optJSONObject(i); if (a != null && !a.isNull("zipf")) zipf.put(a.optString("word"), a.optDouble("zipf")); }
        for (Puzzle.Entry e : p.entries()) {
            total++; Puzzle.Clue c = p.clue(e); if (c == null || c.text.trim().isEmpty()) continue;
            written++; if (p.clueNeedsReview(e)) stale++;
            String t = c.text.trim(); wording.computeIfAbsent(ClueListView.normal(t), k -> new ArrayList<>()).add(e.label());
            if (t.contains("__")) blanks++; if (t.endsWith("?")) questions++;
            int count = t.split("\\s+").length; words += count;
            String answer = p.displayedWord(e);
            if (answer.length() >= 4 && t.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "").contains(answer)) containsAnswer.add(e.label());
            Double z = zipf.get(answer); if (count <= 2 && z != null && z < 2.6) terseRare.add(e.label() + " (" + answer + ")");
        }
        LinearLayout box = item(written == total && stale == 0 ? "Fact" : "Fact", written + " of " + total + " clues written; " + (total - written) + " missing; " + stale + " need review because their answers changed.", "Open all clues", host::openAllClues);
        List<String> repeats = new ArrayList<>(); for (List<String> same : wording.values()) if (same.size() > 1) repeats.add(String.join(" / ", same));
        if (!repeats.isEmpty()) item("Fact", "Repeated clue wording: " + String.join("; ", repeats) + ".", null, null);
        if (!containsAnswer.isEmpty()) item("Fact", "Clues that contain their own answer: " + String.join(", ", containsAnswer) + ".", null, null);
        if (written >= 10) {
            heading("Clue difficulty (rough heuristic)");
            int blankPct = Math.round(blanks * 100f / written), qPct = Math.round(questions * 100f / written);
            float avg = words / (float) written;
            item("Heuristic", written + " clues: " + blankPct + "% fill-in-the-blank, " + qPct + "% end in a question mark, " + String.format(Locale.US, "%.1f", avg) + " words on average. These are surface features only; they do not measure how hard solvers will find the puzzle or what an editor will accept.", null, null);
            String day = p.targetDay;
            boolean early = day.equals("Monday") || day.equals("Tuesday"), late = day.equals("Friday") || day.equals("Saturday");
            if (early && qPct > 12) item("Heuristic", "More question-mark wordplay than early-week puzzles usually use.", null, null);
            if (late && blankPct > 12) item("Heuristic", "More fill-in-the-blank clues than late-week puzzles usually use.", null, null);
            if (!terseRare.isEmpty()) item("Heuristic", "Very short clues for uncommon answers can be ambiguous: " + String.join(", ", terseRare.subList(0, Math.min(6, terseRare.size()))) + (terseRare.size() > 6 ? " and more" : "") + ".", null, null);
            if (day.equals("Unspecified")) note("Set a target day in the submission suite to compare with early-week or late-week conventions.");
        }
    }

    private void publisher() {
        heading("Publisher rules: " + publisher.label);
        if (preflight == null) return;
        String first = !preflight.errors.isEmpty() ? preflight.errors.get(0) : !preflight.exceptions.isEmpty() ? preflight.exceptions.get(0) : !preflight.warnings.isEmpty() ? preflight.warnings.get(0) : "No technical problems found.";
        item("Publisher", preflight.errors.size() + " to fix, " + preflight.exceptions.size() + " needing an editorial exception, " + preflight.warnings.size() + " to review. " + first
            + " These checks use saved guideline records (checked " + PublisherRules.CHECKED + ") and never guarantee acceptance.", "Open submission suite", host::submission);
    }

    private Puzzle.Entry entryFor(JSONObject a) {
        if (a == null) return null; Object d = a.opt("direction");
        boolean across = d instanceof Number ? ((Number) d).intValue() == 0 : "across".equalsIgnoreCase(String.valueOf(d));
        for (Puzzle.Entry e : p.entries()) if (e.number == a.optInt("number") && e.across == across) return e;
        return null;
    }
    private Puzzle.Entry entryForWord(JSONArray answers, String word) {
        for (int i = 0; i < answers.length(); i++) { JSONObject a = answers.optJSONObject(i); if (a != null && a.optString("word").equals(word) && !a.optBoolean("authored")) return entryFor(a); }
        return null;
    }
    private static String pairText(JSONObject v) {
        JSONArray a = v.optJSONArray("answers"); if (a == null || a.length() < 2) return v.optString("key");
        return a.optJSONObject(0).optString("word") + " and " + a.optJSONObject(1).optString("word");
    }
    private static String join(JSONArray a) { StringBuilder s = new StringBuilder(); for (int i = 0; i < a.length(); i++) { if (i > 0) s.append(", "); s.append(a.optString(i)); } return s.toString(); }

    private void heading(String text) { TextView t = label(text, 16, TEAL); t.setTypeface(null, Typeface.BOLD); t.setPadding(0, dp(14), 0, dp(4)); t.setAccessibilityHeading(true); body.addView(t); }
    private void note(String text) { TextView t = label(text, 12, MUTED); t.setPadding(0, dp(4), 0, dp(4)); body.addView(t); }
    private LinearLayout item(String kind, String text, String actionLabel, Runnable action) {
        LinearLayout box = new LinearLayout(getContext()); box.setOrientation(VERTICAL); box.setPadding(dp(8), dp(6), dp(8), dp(6));
        int color = kind.equals("Requirement") ? RED : kind.equals("Advisory") || kind.equals("Repeat") || kind.equals("Heuristic") ? AMBER : kind.equals("Publisher") ? 0xff345c8c : MUTED;
        TextView tag = label(kind.toUpperCase(Locale.ROOT), 11, color); tag.setTypeface(null, Typeface.BOLD); box.addView(tag);
        box.addView(label(text, 14, INK));
        if (actionLabel != null && action != null) { LinearLayout actions = row(); actions.addView(action(actionLabel, action)); box.addView(actions); }
        LayoutParams lp = new LayoutParams(-1, -2); lp.setMargins(0, dp(2), 0, dp(2)); box.setBackgroundColor(0xffffffff); body.addView(box, lp);
        return box;
    }
    private Button action(String text, Runnable r) { Button b = button(text, r); b.setTextSize(13); return b; }
    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, Runnable action) { Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setPadding(dp(4), 0, dp(4), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setOnClickListener(v -> action.run()); return b; }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }
}
