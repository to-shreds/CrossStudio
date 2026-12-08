# Crossword Studio 1.0

This Android update brings fill optimization, pangram and repeated-word requirements, a 288-layout gallery, new layouts built around your theme, puzzle quality review, an All clues view and test solving to the 15 × 15 and 21 × 21 construction workbench, alongside the repair workshop, Advanced fill, personal word ratings and the authoring and submission tools. You can continue your saved puzzles and keep working offline; history references and optional AI use a network connection when you request them.

## Install or update

When the signed 1.0 APK is available in the private release, download it on your 64-bit Android 10 or newer device. Open the file, allow installation from the browser or file manager if Android asks, and choose **Update**. Open CrossStudio to see your saved projects. Export any project you want to move to another device. Uninstalling removes private local data. [Release status](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/STATUS.md)

The APK includes ARM64 and x86_64 support. The separate source archive is for development and is not needed to use the app.

## Fill a grid

The keyboard opens by default. Tap a square and type. Tap the same square again, or Across/Down, to change direction. Hide keys gives the grid more room. Zoom, dragging, and pinching help on a small screen.

Dark letters are your fixed entries. Gray letters belong to a complete checked fill and can change after an edit. Keep word accepts the selected suggestion. Words shows candidates: a check mark means a candidate belongs to an actual complete fill; an unchecked match still needs a completion search. New fill asks for another arrangement.

Settings, Wordlist for this puzzle offers Familiar, Clean source, and Broader source. Familiar is the default. The app does not loosen that choice automatically. A fully entered manual answer can be an intentional exception to the wordlist, and the app never flags anything you typed.

## Fill method, requirements and search time

Menu, Settings & help, Settings holds every fill choice. Each one has a setting for all puzzles and a choice for the open puzzle (Follow all puzzles, or a value for this puzzle only).

Advanced word scoring is the default. It scores automatic answers with free, openly licensed word-quality data and tries the better-scoring answers first, treats phrases such as ICED TEA and ON THE GO fairly, and can use about 200 common answers the source list scored too low, such as PIECE OF CAKE. It does not add any other words. Standard is the original scoring. A Standard choice you saved in 0.4.1 is kept, and so is any puzzle’s Always Standard here or Always Advanced here. Menu, About / credits lists every data source and its license.

Two personal requirements are on by default. Pangram means every letter A to Z appears in the grid (a rebus square counts each of its letters once). Repeated words means automatic fill avoids clear repeats such as LEGO SET with ART SET, SET with SETS, or ICE CREAM with ICE CUBE; SET with ASSET or CAT with CATCH is not a repeat. Each can be Off, Prefer or Require. These are your own standards, not publisher rules. A fill that misses one is still shown, labeled with what it misses, while the search keeps looking for one that meets it; Keep entire suggested fill asks before keeping it and records that you waived the requirement for this puzzle. Answers you type are never removed. For a theme built on a shared word, Allowed repeats in this puzzle lists the words that may repeat. A double pangram is an optional stretch goal.

Search intensity sets how long automatic fill keeps improving after its first checked fill: Quick stops at the first fill that meets your requirements, Balanced (the default) keeps the best fill found for 30 seconds, and Best quality searches for 60. The allowances can be changed. Every fill shown is checked first, and the fill on screen never gets worse. Recommended defaults restores these choices; Legacy / fast sets Standard scoring with no requirements, so automatic fill works exactly as in 0.4.1.

## Improve a fill or compare alternatives

Menu, Fill & repair, Improve fill looks for a better complete fill that keeps your letters. Improve around this square works only on the answers near the selected square. Alternative fills lists other checked complete fills so you can compare them before choosing one. Your current fill stays until you accept another, and Undo reverses an accepted change.

## Rate words

Menu, Fill & repair, Word ratings keeps one list that applies to automatic fill in every puzzle. Preferred answers are tried first. Discouraged answers are used only when no fill without them is found. Excluded answers are never filled automatically; your 0.3.0 banned words appear here as Excluded. Ratings never change what you type yourself.

Long-press an answer in Words to rate it, or choose Leave out of this puzzle to keep it out of only the open puzzle. Leaving a word out of one puzzle never becomes a standing rating. Word ratings shows how many words the open puzzle leaves out and lets you put them back.

## Repair a stuck grid

The Repair button beside the status line opens the repair workshop at any time. It stays muted while a checked fill exists, turns amber (Repair ●) while no fill has been found yet, and red (Repair !) when no completion exists with your letters. It never opens a window or starts a search by itself. The workshop looks for the smallest change to letters you have not protected. Answers you type in full and theme answers are protected unless you choose otherwise in Protected answers; a square stays protected while any answer through it is protected. Find repairs tries one answer at a time, then two together, within the allowance in Repair settings. Tap a repair to see the changed squares in red and the protected squares in blue with its checked complete fill, then choose Apply repair. Nothing changes until you do, and Undo reverses it. Settings, Repair and protection holds the allowance, the protection defaults and Highlight Repair when fill is stuck, which marks the button and adds a hint to the status line without opening anything.

