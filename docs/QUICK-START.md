# Crossword Studio 1.2.1

An Android workbench for constructing 5 × 5, 9 × 9, 11 × 11, 15 × 15 and 21 × 21 crosswords: grid, fill, clues, quality review and submission files. Filling works offline. Clue history and optional AI use the network only when you ask, or after you switch automatic clue references on.

The app's own short version of this page is Menu > Settings & help > How to use.

## Install or update

When the signed APK is available in the private release, download it on your 64-bit Android 10 or newer device. Open the file, allow installation from the browser or file manager if Android asks, and choose **Update**. Open CrossStudio to see your saved projects. Export any project you want to move to another device. Uninstalling removes private local data. [Release status](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/STATUS.md)

The APK includes ARM64 and x86_64 support. The separate source archive is for development and is not needed to use the app.

## The menu

Menu shows six headings. Tap one to open it; the one that was open closes.

| Heading | Actions |
| --- | --- |
| Puzzles | Saved puzzles, Solve puzzles, New small puzzle, New 15 × 15 puzzle, New 21 × 21 puzzle, Layout gallery, Rename / save, Puzzle history / checkpoints |
| Construction | Rebus / circle this square, Symmetry, Delete word, Keep entire fill, Required words, Theme workshop / word placement |
| Fill & repair | Fill missing, New fill, Deep search, Improve fill, Improve around this square, Alternative fills, Repair workshop, Word ratings, Locked answers |
| Clues & review | All clues, Individual clues, Autoclue, Puzzle quality, Submission preview, Test solve, Submission suite / PDF / PUZ |
| Import & export | Export project, Export IPUZ, Import project / IPUZ / PUZ, Print puzzle / PDF, Back up puzzles, Restore backup |
| Settings & help | Settings, Appearance, Button layout, Grid controls, How to use, About / credits |

## Fill a grid

Tap a square and type. Tap the same square again, or the Across / Down button, to change direction. Hide keys gives the grid more room. Zoom, dragging and pinching help on a small screen. ■ / □ changes a block, with rotational symmetry on at first. Long-press a square for its answer's actions.

Bold letters are yours: typed, chosen or kept. Regular letters are the suggested fill and can change after an edit. The grid fills in the background as you work.

- **New fill** looks for a different complete fill. Every unlocked letter may change. Undo brings the earlier fill back.
- **Keep word** turns the selected suggestion into your letters. It does not lock. Keep entire fill does the same for the whole grid.
- **Delete word**, or a long press on ⌫, clears the selected answer in one Undo step and keeps that word out of later fills until you close the puzzle.
- **Words** lists what fits the selected answer. ✓ means the word belongs to a checked complete fill.

## Lock answers

Fill missing completes blank squares and keeps every visible letter. Erasing part of a suggestion retains the surrounding letters in a draft. Keep word accepts the answer and advances in the same direction.

Only a lock protects an answer during New fill. Typed and kept letters are not protected: New fill, Deep search, Improve, Alternative fills and Repair may replace them.

Select a complete answer and tap the padlock to lock or unlock it. Locked squares show a small padlock. Theme answers placed by the theme workshop start locked. Changing or deleting a locked answer asks to unlock it first. Menu > Fill & repair > Locked answers lists every complete answer of the open puzzle with its lock.

## Status row and repair

The row above the grid shows the fill state, Pangram (letters used of 26), Repeats and Repair. Tap one for detail. When a better fill would change letters you entered, the fill state shows it, for example Fill · changes 3 answers: tap it to preview the fill and Apply it, in one Undo step. Nothing changes until you do.

Repair opens the repair workshop at any time. Find repairs looks for the smallest change to your unlocked letters that lets the grid fill, one answer at a time and, if Settings allows it, two together. Tap a repair to preview it with its checked complete fill: a corner flag marks the squares that change and a corner square marks the locked ones. Nothing changes until you choose Apply repair, and Undo reverses it. Settings > Repair & locks holds the search allowance and the number of answers a repair may change.

A direct contradiction or an exhausted search proves that no completion exists with the current settings. A search that ran out of time proves nothing. Menu > Fill & repair > Deep search gives a hard grid 3 minutes at 15 × 15 or 5 minutes at 21 × 21; the elapsed time shows in the status row, and the Repair button reads Stop until it ends.

## Required words

