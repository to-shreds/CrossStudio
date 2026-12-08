# Crossword Studio 0.4.1

This Android update adds a repair workshop to the 15 × 15 and 21 × 21 construction workbench, alongside optional Advanced fill, personal word ratings and the authoring and submission tools. You can continue your saved puzzles and keep working offline; history references and optional AI use a network connection when you request them.

## Install or update

When the signed 0.4.1 APK is available in the private release, download it on your 64-bit Android 10 or newer device. Open the file, allow installation from the browser or file manager if Android asks, and choose **Update**. Open CrossStudio to see your saved projects. Export any project you want to move to another device. Uninstalling removes private local data. [Release status](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/STATUS.md)

The APK includes ARM64 and x86_64 support. The separate source archive is for development and is not needed to use the app.

## Fill a grid

The keyboard opens by default. Tap a square and type. Tap the same square again, or Across/Down, to change direction. Hide keys gives the grid more room. Zoom, dragging, and pinching help on a small screen.

Dark letters are your fixed entries. Gray letters belong to a complete checked fill and can change after an edit. Keep word accepts the selected suggestion. Words shows candidates: a check mark means a candidate belongs to an actual complete fill; an unchecked match still needs a completion search. New fill asks for another arrangement.

Menu, Wordlist settings offers Familiar, Clean source, and Broader source. Familiar is the default. The app does not loosen that choice automatically. A fully entered manual answer can be an intentional exception to the wordlist, and the app never flags anything you typed.

## Standard or Advanced fill

Standard fill is the default and searches exactly as 0.3.0 did. Menu, Fill method lets you turn on Advanced fill for every puzzle, and separately choose Follow the setting for all puzzles, Always Standard here, or Always Advanced here for the open puzzle. Advanced fill scores automatic answers with free, openly licensed word-quality data and tries the better-scoring answers first. It also treats phrases such as ICED TEA and ON THE GO fairly and can use about 200 common answers the source list scored too low, such as PIECE OF CAKE. It does not add any other words. With Advanced off, no extra scoring or searching runs. Menu, About / credits lists every data source and its license.

## Rate words

Menu, Word ratings keeps one list that applies to automatic fill in every puzzle. Preferred answers are tried first. Discouraged answers are used only when no fill without them is found. Excluded answers are never filled automatically; your 0.3.0 banned words appear here as Excluded. Ratings never change what you type yourself.

Long-press an answer in Words to rate it, or choose Leave out of this puzzle to keep it out of only the open puzzle. Leaving a word out of one puzzle never becomes a standing rating. Word ratings shows how many words the open puzzle leaves out and lets you put them back.

## Repair a stuck grid

When no complete fill fits your letters, Menu, Repair workshop looks for the smallest change to letters you have not protected. Answers you type in full and theme answers are protected unless you choose otherwise in Protected answers; a square stays protected while any answer through it is protected. Find repairs tries one answer at a time, then two together, within the allowance in Repair settings. Tap a repair to see the changed squares in red and the protected squares in blue with its checked complete fill, then choose Apply repair. Nothing changes until you do, and Undo reverses it. Repair settings can also offer a repair search whenever automatic fill is stuck.

Undo and Redo cover grid edits during the current session while preserving later authoring work. Projects save automatically. Puzzles switches between saved constructions.

## Choose a preset layout

Open Menu, Layout gallery, or choose New 15 × 15 puzzle / New 21 × 21 puzzle. There are 48 presets across the two sizes. Set Min words, Max words, and Max blocks, then tap Apply filters. Each card shows its pattern, counts, and longest entry.

Use this layout creates a new project and saves the current one. A card says whether it includes a checked starter fill. Other patterns have checked geometry but still need the filler to find a completion under your vocabulary settings. Blank grid is available for designing your own blocks. The block key changes black squares, with rotational symmetry initially enabled.

## Write and research clues

Tap **Clues** on the main construction screen. The separate clue workshop has Across/Down tabs, an entry selector, Previous, Next, and Next unfinished. Grid returns to the selected entry. Filling pauses while the workshop is open, so an answer does not change underneath your writing.

Clue text and optional factual source notes save as you type. Keep this answer fixes a proposed answer before further filling. If an answer changes later, its old clue stays visible with a review notice. Edit the wording as needed and tap Use this clue for the current answer. Merely typing into an old draft does not clear that review notice. Drafts retains clues for entries removed by a layout change.

Clue history / wording check fetches historical references for the completed answer. NYT clues only starts enabled; turn it off for other returned sources. The display identifies matching or similar wording and shows the source’s last-seen year and use count. Only the answer is sent to Crosshare; comparison with your draft is local. The archive may be incomplete or dated, so no matching result does not prove uniqueness. XWord Info opens a separate answer-history search. See [Clues and AI](CLUES-AND-AI.md) for details.

## Place theme answers and a revealer

1. Open Menu, Theme workshop / word placement.
2. Enter one required theme answer per line and put the revealer in its separate field.
3. Choose Middle, Bottom right, or Either location for the revealer. Choose whether the themes must go Across and whether they must form symmetric pairs.
4. Choose Preset layouts · new puzzle, or Current grid · keep my entries. Select the intended size for a preset search.
5. Tap Find complete fills. Compare the returned layouts and placements, then choose Use this checked fill.

Every offered plan includes a complete validated fill. A current-grid search preserves your fixed entries. A preset result creates a new project. The search is bounded and can stop without finding a plan; that is not proof that the theme is impossible. It searches the available patterns rather than designing an arbitrary new block arrangement. Using fewer required answers or loosening placement preferences can expose more possibilities.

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

A direct contradiction or an exhausted exact search can establish no completion under the current settings. A timeout cannot. Search longer gives a difficult case more time; New fill tries alternatives; Undo returns to an earlier entry. Automatic minimum-change repair of fixed words is still pending. If a particular puzzle stalls, export its project so the actual choices and settings can be reproduced.


## Local puzzle history

Open **Puzzles → History of this puzzle** for the last successful save time, dated versions, a grid and clue preview, or a named checkpoint. Pin a checkpoint to keep it when ordinary versions expire. Settings offers Off or intervals of 1, 5, 10, 15 and 30 minutes. The default is five minutes and 100 recent checkpoints per puzzle. Turning history off preserves existing checkpoints and ordinary autosave and Undo/Redo. Restore creates a durable “Before restore” copy and requests a fresh complete fill. All history stays on this device.


## NYT submission PDF

Choose New York Times in the submission desk. Set the intended day and difficulty and fill in your name, mailing address, email and working title. Use the optional PDF surname for a compound surname or a collaboration. The checklist flags incomplete grids and clues, missing checks and editorial exceptions. The usual 15 × 15 limits are 78 entries for themed and 72 for themeless. The usual Sunday limit is 140. The 144-entry starter exceeds it. Open the PDF to review the numbered solution, circles and rebus legend, contact information and double-spaced clues with answers at the far right. The default filename uses LastName_PuzzleTitle.pdf. Drafts carry a visible label and a filename suffix.
