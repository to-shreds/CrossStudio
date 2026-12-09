# GRID: the grid's markers and the Appearance settings

Worktree `/home/user/wt/grid`, branch `wt/grid`. It starts from the first stage of the lock model (commit f73031d merged with the current branch), so `Puzzle.lockedCell(int)`, `Puzzle.locked(Entry)` and `Puzzle.lockedTokens()` exist and the model suites pass. Read `00-common.md` first, then `docs/PLAN-1.1.md` section 5 (second and third paragraphs: live highlights and indicators) and section 7 (the opening paragraph, the "Appearance section" bullet and the closing paragraph), `HANDOFF.md` section "Additional owner construction and quality-screen requirements", and decisions D13 and D14 in `wip-1.1/README.md` section 3.

## Part 1: `GridView.java`

Today the view draws with hardcoded colors and has two overlays, `showTrouble` and `showProtected`. Make it the one place that shows the state of every square, readable without relying on color alone:

1. Colors and sizes come from an `Appearance` object (Part 2) instead of constants. The defaults reproduce today's palette exactly.
2. Locked squares carry a subtle persistent marker read from the puzzle itself (`puzzle.lockedCell(i)`), distinct from the corner mark of a repair preview (`showProtected`) and from the trouble tint. It must stay visible on a selected square and must not crowd the clue number or the letter at the size of a 21 x 21 grid on a phone.
3. Repeat highlights: `showRepeats(Set<Integer> strictCells, Set<Integer> advisoryCells)` and `clearRepeats()`. Strict and advisory look different in shape as well as in color (for example a solid against a dashed outline, or a corner flag against a dot). Both entries of a repeat are marked by the caller passing all their squares; a square in two families is still one marker.
4. Everything coexists: block, selected square, selected answer, entered against suggested letters (weight as well as color), lock, strict repeat, advisory repeat, trouble, protected preview, circle, rebus text. Decide the order of precedence for fills and the placement of each marker so that no state hides another, and put that decision in a pure static function (cell state in, fill color and markers out) so a host suite can check the whole table.
5. Entered against suggested stays `puzzle.manual[i] != ' '` as today. Keep `bind`, `showTrouble`, `showProtected`, `resetZoom`, `toggleZoom` and the `Listener` interface exactly as they are: other code calls them.
6. Drawing stays cheap: nothing allocated per square in `onDraw`, the lock lookup done once per frame, no engine calls.
7. Content description: keep it short and useful. Do not narrate.

Views cannot be drawn in this session, so you will not see your result. Another helper is building a host screenshot tool; the coordinator will render your grid with it afterwards. Write the drawing code so it is easy to check by reading: named constants for every geometry factor, one helper per marker.

## Part 2: Appearance

An app-level settings model and screen (not per puzzle, never part of exports or PDF output):

1. `Appearance.java`, pure Java over a snapshot of the "studio" SharedPreferences (the way `ClueAppearance` in `/home/user/wt/clues/android/app/src/main/java/com/jon/crosswordstudio/ClueAppearance.java` does it; read that file, it belongs to another helper and is not in your worktree). Grid: canvas background, light squares, blocks, grid lines, entered letters, suggested letters, clue numbers, selected square, selected answer, warning colors (trouble, strict repeat, advisory repeat), lock marker, letter size and number size as scale factors. Keyboard: key height, gap and text size (find today's values in `MainActivity.buildUi`; your defaults equal them). Clue and review views: background and text color. Every key has a default, a type, a range and a one-line meaning in a comment; a stored value of the wrong type or out of range falls back safely.
2. Validation: colors parse strictly; contrast is checked with the WCAG ratio and a choice that would make letters unreadable or two states indistinguishable is refused with a short reason (for example entered letters against light squares at least 4.5 to 1; suggested letters and numbers at least 3 to 1; selection, trouble and repeat tints distinguishable from the plain square and from each other; blocks distinguishable from light squares). Markers keep their non-color cue whatever the colors are.
3. Presets (at least the default and one high-contrast set) plus per-item choice, reset per view and reset all.
4. `AppearanceScreen.java`: compact, grouped by view (Grid, Keyboard, Clues), a live preview at the top drawn by the real `GridView` on a small sample puzzle that shows an entered answer, a suggested answer, a locked answer, the selection, a strict and an advisory repeat, a circle and a rebus square, plus a few sample keys and two sample clue rows. The Clues group edits the keys of `ClueAppearance` by name (`clueDensity`, `clueFontSp`, `clueRowPadDp`, `clueRowHeightDp`, with the ranges and defaults stated in that file) through the preferences, not through the class, so your code compiles without it. Labels only; no explanatory paragraphs.
5. A host suite, `tests/AppearanceTest.java` (added to `tests/run_java.py`): the defaults equal today's constants, persistence round trip, bad stored values, every validation rule both ways, presets, the resets, and the cell-state table of Part 1.

## Wiring

`MainActivity.java`, `SettingsScreen.java` and the clue views are being rewritten by other helpers right now, so do not restructure them. You may add exactly: one "Appearance" row in `SettingsScreen.java` with one new method on its `Host` interface; one `showAppearance()` method in `MainActivity.java` with that Host method's implementation; and the one call that hands the current `Appearance` to the grid where the grid is created in `buildUi`. Applying the keyboard values in `buildUi` and the clue colors in the clue views is integration work: write the exact edits needed (file, method, old line, new line) in your notes instead of making them.

## Files

Yours: `GridView.java`, `Appearance.java`, `AppearanceScreen.java`, `tests/AppearanceTest.java`, other new files. Not yours: everything else, except the three small edits named under Wiring.

## Time

Aim to deliver within about three hours.
