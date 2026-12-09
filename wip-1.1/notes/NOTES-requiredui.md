# NOTES-requiredui (REQUIRED helper, wave 2)

Started: Wed Dec 9 17:40:59 UTC 2026 (`date -u`). Worktree `/home/user/wt/requiredui`, branch `wt/requiredui`, base 72b31b0.

Assignment: `wip-1.1/briefs/22-required.md` with `00-common.md` and `20-common-wave2.md`.

Every picture named here is a host render (Robolectric harness, `bash tooling/ui_shots.sh`), opened with the Read tool before it was described. Nothing was run on a phone or an emulator.

## Status

- [x] Stage 0: read the briefs, plan section 6, HANDOFF section, API.md "Required Words", NOTES-required, NOTES-foundation, NOTES-quality (what other work must match), `tooling/ui_host/README.md`.
- [x] Baseline before any change (17:50 UTC): `node engine/build.mjs` (bundle 426111 bytes), `bash tooling/cloud_session.sh compile` "Compiled 71 sources.", `python3 tests/run_java.py` 19 suites pass.
- [x] Stage 1 (18:10 UTC): model `RequiredWords.java`, `Puzzle` and `ProjectStore` fields, `FillRequest` required field. Compile "Compiled 72 sources.", `python3 tests/run_java.py` 19 suites pass (an empty list changes no request, so the recorded `FillFlowTest` exchange replays as before).
- [x] Stage 2 (18:25 UTC): recorder `tests/RequiredEngineCheck.java` (19 scenes against the real engine in host Javet), fixture `tests/fixtures/required/exchange-15.json`, `tests/RequiredWordsTest.java` added to `tests/run_java.py`. 20 suites pass.
- [x] Stage 3 (18:36 UTC, commit 32b6e90): `EngineController` planner calls, `RequiredWordsScreen.java`, `MainActivity` hooks (menu entry, screen, check, apply, Quality rows, pause). The exchange was recorded a second time after a deliberate change to the text of a list problem (48 calls, 574032 bytes).
- [x] Stage 4 (18:36 to 19:00 UTC, commits 32b6e90, c11af57, 714b72c): host scenarios `required` and `required-options`, looked at on `phone` and `narrow`. The extended scenario found a defect, fixed in c11af57 (see "Defect found by the scenario").
- [x] Stage 5 (19:02 to 19:10 UTC): final verification on commit 714b72c (see "Verified"), these notes, final commit.

## What was built, by file

Mine (new):

- `android/app/src/main/java/com/jon/crosswordstudio/RequiredWords.java` (817 lines): the model, no views. The list (`lines`, `edit`, `word`, `limit`, `clearLimits`, `signature`), the reading of the engine's `requiredCheck` (`Check`, `Line`, `Diagnostic`, `Relax`, `accept`), the planner command (`command`), the reading of planner answers (`Snapshot`, `Result`, `Placement`, `Basis`), applying (`apply` on the current grid, `open` as a new puzzle), what fill requests carry (`require`, `held`, `protect`), Quality rows (`qualityRows`, `qualityNote`), saving (`encode`, `decode`, `copy`).
- `android/app/src/main/java/com/jon/crosswordstudio/RequiredWordsScreen.java` (429 lines): the screen. Its `Host` interface is implemented in `MainActivity.showRequiredWords()`.
- `tests/RequiredWordsTest.java` (690 lines): part one on the model and saving (131 assertions), part two 19 scenes replayed from the recorded exchange (378 assertions). In `tests/run_java.py`.
- `tests/RequiredEngineCheck.java` (197 lines): runs the same 19 scenes against the real engine in host Javet, and records the exchange with the argument `record`.
- `tests/fixtures/required/exchange-15.json` (48 calls, 574032 bytes): the recorded exchange (grid open-15-2, Curated, Advanced; the catalog is the first four 15 x 15 layouts of `tests/fixtures/layout-catalog.json`).
- Host scenarios `required` and `required-options` in `tooling/ui_host/java/com/jon/crosswordstudio/uihost/Scenarios.java` (a shared file, see below).

