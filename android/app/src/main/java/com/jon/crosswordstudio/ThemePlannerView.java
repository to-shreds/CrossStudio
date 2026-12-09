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
    public interface Host { Puzzle puzzle(); void saved(); void back(); void search(JSONObject request, EngineController.ThemeListener listener); void cancel(); void apply(JSONObject plan);
        /** Opens a new puzzle with a generated layout and the theme answers typed in place, without a fill. */
        default void openLayout(int size, boolean[] blocks, String[] tokens) {} }
    /** Scope choices; the third builds new symmetric layouts around the theme (1.0). */
    public static final int PRESETS = 0, CURRENT = 1, GENERATE = 2;
    private static final long[] BUDGETS = {60000L, 180000L, 300000L};
    private final Host host; private final JSONArray catalog;
    private final EditText words, revealer; private final Spinner position, scope, size, budget;
    private final CheckBox across, symmetric; private final TextView progress;
    private final LinearLayout results; private final Button search;
    private boolean loading, searching; private String rendered = "", renderedLayouts = ""; private long lastRender; private JSONArray lastThemes = new JSONArray();
    private final LinearLayout layoutsBox;
    public ThemePlannerView(Context c,JSONArray catalog,Host host){
        super(c);this.host=host;this.catalog=catalog;setOrientation(VERTICAL);setBackgroundColor(0xfff4f5f1);setFitsSystemWindows(true);
        LinearLayout header=row();header.addView(button("‹ Grid",()->host.back()),new LayoutParams(dp(72),dp(44)));TextView title=text("Themes and placement",19);header.addView(title,new LayoutParams(0,-2,1));addView(header);
        ScrollView scroll=new ScrollView(c);LinearLayout body=new LinearLayout(c);body.setOrientation(VERTICAL);body.setPadding(dp(12),dp(4),dp(12),dp(10));scroll.addView(body);addView(scroll,new LayoutParams(-1,0,1));
        body.addView(text("Enter your theme answers. The placement search tests complete fills while keeping your words fixed.",14));
        words=edit("Theme answers, one per line",4);body.addView(words);revealer=edit("Revealer (optional)",1);body.addView(revealer);
        body.addView(text("Revealer location",12));position=spinner(new String[]{"Middle","Bottom right","Either location"});body.addView(position);
        body.addView(text("Where to search",12));scope=spinner(new String[]{"Preset layouts · new puzzle","Current grid · keep my entries","New layouts built around my theme · new puzzle"});body.addView(scope);size=spinner(new String[]{"15 × 15","21 × 21"});body.addView(size);
        body.addView(text("Search time",12));budget=spinner(new String[]{"About 1 minute","About 3 minutes","About 5 minutes"});budget.setSelection(1);body.addView(budget);
        across=new CheckBox(c);across.setText("Place theme answers Across");body.addView(across);symmetric=new CheckBox(c);symmetric.setText("Pair theme entries symmetrically");body.addView(symmetric);
        LinearLayout controls=row();search=button("Find complete fills",()->start());controls.addView(search,new LayoutParams(0,dp(46),1));controls.addView(button("Stop",()->pauseSearch()),new LayoutParams(dp(72),dp(46)));body.addView(controls);
        body.addView(button("AI theme workshop",()->ThemeAssistant.show(getContext(),new ThemeAssistant.Host(){
            public Puzzle getPuzzle(){return host.puzzle();}
            public void onThemeChosen(ThemeAssistant.ThemeIdea idea){invalidateResults();int savedSize=targetSize(),savedScope=scope.getSelectedItemPosition();Puzzle p=host.puzzle();p.themeWords.clear();for(Puzzle.ThemeWord w:idea.words)p.themeWords.add(new Puzzle.ThemeWord(w.answer,w.revealer));p.themeDescription=idea.title+"\n"+idea.mechanism;p.aiAssisted=true;populate();restoreOptions(savedSize,savedScope);host.saved();}
        },scope.getSelectedItemPosition()==1?host.puzzle().size:targetSize())),new LayoutParams(-1,dp(44)));
        progress=text("Only complete, checked plans will appear below. A search limit does not prove that no placement exists.",13);body.addView(progress);results=new LinearLayout(c);results.setOrientation(VERTICAL);body.addView(results);
        layoutsBox=new LinearLayout(c);layoutsBox.setOrientation(VERTICAL);body.addView(layoutsBox);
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
            int mode=scope.getSelectedItemPosition();
            if(mode==GENERATE){
                // Rebus answers occupy one square per bracketed token; the generator lays out the physical length.
                if(themes.length()>(chosenSize==15?7:9))throw new IllegalArgumentException("Use at most "+(chosenSize==15?7:9)+" answers when building new "+chosenSize+" × "+chosenSize+" layouts.");
            }
            else if(mode==CURRENT){String problem=p.structuralIssue();if(problem!=null)throw new IllegalArgumentException(problem);layouts.put(new JSONObject().put("id","current").put("name",p.title).put("width",p.size).put("height",p.size).put("cells",new JSONArray(p.cells())).put("warmSolution",p.warmSolution==null?JSONObject.NULL:new JSONArray(p.warmSolution)));}
            else for(int i=0;i<catalog.length();i++){JSONObject t=catalog.getJSONObject(i);if(t.optInt("size",t.optInt("width"))!=chosenSize)continue;JSONArray cells=new JSONArray(),rows=t.getJSONArray("rows");for(int y=0;y<rows.length();y++){String row=rows.getString(y);for(int x=0;x<row.length();x++)cells.put(row.charAt(x)=='#'?".":" ");}JSONObject layout=new JSONObject().put("id",t.getString("id")).put("name",t.optString("name")).put("width",chosenSize).put("height",chosenSize).put("cells",cells);JSONArray witness=t.optJSONArray("referenceSolutionRows");if(witness!=null){JSONArray warm=new JSONArray();for(int y=0;y<witness.length();y++)for(char ch:witness.getString(y).toCharArray())warm.put(ch=='#'?".":Character.toString(ch));layout.put("warmSolution",warm);}layouts.put(layout);}
            long total=BUDGETS[Math.max(0,Math.min(2,budget.getSelectedItemPosition()))];
            JSONObject request=new JSONObject().put("themeWords",themes).put("revealerPosition",p.revealerPosition).put("acrossOnly",p.themesAcrossOnly).put("requireThemeSymmetry",p.themeSymmetry).put("maxResults",3).put("perAttemptMs",5000).put("maxAttempts",120).put("maxTotalMs",total).put("minScore",p.minScore).put("familiarOnly",p.familiarOnly).put("seed",System.currentTimeMillis()&0x7fffffff);
            if(mode==GENERATE){
                int[] range=wordRange(SubmissionProfiles.Publisher.from(p.publicationProfile),chosenSize);
                request.put("generate",true).put("width",chosenSize).put("wordRange",new JSONArray().put(range[0]).put(range[1])).put("generateDirection",p.themesAcrossOnly?"across":"either")
                    .put("generateLayouts",6).put("generateTries",chosenSize==15?160:120).put("perAttemptMs",chosenSize==15?15000:30000).put("maxAttempts",24)
                    .put("knownLayouts",knownLayouts(catalog,chosenSize));
            }else{request.put("layouts",layouts);if(mode==PRESETS)request.put("variations",true);}
            lastThemes=themes;searching=true;search.setEnabled(false);rendered="";renderedLayouts="";results.removeAllViews();layoutsBox.removeAllViews();
            progress.setText(mode==GENERATE?"Building new layouts around your theme and testing complete fills…":"Testing theme positions and full-grid completions…");host.search(request,(revision,result)->receive(result));
        }catch(Exception error){Toast.makeText(getContext(),error.getMessage(),Toast.LENGTH_LONG).show();}
    }
    private void receive(JSONObject result){
        boolean active=result.optBoolean("searching");JSONArray plans=result.optJSONArray("results");int found=plans==null?0:plans.length();String state=result.optString("state");long now=System.currentTimeMillis();
        if(now-lastRender>250||!active){progress.setText(state.equals("error")?result.optString("error","Theme search failed."):found+" complete plans · "+result.optInt("attempts")+" fills tested · "+(result.optLong("elapsedMs")/1000)+" seconds"+(active?"\nSearching…":"\n"+(found==0?"No checked plan found in this search. Try fewer theme words, a different layout, or looser placement settings."+(host.puzzle().familiarOnly?" Fills around theme letters are much harder with the Familiar wordlist; Settings > Wordlist for this puzzle offers the Clean list.":""):"Compare the checked options below.")));lastRender=now;}
        String key=plans==null?"":plans.toString();if(!key.equals(rendered)){rendered=key;results.removeAllViews();if(plans!=null)for(int i=0;i<plans.length();i++){JSONObject plan=plans.optJSONObject(i);if(plan!=null)addPlan(plan,i+1);}}
        JSONArray made=result.optJSONArray("generatedLayouts");String madeKey=made==null?"":made.toString();
        if(made!=null&&(!madeKey.equals(renderedLayouts)||!active)){renderedLayouts=madeKey;showGenerated(made,result.optJSONObject("generation"),active);}
        searching=active;search.setEnabled(!active);
    }
    private void addPlan(JSONObject plan,int ordinal){
        try{
            int width=plan.getInt("width");JSONArray cells=plan.getJSONArray("manualCells"),rows=new JSONArray();for(int y=0;y<width;y++){StringBuilder row=new StringBuilder();for(int x=0;x<width;x++)row.append(cells.optString(y*width+x).equals(".")?'#':'.');rows.put(row.toString());}
            LinearLayout card=row();card.setPadding(0,dp(10),0,dp(10));card.addView(new LayoutPicker.Preview(getContext(),rows),new LayoutParams(dp(95),dp(95)));LinearLayout detail=new LinearLayout(getContext());detail.setOrientation(VERTICAL);detail.setPadding(dp(10),0,0,0);
            detail.addView(text("Option "+ordinal+" · "+plan.optString("name"),16));JSONArray placements=plan.optJSONArray("placements");StringBuilder lines=new StringBuilder();if(placements!=null)for(int i=0;i<placements.length();i++){JSONObject w=placements.getJSONObject(i);lines.append(w.optInt("number")).append(w.optInt("direction")==0?"A ":"D ").append(w.optString("answer")).append(w.optBoolean("revealer")?" · revealer":"").append('\n');}detail.addView(text(lines.toString().trim(),13));
            if(plan.optBoolean("generated"))detail.addView(text("New layout built for this theme",12));
            String status=requirementStatus(plan.optJSONObject("policy"));if(status!=null)detail.addView(text(status,12));
            detail.addView(button(plan.optBoolean("generated")?"Use this checked fill · new puzzle":"Use this checked fill",()->{host.cancel();searching=false;host.apply(plan);}),new LayoutParams(-1,dp(44)));card.addView(detail,new LayoutParams(0,-2,1));results.addView(card);
        }catch(Exception ignored){}
    }
    public void pauseSearch(){if(searching){host.cancel();searching=false;search.setEnabled(true);progress.setText("Search stopped. Your theme words and any checked plans remain available.");}}
    public int targetSize(){return size.getSelectedItemPosition()==0?15:21;}
    public int scopeSelection(){return scope.getSelectedItemPosition();}
    public void restoreOptions(int targetSize,int scopeSelection){loading=true;size.setSelection(targetSize==21?1:0);scope.setSelection(Math.max(0,Math.min(2,scopeSelection)));loading=false;}
    private void invalidateResults(){pauseSearch();rendered="";renderedLayouts="";results.removeAllViews();layoutsBox.removeAllViews();progress.setText("Settings changed. Search again to check complete fills for these answers and positions.");}
    public static List<String> parseTokens(String text){List<String> tokens=new ArrayList<>();String upper=text.toUpperCase(java.util.Locale.ROOT);for(int i=0;i<upper.length();i++){char c=upper.charAt(i);if(c=='['){int end=upper.indexOf(']',i+1);if(end<0)throw new IllegalArgumentException("Close each rebus with ].");String token=upper.substring(i+1,end);if(!token.matches("[A-Z]{2,12}"))throw new IllegalArgumentException("A rebus contains 2 to 12 letters inside brackets.");tokens.add(token);i=end;}else if(c==']')throw new IllegalArgumentException("A rebus needs an opening [.");else if(c>='A'&&c<='Z')tokens.add(Character.toString(c));}return tokens;}
    private EditText edit(String hint,int lines){EditText v=new EditText(getContext());v.setHint(hint);v.setMinLines(lines);v.setMaxLines(lines+2);v.setTextSize(15);if(lines==1)v.setSingleLine(true);return v;}
    private Spinner spinner(String[] choices){Spinner v=new Spinner(getContext());v.setAdapter(new ArrayAdapter<String>(getContext(),android.R.layout.simple_spinner_dropdown_item,choices));return v;}
    private TextView text(String s,int n){TextView v=new TextView(getContext());v.setText(s);v.setTextSize(n);v.setTextColor(0xff132d32);v.setPadding(0,dp(5),0,dp(4));return v;}
    private Button button(String s,Runnable action){Button b=new Button(getContext());b.setText(s);b.setTextSize(13);b.setAllCaps(false);b.setPadding(dp(3),0,dp(3),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setOnClickListener(v->action.run());return b;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    /** Catalog layouts of one size; a generated layout that matches one of them is not offered as new. */
    public static JSONArray knownLayouts(JSONArray catalog,int size){
        JSONArray out=new JSONArray();
        for(int i=0;i<catalog.length();i++){
            JSONObject t=catalog.optJSONObject(i);if(t==null||t.optInt("size",t.optInt("width"))!=size)continue;
            try{out.put(new JSONObject().put("id",t.optString("id")).put("rows",t.getJSONArray("rows")));}catch(Exception ignored){}
        }
        return out;
    }
    /** Word-count range for generated layouts: up to the selected publisher's usual limit, ten below it. */
    public static int[] wordRange(SubmissionProfiles.Publisher publisher,int size){
        PublisherRules.Limit limit=PublisherRules.words(publisher,size,false);
        int high=limit.known&&limit.usual>0?limit.usual:(size==15?78:140);
        return new int[]{high-10,high};
    }
    /** Plain-language requirement status for a checked plan, or null when no requirements were applied. */
    public static String requirementStatus(JSONObject policy){
        if(policy==null)return null;
        if(policy.optBoolean("qualifies"))return "Meets your fill requirements";
        StringBuilder why=new StringBuilder("Provisional: does not yet meet your fill requirements");
        JSONObject pangram=policy.optJSONObject("pangram");JSONArray missing=pangram==null?null:pangram.optJSONArray("missing");
        if(missing!=null&&missing.length()>0){why.append("\nMissing letters: ");for(int i=0;i<missing.length();i++)why.append(missing.optString(i));}
        PolicyReport.Repeats repeats=PolicyReport.of(policy).repeats;int strict=repeats==null?0:repeats.strict.size(); // repeated words (families), read through the one report reader
        if(strict>0)why.append("\nClear repeated words: ").append(strict);
        return why.toString();
    }
    private void showGenerated(JSONArray made,JSONObject generation,boolean active){
        layoutsBox.removeAllViews();
        StringBuilder head=new StringBuilder("New layouts built: ").append(made.length());
        if(generation!=null){
            head.append(" from ").append(generation.optInt("tries")).append(" tries");
            JSONObject rejected=generation.optJSONObject("rejected");
            if(rejected!=null&&rejected.length()>0){head.append("\nSet aside while building:");java.util.Iterator<String> it=rejected.keys();while(it.hasNext()){String reason=it.next();head.append("\n· ").append(reason).append(" (").append(rejected.optInt(reason)).append(')');}}
        }
        layoutsBox.addView(text(head.toString(),12));
        for(int i=0;i<made.length();i++){
            JSONObject layout=made.optJSONObject(i);if(layout==null)continue;
            try{
                JSONArray rows=layout.getJSONArray("rows");int n=layout.optInt("width",rows.length());
                LinearLayout card=row();card.setPadding(0,dp(8),0,dp(8));card.addView(new LayoutPicker.Preview(getContext(),rows),new LayoutParams(dp(84),dp(84)));
                LinearLayout detail=new LinearLayout(getContext());detail.setOrientation(VERTICAL);detail.setPadding(dp(10),0,0,0);
                JSONObject metrics=layout.optJSONObject("metrics");
                detail.addView(text(layout.optString("name")+(metrics==null?"":" · "+metrics.optInt("wordCount")+" words · "+metrics.optInt("blocks")+" blocks"),14));
                detail.addView(text(outcomeText(layout.optString("outcome")),12));
                final JSONArray plan=layout.optJSONArray("plan");
                detail.addView(button("Start from this layout without a fill",()->openLayout(n,rows,plan)),new LayoutParams(-1,dp(42)));
                card.addView(detail,new LayoutParams(0,-2,1));layoutsBox.addView(card);
            }catch(Exception ignored){}
        }
        if(!active&&made.length()==0)layoutsBox.addView(text("No new layout passed the structure checks in this search. Try fewer or shorter answers, a different revealer location, or a longer search.",12));
    }
    public static String outcomeText(String outcome){
        if(outcome==null||outcome.isEmpty()||outcome.equals("searching"))return "Waiting for a fill test";
        if(outcome.equals("verified fill"))return "Checked complete fill found (see the options above)";
        return "No checked fill: "+outcome;
    }
    private void openLayout(int n,JSONArray rows,JSONArray plan){
        try{
            boolean[] blocks=new boolean[n*n];String[] tokens=new String[n*n];
            for(int y=0;y<n;y++){String row=rows.getString(y);for(int x=0;x<n;x++)blocks[y*n+x]=row.charAt(x)=='#';}
            if(plan!=null)for(int k=0;k<plan.length();k++){
                JSONObject item=plan.getJSONObject(k);JSONObject theme=lastThemes.optJSONObject(item.getInt("index"));if(theme==null)continue;
                JSONArray cells=item.getJSONArray("cells");JSONArray rebus=theme.optJSONArray("tokens");String answer=theme.getString("answer");
                for(int j=0;j<cells.length();j++)tokens[cells.getInt(j)]=rebus!=null?rebus.getString(j):Character.toString(answer.charAt(j));
            }
            host.cancel();searching=false;search.setEnabled(true);host.openLayout(n,blocks,tokens);
        }catch(Exception error){Toast.makeText(getContext(),"This layout could not be opened. "+error.getMessage(),Toast.LENGTH_LONG).show();}
    }
}
