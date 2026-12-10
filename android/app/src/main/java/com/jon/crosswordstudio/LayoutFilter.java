package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Gallery filters and sorting over the layout catalog. Pure model code (no views), so the host
 * tests can compare its publisher outcomes with the submission desk. Word limits come from
 * PublisherRules; nothing here claims that a layout will be accepted. What is known about filling
 * a layout comes from LayoutAudit: list() shows the layouts verified to fill under the active
 * vocabulary profile unless showAll is set, and never drops a layout from the catalog.
 */
public final class LayoutFilter {
    public static final String[] PUBLISHERS = {"Any publisher", "New York Times", "Wall Street Journal", "Los Angeles Times"};
    public static final String[] KINDS = {"Themed or themeless", "Themed", "Themeless"};
    public static final String[] DAYS = NytSubmission.DAYS;
    public static final String[] SORTS = {"Recommended", "Fewest words", "Most words", "Fewest black squares", "Most black squares",
        "Longest answer", "Most theme capacity", "Fastest host fill", "Favorites first", "Recently used"};

    public int size = 15, publisher, kind, day, sort;
    public int minWords, maxWords, maxBlocks, minLongest, minThemeSlot, maxThreePercent;
    public boolean starterOnly, favoritesOnly, includeExceptions;
    /** Off (the default): list() holds back layouts not verified to fill under the active profile. */
    public boolean showAll;
    public final Set<String> favorites = new LinkedHashSet<>();
    public final List<String> recent = new ArrayList<>();

    public SubmissionProfiles.Publisher target() {
        return publisher == 1 ? SubmissionProfiles.Publisher.NYT : publisher == 2 ? SubmissionProfiles.Publisher.WSJ
            : publisher == 3 ? SubmissionProfiles.Publisher.LAT : SubmissionProfiles.Publisher.GENERAL;
    }

    /** Clears every filter but keeps the size, favorites, recent list and the Show all choice (which is not a filter). */
    public void reset() {
        publisher = kind = day = sort = 0; minWords = maxWords = maxBlocks = minLongest = minThemeSlot = maxThreePercent = 0;
        starterOnly = favoritesOnly = includeExceptions = false;
    }

    /** Sunday is a 21 × 21 day; weekdays are 15 × 15. Choosing a day sets the size to match. */
    public void chooseDay(int value) {
        day = Math.max(0, Math.min(DAYS.length - 1, value));
        if (day == 7) size = 21; else if (day > 0) size = 15;
    }

    public static int words(JSONObject t) { JSONObject m = t.optJSONObject("metrics"); return m == null ? 0 : m.optInt("wordCount"); }
    public static int blocks(JSONObject t) { JSONObject m = t.optJSONObject("metrics"); return m == null ? 0 : m.optInt("blocks"); }
    public static int longest(JSONObject t) { JSONObject m = t.optJSONObject("metrics"); return m == null ? 0 : m.optInt("maxLength"); }
    public static int threes(JSONObject t) { JSONObject m = t.optJSONObject("metrics"); return m == null ? 0 : m.optInt("threeLetterWords"); }
    public static int themeCapacity(JSONObject t) { JSONObject m = t.optJSONObject("metrics"); return m == null ? 0 : m.optInt("themeCapacity"); }
    public static int size(JSONObject t) { return t.optInt("size", t.optInt("width")); }
    /** "themed", "themeless" or "either", from the catalog's own classification. */
    public static String kindOf(JSONObject t) { return t.optString("kind", "either"); }
    public static boolean starter(JSONObject t) { return t.optBoolean("fillVerified") && t.optJSONArray("referenceSolutionRows") != null; }