## Every edit outside my own files

- `Puzzle.java`: three fields after `overused` (`requiredText`, `required`, `requiredOptions`, with one comment line); `RequiredWords.copy(this, p);` in `copy()`; `RequiredWords.copy(latest, this);` in `preserveAuthoringFrom` (the list is authoring state: Undo and Redo keep it).
- `ProjectStore.java`: `RequiredWords.encode(p, data);` with one comment line in `encode`; `RequiredWords.decode(data, p);` in `decode`; `RequiredWords.copy(embedded, p);` in `importFile` (the branch where the outer grid differs from the embedded project).
- `FillRequest.java`: in `start()`, inside `if (command.has("policy"))`, a comment and `RequiredWords.require(command, p);`; in `improve()` the `cells` are `RequiredWords.held(p, p.hardCells())`; `repair()` passes its request through `RequiredWords.protect(request, p)`. `FillRequest.key` needed no edit: the key is the whole command, so the list is part of it.
- `EngineController.java`: `submitRequired(spec, listener)` (one line over `submitPlanner(spec, listener, "required")`); `requiredCheck(command, callback)`; the fallback text of `themeError` gains "Required words search failed." for the `required` op.
- `MainActivity.java`: field `requiredView`; the string "Required words" in the Construction array of `showMenu` and `case "Required words": showRequiredWords(); break;` in `menuAction` (nothing else there); new methods `showRequiredWords`, `requiredCommand`, `checkRequiredWords`, `applyRequiredWords`; in the `showQuality` host `themeRows()` and `themeNote()`; in `onPause` `if (requiredView != null) requiredView.pauseSearch();`.
- `tests/run_java.py`: `'RequiredWordsTest'` appended to the `tests` list.
- `tooling/ui_host/java/com/jon/crosswordstudio/uihost/Scenarios.java`: helper `shows(ui, part)`, scenarios `required` and `required-options`.
- Not touched: `ThemePlannerView.java`, `ThemePlans.java`, `QualityScreen.java`, `QualityOverview.java`, `GridView.java`, `SettingsScreen.java`, the status row, `buildUi`, anything under `engine/`, `HANDOFF.md`, `wip-1.1/`.

Merge notes for the coordinator: `tests/run_java.py` (the `tests` list) and the `showMenu`, `menuAction`, `showQuality` host and `onPause` lines of `MainActivity.java` are single lines other helpers may also edit, so they need a union merge. The same holds for the static block of `Scenarios.java`.

## What other work must match

- Puzzle fields: `Puzzle.requiredText` (String, the list as typed), `Puzzle.required` (`List<RequiredWords.Word>`, the lines the engine read as answers, each with its limit), `Puzzle.requiredOptions`.
- Project keys, written only when set: `requiredText`, `requiredWords`, `requiredOptions`. A project without them opens with an empty list and saves back without them.
- `FillRequest.start` adds `required` only when the command has a `policy` (that is, `"solver":2`) and the list is not empty. Requests without a list are byte for byte what they were (the recorded `FillFlowTest` exchange replays unchanged), and Legacy / fast commands are the same with and without a list (asserted).
- `EngineController.submitRequired` and `EngineController.requiredCheck`.
- `MainActivity` screen name `"required"`.
- Quality: rows arrive through `QualityScreen.Host.themeRows()` and the note through `themeNote()`. A word that is in the grid is a passed row, so it shows under "Show passed checks and statistics".

## Decisions to confirm

