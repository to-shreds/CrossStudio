package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ordered actions on the two sides of the grid. Stored action IDs survive label changes. */
final class ButtonLayouts {
    enum Action {
        MISSING("Fill missing","＋"), NEW("New fill","⟳"), UNDO("Undo","↶"), REDO("Redo","↷"),
        ZOOM("Zoom","⊕"), KEYS("Typing keys","⌨"), WORDS("Words","W"), CLUES("Clues","?"),
        KEEP("Keep word","✓"), DELETE("Delete word","⌫"), LOCK("Lock answer","Lock"),
        REPAIR("Repair","⚒"), IMPROVE("Improve fill","↑"), AROUND("Improve around","◎"),
        PREV("‹ Entry","‹"), NEXT("Entry ›","›"), INDIVIDUAL("Individual clues","1?"),
        ALL("All clues","≡"), REFERENCE("References","Ref"), LAYOUT("Button layout","▤");
        final String label, icon;
        Action(String label, String icon) { this.label = label; this.icon = icon; }
    }
    static final String CLASSIC = "Classic";
    static final class Layout {
        final String name;
        final List<Action> top, bottom;
        Layout(String name, List<Action> top, List<Action> bottom) {
            this.name = name;
            LinkedHashSet<Action> a = new LinkedHashSet<>(top), b = new LinkedHashSet<>(bottom);
            b.removeAll(a);
            this.top = Collections.unmodifiableList(new ArrayList<>(a));
            this.bottom = Collections.unmodifiableList(new ArrayList<>(b));
        }
        boolean compact() { return name.equals("Compact"); }
        boolean expanded() { return name.equals("Expanded"); }
    }
    final Map<String,Layout> choices = new LinkedHashMap<>();
    ButtonLayouts(String custom) {
        preset(CLASSIC, "MISSING NEW UNDO REDO ZOOM KEYS", "WORDS CLUES KEEP DELETE LOCK");
        preset("Compact", "MISSING NEW UNDO REDO ZOOM KEYS LAYOUT", "PREV WORDS CLUES KEEP DELETE LOCK NEXT");
        preset("Construction", "MISSING NEW REPAIR IMPROVE AROUND", "UNDO REDO WORDS KEEP LOCK KEYS");
        preset("Word Review", "MISSING NEW UNDO KEYS", "PREV KEEP DELETE LOCK NEXT WORDS");
        preset("Clue Editing", "MISSING NEW UNDO KEYS", "INDIVIDUAL ALL REFERENCE PREV NEXT");
        preset("Bottom Controls", "ZOOM KEYS LAYOUT", "MISSING NEW KEEP LOCK UNDO REDO WORDS CLUES");
        preset("Top Controls", "MISSING NEW KEEP DELETE LOCK UNDO REDO KEYS", "WORDS CLUES PREV NEXT");
        preset("Expanded", "MISSING NEW UNDO REDO KEYS", "KEEP DELETE WORDS INDIVIDUAL ALL LOCK LAYOUT");
        try {
            JSONArray rows = new JSONArray(custom);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String name = row.optString("name").trim();
                if (!name.isEmpty() && !choices.containsKey(name))
                    put(new Layout(name, read(row.optString("top")), read(row.optString("bottom"))));
            }
        } catch (Exception ignored) { /* Older installs have no custom layouts. */ }
    }
    private void preset(String name, String top, String bottom) { put(new Layout(name, read(top), read(bottom))); }
    private static List<Action> read(String value) {
        List<Action> out = new ArrayList<>();
        for (String id : value.split(" ")) try { out.add(Action.valueOf(id)); } catch (IllegalArgumentException unknown) { }
        return out;
    }
    private void put(Layout layout) { choices.put(layout.name, layout); }
    Layout get(String name) { return choices.containsKey(name) ? choices.get(name) : choices.get(CLASSIC); }
    List<String> names() { return new ArrayList<>(choices.keySet()); }
    boolean builtIn(String name) { return names().indexOf(name) >= 0 && names().indexOf(name) < 8; }
    void save(Layout layout) { if (!builtIn(layout.name) && !layout.name.trim().isEmpty()) put(layout); }
    String encode() {
        JSONArray rows = new JSONArray();
        for (Layout l : choices.values()) if (!builtIn(l.name)) try {
            rows.put(new JSONObject().put("name", l.name).put("top", join(l.top)).put("bottom", join(l.bottom)));
        } catch (org.json.JSONException impossible) { throw new IllegalStateException(impossible); }
        return rows.toString();
    }
    private static String join(List<Action> list) {
        List<String> ids = new ArrayList<>(); for (Action a : list) ids.add(a.name());
        return String.join(" ", ids);
    }
}
