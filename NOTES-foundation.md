# NOTES-foundation (FOUNDATION helper, worktree /home/user/wt/locks, branch wt/locks)

Started: Wed Dec 9 13:36:58 UTC 2026 (`date -u`).

Assignment: `wip-1.1/briefs/01-foundation.md` with `00-common.md`. Specification: `docs/PLAN-1.1.md` sections 3, 4, 7 and `wip-1.1/README.md` section 3 (D1 to D15).

## State found at the start

- Branch head 994554f (merge of the coordinator's branch). `bash tooling/cloud_session.sh compile` failed with exactly the three errors the brief names (MainActivity.java lines 298 and 614: old `EngineController.submit` and `candidates` signatures).
- Stage 1 (f73031d) and the interrupted stage 2 (9591020) were on the branch.

## What is done, by stage

Stages 1 to 6 are written and compile; the stage 7 documents follow. See "Log" for the commands.

1. Every search goes through `FillRequest` (stage 1, stage 2, New fill, Deep search, alternatives, Improve fill, Improve around, Repair, the Words list, the theme workshop's current-grid search, Legacy / fast). Every request with a `policy` carries `"solver":2`. The app shows a proof's squares with `GridView.showTrouble` and the engine's short message (status row, state tile).
2. Two-stage background fill and the stage 2 proposal (`FillFlow`, `FillProposal`), explicit searches (New fill, Deep search), Keep word and Keep entire fill.
3. Lock interactions: padlock toggle (`PadlockButton`), long-press Lock answer and Unlock answer, confirmations ("Unlock 12 Across?") for typing, backspace, a Words replacement, Delete word, a block toggle and the rebus dialog; Undo and Redo of lock changes through `EditHistory`; saving, copying, history, export and import were already in the model (stage 1) and are tested. Theme placements lock by default (`ThemePlans`), an explicit unlock persists. The protect-typed and protect-themes settings are gone; "Locked answers" lists the locked and the lockable answers.
4. Construction controls: toolbar New fill, Undo, Redo, Zoom, Keys (Puzzles is in the menu, "Saved puzzles"); entry row Words, Clues, Keep word, Delete word, padlock. A tap on the delete key deletes one letter; a long press deletes the selected answer once and consumes the press. Delete word is the same operation, one Undo step, declines the word for the session.
5. Curated: per-puzzle spinner "Vocabulary, this puzzle" in Settings (Curated, Familiar, Clean, Broader), inherited by new puzzles, fresh-install default in `Puzzle.DEFAULT_PROFILE`. `tooling/prepare_assets.py` copies the two Curated files.
6. Status row (fixed height, three tappable tiles and the Repair button) and Deep search with Stop.
7. Documents: AGENTS.md (locked tokens) and the Help text.

## New and changed files (app sources under android/app/src/main/java/com/jon/crosswordstudio/)

- New, pure Java: `FillFlow.java` (what each engine answer does), `FillProposal.java` (a checked fill that is offered, with its change list and stale check), `FillReport.java` (my one small reader of the engine's policy report for the status row), `ThemePlans.java` (applying theme plans under the lock model).
- New view: `PadlockButton.java` (drawn padlock, closed and solid when locked).
- Rewritten: `FillRequest.java`. Changed: `MainActivity.java`, `Puzzle.java` (`lockedCell` computed per square, `deletable`, `deleteWord` keeps an entered rebus), `SettingsScreen.java`, `ThemePlannerView.java`.
- Tests: `tests/LockModelTest.java` (extended), see Log.

## Decisions (each one for the coordinator to confirm)

1. Background fill settles first. The 1.1 search does not take the hint fill as its incumbent, so a plain search could replace a good fill on screen with a worse first fill. Stage 1 therefore always sends `settle:true`. A settled answer keeps the fill on screen. If it meets the requirements, nothing else runs. If it misses one, the same request goes out again without settle and a fill it finds replaces the screen only when `FillReport.beats` says it ranks higher (same order as the engine's `policyBetter`).
2. A state that was searched to the end, or that the constructor chose (Apply, Keep entire fill, a theme plan, Improve closing, Stop of a Deep search that applied a fill), is only settled again and not searched again (`restKey` in MainActivity is `FillRequest.key` of the stage 1 command). Without this, returning from Settings or applying a proposal would start the same search again and could offer the same proposal again.
3. Stage 2 runs when stage 1 ended without a qualifying fill (none, or one that misses a requirement) and at least one entered letter is not locked (`FillRequest.needsStage2`). A stage 2 fill that would replace an entered letter becomes a `FillProposal`. It is offered only when nothing is on screen, or when it clearly beats the fill on screen in terms that do not depend on which letters the request held (qualifies, missing letters, clear repeats; `FillReport.clearlyBeats`). The objective is not compared across the two stages because it counts automatic answers only.
4. A stage 2 fill that keeps every entered letter is shown directly (it is a fill stage 1 could have shown; nothing entered changes).
5. When stage 2 proves that no fill exists with only the locks held, its diagnostics replace the status (the wording "locked letters" is then exactly true). In stage 1 the engine's "locked letters" is shown as "entered letters" (`FillRequest.message`), and a `locked_repeat` requirement diagnostic uses the engine's text only when two answers of a family are locked in the puzzle itself.
6. New fill: `reroll`, locks only. Nothing on screen changes until a checked fill arrives; the first one takes one Undo step and later improvements of the same search join that step. When nothing is found: "No other fill found." or the engine's proof message.
7. Deep search: the first request carries `settle:true` as a probe, so the fill on screen is measured with only the locks held; the search then runs without settle and a fill is applied only when it beats that measurement. Elapsed time is in the state tile ("Deep 1:05", "of 3:00"). While Deep runs the Repair button is "Stop" (fixed row, no new control). The first applied fill takes one Undo step.
8. Alternatives: a search of its own (`FillRequest.Kind.ALTERNATIVES`, locks only, never applied by itself) with a small progress dialog (Cancel, Show), then the checked fills are listed as `FillProposal`s against the grid on screen. Legacy / fast keeps only its best fill, so the menu item points to Improve fill there.
9. Delete word keeps an entered rebus square (PLAN section 7, "preserve rebuses"; a rebus is geometry and is hard in every search). This changes the stage 1 helper's `deleteWord` and one assertion of `LockModelTest`, on purpose, with a comment there.
10. Entered rebus squares are hard in every search (`Puzzle.hardCells`), kept from the earlier helper: no search can create or resize a rebus.
11. The Settings row "Highlight Repair when fill is stuck" is removed: it only added prose to the old status line. The stored preference is left alone and ignored. The Repair button still changes when the fill is stuck or impossible.
12. The vocabulary dialog is replaced by the per-puzzle spinner in Settings ("Vocabulary, this puzzle"). `SettingsScreen.Host.wordlist()` is gone.
13. Status row symbols: ✓ met, × (U+00D7) a required item fails or a proof of no fill, ! caution (Prefer not met, grid or engine problem), ? unknown or to review, · nothing to report. Pangram tile: "✓ 26/26", "× 23/26", missing letters on the caption line while five or fewer. Repeats tile: "✓ 0", "× 2", caption "? 3 to review". Each tile and the Repair button are separately tappable and have content descriptions.
14. Keep entire fill on a fill that misses a requirement names what it misses and records the waiver (PLAN section 4, explicit waiver), as before, now from `FillReport`.
15. Theme plans (`ThemePlans.apply`): the current-grid search holds only the locks, so applying a plan may replace entered letters; the theme answers become entered letters and each placement is recorded and locked by default. Generated layouts opened without a fill record their placements with `ThemePlans.place`.

## Edits outside my own files

- `engine/src/adapter.js`, `candidates` op: an optional `cells` argument (the letters to match, same layout) so the Words list can match locks only for a locked answer. Made by the earlier helper on this branch (commit 9591020), kept. It is outside the `settle` path the brief gives me.
- `SettingsScreen.java` (CLUES also adds rows): the vocabulary action row became the per-puzzle spinner; "Highlight Repair when fill is stuck" removed; section title "Repair and locks"; two sentences that became false removed or corrected; `Host.wordlist()` removed.
- `ThemePlannerView.java` (one QUALITY statement there, untouched): `Host.openLayout(int size, boolean[] blocks, String[] tokens, int[][] placed)`, the current-grid request through `FillRequest.themeLayout`, the scope label and the hint text.
- `tooling/prepare_assets.py`: the two Curated lines the brief names.
- `AGENTS.md`: the one statement about manually fixed tokens.
- Not touched: `GridView.java`, `LayoutPicker.java`, `LayoutFilter.java`, `QualityScreen.java`, `PolicyText.java`, `ClueListView.java`, `ClueEditorView.java`, `ReferenceTools.java`, and in MainActivity `showLayouts`, `fromTemplate`, `showQuality`, `showClues`, `showAllClues`, `saveClueListState`, `showClueWorkshop`.

## For the other helpers and the coordinator

- `showQuality()` (QUALITY) still sends its review request with a policy and without `"solver":2`; harmless for a review, noted only.
- `showClueWorkshop`'s `onKeepAnswer` (CLUES) uses `setManualToken`, so it records no `acceptedWords`. `Puzzle.keep(entry)` does both.
- `PolicyText.summaryLine(JSONObject, String)` (QUALITY) is still called for the rows of alternatives and improvements.
- Names other work may rely on: `Puzzle.lockedCell(int)`, `locked(Entry)`, `lockedTokens()`, `hardCells()`, `hints()`, `shownCells()`, `deletable(Entry)`, `FillRequest.Kind`, `FillReport` (fields `qualifies, covered, counts, missing, strict, advisory, allowed`), `FillProposal`, `FillFlow.Mode`.
- ProjectStatus and `HANDOFF.md`: not updated by me. The helper rules forbid editing them; the coordinator does this.

## Log

(commands and results are added below as they are run)

- 14:16 UTC. `bash tooling/cloud_session.sh compile`: "Compiled 52 sources." `python3 tests/run_java.py`: all twelve suites pass (PuzzleTest 40 checks, ProjectFormatTest 32, Phase2RoundTripTest 446, AuthoringUndoTest 40, ClueAiTest 44, HistoryTest 89, RatingsTest 44, RepairTest 742, LockModelTest 1842, FillSettingsTest 58, PolicyTextTest 8, OnePointZeroTest 6960). One assertion of LockModelTest changed on purpose (Delete word keeps an entered rebus square), with a comment.

## Open questions

(none that block; see Decisions)