Menu > Construction > Required words. Enter the answers the puzzle must contain, one per line (up to 40; brackets for a rebus square), then choose Anywhere, Symmetric or Spread out. More adds the scope (This grid, New 15 × 15, New 21 × 21), direction, Exact symmetry, No crossings, List order and Lock on Apply; tap a word to limit it to Across, Down or one answer. Each result is a checked complete fill that contains every word. Nothing changes until you apply one, and Undo reverses it. A result for a new layout opens as a new puzzle.

Fill missing respects the required list with every preset. Other fills retain the existing Legacy / fast behavior. Improve fill keeps the required words already in the grid, and Repair those you entered; neither adds a missing one. A required word is not locked unless you chose Lock on Apply. Removing a word from the list removes only that requirement. The list is saved with the puzzle.

## Repeats

A clear repeat is one word used twice: LEGO SET with ART SET, SET with SETS, ICE CREAM with ICE CUBE. SET with ASSET is not a repeat. A possible repeat is only worth a look. On the grid a solid bar under the letters marks a clear repeat and a dashed bar a possible one.

Tap Repeats on the status row, or open Puzzle quality, to list each repeat with its answers by number and direction; tap an answer to go to it. Allow in this puzzle accepts a repeat on purpose, for example in a theme built on a shared word, and Dismiss hides a possible one. Settings > Pangram & repeats > Allowed repeats, this puzzle lists what you allowed.

## Settings

Menu > Settings & help > Settings. Tap a heading to expand it. Show inherited puzzle settings reveals local controls. An explicit override stays visible until you select Inherit. Under Appearance & button layouts, Button layout previews each arrangement. Choose All puzzles or This puzzle, or customize and name an arrangement. Grid controls in the menu lists actions omitted from the current layout.

- **Word list, this puzzle**: Curated (the default for a new install: familiar words, reviewed short words, documented phrases), Familiar (the 1.0 list), Clean (source entries rated 50 and above) or Broader (40 and above). A new puzzle takes the list of the puzzle you are in. The app never switches to a looser list by itself.
- **Word scoring**: Advanced (the default) tries the best-rated answers first, using openly licensed word-quality data. Standard is the original scoring. Neither adds words.
- **Search intensity**: Quick stops at the first fill that meets your requirements. Balanced (the default) then keeps the best fill found briefly. Best quality searches longer. The three allowances start at 20, 30 and 60 seconds.
- **Pangram** and **Repeated words**: your own standards, not publisher rules, each Off, Prefer or Require. Require is the default. A fill that misses one is still shown, labeled with what it misses. Keep entire fill asks before keeping such a fill and records the waiver.
- **Rare letters**: a preference among fills that meet your requirements. A double pangram needs two of every letter, and few grids allow it.
- **Recommended defaults** restores Advanced, Require and Balanced. **Legacy / fast** sets Standard scoring with no requirements, so automatic fill works as in 0.4.1.

## Improve a fill or compare alternatives

Menu > Fill & repair. Improve fill looks for a better complete fill that keeps your locked answers. Improve around this square works only on the answers near the selected square. Alternative fills lists other checked complete fills to compare. Your fill stays until you accept another, and Undo reverses an accepted change.

## Rate words

Menu > Fill & repair > Word ratings keeps one list for automatic fill in every puzzle. Preferred answers are tried first. Discouraged answers are used only when the grid needs them. Excluded answers are never filled automatically. Ratings never change what you type.

Long-press a word in Words to rate it, or to leave it out of the open puzzle only. Word ratings shows how many words the open puzzle leaves out and lets you put them back.

## Choose a layout

New small puzzle opens a blank 5 × 5, 9 × 9 or 11 × 11 general-print project. Small puzzles use the same editing, fill and clue tools. The 5 × 5 pangram rule defaults to Prefer. Preset and generated newspaper layouts remain 15 × 15 and 21 × 21.

Menu > Puzzles > Layout gallery, or New 15 × 15 puzzle / New 21 × 21 puzzle. The gallery has 288 layouts. It shows every layout matching your filters, with checked starters first in Recommended order. The mark on a card is the result of a fill test with the puzzle's word list:

| Mark | Meaning |
| --- | --- |
| ✓ All 26 letters · no repeats | A checked fill met both requirements |
| ✓ Fills | A checked fill exists; the mark adds what it misses |
| × No fill exists | Proved impossible with this word list |
| ? No fill found | The test ran out of time |
| ? Not tested | No test with this word list |