1. The puzzle stores the list as typed and the engine's reading of the valid lines. Fill requests send the stored reading (never a line the engine could not read). The check and the planner get every raw line, so the engine is the only normalizer.
2. A removed line releases its word at once. A new line becomes required when the engine's check returns (250 ms after the last key, and at once when the screen is left). A late answer is accepted on any screen and asks for a new fill when the grid is showing.
3. Per-word limits (direction, or a pin to one answer by number) travel into later fill searches. The planner's other controls (Direction, Exact symmetry, No crossings, List order) are for the placement search only. Pins are sent only for the current grid and are cleared in a puzzle opened from a new layout.
4. Apply enters the required answers with `setManualToken`, not with `Puzzle.keep`. Reason: `Puzzle.keep` records the word in `acceptedWords` when a letter came from automatic fill, and `VocabularyTracker` counts those as kept automatic fill; a required word is the constructor's own answer. "Lock on Apply" (off by default) then calls `Puzzle.lock` for each placed word. Required words never become theme placements. This differs from the brief's mention of `Puzzle.keep`.
5. Improve and Repair: the engine's planners for those do not read `required`, so the app holds the squares of answers that show a required word (Improve `cells`) and adds entered required answers to Repair's `protectedCells`. A required word that is not in the grid is not added by Improve or Repair.
6. A rebus required word can only be placed by the planner (Apply then enters the rebus square). Until then an ordinary fill reports the engine's proof ("... does not fit the locked letters of any answer it may use").
7. Scope offers this grid, new 15 x 15 and new 21 x 21. The gallery scope is not offered (the brief names the current grid and new layouts).
8. A puzzle opened from a new layout keeps the source puzzle's title, author details, theme list, vocabulary and fill settings, and carries the list. The source puzzle is saved first and left as it is. There is no Undo into the old puzzle (as with a theme plan for a new layout).
9. A list of more than 40 lines: the count line reads "41 of 40" with the engine's sentence, the three search buttons stay disabled, and every valid word is still required in fills (the engine's `start` accepts them). Nothing is cut off silently.
10. The list check is asked with the Anywhere controls, so a proof against exact symmetry appears when Symmetric is pressed with "Exact symmetry" on, not while typing.
11. A list the entered letters cannot hold makes the status row report no fill, with the existing proposal that changes entered answers (seen after Undo in `required-undone.png`: "× No fill", "Fill · changes 77 answers"). This follows from "every later search carries the list".
12. Apply on the current grid keeps blocks and locks only; entered letters that are not locked may be replaced by the fill (as a theme plan does). It is one Undo step with a checkpoint "Before applying required words".

## Verified, with commands

All on the final code (commit 714b72c), 19:02 to 19:06 UTC, in this worktree:

- `bash tooling/cloud_session.sh compile`: "Compiled 75 sources."
- `python3 tests/run_java.py`: exit 0, all 20 suites pass. Among them: "PASS: 44 clue and theme AI contract checks." (`ClueAiTest`), "PASS LockModelTest: 2274 assertions", "PASS FillFlowTest: 345 assertions on the flow at 15x15 and 21x21, 698 on the recorded engine exchange.", "PASS OnePointZeroTest: 6960 assertions", "PASS RequiredWordsTest: 131 assertions on the model and saving, 378 on the recorded engine exchange."
- `java -cp build/model-regressions:.build-tools/json-20240303.jar:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar com.jon.crosswordstudio.EngineFlowCheck .`: "PASS EngineFlowCheck: 146 checks against the real engine, 34 searches in 31 s, 35 s in all." (an earlier run of the same code printed 147 checks; the count depends on timing inside that check, which is not mine). Not recorded.
- The same class path with `com.jon.crosswordstudio.RequiredEngineCheck .`: "PASS RequiredEngineCheck: 179 checks against the real engine, 30 searches in 20 s, 25 s in all." Recorded twice during the work (`record`), not at the end.
- `bash tooling/ui_shots.sh required required@narrow required-options required-options@narrow`: "4 of 4 scenario runs passed in 147 s", every snapshot "0 check findings".
- `bash tooling/ui_shots.sh menu`: passed; "Required words" is in the Construction group above "Theme workshop / word placement" (`menu-1.png`). The run reports one ELLIPSIZED finding in the status row behind the menu ("No answer that fits the fixed letters and the selected wo..."), in a project without a list; that row is not part of this work.
- Em dash scan (U+2014) of every file changed since 72b31b0 and of this file: none.
- `git diff 72b31b0 -- engine` is empty, so no engine test file is affected and none was run.
- NOT run, as instructed: `bash tooling/cloud_session.sh check`.

