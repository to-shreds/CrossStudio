# Submission and print exports

The suite works from an immutable-in-use `SubmissionData` snapshot of the current grid. It never sends a message or uploads a submission. Constructor contact details stay in the project and appear only in exports that need them.

## Formats

- **Unicode PUZ 2.0** preserves title, author, copyright, notes, clue text, full rebus cells, circles, and standard numbering. The solving grid starts empty. Both ordinary and rebus 15 × 15 and 21 × 21 files are checked with an independent parser.
- **Legacy PUZ 1.3** is an explicit compatibility option. It changes curly quotes, long dashes, and ellipses to simple punctuation. Other characters outside Latin-1 stop export with an instruction to choose Unicode PUZ. The UI must display `PuzFormat.LEGACY_NOTE` before that choice.
- **Editor PDF** uses native Android PDF generation, US Letter pages, a numbered filled grid, contact information, double-spaced clue rows with answers at the right, theme entries, constructor notes, and clue research notes. Clues wrap and continue across pages. Long rebus values use cell labels with a full legend. The NYT submission PDF uses the supplied November 25, 2026 profile and omits private research notes. Incomplete or exception-dependent output carries a draft label. WSJ and LAT PDFs are review copies, not a claimed accepted submission attachment.
- **Solver PDF** prints a blank numbered grid with circles and clues. It does not reveal rebus locations or include answers, contact details, theme explanations, or research notes.
- **Solution PDF** prints the filled grid and a full rebus legend.
- **WSJ grid text** uses spaces for blocks, a complete answer grid, Across/Down headings, and tab-delimited clue-number, clue, and answer fields. Rebus puzzles require PUZ rather than a text export that would lose the cell structure.
- **Cover text** prepares contact details, a subject line, theme description, theme answers/clues, and constructor notes for review. It does not make an originality declaration on the constructor’s behalf or send anything.

See [SOURCES.md](SOURCES.md) for the primary publisher documents, checked dates, and distinctions between requirements and editorial preferences.

## Readiness checks

Common checks cover dimensions, complete fill, connected white squares, entries of at least three squares, repeated answers, missing clues, clues needing review after an answer changed, stale theme marks, and symmetry. Publisher profiles add word limits, contact fields, titles, theme counts and square counts, rebus compatibility, and format instructions. Theme squares count distinct grid squares in explicitly marked theme entries. Special editorial exceptions remain visible as review items rather than becoming fabricated universal bans.

The NYT checklist separately lists structural defects, editorial exceptions and advisory checks. It does not invent a current submission window, AI-use policy, or guarantee of exact compliance. LAT’s one-letter-per-square rule makes a rebus incompatible with that profile. LAT’s explicit request for no PDFs is shown directly.

The constructor remains responsible for factual accuracy, theme quality, originality, rights, publication history, submission limits, and the editor’s current terms. The app has no complete licensed newspaper clue corpus and cannot certify uniqueness or editorial acceptance.

## Java integration

`SubmissionData` uses `String[] cells`: `#` or `.` means a block, an empty value means an unfilled cell, and one or more uppercase A–Z letters are one square. Rebus strings are 2–12 letters. `boolean[] circles` preserves circled squares. `clues`, `clueSources`, `reviewClues`, and `themeKeys` use keys such as `A1` and `D1`; derive these from current entry geometry when building the snapshot. `revealerKey` identifies the current revealer. Optional `requiredThemeAnswers` and `requiredRevealerAnswer` retain the full planned answers even when they are absent from the grid; preflight flags missing planned entries and a mismatched revealer mark. Clues whose saved answer signature no longer matches must remain in `reviewClues` until reviewed.

- `PuzFormat.encode(data)` returns UTF-8 PUZ 2.0 bytes.
- `PuzFormat.encodeLegacy(data)` returns Latin-1 PUZ 1.3 bytes after the disclosed typography conversion.
- `PuzFormat.decode(bytes)` validates header/global/masked and extension checksums before returning data. Supported imports are ordinary square 3–25 grids in PUZ 1.x/2.x. Locked/scrambled or diagramless grids are rejected clearly. Unknown extensions are not retained. The app deliberately imports the answer solution, not a player’s partially solved state.
- `SubmissionProfiles.preflight(data, publisher)` returns errors, warnings, information, and metrics. `ready()` expresses technical readiness and never publisher acceptance.
- `SubmissionProfiles.coverText(data, publisher)` and `submissionText(data, publisher)` prepare text.
- `SubmissionPdf.write(data, publisher, mode, outputStream)` returns a page count without closing the caller’s stream. Modes are `EDITOR`, `SOLVER`, and `SOLUTION`.

## Verification

Run `python tests/submission/setup.py` once to install the SHA-256-verified puzpy wheel recorded in `tests/submission/dependencies.json` into `.build-tools/puz-validation`, then run `python tests/submission/run.py`. The host suite tests real 15/21 grids, full rebuses, Unicode, legacy compatibility, circles, clue ordering, checksum damage, truncation, and publisher preflight. puzpy independently reads the exports and writes round-trip files for the Java importer.

Run `python tooling/pdf-smoke/build.py` to build a separate debuggable test app from the exact production exporter sources. After the shared emulator service has booted and the command queue is exclusively available, run `python tests/submission/emulator_smoke.py`. It retrieves native Android PDFs from the disposable test app without changing the real app’s state. Run `python tests/submission/verify_pdfs.py` to check text preservation, margins, pagination, and rebus legends, then visually inspect the rendered pages under `tests/evidence/submission`.

The synthetic clues and contact details in these export fixtures are test data. They are not editorially polished puzzles or real submission contacts.
