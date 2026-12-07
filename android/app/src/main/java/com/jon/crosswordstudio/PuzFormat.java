package com.jon.crosswordstudio;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Across Lite PUZ 2.0 writer and checked 1.x/2.x reader. No silent text loss. */
public final class PuzFormat {
    private static final byte[] MAGIC = "ACROSS&DOWN\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] MASK = "ICHEATED".getBytes(StandardCharsets.US_ASCII);
    private PuzFormat() {}

    public static byte[] encode(SubmissionData data) { return encode(data,false); }
    public static final String LEGACY_NOTE = "Legacy PUZ 1.3 converts curly quotes, long dashes, and ellipses to simple punctuation. Other characters outside Latin-1 require Unicode PUZ 2.0.";
    /** Explicit compatibility export; the caller must show LEGACY_NOTE before this choice. */
    public static byte[] encodeLegacy(SubmissionData data) { return encode(data,true); }
    private static byte[] encode(SubmissionData data,boolean legacy) {
        if (!data.complete()) throw new IllegalArgumentException("Complete every white square before exporting a PUZ answer grid.");
        List<SubmissionData.Entry> entries = data.entries();
        if (entries.isEmpty()) throw new IllegalArgumentException("A PUZ needs white squares and answers.");
        for (SubmissionData.Entry e : entries) if (e.cells.length < 2) throw new IllegalArgumentException("PUZ export needs at least two squares in every answer.");
        int n = data.cells.length; byte[] solution = new byte[n], fill = new byte[n], rebus = new byte[n], circles = new byte[n];
        Map<String,Integer> ids = new LinkedHashMap<>(); boolean hasCircles = false;
        for (int i = 0; i < n; i++) {
            if (data.block(i)) { solution[i] = '.'; fill[i] = '.'; continue; }
            String token = data.token(i); solution[i] = (byte)token.charAt(0); fill[i] = '-';
            if (token.length() > 1) {
                if (!ids.containsKey(token)) { if (ids.size() >= 255) throw new IllegalArgumentException("PUZ supports at most 255 distinct rebus values."); ids.put(token,ids.size()); }
                rebus[i] = (byte)(ids.get(token) + 1);
            }
            if (data.circles[i]) { circles[i] = (byte)0x80; hasCircles = true; }
        }
        List<byte[]> strings = new ArrayList<>();
        strings.add(text(data.title,legacy)); strings.add(text(data.author,legacy)); strings.add(text(data.copyright,legacy));
        for (SubmissionData.Entry e : entries) strings.add(text(data.clue(e),legacy));
        strings.add(text(data.notes,legacy));
        byte[] header = new byte[52]; System.arraycopy(MAGIC,0,header,2,MAGIC.length);
        header[24]=(byte)(legacy?'1':'2'); header[25]='.'; header[26]=(byte)(legacy?'3':'0');
        header[44]=(byte)data.size; header[45]=(byte)data.size; put16(header,46,entries.size()); put16(header,48,1);
        int cib = checksum(header,44,8,0), solutionChecksum=checksum(solution), fillChecksum=checksum(fill), textChecksum=textChecksum(strings,0,true);
        int total = checksum(solution,0,n,cib); total=checksum(fill,0,n,total);total=textChecksum(strings,total,true);
        put16(header,0,total); put16(header,14,cib);
        int[] values={cib,solutionChecksum,fillChecksum,textChecksum};
        for (int j=0;j<4;j++) { header[16+j]=(byte)(MASK[j]^(values[j]&255));header[20+j]=(byte)(MASK[4+j]^(values[j]>>>8)); }
        ByteArrayOutputStream out = new ByteArrayOutputStream();write(out,header);write(out,solution);write(out,fill);
        for (byte[] s : strings) { write(out,s);out.write(0); }
        if (!ids.isEmpty()) {
            extension(out,"GRBS",rebus);StringBuilder table=new StringBuilder();
            for (Map.Entry<String,Integer> item:ids.entrySet()) { if(item.getValue()<10)table.append(' ');table.append(item.getValue()).append(':').append(item.getKey()).append(';'); }
            extension(out,"RTBL",table.toString().getBytes(StandardCharsets.US_ASCII));
        }
        if (hasCircles) extension(out,"GEXT",circles);
        return out.toByteArray();
    }

