package com.jon.crosswordstudio;

import java.time.LocalDate;
import java.util.*;

/** Local profile transcribed from the constructor's November 25, 2026 instructions. */
final class NytSubmission {
    static final String[] DAYS = {"Unspecified","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday"};
    static final String[] DIFFICULTIES = {"Unspecified","Easy","Medium","Hard"};
    static void check(SubmissionData d, SubmissionProfiles.Report r, List<SubmissionData.Entry> entries) {
        int limit = PublisherRules.words(SubmissionProfiles.Publisher.NYT, d.size, d.themeless).usual;
        r.words=0;
        int[] coverage=new int[d.cells.length];
        String[] firstFlag=new String[d.cells.length];
        Set<String> crossings=new LinkedHashSet<>(), abbrevs=new LinkedHashSet<>(), partials=new LinkedHashSet<>(), repeatedClues=new LinkedHashSet<>();
        Map<String,String> wording=new HashMap<>();
        for(SubmissionData.Entry e:entries) {
            if (e.cells.length < 2) continue;
            r.words++;
            String answer=d.answer(e);
            String clue=d.clue(e).trim().toLowerCase(Locale.ROOT);
            String note=d.editorialFlags.get(answer);
            boolean abbreviation=clue.matches(".*\\b(abbr|abbrs|briefly|initialism|initials)\\b.*") ||
                    note!=null && note.toLowerCase(Locale.ROOT).contains("abbrev");
            if(abbreviation) abbrevs.add(e.label()+" ("+answer+")");
            if(answer.length()>=6 && (clue.contains("___") || note!=null && note.toLowerCase(Locale.ROOT).contains("partial")))
                partials.add(e.label()+" ("+answer+")");
            if(!clue.isEmpty()) {
                String key=clue.replaceAll("[\\p{P}\\s]+"," ").trim();
                String earlier=wording.put(key,e.label());
                if(earlier!=null) repeatedClues.add(earlier+" / "+e.label());
            }
            for(int at:e.cells) {
                coverage[at]++;
                if(note!=null || abbreviation) {
                    if(firstFlag[at]!=null) crossings.add(firstFlag[at]+" / "+e.label());
                    firstFlag[at]=e.label();
                }
            }
        }
        int unchecked=0;for(int i=0;i<coverage.length;i++) if(!d.block(i)&&coverage[i]!=2) unchecked++;
        if(unchecked>0)r.errors.add(unchecked+" unchecked square(s). Every white square needs an Across and a Down answer.");
        if(!d.symmetric())exception(r,"Black squares normally have 180° rotational symmetry. This pattern needs editorial consideration.");
        if(PublisherRules.fit(SubmissionProfiles.Publisher.NYT,d.size,d.themeless,r.words)==PublisherRules.Fit.EXCEPTION)exception(r,"Actual word count "+r.words+" exceeds the usual "+limit+" for this "+(d.size==21?"Sunday grid":d.themeless?"themeless daily":"themed daily")+".");
        r.information.add("Usual word limit "+limit+". Review black-square distribution ("+r.blocks+" blocks). The supplied guidance calls for moderation.");
        if(d.address.trim().isEmpty())r.errors.add("Add the constructor’s mailing address for the solution-grid page.");
        if(d.title.trim().isEmpty())r.errors.add("Enter a working puzzle title for the PDF filename.");
        if(d.themeless && r.themeEntries>0)r.warnings.add("This puzzle is marked themeless and has marked theme entries. Review the designation.");
        if(!d.themeless && (r.themeEntries==0 || d.themeDescription.trim().isEmpty()))
            r.warnings.add("Review the theme, revealer and consistency of the theme entries.");
        if(!d.targetDay.equals("Unspecified") && (d.size==21)!=d.targetDay.equals("Sunday"))
            r.warnings.add("Review the selected target day for this grid size.");
        if(r.rebusCells>0 && (d.size==21 || d.targetDay.equals("Thursday") || d.targetDay.equals("Sunday")))
            r.warnings.add("The supplied guidance welcomes more non-rebus Thursday and Sunday puzzles. Explain the rebus device.");
        for(boolean circle:d.circles)if(circle){r.information.add("Verify the circled squares in the solution and explain their theme role where relevant.");break;}
        flag(r,"Review possibly difficult crossings",crossings);
        flag(r,"Review abbreviation clues and familiarity",abbrevs);
        flag(r,"Review possible long partial phrases",partials);
        flag(r,"Repeated clue wording within this puzzle",repeatedClues);
        r.information.add("Review clue originality and fairness for your target day and difficulty. On-demand historical lookup has incomplete coverage.");
        r.information.add("Submit unpublished work for first rights. The usual queue limit is three. Collaborations count half per byline. Check the exception for an unpublished collaborator.");
        if(LocalDate.now().isBefore(LocalDate.of(2027,1,4)))
            r.information.add("The November 25 notice listed January 4, 2027 for reopening. Check the portal for the current window.");
    }
    private static void flag(SubmissionProfiles.Report report,String message,Set<String> values) {
        if(values.isEmpty())return;
        List<String> items=new ArrayList<>(values);
        String extra=items.size()>6?" and "+(items.size()-6)+" more":"";
        report.warnings.add(message+" · "+String.join(", ",items.subList(0,Math.min(6,items.size())))+extra+".");
    }
    private static void exception(SubmissionProfiles.Report r,String text) {
        r.exceptions.add(text); r.requiresPublisherReview=true;
    }
    static String fileName(SubmissionData d, boolean draft) {
        String[] byline=d.author.trim().split("\\s+");
        String surname=d.fileSurname.trim().isEmpty()?byline[byline.length-1]:d.fileSurname;
        return component(surname,"Constructor")+"_"+component(d.title,"Untitled")+(draft?"-draft":"")+".pdf";
    }
    private static String component(String raw,String fallback) {
        String clean=raw.replaceAll("[^\\p{L}\\p{M}\\p{N}'’-]+","");
        if(clean.isEmpty())return fallback;
        // Leave room for both components in a 255-byte document name, including Unicode.
        int end=0,bytes=0;
        while(end<clean.length()) {
            int cp=clean.codePointAt(end), width=cp<128?1:cp<2048?2:cp<65536?3:4;
            if(bytes+width>100)break;
            bytes+=width;end+=Character.charCount(cp);
        }
        return clean.substring(0,end);
    }
    private NytSubmission() {}
}
