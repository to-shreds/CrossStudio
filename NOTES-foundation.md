# NOTES-foundation (FOUNDATION helper, worktree /home/user/wt/locks, branch wt/locks)

Started: Wed Dec 9 13:36:58 UTC 2026 (`date -u`).

Assignment: `wip-1.1/briefs/01-foundation.md` with `00-common.md`. Specification: `docs/PLAN-1.1.md` sections 3, 4, 7 and `wip-1.1/README.md` section 3 (D1 to D15).

## State found at the start

- Branch head 994554f (merge of the coordinator's branch). `bash tooling/cloud_session.sh compile` failed with exactly the three errors the brief names (MainActivity.java lines 298 and 614: old `EngineController.submit` and `candidates` signatures).
- Stage 1 (f73031d) and the interrupted stage 2 (9591020) were on the branch.

## What is done, by stage

All seven stages are written, compile and pass the host suites. Nothing was seen on a device or emulator (there is none here); see "Not verified".

1. Every search goes through `FillRequest` (stage 1, stage 2, New fill, Deep search, alternatives, Improve fill, Improve around, Repair, the Words list, the theme workshop's current-grid search, Legacy / fast). Every request with a `policy` carries `"solver":2`. The app shows a proof's squares with `GridView.showTrouble` and the engine's short message (status row, state tile). `engine/tests/settle.test.mjs` passes (7 of 7).
2. Two-stage background fill and the stage 2 proposal (`FillFlow`, `FillProposal`), explicit searches (New fill, Deep search), Keep word and Keep entire fill.
3. Lock interactions: padlock toggle (`PadlockButton`), long-press Lock answer and Unlock answer, confirmations ("Unlock 12 Across?") for typing, backspace, a Words replacement, Delete word, a block toggle and the rebus dialog; Undo and Redo of lock changes through `EditHistory`; saving, copying, history, export and import were already in the model (stage 1) and are tested. Theme placements lock by default (`ThemePlans`), an explicit unlock persists. The protect-typed and protect-themes settings are gone; "Locked answers" lists the locked and the lockable answers.
4. Construction controls: toolbar New fill, Undo, Redo, Zoom, Keys (Puzzles is in the menu, "Saved puzzles"); entry row Words, Clues, Keep word, Delete word, padlock. A tap on the delete key deletes one letter; a long press deletes the selected answer once and consumes the press. Delete word is the same operation, one Undo step, declines the word for the session (sent as `banned`, listed and removable under "This puzzle only", not saved).
5. Curated: per-puzzle spinner "Vocabulary, this puzzle" in Settings (Curated, Familiar, Clean, Broader), inherited by new puzzles, fresh-install default in `Puzzle.DEFAULT_PROFILE`. `tooling/prepare_assets.py` copies the two Curated files.
6. Status row (fixed height, three tappable tiles and the Repair button) and Deep search with Stop.
7. Documents: AGENTS.md (locked tokens), the Help text and one credits paragraph for the Curated vocabulary.

## New and changed files (app sources under android/app/src/main/java/com/jon/crosswordstudio/)

- New, pure Java: `FillFlow.java` (which request goes out and what each engine answer does: `background`, `explicit`, `follow`, `receive`, `choose`, `rested`, `reset`), `FillProposal.java` (a checked fill that is offered, with its change list and stale check), `FillReport.java` (my one small reader of the engine's policy report for the status row), `ThemePlans.java` (applying theme plans under the lock model).
- New view: `PadlockButton.java` (drawn padlock, closed and solid when locked).
- Rewritten: `FillRequest.java`. Changed: `MainActivity.java`, `Puzzle.java` (`lockedCell` computed per square, `deletable`, `deleteWord` keeps an entered rebus), `SettingsScreen.java`, `ThemePlannerView.java`.
- Tests: `tests/LockModelTest.java` (extended), `tests/FillFlowTest.java` (new suite, in the `tests/run_java.py` list), `tests/EngineFlowCheck.java` (live harness, not in any check script), `tests/fixtures/fill-flow/exchange-15.json` (a recorded exchange with the real engine).

## Decisions (each one for the coordinator to confirm)

1. Background fill settles first. The 1.1 search does not take the hint fill as its incumbent, so a plain search could replace a good fill on screen with a worse first fill. Stage 1 therefore always sends `settle:true`. A settled answer keeps the fill on screen. If it meets the requirements, nothing else runs. If it misses one, the same request goes out again without settle and a fill it finds replaces the screen only when `FillReport.beats` says it ranks higher (same order as the engine's `policyBetter`).
2. A state that was searched to the end, or that the constructor chose (Apply, Keep entire fill, a theme plan, Improve closing, Stop of a Deep search that applied a fill), is only settled again and not searched again. The flow remembers two things: `restKey` (`FillRequest.key` of the stage 1 command: grid, letters, hints, options) and `restHard` (the hard squares, which are the scope of stage 2). Same letters and options but changed locks: stage 1 is not searched again and stage 2 runs directly; with every entered letter locked nothing runs. Without this, returning from Settings or applying a proposal would start the same search again and could offer the same proposal again.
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
15. Theme plans (`ThemePlans.apply`): the current-grid search holds only the locks, so applying a plan may replace entered letters; the theme answers become entered letters and each placement is recorded and locked by default. Generated layouts opened without a fill record their placements with `ThemePlans.place`. `apply` checks the whole plan before it changes anything, and refuses a plan whose own fill does not hold the letters the plan fixed.
16. The request orchestration lives in `FillFlow`, not in the activity (`MainActivity` only sends what the flow returns), so the host suites and the live harness run the same code as the screen.
17. Each later improvement of one New fill or Deep search is applied to the letters as they were before that search (`FillFlow.origin`), so the result is that of the best fill alone: an entered letter that an earlier fill of the same search replaced is entered again when the better fill agrees with it. Found when the thinned recording replayed differently from the live run; without it the entered letters depended on which intermediate fills happened to be shown.
18. The report on the status row never outlives its fill (`FillFlow.shownFor`): after Undo, an applied proposal or a new puzzle the Pangram and Repeats tiles fall back to plain letter counts until the engine reports on the fill that is on screen.
19. Keep word (button and long-press action) is offered only for an answer that still has a suggested letter and is not locked; on a fully entered answer it would only add an empty Undo step.
20. Credits: one paragraph "CURATED VOCABULARY" was added to About / credits (the notice file itself is copied by `prepare_assets.py`). AGENTS.md line 15 ("fixed and suggested state") was left as it is.
21. The state on the status row has three lengths (`FillFlow.label(int)`: "? No fill yet", "? No fill", "?") and the row shows the longest that fits the state tile, fitted again whenever the tile's width changes, so the state is shortened and never cut off on a narrow screen or with a large font. The row's height is fixed for a given font size setting (`max(58, 44 x font scale)` dp) and does not change with the status.

## Edits outside my own files

- `engine/src/adapter.js`, `candidates` op: an optional `cells` argument (the letters to match, same layout) so the Words list can match locks only for a locked answer. Made by the earlier helper on this branch (commit 9591020), kept. It is outside the `settle` path the brief gives me. Covered by `engine/tests/settle.test.mjs` ("candidates can match letters supplied by the app instead of the running search").
- `SettingsScreen.java` (CLUES also adds rows): the vocabulary action row became the per-puzzle spinner; "Highlight Repair when fill is stuck" removed; section title "Repair and locks"; "Protected answers in this puzzle" became "Locked answers in this puzzle"; two sentences that became false removed or corrected; `Host.wordlist()` removed.
- `ThemePlannerView.java` (one QUALITY statement there, untouched): `Host.openLayout(int size, boolean[] blocks, String[] tokens, int[][] placed)`, the current-grid request through `FillRequest.themeLayout`, the scope label ("Current grid · keep locked answers") and one hint text.
- `tooling/prepare_assets.py`: the two Curated lines the brief names, directly after the `score-corrections.txt` line.
- `AGENTS.md`: the one statement about manually fixed tokens.
- `tests/run_java.py`: `'FillFlowTest'` added to the list of suites (the common rules say a new suite goes there).
- Not touched: `GridView.java`, `LayoutPicker.java`, `LayoutFilter.java`, `QualityScreen.java`, `PolicyText.java`, `ClueListView.java`, `ClueEditorView.java`, `ReferenceTools.java`, `tooling/verify_apk.py`, `tooling/apk-validation.json`, `tooling/cloud_session.sh`, `tooling/check_host.sh`, and in MainActivity `showLayouts`, `fromTemplate`, `showQuality`, `showClues`, `showAllClues`, `saveClueListState`, `showClueWorkshop`.

## For the other helpers and the coordinator

- `showQuality()` (QUALITY) still sends its review request with a policy and without `"solver":2`; harmless for a review, noted only.
- `showClueWorkshop`'s `onKeepAnswer` (CLUES) uses `setManualToken`, so it records no `acceptedWords`. `Puzzle.keep(entry)` does both.
- `PolicyText.summaryLine(JSONObject, String)` (QUALITY) is still called for the rows of alternatives and improvements.
- Names other work may rely on: `Puzzle.lockedCell(int)`, `locked(Entry)`, `lockedTokens()`, `hardCells()`, `hints()`, `shownCells()`, `deletable(Entry)`, `replaceableCells()`, `FillRequest.Kind`, `FillRequest.start/key/limitMs/improve/repair/themeLayout/theme/candidateCells/solution/settled/troubleCells/message`, `FillReport` (fields `qualifies, covered, counts, missing, strict, advisory, allowed`), `FillProposal`, `FillFlow.Mode`, `FillFlow.Next`, `FillFlow.Options`.
- Engine shapes the app reads (tolerantly): `state`, `searching`, `paused`, `phase` ("settled"), `solution` with `validation.valid`, `policy` (the report), `policyState`, `policyDiagnostics` (`locked_repeat` with `families[].answers[].number/direction`, `pangram_impossible`, `requirements_impossible`), `diagnostics[0].message` and every diagnostic's top-level `cells`, `elapsedMs`, `budgetMs`, `alternativesCount`. Nothing depends on `detail`.
- `EngineFlowCheck` is not wired into `tooling/cloud_session.sh` or `tooling/check_host.sh` (that would be an edit outside my files). The coordinator may want it as a seventh Javet harness. The recording must be made again after a change to the request shape or to the scenes (the replay fails loudly and says which call differs).
- A change to the Curated rules or the word list can change what the live harness finds in scene 14 (it relies on ADIDAS being the only word for ADI?AS and no word for DDA); the recorded replay is not affected.
- ProjectStatus and `HANDOFF.md`: not updated by me. The helper rules forbid editing them; the coordinator does this.

## Verification (commands run in this session, results as printed)

- `bash tooling/cloud_session.sh compile`: "Compiled 54 sources." (after the last source edit).
- `python3 tests/run_java.py`, 15:38 UTC (after the last source edit): all thirteen suites pass. PuzzleTest 40 checks, ProjectFormatTest 32, Phase2RoundTripTest 446, AuthoringUndoTest 40, ClueAiTest 44, HistoryTest 89, RatingsTest 44, RepairTest 742, LockModelTest 2274 (both sizes), FillFlowTest 345 on the flow at both sizes and 698 on the recorded engine exchange, FillSettingsTest 58, PolicyTextTest 8, OnePointZeroTest 6960.
- `node --test --test-isolation=none engine/tests/settle.test.mjs` (Node 24.22.3), 15:10 UTC: 7 tests, 7 pass.
- Live harness, 15 x 15 (open-15-2), with the real engine in Javet V8 and the production data, recording: "PASS EngineFlowCheck: 145 checks against the real engine, 35 searches in 36 s, 47 s in all." "Recorded 38 calls, 250785 bytes". Earlier runs of the same scenes on other fills: 134, 135, 136 and 149 checks, all pass.
- Live harness, 21 x 21 (original-21-4, scenes 1 to 13): "PASS EngineFlowCheck: 204 checks against the real engine, 29 searches in 38 s, 53 s in all."
- Command for the harness (after `node engine/build.mjs` and the compile): `java -cp build/model-regressions:.build-tools/json-20240303.jar:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar com.jon.crosswordstudio.EngineFlowCheck . [record | 21]`
- What the live scenes showed (log of the recorded run): background fill of the empty grid with pangram 26/26 and 0 repeats; the same state settles without a search; typing the shown letter settles; typing a different letter gives a stage 1 proof and a stage 2 proposal ("Fill · changes 3 answers"); Keep word and the padlock leave the fill; New fill applies a different fill as one Undo step and Undo and Redo work; QJXZ typed gives "1 Across has no matching words in the selected dictionary." with 6 squares and a proposal, stale after an edit, applied as one Undo step; Delete word declines the word and the next fill uses another; alternatives are listed and none applied; the Words list of a locked answer has 100 candidates with only the other locks held and 1 with its own letters; Deep search stopped after 6 s keeps its better fill as one Undo step; three locked answers with no fill end in one search and a proof; Legacy / fast fills with the 0.4.1 command; scene 14, a real solver proof: "No word fits 4 Down with the entered letters around it." (`exhaustive_contradiction`), the marked squares are those of 4 Down as the app numbers it, stage 2 offers "Fill · changes 13 answers"; with the 8 complete answers locked the proof stands with one search and no proposal; after one unlock stage 2 runs with the remaining locks and proves "No word fits 1 Down with the locked letters around it."
- No em dash in any changed or new file (byte scan for E2 80 94 over the 18 files, fixture and notes included: 0 matches).
- `bash tooling/cloud_session.sh check`, run twice, each time on a clean worktree, each time "Session host checks passed." with exit 0: on 2fbc700 (15:12 to 15:35 UTC) and on defa924, the last commit that changes code (15:39 to 15:57 UTC). On defa924: engine tests 86 of 86 pass; thirteen model suites pass (LockModelTest 2274, FillFlowTest 345 and 698); exports pass (75 exporter and publisher checks, 4 PUZ exports validated by puzpy, 10 PUZ import checks); the six Javet harnesses pass; frozen traces "passed": true, 46 cases, 39 verified fills. In both runs the phase 2 benchmark listed one unresolved case (rebus 21 cold, still searching at 20 s); the check does not fail on it, and I did not look into it (it is a 1.0 search case, and I changed nothing in the engine in this session).
- The commit after defa924 changes only this notes file.

## Not verified, and known limits

- Nothing was seen on a screen. Layout of the toolbar, the entry row and the status row at a real width and font scale, the long press on the delete key, the padlock drawing, TalkBack output and every dialog are reasoned from the code and compile against the Android API 36 classes only.
- The APK build, `prepare_assets.py` inside Gradle, the emulator tests and signing were not run (no Android SDK here). `tooling/verify_apk.py` and `tooling/apk-validation.json` do not yet know the two new assets; the brief leaves that to the coordinator.
- An `area` proof (the engine's "No words from the selected word list fit this area.") and a `required` proof were not produced live. The reader takes the top-level `cells` and `message` of any diagnostic, and both shapes are exercised with answers written in the engine's shape. The slot proof and the pre-check's `no_candidates` were produced live.
- The recording keeps at most four answers of each search (first, first fill, one from the middle, last). The replay reproduces every recorded log line; it does not replay every intermediate improvement.
- With nothing on screen, coming back to the grid searches again (stage 1, then stage 2), as 1.0 did; a proposal on offer stays unless a better one is found.
- Timing on this machine is not a measurement of anything: the load average was between 9 and 19 during the session.

## Log

- 14:16 UTC. Compile "Compiled 52 sources."; all twelve suites pass (LockModelTest 1842). Commit cde7e68.
- 14:40 UTC. `FillFlow` holds the orchestration; `FillFlowTest` and `EngineFlowCheck` written; first recording (32 calls); LockModelTest 2274; thirteen suites pass.
- 15:00 to 15:10 UTC. Scene 14 (real solver proof) added; the replay of the new recording differed from the live run in the entered letters after a Deep search, which led to decision 17; recorded again (38 calls); thirteen suites pass; settle test passes; 21 x 21 live run passes. Commit 2fbc700.
- 15:12 to 15:35 UTC. `bash tooling/cloud_session.sh check` on 2fbc700 (clean worktree): "Session host checks passed.", exit 0. Engine tests 86 of 86 pass (852 s under load); thirteen model suites pass; exports pass (75 exporter and publisher checks, 4 PUZ exports validated by puzpy, 10 PUZ import checks); the six Javet harnesses pass; the frozen traces: "passed": true, 46 cases, 39 verified fills. The phase 2 benchmark printed one unresolved case as it does under load (rebus 21 cold, still searching at 20 s); the check does not fail on it.
- 15:38 UTC. After that check: decision 21 (label lengths, row height) in `FillFlow.java`, `MainActivity.java` and `tests/FillFlowTest.java`. Compile and the thirteen suites pass (FillFlowTest 345 and 698). Commit defa924.
- 15:39 to 15:57 UTC. `bash tooling/cloud_session.sh check` on defa924 (clean worktree): "Session host checks passed.", exit 0. Engine tests 86 of 86 (620 s), the thirteen model suites, the exports, the six Javet harnesses and the 46 frozen traces pass.
- 15:58 UTC. Final notes; delivery. No process of mine is left running.

## Open questions

(none that block; see Decisions)
