# GRID helper notes (grid markers and Appearance settings)

Worktree `/home/user/wt/grid`, branch `wt/grid`. Started 2026-12-09 13:36:59 UTC (`date -u`).
Assignment: `wip-1.1/briefs/09-grid.md`, rules `wip-1.1/briefs/00-common.md`.

## State

- 13:37 Read the two briefs, PLAN-1.1 (all), wip-1.1/README.md (all), AGENTS.md, HANDOFF.md (top, phase table,
  owner sections), GridView.java, Puzzle.java, SettingsScreen.java, FillSettings.java, the grid and settings
  parts of MainActivity.java, and `/home/user/wt/clues/.../ClueAppearance.java` (read only).
- Baseline before any edit: `bash tooling/cloud_session.sh compile` gives "Compiled 46 sources."; `python3 tests/run_java.py`
  passes all 12 suites (LockModelTest 1826 assertions).
- Stage 1 (commit ff3ebfd, 14:08 UTC): `Appearance.java`, `GridLook.java`, rewritten `GridView.java`,
  `tests/AppearanceTest.java` (97,851 assertions), `tests/run_java.py` lists the new suite. 13 suites pass.
- Stage 2 (commit 516ff11, 14:33 UTC, before any render of it): `AppearanceScreen.java`, the three wiring edits (one
  row and one Host method in `SettingsScreen.java`; `showAppearance()`, the Host method and `grid.setAppearance(...)`
  in `MainActivity.java`). "Compiled 50 sources."; 13 suites pass (AppearanceTest 98,127 assertions).
- Stage 3 (this commit): looked at the screen and the grid through a scratch copy of the HARNESS helper's host
  renderer, fixed what it showed (see "What the renders showed"), added the rule between letter size and number
  size, the higher baseline for a rebus over a corner mark, `Appearance.held` and `Appearance.clueTint`, and wrote
  the integration edits out below. `python3 tests/run_java.py`: 13 suites pass (AppearanceTest 102,800 assertions).
- Whole host check: passed on the stage 3 commit, see "Verified". The commit after it adds only the check result
  and the final report to this file.

## Files

