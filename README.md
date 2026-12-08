# Crossword Studio 1.0

The signed Android update is available privately. On the phone with CrossStudio installed, open the APK and choose **Update**. [Download 1.0.0](https://github.com/to-shreds/CrossStudio/releases/download/v1.0.0/Crossword-Studio-1.0.0.apk) · [Release files and checksums](https://github.com/to-shreds/CrossStudio/releases/tag/v1.0.0)

A native Android construction app for American newspaper 15 × 15 and 21 × 21 crosswords. Your entered letters stay fixed. Gray suggestions appear only after an actual complete fill passes independent checks. Edits trigger a new completion search, and time limits are never presented as proof that a grid is impossible.

Version 1.0 makes Advanced fill the default (Standard stays one tap away), requires a pangram and avoids clear repeated words by default, adds Quick, Balanced and Best quality search with Improve fill and Alternative fills, grows the layout gallery to 288 publisher-aware layouts, builds new symmetric layouts around a theme, and adds Puzzle quality, an All clues view, test solving and optional vocabulary tracking. The Repair button no longer interrupts. Version 0.4.1 added the repair workshop, which finds the smallest change to unprotected letters when a grid has no complete fill and changes nothing until you approve. Version 0.4.0 added Advanced fill and one global list of Preferred, Discouraged and Excluded word ratings. Version 0.3.0 added per-puzzle history and the NYT submission desk. Filling, construction, clue editing, saving and exports work offline. Historical clue lookups and optional managed AI use the internet when requested. The app uses native Java controls and an embedded V8 worker.

The quick guide covers everyday construction. The release notes describe the changes, and the verification report records the installation results, benchmarks and known limits. [Quick guide](docs/QUICK-START.md) · [1.0.0 release notes](docs/RELEASE-1.0.0.md) · [Verification](docs/VERIFICATION.md)

## Construction and authoring

- **288 layouts** (162 at 15 × 15, 126 at 21 × 21) with previews, counts and filters by size, publisher, themed or themeless, target day, word and block counts, long-answer room and favorites. Publisher limits come from the same rules as the submission desk. 107 include checked starter fills made under the app's defaults; the others need a completion search after selection. Selecting a layout creates a new saved project.
- **Keyboard visible by default**, with Hide keys, Across/Down navigation, zoom, pinch, and panning.
- **Puzzle history** in the Puzzles menu lets you preview, name, pin, restore and reverse a checkpoint. It defaults to five minutes. Autosave and session Undo/Redo operate independently.
- **Clues on the main screen** opens a separate autosaving workshop. It tracks written and unfinished clues, retains old drafts, and flags a clue when its answer changes. Historical references offer an NYT filter and local wording comparison.
- **Themes and placement** searches preset layouts (and their mirror images), the current grid, or new symmetric layouts built around your theme answers, for complete fills containing your required answers and a revealer in the middle or lower right. Only checked completed plans are offered; fills that miss your requirements are marked provisional. An optional AI assistant proposes or critiques themes; the ordinary solver checks placement and fill.
- **Rebus cells and circles**, including 2–12 letters in one square and bracket notation in theme answers.
- **Submission desk** holds contact details, theme notes, publisher checks, Unicode and legacy PUZ, editor/solver/solution PDFs, WSJ text, cover-message drafts, and a complete preparation ZIP.
- **Fill method**: Advanced by default, or Standard for all puzzles or just one. Advanced tries better-scored answers first and scores run-together phrases on their words. Legacy / fast in Settings restores the exact 0.4.1 behavior.
- **Personal requirements**: pangram and repeated-word avoidance, each Off, Prefer or Require (Require by default), with per-puzzle overrides, allowed repeats for a theme and an optional double pangram. A fill that misses one is shown and labeled while the search continues.
- **Search intensity and improvement**: Quick, Balanced (default) and Best quality, plus Improve fill, Improve around this square and Alternative fills. The fill shown never gets worse, and a better fill replaces yours only when you accept it.
- **Repair workshop**: opened from the Repair button, which never interrupts; when no complete fill fits, finds the fewest letters to change outside protected answers, trying one answer before two, within a time allowance you set. Typed and theme answers are protected by default. Each repair previews a checked complete fill, applies only on approval and is undoable. An optional setting highlights the Repair button when automatic fill is stuck.
- **Puzzle quality, All clues and preview**: one review of requirements, fill advisories, clue checks, clue-style heuristics and publisher rules, each labeled as fact, requirement or heuristic; a compact list for editing every clue in place; solver and editor previews.
- **Test solve and vocabulary tracking**: solve a separate copy with Check and Reveal without touching the construction; optionally count filler reuse across your saved puzzles, on the device only.
- **Word ratings**: Preferred, Neutral, Discouraged and Excluded answers for automatic fill in every puzzle, plus words left out of one puzzle only. Answers you type are never flagged.
- Familiar, clean-source, and broader vocabulary profiles, checked versus unchecked word suggestions, undo/redo, autosave, multiple projects, and project/IPUZ/PUZ interchange.

The catalog and its geometry checks are in [layout-catalog.json](fixtures/layout-catalog.json). Authoring and network behavior are documented in [Clues and AI](docs/CLUES-AND-AI.md). Export rules and primary publisher sources are in [the submission documentation](docs/submissions/EXPORTS.md).

## Publication and search limits

The WSJ profile prepares PUZ or its documented tab-delimited text. LAT’s linked guidelines prefer PUZ and explicitly reject PDFs and rebuses. Those publishers’ PDF outputs are review copies. The NYT checklist and submission PDF follow the constructor-supplied November 25, 2026 profile. The usual daily themed, daily themeless and Sunday limits are 78, 72 and 140 entries. No file is sent to a publisher by the app. See [publisher sources](docs/submissions/SOURCES.md).

Historical clue matches help research; absence of a match does not establish originality. Theme placement and the new-layout builder are bounded searches, not a guarantee of the best arrangement or of any result for an arbitrary theme set. With the default Familiar wordlist, layouts around real theme letters are often unfillable; the Clean list succeeds far more often. Pangram and repeated-word requirements are often unmet within Quick or Balanced time, especially at 21 × 21; such fills are shown as provisional. Difficult 21 × 21 searches can remain unresolved. Repair searches one or two answers within its allowance, so a grid that needs larger changes reports that no repair was found in scope rather than claiming none exists. On the emulator, 1.0 uses about 10 to 18% more memory than 0.4.1 with navigation equally responsive. Performance on Jon’s physical phone still needs measurement.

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

Application code is AGPL-3.0. The main wordlist is CC BY-NC-SA 4.0, the identified phrase supplement is CC0, and the independent wordfreq token models are CC BY-SA 4.0. Advanced fill adds WordNet 3.0 phrase breaks under the Princeton WordNet license and score corrections restating wordlist entries under CC BY-NC-SA 4.0. These datasets and licensing notices remain separate. See [data provenance](data/NOTICE.md), [Advanced fill data](data/QUALITY_NOTICE.md) and `tooling/licenses/`.

[Historical 0.1 verification](docs/history/VERIFICATION-0.1.0.md) retains the earlier benchmarks and release hashes. `HANDOFF.md` records continuation state; `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md` controls readiness and next steps.
