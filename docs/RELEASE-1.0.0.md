# CrossStudio 1.0.0

CrossStudio 1.0 brings the planned fill optimization and theme-layout work together with new editing, review and solving tools in one update. It installs over 0.4.1 and keeps your puzzles, clues, history, word ratings and settings.

**Repair that never interrupts.** The Repair button beside the status line opens the repair workshop whenever you want it. It stays muted while a checked fill exists, turns amber (Repair ●) while no fill has been found yet, and red (Repair !) when no completion exists with your letters. Nothing opens a window or starts a repair search by itself. The workshop itself works as in 0.4.1.

**A shorter menu and a real Settings screen.** Menu has six groups on one sheet: Puzzles, Construction, Fill & repair, Review & submission, Import & export, and Settings & help. Settings shows every choice with its current value, and keeps the setting for all puzzles apart from the open puzzle’s own choice.

**Advanced fill by default.** Advanced word scoring is now the default for all puzzles. If you chose Standard in 0.4.1, that choice is kept, and so is every puzzle’s own choice (Always Standard here or Always Advanced here). Settings, Legacy / fast returns automatic fill to the exact 0.4.1 behavior in one tap.

**Pangrams and repeated words.** Two personal requirements are on by default: every letter from A to Z appears in the grid, and automatic fill avoids clear repeats such as LEGO SET with ART SET, SET with SETS, or ICE CREAM with ICE CUBE (SET with ASSET is not a repeat). Each can be Off, Prefer or Require, for all puzzles or for one. A fill that misses a requirement is still shown, labeled with what it misses, while the search keeps looking. Keeping such a fill asks first and records that you waived the requirement for that puzzle. Answers you type are never removed. A theme built on a shared word can list it under Allowed repeats in this puzzle, and a double pangram is available as an optional stretch goal.

**Search intensity and better fills.** Quick stops at the first fill that meets your requirements (20 seconds at most by default), Balanced, the default, keeps improving for 30 seconds, and Best quality for 60. Each allowance can be changed in Settings. Every fill shown is checked first, and the fill on screen never gets worse while a search improves it. Fill & repair adds Improve fill, Improve around this square (only the nearby answers) and Alternative fills (compare other checked fills before choosing one). Your current fill stays until you accept another.

**288 layouts with publisher filters.** The layout gallery grows from 48 to 288 layouts: 162 at 15 × 15 and 126 at 21 × 21. Filter and sort by size, publisher, themed or themeless, target day, word and block counts, room for long answers and favorites. Publisher limits come from the same rules the submission desk uses; layouts that would need an editor’s exception are hidden unless you include them. 107 layouts come with a checked starter fill made under the app’s defaults; the rest have checked geometry and start a fill search when you choose them.

**New layouts built around your theme.** Theme workshop / word placement has a third choice, New layouts built around my theme. It sets your theme answers in symmetric positions (revealer in the middle or at the bottom right, Across or either direction, `[STAR]` for a rebus square), builds new symmetric block patterns around them that differ from every gallery layout in any rotation or reflection, and tests each with the real fill engine within the search time you choose (about 1, 3 or 5 minutes). Fills that meet your requirements are listed first; any other fill is marked provisional with what it misses. Every new layout says whether it filled and why not, and Start from this layout without a fill opens one as a new puzzle. Nothing is created until you choose. Preset searches now also try the mirror image of every preset.

**Puzzle quality, two clue views and previews.** Review & submission has Puzzle quality, which gathers your requirements, fill advisories, clue checks, rough clue-style heuristics and the publisher’s rules, each labeled as a fact, a requirement or a heuristic. Clues adds All clues, a compact list where every clue can be edited in place, filtered and searched; it edits the same saved clues as the one-at-a-time view. Submission preview shows the solver’s and the editor’s views.

**Test solve and vocabulary tracking.** Test solve lets you solve your own puzzle with Check and Reveal on a separate copy; your letters, clues and history are never changed. Optional vocabulary tracking (off by default, in Settings) counts how many of your saved puzzles use each automatically filled answer and gently favors other answers once one is overused. It stays on the device, can be cleared at any time, and any puzzle can be left out.

The APK keeps the existing application ID and original signing certificate, with versionCode 6, for Android 10 or later on ARM64 and x86_64. On the phone where CrossStudio is installed, open the APK and choose **Update**, then **Open**. Existing projects, history and word lists stay in app storage.

## Verification and limits

VERIFICATION_PLACEHOLDER
