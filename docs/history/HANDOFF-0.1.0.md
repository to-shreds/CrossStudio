# Crossword Studio handoff

## Objective and fixed decisions

Jon wants a genuine Android APK for constructing American newspaper crosswords in both 15 × 15 and 21 × 21. His own entries must remain fixed. The rest of the board should automatically refill with an actual complete valid solution, with candid infeasibility warnings and familiar vocabulary. Pattern-only suggestions or predicted fillability do not meet the requirement. Jon authorized development and original test puzzles because he had no unfinished example available.

This first build is a native Java Android interface with the production JavaScript solver inside Javet V8 on its own worker thread. It is not a port of Crossword Compiler binaries. The implemented engine reuses pinned Crosshare lookup and optimization code and adds exact constraint search, verified witnesses, local previous-fill repair hints, and randomized restarts. No network or AI service is used at runtime.

## Controlling sources

- The complete `Crossword-Studio-0.1.0-source.zip` checkpoint contains the authoritative source, fixtures, distributable data, licenses, and tests for this build. Its hash and durable location are recorded in `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md`.
- This project’s `README.md`, `docs/ACCEPTANCE.md`, `docs/QUICK-START.md`, and `docs/VERIFICATION.md` explain behavior and verification.
- `engine/API.md` controls the JSON runtime contract. The frozen engine SHA-256 is `c2248235f831209ee2416e14274b2b19b284573d3dd57e24b8b5f6b9aac0fbfd`.
- Crosshare source is pinned at `cab5517f42e379e09ecc0fcc88b172db8f42cb0f` under `engine/vendor/crosshare/`.
- `data/metadata.json`, `data/NOTICE.md`, `data/familiarity-metadata.json`, and `data/FAMILIARITY_NOTICE.md` control data provenance, independent licensing, and editorial limits.
- `fixtures/templates.json` controls app starters. Benchmark fixtures use different blank/block notation, documented in `fixtures/README.md`.
- ProjectStatus controls readiness and next steps. No dedicated application GitHub repository has been created.

## Completed work

The app supports both sizes; live complete-grid suggestions; fixed manual entries; strict Familiar, Clean source, and Broader source profiles; editable global bans; pattern candidates with an explicit verified-completion mark; keep word/full fill; alternative fill; rotational blocks; structural checks; undo/redo; atomic autosave; multiple projects; project/IPUZ import/export; native keyboard; zoom/pan; and landscape layout. The Keys control starts hidden in portrait to give a large grid enough space.

Imported clue metadata is retained in project files. Unchanged clue-bearing IPUZ files can round-trip, but changed clue-bearing IPUZ export is refused until clue associations can be updated safely. If another editor changes an IPUZ, its visible answers take precedence over a stale embedded construction snapshot. An incomplete imported grid does not export an older complete source solution.

Default Familiar eligibility is 64,831 entries with source minimum 50 and 123 exclusions. The source-Clean and Broader profiles contain 120,264 and 183,597 entries after those exclusions. Separate wordfreq tokens and original exceptions are intersected with the crossword dictionary only in memory. There is no bundled relicensed combined familiarity database.

The final APK is version 0.1.0, versionCode 1, package `com.jon.crosswordstudio`, minimum API 29, ARM64 and x86_64. Its current SHA-256 is `ad54f0b49e7ac46c3eb0d345d1ad37d138f5f36f57017d138a5c72176f0e969f`, 53,999,544 bytes. Signature and alignment verification passed. The exact APK was installed, independently hashed on the Android test device, and launched. Both Familiar starters displayed full verified grids, and the Keys show/hide control worked. See the final QA report and `tooling/android-validation.json`.

## Verification and evidence

- 12 engine tests pass, including independently enumerated exact-search comparison, true crossing contradiction, bounded-failure distinction, manual preservation, vocabulary limits, stale revisions, and cache validation.
- 40 model checks and 32 project/IPUZ checks pass across both sizes.
- Both final starter witnesses are independently valid, with 78/144 distinct eligible answers and no manual exceptions.
- Eight construction scenarios and 13 rapid-edit intermediate positions pass independent checking.
- Twelve actual production word replacements were independently checked against the accumulated manual letters, blocks, bans, scores, and Familiar eligibility.
- Host Node/V8 cold results were 308 ms for 15 × 15 and 2,532 ms for 21 × 21. Real changing-word edits were 6–420 ms and 304–9,103 ms respectively. See `engine/benchmarks/README.md` for final versus historical evidence.
- Host Javet/V8 cold results were 302 ms and 1,808 ms. Real production cancellation, reuse of the same runtime, and stale-result rejection passed. See `tooling/runtime-validation.json`.
- These timings are host measurements, not physical-phone measurements. The software emulator has no hardware acceleration and experienced Android system watchdog interruptions during setup; the final APK checks succeeded. Distinguish those infrastructure issues from app errors.

## Do not break

1. A gray suggestion must be a complete independently validated witness for the current revision. Never fabricate an edit response with a stored example.
2. Manual letters are constraints. Cached or previous suggestions remain disposable hints and never silently become fixed entries.
3. Profile thresholds, Familiar eligibility, and bans are hard automatic-fill rules. Never widen a profile automatically. Fully entered custom manual words are intentional exceptions and must be reported.
4. A search limit is not a proof of impossibility. Only direct contradictions or fully exhausted unrestricted exact search can prove no completion under the active settings.
5. Hard cancellation can arrive at the end of an old native step. Both `startLatest` and `searchStep` must recover from `JavetTerminatedException` and restart the latest request safely.
6. Preserve atomic saves, stale-IPUZ handling, and imported clues. Avoid rebuilding a clue-bearing export without a clear mapping.
7. Keep all data and runtime notices. Exclude `.data-tools/`, generated combined familiarity lists, `.build-tools/`, `.signing/`, and caches from public/source archives.
8. Keep the signing key stable for updates. The private signing backup was saved and verified separately as Library file `libfile_fde3_f-12b725cba2208191ae6928c6b43be87e_99f1f14d4cf0819198ac44cebfa740fa`, named `Crossword-Studio-private-signing-backup.zip`. It must never enter Git or the source package. Certificate SHA-256: `00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90`.

## Unresolved work and next action

The first build does not guarantee immediate fill for every edit. The difficult Sunday replacement ALABAMA to ARTFORM still took 9.1 seconds on the host. The familiarity gate reduces esoterica but does not establish phrase quality or eliminate all obscure material. Crosshare’s source cost bands treat all scores of 50 or more equally, so meaningful personal ranking within the default tier is not yet implemented.

Guided minimal-change repair of the constructor’s fixed words, an explanation of which earlier entries to reconsider, clue editing, rebuses/circles, and publication layouts remain future work. The app currently searches around fixed entries and never unlocks them on its own.

Next: install this build on Jon’s actual Android device and try personally chosen word replacements in both sizes. Use exported projects to reproduce slow or awkward cases. Prioritize that feedback, faster hard-case refill, and ranked small repair suggestions before adding publication features.

## Build continuation

Run `./build.sh` with Node 24, Python 3, and a Java 21 runtime. Pinned dependency hashes and tooling are supplied. Restore the private signing directory and set `CROSSWORD_SIGNING_DIR` before producing compatible updates. Increment versionCode for an update intended to replace an installed build. See `tooling/README.md` for native harnesses and optional emulator setup.

After the next meaningful benchmark, update this handoff and then ProjectStatus last. Preserve final artifacts in the project artifact folder and user-accessible file copies. The repository copy of this APK uses 13 ordered binary parts to fit connector request limits, with a checksum manifest and `restore-apk.py`; the user-facing download is the complete APK.
