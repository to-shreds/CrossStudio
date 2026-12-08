# Crossword Studio 0.4.1

The signed Android update is available privately. On the phone with CrossStudio installed, open the APK and choose **Update**. [Download 0.4.1](https://github.com/to-shreds/CrossStudio/releases/download/v0.4.1/Crossword-Studio-0.4.1.apk) · [Release files and checksums](https://github.com/to-shreds/CrossStudio/releases/tag/v0.4.1)

A native Android construction app for American newspaper 15 × 15 and 21 × 21 crosswords. Your entered letters stay fixed. Gray suggestions appear only after an actual complete fill passes independent checks. Edits trigger a new completion search, and time limits are never presented as proof that a grid is impossible.

Version 0.4.1 adds a repair workshop that finds the smallest change to unprotected letters when a grid has no complete fill, previews a checked completion and changes nothing until you approve. Version 0.4.0 added optional Advanced fill, which scores answers with free, openly licensed word-quality data, and one global list of Preferred, Discouraged and Excluded word ratings. Standard fill remains the default. Version 0.3.0 added per-puzzle history and the NYT submission desk. Filling, construction, clue editing, saving and exports work offline. Historical clue lookups and optional managed AI use the internet when requested. The app uses native Java controls and an embedded V8 worker.

The quick guide covers everyday construction. The release notes describe the changes, and the verification report records the installation results, benchmarks and known limits. [Quick guide](docs/QUICK-START.md) · [0.4.1 release notes](docs/RELEASE-0.4.1.md) · [Verification](docs/VERIFICATION.md)

## Construction and authoring

- **48 layout presets**, including 22 daily and 26 Sunday options, with previews, word counts, block counts, longest-entry sizes, and filters. Four include checked starter fills; other presets require a completion search after selection. Selecting a layout creates a new saved project.
- **Keyboard visible by default**, with Hide keys, Across/Down navigation, zoom, pinch, and panning.
- **Puzzle history** in the Puzzles menu lets you preview, name, pin, restore and reverse a checkpoint. It defaults to five minutes. Autosave and session Undo/Redo operate independently.
- **Clues on the main screen** opens a separate autosaving workshop. It tracks written and unfinished clues, retains old drafts, and flags a clue when its answer changes. Historical references offer an NYT filter and local wording comparison.
- **Themes and placement** searches preset layouts or the current grid for complete fills containing your required answers and a revealer in the middle or lower right. Only checked completed plans are offered. An optional AI assistant proposes or critiques themes; the ordinary solver checks placement and fill.
- **Rebus cells and circles**, including 2–12 letters in one square and bracket notation in theme answers.
- **Submission desk** holds contact details, theme notes, publisher checks, Unicode and legacy PUZ, editor/solver/solution PDFs, WSJ text, cover-message drafts, and a complete preparation ZIP.
- **Fill method**: Standard by default, or Advanced for all puzzles or just one. Advanced tries better-scored answers first and scores run-together phrases on their words.
- **Repair workshop**: when no complete fill fits, finds the fewest letters to change outside protected answers, trying one answer before two, within a time allowance you set. Typed and theme answers are protected by default. Each repair previews a checked complete fill, applies only on approval and is undoable. An optional setting offers repair whenever automatic fill is stuck.
- **Word ratings**: Preferred, Neutral, Discouraged and Excluded answers for automatic fill in every puzzle, plus words left out of one puzzle only. Answers you type are never flagged.
- Familiar, clean-source, and broader vocabulary profiles, checked versus unchecked word suggestions, undo/redo, autosave, multiple projects, and project/IPUZ/PUZ interchange.

The catalog and its geometry checks are in [layout-catalog.json](fixtures/layout-catalog.json). Authoring and network behavior are documented in [Clues and AI](docs/CLUES-AND-AI.md). Export rules and primary publisher sources are in [the submission documentation](docs/submissions/EXPORTS.md).

## Publication and search limits

The WSJ profile prepares PUZ or its documented tab-delimited text. LAT’s linked guidelines prefer PUZ and explicitly reject PDFs and rebuses. Those publishers’ PDF outputs are review copies. The NYT checklist and submission PDF follow the constructor-supplied November 25, 2026 profile. The usual daily themed, daily themeless and Sunday limits are 78, 72 and 140 entries. No file is sent to a publisher by the app. See [publisher sources](docs/submissions/SOURCES.md).

Historical clue matches help research; absence of a match does not establish originality. Theme placement is a bounded search over the current grid or supplied presets, not a guarantee of the globally best arrangement or a generator of arbitrary new block patterns. Difficult 21 × 21 searches can remain unresolved. Repair searches one or two answers within its allowance, so a grid that needs larger changes reports that no repair was found in scope rather than claiming none exists. Performance on Jon’s physical phone still needs measurement.

## Build and verify

Development and release gates are in [the roadmap](docs/ROADMAP.md). For a clean cloud checkout run `bash tooling/check_host.sh` and `./build.sh --emulator-test`. A compatible release requires the original signing backup.

The build uses Node.js 24, Python 3, Java 21 with `keytool`, and pinned Android tooling downloaded by `tooling/bootstrap.py`. Gradle and Android Studio are not required.

```bash
./build.sh
node --test engine/tests/engine.test.mjs engine/tests/phase2.test.mjs engine/tests/advanced.test.mjs engine/tests/repair.test.mjs
python tests/submission/setup.py
python tests/submission/run.py
```

The submission tests also need the pinned puzpy dependency described in [their documentation](docs/submissions/EXPORTS.md). APK output is under `dist/`. The default build supports ARM64 and x86_64 and requires Android 10 or newer. See [tooling instructions](tooling/README.md) for native runtime checks and emulator procedures.

Preserve the existing signing key and private signing backup for updates. Signing material is excluded from source archives and must not be regenerated for an installed app.

## Sources and licenses

The solver incorporates Crosshare commit `cab5517f42e379e09ecc0fcc88b172db8f42cb0f`, with exact constraint propagation, complete-witness validation, cancellation, and rebus/theme extensions. See [engine notices](engine/NOTICE.md) and [the engine API](engine/API.md).

Application code is AGPL-3.0. The main wordlist is CC BY-NC-SA 4.0, the identified phrase supplement is CC0, and the independent wordfreq token models are CC BY-SA 4.0. Advanced fill adds WordNet 3.0 phrase breaks under the Princeton WordNet license and score corrections restating wordlist entries under CC BY-NC-SA 4.0. These datasets and licensing notices remain separate. See [data provenance](data/NOTICE.md), [Advanced fill data](data/QUALITY_NOTICE.md) and `tooling/licenses/`.

[Historical 0.1 verification](docs/history/VERIFICATION-0.1.0.md) retains the earlier benchmarks and release hashes. `HANDOFF.md` records continuation state; `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md` controls readiness and next steps.
