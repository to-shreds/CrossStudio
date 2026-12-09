# CLUES: dense All Clues, both clue views, automatic NYT references

Worktree `/home/user/wt/clues`, branch `wt/clues`. Read `00-common.md` first, then `docs/PLAN-1.1.md` section 7 (the opening paragraph, the "All Clues" bullet, the "NYT historical clues" bullet and the closing paragraph on verification), `docs/CLUES-AND-AI.md`, and `wip-1.1/README.md` section 4 item 5, which is your specification.

## Where the work stands

A helper before you was interrupted after about 50 minutes. Its work is on your branch (commit a172089, then a merge with the solver fixes): `ClueAppearance.java` (density preferences), `ReferenceLookup.java` (the lookup logic), `ReferencePanel.java`, rewritten `ClueListView.java`, `ClueEditorView.java` and `ReferenceTools.java`, 5 lines each in `MainActivity.java` and `SettingsScreen.java`. It compiles and the 11 model suites pass. The reference lookup has no host test yet. Nobody has reviewed any of it.

Start by reading and judging what is there against the plan. Keep what is sound, fix what is not.

## What to deliver

1. All Clues: Dense (the default), Normal and Roomy; Dense materially tighter than the 1.0 Compact; padding, row height and font size configurable; a density control inside the view; long text stays readable and editable; inline two-column Answer and Clue rows, filters, search, Across and Down, autosave, stale-clue guards, retained drafts, direct navigation and the remembered last view all preserved. Report the row height in dp for each density and the number of rows visible in a 412 x 915 dp viewport, with and without a 300 dp keyboard, next to the same numbers for the 1.0 Compact (computed from the code's own dimensions; say that it is computed, not measured on a screen).
2. Both clue views reachable from each other and directly.
3. Automatic NYT references in the single-clue view after a persistent opt-in that is off by default: up to five most used NYT-marked clues inline for the complete answer in view, the full history on demand, source and year, concise states for loading, unavailable and no results. One concise disclosure at the moment of opting in. The per-answer privacy sentence of 1.0 is removed and not replaced. Optionally, behind a separate opt-in, a compact reference line for the selected All Clues row only; never a bulk lookup of the grid. XWord Info access and the manual lookup stay.
4. The lookup is the HTTPS GET the 1.0 app already makes on demand, `https://crosshare.org/api/clues/<ANSWER>`, with only the answer in the URL and never clue text. Bounded least-recently-used cache, deduplication of identical requests, debounce while the user moves through answers, at most two requests in flight, stale responses discarded, nothing sent when opted out or for an incomplete answer, sensible behavior offline. If the cache persists, it can be cleared. Do not suggest the archive is complete or that a clue is original because nothing was found.
5. A host suite, `tests/ReferenceLookupTest.java`, with an injected clock and transport and no network: the exact URLs requested (the privacy check: the answer and nothing else), nothing requested when opted out, debounce, deduplication, the concurrency bound, cache bound and eviction, stale responses, errors and offline, parsing of a realistic response body including the NYT filter, the top-five order and the year. Add a suite for the density numbers if they are computed in pure Java.

## Coordination

- Preference keys live in the "studio" SharedPreferences and are read through `ClueAppearance`. Another helper (GRID) is building the Appearance settings screen and will offer the same clue settings there by key, reading your file as it is now. Do not rename the existing keys in `ClueAppearance.java`; if you must add keys, add them there, with their default, range and meaning in a comment, and name them in your notes.
- Yours: `ClueListView.java`, `ClueEditorView.java`, `ReferenceTools.java`, `ReferenceLookup.java`, `ReferencePanel.java`, `ClueAppearance.java`, new files and tests, the methods `showClues`, `showAllClues`, `saveClueListState` and `showClueWorkshop` in `MainActivity.java`, and a minimal block of rows in `SettingsScreen.java`.
- Not yours: the rest of `MainActivity.java` and `SettingsScreen.java`, `Puzzle.java`, `EngineController.java` (FOUNDATION is rewriting them now; in its model a kept answer no longer locks and clue drafts are flagged for review when the answer changes, which your views must keep showing), the Quality screen, `GridView.java`, the engine.

## Time

Aim to deliver within about two and a half hours.
