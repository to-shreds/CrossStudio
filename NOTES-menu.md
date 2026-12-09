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
