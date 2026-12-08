# Crossword Studio handoff

## 0.4.1 checkpoint · December 8, 2026

0.4.1 adds the repair workshop on branch `development/0.4.1`, versionCode 5. Release notes are docs/RELEASE-0.4.1.md and results are in docs/VERIFICATION.md.

- Engine: `engine/src/repair.js` (`RepairPlanner`), reached through `repairStart`, `repairStep`, `repairSnapshot` and `repairCancel` (engine/API.md). It reuses the ordinary search in isolation for each attempt: the unchanged grid first unless `skipAsIs`, every single-answer change ranked by candidate domains and crossing dependencies, one retry with a fresh seed for a single change its allowance did not settle, then pairs from the ten best-ranked answers only when no single change works. Allowance per attempt is 2.5 s up to 15 × 15 and 6 s on larger grids; the total budget comes from the app (10, 20 or 40 s). Each proposal is rebuilt and checked by `verify()` before it is offered. Ranking: fewest changed letters, then answers, then Advanced quality or source score.
- App: `RepairPlan.java` holds protection, the request and the app's own second check of each proposal (`Proposal`), staleness, apply and undo. `Puzzle.entryLocks` (key `Entry.key()`, true or false) overrides the defaults per answer; a 0.4.0 project has none and is protected by the defaults (typed and theme answers). A square is protected while any answer through it is protected; rebus squares are never changed. Settings live in SharedPreferences `studio` (`repairProtectTyped`, `repairProtectThemes`, `repairAutoOffer`, `repairBudget` in seconds, `repairMaxChanges`).
- Tests: `engine/tests/repair.test.mjs`, `tests/RepairTest.java`, `tooling/V8RepairSmoke.java` and the repair path in `tooling/android_smoke.py`, which seeds `fixtures/scenarios/repair-15.json`. `node engine/tools/repair-fixture.mjs` regenerates both fixtures from the reviewed layouts.
- Upgrades: QA builds the previous version from the v0.4.0 release commit 73227cf (`tooling/check_android.py`). The release candidate installs over the published v0.4.0 APK, pinned by SHA-256 in `.github/workflows/release.yml`.

## 0.4.0 checkpoint · December 8, 2026

