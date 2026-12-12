package com.jon.crosswordstudio.pdfsmoke;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import com.jon.crosswordstudio.SubmissionData;
import com.jon.crosswordstudio.SubmissionPdf;
import com.jon.crosswordstudio.SubmissionProfiles;
import com.jon.crosswordstudio.PuzFormat;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Uses the exact production exporters. Output is private to this disposable test app. */
public final class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);TextView label=new TextView(this);label.setText("Generating native PDF test fixtures…");setContentView(label);
        new Thread(() -> {
            String result;
            try {
                JSONArray files=new JSONArray();
                for(int size:new int[]{15,21}) {
                    SubmissionData ordinary=fixture(size,false),rebus=fixture(size,true);
                    output(ordinary,SubmissionProfiles.Publisher.GENERAL,SubmissionPdf.Mode.EDITOR,"test-"+size+"-editor.pdf",files);
                    output(rebus,SubmissionProfiles.Publisher.NYT,SubmissionPdf.Mode.EDITOR,"test-"+size+"-nyt-editor.pdf",files);
                    output(rebus,SubmissionProfiles.Publisher.GENERAL,SubmissionPdf.Mode.EDITOR,"test-"+size+"-rebus.pdf",files);
                    output(ordinary,SubmissionProfiles.Publisher.GENERAL,SubmissionPdf.Mode.SOLVER,"test-"+size+"-solver.pdf",files);
                    output(rebus,SubmissionProfiles.Publisher.GENERAL,SubmissionPdf.Mode.SOLUTION,"test-"+size+"-solution.pdf",files);
                    File puz=new File(getFilesDir(),"test-"+size+"-rebus.puz");try(FileOutputStream stream=new FileOutputStream(puz)){stream.write(PuzFormat.encode(rebus));}
                }
                for(int size:new int[]{5,9,11}) {
                    SubmissionData personal=new SubmissionData(size);
                    personal.title="Printer’s proof: "+size+" × "+size+" personal test";
                    personal.author="Example Constructor (test fixture)";
                    for(int i=0;i<personal.cells.length;i++)personal.cells[i]=String.valueOf((char)('A'+i%26));
                    for(SubmissionData.Entry e:personal.entries())personal.clues.put(e.key(),"Small puzzle clue "+e.label());
                    output(personal,SubmissionProfiles.Publisher.GENERAL,SubmissionPdf.Mode.SOLVER,"test-"+size+"-solver.pdf",files);
                    output(personal,SubmissionProfiles.Publisher.GENERAL,SubmissionPdf.Mode.SOLUTION,"test-"+size+"-solution.pdf",files);
                }
                JSONObject manifest=new JSONObject().put("status","PASS").put("runtime","android.graphics.pdf.PdfDocument").put("sdk",android.os.Build.VERSION.SDK_INT).put("files",files);
                result=manifest.toString(2);
            }catch(Throwable error){result="FAIL\n"+Log.getStackTraceString(error);}
            try(FileOutputStream stream=new FileOutputStream(new File(getFilesDir(),"result.json"))){stream.write(result.getBytes(StandardCharsets.UTF_8));}catch(Exception ignored){}
            final String shown=result;Log.i("CrosswordPdfSmoke",shown);runOnUiThread(() -> label.setText(shown));
        },"PDF-export-smoke").start();
    }
    void output(SubmissionData data,SubmissionProfiles.Publisher profile,SubmissionPdf.Mode mode,String name,JSONArray files) throws Exception {
        File target=new File(getFilesDir(),name);int pages;
        try(FileOutputStream stream=new FileOutputStream(target)){pages=SubmissionPdf.write(data,profile,mode,stream);}
        files.put(new JSONObject().put("file",name).put("pages",pages).put("bytes",target.length()));
    }
    SubmissionData fixture(int size,boolean rebus) throws Exception {
        String source=size==15?"daily15-reviewed.json":"sunday21-reviewed.json";ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(InputStream in=getAssets().open(source)){byte[] buffer=new byte[8192];int length;while((length=in.read(buffer))!=-1)bytes.write(buffer,0,length);}
        JSONObject fixture=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));JSONArray solution=fixture.getJSONArray("solution");SubmissionData data=new SubmissionData(size);
        for(int i=0;i<data.cells.length;i++)data.cells[i]=solution.getString(i);
        data.title="Printer’s proof: "+size+" × "+size+(rebus?" rebus":" ordinary")+" test";data.author="Example Constructor (test fixture)";
        data.address="123 Example Street\nApartment 123, Test District\nExample City, MA 00000";data.email="constructor@example.invalid";data.phone="(000) 000-0000";data.copyright="© 2026 Test fixture";
        data.themeDescription="This fixture exercises Unicode punctuation, numbered grids, long clue wrapping, full rebus values, and PDF pagination. It is an engineering fixture, not an editorial submission.";
        data.notes="Final notes marker: NO TEXT MAY BE LOST.\nThese synthetic clues are original labels for export testing. They are not intended to define the answer words.";
        int number=0;for(SubmissionData.Entry entry:data.entries()) {
            number++;data.clues.put(entry.key(),"Test clue "+entry.label()+": constructor’s original label "+number);
            if(number%17==0)data.clues.put(entry.key(),"Long clue "+entry.label()+": a deliberately wordy original test label whose purpose is to confirm that a clue wraps across several lines, leaves the corresponding answer in the right column, and moves cleanly to the next page when there is not enough space.");
            if(number%23==0){data.themeKeys.add(entry.key());data.clueSources.put(entry.key(),"https://example.invalid/research/very/long/reference/path/for/numbered/clue/"+entry.number+"?source=original-test-fixture");}
        }
        // A clue longer than a page verifies explicit continuation instead of clipping.
        if(size==21){StringBuilder longClue=new StringBuilder("Pagination stress marker START. ");for(int i=0;i<45;i++)longClue.append("A long test clue must continue without losing a word or covering its answer. ");longClue.append("Pagination stress marker END.");data.clues.put(data.entries().get(0).key(),longClue.toString());}
        if(rebus) { int count=0;for(int i=0;i<data.cells.length;i++)if(!data.block(i)){if(count==0)data.cells[i]="HEART";if(count==6)data.cells[i]="STAR";if(count==15)data.cells[i]="ABCDEFGHIJKL";if(count==20)data.cells[i]="SUN";if(count==0||count==6||count==20)data.circles[i]=true;count++;} }
        data.revealerKey=data.entries().get(data.entries().size()-1).key();data.themeKeys.add(data.revealerKey);
        return data;
    }
}
