# Crossword Studio 0.1.0

This first Android build is a construction workbench for 15 × 15 and 21 × 21 American newspaper grids. It works offline and keeps your own entries separate from the filler’s suggestions.

## Install

Download `Crossword-Studio-0.1.0.apk` on a 64-bit Android device running Android 10 or newer, then open it. If Android asks, allow that browser or file manager to install this application. This is a directly installed development build, so it does not come through Google Play.

The APK contains ARM64 and x86_64 libraries. The separate source archive is for development and is not needed to use the app.

## First construction session

1. Open the app. The Daily 15 starter should receive a complete suggested fill after the offline dictionary loads.
2. For a Sunday grid, choose Menu, New 21 × 21 puzzle, then Sunday 21. Sunday practice contains two fixed example anchors.
3. Tap a square. Tap it again, or use Across/Down, to change direction.
4. Tap Keys to show the keyboard, then enter your own letters. Hide keys restores space for the full grid. Zoom magnifies the area around your selection; drag to move and pinch to adjust.
5. Dark letters are yours. Gray letters are part of a complete checked fill. When you change your letters, incompatible suggestions disappear and the app searches for a new completion automatically.
6. Keep word turns the selected gray answer into your fixed work. Words opens matching candidates. A check mark means the candidate belongs to an actual complete fill already found. A matching word without that mark still needs a full-grid search.
7. Use Undo and Redo during the session. Work also saves automatically, and Puzzles switches between saved constructions.

Use the block key to add or remove black squares. Rotational symmetry starts on and can be changed in Menu. Structural problems, including two-letter entries and disconnected sections, are shown before search. The blank-grid option is for designing a pattern with blocks; an open 21 × 21 square is not a sensible starting layout for ordinary newspaper fill.

## Fill quality

Familiar fill is the default. It combines the source list’s clean rating with an additional check for familiar words and phrase components, plus editable exclusions. It is deliberately more restrictive than the source list alone. It still needs your editorial judgment, and it may exclude a good unusual answer.

Menu, Wordlist settings also provides Clean source and Broader source. The app never switches to a wider list on its own. A fully entered manual answer is allowed even when it falls outside the selected list. The status tells you when a completion includes such fixed answers.

To keep an unwanted answer out of future suggestions, long-press it in Words or add it under Menu, Banned words. Bans apply to automatic fill across your saved puzzles.

## If a fill takes time

Search time varies with the grid and the fixed entries. The starter grids include checked example completions for a quick first view. An incompatible edit requires a new search; those gray examples do not become fixed entries.

A completed gray grid is an actual valid completion under the selected vocabulary. A direct contradiction or a fully exhausted exact search can establish that there is no completion under those settings. A timed-out search cannot establish that. In that case the app says that no complete fill has been found yet, and preserves your entries.

New fill tries a different arrangement. Search longer gives a difficult case up to two minutes. Undo lets you return to your previous entry. The first build does not yet identify the smallest set of your fixed words to replace or present ranked repair plans.

## Preserve your work

Menu, Export project keeps your fixed letters, preferences, cached suggestion, and original imported metadata. Import project / IPUZ opens either that format or a supported 15 × 15 or 21 × 21 IPUZ file. When an external editor changes an exported IPUZ, its visible answer grid takes priority over an older embedded construction snapshot.

The first build has no clue editor. Original imported clues stay in project exports. IPUZ export preserves unchanged imported clues, but safely refuses a changed clue-bearing answer grid because it cannot yet update clue associations. Project export remains available in that situation.

Undo history is limited to the current session. Project saves are the durable record. Keep an exported copy before changing devices.

## Useful first feedback

The highest-value test is to place a word of your own on each grid size and watch whether the automatic refill remains comfortable on your phone. Note any unfamiliar suggested words, a change that stalls, or a control that is awkward to use. An exported project is the most useful way to reproduce a difficult filling case.
