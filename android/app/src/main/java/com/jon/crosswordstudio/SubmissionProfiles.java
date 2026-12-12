package com.jon.crosswordstudio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Publisher requirements sourced in docs/submissions/SOURCES.md; checked 2026-12-07. Word limits and rebus rules come from PublisherRules, shared with the gallery and generator. */
public final class SubmissionProfiles {
    private SubmissionProfiles() {}

    public enum Publisher {
        GENERAL("General / print", "", "Printable puzzle, solution, PUZ, and an editor review packet."),
        NYT("New York Times", "https://www.nytimes.com/article/submit-crossword-puzzles-the-new-york-times.html", "NYT submission PDF · constructor-supplied guidelines dated November 25, 2026. Check the portal before sending."),
        WSJ("Wall Street Journal", "https://mikeshenk.com/wsj/WSJCrosswordSpecs.pdf", "Use PUZ or the tab-delimited answer-grid text. PDF is a review copy. Editor specifications checked December 7, 2026."),
        LAT("Los Angeles Times", "https://docs.google.com/document/d/1wGDDHu82YSwtLkIV500CHyr10AmMBDEP/edit", "Use PUZ. The editor expressly asks for no PDFs or Word documents and one letter per square. Editor-linked guidelines checked December 7, 2026 (document dated February 10, 2023).");
        public final String label, sourceUrl, guidance;
        Publisher(String label, String sourceUrl, String guidance) { this.label=label;this.sourceUrl=sourceUrl;this.guidance=guidance; }
        public boolean pdfIsSubmissionFormatVerified() { return false; }
        public String submissionAddress() {
            if(this==WSJ)return "wsjpuzzles@mikeshenk.com";
            if(this==LAT)return "LATCrossword@pattivarol.com";
            if(this==NYT)return "https://www.nytimes.com/puzzles/submissions/crossword";
            return "";
        }
        public static Publisher from(String value) {
            if(value!=null)for(Publisher p:values())if(p.name().equalsIgnoreCase(value)||p.label.equalsIgnoreCase(value))return p;
            return GENERAL;
        }
    }

    public static final class Report {
        public final List<String> errors=new ArrayList<>(),warnings=new ArrayList<>(),exceptions=new ArrayList<>(),information=new ArrayList<>();
        public int words,blocks,themeEntries,themeSquares,missingClues,rebusCells;
        public boolean requiresPublisherReview;
        /** Technical readiness, not a publisher acceptance guarantee. */
        public boolean ready() { return errors.isEmpty()&&!requiresPublisherReview; }
        public String summary() {
            StringBuilder s=new StringBuilder();
            s.append(words).append(" words · ").append(blocks).append(" black squares · ").append(themeEntries).append(" theme entries · ").append(themeSquares).append(" theme squares");
            appendItems(s,"Fix before submitting",errors);appendItems(s,"Editorial exception needed",exceptions);appendItems(s,"Review",warnings);appendItems(s,"Publisher notes",information);return s.toString();
        }
        private static void appendItems(StringBuilder s,String heading,List<String> items) { if(items.isEmpty())return;s.append("\n\n").append(heading);for(String item:items)s.append("\n• ").append(item); }
    }

