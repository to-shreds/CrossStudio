# REVIEW-APP: independent review of the app against the owner's plan

Worktree `/home/user/wt/review-app`, branch `wt/review-app`, notes `NOTES-review-app.md`. Read `00-common.md`, `20-common-wave2.md` and `30-common-wave3.md` first.

You own: `android/app/src/main/java/**` (except `AndroidManifest.xml`), `tests/*.java`, `tests/run_java.py`, `tests/fixtures/**`, `tooling/ui_host/**`, `docs/QUICK-START.md`. Not `engine/**` (REVIEW-ENGINE), not `tooling/android_smoke.py`, `tooling/check_android.py`, `.github/**`, `tooling/verify_apk.py`, `tooling/apk-validation.json`, `tooling/package_source.py` (ANDROID).

## Why

Every 1.1 piece of the app was built by a different helper and checked mostly by its own author. Before the release, someone who did not build it reads it against what the owner asked for, and looks for the defects that would hurt Jon most: lost or changed work in his saved puzzles, a protected answer that a fill overwrites, a required word that silently disappears, a wrong count or location in a repeat report, a screen that does something other than its label says.

## Part 1: defects (most of your time)

In this order:

1. **Upgrade from 1.0.** A 1.0 project opens with every letter, clue, rebus, circle, theme role, history entry, rating and setting it had (`ProjectStore`, `Puzzle`, `migrateLocks`, `FillSettings` load, `tests/fixtures/lock-migration/*`, `OnePointZeroTest`). The lock migration does exactly what `wip-1.1/README.md` section 3 (D1 to D15) and `NOTES-locks.md` say, and nothing a 1.0 user did by hand becomes expendable unless the plan says so (`docs/PLAN-1.1.md` section 3). Explicit Clean and Standard choices survive; a fresh install defaults to Curated.
2. **Protection.** Unlocked answers are expendable; explicit locks and placed theme answers are hard; required words are hard. Follow one fill from the button to the engine and back (`FillRequest`, `FillFlow`, `EngineController`, `FillProposal`, `MainActivity`): what goes in `cells`, what in `hints`, what Keep, Undo, Delete word, long-press backspace, Lock on Apply and Rebus do to it. Any path where a locked or required answer can change without the person doing it is a blocker.
3. **Required Words** (`RequiredWords`, `RequiredWordsScreen`, `NOTES-requiredui.md`): Anywhere, Symmetric, Spread out, pins, alternative verified fills, Apply and Undo, saving and reopening, both grid sizes.
4. **Repeats** (`LiveRepeats`, `PolicyReport`, `PolicyText`, `QualityOverview`, `QualityScreen`): families counted as families, every affected answer listed with its number and direction, live marks updated after an edit, a new fill, a lock change, an allowance, Undo and a project switch; strict and advisory shown differently.
5. **Everything else the plan names in sections 5 to 7** (clue screens, automatic NYT references only after opt-in and never another network call, Puzzle Quality, menu, settings, view-specific appearance and density, narration).

Use the host renderer (`bash tooling/ui_shots.sh`, scenarios in `tooling/ui_host/`) to see screens, and the model suites and `EngineFlowCheck` / `RequiredEngineCheck` to exercise flows (build the engine in your worktree first). Add a host scenario or a model test when that is the clearest way to show a defect.

## Part 2: the plan's acceptance points (write it as you go, about 30 minutes in all)

In your notes, a table for `docs/PLAN-1.1.md` sections 3, 5, 6 and 7: one row per requirement the owner wrote (quote a few words of it), then where it is implemented (file and method), how it is tested (test name, scenario, or "not tested"), and met / partly / missing. Be literal; a requirement half met is "partly" with what is missing. The coordinator uses this table for the release notes and the limitations Jon reads, so it must be accurate rather than generous.

Fix small, clear gaps yourself (with a test). Leave larger ones in the table and the report.

Checks before your report: `bash tooling/cloud_session.sh compile`, `python3 tests/run_java.py`, `bash tooling/ui_shots.sh` for every scenario your changes touch (open the PNGs you describe), `EngineFlowCheck` and `RequiredEngineCheck` if you touched requests. Not the full host check.

Labels: keep every label listed in `20-common-wave2.md` and every label in `wip-1.1/notes/NOTES-menu.md`'s table exactly. If you must change one, list it in the report; the device test script (ANDROID's) finds controls by text.

Time: about two hours.
