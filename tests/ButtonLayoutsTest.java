package com.jon.crosswordstudio;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

public final class ButtonLayoutsTest {
    static void check(boolean ok,String msg) { if (!ok) throw new AssertionError(msg); }
    public static void main(String[] args) throws Exception {
        ButtonLayouts layouts=new ButtonLayouts("[]");
        check(layouts.names().size()==8,"eight presets"); check(layouts.get("gone").name.equals("Classic"),"upgrade fallback");
        HashSet<String> arrangements=new HashSet<>();
        for(String name:layouts.names()) {
            ButtonLayouts.Layout l=layouts.get(name);
            HashSet<ButtonLayouts.Action> seen=new HashSet<>(l.top); seen.addAll(l.bottom);
            check(seen.size()==l.top.size()+l.bottom.size(),"action duplicated: "+name);
            check(arrangements.add(l.top+" / "+l.bottom),"duplicate arrangement");
            check(seen.contains(ButtonLayouts.Action.MISSING)&&seen.contains(ButtonLayouts.Action.NEW),"primary fills reachable: "+name);
        }
        List<ButtonLayouts.Action> top=Arrays.asList(ButtonLayouts.Action.KEEP,ButtonLayouts.Action.NEXT,ButtonLayouts.Action.KEEP);
        List<ButtonLayouts.Action> bottom=Arrays.asList(ButtonLayouts.Action.MISSING,ButtonLayouts.Action.KEEP);
        layouts.save(new ButtonLayouts.Layout("My review",top,bottom));
        ButtonLayouts loaded=new ButtonLayouts(layouts.encode());
        check(loaded.get("My review").top.equals(top.subList(0,2))&&loaded.get("My review").bottom.equals(bottom.subList(0,1)),"custom order and placement round trip");
        for(int size:new int[]{15,21}) {
            Puzzle p=new Puzzle(size); p.buttonLayout="My review";
            Puzzle reopened=ProjectStore.decode(ProjectStore.encode(p));
            check(reopened.buttonLayout.equals(p.buttonLayout),"local persistence");
            EditHistory h=new EditHistory(); h.remember(p); p.buttonLayout="Classic"; check(h.restore(p,false).buttonLayout.equals("Classic"),"grid undo preserves appearance");
        }
        System.out.println("PASS ButtonLayoutsTest: eight distinct layouts, stable action IDs, duplicate handling, named JSON and puzzle round trips at both sizes.");
    }
}