Acceptance cases and where each is tested (all against the real engine in `RequiredEngineCheck`, and replayed in `RequiredWordsTest`):

| Case | Scene | Result |
| --- | --- | --- |
| Invalid, duplicate, too short and too long lines, unbalanced rebus brackets | 1 | "11 of 40 · 1 custom · 5 to fix" with the engine's sentence for each |
| Current grid, mixed lengths | 3 | 3 fills, each holds JUKEBOX, QUIZSHOW, ZEBRA, CAFES |
| Apply and Undo, Redo | 4 | applied, undone, redone; the list survives Undo |
| Inclusion through background fill and New fill; a removed word is released | 5, 6 | New fill gives a different fill that holds all four |
| Exact symmetry with equal-length pairs | 7 | Paired 4/4 |
| Preferred symmetry with unmatched lengths; exact is proved impossible | 8 | fills with Paired 1/3; "Exact symmetry needs a partner of the same length for every word", offer "Prefer symmetry" |
| Spread; Symmetric + spread | 9 | 3 fills each |
| Down only | 10 | every word Down |
| Per-word limits, wrong pin, no crossings, list order | 11 | proofs with the offers "Remove pins" and "Any order" |
| A custom phrase and a rebus | 12 | QUIZJOCK (custom) and [STAR]WARS placed; New fill afterwards keeps them |
| Forty words; forty-one | 13 | forty: 1 fill, Paired 38/40; forty-one: "A list holds at most 40 required words. This one has 41." |
| Allowance ran out against proved impossible | 14 | "? No fill in m:ss · not a proof" (the test alone sets `budgetMs` 300) against "JUKEBOXES has no answer of 9 letters to go in." |
| Existing locks and a placed theme answer kept; Lock on Apply; locked elsewhere | 15 | kept; proof "COSMIC is locked at 1 Across, where its limits do not allow it." with the offer "Free word directions" |
| A stale result | 16 | stale and refused after a line is removed, a limit changes, a letter is typed or a block changes; a title or a clue does not make it stale |
| Cancel | 17 | "Stopped · 0 fills" |
| New layouts | 18 | 3 generated layouts; `open` makes a new puzzle carrying the list |
| Legacy / fast | 19 | the planner still answers; fill commands are identical with and without a list |
| Save, reload, a 1.0 project | model part | round trip; `project-1.0.0-15.json` and `-21.json` open with an empty list and save back with every other key as it was (`acceptedWords` of the 21 fixture is left out of that comparison because the existing reader has always dropped its 24-letter word); IPUZ standard fields and PUZ bytes are the same with and without a list |

Seen in host renders (phone 412 x 915 dp and narrow 360 x 640 dp):