    public static Report preflight(SubmissionData data,Publisher publisher) {
        Report r=new Report();List<SubmissionData.Entry> entries=data.entries();r.words=entries.size();r.blocks=data.blocks();r.rebusCells=data.rebuses();
        if (!SubmissionData.constructionSize(data.size)) r.errors.add("Unsupported construction dimensions.");
        else if (publisher!=Publisher.GENERAL && !SubmissionData.newspaperSize(data.size)) r.errors.add("This smaller grid is for general printing, not a supported newspaper submission size.");
        if(!data.complete())r.errors.add("Complete every white square with letters before submitting.");
        if(!data.connected())r.errors.add("All white squares must form one connected grid.");
        List<String> shortAnswers=new ArrayList<>(),missing=new ArrayList<>(),reviews=new ArrayList<>();
        Map<String,String> seen=new LinkedHashMap<>();List<String> repeats=new ArrayList<>();Set<Integer> themeCells=new LinkedHashSet<>();Set<String> validKeys=new LinkedHashSet<>();
        for(SubmissionData.Entry e:entries) {
            validKeys.add(e.key());
            if(e.cells.length<3)shortAnswers.add(e.label());
            if(data.clue(e).trim().isEmpty())missing.add(e.label());
            if(data.reviewClues.contains(e.key()))reviews.add(e.label());
            String answer=data.answer(e);if(!answer.contains("?")) { String prior=seen.put(answer,e.label());if(prior!=null)repeats.add(prior+" / "+e.label()+": "+answer); }
            if(data.themeKeys.contains(e.key())) { r.themeEntries++;for(int cell:e.cells)themeCells.add(cell); }
        }
        for(String required:data.requiredThemeAnswers)if(required!=null&&!required.trim().isEmpty()&&!seen.containsKey(required.trim().toUpperCase(java.util.Locale.ROOT)))r.errors.add("The required theme answer "+required.trim()+" has not been placed in the grid.");
        String requiredRevealer=data.requiredRevealerAnswer.trim().toUpperCase(java.util.Locale.ROOT);
        if(!requiredRevealer.isEmpty()) {
            if(!seen.containsKey(requiredRevealer))r.errors.add("The required revealer "+requiredRevealer+" has not been placed in the grid.");
            else if(data.revealerKey.isEmpty())r.errors.add("Mark the entry containing "+requiredRevealer+" as the revealer.");
            else for(SubmissionData.Entry e:entries)if(e.key().equals(data.revealerKey)&&!data.answer(e).equals(requiredRevealer))r.errors.add("The marked revealer does not match the planned answer "+requiredRevealer+".");
        }
        r.themeSquares=themeCells.size();r.missingClues=missing.size();
        if(!shortAnswers.isEmpty())r.errors.add("Answers need at least three squares: "+brief(shortAnswers)+".");
        if(!missing.isEmpty())r.errors.add(missing.size()+" missing clue"+(missing.size()==1?"":"s")+": "+brief(missing)+".");
        if (!data.historicalClues.isEmpty()) r.errors.add("Replace historical clue wording before submission: " + String.join(", ",data.historicalClues) + ".");
        if(!reviews.isEmpty())r.errors.add("Review clues whose answers changed: "+brief(reviews)+".");
        if(!repeats.isEmpty())(publisher==Publisher.NYT?r.warnings:r.errors).add("Repeated answers: "+brief(repeats)+".");
        for(String key:data.themeKeys)if(!validKeys.contains(key))r.errors.add("A marked theme entry no longer exists: "+key+". Update the theme marks.");
        if(!data.revealerKey.isEmpty()&&!validKeys.contains(data.revealerKey))r.errors.add("The marked revealer no longer exists. Choose its current entry.");
        if(publisher!=Publisher.NYT&&!data.symmetric())r.warnings.add(data.leftRightSymmetric()?"The grid has left-right symmetry rather than rotational symmetry. Explain how the theme needs this layout.":"The grid is not rotationally symmetric. An exception needs a theme-related reason and editorial approval.");
        if(publisher!=Publisher.GENERAL&&data.author.trim().isEmpty())r.errors.add("Add the constructor’s name.");
        if(publisher!=Publisher.GENERAL&&data.email.trim().isEmpty())r.errors.add("Add a contact email address.");
        if(!data.email.trim().isEmpty()&&(!data.email.contains("@")||data.email.contains(" ")))r.warnings.add("Check the contact email address.");
        if(publisher==Publisher.WSJ && SubmissionData.newspaperSize(data.size)) {
            if(data.title.trim().isEmpty())r.errors.add("WSJ submissions need a title for either size.");
            if(data.address.trim().isEmpty())r.errors.add("WSJ asks for your mailing address.");
            if(data.phone.trim().isEmpty())r.errors.add("WSJ asks for your telephone number.");
            PublisherRules.Fit fit=PublisherRules.fit(publisher,data.size,data.themeless,r.words);
            if(fit==PublisherRules.Fit.OVER)r.errors.add(data.size==21?"WSJ’s 21 × 21 maximum is normally 140 words, with up to 144 in exceptional cases.":"WSJ’s 15 × 15 maximum is 78 words.");
            else if(fit==PublisherRules.Fit.EXCEPTION)r.warnings.add("WSJ normally limits 21 × 21 puzzles to 140 words; 141–144 need an editorial exception.");
            if(data.themeless)r.warnings.add("The WSJ specifications describe themed daily and weekend puzzles. Check with the editor before preparing a themeless submission.");
            if(r.rebusCells>0)r.warnings.add("WSJ uses rebuses very sparingly. Use PUZ to preserve them; the tab-delimited grid text does not encode rebuses.");
            r.information.add("Accepted regular-crossword formats: Across Lite PUZ or answer-grid text with tab-delimited clues. PDF output is a review copy.");
            r.information.add("Include your name, mailing address, email, and phone in the accompanying message.");
        } else if(publisher==Publisher.LAT && SubmissionData.newspaperSize(data.size)) {
            if(r.rebusCells>0&&!PublisherRules.rebusAllowed(publisher))r.errors.add("LAT’s linked guidelines require one letter per square. This rebus grid is incompatible with that profile.");
            int max=PublisherRules.words(publisher,data.size,data.themeless).usual;
            if(PublisherRules.fit(publisher,data.size,data.themeless,r.words)!=PublisherRules.Fit.FITS)r.errors.add("LAT’s "+(data.size==21?"21 × 21":data.themeless?"themeless 15 × 15":"themed 15 × 15")+" maximum is "+max+" words.");
            if(data.size==21&&data.title.trim().isEmpty())r.errors.add("Add a Sunday title that hints at the theme.");
            if(data.size==15&&!data.title.trim().isEmpty())r.information.add("LAT daily puzzles do not have titles. The project title can still identify your draft.");
            if(data.size==21&&data.themeless)r.warnings.add("LAT’s Sunday guidelines call for themed puzzles. Check with the editor about a themeless Sunday.");
            if(!data.themeless) {
                if(r.themeEntries==0)r.warnings.add("Mark the theme entries so the theme-entry and theme-square requirements can be checked.");
                else if(data.size==21) {
                    if(r.themeEntries<6)r.errors.add("LAT Sunday puzzles need at least six marked theme entries.");
                    if(r.themeSquares<84)r.errors.add("LAT Sunday puzzles need at least 84 theme squares; the marked entries cover "+r.themeSquares+".");
                } else {
                    if(r.themeSquares<45)r.errors.add("LAT daily themed puzzles need at least 45 theme squares; the marked entries cover "+r.themeSquares+".");
                    if(r.themeEntries<4)r.warnings.add("LAT prefers four or more daily theme entries; three 15-letter themers may be acceptable.");
                }
            }
            int blocksBelow=PublisherRules.preferredBlocksBelow(publisher,data.size,data.themeless);
            if(blocksBelow>0&&r.blocks>=blocksBelow)r.warnings.add(data.size==21?"LAT prefers well under 80 black squares for Sunday puzzles.":"LAT prefers fewer than 43 black squares for daily themed puzzles.");
            r.information.add("Send PUZ. LAT expressly asks constructors not to send PDFs or Word documents.");
            r.information.add("Send one puzzle per email and keep no more than three unanswered submissions with the editor. Original, unpublished work is required.");
            r.information.add("For a Sunday theme query, include the title, theme answers, and theme clues. Do not send an uninvited revision of a rejected puzzle.");
        } else if(publisher==Publisher.NYT && SubmissionData.newspaperSize(data.size)) {
            NytSubmission.check(data,r,entries);
        }
        if(r.rebusCells>0)r.information.add("PUZ stores full rebus values and circles. PDF uses a labeled rebus legend when the cell text cannot fit clearly.");
        if(!data.themeDescription.trim().isEmpty())r.information.add("The theme explanation is included in the editor cover text and editor PDF.");
        return r;
    }

