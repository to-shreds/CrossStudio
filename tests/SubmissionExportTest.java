package com.jon.crosswordstudio;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

/** Host tests for interchange and editorial checks; native PDF rendering has a separate harness. */
public final class SubmissionExportTest {
    private static int assertions;
    private static void check(boolean condition,String description){assertions++;if(!condition)throw new AssertionError(description);}
    private static void rejected(Runnable operation,String description){boolean rejected=false;try{operation.run();}catch(IllegalArgumentException error){rejected=true;}check(rejected,description);}
    public static void main(String[] args) throws Exception {
        Path root=Paths.get(args.length>0?args[0]:".").toAbsolutePath(),out=root.resolve("build/submission-exports");Files.createDirectories(out);
        if(args.length>1&&args[1].equals("independent")) {
            for(int size:new int[]{15,21}) {
                SubmissionData imported=PuzFormat.decode(Files.readAllBytes(out.resolve("puzpy-"+size+"-roundtrip.puz")));
                SubmissionData source=fixture(root,size,true);check(Arrays.equals(imported.cells,source.cells),"Independent writer rebus round trip "+size);check(imported.title.equals(source.title),"Independent writer Unicode "+size);check(imported.clues.equals(source.clues),"Independent writer clue order "+size);check(Arrays.equals(imported.circles,source.circles),"Independent writer circles "+size);
            }
            SubmissionData old=PuzFormat.decode(Files.readAllBytes(out.resolve("puzpy-legacy.puz")));check(old.title.equals("Legacy café"),"Latin-1 PUZ 1.3 imports without text loss");check(old.clues.size()==6,"Legacy clue ordering");
            System.out.println("PASS: "+assertions+" independent PUZ import checks");return;
        }
        for(int size:new int[]{5,9,11}) {
            SubmissionData personal=new SubmissionData(size);
            check(SubmissionProfiles.preflight(personal,SubmissionProfiles.Publisher.GENERAL).errors.stream().noneMatch(s->s.contains("dimensions")||s.contains("submission size")),"General print accepts smaller grid "+size);
            check(SubmissionProfiles.preflight(personal,SubmissionProfiles.Publisher.NYT).errors.stream().anyMatch(s->s.contains("submission size")),"Newspaper profile refuses smaller grid "+size);
        }
        SubmissionData tiny=new SubmissionData(3);String letters="SIRorenap".toUpperCase(java.util.Locale.ROOT);for(int i=0;i<9;i++)tiny.cells[i]=letters.substring(i,i+1);
        for(SubmissionData.Entry entry:tiny.entries())tiny.clues.put(entry.key(),entry.label());
        check(tiny.entries().size()==6,"Row-major Across/Down slot count");check(tiny.entries().get(0).key().equals("A1")&&tiny.entries().get(1).key().equals("D1")&&tiny.entries().get(2).key().equals("D2"),"PUZ clue interleaving");
        tiny.title="A constructor’s “café”";tiny.author="Example";tiny.cells[0]="STAR";tiny.circles[0]=true;
        byte[] packed=PuzFormat.encode(tiny);SubmissionData restored=PuzFormat.decode(packed);check(Arrays.equals(tiny.cells,restored.cells),"Full rebus tokens survive");check(restored.title.equals(tiny.title),"UTF-8 metadata survives");check(restored.circles[0],"Circle extension survives");check(restored.clues.equals(tiny.clues),"All clues retain direction and number");
        SubmissionData legacy=PuzFormat.decode(PuzFormat.encodeLegacy(tiny));check(legacy.title.equals("A constructor's \"café\""),"Legacy compatibility uses disclosed punctuation normalization");
        tiny.notes="Unsupported Ω";rejected(()->PuzFormat.encodeLegacy(tiny),"Legacy refuses other Unicode loss");tiny.notes="";
        tiny.notes="\ud800";rejected(()->PuzFormat.encode(tiny),"Unpaired Unicode surrogate is never silently replaced");tiny.notes="";
        byte[] bad=packed.clone();bad[52]^=1;rejected(()->PuzFormat.decode(bad),"Global checksum corruption rejected");
        byte[] badExtension=packed.clone();badExtension[badExtension.length-2]^=1;rejected(()->PuzFormat.decode(badExtension),"Extension checksum corruption rejected");
        rejected(()->PuzFormat.decode(Arrays.copyOf(packed,packed.length-2)),"Truncated extension rejected");
        tiny.cells[8]="";rejected(()->PuzFormat.encode(tiny),"Incomplete solution cannot become PUZ");tiny.cells[8]="P";
        tiny.title="Invalid\0title";rejected(()->PuzFormat.encode(tiny),"NUL cannot split metadata strings");
        SubmissionData empty=new SubmissionData(15);Arrays.fill(empty.cells,"#");rejected(()->PuzFormat.encode(empty),"All-block grid rejected");
        for(int size:new int[]{15,21}) {
            SubmissionData normal=fixture(root,size,false),rebus=fixture(root,size,true);
            Files.write(out.resolve("test-"+size+"-legacy.puz"),PuzFormat.encodeLegacy(normal));
            for(SubmissionData data:new SubmissionData[]{normal,rebus}) {
                String stem="test-"+size+(data==rebus?"-rebus":"-plain");byte[] encoded=PuzFormat.encode(data);Files.write(out.resolve(stem+".puz"),encoded);Files.write(out.resolve(stem+".json"),expected(data).toString(2).getBytes(StandardCharsets.UTF_8));
                SubmissionData roundtrip=PuzFormat.decode(encoded);check(Arrays.equals(data.cells,roundtrip.cells),stem+" grid round trip");check(roundtrip.clues.equals(data.clues),stem+" clues round trip");check(Arrays.equals(data.circles,roundtrip.circles),stem+" circles round trip");
            }
            check(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors.isEmpty(),"Verified fixture passes common preflight "+size);
            normal.requiredThemeAnswers.add("THISANSWERISNOTINTHEGRID");check(contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"required theme answer"),"Unplaced planned theme is never omitted "+size);normal.requiredThemeAnswers.clear();
            normal.requiredThemeAnswers.add(normal.answer(normal.entries().get(0)));check(!contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"required theme answer"),"Placed required theme is recognized "+size);normal.requiredThemeAnswers.clear();
            normal.requiredRevealerAnswer="THISREVEALERISNOTINTHEGRID";check(contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"required revealer"),"Missing planned revealer is flagged "+size);
            normal.requiredRevealerAnswer=normal.answer(normal.entries().get(0));check(contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"Mark the entry"),"Present revealer still needs its label "+size);
            normal.revealerKey=normal.entries().get(1).key();check(contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"marked revealer does not match"),"Wrong revealer mark is flagged "+size);
            normal.revealerKey=normal.entries().get(0).key();check(!contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"revealer"),"Matching planned revealer passes "+size);normal.requiredRevealerAnswer="";normal.revealerKey="";
            normal.reviewClues.add(normal.entries().get(0).key());check(contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).errors,"answers changed"),"Changed clue needs review "+size);normal.reviewClues.clear();
            String first=normal.entries().get(0).key(),old=normal.clues.remove(first);check(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.GENERAL).missingClues==1,"Missing clue counted "+size);normal.clues.put(first,old);
            check(contains(SubmissionProfiles.preflight(rebus,SubmissionProfiles.Publisher.LAT).errors,"one letter per square"),"LAT rejects rebus profile "+size);
            check(contains(SubmissionProfiles.preflight(rebus,SubmissionProfiles.Publisher.WSJ).warnings,"very sparingly"),"WSJ rebus editorial warning "+size);
            SubmissionProfiles.Report nyt=SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.NYT);
            check(nyt.words==normal.entries().size(),"NYT count from actual grid "+size);
            check(nyt.requiresPublisherReview==(nyt.words>(size==21?140:78)),"NYT standard versus exception "+size);
            check(nyt.ready()==(size==15),"NYT ordinary daily versus 144-entry Sunday "+size);
            normal.themeless=true;
            if(size==15)check(contains(SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.NYT).exceptions,"72"),"Themeless daily limit");
            normal.themeless=false;
            normal.fileSurname="de la Cruz";check(NytSubmission.fileName(normal,false).startsWith("delaCruz_"),"Explicit surname");
            check(NytSubmission.fileName(normal,true).endsWith("-draft.pdf"),"Draft filename");
            String address=normal.address;normal.address="";check(!SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.NYT).ready(),"Requires address");normal.address=address;
            normal.reviewClues.add(first);check(!SubmissionProfiles.preflight(normal,SubmissionProfiles.Publisher.NYT).ready(),"Stale clue blocks NYT readiness");normal.reviewClues.clear();
            SubmissionData broken=new SubmissionData(size);Arrays.fill(broken.cells,".");broken.cells[0]="A";broken.cells[1]="B";broken.cells[2]="C";
            SubmissionProfiles.Report structure=SubmissionProfiles.preflight(broken,SubmissionProfiles.Publisher.NYT);
            check(structure.words==1 && contains(structure.errors,"unchecked") && !structure.exceptions.isEmpty(),"Unchecked and asymmetric structure");

            String text=SubmissionProfiles.submissionText(normal,SubmissionProfiles.Publisher.WSJ);check(text.contains("\t1\t"+normal.clues.get("A1")+"\t"+normal.answer(normal.entries().get(0))),"WSJ tab-delimited clue format "+size);check(text.contains("\nAcross\n")&&text.contains("\nDown\n"),"WSJ direction sections "+size);
            rejected(()->SubmissionProfiles.submissionText(rebus,SubmissionProfiles.Publisher.WSJ),"Rebus text refuses silent flattening "+size);
            Files.write(out.resolve("test-"+size+"-wsj.txt"),text.getBytes(StandardCharsets.UTF_8));
            Files.write(out.resolve("test-"+size+"-cover.txt"),SubmissionProfiles.coverText(normal,SubmissionProfiles.Publisher.LAT).getBytes(StandardCharsets.UTF_8));
            check(SubmissionProfiles.coverText(normal,SubmissionProfiles.Publisher.WSJ).contains(normal.address),"Cover preserves contact address "+size);
        }
        check(!SubmissionProfiles.Publisher.WSJ.pdfIsSubmissionFormatVerified()&&!SubmissionProfiles.Publisher.LAT.pdfIsSubmissionFormatVerified()&&!SubmissionProfiles.Publisher.NYT.pdfIsSubmissionFormatVerified(),"No false verified publisher PDF claim");
        System.out.println("PASS: "+assertions+" exporter and publisher preflight checks");
    }
    static boolean contains(java.util.List<String> lines,String needle){for(String line:lines)if(line.contains(needle))return true;return false;}
    static SubmissionData fixture(Path root,int size,boolean rebus) throws Exception {
        JSONObject json=new JSONObject(new String(Files.readAllBytes(root.resolve("fixtures/benchmarks/"+(size==15?"daily15-reviewed":"sunday21-reviewed")+".json")),StandardCharsets.UTF_8));SubmissionData data=new SubmissionData(size);JSONArray solution=json.getJSONArray("solution");for(int i=0;i<data.cells.length;i++)data.cells[i]=solution.getString(i).equals(".")?"#":solution.getString(i);
        data.title="Constructor’s “café” "+size;data.author="Example Constructor";data.email="constructor@example.invalid";data.address="123 Example Street\nExample City, MA 00000";data.phone="(000) 000-0000";data.copyright="© Test fixture";data.notes="Original test labels, not publication clues.";
        for(SubmissionData.Entry entry:data.entries())data.clues.put(entry.key(),"Original test clue “"+entry.label()+"”");
        if(rebus){int count=0;for(int i=0;i<data.cells.length;i++)if(!data.block(i)){if(count==0)data.cells[i]="HEART";if(count==6)data.cells[i]="STAR";if(count==15)data.cells[i]="ABCDEFGHIJKL";if(count==0||count==6)data.circles[i]=true;count++;}}
        return data;
    }
    static JSONObject expected(SubmissionData data) {
        JSONObject json=new JSONObject().put("size",data.size).put("title",data.title).put("author",data.author).put("copyright",data.copyright).put("notes",data.notes).put("cells",new JSONArray(Arrays.asList(data.cells)));JSONArray circles=new JSONArray(),clues=new JSONArray();
        for(int i=0;i<data.cells.length;i++)if(data.circles[i])circles.put(i);
        for(SubmissionData.Entry e:data.entries())clues.put(new JSONObject().put("key",e.key()).put("number",e.number).put("across",e.across).put("cell",e.cells[0]).put("clue",data.clue(e)).put("answer",data.answer(e)));
        return json.put("circles",circles).put("clues",clues);
    }
}