- `android/.../Appearance.java` (new, pure Java, no Android import): keys, standard values, ranges, parsing,
  rules, presets, resets, derived colors, the All clues list keys read the way ClueAppearance reads them,
  `from` (the look in use, always usable), `unchecked` (the look as stored, for the screen's sample only),
  `held` (which stored values are not in use because their set breaks a rule), `clueTint`.
- `android/.../GridLook.java` (new, pure Java): the state bits of a square, `fill(state, appearance)`,
  `marks(state)`, `ink`, `bold`, every geometry factor as a named constant, the baselines at a custom size,
  `sizesFit`, `describe(...)` for the content description. This is the "pure static function" of the brief. It is
  a file of its own, not a method of GridView, so the host suite never loads a View class: in GitHub Actions the
  model suites run against the SDK's stub android.jar, where any Android method throws, and that cannot be tried
  in this session. `javap` on the compiled test showed it references only Appearance, GridLook and java.* classes
  (checked at stage 1).
- `android/.../GridView.java` (rewritten): draws what GridLook decides with the colors of an Appearance. `bind`,
  `showTrouble`, `showProtected`, `resetZoom`, `toggleZoom` and `Listener` are unchanged. New public methods:
  `showRepeats(Set<Integer> strictCells, Set<Integer> advisoryCells)`, `clearRepeats()`,
  `setAppearance(Appearance)`, `appearance()`, `showWindow(column, row, columns, rows)` (part of a grid fitted to
  the view, for a small preview; the Appearance screen uses it).
- `android/.../AppearanceScreen.java` (new): the screen. Constructor `(Context, SharedPreferences, Runnable back)`.
- `tests/AppearanceTest.java` (new) and one word added to the `tests` list in `tests/run_java.py`.

## Decisions (for the coordinator to confirm)

1. Fill precedence: block; selected square; selected answer; trouble; repair preview; strict repeat; advisory
   repeat; light square. 1.0 had trouble and the repair preview above the selected answer. They now carry marks,
   so the selection is never hidden; in 1.0 the selected square already hid the trouble tint. The two preview
   dialogs set `preview.selected = -1`, so previews are unaffected. `fill10` in the test holds the 1.0 order and
   the test asserts the fill differs from it only in that one case.
2. Marks, each with its own shape and place, drawn whatever the fill is: trouble = corner flag bottom left (new;
   1.0 had only the tint); strict repeat = solid bar under the letter; advisory repeat = the same bar in three
   dashes; lock = padlock bottom right; repair preview = the 1.0 solid square top right; circle = the 1.0 ring;
   selected square = the 1.0 outline. A square in both repeat sets carries the strict bar only.
3. With the standard appearance a square without lock, repeat or trouble is drawn with 1.0's colors, sizes and
   positions. Differences from 1.0 by design: the trouble flag, and decision 1. The flag, the bar and the padlock
   are drawn before the number and the letter (stage 3), so where they meet a letter the letter stays whole.
4. Stored keys (13 grid colors, 2 grid sizes, 3 key sizes, 2 clue colors) are listed with standard value,
   range and meaning in the class comment of Appearance.java. Colors are Strings "#RRGGBB" (strict parse), numbers
   Integers. Wrong type or malformed: standard value. Number out of range: nearest bound (same convention as
   ClueAppearance). A stored set that breaks a rule is ignored as a set: the grid colors, or the clue colors,
   or the two grid sizes; the view then uses the standard values of that set.
5. Five 1.0 colors are not settings of their own; they are derived so that the standard values are exactly the 1.0
   constants and they follow the user's colors: selection outline (from the selected square), selected block
   (from blocks), circle ring (from numbers), repair preview tint (from light squares), each by keeping its 1.0
   offset per channel (`Appearance.shift`); the repair preview mark is the lock color (standard #345C8C, which
   is the 1.0 mark color). Reason: the owner listed about a dozen items; 18 swatches is not compact.
6. Marker colors (trouble flag, repeat bars) are derived from each tint: the tint's hue as a strong shade, moved
   toward the entered-letter color only as far as needed to reach 3 to 1 on every fill (`Appearance.marker`).
   Standard: flag #BF371D, strict bar #BF1D76, advisory bar #797023.
7. New standard colors: strict repeat tint #FCD4EA, advisory repeat tint #FFF3C4, lock #345C8C.
8. Color rules (Appearance.RULES, 43 rules): blocks against light squares 3 to 1; entered letters 4.5 to 1 on
   every fill; suggested letters and numbers 3 to 1 on light squares and 2.5 to 1 on the other fills (the 1.0
   palette has suggested letters at 2.80 on the selected square, so 3 everywhere would refuse the standard
   palette); suggested against entered letters 2 to 1; grid lines 1.5 to 1; padlock 3 to 1 on every fill; the six
   fills pairwise at least 8 apart in CIE76 color difference (WCAG contrast cannot tell two pale tints of
   different hue apart: trouble against selected answer is 1.0 to 1; the standard palette's closest pair is 9.4);
   clue text 4.5 to 1 on its background.
9. Presets: Standard (removes the color keys) and High contrast (black on white, saturated tints). Sizes are
   not part of a preset.
10. Keyboard: one spacing value. `keyGapDp` is the margin above and below a key; left and right get half of it.
    At the standard 2 this is 1.0's (1, 2, 1, 2) dp margins. The command row is `keyHeightDp + 2` (1.0: 42).
11. The screen stores a choice at once, except a set that breaks a rule. Such a set shows in the sample with
    "Not applied: <reason>" and is held back; the preferences keep the last set that passed, and everything else
    is still stored. Reason: refusing each step would make a dark grid unreachable from a light one (squares and
    letters have to change together). `Appearance.held` says which values are held; `from` never returns them.
12. Undo appears in the header after a preset or a reset (the only choices that change many values at once)
    and takes that one step back, in the preferences too. Any other choice clears it. Not in the brief; it is
    the cheap answer to a mistaken "Reset all".
13. Color editor: docked under the choices (the sample stays in view), a #RRGGBB field (six digits without the
    number sign are accepted) and three sliders, Hue, Saturation and Brightness. Each slider changes only its
    own part, so the other two keep their exact values. No palette grid, no dialog.
14. Wider than tall, the sample sits beside the choices (328 dp) so the choices keep their height.
15. The system Back button on the Appearance screen goes to the grid, like on every other screen of the app
    (`onBackPressed` is not mine to change). The on-screen button returns to Settings. One line would make
    system Back return to Settings too; it is written under "Integration edits".
16. Sizes (stage 3). Letters 75 to 110 percent, numbers 75 to 140 percent, steps of 5. One rule between them: a
    clue number must end at least .04 of a square above the top of a capital (`GridLook.sizesFit`; .04 is 2 px
    in a 21 x 21 grid on a phone 1080 px wide; the standard sizes have .066). A number keeps its top and grows
    downward; a letter grows about its middle. Largest number for each letter size: 75:140, 80:135, 85:130,
    90:125, 95:120, 100:110, 105:105, 110:100. A pair that breaks the rule is held back with "Numbers too
    large for these letters". Stage 2 had letters to 125 and numbers to 150 with no rule; the 21 x 21 render at
    those sizes showed numbers running into letters. A first rule with a gap of .02 and letters to 115 still
    showed a 7 touching a W at 110 with 110, so the gap became .04 and the ranges what they are now. Letters
    cannot go above 110 without touching either the number above or the repeat bar below at 21 x 21.
17. A rebus on one line (2 to 4 letters) over a flag or a padlock sits on a baseline of .72 instead of .78
    (`GridLook.lineBaseline`, `REBUS_CLEAR`), because a wide rebus reaches the bottom corners. Without a corner
    mark, and for every single letter, the 1.0 baseline is kept.
18. `Appearance.clueTint(color)` for the integrator: an accent of the clue and review views (TEAL, MUTED, AMBER,
    RED) is returned unchanged where it is as readable on the chosen background as on the standard one (at most
    4.5 to 1 is asked), otherwise moved toward the chosen text color until it is. With the standard colors
    every color comes back unchanged.
19. Labels of buttons that may not fit (header, presets, densities, resets, color chips) shrink from 13 sp to
    9 sp before they are cut (`fit`, uniform auto-size). Stepper buttons and the sample keys do not.

## Measurements

- `java -cp .:build/model-regressions Margins` (scratch program in /tmp, prints rule margins; stage 1): standard
  palette tightest rule "Suggested too faint on Cursor" 2.80 of 2.5; closest fills light and answer 9.38 of 8.0;
  high contrast tightest "Suggested too close to Entered" 3.00 of 2.0. Marker contrast, least over all fills:
  standard flag 3.82, strict bar 3.95, advisory bar 3.47, padlock 4.72; high contrast 3.33, 3.26, 3.37, 5.20.
- The grid typeface, measured with android.graphics in the host renderer (scratch scenario `glyphs`, sans-serif
  bold and regular at 1000 px, each glyph drawn to a bitmap and scanned; `bash tooling/ui_shots.sh --root
  /home/user/wt/grid glyphs` in `/tmp/grid-harness`; the tool counts this scenario as not passed, I did not look
  into why, it opens no screen and takes no snapshot; its 72 measurement lines were printed): flat capitals and
  digits are .711 em tall; round ones overshoot to .721 and .010 below the baseline; a digit advances .563 em in
  regular; the widest capital advances .876 em in bold (M) and .888 em in regular (W); the widest ink in the
  lowest .15 em of a capital is the M's, .375 em either side of the middle in bold (W: .297); only the Q goes
  below the baseline, by .127 em in bold. `GridLook.CAP` is .711 from this. This is the host renderer's font,
  not a device's.
- Sizes on screen from the text dumps of the renders (dp): sample grid view 188.2 x 152, its squares 26.0; sample
  keys 33.1 x 40; sample clue rows 24; phone 412 x 915 dp at density 2.625; a 21 x 21 square on that phone is
  50.7 px.

## What the renders showed (host renderer, not a device)

How: a scratch copy of the HARNESS helper's tool (`tooling/ui_shots.sh`, `tooling/ui_host/` from
`/home/user/wt/harness` at commit 2da6ab2) under `/tmp/grid-harness`, with `.build-tools` linked to the shared
cache, its `run.py` changed to stop instead of downloading and never to write into the cache, and scratch
scenarios `appearance`, `appearance-plain`, `grid-marks` and `glyphs` added to its `Scenarios.java`. Nothing of it
is in this branch. Command: `cd /tmp/grid-harness && bash tooling/ui_shots.sh --root /home/user/wt/grid
<scenario[@device]>`. It is Robolectric 4.17 with native graphics on the host: real layout and real drawing code,
the host's font, no device, no system bars, a gray box for the keyboard. Each snapshot is a PNG and a text dump
(bounds in dp, text, descriptions, a `checks:` section that flags cut or wrapped labels).