    /** Ready-to-review accompanying text. Does not send messages or assert originality. */
    public static String coverText(SubmissionData data,Publisher publisher) {
        StringBuilder s=new StringBuilder();
        if(publisher!=Publisher.GENERAL)s.append("To: ").append(publisher.submissionAddress()).append('\n');
        s.append("Subject: ").append(suggestedSubject(data,publisher)).append("\n\n");
        line(s,"Title",data.title);line(s,"Constructor",data.author);line(s,"Email",data.email);line(s,"Phone",data.phone);line(s,"Mailing address",data.address);
        s.append('\n').append(data.size).append(" × ").append(data.size).append(data.themeless?" themeless":" themed").append(" crossword\n");
        if(!data.themeDescription.trim().isEmpty())s.append("\nTheme\n").append(data.themeDescription.trim()).append('\n');
        boolean first=true;
        for(SubmissionData.Entry e:data.entries())if(data.themeKeys.contains(e.key())||data.revealerKey.equals(e.key())) {
            if(first){s.append("\nTheme entries\n");first=false;}
            s.append(e.label()).append(": ").append(data.answerWithRebuses(e));if(data.revealerKey.equals(e.key()))s.append(" (revealer)");s.append("\n").append(data.clue(e)).append('\n');
        }
        if(!data.notes.trim().isEmpty())s.append("\nConstructor notes\n").append(data.notes.trim()).append('\n');
        if(publisher==Publisher.NYT)s.append("\nPreparation note: verify the current official NYT instructions before submitting.\n");
        return s.toString();
    }

