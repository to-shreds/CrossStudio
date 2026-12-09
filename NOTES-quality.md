# NOTES-quality (QUALITY helper, wave 1, second start)

Times in this file are UTC from `date -u` or from the commit times (`git log --format=%ad`).

Start: Wed Dec 9 13:36:58 UTC 2026 (`date -u`). Worktree `/home/user/wt/quality`, branch `wt/quality`, HEAD at start ad90b7e.

## Status log

- 13:37 Read 00-common.md, 02-quality.md, PLAN-1.1.md (all), wip-1.1/README.md (all), AGENTS.md, HANDOFF.md top section, phase table and the December 8 owner sections. Now reading the previous helper's code.
- 13:46 Finished reading the previous helper's work (CheckState, PolicyReport, QualityOverview, QualityScreen, PolicyText, the MainActivity and EngineController edits, the fixture tool and its engine test) and the 1.0 QualityScreen (`git show 9b766e9:.../QualityScreen.java`) to list every 1.0 fact and action. Built the engine, compiled (47 sources) and ran `python3 tests/run_java.py`: 9 suites pass, PolicyTextTest fails as the brief says ("1 repeated word (SET: 0D LEGOSET / 0D ARTSET)").
- 13:54 Stage 1 committed (e2b4b4e): reader, request, wording.
- 14:13 Stage 2 committed (a320007): CheckState order, per-row dismissed counts, `tests/PolicyReportTest.java`.
- 14:27 Stage 3 committed (125bfc7): `tests/QualityOverviewTest.java`; a review asked under another repeat rule is not shown.
- 14:40 First host render of the screen (Robolectric, the HARNESS helper's tool run from a scratch copy). Found: the amber Grid row showed only its counts.
- 14:47 Committed 3cc42d7: a collapsed row always says why it is open (grid summary, theme summary for host rows).
- 14:50 Regenerated the fixtures in a scratch copy with the CLASSIFIER helper's in-progress engine and ran the suites against them: one assertion of the overview suite failed. Fixed and committed 334312c at 14:59.
- 15:00 More host renders (rows opened, repeat families at 15 and 21, narrow, large font). Found: answer chips had no side padding. Fixed, rendered again at 15:03 and looked at: the chips have their padding and wrap on the narrow screen.
- 15:07 Host renders of the actions (Allow, Stop allowing, Dismiss, Show again, Improve around) and of landscape.
- 15:09 to 15:31 The full check, run once: passed (section "Final check").

## Review of what was there (verdict: sound design, kept; fixes listed)

Kept: the split into CheckState (states), PolicyReport (pure reader), QualityOverview (pure model, seven categories), QualityScreen (draws the model only), the real-engine fixtures. Every 1.0 fact and action is mapped (list in "1.0 parity" below).

Fixed or added (found in review):
1. Nothing tested: PolicyTextTest stale, no suites for PolicyReport, CheckState, QualityOverview.
2. PolicyReport: `qualifies` defaulted to true when absent; unknown `reason` read as "Possible repeat" even for a strict family (CLASSIFIER may add reasons); locked repeats only as a count; `slots(Puzzle)` hard-wired "typed = locked"; pangram `missing` and `counts` read from two fields.
3. Under Prefer a strict family and an advisory family looked the same (both amber, only the small detail line differed).
4. A waiver was honoured for any fill of the puzzle, also one that was never kept.
5. The engine request was built in MainActivity (untestable here) and did not carry the vocabulary settings, which the review needs once profiles are per request (C1).
6. Fixture tool needed `--write`; the brief names the bare command. Notes in the fixture promised classifier results.
7. Chips were 40 dp touch targets.

## What is done, by file

Mine:
- `android/.../CheckState.java` (51 lines). Eight states in priority order: PROBLEM, ADVISORY, INCOMPLETE, UNCHECKED, WAIVED, OFF, PASSED, NOT_APPLICABLE. Each has a symbol, a word and a tone; only PASSED is green. `worst(a, b)` gives the state of a group, so a group holding an off rule, an unrun check or a waiver never reads green. `open()` is true for the first four.
- `android/.../PolicyReport.java` (578 lines). The one reader of the engine's report; imports only java.util and org.json. `of(policy)`, `ofReview(review, rule)`; `Pangram` (mode, counts, present, missing, rare, target, double goal; `count(tokens, ...)` counts locally the way the engine counts); `Repeats` (mode, checked, partial, strict, advisory, allowed, lockedRepeats, lockedConflicts; `of`, `ofFamilies` for a partly filled grid, `families(Kind)`, `count(Kind)`, `family(key)`, `openAdvisories(dismissed)`, `familiesOf(number, across)`, `cellKinds(cellCount, dismissed)`, `summary(state, dismissed)`); `Family` (kind, key, keys, reason, members, possible members, lockedConflict, `allowKeys()`, `allowedBy(allowances)`, `dismissKey()`, `reasonText()`); `Member` (number, across, answer, locked, cells); `pangramState`, `repeatState`, `waiverCovers`, `lockCells(Puzzle)`, `slots(Puzzle, lockCells)`, `familiesCommand(slots, allowances)`.
- `android/.../QualityOverview.java` (704 lines). The pure model of the screen: seven categories, each with a state, a summary, open items, collapsed items (passed checks and statistics), actions. `build(Input)`, `request(Input)` (the engine command, or null when nothing needs asking), `order()`, `rank(state)`, `savable(key)`, `errorState(message, gridComplete)`. Items carry a basis tag (Fact, Heuristic, Your rule, Publisher), answers (`Ref`) and actions (`Action.Kind`: IMPROVE_AROUND, IMPROVE_FILL, ALLOW, STOP_ALLOWING, DISMISS, RESTORE_DISMISSED, ALL_CLUES, THEMES, SUBMISSION, RETRY, CUSTOM). No overall score.
- `android/.../QualityScreen.java` (about 330 lines). Draws the model: one 56 dp row per category (state badge with symbol and tint, title, summary, chevron), tap to expand in place; open items first, "Show passed checks and statistics (N)" for the rest; answer chips (48 dp targets, wrap on narrow screens) go to the entry or its clue; actions as text buttons. Row order is fixed once per visit so rows do not move under a finger. `Host` interface (see "What other work must match").
- `android/.../PolicyText.java`. Reads only through PolicyReport; counts repeated words by family.
- `android/.../MainActivity.java`, only `showQuality()` and its Host block: the Host now hands over allowances, dismissals, the vocabulary options and one `ask(command, done)`; the screen asks for its own review.
- `android/.../ThemePlannerView.java`: the one statement that read `policy.optJSONObject("duplication")` now reads `PolicyReport.of(policy).repeats`.
- `engine/tools/quality-fixtures.mjs`, `fixtures/quality-1.1/reviews.json` (37 cases), `engine/tests/quality-fixtures.test.mjs`: real engine answers for 23 reviews at 15 and 21, 4 partly filled grids, 5 word lists, 5 hand-made 6 x 3 grids. `node engine/tools/quality-fixtures.mjs` regenerates; `--print` only lists.
- `tests/PolicyTextTest.java` (24 assertions): brought to the family wording, with a comment that says why.
- `tests/PolicyReportTest.java` (new, 15364 assertions): CheckState; the reader on hand-written reports; tolerance for missing and unknown fields; state tables; local letter counts; partly filled grids; the puzzle side (locks, slots, waivers); every stored engine answer; the plan's fixed cases.
- `tests/QualityOverviewTest.java` (new, 20605 assertions): the engine command; every stored review at both sizes; partly filled grids; an empty puzzle; hand-edited repeat families; waivers and allowances; review pending, failed, stale, under another rule, without word data; each category's rows; row order; dismissals; texts; every action kind offered somewhere; no score field or method.
- `NOTES-quality.md`.

## Every edit outside my own files

1. `android/.../EngineController.java`, method `review` (10 lines, from the earlier helper, reviewed and kept): a command whose `op` is `wordFamilies` is passed through; any other command is sent as `qualityReview`, as before. Reason: the repeat check of a partly filled grid (plan section 5, "Include partial grids with completed entries") uses the engine's `wordFamilies` operation through the same read-only path. Nothing else in the file is changed.
2. `tests/run_java.py`: `'PolicyReportTest', 'QualityOverviewTest'` added to the `tests` list. Reason: the runner has a fixed list. At 15:05 the working copies of `wt/clues`, `wt/gallery`, `wt/grid` and `wt/locks` also change this line (`git -C <worktree> diff --stat e07e80e -- tests/run_java.py`), so the merge needs the union of the names.
3. `android/.../MainActivity.java`: nothing outside `showQuality()`. The private method `displayedSolution()` (line 1010) is no longer called by anything; I left it because it is outside my method. It can be deleted at integration.
4. Nothing was written in `/home/user/CrossStudio`, in another helper's worktree, in `HANDOFF.md`, in `wip-1.1/` or in another repository. Scratch files are in `/home/user/work/quality-scratch/`.

## Decisions and why (for the coordinator to confirm)

1. A waiver covers only a kept fill: `PolicyReport.waiverCovers(puzzle, rule)` is true only when the waiver is recorded and every white square holds an entered letter. A suggestion on screen that was never kept is judged again. Plan section 4: "Existing waivers remain visibly waived, not falsely passed". The grid's indicator should use the same method.
2. Locked means explicitly locked. `PolicyReport.lockCells(Puzzle)` reads `entryLocks` TRUE on this branch; typed and kept letters are not locks (plan section 2). At integration its body should become the lock model's tokens. The LOCKS working copy at 15:05 has `Puzzle.lockedTokens()` (null where no lock holds), so: `String[] held = p.lockedTokens(); cells[i] = p.blocks[i] ? "." : held[i] == null ? " " : held[i];`.
3. The review request carries the puzzle's vocabulary options (`fill().engineOptions(puzzle, ratings)`), so the review is judged under the word list and scoring of the fill once profiles are per request (C1). Its `cells` are the locks only, its `solution` the letters on screen.
4. CheckState order puts OFF before PASSED. WAIVED, OFF, PASSED and NOT_APPLICABLE rows are settled and keep the usual order; rows with PROBLEM, ADVISORY, INCOMPLETE or UNCHECKED come first, in that priority.
5. Repeat rows say what they are in words, not only in color: title "KEY" with the word "Repeat" for a clear one, "KEY · possible" for an advisory one, "KEY · allowed" for an allowed one; tags "Your rule" against "Heuristic". Under Prefer both are amber and still read differently.
6. Improve targets the shortest unlocked answer of a family (of equals the later one). It is not offered when locked answers repeat one another (no search can cure that) or when the grid is incomplete. An allowed repeat offers only "Stop allowing".
7. "Allow in this puzzle" saves every word of the family (`Family.allowKeys()`), 2 to 21 letters each. It is not offered for an uncertain split (reason "possible"), where the engine's family rule honors no allowance (`repeatFamilies` in `engine/src/policy.js`; the CLASSIFIER working copy at 15:15 keeps that rule). 1.0 offered Allow there; Dismiss remains. If the engine starts honoring allowances for possible repeats, `Family.allowKeys()` is the one place to change. The 1.0 toast "Allowed in this puzzle..." is gone (no routine success toasts); the row itself changes to "allowed".
8. A review that answers another grid, or was asked under another repeat rule, is not shown: the row reads "Could not run" with Retry. The pangram is counted locally when the report answers another rule, so the pangram row never waits and never shows a stale rule.
9. Each row counts its own dismissed advisories (" · N dismissed" in the summary and a line with "Show again" for that row; Host method `undismiss(keys)`). The footer with the total and "Show again" for all stays. A dismissed possible repeat leaves the Repeats row Passed with "No repeated words · 1 dismissed", so a row is never quietly clean.
10. A collapsed row always says why it is open: the Grid row names the three-letter advisory ("24 three-letter answers (31%)"), the Theme row counts open host rows when the host gives no note.
11. The plan's negative cases are asserted as "no family of any kind": SET with ASSET, CAT with CATCH. If CLASSIFIER reports either as a possible repeat, `PolicyReportTest.plan` fails on purpose and the coordinator decides. EMS with OR SO IT SEEMS is asserted only as "not a clear repeat".
12. The 1.0 line "You typed both ... treated as intentional" is removed on purpose: the plan forbids inferring intention from typing.
13. The Publisher row uses the short publisher name (NYT). The NYT profile's standing warning makes that row an amber advisory even on an empty puzzle; it is never red for work that is merely unfinished.
14. Not handled: a grid with no white squares counts as complete (`Puzzle.complete()`), so the pangram row reads Problem there. The Grid row is red in that case anyway.

## What other work must match (names, keys, shapes)

- For the grid's status row (FOUNDATION): `PolicyReport.of(policy)` or `ofReview(review, rule)`; `PolicyReport.pangramState(pangram, gridComplete, waived)`; `PolicyReport.repeatState(repeats, gridComplete, waived, dismissed)`; `PolicyReport.waiverCovers(puzzle, "pangram" | "duplication")`; `Pangram.count(tokens, mode, rareLetters, rareTarget, doubleGoal)` for a count without the engine; `Pangram.summary(state)`, `Repeats.summary(state, dismissed)` for the same words as the Quality rows; `Repeats.cellKinds(cellCount, dismissed)` for the live outlines (per square: STRICT, ADVISORY or null); for a partly filled grid `PolicyReport.familiesCommand(PolicyReport.slots(puzzle, lockCells), allowedRepeats)` and `Repeats.ofFamilies(result, slots, mode, allowedRepeats)`. `QualityOverviewTest.everyReview` asserts that the Quality rows show exactly these states.
- `QualityScreen.Host`: `back, showEntry, openClue, openAllClues, improveAround, improveFill, allowRepeat(List<String>), stopAllowing(List<String>), dismiss(String), undismiss(List<String>), undismissAll(), submission(), themes(), JSONObject engineOptions() throws Exception, ask(JSONObject command, Reviewed done)`, and with defaults `themeRows()` and `themeNote()`.
- Theme and Required Words rows from other features: return `QualityOverview.Item` objects from `Host.themeRows()` (state, title, detail, answers with `ref(number, across, answer)`, actions with `action(label, runnable)`), and optionally a few words from `Host.themeNote()`. No layout code changes. State, order, counts and the collapsed part follow from the items.
- `EngineController.review(command, callback)` must keep passing `op: "wordFamilies"` through.
- Dismissal keys saved in `puzzle.dismissed` (must match ProjectStore's pattern `[a-z]+:[A-Z0-9:,/]{1,80}`): `near:KEY`, `weak:WORD`, `cross:CELL`, `abbr:WORDS`, `partial:WORDS`, `same:1A/5D`, `self:1A,5D`, `terse:1A,5D`, `style:QUESTIONS`, `style:BLANKS`, `grid:THREE`. Allowances in `puzzle.allowedRepeats`: words of 2 to 21 letters.
- Puzzle members the model reads: `manual, blocks, circles, dismissed, allowedRepeats, waivers, themeWords, themeless, targetDay, entryLocks, size, clues, clue(e), clueNeedsReview(e), structuralIssue(), blockCount(), entries(), displayedWord(e), displayedToken(i), fixedToken(i), complete()`.
- Engine report shape the reader relies on (`engine/tests/quality-fixtures.test.mjs` checks the repeat section and the families of every stored answer; `tests/PolicyReportTest.java` reads every field named here from every stored answer): `policy.qualifies`, `policy.pangram {mode, counts[26], missing[], rare{}, rareTarget, doublePangram?, doubleMissing?}`, `policy.duplication {mode, strict[], advisory[], allowed[], lockedRepeats[{key, answers[]}]}`, family `{key, keys[], kind, reason, answers[{number, direction, word, locked, cells[]}], also[]}`; `wordFamilies` result `{keys[], families[{..., indexes[], alsoIndexes[]}]}`.
- After merging CLASSIFIER: `node engine/build.mjs && node engine/tools/quality-fixtures.mjs`, then `python3 tests/run_java.py`. Until the fixtures are regenerated, `engine/tests/quality-fixtures.test.mjs` fails by design (the stored answers are no longer the engine's).

## 1.0 parity: every fact and action of the 1.0 screen, and where it is now

- Dismissed count with "Show dismissed again": footer, and per row.
- Pangram: all 26 or the missing letters, the rule, the waiver wording: Pangram row. Rare letters with the target, double pangram: its collapsed items.
- "No clear repeated words": Repeats row, "No repeated words" (only when the check ran and passed).
- Each repeat with Show, Improve around it, Allow in this puzzle, Dismiss (possible ones): one item per repeated word with a chip per answer (tap shows it in the grid), Improve around, Allow, Dismiss.
- "Word-quality data could not be loaded": Repeats "Not checked" and Fill "Crossings not checked", each with Retry.
- Average value with its scale (quality or source score), automatic and locked answers: Fill row, collapsed items.
- Weak answers (1.0 listed 8; now 12 and a count of the rest) with Show, Improve, Dismiss. Uncommon crossings with Show, Improve, Dismiss. Likely abbreviations and partial phrases, now with the answers listed.
- Three-letter share (advisory above 28% at 15, 30% at 21): Grid row. Word, block and white-square counts, symmetry, rebus and circled squares: its collapsed items.
- Theme: none listed, all in the grid or which are not, the revealer: Theme row, with Theme workshop.
- Clues: written, missing, to review, Open all clues, repeated wording, a clue containing its answer, the style line, day conventions, very short clues, the target day note: Clues row.
- Publisher: counts to fix, editorial exceptions, to review, every message, the date of the guideline records, Open submission suite: Publisher row.
- Removed on purpose: the "treated as intentional" line (decision 12) and the allowance toast (decision 7).

## Measurements (command, result)

On the committed code, with the fixtures in the repository:
- `python3 tests/run_java.py`: exit 0, 13 suites. "PASS PolicyTextTest: 24 assertions"; "PASS PolicyReportTest: 15364 assertions; real engine answers read: 28 reviews, 9 word lists; families read: 67 clear, 16 possible, 12 allowed, 7 locked groups"; "PASS QualityOverviewTest: 20605 assertions"; "PASS OnePointZeroTest: 6960 assertions".
- `node --test --test-isolation=none engine/tests/quality-fixtures.test.mjs`: 2 tests pass (the stored answers are the current engine's; the stored reports keep the shape the Java readers rely on).
- `bash tooling/cloud_session.sh compile`: "Compiled 49 sources."
- Em dash count in my files: 0 (`grep -c` with U+2014).

Mutation check (scratch script, at commit 125bfc7, not repeated after the later small changes): 24 single changes to the app code, each of which must make a suite fail. Result: 24 of 24 caught. Examples: allowed repeats read as passed; a pangram rule that is off judged by its letters; OFF with PASSED read as passed; counting pairs instead of families; a waiver covering any fill; missing clues as a failure; typed letters as locked; a review under another rule shown; Improve offered for a locked conflict.

Regeneration with another classifier (scratch copy `/home/user/work/quality-scratch/regen`, an export of my HEAD with `engine/src/policy.js`, `engine/build.mjs` and `data/repeat-rules.txt` copied from the CLASSIFIER helper's working copy as it stood at 14:45, then `node engine/build.mjs && node engine/tools/quality-fixtures.mjs`):
- That engine answers differently: for example `daily-clean` gains a clear repeat (SEND), `daily-families` loses SAT, `families-plan` ties SET to LEGOSET and ARTSET in one family of three, `families-controls` is empty.
- First run: `QualityOverviewTest` failed one assertion ("A problem among the host rows brings the row to the top"), which had relied on the clean daily fill holding no clear repeat. Fixed in 334312c.
- After the fix, unmodified suites in that copy: "PASS PolicyTextTest: 24 assertions", "PASS PolicyReportTest: 15132 assertions ... families read: 59 clear, 16 possible, 11 allowed, 6 locked groups", "PASS QualityOverviewTest: 20330 assertions"; `engine/tests/quality-fixtures.test.mjs` 2 pass there.
- Three more answer sets made by rewriting that fixture file by hand (no repeat in any catalog fill; every clear repeat only possible; a clear repeat added to every catalog fill without one): every assertion of both suites holds in each (17879, 19737 and 20457 assertions in the overview suite). The first of these showed that Stop allowing was covered only through a catalog fill; an allowed repeat is now also tested by hand.
- This is evidence about a working copy in flight, not about the classifier that will be merged.

Host renders (Robolectric 4.17 on the JVM, the HARNESS helper's `tooling/ui_shots.sh` run from a scratch copy of branch `wt/harness` at 2da6ab2 with `--root /home/user/wt/quality`; not a device or emulator). I looked at each picture named here.
- `quality` on the 412 x 915 dp phone: "1 of 1 scenario runs passed in 82 s", "0 check findings", "checks: nothing cut off, every clickable control has a label". Seven collapsed rows, each 56 dp high, all on one screen (content 442.7 dp of an 810.3 dp scroll area).
- Second run, five scenario runs: "5 of 5 scenario runs passed in 176 s", 0 check findings on every snapshot. Narrow with large font (360 x 640 dp, font scale 1.3): all seven rows still on one screen, the Clues summary wraps to two lines. A row opened on the phone: the other six rows stay on screen. Repeat families at 15 x 15 (four clear repeats, the STAY family with three answers) and at 21 x 21 (four clear, two possible): one item per repeated word, a chip per answer, clear ones red with "Your rule", possible ones amber with "possible" and "Heuristic".
- Two defects found by eye and fixed: the Grid row's summary (above), and answer chips without side padding (an inset background replaces the padding; the padding is now set after the background).
- Third run after the chip fix, three scenario runs: "3 of 3 scenario runs passed in 157 s", 0 check findings on every snapshot. The chips have side padding; at 360 dp the three answers of the STAY family wrap onto a second line and nothing is cut off. The Fill row opened shows "3 likely abbreviations" with a chip per answer, Dismiss, the collapsed statistics and Improve fill.

- Actions, driven through the real MainActivity host and the real engine on the JVM (scratch scenario on the 21 x 21 fill, "1 of 1 scenario runs passed in 141 s"; states read from the view-tree dumps, the allowed row also looked at). Allow in this puzzle on SALT: the row's description becomes "Repeats: Problem. 3 repeats · 2 possible · 1 allowed" and "SALT · allowed" appears with Stop allowing. Stop allowing: back to "4 repeats · 2 possible". Dismiss on DENT: "4 repeats · 1 possible · 1 dismissed", with "1 dismissed advisory" and Show again. Show again in the row: "4 repeats · 2 possible" again. Improve around 39D: the grid opens with the dialog "Improve which area?". Rows did not change places during these steps.
- Landscape (915 x 412 dp), two scenario runs: "2 of 2 scenario runs passed in 111 s", 0 check findings. The rows use the full width; the seven rows need scrolling there.

## Not verified

- Nothing was seen on a device or an emulator. Touch behavior, TalkBack focus after a row opens, the ripple, and real fonts are unverified. The host renders are Robolectric layouts.
- Behavior after the other helpers' work is merged: the lock model (theme answers locked by default), per-request profiles, the new classifier, FOUNDATION's rewrite of MainActivity.
- The screen classes (`QualityScreen`) have no automated test in the repository; only the model is tested. The HARNESS scenario `quality` renders it.
- The mutation check was not repeated after 125bfc7.

## Final check

- `bash tooling/cloud_session.sh check`, run once, started 15:09:11 and finished 15:31:26 on a machine with a load average near 20 (other helpers were running their checks): "Session host checks passed.", exit 0. It ran on the code of commit 378400f. The commits after it change only this notes file.
- From its output: engine tests "# tests 81", "# pass 81", "# fail 0"; the 13 Java suites pass with the counts given above; "PASS: 75 exporter and publisher preflight checks"; "PASS: 10 independent PUZ import checks"; the six Javet V8 host programs report passed; the frozen traces report `"passed": true, "failures": [], "cases": 46`.
- After it: `git status` clean, no process of mine left running.

## Open questions

- Should a possible repeat that was dismissed keep the Repeats row green (now: Passed, "No repeated words · 1 dismissed")?
- Should SET with ASSET and CAT with CATCH be allowed to appear as possible repeats (decision 11)?
- ProjectStatus and HANDOFF.md are not updated by me: the helper rules forbid editing them; the coordinator does the checkpoint.
