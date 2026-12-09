# NOTES-clues (CLUES helper, wave 1 second start)

Started: Wed Dec 9 13:36:59 UTC 2026 (`date -u`). Worktree `/home/user/wt/clues`, branch `wt/clues`, starting commit 0753ae0.

Assignment: `wip-1.1/briefs/03-clues.md` with `00-common.md`. Specification: `docs/PLAN-1.1.md` section 7, `docs/CLUES-AND-AI.md`, `wip-1.1/README.md` section 4 item 5.

## State found at the start

- The interrupted helper's work (commit a172089) is on the branch: `ClueAppearance.java`, `ReferenceLookup.java`, `ReferencePanel.java`, rewritten `ClueListView.java`, `ClueEditorView.java`, `ReferenceTools.java`, 5 lines each in `MainActivity.java` and `SettingsScreen.java`.
- `bash tooling/cloud_session.sh compile`: "Compiled 47 sources." `python3 tests/run_java.py`: the 11 suites pass (ClueAiTest 44 checks).
- No test of the lookup, no test of the density numbers, no notes from that helper.

## Review of the inherited code (what was judged, what was kept, what was changed)

Lookup (`ReferenceLookup.java`, `ReferenceTools.java`), stage 1, done:

- Kept: the request (the 1.0 GET, address = fixed base + answer, validated twice: when built and again by the transport), LRU cache bounded by answers (150) and rows (30,000), one job per answer, 400 ms debounce for automatic lookups, two requests at a time with the transport's two threads, stale results kept in the cache but shown to nobody, the gate read when asked, when sent and when the result arrives, `optOut` abandoning requests under way.
- Changed, failure handling. The inherited code paused every automatic lookup for 15 s after any single failure (then 60 s, then 5 minutes). Whether Crosshare answers an unknown word with an empty list or with an error status is not known here (no request may be made from this session), and a constructor's theme answers are exactly the words an archive may not hold. So a failure is now classified by what the transport saw: no response at all (offline, timeout), 429, 503 or a Retry-After header pause everything as before; any other unusable response (404, 500, a body that is not the list, a body over 2,000,000 bytes) counts against that answer only, which is not asked for again automatically for 5 minutes; three of those in a row pause everything too. `Receiver.failed` now carries the HTTP status for this.
- Changed: a wait the service asked for (Retry-After, and at least 5 minutes for 429) is kept apart from the back-off, so a later manual success or a later shorter pause cannot shorten it (the inherited code overwrote `pausedUntil` on every failure and cleared it on every success).
- Changed: the HTTP request is now one static method, `ReferenceTools.attempt(url, opener, open)`, that never throws and takes the connection from an `Opener`. The app's opener is `URL.openConnection`; the host suite passes a stand-in `HttpURLConnection`, so the method, headers, body, redirects, timeouts, size bound and status handling are tested without a network.
- Changed: the words the views show moved to a pure class, `ReferenceText`, so the host suite pins every state. The headline now names the source ("8 NYT clues · latest 2023 · Crosshare").
- Added: `ReferenceTools.settingFor(channel)`, `disclosure(key)`, `disclosureTitle(key)` (pure, tested); `USER_AGENT` is package-visible for the test.

All clues (`ClueAppearance.java`, `ClueListView.java`), stages 2 and 3, done:

- Kept: the three densities and their presets, the four keys and their ranges, the 1.0 fallback, the two-column row (answer, then an inline clue field with no platform text field background and no font padding), the density button in the tools row, filters, search, Across and Down headings, autosave as typed, the stale-clue guard (a changed answer keeps the signature the clue was written for; "!" mark, "Review: written for X." and "Use for current answer"), the Drafts button for retained drafts, a tap on the answer opening the workshop, Previous, Next and Next unfinished, the remembered filter and last view.
- Fixed: the header switch ("One clue" | "All clues") set its side padding before its inset background, and a view takes its padding from its background (`InsetDrawable.getPadding` reports the insets), so the text of both parts had no side padding and the top and bottom insets became padding. The padding is now set after the background.
- Changed: the row's space above and below the text is computed by `ClueAppearance.spacePx`, the same arithmetic the reported numbers use, instead of a copy in the view. The reference bar's height is `ClueAppearance.REFERENCE_DP`. The view switch takes its height from `HEADER_DP`.
- Changed: the reference line's words come from `ReferenceText.line` (pinned by the lookup suite) instead of a second copy in the view.
- Added: with the reference line on, the row the list opens on (the grid's selected entry) is looked up like any selected row; before, the bar stayed empty until a field was focused.
- Added: "Text and spacing…" in the density button's menu: text size (11 to 24 sp), row padding (0 to 16 dp), least row height (20 to 72 dp), one step at a time, saved under the ClueAppearance keys and applied to the list behind at once; Reset returns the three to the chosen density.
- Changed: the hint of an empty clue field is "Clue" (it was "Clue for 12 Across" in every empty row; the row's label stays in the content description).
- Changed: the answer column. It is as wide as nine answers in ten need, between 26 and 42 percent of the row, as inherited. An answer longer than that used to wrap under its number; now its own row gives it the room it needs, up to 42 percent, and its clue starts further right. Room is kept for the widest of the three status marks, so a row keeps its shape when its clue is written. An answer that needs more than 42 percent of the row still wraps after its number.
- Changed: the search field's hint is "Search". It was "Search answers and clues", which was cut on a 360 dp phone ("Search answers and clu" in the rendering) and has less room still when the Drafts button shows. The content description still says "Search answers and clues".

Clue workshop (`ClueEditorView.java`), `ReferencePanel.java`, `SettingsScreen.java` rows: read again and kept as inherited apart from the stage 1 changes to the panel. The workshop shows the references inline under the draft, automatically once "Auto" is on (the disclosure is asked once, at that moment, and the box shows what was decided, also when the dialog is dismissed), or for one answer when "Clue history" is tapped; "XWord Info" stays. The 1.0 sentence under each answer's results ("Only this answer is sent to Crosshare. Your draft clue stays on this device for the wording comparison.") and the 1.0 hint under the clue field are gone and nothing stands in their place; the details are in Settings, "Clue reference source and privacy", and behind the history window's "Source". The lookup suite checks the sources for this.

## Log

- 13:37 Read the briefs, PLAN section 7, CLUES-AND-AI.md, wip-1.1/README.md sections 3 to 5, AGENTS.md, HANDOFF.md top and phase table, the inherited sources and their 1.0.0 versions (`git show v1.0.0:...`).
- 14:15 Stage 1 committed (c52c204): `ReferenceLookup.java`, `ReferenceTools.java`, `ReferencePanel.java` changed, `ReferenceText.java` and `tests/ReferenceLookupTest.java` new, `tests/run_java.py` lists the suite.
- 14:40 Stages 2 and 3 committed (21314c5, then e692aa6 and 5fd6a27): `ClueAppearance.java` (`REFERENCE_DP`, `px`, `spacePx`, `visibleRows` with the reference bar, exact line height), `tests/ClueAppearanceTest.java` new and listed in `tests/run_java.py`, the `ClueListView.java` changes above, two menu entries in `MainActivity.java`.
- 14:45 to 15:00 Stage 4, host renderings. The HARNESS helper's tool can render another checkout (`--root`), but it writes its output into its own worktree, which I may not write to. So I took a copy of the tool (`git -C /home/user/wt/harness archive 48f354a tooling/ui_host tooling/ui_shots.sh` unpacked under `/tmp/clues-scratch/harness`, with a `.build-tools` link to the shared cache) and ran it there on this worktree. Nothing was written into any worktree and nothing was downloaded: all 28 pinned Robolectric jars were already in the shared cache and marked verified (checked with a script before the first run). The renderings found one defect (rows 26.3 dp tall in Dense, see below), fixed in 6a884a7.
- 15:00 The one full host check started (`bash tooling/cloud_session.sh check`); its result is under Measurements.
- 15:08 to 15:16 Stage 5, the answer column. In the renderings an answer longer than nine in ten of the answers wrapped under its number, which made its row two lines tall (two of the first 31 rows of the sample project). `ClueListView.sizeColumns` now gives such a row a wider answer cell, up to two fifths of the row, so the answer stays on one line and its clue starts further right; only an answer that needs more than two fifths wraps. Tried first on a scratch copy of the tree (`git archive 6a884a7` plus the changed file) with the rendering tool, then applied here (1f3ce07).
- 15:28 to 15:33 Renderings on a narrow phone (360 x 640 dp) and at font scale 1.3 (run 6: `all-clues@narrow all-clues@bigfont all-clues@narrow+bigfont clue@narrow clue@bigfont`, 5 of 5 passed in 155 s, on 1f3ce07 with only this file uncommitted). The tool's own checks reported nothing on the ten pictures. I opened four of them and saw one flaw, the cut search hint, and changed it.

## Decisions

- D-C1. Failure classes for the lookup as described in the review above (network or service failure pauses all automatic lookups; an answer's own unusable response does not). Reason: an archive miss must not stop references for the rest of the grid; being offline must not cost a request per answer. Coordinator to confirm.
- D-C2. HTTP 404 is "unavailable" for that answer, not "no results": it cannot be told apart from a moved endpoint without asking the service, and "no results" must not be shown for a lookup that did not work.
- D-C3. The cache stays in memory only (150 answers, 30,000 rows, gone when the process ends), so there is nothing persistent to clear and no clear action was added. The About text says so.
- D-C4. User-Agent "CrosswordStudio/1.1 (single-answer clue reference)" (1.0 sent "CrosswordStudio/0.2 (...)"; the inherited code had already changed it). Method, address, Accept header, timeouts and the no-redirect rule are 1.0's.
- D-C5. The 1.0 switch. `clueListCompact` is read only while `clueDensity` is absent: true opens Dense, false opens Normal. 1.0 wrote that key every time the list was left, and its default was false (Roomy), so false does not show that the user chose roomy rows. A 1.0 user who never chose Compact therefore opens Normal (34 dp rows, half of the 1.0 Roomy row), not Dense; a user who chose Compact opens Dense. Kept as inherited because GRID's `Appearance.clueDensity` copies exactly this rule and the two must agree. If Dense should open for everyone, drop the `false` branch in both places. Coordinator to confirm.
- D-C6. Direct access. "Reachable directly" cannot be met inside the four `MainActivity` methods: the main screen's Clues button opens the view used last (a requirement of its own). The menu now has a group "Clues" with "All clues" and "Individual clues" (the plan's names), calling `showAllClues()` and `showClueWorkshop()`. This is an edit outside my files, listed below. The lines were placed so they do not touch the menu lines FOUNDATION had changed at its commit cde7e68. Wave 2's accordion menu can fold the two entries into "Clues & review".
- D-C7. "Text and spacing…" lives in the list as well as (later) in GRID's Appearance screen, so the three values can be set on this branch alone and seen on the rows while they change. Both write the same keys with the same bounds.
- D-C8. Presets, key names, ranges and the fallback rule in `ClueAppearance` are unchanged from the inherited file, because GRID copied them (`/home/user/wt/grid/.../Appearance.java` at ff3ebfd: `cluePreset`, `clueDensity`, `CLUE_*` ranges). Additions only: `REFERENCE_DP`, `px`, `spacePx`, `visibleRows(view, scale, divider, referenceBar)`; `LINE` is now exactly 2400 / 2048 (it was 1.172).
- D-C9. No new preference key was added in this session. The keys in use are listed under "What other work must match".
- D-C10. `docs/CLUES-AND-AI.md` still describes 1.0 (lookups only on request, 32 answers in memory). It is not among my files, so it is unchanged; replacement text is proposed at the end of these notes.
- D-C11. ProjectStatus and `HANDOFF.md` are not updated from this worktree: `00-common.md` forbids a helper to edit another repository or `HANDOFF.md`. The coordinator records this work when it integrates.

## Measurements

- The whole host suite, run once: `bash tooling/cloud_session.sh check`, started 15:00:47 UTC, ended 15:23:56 UTC, exit code 0, last line "Session host checks passed." (23 minutes; the load average was about 20 on four cores). Engine tests: 79 of 79 pass. The Java suites, the export suite, the six V8 harnesses, the two benchmarks and the phase two verification passed, and the frozen traces stage printed `"passed": true, "failures": [], "cases": 46`.
- What that run covered, exactly. It was started on commit 6a884a7. I applied the answer column change to `ClueListView.java` while its engine tests were still running, on the reasoning that no stage that reads a Java source had begun; the engine stage ended a third of a second later, so this was closer than I intended and it would have been cleaner to wait. The file times settle what ran on what: the changed file was written at 15:15:15.003, the engine test output was last written at 15:15:15.347, and the Java stage's output file was created at 15:15:15.587. The Java stage therefore compiled the changed file (the `ClueListView.class` it wrote at 15:15:27 contains the call `lastIndexOf`, which only the changed source has) and passed all 13 suites on it. The engine build and engine tests do not read Java sources (a script read the 78 script and data files under `engine/` and `tooling/fill_baseline.py`: none names `.java`, the app's source folder or `ClueListView`), and `git diff --name-only 6a884a7 HEAD` lists only `ClueListView.java` and this file. So the check's result holds for commit 1f3ce07, although the run was started one commit earlier.
- After the check, one more source change: the search hint (one string in `ClueListView.java`, commit 6ed89e0). The check was not run again for it. Run on the tree that became 6ed89e0 (15:31 to 15:32 UTC): `bash tooling/cloud_session.sh compile` printed "Compiled 50 sources." and `python3 tests/run_java.py` passed 13 suites, with "PASS: 69746 clue reference lookup checks (no network)." and "PASS: 49168 clue list appearance checks (computed, not measured on a screen)." `python3 tests/submission/run.py` passed on 1f3ce07 at 15:26 (75 exporter checks, 4 exports, 10 import checks); it compiles five sources that are not mine and that did not change. The same three commands are run once more on the last commit before the report is sent; the report carries that result.
- Earlier, `python3 tests/run_java.py` (14:39 UTC, on the tree committed as stages 2 and 3): 13 suites pass. "PASS: 69746 clue reference lookup checks (no network)." and "PASS: 49166 clue list appearance checks (computed, not measured on a screen)." (The lookup suite had 69631 checks at stage 1; the source checks added the rest.)
- Mutation check of the lookup suite (scratch script `/tmp/clues-scratch/mutate.py`, not in the repository: copies the sources, breaks one guarantee, compiles, runs the suite): 35 mutations, 35 killed, 0 survived. The first run had 1 survivor (the response size bound: the oversize body was not valid JSON, so the parser refused it anyway); the test now uses a body that parses, at the bound and one byte over. After the source checks were added (no clue view says what a lookup sends, the 1.0 sentences are gone, only the lookup files name the service's host), three more mutations were run against them and killed; the first 35 were not run again.
- Mutation check of the appearance suite (same script, `python3 /tmp/clues-scratch/mutate.py ClueAppearanceTest`): 21 mutations (presets, default, fallback, bounds, key name, row and heading arithmetic, reference bar, chrome, and four in `ClueListView.java`). First run: 20 killed, 1 survived (one navigation button given a literal height; the suite only checked that the constant was used somewhere). The suite now counts the uses; the four list mutations were run again and all were killed.

### Density numbers (computed, not measured on a screen)

Command: `python3 tests/run_java.py`, suite `tests/ClueAppearanceTest.java`, which prints this table and asserts every number in it:

```
All clues rows, computed from the layout dimensions (not measured on a screen). Viewport 412 x 915 dp, keyboard 300 dp, font scale 1.
                           row dp  text sp chrome dp       rows  rows+keyboard
  1.1 Dense                 24.00       14       132         31             18
  1.1 Normal                34.00       15       132         22             13
  1.1 Roomy                 48.00       16       132         15              9
  1.1 Dense + reference     24.00       14       160         30             17
  1.0 Compact               41.58       14    179.25         16              9
  1.0 Roomy                 68.98       16    179.25         10              5
  Section heading: 1.1 23.23 dp, 1.0 31.91 dp. Divider between 1.1 rows: 1 pixel (0.38 dp). A further line of a long Dense clue adds 16.41 dp.
  At font scale 1.3 (text scaled linearly): 1.1 Dense 27.33 dp, 27 rows, 16 above the keyboard; 1.0 Compact 47.15 dp, 14 rows, 8 above the keyboard.
```

What the numbers mean and rest on:

- "rows" is the count of whole one-line rows under one section heading at the top of the list, in a view 915 dp tall; "rows+keyboard" is the same in 615 dp (the activity is `adjustResize` in both versions, so the keyboard shortens the view and the navigation row stays above it). Status and navigation bars are not subtracted; they would take the same from every line of the table.
- 1.1: header 48, tools 40, navigation 44 dp (`ClueAppearance.HEADER_DP`, `TOOLS_DP`, `NAV_DP`; the suite checks that `ClueListView` lays out with these constants and with `spacePx`), heading 13 sp with 6 + 2 dp, rows with font padding off, a one pixel divider. The reference bar, when its setting is on, takes 28 dp.
- 1.0, from `git show v1.0.0:android/app/src/main/java/com/jon/crosswordstudio/ClueListView.java`: header 4 + 48 + 4, a counts line of 13 sp with 6 + 2 (taken as one line, the best case for 1.0), tools 46, navigation 2 + 46 + 4, heading 15 sp with 10 + 2, a Compact row of padding 1 + 1 around a 14 sp platform text field, a Roomy row of 4 + 4 around a 16 sp field of at least two lines. 1.0's default was Roomy.
- The platform text field's padding (10 dp above, 11 dp below) was read from the pinned framework jar in this session, not remembered: `python3 /tmp/clues-scratch/arsc.py <android-all jar> edit_text_inset_horizontal_material,edit_text_inset_top_material,edit_text_inset_bottom_material Widget.EditText,Widget.Material.EditText` printed 4dp, 10dp, 7dp and no minimum height in either style; `ninepatch.py` printed a content padding of 4 dp below for `textfield_default_mtrl_alpha.9.png` at every density (4, 6, 8, 12 pixels at 1x, 1.5x, 2x, 3x); `axml.py ... res/drawable/edit_text_material.xml` showed the inset around the nine-patches. The same scripts showed no padding in `list_selector_background` (the answer cell's background).
- Line heights are Roboto's, read in this session from `Roboto-Regular.ttf`, `Roboto-Bold.ttf` and `DroidSansMono.ttf` (the three have the same numbers; files from a Robolectric runtime another helper had unpacked under `/tmp`): 2048 units per em, ascender 1900, descender 500, highest point 2163, lowest 555. One line without font padding is 1.171875 of the text size; a single line with font padding is 1.3271484375.
- The row arithmetic in whole pixels (what the list does) agrees with the dp arithmetic (what is reported) to within two pixels a row over every text size, padding step, height step, seven screen densities and five font scales; on the reference screen (2.625 pixels per dp) a Dense row is 63 pixels, exactly 24 dp, and the count in pixels is also 31 and 18.
- Limits: a device whose default font is not Roboto has slightly different rows; Android 14 and later scale text by a table that is not exactly linear, so the font scale 1.3 line is approximate; rows with a second line (a review notice, a duplicate wording note) or a wrapped answer or clue are taller than one line. HARNESS measures 1.0 rows under Robolectric; its numbers can be laid next to these.

### Rows measured in a host rendering (HARNESS tool, Robolectric; not a device)

Command, from the scratch copy of the tool: `bash tooling/ui_shots.sh --root <tree> all-clues clue-rows@phone+nobars clue-rows`. The scenario `clue-rows` is the HARNESS helper's: it opens All clues for a saved 15 x 15 project, scrolls to the top and counts the rows that lie wholly inside the list (above the keyboard when it is shown). Two runs matter:

- Run 2 (14:52 UTC, 3 of 3 scenarios passed in 276 s): this worktree at 5fd6a27 with one uncommitted change, the three line fix for the status mark, which was committed right after as 6a884a7 (the tool's header says "5fd6a270264e (wt/clues), with 1 uncommitted changes"). This is the list before the answer column change.
- Run 4 (15:08 to 15:14 UTC, 3 of 3 passed in 307 s): a scratch copy of commit 6a884a7 (`git archive`) with the answer column change in `ClueListView.java`, made to try the change before it was applied here.
- Run 5 (15:18 to 15:23 UTC, 3 of 3 passed in 299 s): this worktree at commit 1f3ce07 with nothing uncommitted (the tool's `SOURCE.json` says so). Its `MEASURE` lines are the same as run 4's (compared with `diff`).
- Run 7 (15:33 to 15:38 UTC, `all-clues@narrow all-clues@narrow+bigfont clue-rows@phone+nobars clue-rows`, 4 of 4 passed in 290 s): this worktree at the last code commit, 6ed89e0, with nothing uncommitted. This is the list as it is now. Its `MEASURE` lines are the same as run 5's (compared with `diff`).

The `MEASURE` lines of runs 5 and 7, with run 2 beside them:

| device | project | density | row height dp (min, median, max) | rows | rows with the 300 dp keyboard | before the column change (run 2) |
| --- | --- | --- | --- | --- | --- | --- |
| 412 x 915, no system bars (list 782.5 dp; 482.3 with the keyboard) | no clues written | Dense | 24.0, 24.0, 24.0 | 31 | 18 | 29 and 18, tallest row 40.4 |
| same | no clues written | Normal | 33.9, 33.9, 33.9 | 22 | 13 | 21 and 12, tallest row 51.8 |
| same | no clues written | Roomy | 48.4, 48.4, 48.4 | 15 | 9 | 15 and 9, tallest row 67.0 |
| same | 46 of 78 clues written | Dense | 24.0, 24.0, 73.1 | 26 | 16 | 26 and 16 |
| same | 46 of 78 clues written | Normal | 33.9, 33.9, 87.6 | 19 | 12 | 19 and 12 |
| same | 46 of 78 clues written | Roomy | 48.4, 48.4, 104.4 | 14 | 9 | 14 and 8 |
| 412 x 915 with a 24 dp status bar and a 24 dp gesture bar (list 734.5 dp; 458.3 with the keyboard) | no clues written | Dense | 24.0, 24.0, 24.0 | 29 | 17 | 27 and 17 |
| same | no clues written | Normal | 33.9, 33.9, 33.9 | 20 | 12 | 19 and 12 |
| same | no clues written | Roomy | 48.4, 48.4, 48.4 | 14 | 8 | 14 and 8 |
| same | 46 of 78 clues written | Dense | 24.0, 24.0, 73.1 | 25 | 15 | 24 and 15 |
| same | 46 of 78 clues written | Normal | 33.9, 33.9, 87.6 | 19 | 12 | 18 and 12 |
| same | 46 of 78 clues written | Roomy | 48.4, 48.4, 104.4 | 13 | 8 | 13 and 8 |

(The variants "default" and "clueListCompact=true" gave the Dense numbers in both runs, as the fallback rule says they should. The tallest rows in the project with clues are a clue of four lines and the rows with a review notice.)

For 1.0 the HARNESS helper measured its own branch, which still has the 1.0 screens, on the device with the bars (its `NOTES-harness.md`, read at 14:50; not my measurement): Compact rows 41.9 dp, 15 rows and 9 with the keyboard when no clue is written, 14 and 8 with 46 of 78 written; Roomy rows 69.7 dp, 9 and 5.

How the computed numbers stand next to the measured ones:

- Row heights agree: 24.0, 33.9 and 48.4 dp measured against 24, 34 and 48 computed (the differences are whole-pixel rounding); the 1.0 Compact row is 41.9 dp measured against 41.58 computed, the 1.0 Roomy row 69.7 against 68.98. The 1.0 text field measured 39.6 dp in the same rendering (the source field of the clue workshop, 14 sp), which is the 10 + 11 dp padding plus one padded line of the model.
- Counts agree for the project without clues on the 915 dp view the computed table uses: 31 and 18, 22 and 13, 15 and 9 measured, the same six numbers computed. Before the column change two of the first rows were two lines tall and Dense showed 29.
- The suite's own models at the viewport of the device with the bars (a scratch class calling `ClueAppearance` and the suite's 1.0 model with view heights 867 and 591 dp): 1.0 Compact 15 and 9, 1.0 Roomy 9 and 5, exactly the HARNESS counts for the project without clues; 1.1 Dense 29 and 17, Normal 20 and 12, Roomy 14 and 9, against 29 and 17, 20 and 12, 14 and 8 measured. The one difference: the Roomy row is 48.4 dp in whole pixels, which costs the last row in a borderline case (9.007 rows computed).
- Written clues lower the count because some rows are more than one line (a long clue, a review notice, a note about repeated wording), not because the one-line row is taller.
- On the same device with the bars: Dense shows 29 rows where 1.0 Compact shows 15, and 17 above the keyboard where 1.0 Compact shows 9; with 46 of 78 clues written, 25 against 14 and 15 against 8.

### What the first rendering found

- Run 1 (commit 5fd6a27, `all-clues clue`, 2 of 2 passed in 101 s): every Dense row measured 26.3 dp, not 24. The mark before each answer (a check mark, a circle or an exclamation mark) is drawn from a symbol font whose line is taller than the text font's, and a text view takes the taller line. `answer.setFallbackLineSpacing(false)` keeps the text font's line; run 2 then measured 24.0 dp. The computed table above was right about the dimensions the code asks for and wrong about what was drawn until this fix; the suite now checks that the list contains the call.
- The header switch has room around its labels (each part 69.7 dp wide in the dump; the HARNESS helper had seen 49.9 dp and touching labels at commit c52c204, before the padding fix).
- The dump's own checks reported "nothing cut off, every clickable control has a label" for All clues and for the clue workshop. With the reference line showing it reports that line as ellipsized, which is its design (one line, the full history one tap away).

### A narrow phone and a large font (runs 6 and 7)

- 360 x 640 dp: the tools row holds the filter, the search field and the density button; "16A LETSPASS" keeps one line; the clue workshop fits with its navigation row. The search hint was cut in run 6 ("Search answers and clu"); after the change to one word it is whole in run 7, seen in the picture at font scale 1.3, where the field is tighter still.
- 360 x 640 dp at font scale 1.3: the count in the header takes two lines inside the 48 dp header; the answer column is at its limit of 42 percent, so "16A LETSPASS" wraps after its number, as the rule says; with the keyboard block four rows and part of a fifth show above the navigation row.
- 412 x 915 dp at font scale 1.3, clue workshop: the header's title and count take three lines and fill the header from edge to edge; nothing is cut. Not changed.
- The tool's own checks ("nothing cut off, every clickable control has a label") reported nothing on any picture of runs 6 and 7. They do not look at hints, which is why the cut hint was found by eye.

### The reference views with a stand-in transport (no network)

Two scenarios added to the scratch copy only (`clue-refs`, `clue-optin`), with a scratch class that replaces the app's lookup by one whose transport answers from memory with synthetic rows and records every address. The JVM was also started with a proxy address nothing listens on (`JAVA_TOOL_OPTIONS=-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 ...`), so no request could have left the machine even without the stand-in. Result: 2 of 2 passed in 160 s. The trace it printed:

- Both settings on, clue workshop opened on 1 Across: the transport was asked for `https://crosshare.org/api/clues/SHAFTS`; Next: `.../MODEM`; Next: `.../PAULIE`. Going back twice, tapping Clue history on SHAFTS and switching to All clues with the reference line asked for nothing more (the answers were in the cache; the failed one was not asked for again). Three addresses in all, each the base address plus the answer.
- Both settings off: tapping "Auto" showed the disclosure; after Cancel `clueRefsAuto` was false and no address had been asked for. After "Turn on" it was true and exactly one address (SHAFTS) was asked for. In All clues, "NYT reference line" then Cancel left `clueRefsList` false and asked for nothing more.
- Seen in the pictures and dumps: the inline panel ("9 NYT clues · latest 2023 · Crosshare", "All 9 ▾", "Same wording: 1", five rows with year and count, the matching one bold and marked SAME); the full list ("Top 5 ▴", "NYT only", "Source", the same-wording row first, a long historical clue on two lines); "No results · Crosshare"; "Clue history unavailable" with "Retry"; the reference line above the navigation in All clues (28.2 dp, "1A · NYT 9: Elevator passages (2021 ×22) · Mine passages (2019 ×…"); the density menu; "Text and spacing" with its three steppers, the list behind it restyled at 16 sp; the disclosure dialog with "Cancel" and "Turn on".
- I opened these pictures: `all-clues.png` (run 1 and run 4), `all-clues-keyboard.png` (run 2), `clue.png`, `clue-refs-top5.png`, `all-clues-spacing-changed.png`, `clue-optin.png`, and from run 5 the Dense list without clues and without bars (31 rows, "16A LETSPASS" and "39A CARTOON" each on one line with the clue field starting further right than in the other rows). The other states I read from the text dumps only. From runs 6 and 7: `all-clues--narrow.png`, `all-clues--narrow-bigfont.png`, `all-clues-keyboard--narrow-bigfont.png`, `clue--narrow.png`, `clue-keyboard--phone-bigfont.png`. The reference scenarios (run 3) were rendered at commit 6a884a7 and not again after the two later changes to the list, which do not touch them.

## What other work must match

- Preference keys, all in the "studio" SharedPreferences: `clueDensity` ("dense", "normal", "roomy"; absent means Dense unless the 1.0 key is present), `clueFontSp` (11 to 24), `clueRowPadDp` (0 to 16), `clueRowHeightDp` (20 to 72), `clueListCompact` (1.0 boolean, read only, never written), `clueRefsAuto` (boolean, default false: automatic references in the clue workshop), `clueRefsList` (boolean, default false: the reference line in All clues), `clueListFilter` (int 0 to 5), `clueView` ("one" or "all"). `clueListFilter`, `clueListCompact` and `clueView` are 1.0 keys; `clueDensity`, `clueFontSp`, `clueRowPadDp`, `clueRowHeightDp`, `clueRefsAuto` and `clueRefsList` came with the inherited commit a172089. None was renamed and none was added in this session.
- GRID: `Appearance.java` copies the presets ({14, 3, 24}, {15, 8, 34}, {16, 12, 48}), the ranges and the fallback rule of `ClueAppearance`. They were equal at GRID commit ff3ebfd. At integration one should call the other. Choosing a density removes `clueRowPadDp` and `clueRowHeightDp` and keeps `clueFontSp` in both. GRID's `clueBackground` and `clueText` colors are not applied by the clue views: the colors are the constants at the top of `ClueListView.java`, `ClueEditorView.java` and `ReferencePanel.java` (PAPER, INK and so on). The list reads the appearance once when it opens and again after its own controls change it; a change made in Settings shows the next time the list opens.
- FOUNDATION: the four methods in `MainActivity.java` are exactly as the inherited commit a172089 left them (checked with `diff`; nothing in them changed in this session). On `wt/locks` at cde7e68 the same four methods are still the 1.0 text, untouched by FOUNDATION, so the inherited lines (the list's constructor now takes three arguments and has no `compact()`; `saveClueListState` writes only the filter) should merge without a conflict. Both clue views read only `Puzzle.entries`, `clue`, `setClue`, `clueNeedsReview`, `displayedWord`, `displayedToken`, `fixedToken`, `selectedEntry`, `clues`, `themeWords`, `normalizeWord` and write `selected`, `across`. The review flag is shown as before in both views. Neither view shows or changes a lock; `Puzzle.locked(Entry)` exists only on `wt/locks`.
- HARNESS: texts a scenario can tap: main screen "Clues"; header switch parts "One clue" and "All clues" (content descriptions "Show one clue at a time", "Show all clues"; the part on screen says "..., shown" and is not clickable); density button "Dense ▾", "Normal ▾", "Roomy ▾" with menu items "Dense", "Normal", "Roomy", "Text and spacing…", "NYT reference line"; menu group "Clues" with "All clues" and "Individual clues"; the search field's hint is "Search" and its content description "Search answers and clues". The numbers in `NOTES-harness.md` for this branch are a snapshot of commit c52c204; the ones to use are runs 5 and 7 above.
- Wave 2 menu: `showAllClues()` and `showClueWorkshop()` are the direct entry points; `showClues()` opens the view used last.
- QUALITY: its host block already calls `showClueWorkshop()` and `showAllClues()`.

## Edits outside my own files

- `tests/run_java.py`: `'ReferenceLookupTest'` and `'ClueAppearanceTest'` appended to the `tests` list (the brief asks for this).
- `MainActivity.java`, outside the four methods, this session: one line in `showMenu` (`menuGroup(body, dialog, "Clues", new String[] { "All clues", "Individual clues" });` after the "Review & submission" group), two lines in `menuAction` (`case "All clues": showAllClues(); break;` and `case "Individual clues": showClueWorkshop(); break;` after "Test solve"), and one word in the comment above `showMenu` ("six groups" is now "seven groups"). See D-C6.
- Inherited from commit a172089, unchanged by me: 5 lines in `MainActivity.java`, all inside the four methods, and 5 lines in `SettingsScreen.java` (the section "Clue references" with the two opt-in switches and "Clue reference source and privacy").

## A rule broken and repaired

- `tests/ReferenceLookupTest.java` held the forbidden dash character twice, as the character literal of the two checks that no interface text contains it. Commits c52c204 and 21314c5 carry the file that way. The next commit writes it as the escape `\u2014`, so no file in the tree holds the character (checked with `grep -c` over every file changed since before the inherited commit, and over the commit messages: none). Checked again at the end with a script that reads the bytes of the 11 files this branch changed, in the working tree and in the tree of each of my commits, and my commit messages: the character is in `tests/ReferenceLookupTest.java` at c52c204 and 21314c5, twice each, and nowhere else. History was not rewritten, because the coordinator may already have read those commits.

## Not verified here

- Nothing was seen on a device or an emulator. What was seen is the host rendering described above (Robolectric with the HARNESS helper's unreviewed tool), which composes dialogs at the top of the picture whatever their gravity, shows a simulated keyboard block and does not run animations to their end. Where the "Text and spacing" dialog sits on a real screen (the code asks for the bottom, undimmed) and how the popup menu is placed are therefore not verified.
- No request was made to crosshare.org or any clue service, by a test or by hand. How the live service answers an unknown word, and its rate limits, are not known here; D-C1 and D-C2 were chosen so that either behavior is handled.
- TalkBack was not run. Content descriptions are set on the controls named above.
- The answer column rule has no host test: it needs the platform's text measurement. It was checked in the renderings only (runs 4, 5 and 7, and the wrap at its limit in run 6).
- The renderings use two of the tool's saved projects, both 15 x 15 (one with 46 of 78 clues written, one with none). A 21 x 21 project, rebus answers and a project with retained drafts (the Drafts button in the tools row) were not rendered.

## Open questions

- D-C1, D-C2, D-C5 and D-C6 are for the coordinator to confirm.
- The clue of a row with a long answer starts further right than its neighbours (about one row in ten at most, by the way the column is sized). If one straight clue column matters more than the row count, the choice is between letting those answers wrap again (two lines a row) and widening the column for every row (less room for every clue).
- Names for the single-clue view differ by place: "One clue" in the header switch (space is short there), "Individual clues" in the menu (the plan's name), "Clue workshop" as the view's title. Wave 2's menu work may want one name.

## Proposed text for docs/CLUES-AND-AI.md (not applied; the file is not mine)

Replace the first and fourth paragraphs of "Historical clue references" with:

> Historical references come from Crosshare's public historical-clue endpoint, one answer per request: an HTTPS GET of `https://crosshare.org/api/clues/<ANSWER>`. Only the answer is in the address. Draft clues, the grid and other puzzle data are never sent; wording is compared on the device. The NYT filter uses the source's NYT flag. Results show clue wording, last-seen year and use count.
>
> Automatic references are off by default. Switching on "Auto" in the clue workshop (or the matching switch in Settings) shows one disclosure and, after agreement, looks up each complete answer the constructor opens there and lists up to five of the most used NYT-marked clues under the draft, with the full returned history one tap away. A separate switch, also off by default, shows one line of references for the selected row of All clues. Neither looks up the grid in bulk. Clue history still looks up one answer on request, whatever the switches say.
>
> The app bundles no historical clue archive. It keeps up to 150 looked-up answers (at most 30,000 rows) in memory until the app closes and saves none to storage. Lookups wait 400 ms while the constructor moves through answers, identical lookups share one request, and at most two requests run at a time. When the service cannot be reached, or asks for a pause, automatic lookups stop for a while and the view says "Clue history unavailable"; an answer with no rows says "No results". Offline clue writing is unaffected.
