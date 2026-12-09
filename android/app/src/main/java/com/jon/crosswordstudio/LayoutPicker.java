package com.jon.crosswordstudio;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Layout gallery: publisher-aware filters, sorting, favorites and recycled preview cards. Each card
 * carries a mark for what the host audit found under the active vocabulary profile. The list opens
 * on the layouts verified to fill; "Show all" brings back every layout of the catalog.
 */
public final class LayoutPicker extends LinearLayout {
    public interface Host { void chosen(JSONObject template, LayoutFilter filter); void blank(int size); void back(); }
    private final JSONArray catalog; private final Host host; private final SharedPreferences prefs;
    private final LayoutAudit audit; private final String profile;
    private final LayoutFilter filter; private final TextView count; private final ListView list; private final ScrollView panel;
    private final Button filtersButton, size15, size21, showAll; private final Adapter adapter = new Adapter();
    private List<JSONObject> shown = new ArrayList<>();
    private EditText minWords, maxWords, maxBlocks, minLongest, minThemeSlot, maxThrees;
    private Spinner publisher, kind, day, sort; private CheckBox starterOnly, favoritesOnly, exceptions;
    private boolean building;

    /** profile is the active vocabulary profile, by its LayoutAudit name; the marks and the default list follow it. */
    public LayoutPicker(Context context, JSONArray catalog, LayoutAudit audit, String profile, int initialSize, Host host) {
        super(context); this.catalog = catalog; this.audit = audit == null ? LayoutAudit.empty() : audit; this.profile = profile; this.host = host; setOrientation(VERTICAL); setPadding(dp(10), dp(6), dp(10), dp(6)); setBackgroundColor(0xfff4f5f1); setFitsSystemWindows(true);
        prefs = context.getSharedPreferences("studio", Context.MODE_PRIVATE);
        JSONObject saved = null; try { String raw = prefs.getString("galleryFilter", null); if (raw != null) saved = new JSONObject(raw); } catch (Exception ignored) { }
        filter = LayoutFilter.fromJson(saved, initialSize == 21 ? 21 : 15); if (saved == null) filter.size = initialSize == 21 ? 21 : 15;
        LinearLayout header = row(); header.addView(button("‹ Grid", host::back), new LayoutParams(dp(75), dp(42)));
        header.addView(text("Choose a layout", 20), new LayoutParams(0, -2, 1)); addView(header);
        LinearLayout sizes = row();
        size15 = button("15 × 15", () -> { filter.size = 15; if (filter.day == 7) filter.day = 0; changed(); });
        size21 = button("21 × 21", () -> { filter.size = 21; if (filter.day > 0 && filter.day < 7) filter.day = 0; changed(); });
        sizes.addView(size15, new LayoutParams(0, dp(44), 1)); sizes.addView(size21, new LayoutParams(0, dp(44), 1));
        filtersButton = button("Filters and sort", this::toggleFilters); sizes.addView(filtersButton, new LayoutParams(0, dp(44), 1)); addView(sizes);
        LinearLayout counts = row(); count = text("", 13); counts.addView(count, new LayoutParams(0, -2, 1));
        showAll = button("Show all", () -> { filter.showAll = !filter.showAll; changed(); }); counts.addView(showAll, new LayoutParams(dp(112), dp(40))); addView(counts);
        panel = new ScrollView(context); panel.addView(buildPanel()); panel.setVisibility(GONE); addView(panel, new LayoutParams(-1, 0, 1));
        list = new ListView(context); list.setAdapter(adapter); list.setDividerHeight(dp(1)); addView(list, new LayoutParams(-1, 0, 1));
        render();
    }

    private View buildPanel() {
        building = true;
        LinearLayout box = new LinearLayout(getContext()); box.setOrientation(VERTICAL); box.setPadding(0, dp(4), 0, dp(12));
        publisher = spinner(box, "Target publication", LayoutFilter.PUBLISHERS, filter.publisher, v -> filter.publisher = v);
        kind = spinner(box, "Puzzle type", LayoutFilter.KINDS, filter.kind, v -> filter.kind = v);
        day = spinner(box, "Target day (Sunday is 21 × 21)", LayoutFilter.DAYS, filter.day, filter::chooseDay);
        sort = spinner(box, "Sort", LayoutFilter.SORTS, filter.sort, v -> filter.sort = v);
        LinearLayout r1 = row(); minWords = field(r1, "Min words", filter.minWords); maxWords = field(r1, "Max words", filter.maxWords); maxBlocks = field(r1, "Max blocks", filter.maxBlocks); box.addView(r1);
        LinearLayout r2 = row(); minLongest = field(r2, "Longest ≥", filter.minLongest); minThemeSlot = field(r2, "Theme slots ≥", filter.minThemeSlot); maxThrees = field(r2, "Max % 3-letter", filter.maxThreePercent); box.addView(r2);
        minThemeSlot.setContentDescription("Theme slots: at least two answers this long");
        starterOnly = check(box, "Only layouts with a checked starter fill", filter.starterOnly, v -> filter.starterOnly = v);
        favoritesOnly = check(box, "Only favorites", filter.favoritesOnly, v -> filter.favoritesOnly = v);
        exceptions = check(box, "Include layouts that need an editorial exception (off by default)", filter.includeExceptions, v -> filter.includeExceptions = v);
        LinearLayout actions = row();
        actions.addView(button("Show layouts", () -> { if (readFields()) toggleFilters(); }), new LayoutParams(0, dp(44), 1));
        actions.addView(button("Reset filters", this::resetFilters), new LayoutParams(0, dp(44), 1));
        actions.addView(button("Blank grid", () -> host.blank(filter.size)), new LayoutParams(0, dp(44), 1));
        box.addView(actions);
        building = false;
        return box;
    }