Last runs (after the last source change): `appearance-plain` on phone (412 x 915 dp), narrow (360 x 640), land,
bigfont (font scale 1.3) and narrow+land; `appearance` on phone; `grid-marks` on phone. All scenarios passed; every
Appearance snapshot has 0 check findings. The snapshot of the Settings screen after returning has 3 findings, all
subtitles of fill settings rows that are cut at 412 dp ("Balanced · then keep the best fill found briefly",
"Require · keep searching until all 26 letters appear", "Require · never add a clear repeat automatically"); they
are not in my files.

What I saw in the pictures and dumps:

- The screen lays out as designed upright and on its side: header, sample (grid, two clue rows, three keys),
  status line, presets, Grid (13 color chips three to a row, two steppers), Keyboard (three steppers), Clues (three
  densities, three steppers, two chips). The docked editor shows swatch, name, #RRGGBB field, Reset, close and
  three sliders; the open chip is scrolled into view above it.
- The sample shows: a strict repeat (TAG, tint and solid bars), a circle (the A of PAL), a locked answer
  (EPITOME, padlocks), the cursor on an entered letter inside the selected answer, a rebus (OL), a suggested
  answer (TELLING, regular gray), an advisory repeat (HAS, tint and dashed bars) and three trouble squares (flags).
- First renders found, and I fixed: clue numbers of the sample ran 14 to 22 (hidden squares were light; they are
  blocks now and the numbers run 1 to 12); "‹ Settings" wrapped at font scale 1.3 and four labels were cut on the
  narrow screens (auto-size, a 328 dp side column, the editor's button renamed from "Standard" to "Reset" at 60 dp,
  the hex field at 96 dp, a shorter sample clue).
