# NOTES-menu (wave 2, MENU helper)

Started: Wed Dec 9 17:40:58 UTC 2026. Worktree `/home/user/wt/menu`, branch `wt/menu`, from 72b31b0.

## State at the start

- `node engine/build.mjs`: built 426091 bytes.
- `bash tooling/cloud_session.sh compile`: "Compiled 71 sources."
- `python3 tests/run_java.py`: exit 0, 19 suites.

## Log

### Stage 1: accordion menu (done)

- `MenuModel.java` (new, pure Java): the six headings, the actions under each, the open heading (`open()`, `toggle(group)`), the symmetry switch label, drawing sizes.
- `MainActivity.showMenu`, `menuGroup` (signature changed), `menuAction`; new private `menuOpened` and the private class `MenuMark` (the mark at the end of a heading), both placed between `menuGroup` and `menuAction`.
- No visible dialog title ("Your construction desk" removed); the window is named "Menu" for a screen reader (`getWindow().setTitle`). The window has `Gravity.TOP` so headings above the tapped one do not move when the dialog grows. The host renderer draws every dialog at the top left whatever its gravity (`UiHost.Root` uses `getLocationOnScreen`), so the gravity is NOT seen in the pictures; to confirm on a device.
- "Review & submission" and "Clues" merged into "Clues & review" (All clues, Individual clues, Puzzle quality, Submission preview, Test solve, Submission suite / PDF / PUZ). New action "Appearance" under Settings & help (opens the Appearance screen; its back button still reads "‹ Settings" and returns to Settings, because `showAppearance` and `AppearanceScreen` behavior are not mine).
- The symmetry switch ("Symmetry: on" / "Symmetry: off") now changes its label in place and leaves the menu open; the two toasts are gone.
- Heading text is exactly the heading name (the device script and the host harness find it by text); state is in the content description ("Puzzles, collapsed" / "Puzzles, expanded").
- Heading height 48 dp (40 dp in landscape so six fit when closed), action height 44 dp.
- `tests/MenuTest.java` (new, in `tests/run_java.py`): 1,085 assertions. Lists the 29 actions of the 1.0.0 menu (read from `git show v1.0.0:.../MainActivity.java`) with today's label, asserts each is offered once, the six headings, the accordion rule over every sequence of three taps, that every offered action has a `case` in `menuAction` and every `case` is offered (reads MainActivity's source), and the computed room.
- Harness scenario `menu` rewritten: closed, each heading open in turn (fails if the previous one stays open), the symmetry switch, closed again.

For the REQUIRED merge: their brief adds one string to the Construction array in `showMenu` and one `case` in `menuAction`. The array is now in `MenuModel.ITEMS` (second row). Resolution: add `"Required words"` to that row; keep their `case "Required words": ...` line in `menuAction` (I did not reorder the cases; I added only `case "Appearance"` after `case "Settings"` and changed the first line of the method). `MenuTest` then checks itself: when MainActivity contains `void showRequiredWords(` it requires "Required words" under Construction, and it always requires a `case` for every offered action and an offer for every `case`.

Measured on host renders (`bash tooling/ui_shots.sh menu menu@narrow menu@bigfont menu@land`, 4 of 4 passed; a host render, not a device):

| Device | Closed window | Tallest open (Fill & repair, 8 actions) | Scrolls? |
|---|---|---|---|
| phone 412 x 915 dp | 391.2 x 404.2 dp | 391.2 x 776 dp (867 dp available) | no, in any state |
| bigfont (1.3) | 391.2 x 404.2 dp | 391.2 x 776 dp | no |
| narrow 360 x 640 dp | 342 x 396 dp | 342 x 592 dp (the maximum) | Puzzles, Construction, Fill & repair and Clues & review open scroll |
| land 915 x 412 dp | six headings visible, no scroll | 594.7 x 363.8 dp (the maximum) | every open heading scrolls; the list moves the opened heading to the top |

### Stage 2: Settings screen (done)