- `required-empty`: the field with the hint, three disabled buttons, "More".
- `required-list`: seven pasted lines; "7 of 40 · 1 custom · 2 to fix"; the two problems in red; "Custom, this puzzle only: QUIZJOCK".
- `required-results-1`, `required-more-1`, `required-more-2`: three cards with mini grids (required squares tinted, their letters drawn), the summary line, the places in bold, "Apply"; the More section with Scope, Direction, four toggles, "Symmetric + spread", the word chips.
- `required-proof`: "× Proved impossible", the engine's sentence, "Prefer symmetry", "New layouts".
- `required-applied`: the grid after Apply with "✓ Fill".
- `required-quality`: Puzzle quality, "Theme and Required Words", "All 4 required words in the grid", one passed row per word with its place.
- `required-legacy`: after a restart with Legacy / fast set, the saved list, "4 of 40", "Legacy / fast fills do not keep these words".
- `required-word`: the dialog of one word (Any, Across, Down, the answers of its length, Remove from list).
- `required-preview`: the large grid with each placement on a line, "Close", "Apply".
- `required-locked`: after Apply with Lock on Apply, the three words carry padlocks.
- `required-undone`: after Undo the old letters are back and the list still applies (decision 11).
- `required-cancelled`: "Stopped · 0 fills", "Search again".
- `required-new-1` and following: results for new layouts. Two runs gave three layouts ("3 fills · 0:23 · 3 provisional", each card starting with "!" and naming the missing pangram letters); the final phone run gave "? No fill in 0:19 · not a proof" with the engine's sentence "No new layout with a checked fill was found within the allowance (8 layouts built from 120 tries). This does not prove that none exists." and "Search again". The seed is fresh for every search, so the runs differ.
- `required-opened`: a fill opened as a new puzzle, the required words entered and locked, "! Fill" with "× 25/26".

## Defect found by the scenario (fixed in c11af57)

The screen asks for its first reading of a saved list while it is being built, before `MainActivity.requiredView` holds it; `checkRequiredWords` compared the two and dropped the answer. Opening the screen with a saved list showed no count and left the search buttons disabled until the list was edited. Fix: the screen guards its own answers (a serial number and a `left` flag set when it is taken off the window); `MainActivity` only checks that the screen is showing. The scenario `required` now ends with a restart and waits for "4 of 40".

## Measurements

- Planner searches on the host (open-15-2, Curated, Advanced, both requirements): 0.1 to 1.2 s for 3 to 40 words on the current grid. `RequiredEngineCheck`: 30 searches in 20 to 27 s over four runs.
- New layouts (scope `generate`, 15 x 15): TOKENING, STEPONTO, MEDICAL gave 3 layouts in about 5 s in a Node probe with four known layouts, 23 s and 28 s in two harness runs with the app's catalog, and no layout in 19 s in a third harness run. JUKEBOX, QUIZSHOW, ZEBRA ended `budget_exhausted` after 36 s in a Node probe ("1 layouts built from 120 tries"). Generation is uneven and never proves that no layout exists; the screen says so.
- 21 x 21 new layouts were not measured.

## Labels added (exact text)

Menu and screen: "Required words" (menu item in Construction, and the screen title). The existing "‹ Grid" is reused for the back button.

List: hint "One answer per line"; "Clear"; dialog "Clear the list?" with "Clear" and "Cancel"; count line such as "4 of 40", "7 of 40 · 1 custom · 2 to fix", "41 of 40"; "The list could not be checked."; problem lines are the engine's own sentences, with the line number in front ("5 · ZEBRA is listed more than once.") unless the sentence starts with "Entry "; "Custom, this puzzle only: " followed by the words; "Legacy / fast fills do not keep these words".

Actions: "Anywhere"; "Symmetric"; "Spread out"; "More"; "Less"; "Scope"; "This grid"; "New 15 × 15"; "New 21 × 21"; "Direction"; "Either"; "Across"; "Down"; "Exact symmetry"; "No crossings"; "List order"; "Lock on Apply"; "Symmetric + spread"; "Words"; word chips "WORD · Any", "WORD · Across", "WORD · Down", "WORD · 17 Across"; word dialog title "WORD" or "WORD · custom" with the items "Any", "Across", "Down", the answers of that length ("16 Across"), "Remove from list", and "Cancel".

