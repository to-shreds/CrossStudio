# NOTES-quality (QUALITY helper, wave 1, second start)

Start: Wed Dec 9 13:36:58 UTC 2026 (`date -u`). Worktree `/home/user/wt/quality`, branch `wt/quality`, HEAD at start ad90b7e.

## Status log

- 13:37 Read 00-common.md, 02-quality.md, PLAN-1.1.md (all), wip-1.1/README.md (all), AGENTS.md, HANDOFF.md top section, phase table and the December 8 owner sections. Now reading the previous helper's code.
- 14:10 Finished reading the previous helper's work (CheckState, PolicyReport, QualityOverview, QualityScreen, PolicyText, the MainActivity and EngineController edits, the fixture tool and its engine test) and the 1.0 QualityScreen (`git show 9b766e9:.../QualityScreen.java`) to list every 1.0 fact and action. Built the engine, compiled (47 sources) and ran `python3 tests/run_java.py`: 9 suites pass, PolicyTextTest fails as the brief says ("1 repeated word (SET: 0D LEGOSET / 0D ARTSET)").

## Review of what was there (verdict: sound design, kept; fixes listed)

Kept: the split into CheckState (states), PolicyReport (pure reader), QualityOverview (pure model, seven categories), QualityScreen (draws the model only), the real-engine fixtures. Every 1.0 fact and action is mapped (list in "1.0 parity" below).

To fix or add (found in review):
1. Nothing tested: PolicyTextTest stale, no suites for PolicyReport, CheckState, QualityOverview.
2. PolicyReport: `qualifies` defaulted to true when absent; unknown `reason` read as "Possible repeat" even for a strict family (CLASSIFIER may add reasons); locked repeats only as a count; `slots(Puzzle)` hard-wired "typed = locked"; pangram `missing` and `counts` read from two fields.
3. Under Prefer a strict family and an advisory family looked the same (both amber, only the small detail line differed).
4. A waiver was honoured for any fill of the puzzle, also one that was never kept.
5. The engine request was built in MainActivity (untestable here) and did not carry the vocabulary settings, which the review needs once profiles are per request (C1).
6. Fixture tool needed `--write`; the brief names the bare command. Notes in the fixture promised classifier results.
7. Chips were 40 dp touch targets.

## Done so far

- 14:35 Stage 1 committed. PolicyReport reworked (qualifies never true against the report's own content; reasons read tolerantly; `lockedRepeats` as groups; `count(Kind)`, `families(Kind)`, `family(key)`; one source for pangram numbers; `waiverCovers`; `lockCells`; `slots(Puzzle, lockCells)`). QualityOverview: `request(Input)` builds the engine command in pure Java (vocabulary options included), `Input.lockCells` and `Input.options` replace the `Locks` interface, repeat rows titled by kind, Improve target = shortest unlocked answer and none for a locked conflict, `Category.hidesSettled()`. QualityScreen: host contract is now `engineOptions()` + `ask(command, done)`; chips are 48 dp targets. PolicyText reads only through PolicyReport. ThemePlannerView: the one duplication statement reads through PolicyReport. Fixture tool: the bare command regenerates, `--print` only lists; new case `families-plan`; review requests carry the vocabulary options; notes no longer promise classifier results. `tests/PolicyTextTest.java` brought to the family wording (24 assertions).
  - `python3 tests/run_java.py`: 11 suites pass.
  - `node --test --test-isolation=none engine/tests/quality-fixtures.test.mjs`: 2 tests pass.