A test result is not a guarantee. Verified only shows layouts with a current checked starter. Show all restores every structural match, including when an older saved starter filter is active. Filters and sort narrows the list by size, publisher, themed or themeless, target day, word and block counts, room for long answers and favorites. Layouts that would need an editor's exception stay hidden unless you include them.

Use this layout creates a new project and saves the current one. Blank grid starts with no blocks.

## Write and research clues

Clues opens the view you used last.

- **One clue**: one answer at a time, with Across and Down tabs, Previous, Next and Next unfinished, Drafts and Clue history.
- **All clues**: every clue in one list that you edit in place, with filters and search.

Both edit the same saved clues, and clue text saves as you type. Filling pauses while a clue view is open. Keep this answer turns a suggested answer into your letters before you write its clue. If an answer changes later, its old clue stays with a review notice until you choose Use this clue for the current answer. Drafts keeps clues for answers a layout change removed.

Clue history fetches historical clues for the complete answer. NYT only starts checked. The list shows the five most used NYT clues first; More lists the rest. Matching and similar wording is marked, with the source's last-seen year and use count. The archive may be incomplete, so no match does not prove a clue is new. XWord Info opens that site in your browser.

**Autoclue** fills empty clues when you choose a weekday and start the lookup. Select the second scope to also replace untouched Autoclue wording. Choose **Replace all clues** for the current run to include authored clues. Changed-answer drafts require their own permission. You can allow a nearby weekday, use an offline Ginsberg `cluedata` file, or turn on **Review clues before applying**. Weekdays estimate difficulty across historical uses. When retrieval finishes, the summary shows what was applied and what was kept. **Review** lists the results and **Undo** reverses the whole batch. Canceling a running lookup keeps your puzzle as it was.

Open **Menu > Puzzles > Solve puzzles** to browse publisher archives, pick a recent or random puzzle, or import a PUZ or IPUZ file. Opening or downloading a puzzle saves it on this device. The library keeps your letters, favorites, and completed puzzles. **Sources** controls which archives appear.

Automatic NYT clue references are off until you switch them on in Settings > Clues & references (or with Auto in the clue workshop), where the app says once what is sent. The second switch there adds a reference line for the selected row in All clues. A lookup is an HTTPS request to crosshare.org that carries the answer and nothing else from the puzzle: no draft clues, no grid. See [Clues and AI](CLUES-AND-AI.md) for details.

## Place theme answers and a revealer

1. Open Menu > Construction > Theme workshop / word placement.
2. Enter one theme answer per line and put the revealer in its own field.
3. Choose Middle, Bottom right or Either location for the revealer. Choose whether the theme answers go Across and whether they pair symmetrically.
4. Choose where to search: Preset layouts · new puzzle, Current grid · keep locked answers, or New layouts built around my theme · new puzzle. A current-grid plan may replace any unlocked letters, including a required word, which the next fill puts back. New layouts take a search time of about 1, 3 or 5 minutes.
5. Tap Find complete fills, compare the options and choose Use this checked fill.

Every offered plan includes a complete checked fill. Placed theme answers start locked. A preset or new-layout result opens as a new puzzle, and nothing is created until you choose. New layouts that fill without meeting your requirements are marked provisional with what they miss; Start from this layout without a fill opens one anyway. A search that finds nothing within its time does not prove that no placement exists. A broader word list fills more grids around theme letters.

Up to 12 answers, including the revealer, fit one search. Each must fit 3 to 21 squares. Spaces and punctuation take no squares. For a rebus, put brackets around the letters sharing a square: `A[STAR]ISBORN` uses eight squares.

### Optional AI themes

AI theme workshop can brainstorm a theme or critique one. Ask AI sends your brief and theme words through your managed AI gateway. Gateway connection takes the gateway's access token, not a provider key; it is stored encrypted on the device and never exported.

Each idea is not checked for placement, fill, facts or originality. Use this theme set replaces the theme-word list, and the words then go through Find complete fills. Copy brief is there for an outside AI conversation. [Release verification](VERIFICATION.md) records what has been checked with a real gateway.

## Add a rebus or circle

Select a square, then Menu > Construction > Rebus / circle this square. Enter the square's letters, up to 12, and tick Circle this square if you want a circle. Leave the letters blank to clear them. Both crossing answers use the whole entry.

