package com.jon.crosswordstudio;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Snapshot used by exporters. Rebus text is one cell, not several grid squares. */
public final class SubmissionData {
    public final int size;
    public final String[] cells;
    public final boolean[] circles;
    public String title = "", author = "", copyright = "", notes = "";
    public String address = "", email = "", phone = "", themeDescription = "";
    public boolean themeless;
    public String targetDay="Unspecified", difficulty="Unspecified", fileSurname="";
    public final Map<String,String> editorialFlags=new LinkedHashMap<>();
    public final Map<String,String> clues = new LinkedHashMap<>();
    public final Map<String,String> clueSources = new LinkedHashMap<>();
    public final Set<String> historicalClues = new LinkedHashSet<>();
    public final Set<String> reviewClues = new LinkedHashSet<>();
    public final Set<String> themeKeys = new LinkedHashSet<>();
    public String revealerKey = "";
    public final Set<String> requiredThemeAnswers = new LinkedHashSet<>();
    public String requiredRevealerAnswer = "";

    public static boolean newspaperSize(int size) { return size==15 || size==21; }
    public static boolean constructionSize(int size) { return size==5 || size==9 || size==11 || newspaperSize(size); }

    public SubmissionData(int size) {
        if (size < 3 || size > 25) throw new IllegalArgumentException("Unsupported crossword dimensions.");
        this.size = size; cells = new String[size * size]; circles = new boolean[cells.length];
        Arrays.fill(cells, "");
    }
    public boolean block(int i) { return ".".equals(cells[i]) || "#".equals(cells[i]); }
    public String token(int i) { return cells[i] == null ? "" : cells[i].trim(); }
    public String clue(Entry e) { String s = clues.get(e.key()); return s == null ? "" : s; }
    public String answer(Entry e) { StringBuilder s = new StringBuilder(); for (int i : e.cells) s.append(token(i).isEmpty() ? "?" : token(i)); return s.toString(); }
    public String answerWithRebuses(Entry e) { StringBuilder s = new StringBuilder(); for (int i : e.cells) { String t = token(i); s.append(t.length() > 1 ? "[" + t + "]" : t.isEmpty() ? "?" : t); } return s.toString(); }
    public int blocks() { int count = 0; for (int i = 0; i < cells.length; i++) if (block(i)) count++; return count; }
    public int rebuses() { int count = 0; for (int i = 0; i < cells.length; i++) if (!block(i) && token(i).length() > 1) count++; return count; }
    public int[] numbers() { int[] n = new int[cells.length]; for (Entry e : entries()) n[e.cells[0]] = e.number; return n; }
    public boolean complete() { for (int i = 0; i < cells.length; i++) if (!block(i) && !token(i).matches("[A-Z]{1,12}")) return false; return true; }
    public boolean symmetric() { for (int i = 0; i < cells.length; i++) if (block(i) != block(cells.length - i - 1)) return false; return true; }
    public boolean leftRightSymmetric() { for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) if (block(y*size+x) != block(y*size+size-x-1)) return false; return true; }
    public boolean connected() {
        int first = -1, open = 0; for (int i = 0; i < cells.length; i++) if (!block(i)) { open++; first = i; }
        if (first < 0) return false;
        boolean[] seen = new boolean[cells.length]; ArrayDeque<Integer> queue = new ArrayDeque<>(); seen[first] = true; queue.add(first); int reached = 0;
        while (!queue.isEmpty()) { int i = queue.removeFirst(); reached++; int x = i % size, y = i / size; int[] next = {x>0?i-1:-1,x<size-1?i+1:-1,y>0?i-size:-1,y<size-1?i+size:-1}; for (int n : next) if (n>=0 && !seen[n] && !block(n)) { seen[n]=true;queue.add(n); } }
        return reached == open;
    }
    public List<Entry> entries() {
        List<Entry> out = new ArrayList<>(); int number = 0;
        for (int i = 0; i < cells.length; i++) {
            if (block(i)) continue;
            boolean across = i % size == 0 || block(i-1), down = i < size || block(i-size);
            if (across || down) number++;
            if (across) out.add(new Entry(number, true, run(i,true)));
            if (down) out.add(new Entry(number, false, run(i,false)));
        }
        return out;
    }
    private int[] run(int start, boolean across) {
        List<Integer> list = new ArrayList<>();
        for (int i = start; i < cells.length && !block(i) && (!across || i/size == start/size); i += across?1:size) list.add(i);
        int[] out = new int[list.size()]; for (int j = 0; j < out.length; j++) out[j] = list.get(j); return out;
    }
    public static final class Entry {
        public final int number; public final boolean across; public final int[] cells;
        Entry(int number, boolean across, int[] cells) { this.number=number;this.across=across;this.cells=cells; }
        public String key() { return (across?"A":"D") + number; }
        public String label() { return number + (across?" Across":" Down"); }
    }
}
