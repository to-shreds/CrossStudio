# CrossStudio verification

## 0.4.1 checks · December 8, 2026

0.4.1 adds the repair workshop. Standard fill, Advanced fill and word ratings are unchanged from 0.4.0.

| Area | Observation |
| --- | --- |
| Standard identity | The 0.4.1 engine reproduced all 46 frozen fixed-seed Standard traces exactly, with the same 64,831 eligible entries and 39 independently verified fills. Every host check run repeats this comparison. |
| Repair engine | 10 new engine tests. On 3 × 3 grids with a known answer set: a protected crossing square is never changed and forces the two-letter repair; every single-answer change is ruled out before any pair is tried, and the best repair changes exactly the two letters no single change can fix; a grid where every typed letter is protected reports that nothing may change; one-answer scope rules out what needs two; stale and cancelled searches stop and a new edit replaces the search; and a grid that only needed more search is reported as fillable without changes. On the real dictionary: a one-letter repair on the reviewed 15 × 15 and 21 × 21 layouts that keeps the protected answer and its crossing square, a 21 × 21 search with a 100 ms budget that ends as budget reached without inventing a repair, a 15 × 15 grid where a full search rules out every single change and pair by proof, and cancellation midway through a 21 × 21 search. Each proposal in these tests is rebuilt and checked by code in the test file itself. All 40 engine tests pass. |
| Search allowance | Each single change gets 2.5 s to settle on grids up to 15 × 15 and 6 s on larger grids, and one that does not settle is retried once from a fresh start before any pair. On the 21 × 21 fixture with the former fixed 2.5 s, the correct change never settled and the one-letter repair arrived only through a pair after 20 s; with the 6 s allowance it is found as a single change at 3.5 s on the host. |
| App model | 726 Java assertions on both grid sizes: typed and theme answers protected by default, partial answers not, a shared crossing square protected while any answer through it is, explicit locks for partial answers, rebus squares never changed, 0.4.0 projects (no locks) protected by the defaults after upgrade, locks saved, reloaded with malformed keys dropped, kept by copies and grid Undo, the request carrying the exact grid, protection, budget and allowance, the app's own check refusing a repair that changes a protected square, changes an unlisted letter or is unverified, staleness after an edit or a protection change, apply changing only the repair's squares and undo restoring the letters. |
| Javet V8 (the phone's runtime) | With the production dictionary, the 15 × 15 one-letter repair took 128 ms (2 repairs, all 5 single changes tried) and the 21 × 21 one 9.4 s (1 repair, all 7 single changes tried). A stale step was refused, cancellation took under 1 ms and stopped all work, and ordinary search resumed afterward. |
| Android (emulator) | [Run 48004331863](https://github.com/to-shreds/CrossStudio/actions/runs/48004331863) built 0.4.0 from its release commit, saved a project in it and installed 0.4.1 over it: the rebus, circles, clues, theme, author, per-puzzle fill method and left-out words were kept, no entry locks were added and the global Excluded ratings were unchanged. On a stuck 15 × 15 project saved without locks, Repair workshop reported one protected answer; applying the first repair changed only the wrong letter, kept the protected answer and its crossing square, and gave a fill the independent witness checker accepted, and Undo restored every letter. Unprotecting that answer saved one explicit lock that survived a restart. Every earlier Android check, including history, file exchange, Advanced fill and per-puzzle rejection, passed again. |
| Host regressions | 40 engine tests, 40 puzzle-model checks, 32 project/IPUZ checks, 446 state and migration checks, 40 Undo/Redo checks, 44 clue/AI contract checks, 89 history checks, 44 ratings assertions and 726 repair assertions passed, with 75 exporter assertions and 10 independent PUZ import checks. |

Repair searches one or two answers within its allowance; a grid that needs larger changes reports that no repair was found in that scope, which is not proof that none exists. These are Linux host and emulator measurements, not phone timings.

## 0.4.0 checks · December 8, 2026

0.4.0 adds optional Advanced fill and personal word ratings. Standard fill was frozen before any solver change and is the default. Evidence is in [tests/evidence/0.4.0](../tests/evidence/0.4.0/).

| Area | Observation |
| --- | --- |
| Standard identity | 46 fixed-seed cases on both grid sizes (cold, edited, partly manual, theme-only, near-complete, contradiction, proved-impossible, geometry-only, rebus and theme placement) run on a counted virtual clock, so each trace reproduces exactly on any machine. The 0.4.0 engine reproduced all 46 traces of the frozen 0.3.0 engine: the same fills, the same work, 39 independently verified fills, 64,831 eligible Familiar entries and no invalid fill. Every host check run repeats this comparison. |
| Standard speed and memory | Recorded like for like (same tool, Node 22.23.5 and host, five wall-clock trials per engine, each in a fresh process). The total of the 39 per-case medians went from 35,081 ms on 0.3.0 to 35,149 ms on 0.4.0 (1.002×), peak memory from 451.5 to 456.4 MiB (1.011×) and CPU time from 192.8 to 192.8 s (1.000×). Completion rates are unchanged, and no case is more than 20% slower; among cases of 100 ms or more the largest change was 664 to 720 ms (1.08×). An earlier comparison failed one case because its baseline was recorded with Node 24 and an older measuring tool; re-recorded like for like, 0.3.0 itself measures the same time on that case. The gate was not changed. Evidence: `tests/evidence/0.4.0/`. |
| Advanced fill | Measured separately on the same 46 cases and not gated. On a counted virtual clock both modes completed 39 independently verified fills with no invalid fill, and across the 38 cases both scored, mean answer quality rose from 65.5 to 69.1 and answers scoring below 35 fell from 0.8% to 0.2%. Three wall-clock trials: total time 1.24× Standard, peak memory 1.19× (544 against 456 MiB, mostly the word-quality data), CPU time 1.03×. At the median, Advanced reached its first fill faster on 15 × 15 (0.89×) and slower on 21 × 21 (1.54×). Within the 20-second limit each mode completed one case the other did not. |
| Ratings and phrases | 9 new engine tests: Standard outputs unchanged with Advanced off and no ratings; Excluded never filled; Discouraged used only when the grid needs it; Preferred tried first; typed answers never counted; a warm fill with a Discouraged answer only a repair hint; Advanced refused until its data is loaded; Advanced preferring a real-word square over junk; and phrase scores (PIECEOFCAKE eligible only in Advanced, ONTHEGO at least 90, ICEDTEA at least 45). 44 Java assertions cover ratings, per-puzzle rejections, the Advanced override and project migration on both sizes. |
| Javet V8 (the phone's runtime) | On the real dictionary and the daily 15 × 15 layout, loading the quality data took 142 to 150 ms; the first Advanced fill took 616 to 664 ms against 222 to 236 ms for Standard, with average answer quality 74.4 and lowest 43. With the first Across answer rated Discouraged, the fill used no Discouraged answer. |
| Android (emulator) | [Run 47995165077](https://github.com/to-shreds/CrossStudio/actions/runs/47995165077) installed 0.4.0 over a 0.3.0 build holding a saved project; the 0.3.0 banned words appeared as Excluded ratings and the saved rebus, circles, clues, theme and settings were kept. Switching one puzzle to Advanced loaded the quality data offline and produced a fill the independent checker accepted. Leaving one word out of a puzzle saved it on that puzzle only and left the global ratings file byte for byte unchanged. All earlier authoring, history, file-exchange and PDF checks passed again. |
| Host regressions | 30 engine tests, 40 puzzle-model checks, 32 project/IPUZ checks, 446 state and migration checks, 40 Undo/Redo checks, 44 clue/AI contract checks, 89 history checks and 44 ratings assertions passed, with 75 exporter assertions and 10 independent PUZ import checks. |

These are Linux host and emulator measurements, not phone timings. Word-quality scores are editorial aids, not proof that an answer is familiar or pleasant.

## 0.3.0 verification

The 0.3.0 source uses the recovered native Java application and the same Javet/V8 solver and vocabulary. A compatible phone APK requires the original certificate and a passing install-over test on the exact signed build. ProjectStatus records the current signing and delivery state. [Release status](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/STATUS.md)

### Stable release readback

The stable APK, SHA-256 `4c3049cd7b641b4449cb9217666be9691347c5c8f813c4a00a93c04dcde13206`, installed over an original-key 0.2.0 build on Android 11. The saved title and fixed letter survived. A second cloud machine downloaded all seven private release files, checked the six listed SHA-256 digests, re-opened the manifest of 306 source files and independently inspected the APK signature, alignment, both architectures and frozen offline inputs. It checked the ten native PDF digests and reran physical-cell validation against the Android witness and each of the five release benchmark outputs. [Stable release](https://github.com/to-shreds/CrossStudio/releases/tag/v0.3.0) · [Publication and readback](https://github.com/to-shreds/CrossStudio/actions/runs/47975119256) · [Exact signed install-over](https://github.com/to-shreds/CrossStudio/actions/runs/47973932699) · [Host, native authoring and PDF checks](https://github.com/to-shreds/CrossStudio/actions/runs/47970762343) · [Independent readback](../tests/evidence/0.3.0/stable-readback.json)

### Fresh checks on December 8, 2026

| Area | Observation |
| --- | --- |
| Recovered inputs | All 261 original source files reproduced the recorded 2,592,258-byte ZIP. The bundle, dictionary, familiarity assets, exclusions and catalog matched their recorded hashes. An Actions runner independently re-downloaded the private source release and verified its SHA-256. |
| Production packaging | Independent APK inspection found versionCode 3, both ARM64 and x86_64 libraries, 16 KiB ZIP alignment, license notices and seven exact frozen inputs. The strict release verifier rejected the unsigned APK. |
| Host regressions | 21 engine tests, 40 puzzle-model checks, 32 project/IPUZ checks, 446 state and migration checks, 40 Undo/Redo checks, 44 clue/AI contract checks and 89 history checks passed. Host submission checks covered 75 assertions and 10 independent PUZ import assertions. |
| Android upgrade | Android 11 API 30 x86_64 installed the recovered 0.2.0 test package, saved a fixed letter and upgraded it in place to 0.3.0. A seeded rebus, circle, retained clue, theme, contact and puzzle settings survived. The test package uses its own ID and signing certificate. |
| Offline phone controls | Native keyboard/navigation, clue workshop, gallery size and word-count filters, theme workshop and submission desk opened. A pinned named checkpoint restored the prior puzzle after an edit and restart. Restoring its pre-restore copy recovered the intervening edit. |
| Native PDFs | Android generated 10 stress PDFs spanning 71 pages on the software emulator. PyMuPDF and puzpy checked page dimensions, clipping, all original editor clues, PDF contact information, rebus expansion and answer alignment. Poppler rendered them independently. The numbered grid, circles, rebus legend and double-spaced clue/answer page were visually inspected. GitHub Actions independently reran the checks on its hardware-accelerated emulator. |
| Clue references and optional AI | The public sample ALABAMA returned 201 clues, including 25 NYT records. This response ended in 2022. The managed gateway reported ready and rejected an unauthenticated synthetic theme request with HTTP 401. The central router reported routing-v1. All 20 Project Manager production source identifiers matched its saved manifest, including the CrossStudio provider row. The backend and manager suites passed 36, 38 and 2 tests with synthetic responses. |
| Real document exchange and save failures | On Android 11, the real system file picker re-imported the exported project with its fixed cells and clues. The content-provider tests independently round-tripped all 225 IPUZ solution cells, recovered a noncurrent puzzle with only its AtomicFile backup, and preserved the last good draft during a forced write failure. Retrying saved the pending edit. |
| Rapid offline edits | A separately implemented host checker read the actual edited Android project and verified all 78 answers, fixed tokens, crossings, vocabulary membership and uniqueness. The elapsed 2.15 seconds included UI automation and observing the screen. |
| Production signer and upgrade | An original-signed build of the recovered 0.2.0 source saved a project and fixed letter. The production 0.3.0 APK installed over it and retained both. GitHub and an independent download matched the original certificate, signed APK digest, assets and ABIs. |
| Historical signer | The actual signed 0.1.0 APK reconstructed from 13 original parts installed on Android 11. The installed base APK matched the original SHA-256. The certificate and package ID were independently inspected. The hosted archive was also re-downloaded and checked. |

Detailed evidence, source identities and the dated native renderings are preserved in Git. Public lookup and synthetic services checks used no unpublished puzzle data. [Evidence](../tests/evidence/0.3.0/) · [Hosted Android and host checks](https://github.com/to-shreds/CrossStudio/actions/runs/47960736508) · [Exact original APK recovery](https://github.com/to-shreds/ProjectStatus/actions/runs/47961400639)

Run 47969259796 passed all twelve Android authoring scenarios and the host suite. The emulator used software rendering with KVM CPU acceleration. Its mixed activity sample recorded a 65 ms median frame and 150 ms p95 across 71 frames, with 134,150 KiB total PSS. Those observations include activity transitions. In a separate run, the same 24 navigation keys on the same saved puzzle generated 25 frames on each build. Median frame time was 8 ms on both versions and p95 was 14 ms on 0.2.0 and 12 ms on 0.3.0. All twelve functional scenarios passed again. [Paired navigation evidence](../tests/evidence/0.3.0/android/paired-navigation.json) · [Android job](https://github.com/to-shreds/CrossStudio/actions/runs/47970762343). [Android acceptance](https://github.com/to-shreds/CrossStudio/actions/runs/47969259796) · [Independent Android witness](../tests/evidence/0.3.0/android/offline-authoring.json) · [Original-key upgrade](https://github.com/to-shreds/CrossStudio/actions/runs/47968960713)

### Solver measurements

Five fresh Linux host trials used the pinned Familiar vocabulary (64,831 eligible entries), seed 2, the same 15 × 15 and 21 × 21 fixtures and the production engine. The independent checker extracted physical cells and entries, enforced fixed tokens, membership and distinctness, and checked placement and revealer position. Each trial checked 17 complete witnesses, including 6 repeated catalog/fixture references and 11 new search results. A separate native Javet harness interrupted obsolete work and verified a new revision on both sizes.

| Host case | 15 × 15 median / p95 | 21 × 21 median / p95 |
| --- | ---: | ---: |
| Ordinary first fill, cold | 251 / 310 ms | 1,688 / 1,809 ms |
| New fixed answer, previous ordinary fill available | 14 / 15 ms | 1,876 / 2,184 ms |
| Cold rebus | 262 / 394 ms | 0 of 5 completed within the 20-second budget |
| Rebus edit with previous ordinary fill | 5 / 6 ms | 5 / 6 ms |
| Required answers and center revealer, first verified placement | 14 / 16 ms | 3,708 / 3,846 ms |

All other listed cases completed in 5 of 5 runs. Timings include the engine's witness validation. The external checker runs afterward. Peak process RSS ranged from 246.8 to 248.8 MiB in the ordinary suite and 311.4 to 315.3 MiB in the rebus/theme suite. The JSON contains individual measurements, CPU time and dictionary loading. No comparative human editorial assessment or physical-phone timing was performed. [Machine-readable results](../tests/evidence/0.3.0/host-performance.json)

### Standard performance against the recovered release

Six counterbalanced pairs of fresh processes ran the same four cases against the 0.2.0 and 0.3.0 source trees. Both versions completed all 24 cases assigned to them. A separate checker verified all 48 fills. The two archives built the same engine and loaded byte-identical vocabulary inputs. Median peak process memory was 247.4 MiB for the original and 247.5 MiB for 0.3.0. Median process CPU time was 5.70 and 5.71 seconds, respectively, for all four cases. First witnesses can vary when bounded engine slices end at different times.

| First verified fill | 0.2.0 median / p95 | 0.3.0 median / p95 |
| --- | ---: | ---: |
| Fresh 15 × 15 | 219 / 346 ms | 245 / 288 ms |
| Edited 15 × 15 with a previous fill | 12.5 / 18 ms | 13 / 15 ms |
| Fresh 21 × 21 | 1,690.5 / 1,986 ms | 1,720.5 / 1,798 ms |
| Edited 21 × 21 with a previous fill | 1,850 / 1,943 ms | 1,822.5 / 2,030 ms |

For reproduction, check out both commits given in the results. Run their own engine/build.mjs and tooling/prepare_assets.py, use the 0.3.0 engine/tools/standard-benchmark.mjs driver in each tree and alternate the order of the two releases across six pairs. For every case, pass its saved solution and the corresponding cold or edited fixture cells to the 0.3.0 engine/tools/verify-phase2.mjs --device-witness checker. The results include per-case timings, CPU, peak memory and the digest of each accepted witness. [Paired measurements](../tests/evidence/0.3.0/standard-version-comparison.json)

### Reproduction and delivery

The automated release workflow was exercised again from main. The first runner passed host regressions, five benchmark trials, Android authoring and PDFs and uploaded its evidence. A fresh runner retrieved it, signed with the original certificate, completed the install-over, published a private candidate and re-downloaded every file to verify its checksum. The stable download continues to point to the already verified v0.3.0 APK. [End-to-end workflow](https://github.com/to-shreds/CrossStudio/actions/runs/47975179999) · [Recorded run and asset identities](../tests/evidence/0.3.0/cloud/release-workflow.json)

Run the following in a fresh Linux checkout with Java 21, Python 3 and Node 24.22.3. The host script installs the pinned project dependencies. The Android workflow installs Poppler and its pinned Python PDF readers and uses an Android 11 emulator.

```sh
python3 tooling/verify_recovery.py
bash tooling/check_host.sh
python3 tooling/benchmark_suite.py
./build.sh --unsigned
```

GitHub Actions runs host and Android checks on pull requests. Manual checks on main can preserve the exact source ZIP, native PDF samples, tests, screenshots, benchmarks and checksums as a private release and verify the served bytes. The separate signed workflow verifies application ID, versionCode, both native ABIs, packaged assets and the historical certificate, then runs a production upgrade before publishing an installable candidate. Use the exact candidate checksum in its release. [Cloud instructions](../tooling/README.md)

Historical 0.2.0 measurements and acceptance notes are preserved with their original scope. The 0.2.0 APK checksum in RECOVERY.md is a previous record. The current session reproduced its source archive and used that source for the upgrade tests. Owner-authenticated AI generation and a physical-phone run remain untested. The production upgrade used the recovered 0.2.0 source rebuilt with its original key. [Historical 0.2.0 report](history/VERIFICATION-0.2.0.md) · [Recovery record](../RECOVERY.md)