    public static SubmissionData decode(byte[] bytes) {
        if (bytes == null || bytes.length < 52 || bytes.length > 8*1024*1024) throw new IllegalArgumentException("This is not a supported PUZ file.");
        for (int j=0;j<MAGIC.length;j++) if(bytes[2+j]!=MAGIC[j])throw new IllegalArgumentException("Missing PUZ file signature.");
        int width=bytes[44]&255,height=bytes[45]&255,clueCount=u16(bytes,46);
        if(width!=height || width<3 || width>25)throw new IllegalArgumentException("Only square crossword grids from 3 to 25 cells are supported.");
        if (u16(bytes,50)!=0)throw new IllegalArgumentException("Unlock the scrambled PUZ solution before importing it.");
        if (u16(bytes,48)!=1)throw new IllegalArgumentException("Diagramless PUZ files are not supported.");
        int n=width*height; if(bytes.length<52+n*2)throw new IllegalArgumentException("Truncated PUZ grid.");
        byte[] solution=Arrays.copyOfRange(bytes,52,52+n),fill=Arrays.copyOfRange(bytes,52+n,52+2*n);
        String version=new String(bytes,24,3,StandardCharsets.US_ASCII);
        boolean utf8=version.startsWith("2."),notesInChecksum=!version.startsWith("1.0")&&!version.startsWith("1.1")&&!version.startsWith("1.2");
        if (!utf8 && !version.startsWith("1.")) throw new IllegalArgumentException("Unsupported PUZ format version.");
        Charset encoding=utf8?StandardCharsets.UTF_8:StandardCharsets.ISO_8859_1;
        Cursor cursor=new Cursor(bytes,52+2*n); List<byte[]> strings=new ArrayList<>();
        for(int i=0;i<clueCount+4;i++)strings.add(cursor.zstring());
        int cib=checksum(bytes,44,8,0),total=checksum(solution,0,n,cib);total=checksum(fill,0,n,total);total=textChecksum(strings,total,notesInChecksum);
        if(cib!=u16(bytes,14)||total!=u16(bytes,0))throw new IllegalArgumentException("The PUZ checksum does not match. The file may be damaged.");
        int[] sums={cib,checksum(solution),checksum(fill),textChecksum(strings,0,notesInChecksum)};
        for(int j=0;j<4;j++)if((bytes[16+j]&255)!=((MASK[j]^(sums[j]&255))&255)||(bytes[20+j]&255)!=((MASK[4+j]^(sums[j]>>>8))&255))throw new IllegalArgumentException("The PUZ section checksums do not match.");
        Map<String,byte[]> extensions=new LinkedHashMap<>();
        while(cursor.pos<bytes.length) {
            if(bytes.length-cursor.pos<9)throw new IllegalArgumentException("Truncated PUZ extension.");
            String code=new String(bytes,cursor.pos,4,StandardCharsets.US_ASCII);int length=u16(bytes,cursor.pos+4),expected=u16(bytes,cursor.pos+6);cursor.pos+=8;
            if(cursor.pos+length>=bytes.length)throw new IllegalArgumentException("Truncated PUZ extension data.");
            byte[] value=Arrays.copyOfRange(bytes,cursor.pos,cursor.pos+length);cursor.pos+=length;
            if(bytes[cursor.pos++]!=0||checksum(value)!=expected)throw new IllegalArgumentException("The PUZ extension checksum does not match.");
            if(extensions.put(code,value)!=null)throw new IllegalArgumentException("Duplicate PUZ extension.");
        }
        SubmissionData data=new SubmissionData(width);
        for(int i=0;i<n;i++) { int c=solution[i]&255;if(c=='.'||c==':')data.cells[i]="#";else if(c>='A'&&c<='Z')data.cells[i]=Character.toString((char)c);else if(c=='-'||c==' ')data.cells[i]="";else throw new IllegalArgumentException("Unsupported PUZ answer square."); }
        data.title=decodeText(strings.get(0),encoding);data.author=decodeText(strings.get(1),encoding);data.copyright=decodeText(strings.get(2),encoding);data.notes=decodeText(strings.get(strings.size()-1),encoding);
        List<SubmissionData.Entry> entries=data.entries();if(entries.size()!=clueCount)throw new IllegalArgumentException("The PUZ clue count does not match its grid.");
        for(int i=0;i<entries.size();i++)data.clues.put(entries.get(i).key(),decodeText(strings.get(i+3),encoding));
        byte[] grbs=extensions.get("GRBS"),rtbl=extensions.get("RTBL"),gext=extensions.get("GEXT");
        if(grbs!=null) {
            if(grbs.length!=n)throw new IllegalArgumentException("The PUZ rebus grid has the wrong size.");
            Map<Integer,String> values=new LinkedHashMap<>();
            if(rtbl!=null)for(String item:new String(rtbl,encoding).split(";")) { if(item.trim().isEmpty())continue;int colon=item.indexOf(':');if(colon<1)throw new IllegalArgumentException("Invalid rebus table.");try {int key=Integer.parseInt(item.substring(0,colon).trim());String token=item.substring(colon+1);if(!token.matches("[A-Z]{2,12}"))throw new IllegalArgumentException("Rebuses must contain 2 to 12 letters.");if(values.put(key,token)!=null)throw new IllegalArgumentException("Duplicate rebus table key.");}catch(NumberFormatException error){throw new IllegalArgumentException("Invalid rebus table key.");} }
            for(int i=0;i<n;i++)if((grbs[i]&255)>0) { String token=values.get((grbs[i]&255)-1);if(token==null||data.block(i))throw new IllegalArgumentException("The rebus solution is missing or conflicts with a block.");data.cells[i]=token; }
        }
        if(gext!=null) { if(gext.length!=n)throw new IllegalArgumentException("The PUZ circle grid has the wrong size.");for(int i=0;i<n;i++)data.circles[i]=!data.block(i)&&(gext[i]&0x80)!=0; }
        return data;
    }
    private static String decodeText(byte[] bytes,Charset encoding) { try { return encoding.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString(); } catch(CharacterCodingException error) { throw new IllegalArgumentException("Invalid text encoding in PUZ file."); } }
    private static byte[] text(String value,boolean legacy) {
        String s=value==null?"":value;
        if(s.indexOf('\0')>=0)throw new IllegalArgumentException("PUZ text cannot contain a NUL character.");
        if(!legacy)try { ByteBuffer encoded=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(java.nio.CharBuffer.wrap(s));byte[] out=new byte[encoded.remaining()];encoded.get(out);return out; } catch(CharacterCodingException error) { throw new IllegalArgumentException("PUZ text contains an invalid Unicode character."); }
        s=s.replace('\u2018','\'').replace('\u2019','\'').replace('\u201c','"').replace('\u201d','"').replace('\u2013','-').replace('\u2014','-').replace("\u2026","...").replace('\u00a0',' ');
        for(int i=0;i<s.length();i++)if(s.charAt(i)>255)throw new IllegalArgumentException("This puzzle has text that legacy PUZ 1.3 cannot preserve. Choose Unicode PUZ 2.0.");
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }
    private static int textChecksum(List<byte[]> strings,int seed,boolean notes) {
        int out=seed;for(int i=0;i<3;i++)if(strings.get(i).length>0){out=checksum(strings.get(i),0,strings.get(i).length,out);out=checksum(new byte[]{0},0,1,out);}
        for(int i=3;i<strings.size()-1;i++)out=checksum(strings.get(i),0,strings.get(i).length,out);
        byte[] last=strings.get(strings.size()-1);if(notes&&last.length>0){out=checksum(last,0,last.length,out);out=checksum(new byte[]{0},0,1,out);}return out;
    }
    private static void extension(ByteArrayOutputStream out,String name,byte[] value) { if(value.length>65535)throw new IllegalArgumentException("PUZ extension is too large.");write(out,name.getBytes(StandardCharsets.US_ASCII));out.write(value.length&255);out.write(value.length>>>8);int c=checksum(value);out.write(c&255);out.write(c>>>8);write(out,value);out.write(0); }
    static int checksum(byte[] bytes) { return checksum(bytes,0,bytes.length,0); }
    private static int checksum(byte[] bytes,int start,int length,int seed) { int c=seed;for(int i=start;i<start+length;i++){c=((c>>>1)|((c&1)<<15))+(bytes[i]&255);c&=65535;}return c; }
    private static int u16(byte[] b,int at) { return (b[at]&255)|((b[at+1]&255)<<8); }
    private static void put16(byte[] b,int at,int n) { b[at]=(byte)n;b[at+1]=(byte)(n>>>8); }
    private static void write(ByteArrayOutputStream out,byte[] bytes) { out.write(bytes,0,bytes.length); }
    private static final class Cursor { final byte[] bytes;int pos;Cursor(byte[] b,int p){bytes=b;pos=p;}byte[] zstring(){int start=pos;while(pos<bytes.length&&bytes[pos]!=0)pos++;if(pos==bytes.length)throw new IllegalArgumentException("Truncated PUZ text.");byte[] value=Arrays.copyOfRange(bytes,start,pos);pos++;return value;} }
}
