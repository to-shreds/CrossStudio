package com.jon.crosswordstudio;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Native Android, searchable US Letter PDF with measured wrapping and paginated clues. */
public final class SubmissionPdf {
    public enum Mode { EDITOR, SOLVER, SOLUTION }
    private SubmissionPdf() {}

    /** Writes but does not close the caller’s stream. Returns the number of pages. */
    public static int write(SubmissionData data,SubmissionProfiles.Publisher publisher,Mode mode,OutputStream output) throws IOException {
        if(data==null||publisher==null||mode==null||output==null)throw new IllegalArgumentException("PDF export needs a puzzle, profile, mode, and output stream.");
        try(Writer w=new Writer(data,publisher,mode)) {
            w.cover();
            if(mode!=Mode.SOLUTION)w.clues();
            if(mode==Mode.EDITOR && publisher!=SubmissionProfiles.Publisher.NYT)w.editorNotes();
            w.finishPage();w.document.writeTo(output);return w.pageCount;
        }
    }

    private static final class Writer implements AutoCloseable {
        static final int WIDTH=612,HEIGHT=792;
        static final float LEFT=54,RIGHT=558,BOTTOM=738,SPAN=RIGHT-LEFT;
        final SubmissionData data;final SubmissionProfiles.Publisher publisher;final Mode mode;
        final PdfDocument document=new PdfDocument();final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Map<String,String> rebusLabels=new LinkedHashMap<>();
        PdfDocument.Page page;Canvas canvas;float y;int pageCount;
        Writer(SubmissionData d,SubmissionProfiles.Publisher p,Mode m) {
            data=d;publisher=p;mode=m;
            for(int i=0;i<data.cells.length;i++)if(!data.block(i)&&data.token(i).length()>3&&!rebusLabels.containsKey(data.token(i)))rebusLabels.put(data.token(i),"R"+(rebusLabels.size()+1));
        }
        void cover() {
            newPage(false);
            paragraph(data.title.trim().isEmpty()?"Untitled crossword":data.title,18,true,23);
            if(!data.author.trim().isEmpty())paragraph(data.author,12,false,17);
            if(mode==Mode.EDITOR) {
                if(!data.address.trim().isEmpty())paragraph(data.address,10,false,13);
                if(!data.email.trim().isEmpty())paragraph(data.email,10,false,13);
                if(!data.phone.trim().isEmpty())paragraph(data.phone,10,false,13);
                if(publisher==SubmissionProfiles.Publisher.NYT && !SubmissionProfiles.preflight(data,publisher).ready())
                    paragraph("Working draft · see the submission checklist",9,true,13);
                if(publisher==SubmissionProfiles.Publisher.WSJ)paragraph("Editor review copy · submit PUZ or the documented grid text",9,false,13);
                if(publisher==SubmissionProfiles.Publisher.LAT)paragraph("Editor review copy · LAT asks for PUZ, not PDF",9,false,13);
                if(!data.complete()||hasUnfinishedClues())paragraph("Draft: fill or clue review is unfinished",9,true,13);
            }
            if(mode==Mode.SOLUTION)paragraph("Solution",11,true,16);
            y+=12;
            float side=SPAN;
            if(publisher==SubmissionProfiles.Publisher.NYT && mode==Mode.EDITOR) {
                side=Math.min(SPAN,BOTTOM-y-8);
                if(pageCount!=1 || side < data.size*13)
                    throw new IllegalArgumentException("Shorten the title or contact block so it fits with the numbered grid on one page.");
            }
            ensure(side+8);grid(LEFT,y,side,mode!=Mode.SOLVER);y+=side+12;
            if(!data.copyright.trim().isEmpty())paragraph(data.copyright,9,false,12);
            if(mode!=Mode.SOLVER&&data.rebuses()>0) {
                ensure(42);paragraph("Rebus squares",11,true,16);
                for(int i=0;i<data.cells.length;i++)if(!data.block(i)&&data.token(i).length()>1) {
                    String token=data.token(i),label=rebusLabels.containsKey(token)?rebusLabels.get(token):token;
                    paragraph("Row "+(i/data.size+1)+", column "+(i%data.size+1)+": "+label+" = "+token,10,false,14);
                }
                if(mode==Mode.EDITOR)paragraph("Brackets in the answer list enclose letters that share one square.",9,false,13);
            }
        }
        boolean hasUnfinishedClues() { for(SubmissionData.Entry e:data.entries())if(data.clue(e).trim().isEmpty()||data.reviewClues.contains(e.key()))return true;return false; }
        void grid(float x,float top,float side,boolean filled) {
            float cell=side/data.size;int[] numbers=data.numbers();
            paint.setStrokeWidth(.7f);paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<data.cells.length;i++) {
                float cx=x+(i%data.size)*cell,cy=top+(i/data.size)*cell;
                paint.setColor(data.block(i)?Color.BLACK:Color.WHITE);paint.setStyle(Paint.Style.FILL);canvas.drawRect(cx,cy,cx+cell,cy+cell,paint);
                if(data.block(i))continue;
                if(data.circles[i]) { paint.setColor(Color.BLACK);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.65f);canvas.drawCircle(cx+cell/2,cy+cell/2,cell*.43f,paint);paint.setStyle(Paint.Style.FILL); }
                if(numbers[i]>0)text(Integer.toString(numbers[i]),cx+1.5f,cy+Math.min(7.5f,cell*.24f),Math.min(7.2f,cell*.22f),false);
                if(filled) {
                    String value=data.token(i);if(value.isEmpty())value="?";
                    if(rebusLabels.containsKey(value))value=rebusLabels.get(value);
                    float font=Math.min(16,cell*.52f);setFont(font,true);
                    while(paint.measureText(value)>cell-5&&font>6) { font-=.25f;setFont(font,true); }
                    float baseline=cy+cell*.74f;text(value,cx+(cell-paint.measureText(value))/2,baseline,font,true);
                }
            }
            paint.setColor(Color.BLACK);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.65f);
            for(int k=0;k<=data.size;k++){canvas.drawLine(x+k*cell,top,x+k*cell,top+side,paint);canvas.drawLine(x,top+k*cell,x+side,top+k*cell,paint);}
            paint.setStrokeWidth(1.1f);canvas.drawRect(x,top,x+side,top+side,paint);paint.setStyle(Paint.Style.FILL);
        }
        void clues() {
            newPage(true);
            for(boolean across:new boolean[]{true,false}) {
                String heading=across?"ACROSS":"DOWN";clueHeading(heading);
                for(SubmissionData.Entry entry:data.entries())if(entry.across==across)clueRow(entry,heading);
                y+=16;
            }
        }
        void clueHeading(String heading) {
            if(y+52>BOTTOM)newPage(true);
            text(heading,LEFT,y+13,12,true);
            if(mode==Mode.EDITOR)answerText("ANSWER",y+13,10);
            y+=33;
        }
        void clueRow(SubmissionData.Entry entry,String heading) {
            String clue=data.clue(entry);if(clue.trim().isEmpty())clue="[Clue needed]";
            if(mode==Mode.EDITOR&&data.reviewClues.contains(entry.key()))clue="[Review clue] "+clue;
            float clueX=88,clueWidth=mode==Mode.EDITOR?304:RIGHT-clueX;
            List<String> lines=wrap(clue,clueWidth,12,false);
            List<String> answers=mode==Mode.EDITOR?wrap(data.answerWithRebuses(entry),144,11,true):new ArrayList<String>();
            int count=Math.max(lines.size(),answers.size());float height=count*24f;
            if(height<=BOTTOM-95&&y+height>BOTTOM){newPage(true);clueHeading(heading+" (continued)");}
            int position=0;
            while(position<count) {
                if(y+24>BOTTOM){newPage(true);clueHeading(heading+" (continued)");}
                int fit=Math.min(count-position,Math.max(1,(int)((BOTTOM-y)/24)));
                text(Integer.toString(entry.number)+(position>0?"*":""),LEFT,y+12,12,false);
                for(int i=0;i<fit;i++) {
                    int line=position+i;
                    if(line<lines.size())text(lines.get(line),clueX,y+12+i*24,12,false);
                    if(line<answers.size())answerText(answers.get(line),y+12+i*24,11);
                }
                y+=fit*24;position+=fit;
            }
        }
        void answerText(String value,float baseline,float size) {
            setFont(size,true);
            float x=publisher==SubmissionProfiles.Publisher.NYT?RIGHT-paint.measureText(value):414;
            text(value,x,baseline,size,true);
        }
        void editorNotes() {
            if(!data.themeDescription.trim().isEmpty()||!data.themeKeys.isEmpty()||!data.notes.trim().isEmpty()||!data.clueSources.isEmpty()||!data.revealerKey.isEmpty())newPage(true);else return;
            if(!data.themeDescription.trim().isEmpty()) { heading("Theme");paragraph(data.themeDescription,12,false,18);y+=14; }
            if(!data.themeKeys.isEmpty()||!data.revealerKey.isEmpty()) {
                heading("Theme entries");
                for(SubmissionData.Entry e:data.entries())if(data.themeKeys.contains(e.key())||data.revealerKey.equals(e.key())) {
                    paragraph(e.label()+": "+data.answerWithRebuses(e)+(data.revealerKey.equals(e.key())?" (revealer)":""),11,true,17);
                    paragraph(data.clue(e),11,false,17);y+=8;
                }
                y+=8;
            }
            if(!data.notes.trim().isEmpty()) { heading("Constructor notes");paragraph(data.notes,11,false,17);y+=14; }
            boolean hasSources=false;
            for(SubmissionData.Entry e:data.entries()) { String source=data.clueSources.get(e.key());if(source==null||source.trim().isEmpty())continue;if(!hasSources){heading("Clue research notes");hasSources=true;}paragraph(e.label()+": "+source,10,false,15);y+=7; }
        }
        void heading(String heading) { ensure(45);text(heading,LEFT,y+14,13,true);y+=28; }
        void paragraph(String text,float size,boolean bold,float lineHeight) {
            if(text==null||text.isEmpty())return;
            for(String line:wrap(text,SPAN,size,bold)) { ensure(lineHeight);text(line,LEFT,y+size,size,bold);y+=lineHeight; }
        }
        List<String> wrap(String value,float width,float size,boolean bold) {
            if(value.length()>100000)throw new IllegalArgumentException("A PDF text field is too long. Keep each field below 100,000 characters.");
            setFont(size,bold);List<String> lines=new ArrayList<>();
            for(String paragraph:value.replace("\r\n","\n").replace('\r','\n').replace('\t',' ').split("\n",-1)) {
                if(paragraph.isEmpty()){lines.add("");continue;}
                String remaining=paragraph.trim();
                while(!remaining.isEmpty()) {
                    int count=paint.breakText(remaining,true,width,null);
                    if(count>=remaining.length()){lines.add(remaining);break;}
                    if(count==0)count=Character.charCount(remaining.codePointAt(0));
                    if(count<remaining.length()&&count>0&&Character.isHighSurrogate(remaining.charAt(count-1)))count--;
                    int space=remaining.lastIndexOf(' ',count);
                    int cut=space>0?space:Math.max(count,1);
                    lines.add(remaining.substring(0,cut).trim());remaining=remaining.substring(cut).trim();
                }
            }
            if(lines.isEmpty())lines.add("");return lines;
        }
        void ensure(float amount) { if(y+amount>BOTTOM)newPage(true); }
        void newPage(boolean runningHeader) {
            finishPage();if(pageCount>=128)throw new IllegalArgumentException("This PDF exceeds 128 pages. Shorten the notes or clues.");
            page=document.startPage(new PdfDocument.PageInfo.Builder(WIDTH,HEIGHT,++pageCount).create());canvas=page.getCanvas();canvas.drawColor(Color.WHITE);y=54;
            if(runningHeader) { String header=(data.title.trim().isEmpty()?"Crossword":data.title.trim())+(data.author.trim().isEmpty()?"":" · "+data.author.trim());List<String> h=wrap(header,SPAN,9,false);text(h.get(0),LEFT,34,9,false);y=57; }
        }
        void finishPage() { if(page==null)return;text(Integer.toString(pageCount),WIDTH/2f,768,9,false);document.finishPage(page);page=null;canvas=null; }
        void setFont(float size,boolean bold) { paint.setStyle(Paint.Style.FILL);paint.setColor(Color.BLACK);paint.setTextSize(size);paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,bold?Typeface.BOLD:Typeface.NORMAL)); }
        void text(String value,float x,float baseline,float size,boolean bold) { setFont(size,bold);canvas.drawText(value,x,baseline,paint); }
        public void close() { if(page!=null)finishPage();document.close(); }
    }
}
