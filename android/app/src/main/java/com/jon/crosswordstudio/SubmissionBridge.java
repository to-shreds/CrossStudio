package com.jon.crosswordstudio;

/** Maps live construction state to an immutable-in-use export snapshot. */
public final class SubmissionBridge {
    public static SubmissionData fromPuzzle(Puzzle p) {
        SubmissionData d = new SubmissionData(p.size);
        d.targetDay=p.targetDay; d.difficulty=p.difficulty; d.fileSurname=p.fileSurname;
        d.title = p.title; d.author = p.author; d.copyright = p.copyright; d.notes = p.notes;
        d.address = p.address; d.email = p.email; d.phone = p.phone; d.themeDescription = p.themeDescription; d.themeless = p.themeless;
        for (Puzzle.ThemeWord theme : p.themeWords) { String answer = Puzzle.normalizeWord(theme.answer); if (!answer.isEmpty()) { d.requiredThemeAnswers.add(answer); if (theme.revealer) d.requiredRevealerAnswer = answer; } }
        for (int i = 0; i < p.manual.length; i++) { d.cells[i] = p.blocks[i] ? "." : p.displayedToken(i).trim(); d.circles[i] = p.circles[i]; }
        for (Puzzle.Entry e : p.entries()) {
            String key = (e.across ? "A" : "D") + e.number; Puzzle.Clue clue = p.clue(e);
            if (clue != null) { d.clues.put(key, clue.text); d.clueSources.put(key, clue.source); if (clue.historical()) d.historicalClues.add(key); if (p.clueNeedsReview(e)) d.reviewClues.add(key); }
            for (Puzzle.ThemeWord theme : p.themeWords) if (Puzzle.normalizeWord(theme.answer).equals(p.displayedWord(e))) {
                d.themeKeys.add(key); if (theme.revealer) d.revealerKey = key;
            }
        }
        return d;
    }
    public static Puzzle toPuzzle(SubmissionData d) {
        Puzzle p = new Puzzle(d.size); p.title = d.title; p.author = d.author; p.copyright = d.copyright; p.notes = d.notes;
        p.address = d.address; p.email = d.email; p.phone = d.phone; p.themeDescription = d.themeDescription; p.themeless = d.themeless;
        for (int i = 0; i < p.manual.length; i++) { p.blocks[i] = d.block(i); if (!p.blocks[i]) { p.setManualToken(i, d.token(i)); p.circles[i] = d.circles[i]; } }
        for (Puzzle.Entry e : p.entries()) {
            String key = (e.across ? "A" : "D") + e.number, text = d.clues.get(key);
            if (text != null) { p.setClue(e, text, p.displayedWord(e)); p.clue(e).source = d.clueSources.containsKey(key) ? d.clueSources.get(key) : ""; }
        }
        p.selectFirstOpen(); return p;
    }
    private SubmissionBridge() { }
}