- `appearance` scenario, preferences printed after each step: nothing stored on opening; High contrast stores 15
  color keys; Undo removes them; letters 105 with numbers 105 are stored; numbers 110 with letters 105 show "Not
  applied: Numbers too large for these letters" and 105 stays stored; typing #102A2D for Squares shows "Not
  applied: Blocks too close to Squares" and stores nothing for it; a hue change on Cursor is held back the same
  way; Roomy and one text step store `clueDensity=roomy, clueFontSp=17`; Reset all empties the keys and Undo
  restores them; "‹ Settings" returns to Settings.
- Main grid, 15 x 15 and 21 x 21, with locked answers, both repeat families and trouble, at six settings
  (standard, high contrast, letters 110, letters 105 with numbers 105, letters 95 with numbers 120, letters 80
  with numbers 135). In enlargements of single 21 x 21 squares (50.7 px): the padlock is about 10 px wide and
  shows inside the cursor outline; at the five size settings the number ends about 2 px or more above the
  letter; an M on a locked square ends short of the padlock at 100 and at 110 percent; a bar (solid or dashed)
  and a padlock sit side by side in one square without touching; a square in a strict and an advisory answer
  shows the strict tint and the solid bar.
- With a simulated 300 dp keyboard on the 360 x 640 dp screen the sample, the hex field and the Hue slider are
  in view and the other two sliders are under the keyboard. In landscape on that screen a 300 dp keyboard leaves
  60 dp and nothing useful fits; whether a real keyboard switches to its full-screen entry there I could not see.

## Known limits

- The tail of a Q reaches about .02 of a square (1 px at 21 x 21) into the top of a repeat bar at the standard
  size, more at larger letters. The letter is drawn over the bar. The suite states this limit as an assertion.
- At letters 110 percent the gap between a capital and the repeat bar is about .033 of a square (1.7 px at
  21 x 21); at the standard size .055.
- A color that is held back is lost when the screen is left; the stored set stays the last one that passed.
- The preview grids of the fill and repair dialogs and of History do not get the appearance (not in my wiring);
  they draw with the standard colors on a transparent background, as in 1.0, plus the new trouble flag.
- Frame time was not measured. By construction: no allocation per square or per frame in `onDraw` (one reused
  Paint, Path and glyph buffer), the overlays are merged into one int per square only when an overlay changes,
  and locks cost one `lockedTokens()` call per frame and none for a puzzle without locks.

## Integration edits (not made; for the integrator)

Keyboard, `MainActivity.buildUi`. Declare once near the top of the method
`final Appearance look = Appearance.from(getSharedPreferences("studio", 0).getAll());` and pass it to the grid in
place of the expression there now (`grid.setAppearance(look);`). Then:

- old `key.setTextSize(17); key.setTypeface(null, Typeface.BOLD); ...`
  new `key.setTextSize(look.keyTextSp); key.setTypeface(null, Typeface.BOLD); ...`
- old `LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1); lp.setMargins(dp(1), dp(2), dp(1), dp(2)); keys.addView(key, lp);`
  new `LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(look.keyHeightDp), 1); lp.setMargins(dp(look.keySideGapDp()), dp(look.keyGapDp), dp(look.keySideGapDp()), dp(look.keyGapDp)); keys.addView(key, lp);`
  (`keySideGapDp()` is a float; MainActivity's `dp` takes an int today, so either add a float overload that
  rounds, as AppearanceScreen has, or write `Math.round(look.keySideGapDp() * density)`.)
- old `keyboard.addView(commands, new LinearLayout.LayoutParams(-1, dp(42)));`
  new `keyboard.addView(commands, new LinearLayout.LayoutParams(-1, dp(look.commandRowDp())));`
- `SolveScreen` builds the same keys (`key.setTextSize(17)`, `new LayoutParams(0, dp(40), 1)`,
  `lp.setMargins(dp(1), dp(2), dp(1), dp(2))`) and its own `GridView`; the same three replacements and
  `grid.setAppearance(look)` apply there if the test-solve screen should follow the settings.
- `buildUi` runs again whenever the grid screen is shown, so a change made in Appearance is picked up on return.

Clue and review views, `ClueListView`, `ClueEditorView`, `QualityScreen` (constructor of each; give each an
`Appearance look` from the same preferences):

- old `setBackgroundColor(PAPER)` new `setBackgroundColor(look.clueBackground)`
- body text: old `label("", 14, INK)` and `clue.setTextColor(INK)` new `look.clueText` in place of `INK`. Leave the
  header bar (`header.setBackgroundColor(INK)`) and its white text alone; it is the app's bar, not clue text.
- accents drawn on the background: old `TEAL`, `MUTED`, `AMBER` (and `RED` in QualityScreen) new
  `look.clueTint(TEAL)` and so on, so status colors stay readable on a dark background.
- The All clues list sizes are already read by `ClueAppearance` in the CLUES helper's branch from the same four
  keys this screen writes (`clueDensity`, `clueFontSp`, `clueRowPadDp`, `clueRowHeightDp`); nothing to change.
  Once both files are in one tree, an assertion that `Appearance.cluePreset(d)` equals `ClueAppearance`'s preset
  for the three densities, and that the ranges agree (11..24, 0..16, 20..72), would pin the two together.

Other:

- System Back from Appearance to Settings, `MainActivity.onBackPressed`: add before the existing line
  `if (screen.equals("appearance")) { showSettings(); return; }`.
- Preview grids (`previewFill` and `previewRepair` in MainActivity, `HistoryDialog`): `view.setAppearance(look)`
  if they should follow the settings. Their captions name colors ("Red squares change. Blue squares are
  protected ..."); with custom colors a caption by shape is safer (changed squares carry the corner flag,
  protected squares the solid corner square).
- Repeats: whoever computes repeat families calls `grid.showRepeats(strict, advisory)` with every square of every
  answer in each family, and `grid.clearRepeats()` when there are none. Nothing calls them yet.
- The owner also asked for a way into Appearance from the screens it affects; only the Settings row exists.
- `SettingsScreen.render()`: my row is the last line of the "Display and keyboard" section; the CLUES helper adds
  a "Clue references" section to the same method, so the two edits may touch in a merge.

## Not verified

- Nothing was seen on a device or an emulator. Everything said about how things look comes from PNG files and
  text dumps made on the host by the scratch harness copy described above.
- TalkBack, a real soft keyboard, system bars and cutouts, dark system theme, and touch on a real screen
  (sliders, taps on small sample squares) were not tried. Content descriptions were read in the dumps only.
- No APK was built and no instrumented test was run or written.
- ProjectStatus was not updated: the rules forbid touching another repository, so that update is the
  coordinator's.

## Edits outside my files

- `tests/run_java.py`: `'AppearanceTest'` appended to the `tests` list (the brief asks for it).
- `SettingsScreen.java`: `void appearance();` added to `Host` after `void back();`; one row
  `action("Appearance", "", () -> host.appearance());` after the keyboard switch in "Display and keyboard".
