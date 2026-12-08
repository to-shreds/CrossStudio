package com.jon.crosswordstudio;

import java.util.Set;
import java.util.TreeSet;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Test-solve state, kept apart from the construction. It is built from a snapshot of the grid and
 * never writes to the Puzzle it came from: the construction's letters, clues and history are not
 * touched by solving, checking, revealing or resetting. Progress is saved under its own key.
 */
public final class SolveSession {
    public final int size;
    public final boolean[] blocks, circles;
    /** The construction's answer tokens at the time solving started (rebus squares hold every letter). */
    public final String[] solution;
    /** The solver's tokens: "" for an empty square. */
    public final String[] entries;
    public final boolean[] revealed;
    /** A hash of the grid and its answers; saved progress for a different grid is discarded. */
    public final String signature;
    public long elapsedMs;
    public boolean everRevealed;

    public SolveSession(Puzzle p) {
        size = p.size; blocks = p.blocks.clone(); circles = p.circles.clone();
        solution = new String[p.manual.length]; entries = new String[solution.length]; revealed = new boolean[solution.length];
        StringBuilder sig = new StringBuilder();
        for (int i = 0; i < solution.length; i++) {
            solution[i] = blocks[i] ? "." : p.displayedToken(i).trim();
            entries[i] = ""; sig.append(solution[i]).append('|');
        }
        signature = Integer.toHexString(sig.toString().hashCode()) + ":" + size;
    }

    public static boolean ready(Puzzle p) { return p.complete(); }

    public void enter(int cell, String token) {
        if (cell < 0 || cell >= entries.length || blocks[cell] || revealed[cell]) return;
        entries[cell] = token == null ? "" : token.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z]", "");
        if (entries[cell].length() > 12) entries[cell] = entries[cell].substring(0, 12);
    }

    /** A square is right only when it holds exactly the answer's token (all letters of a rebus). */
    public boolean correct(int cell) { return !blocks[cell] && entries[cell].equals(solution[cell]); }

    /** Filled squares in the given set that are wrong; empty squares are not counted as wrong. */
    public Set<Integer> wrong(Iterable<Integer> cells) {
        Set<Integer> out = new TreeSet<>();
        for (int i : cells) if (!blocks[i] && !entries[i].isEmpty() && !correct(i)) out.add(i);
        return out;
    }

    public void reveal(Iterable<Integer> cells) {
        for (int i : cells) if (!blocks[i]) { entries[i] = solution[i]; revealed[i] = true; everRevealed = true; }
    }

    public boolean full() { for (int i = 0; i < entries.length; i++) if (!blocks[i] && entries[i].isEmpty()) return false; return true; }
    public boolean solved() { for (int i = 0; i < entries.length; i++) if (!blocks[i] && !correct(i)) return false; return true; }
    public int filled() { int n = 0; for (int i = 0; i < entries.length; i++) if (!blocks[i] && !entries[i].isEmpty()) n++; return n; }
    public int open() { int n = 0; for (boolean b : blocks) if (!b) n++; return n; }

    public void reset() { for (int i = 0; i < entries.length; i++) { entries[i] = ""; revealed[i] = false; } elapsedMs = 0; everRevealed = false; }

    public JSONObject toJson() {
        try {
            JSONObject o = new JSONObject().put("signature", signature).put("entries", new JSONArray(entries)).put("elapsedMs", elapsedMs).put("everRevealed", everRevealed);
            JSONArray r = new JSONArray(); for (int i = 0; i < revealed.length; i++) if (revealed[i]) r.put(i); o.put("revealed", r);
            return o;
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    /** Restores saved progress when it belongs to this exact grid and answer set; otherwise starts fresh. */
    public boolean restore(JSONObject o) {
        if (o == null || !signature.equals(o.optString("signature"))) return false;
        JSONArray e = o.optJSONArray("entries"); if (e == null || e.length() != entries.length) return false;
        for (int i = 0; i < entries.length; i++) if (!blocks[i]) enter(i, e.optString(i, ""));
        JSONArray r = o.optJSONArray("revealed");
        for (int k = 0; r != null && k < r.length(); k++) { int i = r.optInt(k, -1); if (i >= 0 && i < revealed.length && !blocks[i]) { revealed[i] = true; entries[i] = solution[i]; } }
        elapsedMs = Math.max(0, o.optLong("elapsedMs")); everRevealed = o.optBoolean("everRevealed");
        return true;
    }

    /** A display-only Puzzle for the grid widget: the solver's letters as typed letters, no fill. Never saved. */
    public Puzzle displayPuzzle(Puzzle source) {
        Puzzle view = new Puzzle(size);
        for (int i = 0; i < entries.length; i++) {
            view.blocks[i] = blocks[i]; view.circles[i] = circles[i];
            if (!blocks[i] && !entries[i].isEmpty()) view.setManualToken(i, entries[i]);
        }
        view.selected = source.selected; view.across = source.across;
        if (view.blocks[view.selected]) view.selectFirstOpen();
        return view;
    }
}