- `SettingsScreen` is now a `LinearLayout` with `setFitsSystemWindows(true)`: a fixed dark bar ("‹ Grid", "Settings", as on Puzzle quality) over one scrolling list. It was a `ScrollView` whose content started at 6.1 dp, under the 24 dp status bar; "‹ Grid" now lies at y = 28.2 dp (text dump of `settings-1`).
- Every setting is one row: its name with the control beside it. Intro paragraph, section note and all per-setting paragraphs are gone (what they said that is worth keeping is in Help). A tinted row is this puzzle's own choice; an override sits directly under its setting, named "This puzzle", with the first option "Same as all puzzles" (was "Follow all puzzles (Advanced)").
- Option labels are the bare names (Advanced, Standard; Quick, Balanced, Best quality; Off, Prefer, Require; Curated, Familiar, Clean, Broader). A drop-down is as wide as its widest option and the chosen value is right-aligned, so nothing is ellipsized and a long name wraps instead.
- Rows that open something show their state on the right (History "Every 5 min, keep 100", Theme AI connection "Not connected", Allowed repeats "None").
- Sections: Fill, Requirements, Repair, Clue references, Vocabulary tracking, App (was nine sections).
- `Host` interface unchanged, preference keys and stored values unchanged, the order of options in every drop-down unchanged (so indexes map as before).
- `ThemeAssistant.connectionLabel` texts shortened (they are shown in the Settings row and at the top of the theme assistant).

Measured on host renders (`bash tooling/ui_shots.sh settings settings@narrow settings@bigfont`, 3 of 3 passed; a host render, not a device): phone 3 pages (6 before), narrow 4 pages, bigfont 3 pages; `ELLIPSIZED`, `CLIPPED`, `CUT OFF`, `NO LABEL` findings: 0 in all 13 text dumps (3 `ELLIPSIZED` on every page before). At font scale 1.3 "Recommended defaults" and three long names wrap to two lines.

### Stage 3: narration removed from the other screens (done, commit e555d0a)

41 text edits in 8 files, all listed in the table below. Kept on purpose: every error and warning, every confirmation of a destructive step, the one disclosure when an automatic clue lookup is switched on (`ReferenceTools.disclosure`), "Clue reference source and privacy" (opened on request), attributions and licenses, guard toasts that say why nothing happened ("Wait for a complete fill first."), and "Exported NAME." (the result is a file outside the app, not visible in it). Read and left as they were, because they were already compact: `ClueEditorView`, `ClueListView`, `ReferencePanel`, `ReferenceTools`, `QualityScreen`, `QualityOverview`, `AppearanceScreen`, `PolicyText`.

Three edits change a condition as well as a text, because the text was the whole point of the code:

- `SolveScreen`: Check shows a toast only when nothing is wrong ("No wrong letters there. Empty squares are not checked."); wrong squares are marked on the grid, so "N wrong squares marked." is gone. The "Solved! Every square is right." toast is gone with its `announced` field; the status line still says "Solved in M:SS."
- `ThemeAssistant`: after Copy brief the app shows "Copied" only below Android 13 (API 33), because Android 13 and later show their own clipboard notice.
- `MainActivity.saveNow(boolean announce)`: "Puzzle saved." is gone. The parameter stays so that no caller changes; it is now unused (a comment says so).

### Stage 4: Help, quick start, help scenario (done, commit ba46610)

- `MainActivity.help()`: rewritten. Title "How to use". 20 short sections with bold headings: Type, Locks, Status row, Fill, Keep and delete, Words and ratings, Required words, Repeats, Word lists, Requirements, Search settings, Layout gallery, Themes, Clues, NYT clue references, Puzzle quality, Test solve and submission, Saving and export, Appearance, Internet; last line "Crossword Studio " and the version. No mark is described by its color (Appearance can change every color): entered letters are "bold", suggested ones "regular", a clear repeat is "a solid bar under the letters", a possible one "a dashed bar", a lock "a small padlock". These shapes are the ones in `GridLook`'s table and in the Appearance preview.
- `MainActivity.credits()`: not changed. Every attribution is as it was (seen in the `credits-1` and `credits-2` pictures).
- Help may not name the clue service's host: `tests/ReferenceLookupTest` allows that host name only in `ReferenceTools.java` and `ReferenceLookup.java`. Help says "an HTTPS request to Crosshare". (My first wording named the host and that suite failed; I changed the wording, not the test.)
- `docs/QUICK-START.md`: rewritten for 1.1 in the same short style: the six headings with their actions (a table), fill, locks, status row and repair, Required words, repeats, Settings by row name, gallery marks and Show all, both clue views and what a lookup sends, themes, rebus, quality and test solve, submission (the output table is the 1.0 one), history and export, Appearance, vocabulary tracking. No "107 layouts", no "Follow all puzzles", no colors.
- `tests/MenuTest.java` grew to 1,167 assertions: every "Menu > Heading > Action" named in Help or in the quick start must be a real heading and a real action under it; the quick start's menu table must list each heading's actions exactly as `MenuModel` has them ("Required words" may be listed before its screen is merged); Help and the quick start name no mark by color and contain no em dash; 20 removed narration texts must not come back anywhere in the app sources.
- Harness: new scenario `help` (How to use page by page, then About / credits page by page). The `menu` scenario also opens Appearance from Settings & help (commit bf8c8c4).

