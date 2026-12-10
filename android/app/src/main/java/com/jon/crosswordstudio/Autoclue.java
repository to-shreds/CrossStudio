package com.jon.crosswordstudio;

import java.util.*;

/** Local historical-clue drafting. Cache access is injected and cannot dispatch a network request. */
final class Autoclue {
    enum Mode { BALANCED, MOST, LEAST, RANDOM }
    enum Scope { EMPTY, GENERATED, ALL }
    interface Cache { List<ReferenceTools.ClueRow> rows(String answer); }
    static final String[] DAYS={"Mon","Tue","Wed","Thur","Fri","Sat"};
    static int target(String s) {
        if (s == null) return -1;
        for (int i=0;i<DAYS.length;i++) if (s.toLowerCase(Locale.ROOT).startsWith(DAYS[i].substring(0,3).toLowerCase(Locale.ROOT))) return i;
        return -1;
    }
    static final class Pick {
        final String key, label, answer;
        final ReferenceTools.ClueRow row;
        Pick(Puzzle.Entry e,String answer,ReferenceTools.ClueRow row) { this.key=e.key(); this.label=e.label(); this.answer=answer; this.row=row; }
    }
    static final class Draft {
        final String id;
        final String[] cells;
        final Map<String,Puzzle.Clue> saved=new LinkedHashMap<>();
        final List<Puzzle.Entry> entries;
        final List<Pick> picks=new ArrayList<>();
        final Set<String> used=new HashSet<>();
        final Map<String,List<ReferenceTools.ClueRow>> seen=new HashMap<>();
        final Mode mode; final int target; final boolean fallback, replaceReviewed, single; final Scope scope;
        final Random random;
        final Puzzle snapshot;
        int index, exact, nearby, unavailable, preserved, incomplete, notFetched, sourceFailures;
        boolean cancelled, applied, lookupPaused;
        int keptAfterMiss;
        Draft(Puzzle p, String only, int target, Mode mode, boolean fallback, Scope scope, boolean replaceReviewed, Random random) {
            if(target<0 || target>=DAYS.length) throw new IllegalArgumentException("Select Mon through Sat");
            this.target=target; this.mode=mode; this.fallback=fallback; this.scope=scope; this.replaceReviewed=replaceReviewed; this.random=random; this.single=only!=null;
            id=p.id; snapshot=p.copy(); cells=p.shownCells(); entries=new ArrayList<>();
            for (Map.Entry<String,Puzzle.Clue> e:p.clues.entrySet()) {
                saved.put(e.getKey(),e.getValue().copy());
                String text=ReferenceTools.normalizedWording(e.getValue().text); if(!text.isEmpty()) rememberWording(used,text);
            }
            for(Puzzle.Entry e:snapshot.entries()) if(only==null||only.equals(e.key())) entries.add(e);
        }
        void cancel() { cancelled=true; }
        boolean matches(Puzzle p) {
            if(cancelled || applied || !id.equals(p.id) || !Arrays.equals(cells,p.shownCells()) || !Arrays.equals(snapshot.manual,p.manual) || !Arrays.equals(snapshot.lockedTokens(),p.lockedTokens()) || !snapshot.entryLocks.equals(p.entryLocks) || saved.size()!=p.clues.size()) return false;
            for(Map.Entry<String,Puzzle.Clue> e:saved.entrySet()) if(!Puzzle.Clue.same(e.getValue(),p.clues.get(e.getKey()))) return false;
            return true;
        }
        private boolean keeps(Puzzle.Entry entry) {
            Puzzle.Clue prior=snapshot.clue(entry);
            if (prior==null || prior.text.trim().isEmpty()) return false;
            if (snapshot.clueNeedsReview(entry) && !replaceReviewed) return true;
            return scope==Scope.EMPTY || scope==Scope.GENERATED && !prior.autoclued();
        }
        String nextAnswer() {
            if(cancelled || index>=entries.size()) return null;
            Puzzle.Entry entry=entries.get(index);
            String answer=snapshot.displayedWord(entry);
            return ReferenceLookup.valid(answer) && !keeps(entry) ? answer : null;
        }
        Set<String> neededAnswers() {
            Set<String> answers=new LinkedHashSet<>();
            for(Puzzle.Entry entry:entries) {
                String answer=snapshot.displayedWord(entry);
                if(ReferenceLookup.valid(answer) && !keeps(entry)) answers.add(answer);
            }
            return answers;
        }
        boolean step(Cache cache) {
            if(cancelled || index>=entries.size()) return false;
            Puzzle.Entry entry=entries.get(index++); String answer=snapshot.displayedWord(entry);
            if(!ReferenceLookup.valid(answer)) {
                incomplete++;
                if (hasWording(entry)) keptAfterMiss++;
            }
            else if(keeps(entry)) preserved++;
            else {
                if(!seen.containsKey(answer)) seen.put(answer,cache.rows(answer));
                List<ReferenceTools.ClueRow> rows=seen.get(answer);
                ReferenceTools.ClueRow row=rows==null ? null : choose(rows,answer,target,mode,fallback,used,random);
                if(row==null) {
                    unavailable++;
                    if (hasWording(entry)) keptAfterMiss++;
                    if(rows==null) notFetched++;
                } else {
                    rememberWording(used,ReferenceTools.normalizedWording(row.text)); picks.add(new Pick(entry,answer,row));
                    if(row.day()==target) exact++; else nearby++;
                }
            }
            return index<entries.size();
        }
        private boolean hasWording(Puzzle.Entry entry) {
            Puzzle.Clue clue=snapshot.clue(entry);
            return clue!=null && !clue.text.trim().isEmpty();
        }
        String counts() {
            return exact+" exact · "+nearby+" nearest · "+(preserved+keptAfterMiss)+" preserved · "
                +(unavailable-sourceFailures+incomplete)+" unavailable · "+sourceFailures+" failed";
        }
        boolean apply(Puzzle p,EditHistory edits) {
            if(index!=entries.size() || picks.isEmpty() || !matches(p)) return false;
            Map<String,Puzzle.Clue> before=new LinkedHashMap<>(), after=new LinkedHashMap<>();
            for(Pick pick:picks) {
                Puzzle.Clue old=p.clues.get(pick.key);
                before.put(pick.key,old==null?null:old.copy());
                Puzzle.Clue clue=new Puzzle.Clue(pick.row.text,pick.answer);
                clue.source=old==null?"":old.source;
                clue.historyText=pick.row.text; clue.historyDay=pick.row.day(); clue.historyYear=pick.row.year;
                clue.historyUses=pick.row.uses;
                after.put(pick.key,clue);
            }
            edits.rememberClues(before,after); p.clues.putAll(after); applied=true; return true;
        }
    }
    private static String wordingKey(String normal) {
        return normal.replaceFirst("^(?:the|a|an) +","");
    }
    private static void rememberWording(Set<String> used,String normal) { used.add(normal); used.add(wordingKey(normal)); }
    private static final java.util.regex.Pattern CONTEXT=java.util.regex.Pattern.compile(
        "\\b(?:\\d+[- ]?(?:across|down)|(?:see|with) (?:the )?\\d+|this puzzle|circled (?:letters|squares)|shaded (?:letters|squares)|theme (?:entries|answers)|previous clue|next clue|puzzle.s theme)\\b",
        java.util.regex.Pattern.CASE_INSENSITIVE);
    static ReferenceTools.ClueRow choose(List<ReferenceTools.ClueRow> rows,String answer,int target,Mode mode,boolean fallback,Set<String> used,Random rng) {
        List<ReferenceTools.ClueRow> pool=new ArrayList<>();
        Set<String> wording=new HashSet<>(); int nearest=Integer.MAX_VALUE;
        for(ReferenceTools.ClueRow r:rows) {
            if(r==null || !r.nyt || r.day()<0 || r.text.trim().isEmpty() || CONTEXT.matcher(r.text).find()) continue;
            String norm=ReferenceTools.normalizedWording(r.text);
            if(norm.isEmpty() || used.contains(norm) || used.contains(wordingKey(norm))) continue;
            String letters=norm.replace(" ","").toUpperCase(Locale.ROOT);
            if((answer.length()>=4 && letters.contains(answer)) || Arrays.asList(norm.toUpperCase(Locale.ROOT).split(" ")).contains(answer)) continue;
            int distance=Math.abs(r.day()-target);
            if(distance>nearest || distance!=0 && !fallback) continue;
            if(distance<nearest) { nearest=distance; pool.clear(); wording.clear(); }
            if (wording.add(norm)) pool.add(r);
        }
        if(pool.isEmpty()) return null;
        Collections.shuffle(pool,rng);
        if(mode==Mode.RANDOM) return pool.get(0);
        if(mode==Mode.MOST || mode==Mode.LEAST) {
            pool.sort((a,b)->mode==Mode.MOST?Integer.compare(b.uses,a.uses):Integer.compare(a.uses,b.uses));
            return pool.get(0);
        }
        pool.sort(Comparator.comparingDouble(r->Math.abs(r.average()-target)));
        double best=Math.abs(pool.get(0).average()-target), total=0;
        ReferenceTools.ClueRow pick=pool.get(0);
        for(ReferenceTools.ClueRow r:pool) {
            double gap=Math.abs(r.average()-target)-best;
            if(gap>0.25) break;
            double weight=(1-gap)/(1+0.12*Math.log1p(r.uses));
            total+=weight; if(rng.nextDouble()*total<weight) pick=r;
        }
        return pick;
    }
}