    private void resetFilters() {
        filter.reset(); building = true;
        publisher.setSelection(0); kind.setSelection(0); day.setSelection(0); sort.setSelection(0);
        for (EditText e : new EditText[] { minWords, maxWords, maxBlocks, minLongest, minThemeSlot, maxThrees }) e.setText("");
        starterOnly.setChecked(false); favoritesOnly.setChecked(false); exceptions.setChecked(false);
        building = false; changed();
    }

    private boolean readFields() {
        try {
            int lo = number(minWords), hi = number(maxWords);
            if (hi > 0 && lo > hi) throw new IllegalArgumentException();
            filter.minWords = lo; filter.maxWords = hi; filter.maxBlocks = number(maxBlocks); filter.minLongest = number(minLongest);
            filter.minThemeSlot = number(minThemeSlot); filter.maxThreePercent = number(maxThrees);
        } catch (Exception error) {
            android.widget.Toast.makeText(getContext(), "Enter whole numbers; the minimum word count must not exceed the maximum.", android.widget.Toast.LENGTH_LONG).show();
            return false;
        }
        changed(); return true;
    }

    private void toggleFilters() {
        boolean open = panel.getVisibility() != VISIBLE;
        if (!open && !readFields()) return;
        panel.setVisibility(open ? VISIBLE : GONE); list.setVisibility(open ? GONE : VISIBLE);
        filtersButton.setText(open ? "Hide filters" : "Filters and sort");
    }

    private void changed() { if (building) return; save(); render(); }
    private void save() { prefs.edit().putString("galleryFilter", filter.toJson().toString()).apply(); }