What Help says about Required words was written from brief 22, not from the REQUIRED helper's screen, which is not in this worktree: "Menu > Construction > Required words. List the answers the puzzle must contain, then choose Anywhere, Symmetric or Spread out. Each result is a checked complete fill, and nothing changes until you apply one. While a word is on the list, every later search keeps it." The quick start adds: one per line, Undo reverses an Apply, removing a word removes only that requirement, the list is saved with the puzzle. Check both against the merged screen.

What Help says about repeat marks ("a solid bar ... a dashed bar") and the status row ("fill state, Pangram (letters used of 26), Repeats and Repair. Tap one for detail.") must stay true after the LIVE helper's work.

### Final verification (on the last code commit)

- `bash tooling/cloud_session.sh compile`: "Compiled 73 sources."
- `python3 tests/run_java.py`: exit 0, 20 suites, among them "PASS MenuTest: 1167 assertions; 32 actions under 6 headings, 29 of them from 1.0".
- `bash tooling/ui_shots.sh menu menu@narrow menu@bigfont menu@land settings settings@narrow settings@bigfont help help@narrow help@bigfont`: 10 of 10 passed. `bash tooling/ui_shots.sh new-21 quality all-clues clue words grid-15-typed`: 6 of 6 passed, 0 check findings (these reach their screens through the accordion or show screens whose texts I read).
- Pictures opened and read: `menu-closed`, `menu-3-fill-repair-1`, `menu-appearance`, `settings-1`, `settings-1--narrow`, `settings-3--phone-bigfont`, `help-1` to `help-4`, `help-1--narrow`, `help-3--phone-bigfont`, `credits-1`, `new-21-layouts` (and in stages 1 and 2 every menu state on the four devices and every Settings page on the three devices).
- Settings: 0 findings in all 13 text dumps (phone 3 pages, narrow 4, bigfont 3, and the open drop-down on each). "‹ Grid" at y = 28.2 dp, below the 24 dp status bar.
- Menu on phone: six headings without scrolling, each heading opens and the previous closes (the scenario fails otherwise), no scrolling in any state.
- Check findings that remain, none in a window of mine: on `bigfont` and `narrow` the status row of the main screen behind the dialog has `CUT OFF "× 22/26"` (Pangram tile, bigfont) and `ELLIPSIZED "No answer that fits the fixed letters and the selected wo..."` (state detail). They appear once the background search of the saved project reaches that state, so only in the later pictures of a run. The status row is the LIVE helper's.
- A grep of the app sources for every string literal that my changes removed (115 of 25 characters or more): none is left.
- No em dash in any file I changed. (`tests/MenuTest.java` had one as a character literal in the first menu commit; it is now written as a Unicode escape.)

Not verified, and why:

- Nothing was seen on a device or an emulator. All pictures are host renders.
- `Gravity.TOP` of the menu window: the host renderer draws every dialog at the top left, so the pictures do not show it.
- `bash tooling/cloud_session.sh check` was not run: the wave 2 rules forbid it.
- Engine tests and `EngineFlowCheck` were not run: no engine file and no request changed.
- The Required words text in Help and in the quick start (see above).
- `to-shreds/ProjectStatus` was not updated: my rules forbid GitHub, pushing and other repositories. The coordinator does that after the merge.

## Every label, title and toast changed or removed

Old text, new text or "removed", file. Option lists keep their order, and preference keys and stored values did not change.

### Menu (`MainActivity.showMenu`, `menuGroup`, `menuAction`; content in `MenuModel.java`)

