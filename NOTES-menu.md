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
