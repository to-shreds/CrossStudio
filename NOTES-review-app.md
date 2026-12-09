# NOTES-review-app (wave 3, REVIEW-APP)

Start: Wed Dec  9 20:13:33 UTC 2026 (`date -u`). Worktree `/home/user/wt/review-app`, branch `wt/review-app`, base d186265.

Briefs: `wip-1.1/briefs/00-common.md`, `20-common-wave2.md`, `30-common-wave3.md`, `32-review-app.md`.

Scratch files (probes, command output) are in `.review-scratch/` in the worktree and are not committed.

## Log

- 20:13 Read the briefs, `docs/PLAN-1.1.md`, `wip-1.1/README.md` (D1 to D15), `AGENTS.md`, `HANDOFF.md` top, `NOTES-foundation.md`, `NOTES-live.md`, `NOTES-requiredui.md`.
- 20:14 Baseline: `node engine/build.mjs` ("Built 440696 bytes from pinned Crosshare source."), `bash tooling/cloud_session.sh compile` ("Compiled 79 sources."), `python3 tests/run_java.py` exit 0, 22 suites pass (LockModelTest 2274 assertions).
- 20:20 `EngineFlowCheck` (real engine in host Javet, unchanged code): "PASS EngineFlowCheck: 148 checks against the real engine, 35 searches in 30 s, 33 s in all."
- 20:21 `RequiredEngineCheck` (unchanged request code, real engine): "PASS RequiredEngineCheck: 179 checks against the real engine, 30 searches in 20 s, 23 s in all."
- 20:25 Finding R1 (lock manager) reproduced with a model probe (`.review-scratch/probe/.../ProbeLockManager.java`, the old Save logic replayed): "Listed 1 Across ABCDEFGHIJKLMNO, locked DKRYFMTAHOVCJQX" and "Save throws IllegalStateException: Only a complete answer can be locked." Fixed with `RepairPlan.saveLocks` and test `LockModelTest.lockManager` (both sizes). After the fix: compile "Compiled 79 sources.", `python3 tests/run_java.py` exit 0, 22 suites pass, "PASS LockModelTest: 2290 assertions, both 15x15 and 21x21."

- 20:23 New host scenario `lock-manager` (`tooling/ui_host/.../Scenarios.java`): opens Menu > Locked answers, ticks 1 Across, Save, checks the lock holds the listed word, Undo; then opens the dialog again, clears the fill on screen while it is open (what a background answer that does not settle does) and taps Save. `bash tooling/ui_shots.sh lock-manager` on the fixed code: "1 of 1 scenario runs passed in 71 s"; the toast "Not locked: 1 Across changed." was logged. Host render `build/ui-shots/lock-manager.png` opened: the dialog lists "1 Across  ITSHOT", "1 Down  INCASE" and so on with Cancel and Save. The same scenario on the sources of d186265 (`git archive d186265` into `.review-scratch/old`, `bash tooling/ui_shots.sh --root .review-scratch/old lock-manager`): "FAILED lock-manager@phone: java.lang.IllegalStateException: Only a complete answer can be locked.", "0 of 1 scenario runs passed".
- 20:30 Finding R2 (Keep entire fill keeps a fill it did not ask about). Fixed in `MainActivity.keepEntireFill` (the question remembers `puzzle.shownCells()` and Save refuses with "The fill changed. Nothing kept." when the fill on screen differs or is gone). Test: host scenario `keep-fill` (opens Menu > Keep entire fill, replaces the fill on screen while the question is open as a stage 1 search does, taps Keep fill: nothing may be kept, no Undo step, no waiver; then asks again and checks the fill on screen is kept in one Undo step). On d186265 (`--root .review-scratch/old keep-fill`): "FAILED keep-fill@phone: Keep entire fill kept a fill that replaced the one it asked about: 185 entered letters, was 0", "0 of 1 scenario runs passed". With the fix: `bash tooling/ui_shots.sh keep-fill lock-manager` "2 of 2 scenario runs passed in 109 s", toasts "The fill changed. Nothing kept." and "Not locked: 1 Across changed." logged. `keep-fill.png` opened: "Keep the entire fill?" with Cancel and Keep fill over the grid (status "✓ Fill · Curated · Balanced", "✓ 26/26", "✓ 0"). Compile "Compiled 79 sources."; `python3 tests/run_java.py` exit 0, 22 suites pass.

## Findings

| id | severity | where | how shown | state |
|---|---|---|---|---|
| R1 | major (a crash in a race, and a lock on a word the dialog did not list) | `MainActivity.protectedAnswers` Save (was lines 1736 to 1748 at d186265) | `ProbeLockManager` (old logic), `LockModelTest.lockManager`, host scenario `lock-manager` (fails on d186265 with IllegalStateException) | fixed d414d63, scenario 4b61b98 |
| R2 | major (letters the constructor never saw become entered, and a waiver may be recorded for the wrong fill) | `MainActivity.keepEntireFill` (was lines 1208 to 1223 at d186265) | host scenario `keep-fill` (fails on d186265: 185 entered letters kept from a fill that replaced the one asked about) | fixed (commit after this note) |

R1 detail. The Locked answers dialog (menu, Repair's "Locked answers" button, the lock manager) builds its list of answers and words when it opens. Background fill keeps running while it is open (`receive` only checks `screen.equals("grid")`). Save then called `puzzle.lock(list.get(i))` on the grid as it is at Save: when a stage 1 search had replaced the suggestion meanwhile (`FillFlow.receive`, `report.beats(shown)`, or a stage 2 fill that keeps every entered letter) the lock captured a word the dialog never showed; when the first answer of a new background request did not settle (`FillFlow.receive` sets `p.suggestion = null`), `Puzzle.lock` threw `IllegalStateException` inside the click listener, which ends the app. Fix: the dialog keeps the listed words; `RepairPlan.saveLocks` locks an answer only while it still shows its listed word and returns the others, which the dialog names in a short toast ("Not locked: 12 Across changed."). No Undo step is taken when nothing changes.

R2 detail. Keep entire fill asks a question and keeps, on the positive button, whatever fill is on screen then. Background fill keeps running behind the dialog: a stage 1 search that finds a better fill (`FillFlow.receive`, `report.beats(shown)`) replaces the suggestion, so the constructor keeps letters they did not see, and the waiver recorded is that of the old report (for example a pangram waiver on a fill that now has the pangram). When the suggestion was cleared meanwhile, the old code took an empty Undo step and still marked the state as chosen. Fix: the dialog remembers the fill it asked about and refuses otherwise.

## Acceptance table (Part 2)

(in progress)

## Edits outside my files

None.
