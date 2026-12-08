package com.jon.crosswordstudio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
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
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Publisher-aware preparation, local document generation, and explicit draft status. */
public final class SubmissionScreen extends LinearLayout {
    public interface Host { Puzzle puzzle(); void saved(); void back(); void clues(); void export(String name,String mime,byte[] bytes); }
    private interface Setter { void set(String value); }
    private interface ExportJob { byte[] make() throws Exception; }
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Spinner publisher;
    private final TextView report, guidance, exportStatus;
    private boolean busy;
    private final LinearLayout nytOptions;
    private final Button editorPdf;
    private final java.util.Map<String,String> editorialFlags=new java.util.HashMap<>();

    public SubmissionScreen(Context context, Host host) {
        super(context); this.host=host;setOrientation(VERTICAL);setBackgroundColor(0xfff4f5f1);setFitsSystemWindows(true);
        LinearLayout header=row();header.addView(button("‹ Grid",()->host.back()),new LayoutParams(dp(72),dp(46)));header.addView(text("Submission desk",20),new LayoutParams(0,-2,1));header.addView(button("Clues",()->host.clues()),new LayoutParams(dp(74),dp(46)));addView(header);
        ScrollView scroll=new ScrollView(context);LinearLayout body=new LinearLayout(context);body.setOrientation(VERTICAL);body.setPadding(dp(14),dp(2),dp(14),dp(16));scroll.addView(body);addView(scroll,new LayoutParams(-1,0,1));
        body.addView(text("Prepare a puzzle, check the selected publication’s requirements, and save files to send yourself.",14));
        publisher=new Spinner(context);String[] names=new String[SubmissionProfiles.Publisher.values().length];for(int i=0;i<names.length;i++)names[i]=SubmissionProfiles.Publisher.values()[i].label;
        publisher.setAdapter(new ArrayAdapter<String>(context,android.R.layout.simple_spinner_dropdown_item,names));publisher.setSelection(SubmissionProfiles.Publisher.from(host.puzzle().publicationProfile).ordinal());body.addView(publisher);
        guidance=text("",13);body.addView(guidance);body.addView(button("Open official submission instructions",()->openInstructions()),new LayoutParams(-1,dp(44)));
        Puzzle p=host.puzzle();
        try (java.io.InputStream input=context.getAssets().open("default-exclusions.json")) {
            org.json.JSONArray entries=new org.json.JSONObject(ProjectStore.read(input,100000)).getJSONArray("entries");
            for(int i=0;i<entries.length();i++) {
                org.json.JSONObject entry=entries.getJSONObject(i);
                editorialFlags.put(entry.getString("word"),entry.getString("reason"));
            }
        } catch(Exception unavailable) { android.util.Log.w("CrosswordStudio","Local editorial notes unavailable",unavailable); }
        nytOptions=new LinearLayout(context); nytOptions.setOrientation(VERTICAL); body.addView(nytOptions);
        choice(nytOptions,"Target day",NytSubmission.DAYS,p.targetDay,v->p.targetDay=v);
        choice(nytOptions,"Target difficulty",NytSubmission.DIFFICULTIES,p.difficulty,v->p.difficulty=v);
        field(nytOptions,"PDF surname (optional for a compound name or byline)",p.fileSurname,false,v->p.fileSurname=v);
        field(body,"Title",p.title,false,v->host.puzzle().title=v);
        field(body,"Constructor name",p.author,false,v->host.puzzle().author=v);
        field(body,"Contact email",p.email,false,v->host.puzzle().email=v);
        field(body,"Telephone",p.phone,false,v->host.puzzle().phone=v);
        field(body,"Mailing address",p.address,true,v->host.puzzle().address=v);
        field(body,"Copyright line",p.copyright,false,v->host.puzzle().copyright=v);
        CheckBox themeless=new CheckBox(context);themeless.setText("Themeless puzzle");themeless.setChecked(p.themeless);body.addView(themeless);themeless.setOnCheckedChangeListener((b,v)->{host.puzzle().themeless=v;changed();});
        field(body,"Theme explanation",p.themeDescription,true,v->host.puzzle().themeDescription=v);
        field(body,"Constructor notes",p.notes,true,v->host.puzzle().notes=v);
        body.addView(button("Mark theme answers / revealer",()->markThemes()),new LayoutParams(-1,dp(46)));
        report=text("",14);body.addView(report);body.addView(button("Refresh submission check",()->refresh()),new LayoutParams(-1,dp(42)));
        exportStatus=text("Exports use a snapshot of the displayed answer grid. Your project and clues remain editable.",12);body.addView(exportStatus);
        body.addView(button("Export PUZ · Unicode",()->exportPuz(false)),new LayoutParams(-1,dp(46)));
        body.addView(button("Export PUZ · legacy compatibility",()->new AlertDialog.Builder(getContext()).setTitle("Legacy PUZ 1.3").setMessage(PuzFormat.LEGACY_NOTE).setNegativeButton("Cancel",null).setPositiveButton("Prepare legacy file",(d,w)->exportPuz(true)).show()),new LayoutParams(-1,dp(46)));
        editorPdf=button("PDF · editor review packet",()->exportPdf(SubmissionPdf.Mode.EDITOR));body.addView(editorPdf,new LayoutParams(-1,dp(46)));
        body.addView(button("PDF · solving copy",()->exportPdf(SubmissionPdf.Mode.SOLVER)),new LayoutParams(-1,dp(46)));
        body.addView(button("PDF · solution",()->exportPdf(SubmissionPdf.Mode.SOLUTION)),new LayoutParams(-1,dp(46)));
        body.addView(button("WSJ tab-delimited submission text",()->exportText()),new LayoutParams(-1,dp(46)));
        body.addView(button("Cover message draft",()->exportCover()),new LayoutParams(-1,dp(46)));
        body.addView(button("Prepare complete submission ZIP",()->exportPackage()),new LayoutParams(-1,dp(48)));
        body.addView(text("The ZIP contains the crossword file, editor review PDF, cover-message draft, and a checklist. Nothing is sent to a publisher. WSJ and LAT submission formats differ from printable PDF output. The NYT profile uses the supplied November 25, 2026 instructions.",12));
        publisher.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> v){}public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int at,long id){host.puzzle().publicationProfile=profile().name().toLowerCase(java.util.Locale.ROOT);host.saved();refresh();}});
        refresh();
    }

    private SubmissionProfiles.Publisher profile(){return SubmissionProfiles.Publisher.values()[publisher.getSelectedItemPosition()];}
    private void choice(LinearLayout body,String label,String[] choices,String value,Setter setter) {
        body.addView(text(label,12));Spinner input=new Spinner(getContext());
        input.setAdapter(new ArrayAdapter<>(getContext(),android.R.layout.simple_spinner_dropdown_item,choices));
        input.setSelection(Math.max(0,java.util.Arrays.asList(choices).indexOf(value)));body.addView(input);
        input.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> v){}
            public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View v,int at,long id){setter.set(choices[at]);changed();}
        });
    }
    private SubmissionData snapshot(Puzzle puzzle) {
        SubmissionData d=SubmissionBridge.fromPuzzle(puzzle); d.editorialFlags.putAll(editorialFlags); return d;
    }
    private void changed(){host.saved();refresh();}
    private void refresh(){if(report==null)return;SubmissionData data=snapshot(host.puzzle());SubmissionProfiles.Publisher p=profile();boolean nyt=p==SubmissionProfiles.Publisher.NYT;nytOptions.setVisibility(nyt?VISIBLE:GONE);
        editorPdf.setText(nyt?"NYT submission PDF / draft":"PDF · editor review packet");guidance.setText(p.guidance);SubmissionProfiles.Report checked=SubmissionProfiles.preflight(data,p);report.setText((checked.ready()?"Technical checks passed. Review the publisher notes before sending.":checked.errors.isEmpty()?"This grid needs an editorial exception.":"Preparation checklist")+"\n\n"+checked.summary());}
    private void field(LinearLayout body,String title,String value,boolean multiline,Setter setter){
        body.addView(text(title,12));EditText input=new EditText(getContext());input.setTextSize(16);input.setTextColor(0xff132d32);input.setText(value);input.setSingleLine(!multiline);if(multiline){input.setMinLines(2);input.setMaxLines(5);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);}input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(multiline?8000:500)});body.addView(input,new LayoutParams(-1,-2));
        input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){setter.set(s.toString());changed();}public void afterTextChanged(Editable e){}});
    }
    private void openInstructions(){String url=profile().sourceUrl;if(url.isEmpty()){message("General exports","Choose a publication to open its official instructions.");return;}try{getContext().startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){message("Official instructions",url);}}
    private void markThemes(){
        Puzzle puzzle=host.puzzle();List<Puzzle.Entry> entries=puzzle.entries();List<Puzzle.Entry> finished=new ArrayList<>();List<String> names=new ArrayList<>();List<Boolean> marks=new ArrayList<>();
        for(Puzzle.Entry e:entries){String answer=puzzle.displayedWord(e);if(answer.contains(" "))continue;finished.add(e);names.add(e.label()+" · "+answer);boolean marked=false;for(Puzzle.ThemeWord theme:puzzle.themeWords)if(Puzzle.normalizeWord(theme.answer).equals(answer))marked=true;marks.add(marked);}
        if(finished.isEmpty()){message("Theme entries","Complete an answer first, or enter planned answers in the theme workshop.");return;}boolean[] selected=new boolean[marks.size()];for(int i=0;i<selected.length;i++)selected[i]=marks.get(i);
        new AlertDialog.Builder(getContext()).setTitle("Mark answers in this grid").setMultiChoiceItems(names.toArray(new String[0]),selected,(d,w,on)->selected[w]=on).setNegativeButton("Cancel",null).setPositiveButton("Choose revealer",(d,w)->{
            List<String> revealNames=new ArrayList<>();List<Puzzle.ThemeWord> chosen=new ArrayList<>();revealNames.add("No revealer");for(int i=0;i<selected.length;i++)if(selected[i]){Puzzle.Entry entry=finished.get(i);StringBuilder notation=new StringBuilder();for(int cell:entry.cells){String token=puzzle.displayedToken(cell);notation.append(token.length()>1?"["+token+"]":token);}chosen.add(new Puzzle.ThemeWord(notation.toString(),false));revealNames.add(names.get(i));}
            new AlertDialog.Builder(getContext()).setTitle("Revealer").setItems(revealNames.toArray(new String[0]),(dialog,index)->{if(index>0)chosen.get(index-1).revealer=true;puzzle.themeWords.clear();puzzle.themeWords.addAll(chosen);changed();}).setNegativeButton("Cancel",null).show();
        }).show();
    }
    private boolean cluesReviewed(SubmissionData data){if(data.reviewClues.isEmpty())return true;message("Review changed answers","Some clues belong to earlier answers. Open Clues and review them before exporting an answer-and-clue file. The editor PDF can still be saved as a marked draft.");return false;}
    private String stem(SubmissionData data){String s=data.title.trim().replaceAll("[^A-Za-z0-9_-]+","-");return s.isEmpty()?"crossword":s;}
    private void exportPuz(boolean legacy){SubmissionData data=snapshot(host.puzzle());if(!cluesReviewed(data))return;run(stem(data)+(legacy?"-legacy":"")+".puz","application/x-crossword",()->legacy?PuzFormat.encodeLegacy(data):PuzFormat.encode(data));}
    private void exportPdf(SubmissionPdf.Mode mode){SubmissionData data=snapshot(host.puzzle());SubmissionProfiles.Publisher p=profile();if(mode!=SubmissionPdf.Mode.EDITOR&&!cluesReviewed(data))return;String suffix=mode==SubmissionPdf.Mode.EDITOR?"-editor-review":mode==SubmissionPdf.Mode.SOLVER?"-puzzle":"-solution";String file=mode==SubmissionPdf.Mode.EDITOR && p==SubmissionProfiles.Publisher.NYT?NytSubmission.fileName(data,!SubmissionProfiles.preflight(data,p).ready()):stem(data)+suffix+".pdf";run(file,"application/pdf",()->{ByteArrayOutputStream bytes=new ByteArrayOutputStream();SubmissionPdf.write(data,p,mode,bytes);return bytes.toByteArray();});}
    private void exportText(){SubmissionData data=snapshot(host.puzzle());if(!cluesReviewed(data))return;run(stem(data)+"-wsj.txt","text/plain",()->SubmissionProfiles.submissionText(data,SubmissionProfiles.Publisher.WSJ).getBytes(StandardCharsets.UTF_8));}
    private void exportCover(){SubmissionData data=snapshot(host.puzzle());SubmissionProfiles.Publisher p=profile();run(stem(data)+"-cover-draft.txt","text/plain",()->SubmissionProfiles.coverText(data,p).getBytes(StandardCharsets.UTF_8));}
    private void exportPackage(){
        Puzzle snapshot=host.puzzle().copy();SubmissionData data=snapshot(snapshot);SubmissionProfiles.Publisher p=profile();SubmissionProfiles.Report check=SubmissionProfiles.preflight(data,p);
        if(!check.errors.isEmpty()){message("Finish the preparation checklist",check.summary());return;}
        String name=stem(data);run(name+"-"+p.name().toLowerCase(java.util.Locale.ROOT)+(check.requiresPublisherReview?"-draft":"-submission")+".zip","application/zip",()->{
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(ZipOutputStream zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
                put(zip,name+".puz",PuzFormat.encode(data));
                try{put(zip,name+"-legacy.puz",PuzFormat.encodeLegacy(data));}catch(IllegalArgumentException incompatible){put(zip,"legacy-compatibility.txt",(PuzFormat.LEGACY_NOTE+"\n\n"+incompatible.getMessage()).getBytes(StandardCharsets.UTF_8));}
                ByteArrayOutputStream pdf=new ByteArrayOutputStream();SubmissionPdf.write(data,p,SubmissionPdf.Mode.EDITOR,pdf);put(zip,p==SubmissionProfiles.Publisher.NYT?NytSubmission.fileName(data,!check.ready()):name+"-editor-review.pdf",pdf.toByteArray());
                put(zip,"cover-message-draft.txt",SubmissionProfiles.coverText(data,p).getBytes(StandardCharsets.UTF_8));
                String notes=p.label+"\n\n"+p.guidance+"\n\n"+check.summary()+"\n\nOfficial instructions: "+p.sourceUrl+"\n\n"+PuzFormat.LEGACY_NOTE+"\n\nReview these files and the current publisher instructions before sending. No files have been submitted.\n";
                put(zip,"preparation-checklist.txt",notes.getBytes(StandardCharsets.UTF_8));
                put(zip,name+".crossword.json",ProjectStore.encode(snapshot).toString(2).getBytes(StandardCharsets.UTF_8));
                put(zip,name+".ipuz",ProjectStore.ipuz(snapshot).toString(2).getBytes(StandardCharsets.UTF_8));
                if(p==SubmissionProfiles.Publisher.WSJ&&data.rebuses()==0)put(zip,name+"-wsj.txt",SubmissionProfiles.submissionText(data,p).getBytes(StandardCharsets.UTF_8));
            }return bytes.toByteArray();
        });
    }
    private static void put(ZipOutputStream zip,String name,byte[] bytes)throws Exception{zip.putNextEntry(new ZipEntry(name));zip.write(bytes);zip.closeEntry();}
    private void run(String name,String mime,ExportJob job){
        if(busy){message("Preparing export","Wait for the current document to finish.");return;}busy=true;exportStatus.setText("Preparing "+name+"…");
        new Thread(()->{try{byte[] bytes=job.make();main.post(()->{busy=false;if(!active())return;exportStatus.setText("Prepared "+name+". Choose where to save it.");host.export(name,mime,bytes);});}catch(Exception error){main.post(()->{busy=false;if(!active())return;exportStatus.setText("The export needs attention.");message("Export",error.getMessage()==null?"The file could not be prepared.":error.getMessage());});}},"Crossword export").start();
    }
    private boolean active(){if(!isAttachedToWindow())return false;if(getContext() instanceof android.app.Activity){android.app.Activity a=(android.app.Activity)getContext();return !a.isFinishing()&&!a.isDestroyed();}return true;}
    private void message(String title,String message){new AlertDialog.Builder(getContext()).setTitle(title).setMessage(message).setPositiveButton("OK",null).show();}
    private TextView text(String s,int size){TextView v=new TextView(getContext());v.setText(s);v.setTextSize(size);v.setTextColor(0xff132d32);v.setPadding(0,dp(5),0,dp(4));return v;}
    private Button button(String s,Runnable action){Button b=new Button(getContext());b.setText(s);b.setAllCaps(false);b.setTextSize(13);b.setPadding(dp(3),0,dp(3),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setOnClickListener(v->action.run());return b;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
