package com.jon.crosswordstudio;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Themes are authored here; every offered placement is proved by a complete fill. */
public final class ThemePlannerView extends LinearLayout {
    public interface Host { Puzzle puzzle(); void saved(); void back(); void search(JSONObject request, EngineController.ThemeListener listener); void cancel(); void apply(JSONObject plan); }
    private final Host host; private final JSONArray catalog;
    private final EditText words, revealer; private final Spinner position, scope, size;
    private final CheckBox across, symmetric; private final TextView progress;
    private final LinearLayout results; private final Button search;
    private boolean loading, searching; private String rendered = ""; private long lastRender;
    public ThemePlannerView(Context c,JSONArray catalog,Host host){
        super(c);this.host=host;this.catalog=catalog;setOrientation(VERTICAL);setBackgroundColor(0xfff4f5f1);setFitsSystemWindows(true);
        LinearLayout header=row();header.addView(button("‹ Grid",()->host.back()),new LayoutParams(dp(72),dp(44)));TextView title=text("Themes and placement",19);header.addView(title,new LayoutParams(0,-2,1));addView(header);
        ScrollView scroll=new ScrollView(c);LinearLayout body=new LinearLayout(c);body.setOrientation(VERTICAL);body.setPadding(dp(12),dp(4),dp(12),dp(10));scroll.addView(body);addView(scroll,new LayoutParams(-1,0,1));
        body.addView(text("Enter your theme answers. The placement search tests complete fills while keeping your words fixed.",14));
        words=edit("Theme answers, one per line",4);body.addView(words);revealer=edit("Revealer (optional)",1);body.addView(revealer);
        body.addView(text("Revealer location",12));position=spinner(new String[]{"Middle","Bottom right","Either location"});body.addView(position);
        body.addView(text("Where to search",12));scope=spinner(new String[]{"Preset layouts · new puzzle","Current grid · keep my entries"});body.addView(scope);size=spinner(new String[]{"15 × 15","21 × 21"});body.addView(size);
        across=new CheckBox(c);across.setText("Place theme answers Across");body.addView(across);symmetric=new CheckBox(c);symmetric.setText("Pair theme entries symmetrically");body.addView(symmetric);
        LinearLayout controls=row();search=button("Find complete fills",()->start());controls.addView(search,new LayoutParams(0,dp(46),1));controls.addView(button("Stop",()->pauseSearch()),new LayoutParams(dp(72),dp(46)));body.addView(controls);
        body.addView(button("AI theme workshop",()->ThemeAssistant.show(getContext(),new ThemeAssistant.Host(){
            public Puzzle getPuzzle(){return host.puzzle();}
            public void onThemeChosen(ThemeAssistant.ThemeIdea idea){invalidateResults();int savedSize=targetSize(),savedScope=scope.getSelectedItemPosition();Puzzle p=host.puzzle();p.themeWords.clear();for(Puzzle.ThemeWord w:idea.words)p.themeWords.add(new Puzzle.ThemeWord(w.answer,w.revealer));p.themeDescription=idea.title+"\n"+idea.mechanism;p.aiAssisted=true;populate();restoreOptions(savedSize,savedScope);host.saved();}
        },scope.getSelectedItemPosition()==1?host.puzzle().size:targetSize())),new LayoutParams(-1,dp(44)));
        progress=text("Only complete, checked plans will appear below. A search limit does not prove that no placement exists.",13);body.addView(progress);results=new LinearLayout(c);results.setOrientation(VERTICAL);body.addView(results);
        populate();TextWatcher save=new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){if(!loading){invalidateResults();persist();}}public void afterTextChanged(Editable e){}};words.addTextChangedListener(save);revealer.addTextChangedListener(save);
        android.widget.AdapterView.OnItemSelectedListener selection=new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int at,long id){if(!loading){invalidateResults();persist();}}};position.setOnItemSelectedListener(selection);scope.setOnItemSelectedListener(selection);size.setOnItemSelectedListener(selection);
        across.setOnCheckedChangeListener((b,v)->{if(!loading){invalidateResults();persist();}});symmetric.setOnCheckedChangeListener((b,v)->{if(!loading){invalidateResults();persist();}});
    }
    private void populate(){loading=true;Puzzle p=host.puzzle();StringBuilder text=new StringBuilder();String reveal="";for(Puzzle.ThemeWord w:p.themeWords){if(w.revealer)reveal=w.answer;else{if(text.length()>0)text.append('\n');text.append(w.answer);}}words.setText(text);revealer.setText(reveal);position.setSelection(p.revealerPosition.equals("center")?0:p.revealerPosition.equals("bottomRight")?1:2);size.setSelection(p.size==21?1:0);across.setChecked(p.themesAcrossOnly);symmetric.setChecked(p.themeSymmetry);loading=false;}
    private void persist(){Puzzle p=host.puzzle();p.themeWords.clear();for(String line:words.getText().toString().split("\\r?\\n"))if(!line.trim().isEmpty())p.themeWords.add(new Puzzle.ThemeWord(line.trim(),false));if(!revealer.getText().toString().trim().isEmpty())p.themeWords.add(new Puzzle.ThemeWord(revealer.getText().toString().trim(),true));p.revealerPosition=new String[]{"center","bottomRight","either"}[position.getSelectedItemPosition()];p.themesAcrossOnly=across.isChecked();p.themeSymmetry=symmetric.isChecked();host.saved();}
    private void start(){
        try{
            persist();Puzzle p=host.puzzle();if(p.themeWords.isEmpty())throw new IllegalArgumentException("Enter at least one answer or revealer.");if(p.themeWords.size()>12)throw new IllegalArgumentException("Use at most 12 required answers per search.");
            Set<String> unique=new HashSet<>();JSONArray themes=new JSONArray();
            for(Puzzle.ThemeWord w:p.themeWords){List<String> tokens=parseTokens(w.answer);StringBuilder answer=new StringBuilder();for(String token:tokens)answer.append(token);if(tokens.size()<3||tokens.size()>21)throw new IllegalArgumentException("Each answer needs 3 to 21 grid squares. Use [STAR] for one rebus square.");if(!unique.add(answer.toString()))throw new IllegalArgumentException("Each required answer must be different, including the revealer.");JSONObject theme=new JSONObject().put("answer",answer.toString()).put("revealer",w.revealer);if(w.answer.indexOf('[')>=0)theme.put("tokens",new JSONArray(tokens));themes.put(theme);}
            JSONArray layouts=new JSONArray();int chosenSize=size.getSelectedItemPosition()==0?15:21;
            if(scope.getSelectedItemPosition()==1){String problem=p.structuralIssue();if(problem!=null)throw new IllegalArgumentException(problem);layouts.put(new JSONObject().put("id","current").put("name",p.title).put("width",p.size).put("height",p.size).put("cells",new JSONArray(p.cells())).put("warmSolution",p.warmSolution==null?JSONObject.NULL:new JSONArray(p.warmSolution)));}
            else for(int i=0;i<catalog.length();i++){JSONObject t=catalog.getJSONObject(i);if(t.optInt("size",t.optInt("width"))!=chosenSize)continue;JSONArray cells=new JSONArray(),rows=t.getJSONArray("rows");for(int y=0;y<rows.length();y++){String row=rows.getString(y);for(int x=0;x<row.length();x++)cells.put(row.charAt(x)=='#'?".":" ");}JSONObject layout=new JSONObject().put("id",t.getString("id")).put("name",t.optString("name")).put("width",chosenSize).put("height",chosenSize).put("cells",cells);JSONArray witness=t.optJSONArray("referenceSolutionRows");if(witness!=null){JSONArray warm=new JSONArray();for(int y=0;y<witness.length();y++)for(char ch:witness.getString(y).toCharArray())warm.put(ch=='#'?".":Character.toString(ch));layout.put("warmSolution",warm);}layouts.put(layout);}
            JSONObject request=new JSONObject().put("themeWords",themes).put("layouts",layouts).put("revealerPosition",p.revealerPosition).put("acrossOnly",p.themesAcrossOnly).put("requireThemeSymmetry",p.themeSymmetry).put("maxResults",3).put("perAttemptMs",5000).put("maxAttempts",120).put("maxTotalMs",90000).put("minScore",p.minScore).put("familiarOnly",p.familiarOnly).put("banned",new JSONArray(p.banned)).put("seed",System.currentTimeMillis()&0x7fffffff);
            searching=true;search.setEnabled(false);rendered="";results.removeAllViews();progress.setText("Testing theme positions and full-grid completions…");host.search(request,(revision,result)->receive(result));
        }catch(Exception error){Toast.makeText(getContext(),error.getMessage(),Toast.LENGTH_LONG).show();}
    }
    private void receive(JSONObject result){
        boolean active=result.optBoolean("searching");JSONArray plans=result.optJSONArray("results");int found=plans==null?0:plans.length();String state=result.optString("state");long now=System.currentTimeMillis();
        if(now-lastRender>250||!active){progress.setText(state.equals("error")?result.optString("error","Theme search failed."):found+" complete plans · "+result.optInt("attempts")+" fills tested · "+(result.optLong("elapsedMs")/1000)+" seconds"+(active?"\nSearching…":"\n"+(found==0?"No checked plan found in this search. Try fewer theme words, a different layout, or looser placement settings.":"Compare the checked options below.")));lastRender=now;}
        String key=plans==null?"":plans.toString();if(!key.equals(rendered)){rendered=key;results.removeAllViews();if(plans!=null)for(int i=0;i<plans.length();i++){JSONObject plan=plans.optJSONObject(i);if(plan!=null)addPlan(plan,i+1);}}
        searching=active;search.setEnabled(!active);
    }
    private void addPlan(JSONObject plan,int ordinal){
        try{
            int width=plan.getInt("width");JSONArray cells=plan.getJSONArray("manualCells"),rows=new JSONArray();for(int y=0;y<width;y++){StringBuilder row=new StringBuilder();for(int x=0;x<width;x++)row.append(cells.optString(y*width+x).equals(".")?'#':'.');rows.put(row.toString());}
            LinearLayout card=row();card.setPadding(0,dp(10),0,dp(10));card.addView(new LayoutPicker.Preview(getContext(),rows),new LayoutParams(dp(95),dp(95)));LinearLayout detail=new LinearLayout(getContext());detail.setOrientation(VERTICAL);detail.setPadding(dp(10),0,0,0);
            detail.addView(text("Option "+ordinal+" · "+plan.optString("name"),16));JSONArray placements=plan.optJSONArray("placements");StringBuilder lines=new StringBuilder();if(placements!=null)for(int i=0;i<placements.length();i++){JSONObject w=placements.getJSONObject(i);lines.append(w.optInt("number")).append(w.optInt("direction")==0?"A ":"D ").append(w.optString("answer")).append(w.optBoolean("revealer")?" · revealer":"").append('\n');}detail.addView(text(lines.toString().trim(),13));detail.addView(button("Use this checked fill",()->{host.cancel();searching=false;host.apply(plan);}),new LayoutParams(-1,dp(44)));card.addView(detail,new LayoutParams(0,-2,1));results.addView(card);
        }catch(Exception ignored){}
    }
    public void pauseSearch(){if(searching){host.cancel();searching=false;search.setEnabled(true);progress.setText("Search stopped. Your theme words and any checked plans remain available.");}}
    public int targetSize(){return size.getSelectedItemPosition()==0?15:21;}
    public int scopeSelection(){return scope.getSelectedItemPosition();}
    public void restoreOptions(int targetSize,int scopeSelection){loading=true;size.setSelection(targetSize==21?1:0);scope.setSelection(scopeSelection==1?1:0);loading=false;}
    private void invalidateResults(){pauseSearch();rendered="";results.removeAllViews();progress.setText("Settings changed. Search again to check complete fills for these answers and positions.");}
    public static List<String> parseTokens(String text){List<String> tokens=new ArrayList<>();String upper=text.toUpperCase(java.util.Locale.ROOT);for(int i=0;i<upper.length();i++){char c=upper.charAt(i);if(c=='['){int end=upper.indexOf(']',i+1);if(end<0)throw new IllegalArgumentException("Close each rebus with ].");String token=upper.substring(i+1,end);if(!token.matches("[A-Z]{2,12}"))throw new IllegalArgumentException("A rebus contains 2 to 12 letters inside brackets.");tokens.add(token);i=end;}else if(c==']')throw new IllegalArgumentException("A rebus needs an opening [.");else if(c>='A'&&c<='Z')tokens.add(Character.toString(c));}return tokens;}
    private EditText edit(String hint,int lines){EditText v=new EditText(getContext());v.setHint(hint);v.setMinLines(lines);v.setMaxLines(lines+2);v.setTextSize(15);if(lines==1)v.setSingleLine(true);return v;}
    private Spinner spinner(String[] choices){Spinner v=new Spinner(getContext());v.setAdapter(new ArrayAdapter<String>(getContext(),android.R.layout.simple_spinner_dropdown_item,choices));return v;}
    private TextView text(String s,int n){TextView v=new TextView(getContext());v.setText(s);v.setTextSize(n);v.setTextColor(0xff132d32);v.setPadding(0,dp(5),0,dp(4));return v;}
    private Button button(String s,Runnable action){Button b=new Button(getContext());b.setText(s);b.setTextSize(13);b.setAllCaps(false);b.setPadding(dp(3),0,dp(3),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setOnClickListener(v->action.run());return b;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
