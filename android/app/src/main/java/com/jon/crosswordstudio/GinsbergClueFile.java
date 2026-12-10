package com.jon.crosswordstudio;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads a user-selected, uncompressed Ginsberg cluedata file. Retains only requested answers. */
final class GinsbergClueFile {
    interface Opener { InputStream open() throws IOException; }
    interface Progress { void scanned(int records); }
    private static final int MAX_WORDS=1000000, MAX_CLUES=6000000, MAX_RECORDS=30000000, MAX_MATCHES=200000;

    private static final class Input extends DataInputStream {
        Input(InputStream stream) { super(new BufferedInputStream(stream,65536)); }
        int integer() throws IOException { return Integer.reverseBytes(readInt()); }
        int unsignedShort() throws IOException { return Short.toUnsignedInt(Short.reverseBytes(readShort())); }
        String string() throws IOException {
            byte[] bytes=new byte[readUnsignedByte()]; readFully(bytes);
            return new String(bytes,StandardCharsets.ISO_8859_1);
        }
        void skipExactly(int bytes) throws IOException {
            if(bytes==0) return;
            int left=bytes-1;
            while(left>0) {
                int skipped=skipBytes(left);
                if(skipped==0) { readUnsignedByte(); skipped=1; }
                left-=skipped;
            }
            readUnsignedByte();
        }
    }
    private static final class Stat {
        int uses, year;
        long difficulty;
        boolean nyt;
    }
    private static int bounded(int n,int max) throws IOException {
        if(n<0 || n>max) throw new IOException("Invalid Ginsberg clue file");
        return n;
    }
    private static void active(int index) throws IOException {
        if((index & 1023)==0 && Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }
    private static int words(Input in,Set<String> wanted,Map<Integer,String> selected) throws IOException {
        int count=bounded(in.integer(),MAX_WORDS);
        for(int i=0;i<count;i++) {
            active(i);
            if(selected==null) in.skipExactly(in.readUnsignedByte());
            else {
                String word=in.string().toUpperCase(Locale.ROOT);
                if(wanted.contains(word)) selected.put(i,word);
            }
        }
        return count;
    }
    private static int clues(Input in,Set<Integer> wanted,Map<Integer,String> wording) throws IOException {
        int count=bounded(in.integer(),MAX_CLUES);
        for(int i=0;i<count;i++) {
            active(i);
            if(wanted!=null && wanted.contains(i)) wording.put(i,in.string());
            else in.skipExactly(in.readUnsignedByte());
            int traps=bounded(in.integer(),MAX_WORDS);
            in.skipExactly(traps*4);
        }
        return count;
    }
    private static Input input(Opener opener) throws IOException {
        InputStream stream=opener.open();
        if(stream==null) throw new IOException("Clue file unavailable");
        return new Input(stream);
    }
    static Map<String,List<ReferenceTools.ClueRow>> read(Opener opener, Set<String> wanted, Progress progress) throws IOException {
        Map<String,List<ReferenceTools.ClueRow>> result=new HashMap<>();
        if(wanted.isEmpty()) return result;
        Map<Integer,String> selected=new HashMap<>();
        Map<String,Map<Integer,Stat>> matches=new HashMap<>();
        Set<Integer> needed=new HashSet<>();
        int wordCount, clueCount, matchCount=0;
        try(Input in=input(opener)) {
            wordCount=words(in,wanted,selected);
            clueCount=clues(in,null,null);
            for(int index=0;;index++) {
                active(index);
                int low=in.read(); if(low<0) break;
                bounded(index,MAX_RECORDS);
                int word=low | in.readUnsignedByte()<<8 | in.readUnsignedByte()<<16 | in.readUnsignedByte()<<24;
                int uses=in.unsignedShort(), difficulty=in.unsignedShort(), year=in.unsignedShort();
                int theme=in.readUnsignedByte(), publisher=in.readUnsignedByte(), clue=in.integer();
                bounded(word,wordCount-1); bounded(clue,clueCount-1);
                if((index & 65535)==0 && progress!=null) progress.scanned(index);
                String answer=selected.get(word);
                if(answer==null || theme!=0 || uses<=0 || year<1900 || year>2200) continue;
                Map<Integer,Stat> group=matches.computeIfAbsent(answer,k->new HashMap<>());
                Stat stat=group.get(clue);
                if(stat==null) { bounded(++matchCount,MAX_MATCHES); stat=new Stat(); group.put(clue,stat); }
                stat.uses=Math.addExact(stat.uses,uses); stat.difficulty+=difficulty;
                stat.year=Math.max(stat.year,year); stat.nyt|=publisher==8; needed.add(clue);
            }
        }
        if(needed.isEmpty()) return result;
        Map<Integer,String> wording=new HashMap<>();
        try(Input in=input(opener)) {
            if(words(in,null,null)!=wordCount || clues(in,needed,wording)!=clueCount) throw new IOException("Clue file changed");
        }
        for(Map.Entry<String,Map<Integer,Stat>> group:matches.entrySet()) {
            List<ReferenceTools.ClueRow> rows=new ArrayList<>();
            for(Map.Entry<Integer,Stat> entry:group.getValue().entrySet()) {
                Stat s=entry.getValue(); String text=wording.get(entry.getKey());
                if(s.nyt && text!=null && !text.trim().isEmpty()) rows.add(new ReferenceTools.ClueRow(text.trim(),true,s.year,s.uses,s.difficulty));
            }
            result.put(group.getKey(),Collections.unmodifiableList(rows));
        }
        return result;
    }
}