Undo and Redo cover grid edits during the current session while preserving later authoring work. Projects save automatically. Puzzles switches between saved constructions.

## Choose a layout

Open Menu, Puzzles, Layout gallery, or choose New 15 × 15 puzzle / New 21 × 21 puzzle. There are 288 layouts: 162 at 15 × 15 and 126 at 21 × 21. Filters and sort narrow them by size, publisher, themed or themeless, target day, word and block counts, room for long answers and favorites. Publisher limits come from the same rules the submission desk uses; layouts that would need an editor’s exception are hidden unless you include them. Each card shows its pattern, counts and longest entry.

Use this layout creates a new project and saves the current one. A card says whether it includes a checked starter fill; 107 layouts do. Other patterns have checked geometry but still need the filler to find a completion under your vocabulary settings, and many of the 21 × 21 patterns take longer than a short search. Blank grid is available for designing your own blocks. The block key changes black squares, with rotational symmetry initially enabled.

## Write and research clues

Tap **Clues** on the main construction screen. The separate clue workshop has Across/Down tabs, an entry selector, Previous, Next, and Next unfinished. All clues shows every clue in one compact list that you can edit in place, filter and search; both views edit the same saved clues. Grid returns to the selected entry. Filling pauses while the workshop is open, so an answer does not change underneath your writing.

Clue text and optional factual source notes save as you type. Keep this answer fixes a proposed answer before further filling. If an answer changes later, its old clue stays visible with a review notice. Edit the wording as needed and tap Use this clue for the current answer. Merely typing into an old draft does not clear that review notice. Drafts retains clues for entries removed by a layout change.

Clue history / wording check fetches historical references for the completed answer. NYT clues only starts enabled; turn it off for other returned sources. The display identifies matching or similar wording and shows the source’s last-seen year and use count. Only the answer is sent to Crosshare; comparison with your draft is local. The archive may be incomplete or dated, so no matching result does not prove uniqueness. XWord Info opens a separate answer-history search. See [Clues and AI](CLUES-AND-AI.md) for details.

## Place theme answers and a revealer

1. Open Menu, Construction, Theme workshop / word placement.
2. Enter one required theme answer per line and put the revealer in its separate field.
3. Choose Middle, Bottom right, or Either location for the revealer. Choose whether the themes must go Across and whether they must form symmetric pairs.
4. Choose Preset layouts · new puzzle, Current grid · keep my entries, or New layouts built around my theme · new puzzle. Select the intended size for a preset or new-layout search, and for new layouts a search time of about 1, 3 or 5 minutes.
5. Tap Find complete fills. Compare the returned layouts and placements, then choose Use this checked fill.

Every offered plan includes a complete validated fill. A current-grid search preserves your fixed entries. A preset result creates a new project; preset searches also try the mirror image of every preset. The search is bounded and can stop without finding a plan; that is not proof that the theme is impossible. Using fewer required answers or loosening placement preferences can expose more possibilities.

New layouts built around my theme sets the theme answers in symmetric rows (same-length answers as a symmetric pair, the revealer in the middle or at the bottom right), then builds new symmetric block patterns around them that differ from every gallery layout, and tests each with the real fill engine. Fills that meet your requirements are listed first; any other fill is marked provisional with what it misses. The list of new layouts says which ones filled and why the others did not, and Start from this layout without a fill opens one as a new puzzle. Nothing is created until you choose. With the default Familiar wordlist, fills around real theme letters are often impossible; the Clean list fills far more often. A search that finds nothing within its time says so and does not prove that no layout exists.

Up to 12 required answers, including the revealer, can be entered in one search. Each must fit 3–21 grid squares. Ordinary spaces and punctuation do not occupy squares. For a rebus, write brackets around the letters sharing a square: `A[STAR]ISBORN` uses eight squares.

### Optional AI themes

AI theme workshop can brainstorm a theme or critique an existing one. Ask AI sends your brief and theme settings through the managed AI gateway. Gateway connection uses the existing personal gateway credential, which is stored encrypted on the device and excluded from puzzle exports. Provider API keys are not entered in the app.

Review the ideas, mechanisms, and possible weaknesses before choosing Use this theme set. The selected words then go through Find complete fills. AI does not place letters or certify that a grid can be filled. Copy brief is available for an external AI conversation. The managed backend is deployed. A first authenticated request from your phone remains to be checked after connecting the existing gateway credential; [release verification](VERIFICATION.md) records that distinction.

## Add a rebus or circle

Select a square, then open Menu, Rebus / circle this square. Enter its complete text, up to 12 letters, and optionally select Circle this square. Leave the text blank to clear it. Both crossing answers use the same full token. Theme notation uses brackets, such as `[HEART]`, to represent one square.

