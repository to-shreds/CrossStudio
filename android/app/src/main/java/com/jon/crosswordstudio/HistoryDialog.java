package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputFilter;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;

final class HistoryDialog {
    interface Host {
        Puzzle puzzle();
        long lastSave();
        int interval();
        int limit();
        void configure(int minutes, int keep) throws Exception;
        void restore(PuzzleHistory.Item item) throws Exception;
    }
    interface Action { void run() throws Exception; }
    private final Context context;
    private final PuzzleHistory history;
    private final Host host;
    HistoryDialog(Context context, PuzzleHistory history, Host host) {
        this.context = context; this.history = history; this.host = host;
    }
    private void perform(Action action) {
        try { action.run(); }
        catch (Exception error) {
            new AlertDialog.Builder(context).setTitle("Puzzle history").setMessage(error.getMessage())
                    .setPositiveButton("Close",null).show();
        }
    }
    private String date(long time) { return DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM).format(new Date(time)); }
    void show() { perform(() -> {
        List<PuzzleHistory.Item> items = history.list(host.puzzle().id);
        long saved = host.lastSave();
        String last = saved == 0 ? "Draft has no successful save yet" : "Draft saved " + date(saved);
        String[] rows = new String[items.size()];
        for (int i=0; i<items.size(); i++) {
            PuzzleHistory.Item item = items.get(i);
            rows[i] = (item.pinned ? "★ " : "") + item.label() + "\n" + date(item.time()) + " · " +
                    item.header.optInt("fixed") + " fixed · " + item.header.optInt("clues") + " clues/drafts";
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(context).setTitle("Puzzle history")
                .setNeutralButton("Settings",(d,w)->settings()).setNegativeButton("Close",null);
        LinearLayout body = column();
        TextView detail = new TextView(context);
        detail.setText(last + "\n" + (host.interval()==0 ? "History is off. Autosave is on." :
                "Changed puzzles are captured every " + host.interval() + " min.") + (items.isEmpty() ? "\nNo checkpoints yet." : ""));
        body.addView(detail);
        ListView list = new ListView(context);
        list.setAdapter(new ArrayAdapter<>(context,android.R.layout.simple_list_item_1,rows));
        body.addView(list, new LinearLayout.LayoutParams(-1,-2));
        dialog.setView(body);
        if(host.interval()>0) dialog.setPositiveButton("New checkpoint",(d,w)->named());
        AlertDialog shown = dialog.show();
        list.setOnItemClickListener((parent,v,pos,id)->{shown.dismiss(); preview(items.get(pos));});
    }); }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(context); layout.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(16 * context.getResources().getDisplayMetrics().density);
        layout.setPadding(pad,pad/2,pad,pad/2); return layout;
    }
    private void named() {
        LinearLayout body=column(); EditText name=new EditText(context); name.setSingleLine();
        name.setHint("Checkpoint name"); name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)}); body.addView(name);
        CheckBox pin=new CheckBox(context);pin.setText("Pin this checkpoint");body.addView(pin);
        new AlertDialog.Builder(context).setTitle("New checkpoint").setView(body).setNegativeButton("Cancel",null)
                .setPositiveButton("Save",(d,w)->perform(()->{history.checkpoint(host.puzzle(),name.getText().toString(),pin.isChecked(),false,host.limit());show();})).show();
    }
    private void preview(PuzzleHistory.Item item) { perform(()->{
        Puzzle p=history.preview(host.puzzle().id,item);
        LinearLayout body=column(); ScrollView scroll=new ScrollView(context); scroll.addView(body);
        TextView title=new TextView(context);title.setText(p.title+" · "+p.size+" × "+p.size+"\n"+date(item.time()));body.addView(title);
        GridView grid=new GridView(context,(cell,repeat)->{}); grid.bind(p); grid.setContentDescription("Saved grid preview");
        body.addView(grid,new LinearLayout.LayoutParams(-1,Math.round(245*context.getResources().getDisplayMetrics().density)));
        StringBuilder clues=new StringBuilder(); Set<String> active=new HashSet<>();
        for(Puzzle.Entry e:p.entries()) {
            active.add(e.key()); Puzzle.Clue clue=p.clue(e);
            if(clue!=null && !clue.text.isEmpty()) clues.append(e.label()).append(" · ").append(clue.text).append('\n');
        }
        for(Map.Entry<String,Puzzle.Clue> entry:p.clues.entrySet()) if(!active.contains(entry.getKey()))
            clues.append("Retained draft · ").append(entry.getValue().text).append('\n');
        TextView lines=new TextView(context);lines.setText(clues.length()==0?"No written clues":clues.toString());body.addView(lines);
        AlertDialog.Builder dialog=new AlertDialog.Builder(context).setTitle(item.label()).setView(scroll)
                .setNegativeButton("Back",(d,w)->show()).setNeutralButton(item.pinned?"Unpin":"Pin",(d,w)->perform(()->{
                    history.pin(host.puzzle().id,item,!item.pinned,host.limit()); show();
                }));
        if(host.interval()>0) dialog.setPositiveButton("Restore…",(d,w)->new AlertDialog.Builder(context)
                .setTitle("Restore this checkpoint?").setMessage("Your current puzzle will be saved as “Before restore”. The restored grid will be checked again.")
                .setNegativeButton("Cancel",null).setPositiveButton("Restore",(a,b)->perform(()->host.restore(item))).show());
        dialog.show();
    }); }
    private Spinner choices(LinearLayout body, String label, String[] labels, int selected) {
        TextView text=new TextView(context);text.setText(label);body.addView(text);
        Spinner spinner=new Spinner(context);spinner.setAdapter(new ArrayAdapter<>(context,android.R.layout.simple_spinner_dropdown_item,labels));
        spinner.setSelection(selected);body.addView(spinner);return spinner;
    }
    private void settings() {
        LinearLayout body=column(); List<String> intervals=new ArrayList<>();intervals.add("Off");
        for(int minutes:PuzzleHistory.INTERVALS) intervals.add(minutes+" min");
        Spinner interval=choices(body,"Automatic checkpoints",intervals.toArray(new String[0]),Math.max(0,intervals.indexOf(host.interval()+" min")));
        List<String> counts=new ArrayList<>();for(int n:PuzzleHistory.LIMITS) counts.add(String.valueOf(n));
        Spinner keep=choices(body,"Recent checkpoints per puzzle",counts.toArray(new String[0]),counts.indexOf(String.valueOf(host.limit())));
        TextView note=new TextView(context);note.setText("Pinned checkpoints and the latest pre-restore copy are kept separately. Autosave always stays on.");body.addView(note);
        new AlertDialog.Builder(context).setTitle("History settings").setView(body).setNegativeButton("Cancel",null)
                .setPositiveButton("Apply",(d,w)->perform(()->{int i=interval.getSelectedItemPosition();host.configure(i==0?0:PuzzleHistory.INTERVALS[i-1],PuzzleHistory.LIMITS[keep.getSelectedItemPosition()]);show();})).show();
    }
}