| Old | New |
|---|---|
| Dialog title "Your construction desk" | removed: no visible title (the window is named "Menu" for a screen reader) |
| Every action visible when the menu opens | every heading closed; an action is on screen only after its heading is tapped |
| Heading "Review & submission" | "Clues & review" |
| Heading "Clues" | removed; "All clues" and "Individual clues" are under "Clues & review" |
| Headings "Puzzles", "Construction", "Fill & repair", "Import & export", "Settings & help" | text unchanged; now tappable, with content description "Puzzles, collapsed" or "Puzzles, expanded" |
| (none) | new action "Appearance" under "Settings & help" |
| Toast "Blocks now have rotational symmetry." | removed; the row reads "Symmetry: on" and the menu stays open |
| Toast "Block symmetry is off." | removed; the row reads "Symmetry: off" and the menu stays open |

Action labels did not change. Under each heading: Puzzles: Saved puzzles, New 15 × 15 puzzle, New 21 × 21 puzzle, Layout gallery, Rename / save, Puzzle history / checkpoints. Construction: Rebus / circle this square, Symmetry: on (or off), Delete word, Keep entire fill, Theme workshop / word placement (and "Required words" after the merge). Fill & repair: New fill, Deep search, Improve fill, Improve around this square, Alternative fills, Repair workshop, Word ratings, Locked answers. Clues & review: All clues, Individual clues, Puzzle quality, Submission preview, Test solve, Submission suite / PDF / PUZ. Import & export: Export project, Export IPUZ, Import project / IPUZ / PUZ. Settings & help: Settings, Appearance, How to use, About / credits.

### Help and other dialogs in `MainActivity.java`

| Old | New |
|---|---|
| Dialog title "How to use Crossword Studio" | "How to use" |
| Help text of 1.0 (one long text) | rewritten, 20 sections (see Stage 4) |
| About / credits | unchanged |
| Allowed repeats, empty: "No repeats are allowed in this puzzle. When Quality shows a repeated word you meant, such as a theme built on one word, choose Allow in this puzzle there." | "None in this puzzle." |
| Dialog title "Allowed repeats in this puzzle" | "Stop allowing a repeat" |
| Rows "WORD · tap to stop allowing" | "WORD" |
| Toast "Vocabulary tracking cleared." | removed |
| Toast "Complete every square before test-solving. The test solve uses the letters shown now." | "Complete every square before test-solving." |
| Rebus dialog paragraph "Enter all letters for this one square. Both crossing answers use the complete token." | removed |
| Rebus field hint "For example, STAR" | "Letters for this square, such as STAR" |
| Repair results, end of the message "Nothing changed." | removed |
| Repair preview caption "Red: changes · Blue: locked" | "Corner flag: changes · Corner square: locked" |
| Rows "WORD · left out · tap to allow" | "WORD · left out" |
| Rows "WORD · deleted this session · tap to allow" | "WORD · deleted this session" |
| Dialog title "This puzzle only" (the list of words left out) | "Allow again in this puzzle" (the empty state keeps the title "This puzzle only") |
| Toast "Puzzle saved." | removed |
| Toast "Checkpoint restored. Your previous puzzle is in history." | removed |

### `SettingsScreen.java`

