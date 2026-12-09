# FOUNDATION: the lock model in the app, one request builder for every search, the construction controls

Worktree `/home/user/wt/locks`, branch `wt/locks`. Read `00-common.md` first, then `docs/PLAN-1.1.md` sections 3, 4 (the parts about profiles, intensity and Deep) and 7 (the main grid bullet), `HANDOFF.md` sections "Controlling owner clarification: locks, theme answers and expendable ordinary fill" and "Additional owner construction and quality-screen requirements", and `wip-1.1/README.md` section 3 (decisions D1 to D15 and the two extra items) and section 4 item 7. Those decisions are your specification. This file says where the work stands and what changed since they were written.

## Where the work stands

A helper before you was interrupted after about 50 minutes. Its work is on your branch:

- f73031d, stage 1: the lock data model in `Puzzle.java`, migration, `RepairPlan`, `ProjectStore`, `EditHistory`, `tests/LockModelTest.java` (1,826 assertions) and 1.0-format fixtures under `tests/fixtures/lock-migration/`. It compiled and all 12 model suites passed. Nobody has reviewed it.
- 9591020, stage 2, interrupted mid-edit: `FillRequest.java` (one builder for every search), changes in `EngineController`, `FillSettings`, `WordRatings`, the `settle` path for solver 2 in `engine/src/adapter.js` with `engine/tests/settle.test.mjs`. It does not compile: three errors in `MainActivity.java` (lines 298 and 614), which still calls the old `EngineController.submit` and `candidates` signatures.
- b9ed160 merges the branch with the solver fixes (S1 to S3). Run `git log --oneline -8` and `git diff 09c349e HEAD --stat -- . ':!wip-1.1'` to see it all.

Start by reading and judging what is there. Do not assume it is right: check stage 1 against D1 to D8 and the plan, fix what you find, then go on. Keep what is sound.

## Order of work (commit at each stage; compile and `python3 tests/run_java.py` must pass at each)

1. Finish stage 2: every search goes through `FillRequest` (background stage 1 and stage 2, New fill, Improve fill, Improve around, Repair, alternatives, candidates for the Words list, the theme workshop's current-grid search, Legacy / fast). Every request with a `policy` carries `"solver":2` (D9). `settle:true` works for solver 2 (the engine test passes). The app shows `exhaustive_contradiction` squares with `GridView.showTrouble` and the engine's short message.
2. Two-stage background fill and the stage 2 proposal (D2), explicit searches (D3), Keep word and Keep entire fill (D4).
3. Lock interactions (D5): padlock toggle, long-press Lock and Unlock, confirmations when an edit would break a lock, Undo and Redo of lock changes, saving, copying, history, export and import. Theme placements lock by default and an explicit unlock persists (D6). Migration (D7). Remove the protect-typed and protect-themes settings; "Protected answers" becomes the list of locked and lockable answers (D8).
4. Construction controls (D12): top toolbar New fill, Undo, Redo, Zoom, Keys (Puzzles moves to the menu); entry row Words, Clues, Keep word, Delete word, padlock. Tap backspace deletes one letter; long press clears the selected answer exactly once and consumes the tap; Delete word is the same operation with one Undo. A deleted answer is declined for this puzzle for the session (transient, undoable, sent through `banned`, visible and removable in the "This puzzle only" dialog, distinct from "Leave out of this puzzle" and from ratings).
5. Curated in the app (D10): a real choice in Settings and per puzzle, honoured by every request; existing puzzles keep their profile; an explicit Clean choice survives the upgrade; the fresh-install default sits in one constant (Curated for now); `EngineController` loads `data/curated-rules.txt` and the quality inputs the way `engine/tests/curated.test.mjs` does; `tooling/prepare_assets.py` copies `data/curated-rules.txt` (as `curated-rules.txt`) and `data/CURATED_NOTICE.md` (as `licenses/CURATED_NOTICE.md`): add those two lines directly after the `score-corrections.txt` line. Leave `tooling/verify_apk.py` and `tooling/apk-validation.json` alone; the coordinator pins the final files when the engine is frozen.
6. Status row (D13) and Deep search (D11). The Pangram and Repeats indicators need the report of the fill on screen. Write a small pure Java reader of your own for the few numbers the row needs (letters covered, missing letters, strict families, advisory families, the members of each family with number and direction) and keep it in one new file; another helper is building the full report reader for the Puzzle Quality screen, and the coordinator joins the two afterwards.
7. Documents (D15): AGENTS.md narrowly, and the Help statements that become false. Then `bash tooling/cloud_session.sh check`.

If time runs short, stop after a finished stage rather than in the middle of one, and say exactly which stages are done.

## Changes since the earlier assignment

- `GridView.java` now belongs to another helper (GRID), who draws the lock markers from the puzzle itself and adds repeat highlights and colors from settings. Do not edit `GridView.java`. Keep the names and meaning of `Puzzle.lockedCell(int)`, `Puzzle.locked(Entry)` and `Puzzle.lockedTokens()`, which that helper's drawing code calls, and keep calling the grid through `bind`, `showTrouble` and `showProtected` as today. D14 is therefore not yours.
- `LayoutPicker.java`, `LayoutFilter.java` and the methods `showLayouts` and `fromTemplate` in `MainActivity.java` belong to another helper (GALLERY). `openNewPuzzle` stays yours.
- `QualityScreen.java`, `PolicyText.java`, `tests/PolicyTextTest.java`, the `showQuality()` method in `MainActivity.java` and the one statement in `ThemePlannerView.java` that reads `policy.optJSONObject("duplication")` belong to QUALITY. `ClueListView.java`, `ClueEditorView.java`, `ReferenceTools.java` and the methods `showClues`, `showAllClues`, `saveClueListState` and `showClueWorkshop` belong to CLUES, who also adds a few rows to `SettingsScreen.java`. Leave those alone; if one of them stops compiling because of a model change of yours, make the smallest edit that compiles and list it.
- In the engine you own only the `settle` path inside `startFill2` (`engine/src/adapter.js`) and `engine/tests/settle.test.mjs`. Other helpers are changing the rest of the engine: required words, vocabulary profiles and diagnostics, the repeat classifier, the search itself. Read diagnostics tolerantly (for an `exhaustive_contradiction` use the top-level `cells`, `area`, `required`, `number`, `direction` and `message`; do not depend on `detail`).
- `MainActivity.java` still reads the old repeat report in `policyLine`, `unmetRequirements` and `waiveUnmet` (`duplication.strictConflicts`, `satisfied`). The report no longer has `intentional`; read the family contract through your one reader.
- The Required Words screen is not part of this wave. Do not build it, and do not make it harder: required-word membership will be a per-puzzle list, separate from locks.

## Tests

`tests/LockModelTest.java` at both sizes, as section 4 item 7 lists: the request content of every search path, identical treatment of typed, kept and suggested letters (no origin-based term anywhere), exact lock tokens with rebus, shared crossings, conflicting locks, incomplete answers not lockable, Undo and Redo, theme defaults and an explicit unlock surviving reload, missing-theme data, migration from real 1.0-format JSON, save, copy, history, export and import round trips, applying a fill, stale proposals, Delete word with locked crossings and declined words, Keep never locking, clue drafts flagged for review, profile round trip and inheritance, engine options per profile and intensity. Existing tests change only where behavior changed on purpose, each with a comment.

Put as much logic as you can in pure Java classes the suites can call (as `FillRequest` does), because views cannot run here.

## Time

Aim to deliver within about four hours. Record what you could only reason about and not run (anything that needs a device).
