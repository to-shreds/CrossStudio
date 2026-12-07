# Crossword Studio handoff

## Objective and controlling state

Jon is building a genuine Android crossword construction app for American 15 × 15 and 21 × 21 puzzles. His fixed entries must be preserved and provisional gray fill must come from an actual checked completion. Familiar vocabulary matters. Jon tested the initial 0.1.0 app and requested preset layouts, clue editing and historical references, keyboard visible by default, required theme answers with a revealer, rebuses, theme AI, and publisher-aware export preparation.

The current source implements 0.2.0. The 0.1.0 source checkpoint and original documents remain preserved. Source, tests and source archives control implementation; `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md` controls release readiness and the durable artifact identities. No dedicated application GitHub repository exists. The local Java Android app uses Javet V8 on a background thread with the pinned Crosshare-derived JavaScript constraint engine. It is not a binary conversion of Crossword Compiler.

## Completed 0.2 work

- A gallery of 48 original 15 × 15 and 21 × 21 presets, with previews and filters for word and black-square counts. All satisfy the checked geometry rules. Four have reference fills, representing three distinct geometries. Other presets require search; their metrics do not prove fillability.
- A separate Clue workshop reached from a main-screen button. Autosave, Across/Down navigation, next unfinished entry, factual source notes, retained drafts, and answer-bound review are implemented. The fill worker pauses while clues are edited. Grid Undo/Redo preserves the latest clue and submission authoring.
- The native keyboard opens by default, with a Hide keys control and grid zoom/pan.
- A theme workshop accepts required answers and an optional revealer, searches existing presets or the current grid, supports middle/bottom-right conventions and optional symmetric theme pairing, and offers only validated complete plans. A preset result creates a separate saved puzzle; current-grid planning preserves existing fixed entries. Limits remain explicit, and placement ranking is not a global optimum claim.
- Rebus tokens of 2–12 letters and circles survive the model, both crossing directions, fill engine, serialization, IPUZ, PUZ and PDFs. Plain theme answers can adapt to existing rebus cells; bracket notation specifies an exact token. Unknown rebus locations, symbolic images, and different Across/Down readings are not implemented.
- Optional theme brainstorming and critique through the existing managed private gateway and Project Manager route. AI cannot assign coordinates or certify a fill. Device credentials use Android Keystore; provider keys are not embedded. Actual owner-device AI generation still needs the owner’s existing personal gateway connection.
- A submission desk holds contact details, theme description, marked theme answers/revealer, constructor notes and publication profile. It performs structural, clue, theme and publisher checks and creates Unicode or explicit legacy PUZ, editor/solver/solution PDFs, WSJ tab-delimited text, cover-message drafts and a package ZIP. Import supports PUZ and IPUZ. No submissions are sent automatically.

## Sources and publisher limits

`engine/API.md` controls the solver contract. The frozen 0.2 bundle SHA-256 is `d2836f436177a331d4e074ecf004d3e6210a6c6c9e9853b4507fddb815887866`; `fixtures/layout-catalog.json` SHA-256 is `b3581bb7df0b34bd3b00e7d76134997b934003a8b62a5d39fcef33af9512df98`. Crosshare is pinned at `cab5517f42e379e09ecc0fcc88b172db8f42cb0f` under `engine/vendor/crosshare/`. Data provenance and separate licenses remain in `data/metadata.json`, `data/NOTICE.md`, `data/FAMILIARITY_NOTICE.md`, and the wordfreq credits. The default Familiar eligibility remains 64,831 entries after the 123 default exclusions; no vocabulary widening is automatic.

`docs/submissions/SOURCES.md` records the current editor-linked sources. WSJ accepts PUZ or specified grid/clue text; its PDF is a review copy. LAT asks for compatible crossword files, explicitly rejects PDF/Word, and permits one letter per square, so a LAT rebus submission fails preflight. Official NYT pages were inaccessible, and no current official guidelines were supplied. The NYT PDF remains a traditional formatting draft, never certified current compliance. One concise question asking for current NYT instructions was already sent; do not repeat it without new need.

`docs/CLUES-AND-AI.md` records Crosshare/Ginsberg references, privacy boundaries and the gateway connection. Historical clue lookup is on demand; draft comparison stays local and no archive is bundled. No match does not prove uniqueness. A live ALABAMA query returned 201 rows, 25 NYT, latest year 2022 in that response.

## Managed service deployment