The solver supports the rebus values you specify. It does not invent new rebus squares or an overall rebus gimmick. PUZ and IPUZ preserve full tokens and circles. PDFs show a full legend when a rebus is too long to fit clearly inside its square.

## Prepare submission files

Open Menu, Submission suite / PDF / PUZ. Choose the publication, enter title, constructor and contact details, copyright, theme explanation, and notes. Mark theme answers / revealer identifies the theme material in the displayed grid. Planned theme words that have not been placed remain on the preparation checklist.

The checks cover incomplete fill, missing or outdated clues, duplicate answers, short entries, connectivity, symmetry, required themes, and publication-specific counts or requirements. Clues needing review must be resolved before exporting an answer-and-clue file; an editor PDF can still be saved as a marked draft.

| Output | Use |
| --- | --- |
| PUZ · Unicode | Default `.puz`, retaining Unicode clue text, rebuses, and circles |
| PUZ · legacy compatibility | PUZ 1.3 for older readers; the prompt explains punctuation conversion and unsupported characters |
| PDF · editor review packet | Filled numbered grid, contact information, double-spaced clue/answer columns, theme notes, and references |
| PDF · solving copy | Blank numbered grid and clues |
| PDF · solution | Filled grid and any rebus legend |
| WSJ tab-delimited submission text | Complete grid plus the documented WSJ clue/answer rows; use PUZ for a rebus |
| Cover message draft | Contact information, a subject, and theme material to review |
| Complete submission ZIP | PUZ, compatible legacy copy, editor PDF, cover draft, checklist, project backup, IPUZ, and WSJ text when applicable |

**Choose the publication’s accepted format.** WSJ accepts PUZ or its documented grid text. LAT prefers PUZ and requires one letter per square. Their PDF buttons create review copies. The NYT profile prepares the specified PDF and labels it as a draft if the puzzle has unresolved submission checks. **Open official submission instructions** takes you to the publisher. You choose when to submit your files. [Publisher sources and dates](submissions/SOURCES.md)

## Preserve work and handle difficult fills

Export project is the fullest editable backup: fixed versus suggested state, clues and retained drafts, sources, metadata, circles, rebuses, theme plans, and preferences. Import project / IPUZ / PUZ opens supported files as a separate project. A PUZ is an interchange file, not a replacement for your complete construction backup. Keep project exports when moving devices.

A direct contradiction or an exhausted exact search can establish no completion under the current settings. A timeout cannot. Search longer gives a difficult case more time; New fill tries alternatives; Undo returns to an earlier entry; the Repair button finds the smallest change to unprotected letters. If a particular puzzle stalls, export its project so the actual choices and settings can be reproduced.


## Local puzzle history

Open **Puzzles → History of this puzzle** for the last successful save time, dated versions, a grid and clue preview, or a named checkpoint. Pin a checkpoint to keep it when ordinary versions expire. Settings offers Off or intervals of 1, 5, 10, 15 and 30 minutes. The default is five minutes and 100 recent checkpoints per puzzle. Turning history off preserves existing checkpoints and ordinary autosave and Undo/Redo. Restore creates a durable “Before restore” copy and requests a fresh complete fill. All history stays on this device.


## NYT submission PDF

Choose New York Times in the submission desk. Set the intended day and difficulty and fill in your name, mailing address, email and working title. Use the optional PDF surname for a compound surname or a collaboration. The checklist flags incomplete grids and clues, missing checks and editorial exceptions. The usual 15 × 15 limits are 78 entries for themed and 72 for themeless. The usual Sunday limit is 140. The 144-entry starter exceeds it. Open the PDF to review the numbered solution, circles and rebus legend, contact information and double-spaced clues with answers at the far right. The default filename uses LastName_PuzzleTitle.pdf. Drafts carry a visible label and a filename suffix.


## Review quality and preview

Menu, Review & submission, Puzzle quality lists what needs attention in one place: your requirements, fill advisories, clue checks, rough clue-style heuristics and the selected publisher’s rules. Each item says whether it is a fact counted from the grid, one of your requirements, or a heuristic; nothing there is a difficulty or originality score. Submission preview shows the puzzle as a solver and as an editor would see it.


## Test solve

Menu, Review & submission, Test solve opens a separate copy of the puzzle to solve. Check and Reveal work on a square, an answer or the whole puzzle. Your construction letters, clues and history are never changed, and test-solve progress is kept apart. ‹ Construction returns to the grid.


## Vocabulary tracking

Settings, Vocabulary tracking is off by default. When on, it counts how many of your saved puzzles use each automatically filled answer and gently favors other answers once one appears in several puzzles (three by default). Theme answers and answers you type are never counted. The counts stay on this device, Clear vocabulary tracking forgets them, and Leave this puzzle out of tracking excludes the open puzzle.

