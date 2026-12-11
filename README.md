# Crossword Studio 1.1.3

The private Releases page lists signed Android updates. Install over the current app and choose **Update** to retain your puzzles and settings. [Signed releases](https://github.com/to-shreds/CrossStudio/releases/latest) · [1.1.3 Autoclue update](docs/RELEASE-1.1.3.md) · [1.1.2 gallery and fill update](docs/RELEASE-1.1.2.md) · [Recovery measurements](tests/evidence/1.1.2/RECOVERY.md)

A native Android construction app for American newspaper 15 × 15 and 21 × 21 crosswords. **Fill missing** completes the blank squares around the letters on screen. Erasing a suggested square leaves the surviving gray letters in a partial draft. **New fill** can replace unlocked entries. The padlock protects an answer across searches. Every new completion is independently checked, and a search can finish without finding a suitable fill.

Version 1.1 replaces automatic protection of typed answers with explicit locks (placed theme answers lock by default), adds the Curated word list as the default for new installs, a new fill search with Deep search, Required words, repeated words counted by family and marked live on the grid, a compact status row and collapsible menu, Appearance settings, a denser All clues view, optional automatic NYT clue references and a one-page Puzzle quality overview. Version 1.0 made Advanced fill the default, added the pangram and repeated-word requirements, Quick, Balanced and Best quality search with Improve fill and Alternative fills, the 288-layout gallery, new symmetric layouts built around a theme, Puzzle quality, All clues, test solving and optional vocabulary tracking. Version 0.4.1 added the repair workshop, 0.4.0 Advanced fill and one global list of word ratings, 0.3.0 per-puzzle history and the NYT submission desk. Filling, construction, clue editing, saving and exports work offline. Historical clue lookups and optional managed AI use the internet when requested, or after you switch automatic clue references on. The app uses native Java controls and an embedded V8 worker.

The quick guide covers everyday construction. The release notes describe the changes, and the verification report records the tests, benchmarks and known limits. [Quick guide](docs/QUICK-START.md) · [1.1.0 release notes](docs/RELEASE-1.1.0.md) · [1.0.0 release notes](docs/RELEASE-1.0.0.md) · [Verification](docs/VERIFICATION.md)

## Construction and authoring

- **Locks**: the padlock beside Delete word locks or unlocks the selected complete answer, suggested or entered; locked squares show a small padlock, and every search keeps them. Theme answers placed by the theme workshop start locked. Unlocked letters, typed or kept, may change in New fill, Deep search, Improve, Alternative fills and Repair; the background fill offers a change to your entered letters instead of making it. Menu > Fill & repair > Locked answers lists every complete answer with its lock.
- **288 layouts** (162 at 15 × 15, 126 at 21 × 21) with previews, counts and filters by size, publisher, themed or themeless, target day, word and block counts, long-answer room and favorites. Each card shows the result of a fill test with the puzzle's word list; the gallery opens on all structural matches with checked starters first. Verified only narrows it to checked layouts. Publisher limits come from the same rules as the submission desk. Selecting a layout creates a new saved project.
- **Required words**: a list of up to 40 answers the puzzle must contain, searched Anywhere, Symmetric or Spread out in the current grid or in new layouts, with checked complete fills to compare before Apply. Every later fill keeps the list.
- **Repeated words**: counted as families (SET with SETS, LEGO SET with ART SET; not SET with ASSET), marked on the grid with a solid bar for a clear repeat and a dashed bar for a possible one, listed by number and direction from the status row, and allowed only on purpose.
- **Status row** above the grid: fill state, Pangram, Repeats and Repair, each tappable for detail.
- **Keyboard** visible by default, with Hide keys, Across/Down navigation, zoom, pinch and panning; small screens and landscape get their own layout.
- **Puzzle history** (Menu > Puzzles > Puzzle history / checkpoints) lets you preview, name, pin, restore and reverse a checkpoint. It defaults to five minutes. Autosave and session Undo/Redo operate independently.
- **Clues** on the main screen opens the clue view used last: One clue, an autosaving workshop, or All clues, an inline list with Dense, Normal and Roomy rows. Both track written and unfinished clues, retain old drafts and flag a clue when its answer changes. Clue history offers an NYT filter and local wording comparison; automatic NYT references are off until you switch them on.
- **Themes and placement** searches preset layouts (and their mirror images), the current grid, or new symmetric layouts built around your theme answers, for complete fills containing your theme answers and a revealer in the middle or lower right. Only checked completed plans are offered; fills that miss your requirements are marked provisional. An optional AI assistant proposes or critiques themes; the ordinary solver checks placement and fill.
- **Rebus cells and circles**, including 2–12 letters in one square and bracket notation in theme and required answers.
- **Submission desk** holds contact details, theme notes, publisher checks, Unicode and legacy PUZ, editor/solver/solution PDFs, WSJ text, cover-message drafts, and a complete preparation ZIP.
- **Word lists**: Curated (the default for a fresh install), Familiar, Clean and Broader, chosen per puzzle; a new puzzle takes the list of the puzzle you are in, and the app never moves to a broader list by itself.
- **Fill method**: Advanced by default, or Standard for all puzzles or just one. Advanced tries better-scored answers first and scores run-together phrases on their words. Legacy / fast in Settings restores the exact 0.4.1 behavior.
- **Personal requirements**: pangram and repeated-word avoidance, each Off, Prefer or Require (Require by default), with per-puzzle overrides, allowed repeats for a theme and an optional double pangram. A fill that misses one is shown and labeled while the search continues.
- **Search intensity and improvement**: Quick, Balanced (default) and Best quality, plus Deep search (3 minutes at 15 × 15, 5 at 21 × 21, with Stop), Improve fill, Improve around this square and Alternative fills. A better fill replaces yours only when you accept it.
- **Repair workshop**: opened from the Repair button, which never interrupts; when no complete fill fits, finds the fewest letters to change outside locked answers, trying one answer before two, within a time allowance you set. Each repair previews a checked complete fill, applies only on approval and is undoable.
- **Puzzle quality, All clues and preview**: one page of seven areas (grid, pangram, repeats, fill quality, theme and required words, clues, publisher) with open problems first, each finding labeled as fact, your rule, heuristic or publisher; solver and editor previews.
- **Appearance**: colors and sizes for the grid, the keyboard and the clue screens, with a live preview, presets and resets.
- **Test solve and vocabulary tracking**: solve a separate copy with Check and Reveal without touching the construction; optionally count filler reuse across your saved puzzles, on the device only.
- **Word ratings**: Preferred, Neutral, Discouraged and Excluded answers for automatic fill in every puzzle, plus words left out of one puzzle only. Answers you type are never flagged.
- Undo/redo, autosave, multiple projects, and project/IPUZ/PUZ interchange.

The catalog and its geometry checks are in [layout-catalog.json](fixtures/layout-catalog.json). Authoring and network behavior are documented in [Clues and AI](docs/CLUES-AND-AI.md). Export rules and primary publisher sources are in [the submission documentation](docs/submissions/EXPORTS.md).

## Publication and search limits

The WSJ profile prepares PUZ or its documented tab-delimited text. LAT’s linked guidelines prefer PUZ and explicitly reject PDFs and rebuses. Those publishers’ PDF outputs are review copies. The NYT checklist and submission PDF follow the constructor-supplied November 25, 2026 profile. The usual daily themed, daily themeless and Sunday limits are 78, 72 and 140 entries. No file is sent to a publisher by the app. See [publisher sources](docs/submissions/SOURCES.md).

Historical clue matches help research; absence of a match does not establish originality. Theme placement, Required words and the new-layout builder are bounded searches, not a guarantee of the best arrangement or of any result for an arbitrary word set. In the 1.0 measurements, layouts built around real theme letters were often unfillable with the Familiar list, and the Clean list succeeded far more often. Pangram and repeated-word requirements are not met on every layout within the default time, especially at 21 × 21; such fills are shown as provisional, and the release benchmark in [the verification report](docs/VERIFICATION.md) gives the rates. Difficult 21 × 21 searches can remain unresolved. Repair searches one or two answers within its allowance, so a grid that needs larger changes reports that no repair was found in scope rather than claiming none exists. The known limits of 1.1 are listed in [the release notes](docs/RELEASE-1.1.0.md). Performance on Jon’s physical phone still needs measurement.

## Build and verify

Development and release gates are in [the roadmap](docs/ROADMAP.md). For a clean cloud checkout run `bash tooling/check_host.sh` and `./build.sh --emulator-test`. A compatible release requires the original signing backup.

The build uses Node.js 24, Python 3, Java 21 with `keytool`, and pinned Android tooling downloaded by `tooling/bootstrap.py`. Gradle and Android Studio are not required.

```bash
./build.sh
node --test engine/tests/*.test.mjs
python tests/submission/setup.py
python tests/submission/run.py
```

The submission tests also need the pinned puzpy dependency described in [their documentation](docs/submissions/EXPORTS.md). APK output is under `dist/`. The default build supports ARM64 and x86_64 and requires Android 10 or newer. See [tooling instructions](tooling/README.md) for native runtime checks and emulator procedures.

Preserve the existing signing key and private signing backup for updates. Signing material is excluded from source archives and must not be regenerated for an installed app.

## Sources and licenses

The solver incorporates Crosshare commit `cab5517f42e379e09ecc0fcc88b172db8f42cb0f`, with exact constraint propagation, complete-witness validation, cancellation, and rebus/theme extensions. See [engine notices](engine/NOTICE.md) and [the engine API](engine/API.md).

Application code is AGPL-3.0. The main wordlist is CC BY-NC-SA 4.0, the identified phrase supplement is CC0, and the independent wordfreq token models are CC BY-SA 4.0. Advanced fill adds WordNet 3.0 phrase breaks under the Princeton WordNet license and score corrections restating wordlist entries under CC BY-NC-SA 4.0. The Curated word list is computed on the device from these inputs and two original rule files under CC0 1.0 (`data/curated-rules.txt`, `data/repeat-rules.txt`); no merged word list is distributed. These datasets and licensing notices remain separate. See [data provenance](data/NOTICE.md), [Advanced fill data](data/QUALITY_NOTICE.md), [Curated vocabulary](data/CURATED_NOTICE.md) and `tooling/licenses/`.

[Historical 0.1 verification](docs/history/VERIFICATION-0.1.0.md) retains the earlier benchmarks and release hashes. `HANDOFF.md` records continuation state; `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md` controls readiness and next steps.
