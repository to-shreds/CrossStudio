# GRID helper notes (grid markers and Appearance settings)

Worktree `/home/user/wt/grid`, branch `wt/grid`. Started 2026-12-09 13:36:59 UTC (`date -u`).
Assignment: `wip-1.1/briefs/09-grid.md`, rules `wip-1.1/briefs/00-common.md`.

## State

- 13:37 Read the two briefs, PLAN-1.1 (all), wip-1.1/README.md (all), AGENTS.md, HANDOFF.md (top, phase table,
  owner sections), GridView.java, Puzzle.java, SettingsScreen.java, FillSettings.java, the grid and settings
  parts of MainActivity.java, and `/home/user/wt/clues/.../ClueAppearance.java` (read only).
- Baseline before any edit: `bash tooling/cloud_session.sh compile` gives "Compiled 46 sources."; `python3 tests/run_java.py`
  passes all 12 suites (LockModelTest 1826 assertions).
- Stage 1 (committed): `Appearance.java`, `GridLook.java`, rewritten `GridView.java`, `tests/AppearanceTest.java`
  (97,851 assertions), `tests/run_java.py` lists the new suite. `python3 tests/run_java.py`: 13 suites pass.
- Stage 2 (committed 14:42 UTC, before any render of it): `AppearanceScreen.java`, the three wiring edits (one row and one
  Host method in `SettingsScreen.java`; `showAppearance()`, the Host method and `grid.setAppearance(...)` in
  `MainActivity.java`), `Appearance.unchecked` and `Appearance.refused` with their assertions (98,127 in the suite).
  `bash tooling/cloud_session.sh compile`: "Compiled 50 sources."; `python3 tests/run_java.py`: 13 suites pass.
- Stage 3 (next): look at the screen through a scratch copy of the HARNESS helper's host renderer, fix what it shows,
  write the integration edits out below, run the whole host check once.

## Files

- `android/.../Appearance.java` (new, pure Java, no Android import): keys, standard values, ranges, parsing,
  rules, presets, resets, derived colors, the All clues list keys read the way ClueAppearance reads them.
- `android/.../GridLook.java` (new, pure Java): the state bits of a square, `fill(state, appearance)`,
  `marks(state)`, `ink`, `bold`, every geometry factor as a named constant, `describe(...)` for the content
  description. This is the "pure static function" of the brief. It is a file of its own, not a method of
  GridView, so the host suite never loads a View class: in GitHub Actions the model suites run against the
  SDK's stub android.jar, where any Android method throws, and that cannot be tried in this session.
  `javap` on the compiled test shows it references only Appearance, GridLook and java.* classes.
- `android/.../GridView.java` (rewritten): draws what GridLook decides with the colors of an Appearance.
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
   draw order. Differences from 1.0 by design: the trouble flag, and decision 1.
4. Stored keys (13 grid colors, 2 grid sizes, 3 key sizes, 2 clue colors) are listed with standard value,
   range and meaning in the class comment of Appearance.java. Colors are Strings "#RRGGBB" (strict parse), numbers
   Integers. Wrong type or malformed: standard value. Number out of range: nearest bound (same convention as
   ClueAppearance). A stored color set that breaks a rule is ignored as a set (grid colors, or clue colors).
5. Five 1.0 colors are not settings of their own; they are derived so that the standard values are exactly the 1.0
   constants and they follow the user's colors: selection outline (from the selected square), selected block
   (from blocks), circle ring (from numbers), repair preview tint (from light squares), each by keeping its 1.0
   offset per channel (`Appearance.shift`); the repair preview mark is the lock color (standard #345C8C, which
   is the 1.0 mark color). Reason: the owner listed about a dozen items; 18 swatches is not compact.
6. Marker colors (trouble flag, repeat bars) are derived from each tint: the tint's hue as a strong shade, moved
   toward the entered-letter color only as far as needed to reach 3 to 1 on every fill (`Appearance.marker`).
   Standard: flag #BF371D, strict bar #BF1D76, advisory bar #797023.
7. New standard colors: strict repeat tint #FCD4EA, advisory repeat tint #FFF3C4, lock #345C8C.
8. Rules (Appearance.RULES, 43 rules): blocks against light squares 3 to 1; entered letters 4.5 to 1 on every
   fill; suggested letters and numbers 3 to 1 on light squares and 2.5 to 1 on the other fills (the 1.0 palette
   has suggested letters at 2.80 on the selected square, so 3 everywhere would refuse the standard palette);
   suggested against entered letters 2 to 1; grid lines 1.5 to 1; padlock 3 to 1 on every fill; the six fills
   pairwise at least 8 apart in CIE76 color difference (WCAG contrast cannot tell two pale tints of different
   hue apart: trouble against selected answer is 1.0 to 1; the standard palette's closest pair is 9.4); clue
   text 4.5 to 1 on its background.
9. Presets: Standard (removes the color keys) and High contrast (black on white, saturated tints). Sizes are
   not part of a preset.
10. Keyboard: one spacing value. `keyGapDp` is the margin above and below a key; left and right get half of it.
    At the standard 2 this is 1.0's (1, 2, 1, 2) dp margins. The command row is `keyHeightDp + 2` (1.0: 42).

## Measurements

- `java -cp .:build/model-regressions Margins` (scratch program in /tmp, prints rule margins): standard palette
  tightest rule "Suggested too faint on Cursor" 2.80 of 2.5; closest fills light and answer 9.38 of 8.0; high
  contrast tightest "Suggested too close to Entered" 3.00 of 2.0. Marker contrast, least over all fills:
  standard flag 3.82, strict bar 3.95, advisory bar 3.47, padlock 4.72; high contrast 3.33, 3.26, 3.37, 5.20.

## Not verified

- Nothing was seen on a screen. No view can be drawn in this session.

## Edits outside my files

- `tests/run_java.py`: `'AppearanceTest'` appended to the `tests` list (the brief asks for it).