| Old | New |
|---|---|
| Intro "“All puzzles” is the default for every puzzle. “This puzzle” overrides it here only. Changes save at once; the grid searches again with them when you return." | removed |
| Badge "THIS PUZZLE" on a puzzle's own setting | removed; the row is tinted |
| Section "Fill method and search" | "Fill" |
| "Word scoring, all puzzles" | "Word scoring" |
| Options "Advanced · recommended", "Standard · original 0.3 scoring" | "Advanced", "Standard" |
| "Word scoring, this puzzle" | row "This puzzle" under Word scoring (content description of its drop-down "Word scoring, this puzzle") |
| Options "Follow all puzzles (Advanced)" or "(Standard)", "Always Standard here", "Always Advanced here" | "Same as all puzzles", "Standard", "Advanced" |
| "Search intensity, all puzzles" | "Search intensity" |
| Options "Quick · stop at the first fill that meets your requirements", "Balanced · then keep the best fill found briefly", "Best quality · search longer for a better fill" | "Quick", "Balanced", "Best quality" |
| "Search intensity, this puzzle", first option "Follow all puzzles (Balanced)" | row "This puzzle" (content description "Search intensity, this puzzle"), first option "Same as all puzzles" |
| "Vocabulary, this puzzle" | "Word list, this puzzle" |
| Options "Curated · familiar words, reviewed short words, documented phrases", "Familiar · the 1.0 list", "Clean · source entries rated 50 and above", "Broader · source entries rated 40 and above" | "Curated", "Familiar", "Clean", "Broader" |
| Section "Personal requirements" and its note "These are your own construction standards, not publisher rules. ..." | "Requirements"; note removed |
| "Pangram, all puzzles" | "Pangram" |
| Options "Prefer · favor fills with all 26 letters", "Require · keep searching until all 26 letters appear" | "Prefer", "Require" ("Off" unchanged) |
| "Pangram, this puzzle", first option "Follow all puzzles (Require)" | row "This puzzle" (content description "Pangram, this puzzle"), first option "Same as all puzzles" |
| "Repeated words, all puzzles" | "Repeated words" |
| Options "Prefer · avoid repeats when possible", "Require · never add a clear repeat automatically" | "Prefer", "Require" |
| "Repeated words, this puzzle", first option "Follow all puzzles (Require)" | row "This puzzle" (content description "Repeated words, this puzzle"), first option "Same as all puzzles" |
| "Allowed repeats in this puzzle: none" (or the words) | "Allowed repeats, this puzzle" with "None" (or the words) on the right |
| "Which letters count as rare" | "Rare letters" (options unchanged) |
| "Rare letters JKQVXZ" with options "At least 1 of each rare letter", "Prefer 2 of each rare letter", "Prefer 3 of each rare letter" | "Of each rare letter" with options "At least 1", "Prefer 2", "Prefer 3" |
| "Require a double pangram (two of every letter)" | "Require a double pangram" |
| Note "Legacy / fast sets Standard scoring, no pangram or repeat requirement and Balanced search for all puzzles: ..." | removed; the button "Legacy / fast" has that as its content description ("Recommended defaults" and "Legacy / fast" unchanged) |
| Section "Repair and locks" | "Repair" |
| "Locked answers in this puzzle" | "Locked answers, this puzzle" |
| Section "History", row "History interval and retention" with "Every 5 minutes, keeping 100 checkpoints. Autosave is always on." | row "History" under "App" with "Every 5 min, keep 100" (or "Off") on the right |
| Sections "Display and keyboard", "Optional AI", "Help and credits" | one section "App" |
| "Theme AI connection" with "Uses your existing managed gateway only when you ask. ..." | "Theme AI connection" with the connection state on the right |
| "How to use Crossword Studio" | "How to use" |
| "About, credits and licenses" | "About / credits" |
| The paragraph under every setting (20 of them: "Advanced scores answers with ...", "How long automatic fill keeps improving ...", "Longest Quick search ...", "Balanced search time ...", "Best quality search time ...", "Preferred, Discouraged and Excluded answers ...", "Require is the default: every letter A to Z ...", "A preference among fills ...", "Used for the rare-letter preference ...", "A stretch goal, off by default. ...", "Require is the default. Automatic fill avoids clear repeats ...", "For a theme built on a shared word. ...", "Longest repair search.", "Repair always tries one answer at a time ...", "Only locked answers are held ...", "Hide keys on the grid gives it more room ...", "Off by default. Counts each answer once per saved puzzle ...", "Distinct saved puzzles using ...", "Forgets the counts. ...", "This puzzle neither adds to the counts ...") | removed; what is worth keeping is in Help |

Unchanged in Settings: "‹ Grid", "Settings", "Quick allowance", "Balanced allowance", "Best quality allowance" and their "N seconds" options, "Word ratings", "Recommended defaults", "Legacy / fast", "Repair search allowance", "Changes per repair" and their options, the two clue reference switches, "Clue reference source and privacy", "Track filler reuse across my saved puzzles", "Treat as overused after", "Leave this puzzle out of tracking", "Clear vocabulary tracking", "Show the typing keys when the grid opens", "Appearance". Order of sections now: Fill, Requirements, Repair, Clue references, Vocabulary tracking, App.

### `ThemeAssistant.java`

| Old | New |
|---|---|
| "AI is not connected. Add your existing managed gateway connection." | "Not connected" |
| "Connected on the last request through your managed gateway." | "Connected on the last request" |
| "Gateway configured. It will be verified on the next request." | "Configured, not verified yet" |
| "AI suggests theme concepts, entries and a revealer. The app’s exact solver checks placement and complete fill. Your brief and theme words go through your managed AI route when you tap Ask AI." | "Ask AI sends your brief and theme words through your managed AI gateway." |
| Toast "Theme brief copied." | "Copied", shown only below Android 13 |
| "Connect your existing managed gateway first. The app does not use provider keys directly." | "Connect your managed gateway first." |
| "Thinking through theme possibilities…" | "Asking AI…" |
| "This replaces the theme-word list. The grid changes only after you review and apply a solver-checked placement." | "This replaces the theme-word list." |
| "Proposed words. Placement, fillability, factual accuracy and originality still need review." | "Not checked: placement, fill, facts, originality." |
| "Use your existing managed AI gateway. Provider selection, fallbacks and budgets stay in Project Manager." | removed |
| "This is the gateway access credential, not an OpenAI, OpenRouter or 1min provider key. It is encrypted on this device with Android Keystore and is excluded from puzzle exports." | "A gateway access token, not a provider key. It is stored encrypted on this device and is never exported." |