- `MainActivity.java`: in `buildUi`, after the grid is created,
  `grid.setAppearance(Appearance.from(getSharedPreferences("studio", 0).getAll()));`; in the Host given to
  `SettingsScreen`, `public void appearance() { showAppearance(); }`; the new method `showAppearance()`
  (`leaveWorkspace(); screen = "appearance"; themeView = null; setContentView(new AppearanceScreen(this,
  getSharedPreferences("studio", 0), this::showSettings));`).

## Verified

- `bash tooling/cloud_session.sh compile`: "Compiled 50 sources." (stage 3 sources).
- `python3 tests/run_java.py`: 13 suites pass; AppearanceTest 102,800 assertions.
- `grep -c` for U+2014 in every file I changed: 0.
- `bash tooling/cloud_session.sh check`, run once, on commit e74e5c0 (stage 3) with a clean tree, 15:17 to 15:39 UTC
  (the machine was shared with other helpers' test runs): exit code 0, last line "Session host checks passed.";
  engine tests "# tests 79, # pass 79, # fail 0"; "PASS AppearanceTest: 102800 assertions" in its model step. Its
  phase 2 verifier printed one unresolved benchmark (21 x 21 rebus, cold, still searching at 20 s); the script
  does not count that as a failure and it does not involve my files.

## Final report

Paths are under `/home/user/wt/grid`; Java sources are in `android/app/src/main/java/com/jon/crosswordstudio/`.

### 1. What I did, by file

- `GridLook.java` (new, pure Java, no Android class). The state of a square as ten bits (block, cursor, answer,
  entered, locked, strict, advisory, trouble, protected, circle); `fill(state, appearance)` and `marks(state)`,
  which are the precedence function the brief asks for; `ink` and `bold` for entered against suggested; every
  geometry factor as a named constant; the baselines of a number and a letter at a custom size; `sizesFit`;
  `describe(...)` for the content description.
- `GridView.java` (rewritten). Draws what GridLook decides with the colors and sizes of an `Appearance`. One
  helper per mark: `drawProtected`, `drawRing`, `drawFlag`, `drawRepeat`, `drawLock`, `drawLines`, `drawCursor`.
  `bind`, `showTrouble`, `showProtected`, `resetZoom`, `toggleZoom` and `Listener` are as they were. New:
  `showRepeats(Set<Integer> strictCells, Set<Integer> advisoryCells)`, `clearRepeats()`,
  `setAppearance(Appearance)`, `appearance()`, `showWindow(column, row, columns, rows)`. Entered against
  suggested is still `puzzle.manual[i] != ' '`. Locks are read once per frame with `puzzle.lockedTokens()`,
  which is what `puzzle.lockedCell(i)` reads on every call; the content description uses `lockedCell`.
- `Appearance.java` (new, pure Java). 20 stored settings over the "studio" preferences snapshot: 13 grid colors,
  letter and number size, key height, spacing and letter size, clue background and text. Each key is listed
  with type, standard value, range and meaning in the class comment. Strict `#RRGGBB` parsing, WCAG contrast,
  CIE76 color difference, 43 color rules and one size rule with short reasons, presets Standard and High
  contrast, `change`, `presetChange`, `resetChange(group)`, `resetAllChange`, `from` (always usable), `unchecked`
  (for the screen's sample), `held`, `clueTint`, and the four All clues list keys read the way ClueAppearance
  reads them.
- `AppearanceScreen.java` (new). Header (back to Settings, Undo after a preset or reset, Reset all); a sample
  drawn by the real GridView with two clue rows and three keys; a one-line status; presets; Grid, Keyboard and
  Clues groups, each with its Reset; color chips; steppers; a docked color editor (hex field and three sliders).
  The sample sits beside the choices when the screen is wider than tall.
- `tests/AppearanceTest.java` (new host suite, 102,800 assertions): the standard look against every 1.0 constant;
  storage round trips; bad stored values; every color rule refused and accepted at its threshold; the size rule
  for every pair of sizes; presets; resets; the clue list keys; clue tints; the fill and marks of all 1,024
  combinations of square states; where every mark sits, at every allowed size; the content description.
- Wiring: item 4. This file holds decisions, measurements, render findings and the integration edits.

### 2. What I verified and how; what I did not

- `bash tooling/cloud_session.sh compile`: "Compiled 50 sources."
- `python3 tests/run_java.py`: all 13 suites pass; "PASS AppearanceTest: 102800 assertions".
- `grep -c` for U+2014 in every file I changed: 0.
- `bash tooling/cloud_session.sh check`: passed, once, on e74e5c0 (see "Verified" above).
- Host renders, not a device: the scratch copy of the HARNESS helper's renderer described under "What the
  renders showed". Every scenario of the last runs passed and every Appearance snapshot has 0 check findings.
- Not verified: anything on a device or emulator; TalkBack; a real soft keyboard; system bars; touch (sliders,
  taps on the small sample); frame time; an APK build; instrumented tests (I wrote none). The typeface figures
  the geometry assertions use were measured in the host renderer, not on a device.

### 3. What is not done, and known defects

- Keyboard sizes and clue colors are stored and previewed but not applied in the real keyboard or the clue and
  review views. That is integration work by the brief; the exact edits are under "Integration edits", including
  `SolveScreen`, which has its own keys and grid.
- Nothing calls `showRepeats` yet; the grid only draws what it is given.
- Preview grids (fill preview, repair preview, History) do not receive the appearance; they keep the standard
  colors. Their captions name colors ("Red squares change. Blue squares are protected").
- No shortcut into Appearance from the screens it affects; only the Settings row.
- The limits listed under "Known limits" (the tail of a Q and the repeat bar; the gap under a letter at 110
  percent; a held-back choice is dropped on leaving).
- System Back from Appearance goes to the grid, not to Settings (the on-screen button goes to Settings).
- On a 360 x 640 dp screen with the keyboard up, two of the three sliders are under the keyboard (the hex field
  and the sample stay in view).
- Seen in passing, not mine: three subtitles of fill rows on the Settings screen are cut at 412 dp wide.

### 4. Every edit outside my own files

The section "Edits outside my files" above: `tests/run_java.py` (one word), `SettingsScreen.java` (one Host method,
one row), `MainActivity.java` (one call in `buildUi`, one Host method, one new method). Nothing else. I did not
touch `HANDOFF.md`, `wip-1.1/`, another worktree, the shared cache or another repository, and I pushed nothing.
ProjectStatus was not updated; by the rules that is the coordinator's.

### 5. Decisions to confirm, and what other work must match

Decisions: 1 (fill precedence), 2 (the trouble flag), 16 (sizes and their rule), 11 (holding a set back), 12 (Undo),
5 (five derived colors), 7 (three new standard colors), 10 (one spacing value for the keys), 15 (system Back).

Names, keys and shapes:

- Preference keys in "studio": `gridCanvas`, `gridLight`, `gridBlock`, `gridLine`, `gridEntered`, `gridSuggested`,
  `gridNumber`, `gridSelected`, `gridAnswer`, `gridTrouble`, `gridStrict`, `gridAdvisory`, `gridLock` (Strings
  "#RRGGBB"); `gridLetterPct`, `gridNumberPct`, `keyHeightDp`, `keyGapDp`, `keyTextSp` (Integers);
  `clueBackground`, `clueText` (Strings).
- Shared with the CLUES helper: `clueDensity` ("dense", "normal", "roomy"), `clueFontSp` 11..24, `clueRowPadDp`
  0..16, `clueRowHeightDp` 20..72, presets {14, 3, 24}, {15, 8, 34}, {16, 12, 48}, and the 1.0 key
  `clueListCompact`, read while no density is stored. I copied these from `ClueAppearance.java` in
  `/home/user/wt/clues` as it was when I read it; if that file changed since, `Appearance.cluePreset`,
  `clueDensity` and the `CLUE_*` bounds must follow.
- Views read `Appearance.from(prefs.getAll())`. Only the Appearance screen uses `Appearance.unchecked`.
- `GridView.showRepeats(strict, advisory)` takes every square of every answer in each family.
- `SettingsScreen.Host` has a new method `appearance()`; any other implementer of that interface must add it.
- `MainActivity.screen` takes the new value "appearance".
- Possible merge contact: `SettingsScreen.render()` (my row and the CLUES helper's section), `MainActivity.buildUi`
  near the grid's creation, and the Host object in `showSettings`.

### 6. Last commit and the whole check

The whole check passed on e74e5c0 (stage 3). The last commit on the branch is the one after it; it changes only
this file (the check result and this report), so the checked sources are the sources of the branch tip.