    public static List<Integer> themeSlots(JSONObject t) {
        List<Integer> out = new ArrayList<>(); JSONObject m = t.optJSONObject("metrics");
        JSONArray a = m == null ? null : m.optJSONArray("longSlots");
        if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.optInt(i));
        return out;
    }

    private boolean themelessTarget(JSONObject t) { return kind == 2 || kind == 0 && kindOf(t).equals("themeless"); }

    public PublisherRules.Fit fit(JSONObject t) { return PublisherRules.fit(target(), size(t), themelessTarget(t), words(t)); }

    public boolean matches(JSONObject t) { return fits(t) && (!starterOnly || starter(t)); }

    /** Every filter except the two about fills (starterOnly and showAll). */
    private boolean fits(JSONObject t) {
        if (size(t) != size) return false;
        if (kind == 1 && kindOf(t).equals("themeless") || kind == 2 && kindOf(t).equals("themed")) return false;
        int w = words(t), b = blocks(t);
        if (minWords > 0 && w < minWords || maxWords > 0 && w > maxWords || maxBlocks > 0 && b > maxBlocks) return false;
        if (minLongest > 0 && longest(t) < minLongest) return false;
        if (minThemeSlot > 0) { int pairs = 0; for (int length : themeSlots(t)) if (length >= minThemeSlot) pairs++; if (pairs < 2) return false; }
        if (maxThreePercent > 0 && w > 0 && threes(t) * 100 > maxThreePercent * w) return false;
        if (favoritesOnly && !favorites.contains(t.optString("id"))) return false;
        PublisherRules.Fit f = fit(t);
        if (f == PublisherRules.Fit.OVER) return false;
        if (f == PublisherRules.Fit.EXCEPTION && !includeExceptions) return false;
        return true;
    }

    public List<JSONObject> apply(JSONArray catalog) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < catalog.length(); i++) { JSONObject t = catalog.optJSONObject(i); if (t != null && matches(t)) out.add(t); }
        Collections.sort(out, comparator());
        return out;
    }

    /** What the gallery lists: the layouts shown, in order, and how many more match the filters but are held back. */
    public static final class Listing {
        public final List<JSONObject> shown; public final int hidden;
        Listing(List<JSONObject> shown, int hidden) { this.shown = shown; this.hidden = hidden; }
    }

    /** The default view lists a layout only when a checked fill exists for the active profile. */
    public static boolean listedByDefault(LayoutAudit.State state) { return state == LayoutAudit.State.QUALIFIED || state == LayoutAudit.State.FILLED; }

    /** Recommended order: both requirements met, then a checked fill, then not verified, then proved impossible. */
    public static int tier(LayoutAudit.State state) {
        return state == LayoutAudit.State.QUALIFIED ? 0 : state == LayoutAudit.State.FILLED ? 1 : state == LayoutAudit.State.IMPOSSIBLE ? 3 : 2;
    }

    /**
     * The gallery listing under the active vocabulary profile. Without showAll only layouts verified
     * to fill are shown and the rest are counted as hidden; with it every matching layout is shown.
     * The starter-only filter keeps layouts with a checked fill for the profile.
     */
    public Listing list(JSONArray catalog, LayoutAudit audit, String profile) {
        List<JSONObject> out = new ArrayList<>(); int hidden = 0;
        final Map<JSONObject, Integer> tiers = new IdentityHashMap<>();
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject t = catalog.optJSONObject(i); if (t == null || !fits(t)) continue;
            LayoutAudit.State state = audit.verdict(t, profile).state;
            if (starterOnly && !listedByDefault(state)) continue;
            if (!showAll && !listedByDefault(state)) { hidden++; continue; }
            tiers.put(t, tier(state)); out.add(t);
        }
        Collections.sort(out, comparator(tiers));
        return new Listing(out, hidden);
    }

    /**
     * The gallery's count line: how many layouts are shown, the size, how many are held back, the word
     * list and the choices in force. It begins as in 1.0 ("N layouts · 15 × 15").
     */
    public String countLine(Listing listing, String profile) {
        int n = listing.shown.size();
        StringBuilder s = new StringBuilder();
        s.append(n).append(n == 1 ? " layout" : " layouts").append(" · ").append(size).append(" × ").append(size).append(" · ").append(listing.hidden).append(" hidden")
            .append(" · ").append(LayoutAudit.label(profile)).append(" list");
        if (publisher > 0) s.append(" · ").append(PUBLISHERS[publisher]);
        if (kind > 0) s.append(" · ").append(KINDS[kind].toLowerCase(Locale.ROOT));
        return s.append(" · sorted by ").append(SORTS[sort].toLowerCase(Locale.ROOT)).toString();
    }

    /** Ties always fall back to the stable layout identifier, so the order is reproducible. */
    public Comparator<JSONObject> comparator() { return comparator(null); }

    /** With tiers (from list), Recommended and the tie-break of Favorites first put verified layouts first. */
    private Comparator<JSONObject> comparator(Map<JSONObject, Integer> tiers) {
        Comparator<JSONObject> recommended = tiers == null ? Comparator.comparingLong(LayoutFilter::recommended)
            : Comparator.comparingInt((JSONObject t) -> tiers.get(t)).thenComparingLong(LayoutFilter::recommended);
        Comparator<JSONObject> primary;
        switch (sort) {
            case 1: primary = Comparator.comparingInt(LayoutFilter::words); break;
            case 2: primary = Comparator.comparingInt((JSONObject t) -> -words(t)); break;
            case 3: primary = Comparator.comparingInt(LayoutFilter::blocks); break;
            case 4: primary = Comparator.comparingInt((JSONObject t) -> -blocks(t)); break;
            case 5: primary = Comparator.comparingInt((JSONObject t) -> -longest(t)); break;
            case 6: primary = Comparator.comparingInt((JSONObject t) -> -themeCapacity(t)); break;
            case 7: primary = Comparator.comparingLong(LayoutFilter::fillRank); break;
            case 8: primary = Comparator.comparingInt((JSONObject t) -> favorites.contains(t.optString("id")) ? 0 : 1).thenComparing(recommended); break;
            case 9: primary = Comparator.comparingInt((JSONObject t) -> { int i = recent.indexOf(t.optString("id")); return i < 0 ? Integer.MAX_VALUE : i; }); break;
            default: primary = recommended;
        }
        return primary.thenComparing(t -> t.optString("id"));
    }

    /** Host time to a fill that met the 1.0 default rules, then to any checked fill; untested last. */
    static long fillRank(JSONObject t) {
        JSONObject f = t.optJSONObject("fillEvidence");
        if (f == null) return Long.MAX_VALUE / 2;
        if (f.has("qualifiedMs") && !f.isNull("qualifiedMs")) return f.optLong("qualifiedMs");
        if (f.has("firstFillMs") && !f.isNull("firstFillMs")) return 1_000_000L + f.optLong("firstFillMs");
        return Long.MAX_VALUE / 4;
    }

    /** Checked starters that met the rules first, then other checked starters, then by host fill time. */
    static long recommended(JSONObject t) {
        long tier = starter(t) ? (fillRank(t) < 1_000_000L ? 0 : 1) : 2;
        return tier * 10_000_000L + Math.min(9_999_999L, fillRank(t));
    }

    /** Plain reasons this layout matched, including the publisher outcome. */
    public String why(JSONObject t) {
        StringBuilder s = new StringBuilder();
        SubmissionProfiles.Publisher p = target();
        s.append(PublisherRules.explain(p, size(t), themelessTarget(t), words(t)));
        List<Integer> slots = themeSlots(t);
        if (!slots.isEmpty()) { s.append(" Long slots "); for (int i = 0; i < slots.size(); i++) { if (i > 0) s.append(", "); s.append(slots.get(i)); } s.append('.'); }
        int below = PublisherRules.preferredBlocksBelow(p, size(t), themelessTarget(t));
        if (below > 0 && blocks(t) >= below) s.append(" Above LAT's preferred black-square count.");
        return s.toString();
    }

    /** Honest label for the host fill test; never a guarantee. */
    public static String fillLabel(JSONObject t) {
        JSONObject f = t.optJSONObject("fillEvidence");
        if (f == null) return starter(t) ? "Includes a checked starter fill." : "Not fill-tested. The fill is checked after you choose it.";
        long budget = f.optLong("budgetMs");
        String q = f.isNull("qualifiedMs") ? null : seconds(f.optLong("qualifiedMs"));
        String first = f.isNull("firstFillMs") ? null : seconds(f.optLong("firstFillMs"));
        if (q != null) return "Host test: a checked fill with all 26 letters and no clear repeats in " + q + ". Not a guarantee.";
        if (first != null) return "Host test: a checked fill in " + first + ", but not one meeting the pangram and repeat rules within " + seconds(budget) + ".";
        return "Host test: no complete fill within " + seconds(budget) + ". It may still be fillable with more time.";
    }

    static String seconds(long ms) { return String.format(Locale.US, "%.1f s", ms / 1000.0); }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("size", size).put("publisher", publisher).put("kind", kind).put("day", day).put("sort", sort)
             .put("minWords", minWords).put("maxWords", maxWords).put("maxBlocks", maxBlocks).put("minLongest", minLongest)
             .put("minThemeSlot", minThemeSlot).put("maxThreePercent", maxThreePercent).put("starterOnly", starterOnly)
             .put("favoritesOnly", favoritesOnly).put("includeExceptions", includeExceptions).put("showAll", showAll)
             .put("favorites", new JSONArray(favorites)).put("recent", new JSONArray(recent));
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
        return o;
    }

    public static LayoutFilter fromJson(JSONObject o, int fallbackSize) {
        LayoutFilter f = new LayoutFilter(); f.size = fallbackSize;
        if (o == null) return f;
        int s = o.optInt("size", fallbackSize); f.size = s == 21 ? 21 : 15;
        f.publisher = clamp(o.optInt("publisher"), PUBLISHERS.length); f.kind = clamp(o.optInt("kind"), KINDS.length);
        f.day = clamp(o.optInt("day"), DAYS.length); f.sort = clamp(o.optInt("sort"), SORTS.length);
        f.minWords = Math.max(0, o.optInt("minWords")); f.maxWords = Math.max(0, o.optInt("maxWords")); f.maxBlocks = Math.max(0, o.optInt("maxBlocks"));
        f.minLongest = Math.max(0, o.optInt("minLongest")); f.minThemeSlot = Math.max(0, o.optInt("minThemeSlot")); f.maxThreePercent = Math.max(0, o.optInt("maxThreePercent"));
        f.starterOnly = o.optBoolean("starterOnly"); f.favoritesOnly = o.optBoolean("favoritesOnly"); f.includeExceptions = o.optBoolean("includeExceptions");
        f.showAll = o.optBoolean("showAll");
        JSONArray fav = o.optJSONArray("favorites"); if (fav != null) for (int i = 0; i < fav.length(); i++) f.favorites.add(fav.optString(i));
        JSONArray rec = o.optJSONArray("recent"); if (rec != null) for (int i = 0; i < rec.length() && i < 20; i++) f.recent.add(rec.optString(i));
        return f;
    }

    public void used(String id) { recent.remove(id); recent.add(0, id); while (recent.size() > 20) recent.remove(recent.size() - 1); }
    private static int clamp(int v, int n) { return Math.max(0, Math.min(n - 1, v)); }

    /** The publisher profile value a new puzzle carries from this gallery choice. */
    public String profileValue() { return publisher == 0 ? null : target().name().toLowerCase(Locale.ROOT); }
}
