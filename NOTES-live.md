# NOTES-live (LIVE helper, wave 2)

Started: Wed Dec 9 17:40:58 UTC 2026 (`date -u`). Worktree `/home/user/wt/live`, branch `wt/live`, starting commit 72b31b0.

Assignment: `wip-1.1/briefs/23-live.md` with `00-common.md` and `20-common-wave2.md`.

## Log

- 17:41 Read the three briefs, PLAN-1.1 section 5 and the Main grid item of section 7, NOTES-quality, NOTES-foundation, NOTES-harness, the repeat and keyboard parts of NOTES-grid, `GridView.java`, `PolicyReport.java`, `FillReport.java`, `FillFlow.java`, `EngineController.java`, `QualityScreen.java`, the repeat and pangram parts of `QualityOverview.java`, `MainActivity.java` (top to `showQuality`).
- 17:43 `node engine/build.mjs` ("Built 426091 bytes"), `bash tooling/cloud_session.sh compile` ("Compiled 71 sources."), `python3 tests/run_java.py`: exit 0, 19 suites pass at the starting commit.
- 17:47 Baseline pictures before any change (kept in `build/ui-shots-before/`, not committed): `bash tooling/ui_shots.sh --out build/ui-shots-before grid-15-typed grid-21@narrow grid-15@land grid-21@land grid-15@narrow grid-15@bigfont`, "6 of 6 scenario runs passed in 301 s". Looked at `grid-21--narrow.png` (grid about 164 dp wide; Repeats tile clipped "? 2 to revie"), `grid-15--phone-land.png` (grid about 200 dp; third letter row cut off, last row out of sight; "Delete word" on two lines), `grid-15-typed.png` (412 dp, nothing clipped).
- 18:19 Stage 1 done: the live check as a pure Java model with its test.
  - New `android/app/src/main/java/com/jon/crosswordstudio/LiveRepeats.java`.
  - New `tests/LiveRepeatsTest.java`, added to `tests/run_java.py`.
  - New `engine/tools/live-repeats-fixtures.mjs` (stores the engine's real `wordFamilies` answers the test asks for), `fixtures/live-repeats/families.json` (19 answers, 110911 bytes), `engine/tests/live-repeats-fixtures.test.mjs` (asks every stored question again and compares).
  - `FillReport.java`: one new field `policy` (the engine's report itself) and a new class comment. Not deleted, see Decisions.
  - Commands: `bash tooling/cloud_session.sh compile` ("Compiled 72 sources."); `node engine/tools/live-repeats-fixtures.mjs` ("Stored 19 engine answers ... after 9 rounds"); `python3 tests/run_java.py` exit 0, 20 suites, "PASS LiveRepeatsTest: 3247 assertions; 63 questions answered from stored engine output"; `node --test --test-isolation=none engine/tests/live-repeats-fixtures.test.mjs` 1 pass, 0 fail.

## Decisions (to confirm)

1. The live check is `LiveRepeats` (pure Java). `MainActivity.showStatus()` calls `update` after every change and every engine answer; nothing is computed while painting. A question goes to the engine only when the complete answers or the allowances changed, only when two or more answers are complete, after 350 ms without a further change (`DEBOUNCE_MS`), and never twice for the same answers (cache of 32, by words and allowances). Each question has a ticket; a later change issues a new ticket and an answer with an old ticket is ignored. A failed check is tried once more, then shown as not checked with Retry in the drill-down.
2. Complete grids read the policy report of the fill on screen when that report is about the letters on screen (every answer it names matches, and its letter counts are the grid's) and the allowances have not changed since it arrived. Otherwise, and for every partly filled grid, the engine's `wordFamilies` op is asked through `EngineController.review` (no edit to that class). `qualityReview` is never sent from the grid screen: it switches the engine's vocabulary profile and could disturb a running search.
3. While a question is open, a family stays outlined on its unchanged answers when two or more still stand; anything on a changed answer goes at once. A family that a changed allowance touches is dropped at once.
4. Locks in the live reading are the puzzle's own locks (the engine's first-stage report calls every entered letter locked, which is about the request, not the puzzle).
5. The pangram is always counted locally with `PolicyReport.Pangram.count`, the count Puzzle Quality makes when it has no current report; the test checks it equals the engine's count for every stored complete fill.
6. Until the engine has answered, a complete grid shows "?" (not checked), never a pass; a grid with open squares shows "…".
7. A waived clear repeat stays outlined: the brief takes the outline away only from allowed and dismissed repeats.
8. `FillReport` stays. `FillFlow`, `FillProposal`, `FillRequest.needsStage2`, `MainActivity.keepEntireFill`, `FillFlowTest` and `LockModelTest` rank and compare fills with it. The status row no longer reads it; it reads `LiveRepeats`, which reads `PolicyReport`.