### `HistoryDialog.java`

| Old | New |
|---|---|
| "Draft saved TIME" then a new line "History is off. Autosave is on." | one line "Draft saved TIME · history off" |
| "Draft saved TIME" then a new line "Changed puzzles are captured every N min." | one line "Draft saved TIME · checkpoints every N min" |
| "Your current puzzle will be saved as “Before restore”. The restored grid will be checked again." | "Your current puzzle will be saved as “Before restore”." |
| "Pinned checkpoints and the latest pre-restore copy are kept separately. Autosave always stays on." | "Pinned checkpoints and the latest “Before restore” copy are not counted." |

### `SolveScreen.java`

| Old | New |
|---|---|
| Banner "TEST SOLVE · your construction is not changed" | "TEST SOLVE" |
| Toast "N wrong square(s) marked." | removed (the squares are marked) |
| Toast "No wrong letters there. Empty squares are not checked." | unchanged |
| Message "This shows every answer in the test solve." under "Reveal the whole solution?" | removed (title and buttons unchanged) |
| "This clears only your solving letters. The construction is not changed." | "This clears your solving letters." |
| Toast "Solved! Every square is right." | removed (the status line says "Solved in M:SS.") |
| Status "... The grid is full, but at least one square is wrong. Use Check to find it." | "... At least one square is wrong." |

### `PreviewScreen.java`

