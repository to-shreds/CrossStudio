package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import java.util.Random;

final class AutoclueDialog {
    interface Host { Puzzle puzzle(); boolean current(); void applied(); void undoBatch(); void chooseClueFile(); void forgetClueFile(); }
    private final Context context; private final Host host; private final EditHistory edits; private final Puzzle puzzle;
    private final String only;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Autoclue.Draft draft;
    private boolean reviewBefore;
    private Object undoStep;
    static final String FILE_PREF="autoclueLocalCluedata";
    private final ReferenceLookup lookup;
    private final String localFile;
    AutoclueDialog(Context context, Host host, EditHistory edits, Puzzle.Entry entry) {
        this.context=context; this.host=host; this.edits=edits; puzzle=host.puzzle(); only=entry==null?null:entry.key();
        lookup=ReferenceTools.lookup(context);
        prefs=context.getSharedPreferences("studio",0);
        localFile=prefs.getString(FILE_PREF,"");
    }
    void open() {
        LinearLayout box=column();
        TextView note=new TextView(context); note.setText(!localFile.isEmpty() ? "Uses your Ginsberg clue file on this device." : only!=null ? "Looks up this answer on Crosshare. Your grid and draft clues stay on this device."
            : lookup.permitsPuzzleRequests ? "Autoclue sends eligible answers individually, up to 10 at a time, and slows down if requests fail. Your grid and clue drafts stay on this device."
            : "Choose a Ginsberg clue file for whole-puzzle lookup. Otherwise, only cached clues are available."); box.addView(note);
        int fromPuzzle=Autoclue.target(puzzle.targetDay);
        boolean sunday=puzzle.targetDay.toLowerCase(java.util.Locale.ROOT).startsWith("sun");
        String[] days={"Select difficulty","Mon","Tue","Wed","Thur","Fri","Sat"};
        Spinner day=picker(box,"Target difficulty",days,Math.max(0,Math.min(6,prefs.getInt("autoclueDay",sunday?0:fromPuzzle+1))));
        Spinner mode=picker(box,"Selection strategy",new String[]{"Balanced","Most used","Least used","Random matching"},Math.max(0,Math.min(3,prefs.getInt("autoclueMode",0))));
        Spinner scope=picker(box,"Clues to fill",new String[]{"Fill empty clues only","Fill empty and replace Autoclued clues","Replace all clues, including manually authored clues"},
            prefs.getBoolean("autoclueRefreshGenerated",false) ? 1 : 0);
        boolean needsReview=false;
        for(Puzzle.Entry entry:puzzle.entries()) if((only==null || only.equals(entry.key())) && puzzle.clueNeedsReview(entry)) needsReview=true;
        CheckBox changed=needsReview ? check(box,"Also replace eligible drafts written for changed answers",false) : null;
        CheckBox review=check(box,"Review clues before applying",prefs.getBoolean("autoclueReview",false));
        CheckBox fallback=check(box,"Allow nearest difficulty",prefs.getBoolean("autoclueNearest",false));
        AlertDialog options=new AlertDialog.Builder(context).setTitle(only==null?"Autoclue":"New clue").setView(scroll(box)).setNegativeButton("Cancel",null)
            .setNeutralButton(localFile.isEmpty()?"Clue file…":"Clue source…",(d,w)->{
                if(localFile.isEmpty()) host.chooseClueFile();
                else new AlertDialog.Builder(context).setTitle("Clue source").setItems(new String[]{"Choose another Ginsberg file…","Disconnect clue file"},(dlg,index)->{
                    if(index==0) host.chooseClueFile(); else host.forgetClueFile();
                }).setNegativeButton("Cancel",null).show();
            }).setPositiveButton(review.isChecked()?"Preview":"Find clues",null).show();
        review.setOnCheckedChangeListener((b,value)->options.getButton(-1).setText(value?"Preview":"Find clues"));
        options.getButton(-1).setOnClickListener(v->{
            int target=day.getSelectedItemPosition()-1;
            if(target<0) { day.performClick(); return; }
            if(!host.current()) { options.dismiss(); return; }
            Autoclue.Scope selected=Autoclue.Scope.values()[scope.getSelectedItemPosition()];
            reviewBefore=review.isChecked();
            SharedPreferences.Editor save=prefs.edit().putInt("autoclueDay",target+1).putInt("autoclueMode",mode.getSelectedItemPosition())
                .putBoolean("autoclueNearest",fallback.isChecked()).putBoolean("autoclueReview",reviewBefore);
            if(selected!=Autoclue.Scope.ALL) save.putBoolean("autoclueRefreshGenerated",selected==Autoclue.Scope.GENERATED);
            save.apply();
            draft=new Autoclue.Draft(puzzle,only,target,Autoclue.Mode.values()[mode.getSelectedItemPosition()],fallback.isChecked(),
                selected,changed!=null && changed.isChecked(),new Random());
            options.dismiss(); if(localFile.isEmpty()) progress(); else readFile();
        });
    }
    private void progress() {
        TextView count=new TextView(context); count.setPadding(dp(20),dp(12),dp(20),dp(12));
        AutoclueRetrieval retrieval=new AutoclueRetrieval(draft,lookup);
        AlertDialog progress=new AlertDialog.Builder(context).setTitle("Selecting clues").setView(count).setNegativeButton("Cancel",(d,w)->retrieval.cancel()).create();
        progress.setOnCancelListener(d->retrieval.cancel()); progress.show();
        handler.post(new Runnable() {
            int displayed = -1;
            public void run() {
                if(draft.cancelled || !progress.isShowing() || !host.current()) { retrieval.cancel(); progress.dismiss(); return; }
                long wait=retrieval.advance();
                if (displayed != draft.index) {
                    displayed = draft.index;
                    count.setText("Checking clue history · "+displayed+" / "+draft.entries.size());
                }
                if(wait>=0) handler.postDelayed(this,wait);
                else { progress.dismiss(); finished(); }
            }
        });
    }
    private void readFile() {
        Set<String> missing=draft.neededAnswers();
        Map<String,List<ReferenceTools.ClueRow>> cached=new HashMap<>();
        for(String answer:missing) {
            ReferenceLookup.Result hit=lookup.cached(answer);
            if(hit!=null) cached.put(answer,hit.rows);
        }
        missing.removeAll(cached.keySet());
        TextView count=new TextView(context); count.setPadding(dp(20),dp(12),dp(20),dp(12));
        count.setText("Looking up "+missing.size()+" answers on this device");
        AlertDialog progress=new AlertDialog.Builder(context).setTitle("Reading clue file").setView(count).setNegativeButton("Cancel",null).create();
        Thread worker=new Thread(()->{
            Map<String,List<ReferenceTools.ClueRow>> fetched=null;
            try {
                fetched=GinsbergClueFile.read(()->context.getContentResolver().openInputStream(Uri.parse(localFile)),missing,
                    scanned->handler.post(()->{ if(progress.isShowing()) count.setText("Checked "+scanned+" records"); }));
            } catch(java.io.IOException | RuntimeException ex) { /* Refused, missing or unsupported source. Keep cached rows. */ }
            final Map<String,List<ReferenceTools.ClueRow>> fileRows=fetched;
            handler.post(()->{
                if(!progress.isShowing() || !host.current() || draft.cancelled) { draft.cancel(); progress.dismiss(); return; }
                do {
                    String answer=draft.nextAnswer();
                    if(answer!=null && fileRows==null && !cached.containsKey(answer)) draft.sourceFailures++;
                } while(draft.step(a->cached.containsKey(a) ? cached.get(a) : fileRows==null ? null : fileRows.getOrDefault(a,Collections.emptyList())));
                progress.dismiss(); finished();
            });
        },"Autoclue file");
        Runnable cancel=()->{ draft.cancel(); worker.interrupt(); };
        progress.setOnCancelListener(d->cancel.run()); progress.show();
        progress.getButton(-2).setOnClickListener(v->{ cancel.run(); progress.dismiss(); }); worker.start();
        handler.postDelayed(new Runnable(){ public void run() {
            if(!progress.isShowing()) return;
            if(!host.current()) { cancel.run(); progress.dismiss(); } else handler.postDelayed(this,250);
        }},250);
    }
    private void finished() {
        if(!host.current() || !draft.matches(host.puzzle())) { stale(); return; }
        if(reviewBefore && !draft.picks.isEmpty()) review();
        else applyAndSummarize();
    }
    private void applyAndSummarize() {
        if(!host.current() || !draft.matches(host.puzzle())) { stale(); return; }
        boolean applied=draft.apply(host.puzzle(),edits);
        if(applied) { undoStep=edits.latestUndo(); host.applied(); }
        AlertDialog.Builder summary=new AlertDialog.Builder(context).setTitle(applied?"Autoclue applied":"Autoclue finished")
            .setMessage(draft.counts()).setPositiveButton("Done",null).setNeutralButton("Review",(d,w)->review());
        if(applied) summary.setNegativeButton("Undo",(d,w)->undo());
        summary.show();
    }
    private void review() {
        StringBuilder lines=new StringBuilder(draft.counts());
        if(draft.notFetched>draft.sourceFailures && localFile.isEmpty() && !lookup.permitsPuzzleRequests && only==null)
            lines.append("\n\nChoose Clue file for whole-puzzle lookup, or use New clue for one answer.");
        if(draft.lookupPaused || draft.sourceFailures>0) lines.append(localFile.isEmpty()?"\n\nOnline lookup paused. You can use the clues already found and try again later.":"\n\nCould not read the Ginsberg file. Choose an uncompressed cluedata file on this device.");
        for(Autoclue.Pick pick:draft.picks) {
            lines.append("\n\n").append(pick.label).append(" · ").append(pick.answer).append(" · ").append(pick.row.weekday());
            if(pick.row.day()!=draft.target) lines.append(" (nearest)");
            Puzzle.Clue old=draft.saved.get(pick.key);
            if(old!=null && !old.text.trim().isEmpty()) lines.append("\nPrevious: ").append(old.text);
            lines.append("\n").append(pick.row.text);
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(context).setTitle(draft.applied?"Applied clues":"Autoclue preview").setMessage(lines.toString()).setNegativeButton("Close",(d,w)->draft.cancel());
        if(!draft.applied && !draft.picks.isEmpty()) dialog.setPositiveButton("Apply",(d,w)->applyAndSummarize());
        if(draft.applied) dialog.setNeutralButton("Undo",(d,w)->undo());
        dialog.setOnCancelListener(d->draft.cancel()).show();
    }
    private void undo() {
        if (undoStep!=null && edits.latestUndo()==undoStep) host.undoBatch(); else stale();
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