The solver uses the rebus squares you set and does not invent others. PUZ and IPUZ keep rebus entries and circles. PDFs add a legend when a rebus is too long for its square.

## Review quality, preview and test solve

Menu > Clues & review > Puzzle quality reviews seven areas: grid and structure, pangram and rare letters, repeats, fill quality and crossings, theme and Required Words, clues, publisher and submission. Open problems come first: ! a problem, ● an advisory, … unfinished, ? not checked, ✓ passed. Tap an area to open it. Passed checks stay folded. Each finding is labeled Fact, Your rule, Heuristic or Publisher. Nothing there is a difficulty or originality score.

Submission preview shows the puzzle as a solver and as an editor would see it.

Test solve opens a separate copy of the puzzle. Check and Reveal work on a square, an answer or the whole puzzle. Your letters, clues and history are not changed, and test-solve progress is kept apart. ‹ Construction returns to the grid.

## Prepare submission files

Menu > Clues & review > Submission suite / PDF / PUZ. Choose the publication and enter the title, constructor and contact details, copyright, theme explanation and notes. Mark theme answers / revealer identifies the theme material in the grid.

The checks cover incomplete fill, missing or outdated clues, duplicate answers, short entries, connectivity, symmetry, required themes and the publication's counts and requirements. Clues needing review must be resolved before an answer-and-clue file is exported; an editor PDF can still be saved as a marked draft. Nothing is sent to a publisher: you save the files and send them yourself.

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

**Choose the publication's accepted format.** WSJ accepts PUZ or its documented grid text. LAT prefers PUZ and requires one letter per square. Their PDF buttons create review copies. The NYT profile prepares the specified PDF and labels it as a draft if the puzzle has unresolved submission checks. **Open official submission instructions** takes you to the publisher. [Publisher sources and dates](submissions/SOURCES.md)

### NYT submission PDF

Choose New York Times. Set the intended day and difficulty and fill in your name, mailing address, email and working title. Use the optional PDF surname for a compound surname or a collaboration. The checklist flags incomplete grids and clues, missing checks and editorial exceptions. The usual 15 × 15 limits are 78 entries for themed and 72 for themeless. The usual Sunday limit is 140. The PDF has the numbered solution, circles and rebus legend, contact information and double-spaced clues with answers at the far right. The default filename is LastName_PuzzleTitle.pdf. Drafts carry a visible label and a filename suffix.

## Save, history and export

The Saved puzzles dialog groups construction, solving, history and file actions. Opening the current puzzle leaves the active session unchanged. Print puzzle / PDF exports a completed puzzle and reviewed clues or its solution without changing publication settings. Back up puzzles saves all native construction projects and their checkpoints in a local JSON file. Restore backup validates it and creates independent copies; it never overwrites existing puzzles. This is a native backup, not a CrossWeb archive, and does not include global settings or solving-library downloads.

Projects save automatically. Undo and Redo cover letters, blocks, locks and applied fills during the session.

Menu > Puzzles > Puzzle history / checkpoints shows the last save, dated checkpoints with a grid and clue preview, and named checkpoints. Pin a checkpoint to keep it when ordinary ones expire. Restore first saves your current puzzle as “Before restore”. Its Settings button sets the interval (Off, or 1, 5, 10, 15 or 30 minutes; five by default) and how many checkpoints to keep (100 by default). Turning history off keeps existing checkpoints, autosave, Undo and Redo. History stays on this device.

Export project is the fullest backup: your letters and the suggested fill, locks, clues and drafts, sources, metadata, circles, rebuses, theme plans and the puzzle's settings. Export IPUZ writes the answer grid. Import project / IPUZ / PUZ opens a file as a separate project. Keep project exports when moving devices.

## Appearance

Menu > Settings & help > Appearance sets colors and sizes for the grid, the keyboard and the clue screens, with a live preview. Standard and High contrast are presets; Reset returns one item and Reset all everything. A color choice that would be hard to read is not applied. In All clues, the density button chooses Dense, Normal or Roomy, and Text and spacing sets the text size, row padding and row height.

## Vocabulary tracking

Settings > Word lists & ratings is off by default. When on, it counts how many of your saved puzzles use each automatically filled answer and gently favors other answers once one appears in several puzzles (three by default). Theme answers and answers you type are never counted. The counts stay on this device, Clear vocabulary tracking forgets them, and Leave this puzzle out of tracking excludes the open puzzle.
