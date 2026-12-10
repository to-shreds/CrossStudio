package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import java.util.List;
import java.util.Random;

final class AutoclueDialog {
    interface Host { Puzzle puzzle(); boolean current(); void applied(); }
    private final Context context; private final Host host; private final EditHistory edits; private final Puzzle puzzle;
    private final String only;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Autoclue.Draft draft;
    AutoclueDialog(Context context, Host host, EditHistory edits, Puzzle.Entry entry) {
        this.context=context; this.host=host; this.edits=edits; puzzle=host.puzzle(); only=entry==null?null:entry.key();
        prefs=context.getSharedPreferences("studio",0);
    }
    void open() {
        LinearLayout box=column();
        TextView note=new TextView(context); note.setText("Uses historical references already opened on this device. No answers are sent."); box.addView(note);
        int fromPuzzle=Autoclue.target(puzzle.targetDay);
        boolean sunday=puzzle.targetDay.toLowerCase(java.util.Locale.ROOT).startsWith("sun");
        String[] days={"Select difficulty","Mon","Tue","Wed","Thur","Fri","Sat"};
        Spinner day=picker(box,"Target difficulty",days,sunday?0:fromPuzzle>=0?fromPuzzle+1:Math.max(0,Math.min(6,prefs.getInt("autoclueDay",0))));
        Spinner mode=picker(box,"Selection strategy",new String[]{"Balanced","Most used","Least used","Random matching"},Math.max(0,Math.min(3,prefs.getInt("autoclueMode",0))));
        CheckBox preserve=check(box,"Preserve existing clues",true);
        boolean hasHistorical=false; for(Puzzle.Clue c:puzzle.clues.values()) if(c.historical()) { hasHistorical=true; break; }
        final CheckBox reroll=only==null && hasHistorical ? check(box,"Reroll historical clues",false) : null;
        CheckBox fallback=check(box,"Allow nearest difficulty",prefs.getBoolean("autoclueNearest",false));
        AlertDialog options=new AlertDialog.Builder(context).setTitle(only==null?"Autoclue":"New clue").setView(scroll(box)).setNegativeButton("Cancel",null).setPositiveButton("Preview",null).show();
        options.getButton(-1).setOnClickListener(v->{
            int target=day.getSelectedItemPosition()-1;
            if(target<0) { day.performClick(); return; }
            boolean replace=!preserve.isChecked();
            Runnable start=()->{
                if(!host.current()) { options.dismiss(); return; }
                prefs.edit().putInt("autoclueDay",target+1).putInt("autoclueMode",mode.getSelectedItemPosition()).putBoolean("autoclueNearest",fallback.isChecked()).apply();
                draft=new Autoclue.Draft(puzzle,only,target,Autoclue.Mode.values()[mode.getSelectedItemPosition()],fallback.isChecked(),replace,new Random());
                draft.rerollHistorical=reroll!=null && reroll.isChecked();
                options.dismiss(); progress();
            };
            if(replace) new AlertDialog.Builder(context).setTitle("Replace existing clues?").setMessage("The preview can include authored and review-needed clues. Apply replaces the wording shown.")
                .setNegativeButton("Keep editing",null).setPositiveButton("Preview replacements",(a,b)->start.run()).show();
            else start.run();
        });
    }
    private void progress() {
        TextView count=new TextView(context); count.setPadding(dp(20),dp(12),dp(20),dp(12));
        AlertDialog progress=new AlertDialog.Builder(context).setTitle("Selecting clues").setView(count).setNegativeButton("Cancel",(d,w)->draft.cancel()).create();
        progress.setOnCancelListener(d->draft.cancel()); progress.show();
        final ReferenceLookup lookup=ReferenceTools.lookup(context);
        Autoclue.Cache cache=answer->{ ReferenceLookup.Result r=lookup.cached(answer); return r!=null && r.state==ReferenceLookup.State.READY ? r.rows : null; };
        handler.post(new Runnable() { public void run() {
            if(draft.cancelled || !progress.isShowing() || !host.current()) { draft.cancel(); progress.dismiss(); return; }
            boolean more=draft.step(cache); count.setText(draft.index+" / "+draft.entries.size());
            if(more) handler.post(this); else { progress.dismiss(); if(draft.matches(host.puzzle())) review(); else stale(); }
        }});
    }
    private void review() {
        StringBuilder lines=new StringBuilder(draft.counts());
        for(Autoclue.Pick pick:draft.picks) {
            lines.append("\n\n").append(pick.label).append(" · ").append(pick.answer).append(" · ").append(pick.row.weekday());
            if(pick.row.day()!=draft.target) lines.append(" (nearest)");
            Puzzle.Clue old=draft.saved.get(pick.key);
            if(old!=null && !old.text.trim().isEmpty()) lines.append("\nPrevious: ").append(old.text);
            lines.append("\n").append(pick.row.text);
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(context).setTitle("Autoclue preview").setMessage(lines.toString()).setNegativeButton("Close",(d,w)->draft.cancel());
        if(!draft.picks.isEmpty()) dialog.setPositiveButton("Apply",(d,w)->{
            if(host.current() && draft.apply(host.puzzle(),edits)) host.applied(); else stale();
        });
        dialog.setOnCancelListener(d->draft.cancel()).show();
    }
    private void stale() { Toast.makeText(context,"Puzzle changed. Open Autoclue again.",Toast.LENGTH_SHORT).show(); }
    private Spinner picker(LinearLayout box,String label,String[] choices,int selected) {
        TextView text=new TextView(context); text.setText(label); box.addView(text); Spinner control=new Spinner(context);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(context,android.R.layout.simple_spinner_item,choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); control.setAdapter(adapter); control.setContentDescription(label);
        control.setSelection(selected); box.addView(control); return control;
    }
    private CheckBox check(LinearLayout box,String label,boolean checked) { CheckBox v=new CheckBox(context); v.setText(label); v.setChecked(checked); box.addView(v); return v; }
    private LinearLayout column() { LinearLayout box=new LinearLayout(context); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(16),dp(8),dp(16),dp(8)); return box; }
    private ScrollView scroll(LinearLayout box) { ScrollView scroll=new ScrollView(context); scroll.addView(box); return scroll; }
    private int dp(int value) { return Math.round(context.getResources().getDisplayMetrics().density*value); }
}