| Old | New |
|---|---|
| Caption "Solver view: no answers are shown. Read only." | removed (the picture's content description is "Empty numbered grid"; buttons "Solver view" and "Editor view" and the title "Submission preview" unchanged) |
| Caption "Editor view: answers shown. Read only." | removed (content description "Filled answer grid") |

### `LayoutPicker.java`

| Old | New |
|---|---|
| "Target day (Sunday is 21 × 21)" | "Target day" |
| "Include layouts that need an editorial exception (off by default)" | "Include layouts that need an editorial exception" |

### `ThemePlannerView.java`

| Old | New |
|---|---|
| "Enter your theme answers. The placement search tests complete fills while keeping your words fixed." | removed |
| "Only complete, checked plans will appear below. A search limit does not prove that no placement exists." | removed (the line starts empty) |
| "Building new layouts around your theme and testing complete fills…" | "Building layouts…" |
| "Testing theme positions and full-grid completions…" | "Searching…" |
| "... A broader vocabulary (Settings) fills more grids around theme letters." | "... A broader word list (Settings) fills more grids around theme letters." |
| "Compare the checked options below." | removed |
| "Search stopped. Your theme words and any checked plans remain available." | "Search stopped." |
| "Settings changed. Search again to check complete fills for these answers and positions." | "Settings changed. Search again." |

### `SubmissionScreen.java`

| Old | New |
|---|---|
| "Prepare a puzzle, check the selected publication’s requirements, and save files to send yourself." | removed |
| "Exports use a snapshot of the displayed answer grid. Your project and clues remain editable." | removed (the line starts empty) |
| "The ZIP contains the crossword file, editor review PDF, cover-message draft, and a checklist. Nothing is sent to a publisher. WSJ and LAT submission formats differ from printable PDF output. The NYT profile uses the supplied November 25, 2026 instructions." | removed (Help and the quick start say what the ZIP holds and that nothing is sent) |
| "Prepared NAME. Choose where to save it." | "Prepared NAME." |

## `tooling/android_smoke.py`: lines that look for a text I changed

I did not edit the script. Line numbers are those of commit 72b31b0.

| Line | Looks for | Now |
|---|---|---|
| 269 | `menu(item)`: taps "Menu", then the action | the action is on screen only after its heading is tapped: tap the heading first (headings and their actions are listed above; the host harness does the same in `UiHost.menu`). The same holds for the direct `click("Settings",scroll=True)` after `click("Menu")` in lines 247, 602 and 610: tap "Settings & help" in between |
| 248, 602, 610 | "Advanced · recommended" | "Advanced" |
| 249, 491, 504 | "Always Standard here" | "Standard", in the drop-down of the first "Same as all puzzles" row (the one under Word scoring) |
| 250 | "Require · keep searching until all 26 letters appear" | "Require" |
| 378 | "History is off. Autosave is on." in the same node as "Draft saved" | the node reads "Draft saved TIME · history off" |
| 490, 505 | "Follow all puzzles (Advanced)" | "Same as all puzzles" (four rows show it by default; the first on the page is the Word scoring one) |
| 718 | "Solver view: no answers are shown. Read only." | removed; the buttons "Solver view" and "Editor view" and the title "Submission preview" are still there |
| 719 | "Editor view: answers shown. Read only." | removed |
| 722 | "TEST SOLVE · your construction is not changed" | "TEST SOLVE" |

Already out of date at 72b31b0, not caused by this work, seen while reading: `launch()` (line 265) and lines 602, 610, 719 wait for the text "Puzzles" on the main screen, which has no such control (it is now a heading inside the menu); line 220 clicks "Protected answers" (now "Locked answers", under Fill & repair); line 531 looks for "This puzzle only: 1 word left out" (the row reads "This puzzle only: 1 left out"). Line 575 ("Fill method", "Always Standard here") drives the 0.4.1 build's own dialogs before the upgrade and is not affected.

`tests/FillSettingsTest.java` lines 43 and 44 use "Always Standard here" and "Always Advanced here" in two assertion messages (not as asserted texts). I left that file alone; the labels are now "Standard" and "Advanced" in the row "This puzzle".

## Edits outside my own files

- `tests/run_java.py`: `'MenuTest'` added to the list (one word).
- `tooling/ui_host/java/com/jon/crosswordstudio/uihost/Scenarios.java`: scenario `menu` rewritten, `settings` extended by one open drop-down, `help` new.
- New files: `android/app/src/main/java/com/jon/crosswordstudio/MenuModel.java`, `tests/MenuTest.java`, `NOTES-menu.md`.
- `PreviewScreen.java` and `SubmissionScreen.java` are not named in my brief's list; I read "export and import dialogs" as covering them and changed texts only (see the tables).
- `SolveScreen.java` and `ThemeAssistant.java`: the three condition changes described under Stage 3.
- Nothing in `buildUi`, the status row methods, `showRequiredWords`, `showQuality`, `HANDOFF.md`, `wip-1.1/`, `README.md`, `docs/ROADMAP.md`, release notes, `tooling/android_smoke.py`.

## Decisions for the coordinator to confirm

1. The menu has no visible title, and its window is anchored to the top of the screen so the headings above the tapped one do not move (to confirm on a device).
2. The symmetry switch toggles in place and leaves the menu open; its two toasts are gone.
3. "Appearance" is a menu action under Settings & help. The Appearance screen's back button still reads "‹ Settings" and returns to Settings, also when it was opened from the menu (`showAppearance` is not mine).
4. Landscape: headings are 40 dp tall so that six fit when closed; an open heading scrolls.
5. Settings: "Vocabulary, this puzzle" is now "Word list, this puzzle"; an override is a row "This puzzle" under its setting with "Same as all puzzles" first; six sections.
6. Kept: the toast "Exported NAME." Removed: "Puzzle saved." after Rename / save (the new name shows in the header).
7. Test solve: no toast when Check finds wrong squares; no "Solved!" toast.
8. The repair preview caption names the marks by shape: "Corner flag: changes · Corner square: locked".
9. `docs/QUICK-START.md` is now titled "Crossword Studio 1.1" and its install paragraph no longer names a version.

## What other work must match

- REQUIRED: add `"Required words"` to the Construction row of `MenuModel.ITEMS` (wherever in the row; then put it in the same place in the quick start's menu table, which now lists it between "Keep entire fill" and "Theme workshop / word placement") and keep the `case "Required words":` in `menuAction`. `MenuTest` fails until both agree. Help and the quick start describe the screen from the brief (see Stage 4).
- LIVE: Help's sentences on the status row and on the repeat marks; the check findings in the status row at font scale 1.3 and on the narrow phone.
- Device script: the table above.
- Release notes and `README.md` (coordinator): the menu, Settings and Help changes.
