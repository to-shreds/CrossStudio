# Crossword Studio 1.1.1

Android 10 or newer, ARM64 and x86_64. Package com.jon.crosswordstudio, version code 8. Install the signed APK over 1.1.0 and choose Update.

- **Fill missing** completes the blank squares and keeps the visible letters, including surviving gray suggestions. A failed search leaves the draft in place. New fill can still replace unlocked entries. Undo restores the earlier draft.
- **Keep word** accepts the answer and advances one entry in the current direction. Undo restores the previous selection and letters.
- **Editorial vocabulary** requires stronger evidence for a whole phrase and tighter recognition evidence for Curated words. The reported unwanted answers are excluded from automatic suggestions in all four profiles. Deliberate manual answers, locks and required answers remain available. Personal ratings and existing profile choices carry over.
- **Button layout** offers Classic, Compact, Construction, Word Review, Clue Editing, Bottom Controls, Top Controls and Expanded. Each preview renders the current puzzle with the same controls as the real grid. Save named custom arrangements, set a global default or override it for one puzzle.
- **Settings** opens with ten collapsed sections. Show inherited puzzle settings reveals local overrides. Explicit choices remain visible even when they match the global value.
- **Historical clues** show Crosshare's estimated Mon to Sat difficulty with use count, last-seen year and NYT mark. Full history supports weekday filtering and sorting.
- **Autoclue** previews NYT-marked historical clues from references opened in the current session. Choose Balanced, Most used, Least used or Random matching, with optional nearest difficulty. Existing drafts are preserved by default. New clue rerolls one answer. Historical provenance survives saving and Undo/Redo. Submission preflight flags copied wording.

## Verification and limits

Matched Advanced Curated runs completed 3 of 8 layouts versus 8 of 8 in 1.1.0. Two new fills met both pangram and repeat requirements versus seven previously. Independent validation found zero invalid completions. Short abbreviations and some unusual entries remain. Six gallery layouts per stricter profile currently have checked starters. The other layouts remain available through Show all. [Editorial comparison](../tests/evidence/1.1.1/EDITORIAL.md)

Known-solvable retained corners, one-square repairs and strictly better local replacements were applied and undone on both grid sizes. The scoped tests checked locks and the squares outside each permitted region. Bounded searches can still return no suitable proposal on a particular puzzle. The historical cold 21-square rebus benchmark can exhaust its allowance. [Verification record](VERIFICATION.md)

Autoclue makes zero network requests. Open Clue history for individual complete answers to build the in-memory reference cache. Permission for automated whole-puzzle requests to Crosshare could not be verified. Applied clues remain in the saved puzzle after restart. The archive gives an estimate across appearances and provides no Sunday bucket.
