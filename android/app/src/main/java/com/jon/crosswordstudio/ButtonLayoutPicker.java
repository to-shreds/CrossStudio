package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Selection and editing are drafts until Apply. The preview is a bitmap of a separate GridPage. */
final class ButtonLayoutPicker {
    private final MainActivity activity;
    private final ButtonLayouts layouts;
    private final Puzzle puzzle;
    private final Runnable applied;
    private final SharedPreferences prefs;
    private AlertDialog dialog;
    private LinearLayout body;
    private ImageView preview;
    private Button choice;
    private String global, local;
    private boolean puzzleScope;

    ButtonLayoutPicker(MainActivity activity, ButtonLayouts layouts, Puzzle puzzle, Runnable applied) {
        this.activity = activity; this.layouts = layouts; this.puzzle = puzzle; this.applied = applied;
        prefs = activity.getSharedPreferences("studio",0);
        global = layouts.get(prefs.getString("buttonLayout",ButtonLayouts.CLASSIC)).name;
        local = puzzle.buttonLayout;
    }
    void show() {
        body = column(); ScrollView scroll = new ScrollView(activity); scroll.addView(body);
        RadioGroup scopes = new RadioGroup(activity); scopes.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton all = radio("All puzzles"), one = radio("This puzzle");
        scopes.addView(all); scopes.addView(one); all.setChecked(true); body.addView(scopes);
        choice = button("", this::select); body.addView(choice);
        preview = new ImageView(activity); preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int height = Math.min(300, Math.max(120, activity.getResources().getConfiguration().screenHeightDp / 3));
        body.addView(preview,new LinearLayout.LayoutParams(-1,dp(height)));
        LinearLayout actions = new LinearLayout(activity);
        actions.addView(button("Customize", this::edit),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("Reset", () -> choose(puzzleScope ? "" : ButtonLayouts.CLASSIC)),new LinearLayout.LayoutParams(0,-2,1));
        body.addView(actions);
        scopes.setOnCheckedChangeListener((g,id) -> { puzzleScope = one.isChecked(); render(); });
        dialog = new AlertDialog.Builder(activity).setTitle("Button layout").setView(scroll).setNegativeButton("Cancel",null)
            .setPositiveButton("Apply",(d,w) -> {
                prefs.edit().putString("buttonLayout",global).putString("customButtons",layouts.encode()).apply();
                puzzle.buttonLayout = local; applied.run();
            }).show();
        render();
    }
    private void select() {
        List<String> names = layouts.names(); if (puzzleScope) names.add(0,"Inherit · " + global);
        String current = puzzleScope ? local : global;
        int at = puzzleScope && local.isEmpty() ? 0 : names.indexOf(current);
        new AlertDialog.Builder(activity).setTitle("Choose layout").setSingleChoiceItems(names.toArray(new String[0]),at,(d,i) -> {
            choose(puzzleScope && i == 0 ? "" : names.get(i)); d.dismiss();
        }).setNegativeButton("Cancel",null).show();
    }
    private void choose(String name) { if (puzzleScope) local = name; else global = name; render(); }
    private ButtonLayouts.Layout selected() { return layouts.get(puzzleScope && !local.isEmpty() ? local : global); }
    private void render() {
        ButtonLayouts.Layout layout = selected();
        choice.setText((puzzleScope && local.isEmpty() ? "Inherit · " : "") + layout.name + "  ▾");
        choice.setContentDescription("Choose button layout, " + choice.getText());
        preview.setImageBitmap(activity.layoutPreview(layout));
        preview.setContentDescription(layout.name + " preview, " + puzzle.size + " by " + puzzle.size +
            ". Above grid: " + actionLabels(layout.top) + ". Below grid: " + actionLabels(layout.bottom));
    }
    private static String actionLabels(List<ButtonLayouts.Action> list) {
        List<String> labels = new ArrayList<>(); for (ButtonLayouts.Action action : list) labels.add(action.label);
        return String.join(", ", labels);
    }
    private void edit() {
        ButtonLayouts.Layout base = selected();
        List<ButtonLayouts.Action> top = new ArrayList<>(base.top), bottom = new ArrayList<>(base.bottom);
        LinearLayout editor = column(); ScrollView scroll = new ScrollView(activity); scroll.addView(editor);
        EditText name = new EditText(activity); name.setSingleLine(); name.setHint("Layout name");
        name.setText(layouts.builtIn(base.name) ? "" : base.name); editor.addView(name);
        LinearLayout rows = column(); editor.addView(rows);
        Runnable refresh = new Runnable() { public void run() {
            rows.removeAllViews();
            editRow(rows,"Above grid",top,bottom,this); editRow(rows,"Below grid",bottom,top,this);
        }};
        refresh.run();
        AlertDialog editing = new AlertDialog.Builder(activity).setTitle("Custom layout").setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",null).show();
        editing.getButton(-1).setOnClickListener(v -> {
            String text = name.getText().toString().trim();
            if (text.isEmpty() || layouts.builtIn(text) || text.length() > 60) { name.setError("Choose a custom name (1 to 60 characters)."); return; }
            if (!text.equals(base.name) && layouts.choices.containsKey(text)) { name.setError("Name already in use."); return; }
            layouts.save(new ButtonLayouts.Layout(text,top,bottom)); editing.dismiss(); choose(text);
        });
    }
    private void editRow(LinearLayout box, String label, List<ButtonLayouts.Action> here, List<ButtonLayouts.Action> there, Runnable refresh) {
        TextView heading = new TextView(activity); heading.setText(label); heading.setAccessibilityHeading(true); box.addView(heading);
        for (int i=0; i<here.size(); i++) {
            final int index=i; ButtonLayouts.Action a=here.get(i);
            box.addView(button(a.label, () -> {
                List<String> moves = new ArrayList<>();
                if (index>0) moves.add("Move earlier"); if(index+1<here.size()) moves.add("Move later");
                moves.add(label.equals("Above grid") ? "Move below grid" : "Move above grid"); moves.add("Remove");
                new AlertDialog.Builder(activity).setTitle(a.label).setItems(moves.toArray(new String[0]),(d,n) -> {
                    String move=moves.get(n); here.remove(index);
                    if (move.equals("Move earlier")) here.add(index-1,a);
                    else if (move.equals("Move later")) here.add(index+1,a);
                    else if (!move.equals("Remove")) there.add(a);
                    refresh.run();
                }).show();
            }));
        }
        List<ButtonLayouts.Action> available=new ArrayList<>();
        for(ButtonLayouts.Action a:ButtonLayouts.Action.values()) if(!here.contains(a)&&!there.contains(a)) available.add(a);
        if (!available.isEmpty()) box.addView(button("Add action", () -> {
            String[] names=new String[available.size()]; for(int i=0;i<names.length;i++) names[i]=available.get(i).label;
            new AlertDialog.Builder(activity).setTitle("Add " + label.toLowerCase(java.util.Locale.ROOT)).setItems(names,(d,i) -> { here.add(available.get(i)); refresh.run(); }).show();
        }));
    }
    private RadioButton radio(String label) { RadioButton b = new RadioButton(activity); b.setId(View.generateViewId()); b.setText(label); return b; }
    private LinearLayout column() { LinearLayout box = new LinearLayout(activity); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(8),0,dp(8),0); return box; }
    private Button button(String text,Runnable click) { Button b=new Button(activity); b.setAllCaps(false); b.setText(text); b.setOnClickListener(v -> click.run()); return b; }
    private int dp(int value) { return Math.round(value*activity.getResources().getDisplayMetrics().density); }
}