    /** WSJ’s documented text format: grid then tab / number / tab / clue / tab / ANSWER. */
    public static String submissionText(SubmissionData data,Publisher publisher) {
        if(!data.complete())throw new IllegalArgumentException("Complete the answer grid before exporting submission text.");
        if(data.rebuses()>0)throw new IllegalArgumentException("Use PUZ for a rebus puzzle. Plain grid text cannot preserve multiple letters in one square.");
        StringBuilder s=new StringBuilder();
        if(!data.title.trim().isEmpty())s.append(data.title.trim()).append('\n');
        line(s,"Constructor",data.author);line(s,"Mailing address",data.address);line(s,"Email",data.email);line(s,"Phone",data.phone);s.append('\n');
        for(int row=0;row<data.size;row++){for(int col=0;col<data.size;col++){int i=row*data.size+col;s.append(data.block(i)?" ":data.token(i));}s.append('\n');}
        for(boolean across:new boolean[]{true,false}) {
            s.append('\n').append(across?"Across":"Down").append('\n');
            for(SubmissionData.Entry e:data.entries())if(e.across==across)s.append('\t').append(e.number).append('\t').append(oneLine(data.clue(e))).append('\t').append(data.answer(e)).append('\n');
        }
        return s.toString();
    }
    public static String suggestedSubject(SubmissionData data,Publisher publisher) {
        String topic=data.title.trim();if(topic.isEmpty()&&data.themeless)for(SubmissionData.Entry e:data.entries())if(e.across){topic=data.answerWithRebuses(e);break;}
        if(topic.isEmpty())topic=data.themeDescription.trim();if(topic.length()>80)topic=topic.substring(0,77)+"…";
        return data.size+"x"+data.size+" "+(data.themeless?"themeless":"themed")+" crossword"+(topic.isEmpty()?"":": "+oneLine(topic))+" (new submission)";
    }
    private static void line(StringBuilder s,String label,String text) { if(text!=null&&!text.trim().isEmpty())s.append(label).append(": ").append(text.trim()).append('\n'); }
    private static String oneLine(String value) { return value.replace('\r',' ').replace('\n',' ').replace('\t',' ').trim(); }
    private static String brief(List<String> list) { StringBuilder s=new StringBuilder();for(int i=0;i<Math.min(8,list.size());i++){if(i>0)s.append("; ");s.append(list.get(i));}if(list.size()>8)s.append("; and ").append(list.size()-8).append(" more");return s.toString(); }
}
