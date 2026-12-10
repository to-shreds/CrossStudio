package com.jon.crosswordstudio;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/** A grid step restores its snapshot and retains later authoring. An Autoclue step touches only
 * the wording and provenance it applied. An intervening manual edit always survives. */
public final class EditHistory {
    public static final int LIMIT=100;
    private static final class Step {
        Puzzle grid;
        Map<String,Puzzle.Clue> before, after;
        Step(Puzzle p) { grid=p.copy(); }
        Step(Map<String,Puzzle.Clue> before,Map<String,Puzzle.Clue> after) { this.before=copy(before); this.after=copy(after); }
        private static Map<String,Puzzle.Clue> copy(Map<String,Puzzle.Clue> in) {
            Map<String,Puzzle.Clue> out=new LinkedHashMap<>(); for(Map.Entry<String,Puzzle.Clue> e:in.entrySet()) out.put(e.getKey(),e.getValue()==null?null:e.getValue().copy()); return out;
        }
    }
    private final ArrayDeque<Step> undo=new ArrayDeque<>(), redo=new ArrayDeque<>();
    private void remember(Step step) { undo.addLast(step); while(undo.size()>LIMIT) undo.removeFirst(); redo.clear(); }
    public void remember(Puzzle p) { remember(new Step(p)); }
    void rememberClues(Map<String,Puzzle.Clue> before,Map<String,Puzzle.Clue> after) { remember(new Step(before,after)); }
    Object latestUndo() { return undo.peekLast(); }
    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
    public int undoSteps() { return undo.size(); }
    boolean cluesOnly(boolean forward) { Step next=(forward?redo:undo).peekLast(); return next!=null && next.grid==null; }
    public Puzzle restore(Puzzle current,boolean forward) {
        ArrayDeque<Step> source=forward?redo:undo, target=forward?undo:redo;
        if(source.isEmpty()) return null;
        Step step=source.removeLast();
        if(step.grid!=null) {
            target.addLast(new Step(current)); step.grid.preserveAuthoringFrom(current); return step.grid;
        }
        Map<String,Puzzle.Clue> from=forward?step.before:step.after,to=forward?step.after:step.before;
        Map<String,Puzzle.Clue> before=new LinkedHashMap<>(), after=new LinkedHashMap<>();
        for(String key:to.keySet()) {
            if(!Puzzle.Clue.same(current.clues.get(key),from.get(key))) continue;
            Puzzle.Clue c=to.get(key); if(c==null) current.clues.remove(key); else current.clues.put(key,c.copy());
            before.put(key,step.before.get(key)); after.put(key,step.after.get(key));
        }
        target.addLast(new Step(before,after)); return current;
    }
    public void clear() { undo.clear(); redo.clear(); }
}