Progress and results: "Searching…"; "Searching 0:07 · 2 fills"; "3 fills · 0:12"; "3 fills · 0:23 · 3 provisional"; "× Proved impossible"; "? No fill in 0:45 · not a proof"; "! Cannot search"; "Stopped · 2 fills"; "Cancel"; card line "✓ Pangram 26/26 · Repeats 0 · Quality 69 · Paired 0/4 · Spread 70%" (it starts with "!" and names the missing letters, "! Pangram 25/26 (Q) · ...", when a requirement is not met; "Score" stands for "Quality" with source scores); places "38D JUKEBOX · 16A QUIZSHOW" ending " · +N" when there are more than eight; layout name "New 15 × 15 layout 5"; "Apply"; "Open as new puzzle"; preview title "Fill 1" (with " · " and the layout name for a new layout); placement lines "16A TOKENING · paired", " · unpaired", " · custom"; "Close".

Failure: the engine's sentences as given; suggestion buttons "Prefer symmetry", "No symmetry", "Allow crossings", "Any order", "Either direction", "Free word directions", "Remove pins"; "Search again"; "New layouts".

Puzzle quality: rows "WORD · 16 Across" with the detail "Required word" (plus " · custom", " · limit Down", " · locked"); "WORD is outside its limit"; "WORD is not in the grid"; "1 list line is not an answer", "N list lines are not answers"; row action "Required words"; notes "1 required word in the grid", "All N required words in the grid", "X of N required words in the grid", "1 list line to fix", "N list lines to fix".

Errors (shown only when something fails): "The search could not be prepared. " followed by the reason; "The fill could not be applied."; "Required words search failed."; "The search failed."; "Not a checked fill."; "Incomplete fill data."; "This fill is for another layout."; "This fill is for the current grid."; "This fill is for another grid size."; "Unsupported grid size."; "The grid or the list changed after this fill was found."; "The list changed after this fill was found."; "The grid changed. Search again."; "The locked letters changed. Search again."; "The fill has an empty square."; "The list is empty."; "WORD is missing from this fill."; "WORD is not a whole answer in this fill."; "WORD is outside its limit in this fill."; "The fill does not match the grid and its locked letters."

Checkpoint name: "Before applying required words".

Spoken descriptions: "More. Collapsed"; "Less. Expanded"; chips "This grid, on" or "Exact symmetry, off" (the label, then ", on" or ", off"); "WORD, limit Any. Change" (with ", custom"); "Fill 1. " followed by the summary sentence and " Preview"; "Apply fill 1"; "Open fill 1 as new puzzle".

No existing label was changed.

## Not done, and known limits

- Revealer position, pins to a row, a column or a region, and the gallery scope are not offered. A word can be limited to Across, Down, or one answer of the grid.
- A pin names an answer by number. After a block change or an Undo that renumbers the grid the pin can point at another answer; the engine then reports the proof with the reason `pin`, and the screen offers "Remove pins".
- New layouts are slow and uneven (see Measurements). 21 x 21 new layouts were neither measured nor rendered.
- The scenarios use a fresh seed for every search (as the app does), so the fills in the pictures differ from run to run, and the new-layout step sometimes ends without a layout. The scenario passes in both cases and opens a fill only when there is one.
- `MainActivity.requiredView` keeps a reference to the last screen after it is left (harmless; it is only used to pause a search).
- A fill that turns stale while the screen is open is dropped without a message when Apply is pressed. On this screen only a list change can make it stale, and that drops the results at once.
- Not tested on a phone or an emulator: touch behaviour, the keyboard over the list field, TalkBack, timing on a device. Everything above is host Javet or a host render.
- `HANDOFF.md` and ProjectStatus were not updated: helpers must not. The coordinator does that.

## Commits on `wt/requiredui`

- e6f1afa Required words: the model, the puzzle fields, saving, and the list in fill requests
- 7d1b157 Required words: scenes against the real engine, the recorded exchange and the host test
- 32b6e90 Required words: the screen, the engine calls, the menu entry, Quality rows and the host scenario
- c11af57 Required words: the list is read when the screen opens with a saved list; the scenario shows Quality rows and a restart with Legacy / fast
- 714b72c Required words: a second host scenario for the paths behind More
- The commit after 714b72c holds only these notes.