Backend source is `to-shreds/Misc` commit `02f423c7c39ea70221ce933c114f5d4bc856e476`; the Project Manager manifest is `to-shreds/ProjectStatus` commit `2fdd4e77f6508047205997926d5f1269f0d9bd71`. SharedAI `dpl_9bV9dXef4HRaM9gM51dzDTMz5GZP`, central router `dpl_DZ66aoxvUFMsFozb2JB2MsRh1j7F`, and manager `dpl_Am5R4AN8JAdC85uCojdTdPH91Lre` are READY with their existing production aliases. Manager uses v11; all 20 deployed source hashes matched its manifest. Health and unauthorized-request rejection were checked live. No keys or route settings were read or changed. See `docs/MANAGED-AI-DEPLOYMENT.md` for the limits of that verification. The owner’s authenticated native generation and actual authenticated manager interaction were not exercised.

## Verification

The 0.2 suite passes 21 engine tests; 40 original model checks; 32 original project/IPUZ checks; 436 phase-two round-trip/migration checks; 40 authoring-preserving Undo/Redo checks; 44 clue/reference/AI contract checks; 62 export/preflight checks; and 10 independent PUZ-import checks. puzpy independently parses the new exports, including Unicode, rebuses, circles, numbering and checksums. The independent fill verifier checked all 13 completed phase-two benchmark/fixture/catalog witnesses. These totals are separate test suites, not a claim of that many independent end-to-end flows.

Actual Android `PdfDocument` generated eight stress PDFs covering both sizes and editor/solver/solution modes. All 54 pages have the expected Letter dimensions and text bounds; every editor clue, including a multi-page clue, survives. Rendered grids, circles, legends, clue columns and continuations were visually inspected. Evidence is under `tests/evidence/submission/` and `build/submission-pdfs/`.

Production builds independently ran 36 SharedAI and 38 router/generation/storage tests; the combined host suite with manager checks passed 76. Real provider generation was not performed.

Node/V8 host measurements with the frozen bundle: required-answer placement STRING plus central CARTOON completed in 13 ms; ARTFORM plus central TRASHCANS in 3,749 ms, both on the first attempted placement with a 5-second per-attempt budget. Cold 15 rebus completed in 233 ms; cold 21 rebus remained unresolved after 20,015 ms. These are individual host observations, not phone performance guarantees. Both previous-fill rebus edits completed and passed independent checking.

The software Android emulator verified install-over-0.1 preservation of a saved project name and fixed entry, plus keyboard visibility and the new Clues button. The remaining feature-screen smoke and final signed artifact identity are being finalized; consult ProjectStatus before treating this candidate as the delivered release. Emulator system UI stalls are recorded separately from application faults.

## Do not break

1. A displayed provisional grid must be a checked full witness for the active revision. A timeout is not an impossibility proof.
2. Manual cells and complete rebus tokens are hard constraints. A previous witness stays a disposable hint, not a hidden fixed entry.
3. Familiar eligibility, source minimum and bans are hard automatic-fill rules. Deliberate complete manual words outside the list are explicit exceptions and reported.
4. Theme and ordinary searches share one serialized worker. Cancellation must discard stale results and recover after native `JavetTerminatedException` without turning a newer edit into an error.
5. Clues remain associated with geometry and their written answer. Preserve review state, factual sources and retained drafts across Undo/Redo, imports, external edits and upgrades.
6. Keep atomic saves, version-one migration, current visible IPUZ precedence and full-token export. Never silently flatten rebuses or Unicode; legacy punctuation conversion must remain explicit.
7. Keep publisher guidance accurate and distinguish a print/review PDF from a currently accepted submission format. Do not invent NYT rules or imply a clue-history search certifies originality.
8. Keep private gateway authentication and centralized provider controls. Never use the tokenless Arcade route for crossword requests or embed provider secrets.
9. Preserve the signing key and all source/data/runtime notices. Exclude `.signing`, dependencies, caches and internal combined vocabulary lists from source archives. Certificate SHA-256 remains `00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90`.
10. The existing separate private signing backup is Library file `libfile_fde3_f-12b725cba2208191ae6928c6b43be87e_99f1f14d4cf0819198ac44cebfa740fa`. Never put it in Git or the public source package.

## Next actions

Complete the native feature-screen smoke, rebuild after any necessary UI corrections, verify the final exact APK and assets, and preserve the source, APK, guide and evidence. Update this handoff for the final observed state, then ProjectStatus as the final persistence step. Deliver verified Library copies. After installation on Jon’s phone, prioritize actual chosen theme sets and slow refills, verify the personal AI connection, and update the NYT profile only from current official instructions. Guided minimum-change repair, personal editorial word rankings, and automatic new block-pattern generation around arbitrary themes remain future work.

Build with `./build.sh` using the pinned dependencies. Use the original private signing directory for compatible updates. Test and restore instructions are in `tooling/README.md` and the verification guide. Keep 0.1 artifacts intact when adding the new release.
