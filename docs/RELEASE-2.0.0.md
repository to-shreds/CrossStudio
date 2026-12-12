# Crossword Studio 2.0.0

- **Crossword Studio** opens the new interface, the same one as CrossWeb, packaged inside the app. It works offline; only historical clue lookups and puzzle downloads use the network, as before.
- The first time it opens, it copies your 1.x puzzles, their checkpoints, your word ratings, your history settings, your fill settings, vocabulary tracking with its counts, your colors and sizes, your button layouts, and the layout gallery’s filters, favorites and recently used layouts into its own storage. Your 1.x files are not changed, moved or deleted.
- **Crossword Studio Classic** is the 1.x interface, unchanged, under its own icon. Use it if something you need is not yet in the new interface. A puzzle you edit in Classic after the first opening moves to the new interface by export and import.
- Complete Puzzle keeps searching in the background, with a notification, when you leave the app; reopening the app shows the same search, not a second one.
- A Complete Puzzle search that reads a local clue file runs while the app is open and never looks clues up online. After the app closes, Resume asks for that file again and continues the same search from its last checkpoint; it continues only with the same file.
- **Menu > Test solve** solves a blank copy of the finished grid with your clues, with Check, Reveal, Rebus and Reset. Your construction is not changed.
- Repeat marks and the Repeats and Pangram tiles update while you type, once the grid has been still for a moment.
- After each edit, and when a puzzle opens, the app looks for a fill that keeps your letters and shows it in gray, without an Undo step, as in 1.x. The state above the grid says how it went; when nothing keeps your letters it offers a fill that changes some of them, to preview and apply as one Undo step. Settings > Fill and search, all puzzles can turn it off.
- **Delete word** keeps the deleted word out of every fill for the rest of the session, as in 1.x; Undo brings it back.
- Pinch with two fingers to zoom the grid from 75 to 300 percent, as in 1.x; 2× and Fit switch between double size and the whole grid.
- Hold a finger on a square for the answer’s actions, as in 1.x: Keep, Lock or Unlock, Words…, Delete word, Leave out of this puzzle, Rate for every puzzle, the clue, and Black square.
- **Settings > Fill and search, all puzzles** has the 1.x fill settings: word scoring, search intensity and its time, pangram and repeated words, rare letters, double pangram, and the Recommended defaults and Legacy / fast presets.
- **Keep entire fill**, in the menu, enters every gray letter at once as one Undo step, as in 1.x. If the fill misses a requirement, you are told what it misses first, and keeping it records a waiver that Puzzle quality shows.
- The **Repeats** and **Pangram** tiles open those checks alone, with the 1.x actions: Allow in this puzzle, Stop allowing, Dismiss, Show again, Improve around and Improve fill.
- **Alternative fills** searches holding only your locks and lists the distinct checked fills it finds, each to preview and apply as one Undo step, as in 1.x.
- **Settings > Appearance** has the 1.x choices: Standard or High contrast, the 13 grid colors, letter and number size, key height, spacing and letter size, and the clue views’ background and text. Colors that would be hard to read together, or numbers that would reach the letters, are not applied until they pass, and Settings says why.
- The All clues list has the 1.x Dense, Normal and Roomy rows; Settings > Clue list also sets its text size, padding and row height.
- **Settings > Buttons** chooses a layout for all puzzles or for this puzzle only, as in 1.x. A puzzle’s own layout is saved with it, so it opens the same way in Classic.
- The typing keys behave as in 1.x: in portrait, a grid too small to read with the keys on screen opens without them until you tap Show keys; a short screen keeps them at most 36 dp high; with the phone on its side they stand beside the grid. ‹ Entry and Entry › move between answers.
- **Vocabulary tracking**, in Settings > Fill and search, works as in 1.x: answers the fill chose in several of your saved puzzles are used a little less often, never excluded. A puzzle can be left out, and Clear vocabulary tracking forgets the counts. It stays off until you turn it on, and nothing leaves the device.
- The phone status row is back: on a phone, Pangram, Repeats and Repair stand beside the fill state, and Repair shows ● while no fill has been found and ! when none exists, as in 1.x.
- **Layouts** has the 1.x gallery choices again: target publication with its word limits and the editorial-exception option, puzzle type, target day, ten sorts, word, black-square, longest-answer, theme-slot and three-letter limits, favorites and recently used. The layout you choose opens with the target publication, puzzle type and day.
- If Android System WebView on the device is older than version 98, the new interface cannot open. The app explains this and offers to update WebView or to open Classic.

Install over the regular Crossword Studio app with **Update**. A copy labeled Crossword Studio QA has separate storage and does not receive your regular puzzles.