0.4.0 adds optional Advanced fill and personal word ratings; Standard fill is unchanged and remains the default. Pull request [to-shreds/CrossStudio#4](https://github.com/to-shreds/CrossStudio/pull/4) carries the work from branch `development/0.4.0`. Its full host and Android checks passed in [run 47995165077](https://github.com/to-shreds/CrossStudio/actions/runs/47995165077). Release notes are docs/RELEASE-0.4.0.md; measured results and limits are in docs/VERIFICATION.md.

- Standard identity: `tests/evidence/0.4.0/baseline/` holds the frozen 0.3.0 Standard baseline (46 fixed-seed cases on a counted virtual clock). `bash tooling/check_host.sh` re-runs all 46 traces and fails on any difference. Wall-clock comparisons use `python3 tooling/fill_baseline.py record` and `compare --mode standard` (no more than 20% slower or larger); record both sides with the same tool version, the same Node and the same machine.
- Advanced data: `data/quality-tokens.txt` (wordfreq, CC BY-SA 4.0), `data/phrase-lemmas.txt` (WordNet 3.0), `data/score-corrections.txt` (214 reviewed Spread the Word(list) entries, CC BY-NC-SA 4.0), all documented in data/QUALITY_NOTICE.md and pinned in tooling/apk-validation.json. The engine loads them only when Advanced is first used (`loadQuality`).
- Ratings: SharedPreferences `studio` keeps `banned` (Excluded, the unchanged 0.3.0 key), `preferredWords` and `discouragedWords`. Projects keep only their own `rejected` list and `fillMode`; project format version stays 2 and older files still open.
- Release: the candidate job now downloads the published v0.3.0 APK, checks its SHA-256 and installs the signed 0.4.0 over it. QA upgrades build 0.3.0 from its release commit fbbb95c.

The next release is 0.4.1, the repair workshop, developed on branch `development/0.4.1`.

## Shipped version 0.3.0

The stable APK is available from the private CrossStudio repository. Download it on the Android phone, open it, tap **Update**, then **Open**. Its SHA-256 is `4c3049cd7b641b4449cb9217666be9691347c5c8f813c4a00a93c04dcde13206`. The permanent release contains the original-key APK, exact source, checksums, build information, release notes and host/Android/PDF evidence. [Download 0.3.0](https://github.com/to-shreds/CrossStudio/releases/download/v0.3.0/Crossword-Studio-0.3.0.apk) · [Release files](https://github.com/to-shreds/CrossStudio/releases/tag/v0.3.0)

The release commit is `fbbb95c6c512dd43b4f99a8f02166a6ad6ff004f`. The identical source tree passed all twelve Android authoring checks, native PDFs and host regressions in [run 47970762343](https://github.com/to-shreds/CrossStudio/actions/runs/47970762343). Run 47970935474 repeated the host suite, five benchmarks and native authoring. Its second emulator stopped responding before opening the old app. A [fresh Android runner](https://github.com/to-shreds/CrossStudio/actions/runs/47973932699) installed the exact released build over a saved 0.2.0 project. The checked files from the different runners were staged privately and downloaded again from the stable release. Future release jobs use separate Android runners for authoring and signing. APK identity, seven frozen inputs, source checksums, all ten PDF hashes and fill witnesses checked there. The earlier signed test build is preserved as an engineering checkpoint.

Read docs/VERIFICATION.md for limitations and fresh evidence. Physical-device performance and real owner-authenticated AI generation are unmeasured. The cold 21 × 21 rebus case can remain unresolved in a 20-second budget. The revised two-runner workflow also passed end to end on main in [run 47975179999](https://github.com/to-shreds/CrossStudio/actions/runs/47975179999), including a new signed upgrade and a private candidate download. The next planned release is the opt-in vocabulary work in docs/ROADMAP.md. Preserve Standard behavior and use this tag as the baseline. ProjectStatus holds the current delivery record. All sections below retain earlier checkpoint or historical descriptions.

## Durable file locations

- Source: this repository, `main`. Release tags `v0.3.0` (stable), `recovery-inputs-0.2.0`, plus test and candidate prereleases.
- Signed APKs, source ZIPs, checksums and evidence: assets on the private GitHub releases above. The 0.1.0 APK is in the ProjectStatus `crossstudio-original-0.1.0` release.
- Readiness and delivered artifacts: `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md` and its `artifacts/` folder.
- Signing: the `CROSSSTUDIO_SIGNING_ZIP_B64` Actions secret. See item 10 under Do not break.

## Independently verified release inputs

GitHub run 47970935474 repeated all host, benchmark, PDF and native authoring checks successfully. Its second Android system image stopped responding before it could launch 0.2.0. Run 47973932699 used a fresh runner to install the exact signed 0.3.0 over 0.2.0 and retained the saved puzzle. The selected APK SHA-256 is 4c3049cd7b641b4449cb9217666be9691347c5c8f813c4a00a93c04dcde13206. The full Android and host artifact commit from 47970762343 has the identical Git tree to the signed release commit fbbb95c. All three checksummed workflow archives have been independently downloaded. The permanent pipeline now separates device QA and signed installation onto fresh runners. The publish-checked-0.3.0 tag archives these exact independent results using the verified inputs in tests/evidence/0.3.0/release. Confirm the private stable download and ProjectStatus before marking delivery ready.

## 0.3.0 release acceptance · December 8, 2026

The full host and Android checks passed in [run 47969259796](https://github.com/to-shreds/CrossStudio/actions/runs/47969259796), including offline rapid edits with an independently checked 78-entry fill, the real Android file picker, interrupted writes, write failure and retry. The private [signed test release](https://github.com/to-shreds/CrossStudio/releases/tag/tested-0.3.0-47968960713) passed both production upgrade and independent download checks. For stable delivery run CrossStudio release on main with publish. The workflow reruns host, Android, repeated benchmarks and the exact signed upgrade, then checks downloads under the permanent version tag. ProjectStatus records the stable APK and its checksum after publication. Six new paired Linux trials compared 0.3.0 against the original 0.2.0 engine on identical search inputs. All 48 fills passed independent verification. Per-case median timings differed by at most 11.9%, and median peak memory differed by 0.1 MiB. The report is in docs/VERIFICATION.md. A second full hosted run (47970762343) passed all authoring checks and exercised the same 24 navigation keys on both installed versions. Both had an 8 ms median frame. Previous engineering and historical recovery checkpoints follow.

## Signed 0.3.0 upgrade checkpoint

Run 47968960713 installed the recovered original-key 0.2.0 build, saved a project and fixed cell, and updated it with the exact two-ABI signed 0.3.0 APK. Its signed bytes are 54,085,632 bytes, SHA-256 2f4db1910188f6423abba8c2fef348382ba8830742098872231a816e0fc73dc9. An independent cloud download, apksigner, zipalign and asset inspection matched the runner. The release workflow can preserve and re-download that exact APK, source and signed-upgrade evidence as a private test build before final acceptance. ProjectStatus controls distribution readiness.

## Original certificate and independent import acceptance

GitHub run 47968960713 successfully restored the owner's backup and verified the original certificate. Native file exchange now separately tests the actual import menu and app handler with an Android MediaStore content URI, checks every relevant saved field, and exercises a genuine system-picker selection afterward. The returned-URI test uses an Android ActivityMonitor only for the selection response. The separate picker test uses Android's focused file row and a shell keyboard confirmation. A pass on one does not certify the other. The signed upgrade and full native acceptance jobs control release readiness.

## Original signer and signed installation

The owner configured the private release backup. Hosted check 47959601874, attempt 2, confirmed the secret is present without exposing its contents. An explicitly tagged verify-signer run verifies the historical certificate, signs the production package, checks its inputs and installs over an original-key build of the recovered 0.2.0 source. Its private test artifact is held pending the full release workflow and documented acceptance results.

## Native document selection

The test package now includes a small Android Instrumentation driver. It selects the exact synthetic filename through the system document row's accessibility action and observes the return to CrossStudio. Keyboard confirmation in this separate system window uses the Android UiAutomation test API. The normal app requests the system picker, reads the returned URI and creates its own saved project. This driver is separate from the production APK. The independent file-content assertions and release signing requirements continue to apply.

## Android file exchange test

The real file picker wrote the project, and the exported grid matched the expected manual cells. The harness had written a frequently changing accessibility XML file into shared storage, which appeared in the Android picker during import. It now stores UI traces in shell-private temporary storage, watches the actual file choice and requires a separate imported puzzle with matching content. Device failure screenshots and a restricted activity log are retained for diagnosis. See the job result for end-to-end import acceptance.

## Production input and device witness checks

The 0.3.0 production package passed independent ID, increasing version, ARM64/x86_64 library, 16 KiB ZIP alignment, license and frozen input checks. Strict release mode rejected the unsigned file. A device-witness check now extracts the installed app's manual cells and cached completion after offline keyboard edits and sends the synthetic result to the separate host verifier. Its independent checker passed a known complete grid and rejected a changed fixed cell. The Android job must still run that interaction. Both workflows pin maintained GitHub Actions by verified commit. See tooling/README.md for one-time original signing backup setup.

## Draft clue and document picker checkpoint

Hosted run 47961787468 confirmed that disabling history preserves autosave for an actual typed clue, rebus and circle. Its next export correctly stopped because the edited answer had an unreviewed clue. The device suite now explicitly checks that warning, round-trips the working draft with project export, and exercises IPUZ exchange with a separate complete fixture. The distributable 0.3.0 source now also contains RECOVERY.md and the historical source manifest. It verifies that file as part of the new archive payload.

## Independent benchmark and service checks

Five fresh host trials separately measured ordinary cold and changed answers, cold and warm rebuses and theme placements. Every completed witness passed an independent physical-cell and vocabulary check. Each trial returned 11 new fills and checked six references. Ordinary cold medians were 251 ms on the 15 and 1,688 ms on the 21. All five cold Sunday rebus searches remained unresolved at 20 seconds. The optional gateway, router and manager suites also passed 76 tests, and the 20 deployed manager source identifiers matched. The original production 0.1.0 APK installed and its device bytes matched the recovered checksum. The updated docs/VERIFICATION.md identifies the current and historical evidence. The public signing identity is known. The private release key is still required on the hosted runner.

## Save and interchange regression checkpoint

Re-importing a visibly edited IPUZ now keeps the selected publisher day, difficulty and filename surname. The saved project picker recovers a noncurrent Android AtomicFile if only its backup survives an interrupted write. Native display also checks the solver's independent validation result before accepting a new completion. Fresh tests passed 446 state and migration assertions and all 89 history checks. The Android test now exercises a typed clue and rebus, file exchange, history off, a damaged in-progress save and a recoverable write failure. The preceding full hosted job passed both host and Android checks, including all 10 native PDFs (run 47960736508). Check the new hosted job before reporting the additional device tests as passed.

## Hosted phone and private storage checks

Run 47959604669 completed the Android 11 install-over with a saved keyboard entry, fixed rebus, circles, clues, author and settings. The offline UI tests passed for pinned checkpoint preview, rollback, restart, reversal, gallery filters and the authoring screens. The PDF harness produced its files. The subsequent rendering step needed Poppler on the GitHub runner. Both CI and release setup now install it explicitly. The private recovery release passed its downloaded-source checksum in run 47959601874. That run also reported that the original signing secret was absent. These are new observations on the test build and original source archive.

## Release delivery checkpoint

CrossStudio release checks the named private Actions secret without exposing its value. A check-release tag also reproduces, uploads and downloads the historical source ZIP to test private Releases. The candidate operation is restricted to main. It runs host and Android checks, verifies the original certificate before signing, inspects both ABIs and the exact offline assets, and exercises an install-over update before preserving the APK, source, evidence and checksums in a private prerelease. The owner setup procedure is in tooling/README.md. Inspect the latest run and ProjectStatus to determine which gates have actually passed. The first hosted emulator run stopped before boot because its disposable runner lacked disk space. The runner now frees its unused NDK before starting the AVD.

## Native PDF checkpoint

On the local Android 11 API 30 software emulator, production PdfDocument generated 10 stress PDFs covering 71 pages. Fresh independent checks covered every editor clue, page bounds, contact and solution on the same grid page, right-aligned answer text, rebus legends and marked drafts. Visually inspected a numbered circled/rebus grid, its contact block and a double-spaced clue page. Evidence is under tests/evidence/0.3.0/android. The PR now runs Android UI, offline and install-over checks in addition to host tests. Check the Actions jobs for the current commit. The original signing backup is still required for production distribution.

## NYT implementation checkpoint

The submission desk now uses the November 25, 2026 supplied NYT profile, per-puzzle target day and difficulty, an optional filename surname, actual word counts, checked-square and structural defects, editorial exceptions and local advisories. PDF layout and draft labeling have been revised. Original WSJ, LAT, PUZ and general PDF paths remain covered. Fresh host submission tests passed, including 75 exporter assertions, independent puzpy parsing and 10 independent import assertions. Both sizes passed the revised project round trip and rollback tests. Android rendering, installation and the original-key signed update still require their separate acceptance steps.

## 0.3.0 history checkpoint

The branch now targets versionCode 3 and provides per-project local history through Puzzles → History of this puzzle. See docs/QUICK-START.md. Host history checks exercise all five intervals, disabling, pinned and named versions, repeated restarts, checksums, retention, rollback and authored state on both grid sizes. History uses separate atomically renamed files. The latest pre-restore copy survives retention. The ordinary draft still uses AtomicFile. Cached fill is only a hint after restore or a constraint edit. GitHub Actions independently passed the preceding build milestone (run 47956656231). API 30 software emulation booted locally. Native acceptance and release signing remain separate gates.

## Cloud build checkpoint

Run bash tooling/check_host.sh in a full Linux checkout. Fresh host regression and production Javet cancellation tests passed on both sizes. The unchanged app built as an aligned unsigned production APK and as a separately identified, signed emulator app. The production build now requires the known certificate. The original app key is still external. The PR workflow retains CI evidence. Next implement history and NYT separately and exercise the Android build and upgrade.

## December 8 cloud development checkpoint

Resume from the remote development/0.3.0 branch. Read AGENTS.md, docs/ROADMAP.md and tests/evidence/0.3.0/baseline/README.md. Both private repositories are accessible. The development branch was pushed and independently resolved. The 261-file source ZIP was reproduced byte for byte, host suites rerun and 13 witnesses independently verified. The original signer was checked on the exact reconstructed 0.1.0 APK. The historical records below retain their original scope. The signing backup is outside this workspace. Complete the cloud build, history, NYT, Android and signed upgrade gates before shipping.

## Historical continuation checkpoint (December 7, 2026)

The original 0.2.0 source was recovered intact and committed to the private application repository at 89359af4a8f7152169f77af0280dc031672d2a80. This supersedes all earlier missing-source, missing-repository, and reconstruction instructions. The original recovery manifest is at `recovery/0.2.0/SOURCE-MANIFEST.json`; see `RECOVERY.md`. A subsequent independent status check confirmed the commit lists 262 files (261 recovered originals plus manifest), and fetched actual Android source, handoff, release notes, and the installed APK hash evidence. GitHub reports push access. No application code was changed or tests rerun during this status check.

The three recovered artifacts were originally kept in the ChatGPT File Library, which is no longer used; recorded hashes are in RECOVERY.md. The 0.2.0 source ZIP is now also preserved in the private `recovery-inputs-0.2.0` release and in ProjectStatus `projects/crossword-studio/artifacts/` (SHA-256 verified on December 7, 2026). The recovered evidence ZIP and signed 0.2.0 APK have no recorded copy outside that Library. The installed APK hash evidence in `tests/evidence/phase2/installed-final-apk-hash.txt` matches the recovered APK.

Next: continue from CrossStudio main, using the recovered original source commit as the known checkpoint. Do not rebuild from 0.1.0 or decompile the APK. First verify the source manifest against the original source archive, pinned inputs, original signing identity, and baseline regression suite. Then separately implement/test/commit configurable history and rollback; implement/test/commit the supplied NYT profile; finish full native smoke, regression, upgrade/data-retention and packaging checks. Commit every meaningful milestone before proceeding; do not depend on the live Work directory or chat messages. The current APK is a recovered candidate, not a newly certified release. Use the existing signing backup, never commit it. Increase versionCode for the new release and keep package/signing identity stable. Update HANDOFF and ProjectStatus after each completed benchmark. No new feature work was undertaken in the status audit.

## Objective and controlling state

Jon is building a genuine Android crossword construction app for American 15 × 15 and 21 × 21 puzzles. His fixed entries must be preserved and provisional gray fill must come from an actual checked completion. Familiar vocabulary matters. Jon tested the initial 0.1.0 app and requested preset layouts, clue editing and historical references, keyboard visible by default, required theme answers with a revealer, rebuses, theme AI, and publisher-aware export preparation.

The current source implements 0.2.0. The 0.1.0 source checkpoint and original documents remain preserved. Source, tests and source archives control implementation; `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md` controls release readiness and the durable artifact identities. This private repository is the authoritative application source and checkpoint home. The local Java Android app uses Javet V8 on a background thread with the pinned Crosshare-derived JavaScript constraint engine. It is not a binary conversion of Crossword Compiler.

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

`docs/submissions/SOURCES.md` records the current editor-linked sources. WSJ accepts PUZ or specified grid/clue text; its PDF is a review copy. LAT asks for compatible crossword files, explicitly rejects PDF/Word, and permits one letter per square, so a LAT rebus submission fails preflight. Official NYT pages were inaccessible during the original 0.2.0 development. Jon subsequently supplied the November 25, 2026 guidelines; implement the updated profile below without asking for them again. The existing NYT PDF is still a formatting draft.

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
10. The original signing backup is stored as the `CROSSSTUDIO_SIGNING_ZIP_B64` GitHub Actions secret, which cannot be read back. Jon holds the only retrievable copy of the backup ZIP; it was previously kept in the ChatGPT File Library, which is no longer used. Never put it in Git or the public source package.

## Next actions

0.4.0 (optional Advanced fill and word ratings) is described in the checkpoint at the top of this file. Jon decided the word-quality data must be free and openly licensed, and that there is no blinded study: he compares Standard and Advanced himself. The next release is 0.4.1, the repair workshop in docs/ROADMAP.md, as its own branch, pull request and signed release (versionCode 5) installed over 0.4.0. Still unmeasured: performance on Jon's physical phone and an owner-authenticated AI request.

Build with `./build.sh` using the pinned dependencies. Compatible signed builds run only in the CrossStudio release workflow, which reads the `CROSSSTUDIO_SIGNING_ZIP_B64` Actions secret. Test and restore instructions are in `tooling/README.md` and docs/VERIFICATION.md. Keep 0.1 and earlier release artifacts intact when adding a new release.

## Newly requested persistence and NYT publication requirements

Jon expressly requests time-based autosave and optional history rollback. The existing atomic autosave and session undo/redo must remain; add a separate durable, per-puzzle version history, not a replacement for crash recovery. Proposed defaults (implementation discretion, not fixed user settings): save current edits promptly after a short debounce, also flush on leaving/puzzle switch, and offer configurable history snapshots every 1, 5, 10, 15 or 30 minutes (default 5), with a separate history off switch that never disables current-draft crash recovery. Only snapshot changed content; add manual named checkpoints and pre-destructive-operation checkpoints when history is enabled. Bound retention (suggest last 100 snapshots plus user-pinned checkpoints, configurable); display local date/time and change summary, preview grid/clues, and restore explicitly. Save the pre-restore version so rollback itself can be reversed. Restore grid, blocks, fixed entries, clues and stale associations, rebuses, circles, theme/revealer roles, metadata and puzzle-specific settings together; revalidate generated fill and cancel stale solver work. Persist across restart, force-stop and compatible app updates; isolate puzzles. Show last saved time and failures. Test snapshot intervals with an injected clock, duplicate suppression, retention, manual checkpoint, rollback after process death, restoring changed clues/rebuses/layout, puzzle switching, corrupt/incomplete-write recovery, and upgrade without losing existing projects. Store history locally; never transmit unpublished puzzle content by default.

Use Jon's supplied NYT submission guideline text dated November 25, 2026 as the specified publisher profile, not a claim of independently verified current policy. NYT structural validator: black-square symmetry (normally 180-degree), connected white cells, fully checked squares, minimum three-letter answers, moderate block count (advisory, no invented threshold), max 78 entries for themed 15 × 15, 72 for themeless 15 × 15, and 140 for 21 × 21. Distinguish hard defects from discretionary editorial exceptions and warnings; count actual Across/Down entries and expose counts for every layout. Note 0.1.0's 144-entry Sunday starter exceeds the usual NYT limit; do not label it NYT-ready. Nonstandard/rebus/circle themes require explicit handling; don't ban rebuses but note supplied guidance requests more non-rebus Thursday/Sunday puzzles. Check duplicate answers, possible obscure crossings, uncommon abbreviations, long partials, theme consistency and clue originality as advisory editorial assistance rather than guaranteeing originality/acceptance. Provide selectable target day/difficulty. Submission PDF: double-spaced clues left and corresponding answers far right; Down need not start a new page; numbered filled solution grid; constructor name, address, email on grid page; filename LastName_PuzzleTitle; rebus/circle representation clear; no stale clue or incomplete-grid export mislabeled as ready. Warn of unpublished-only/first-rights requirement and queue limit (three, collaboration half/byline with unpublished collaborator exception); user-provided closure/reopening January 4, 2027 is informational and should not be hardcoded as permanent policy. Do not publish drafts externally.

Prior user requirements remain active: grid template picker with counts, direct Clues screen and NYT clue history lookup (verify lawful data/source availability, separate corpus provenance and coverage; never guarantee uniqueness), default-visible keyboard, theme-entry list including optional revealer placed centrally or lower-right with ranked verified fillability, rebuses and AI assistance. Use local constraint search for actual placement and filling; reserve optional managed AI for theme ideas, editorial/clue suggestions and semantic evaluation, subject to user-initiated transmission of unpublished entries. Verify gateway configuration before claiming real AI works. Treat release packaging, persistence and upgrade testing as mandatory before user distribution.