    private void render() {
        LayoutFilter.Listing listing = filter.list(catalog, audit, profile); shown = listing.shown;
        size15.setEnabled(filter.size != 15); size21.setEnabled(filter.size != 21);
        showAll.setText(filter.showAll ? "Verified only" : "Show all");
        showAll.setContentDescription(filter.showAll ? "Show only layouts verified to fill" : "Show all layouts, " + listing.hidden + " hidden");
        StringBuilder s = new StringBuilder();
        s.append(shown.size()).append(shown.size() == 1 ? " layout" : " layouts").append(" · ").append(listing.hidden).append(" hidden")
            .append(" · ").append(filter.size).append(" × ").append(filter.size).append(" · ").append(LayoutAudit.label(profile)).append(" list");
        if (filter.publisher > 0) s.append(" · ").append(LayoutFilter.PUBLISHERS[filter.publisher]);
        if (filter.kind > 0) s.append(" · ").append(LayoutFilter.KINDS[filter.kind].toLowerCase(java.util.Locale.ROOT));
        s.append(" · sorted by ").append(LayoutFilter.SORTS[filter.sort].toLowerCase(java.util.Locale.ROOT));
        if (shown.isEmpty() && listing.hidden == 0) s.append("\nNo layout matches. Reset or widen the filters, or start a blank grid.");
        count.setText(s); adapter.notifyDataSetChanged();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int position, View convert, ViewGroup parent) {
            Card card = convert instanceof Card ? (Card) convert : new Card(getContext());
            card.bind(shown.get(position)); return card;
        }
    }

    private final class Card extends LinearLayout {
        final Preview preview; final TextView name, metrics, why, fill; final Button star, use; JSONObject t;
        Card(Context c) {
            super(c); setOrientation(HORIZONTAL); setPadding(dp(4), dp(8), dp(4), dp(8));
            preview = new Preview(c); addView(preview, new LayoutParams(dp(108), dp(108)));
            LinearLayout d = new LinearLayout(c); d.setOrientation(VERTICAL); d.setPadding(dp(10), 0, 0, 0);
            name = text("", 16); metrics = text("", 13); why = text("", 12); fill = text("", 12);
            d.addView(name); d.addView(metrics); d.addView(why); d.addView(fill);
            LinearLayout b = row(); star = button("☆ Favorite", () -> toggleFavorite(t)); use = button("Use this layout", () -> choose(t));
            b.addView(star, new LayoutParams(0, dp(40), 1)); b.addView(use, new LayoutParams(0, dp(40), 1)); d.addView(b);
            addView(d, new LayoutParams(0, -2, 1));
        }
        void bind(JSONObject template) {
            t = template; preview.rows = t.optJSONArray("rows"); preview.invalidate();
            name.setText(t.optString("name", "Layout"));
            JSONObject m = t.optJSONObject("metrics"); int w = LayoutFilter.words(t);
            int threes = m == null ? 0 : m.optInt("threeLetterWords");
            metrics.setText(w + " words · " + LayoutFilter.blocks(t) + " black squares · longest " + LayoutFilter.longest(t) + " · " + threes + " three-letter (" + (w == 0 ? 0 : Math.round(threes * 100f / w)) + "%)");
            why.setText(filter.why(t));
            LayoutAudit.Verdict v = audit.verdict(t, profile);
            fill.setText(v.mark()); fill.setContentDescription(v.spoken());
            fill.setTextColor(v.fills() ? 0xff1b6e3c : v.state == LayoutAudit.State.IMPOSSIBLE ? 0xff9b2c2c : 0xff5c6b68);
            boolean fav = filter.favorites.contains(t.optString("id"));
            star.setText(fav ? "★ Favorite" : "☆ Favorite"); star.setContentDescription((fav ? "Remove favorite " : "Add favorite ") + t.optString("name"));
            use.setContentDescription("Use layout " + t.optString("name"));
        }
    }

    private void toggleFavorite(JSONObject t) {
        String id = t.optString("id"); if (!filter.favorites.remove(id)) filter.favorites.add(id);
        save(); if (filter.favoritesOnly || filter.sort == 8) render(); else adapter.notifyDataSetChanged();
    }

    private void choose(JSONObject t) { filter.used(t.optString("id")); save(); host.chosen(t, filter); }

    static final class Preview extends View {
        JSONArray rows; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Preview(Context c) { super(c); }
        Preview(Context c, JSONArray rows) { super(c); this.rows = rows; }
        @Override protected void onDraw(Canvas c) {
            if (rows == null || rows.length() == 0) return;
            float side = Math.min(getWidth(), getHeight()), unit = side / rows.length();
            for (int y = 0; y < rows.length(); y++) { String row = rows.optString(y); for (int x = 0; x < row.length(); x++) { p.setColor(row.charAt(x) == '#' ? 0xff132d32 : Color.WHITE); c.drawRect(x * unit, y * unit, (x + 1) * unit, (y + 1) * unit, p); } }
            p.setColor(0xff73817e); p.setStrokeWidth(1);
            for (int i = 0; i <= rows.length(); i++) { c.drawLine(i * unit, 0, i * unit, side, p); c.drawLine(0, i * unit, side, i * unit, p); }
        }
    }

    interface IntChoice { void chosen(int value); }
    interface BoolChoice { void chosen(boolean value); }

    private Spinner spinner(LinearLayout box, String label, String[] options, int selected, IntChoice choice) {
        box.addView(text(label, 13));
        Spinner s = new Spinner(getContext()); ArrayAdapter<String> a = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, options);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); s.setAdapter(a); s.setSelection(selected, false); s.setContentDescription(label);
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (building) return; choice.chosen(position); changed();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(s, new LayoutParams(-1, dp(46))); return s;
    }

    private CheckBox check(LinearLayout box, String label, boolean value, BoolChoice choice) {
        CheckBox c = new CheckBox(getContext()); c.setText(label); c.setTextSize(13); c.setChecked(value);
        c.setOnCheckedChangeListener((v, on) -> { if (!building) { choice.chosen(on); changed(); } });
        box.addView(c); return c;
    }

    private EditText field(LinearLayout row, String hint, int value) {
        EditText v = new EditText(getContext()); v.setHint(hint); v.setTextSize(13); v.setSingleLine(true); v.setInputType(InputType.TYPE_CLASS_NUMBER);
        v.setContentDescription(hint); if (value > 0) v.setText(Integer.toString(value));
        row.addView(v, new LayoutParams(0, dp(50), 1)); return v;
    }
    private int number(EditText field) { String s = field.getText().toString().trim(); return s.isEmpty() ? 0 : Integer.parseInt(s); }
    private TextView text(String s, int n) { TextView v = new TextView(getContext()); v.setText(s); v.setTextSize(n); v.setTextColor(0xff132d32); v.setPadding(0, dp(3), 0, dp(3)); return v; }
    private Button button(String s, Runnable r) { Button b = new Button(getContext()); b.setText(s); b.setTextSize(13); b.setAllCaps(false); b.setPadding(dp(3), 0, dp(3), 0); b.setMinWidth(0); b.setMinimumWidth(0); b.setOnClickListener(v -> r.run()); return b; }
    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
