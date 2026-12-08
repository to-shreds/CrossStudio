# CrossStudio verification

## 1.0 checks · December 8, 2026

1.0 makes Advanced fill with the pangram and repeated-word requirements the default, and adds search intensity, Improve and Alternative fills, the 288-layout gallery, new layouts built around a theme, Puzzle quality, All clues, Submission preview, Test solve and vocabulary tracking. Host measurements come from a 4-core cloud session host with Node 24.22.3; the requirement benchmarks ran three configurations at a time, so absolute times are host times under load, not phone times. Every configuration used the same layouts, seeds and host. The files are in [tests/evidence/1.0](../tests/evidence/1.0/).

| Area | Observation |
| --- | --- |
| Standard identity | The 1.0 engine reproduces all 46 frozen fixed-seed Standard traces exactly, with the same 64,831 eligible entries and 39 independently verified fills, and every host check repeats the comparison. One drift was found and fixed during 1.0: the theme search read the clock once more than 0.4 did, which moved one virtual-clock theme trace by one tick. [Trace check](../tests/evidence/1.0/standard-traces-result.json) |
| Engine tests | 54 engine tests pass. New ones cover repeated-word families on the shipped data with false-positive controls (SET with ASSET is not a repeat), Require finding the fill without a repeat and proving none exists when every fill repeats, typed and allowed repeats, pangram proofs versus timeouts, rebus letter counting, the unchanged 0.4.1 path without a policy, Improve within a selected region, distinct checked alternatives, the stateless quality review, and the theme layout builder (below). |
| App model | OnePointZeroTest (6,960 assertions on the 288-layout catalog): publisher rules shared by the gallery and submission desk, filters and stable ordering, test-solve isolation, vocabulary counting once per saved puzzle (typed and theme answers never counted) with opt-out, persistence and clearing, and 1.0 project fields surviving save and reload. FillSettingsTest (58) covers the new defaults, a saved 0.4.1 Standard choice and per-puzzle overrides; PolicyTextTest (8) the requirement wording. RepairTest (726) and the earlier suites pass unchanged. |
| Catalog | 288 layouts (162 at 15 × 15, 126 at 21 × 21), each with checked geometry. With the app defaults (Familiar words, Advanced, both requirements, Quick) and 15 s per 15 × 15 or 40 s per 21 × 21 layout, 97 of 162 daily layouts produced a checked fill (26 also met both requirements) and 10 of 126 Sunday layouts did. Those 107 fills are the gallery's starter fills; the rest are marked as needing a fill search. Every starter fill is rechecked independently by `engine/tools/verify-phase2.mjs`. [Fill evidence](../fixtures/catalog-1.0/fill-evidence.json) |
| Android (emulator) | The pull request's CrossStudio checks and the release run's tests (720 × 1280, 320 dpi, network off for the 1.0 screens): the layout gallery listed 162 daily and 126 Sunday layouts and its word-count, reset and starter filters narrowed and restored the list; a starter layout opened as a new puzzle with a checked fill; Puzzle quality listed the requirements; a clue typed in All clues was saved to the same project clues; Submission preview showed read-only solver and editor views; Test solve typed, checked and revealed letters without changing the construction; Improve fill ran from the checked fill and changed nothing without approval; the theme workshop offered new layouts with a search-time choice. The earlier checks still pass: repair without interruption, protection, history, PDFs, IPUZ and project exchange, save failure recovery, Always Standard here, and leaving a word out of one puzzle. Moving through the same saved puzzle with 24 arrow keys gave these frame times (p50 / p95 / p99) and total PSS across three emulator runs: 9 / 23 / 40 ms and 156 MB on 0.4.1 against 10 / 18 / 24 ms and 172 MB on 1.0 (commit 743aa3b); 9 / 17 / 32 ms and 156 MB against 8 / 13 / 22 ms and 171 MB (commit e264f1c); and 7 / 14 / 18 ms and 155 MB against 7 / 16 / 22 ms and 183 MB in the [release run](https://github.com/to-shreds/CrossStudio/actions/runs/48177424563). Navigation is as responsive as 0.4.1 within run-to-run noise; 1.0 uses about 10 to 18% more memory on the emulator. The release run's QA pass recorded 28 checks. |
| Upgrade from 0.4.1 | The QA path builds 0.4.1 from its release commit, seeds deep authored state (fixed rebus, circles, a retained clue draft, theme, author details, Always Standard here, left-out words) and installs 1.0 over it: every field survives, no locks or 1.0 overrides are invented, the global ratings are kept, and Settings shows Advanced with both requirements as the new defaults while that puzzle keeps Always Standard. The signed release candidate installs over the published 0.4.1 APK (SHA-256 c2f3317992f96ef9528551cd3c904dd8816beb2972fa7af11f27b3696fdaecdd) after seeding, through 0.4.1's own screens, a renamed project with a fixed letter, a circled OWL rebus, a draft clue, Always Standard here, a pinned named checkpoint and a second project; it compares the project's real export before and after, checks Undo and a restart, then uninstalls and checks a clean install. In the [release run](https://github.com/to-shreds/CrossStudio/actions/runs/48177424563) all 4 signed-upgrade checks passed: both projects and the pinned checkpoint survived with an identical export, Advanced became the default while that puzzle kept Always Standard, Undo and a restart left the project unchanged, and a clean install opened with the 1.0 defaults. The published APK is signed by the original key (SHA-256 00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90), versionCode 6, versionName 1.0.0, arm64-v8a and x86_64. |

### Default fill compared with the 0.4.1 Standard path

Standard means Standard scoring with no requirements, which is what 0.4.1 did and what Legacy / fast restores; it is measured as the app runs it, with 10 s of optimizing after the first fill. The other rows are the 1.0 default (Advanced scoring, pangram and repeated words required) at each intensity's default allowance. A fill "meets both" when it contains all 26 letters and no clear repeated word. CPU is the mean per run over the whole allowance; peak RSS is for the whole benchmark process, including the dictionary.

| 15 × 15: 10 layouts × 3 seeds (Best: 2 seeds) | Meets both | First fill, median / p95 | First fill meeting both, median / p95 | CPU per run | Peak RSS |
| --- | --- | --- | --- | --- | --- |
| Standard (0.4.1 path) | 0 of 30 | 1.7 s / 14.3 s | none | 9.9 s | 750 MiB |
| Quick, 20 s | 9 of 30 | 2.2 s / 37.5 s | 4.3 s / 15.9 s | 18.1 s | 653 MiB |
| Balanced, 30 s (default) | 10 of 30 | 2.1 s / 37.4 s | 4.4 s / 29.8 s | 27.5 s | 675 MiB |
| Best quality, 60 s | 8 of 20 | 1.9 s / 37.6 s | 8.1 s / 37.3 s | 59.3 s | 657 MiB |

| 21 × 21: 2 layouts × 3 seeds (Best: 2 seeds) | Meets both | First fill, median / p95 | First fill meeting both, median / p95 | CPU per run | Peak RSS |
| --- | --- | --- | --- | --- | --- |
| Standard (0.4.1 path) | 0 of 6 | 1.4 s / 3.0 s | none | 11.9 s | 617 MiB |
| Quick, 20 s | 0 of 6 | 2.3 s / 3.6 s | none | 21.8 s | 631 MiB |
| Balanced, 30 s (default) | 2 of 6 | 2.3 s / 3.5 s | 17.7 s / 17.8 s | 31.1 s | 634 MiB |
| Best quality, 60 s | 2 of 4 | 2.0 s / 4.0 s | 12.1 s / 13.1 s | 61.9 s | 565 MiB |

Every run produced a checked fill, and in every Advanced run the fill shown never got worse. The 15 × 15 fills that missed the requirements mostly missed both: in Balanced, 17 of the 20 lacked some letters (usually J, Q, X or Z) and 17 had a clear repeat. In the Standard path all 30 lacked some letters and 25 had a clear repeat. So with the Familiar wordlist the requirements are met in about a third of 15 × 15 grids within the default time, and rarely at 21 × 21; the other fills are shown and labeled as provisional while the search continues. The requirements and the longer default searches roughly double to triple the CPU used per fill compared with the 0.4.1 path, which Legacy / fast keeps available.

The Advanced first-fill p95 of about 37 s comes from two layout and seed pairs (original-15-1 seed 2 at 37 s and original-15-5 seed 2 at 59 s), where Standard filled in under 8 s. Advanced scoring with no requirements took the same time on both (37.2 s and 58.1 s), so the delay comes from Advanced candidate ordering, which is unchanged since 0.4.0, rather than from the new requirements. The search runs in its own worker; in the emulator checks, ten rapid letters typed into a stuck grid and a burst of offline edits were all kept and autosaved without any dialog.

### New layouts built around a theme

`engine/tests/generate.test.mjs` checks every generated layout independently: rotational symmetry, one connected region, no answer shorter than three letters, word count within the publisher range, the theme answers exactly in their planned slots (rebus tokens included), and no match with any gallery layout in any rotation or reflection. It also covers Down placement, a bottom-right revealer, rebus squares, the symmetric-pair rule, an infeasible set (reported with the reason and without claiming that no layout exists), an over-long answer, cancellation, the time budget, and a preset search over the whole catalog plus mirrored variations. Every fill is rechecked against the wordlist by the test, not by the engine.

`engine/tools/theme-generator-benchmark.mjs` repeats the app's request for "About 3 minutes" (six new layouts, 15 s per 15 × 15 or 30 s per 21 × 21 fill attempt with the requirements at Quick). Both requirements were on, so "fills" counts checked fills; none of them also met both requirements.

| Theme set | Familiar wordlist (default): layouts built / tries, checked fills, time | Clean wordlist: layouts built / tries, checked fills, time |
| --- | --- | --- |
| 15 × 15: HOTDOGSTAND, COLDCALLING, WARMWELCOME (pair plus middle) | 3 / 160, 2 fills, 39 s | 4 / 87, 3 fills, 39 s |
| 15 × 15: BREADBASKET, BUTTERKNIFE, revealer SANDWICHSHOP at bottom right | 0 / 160, 0 fills, 40 s | 0 / 160, 0 fills, 41 s |
| 15 × 15: SPRINGROLL, SUMMERCAMP, FALLGUY, revealer WINTERCOAT | 6 / 119, 0 fills, 29 s | 4 / 75, 3 fills, 23 s |
| 15 × 15 Down: SHOOTING[STAR], MOVIE[STAR], ROCK[STAR]S, revealer STARSTRUCK at bottom right | 6 / 39, 0 fills, 25 s | 6 / 90, 2 fills, 26 s |
| 21 × 21: SURPRISEPARTIES, BIRTHDAYCANDLES, PARTYANIMAL, revealer CELEBRATE | 6 / 43, 0 fills, 91 s | 4 / 28, 3 fills, 58 s |
| 15 × 15: PEANUTBUTTER, JELLYBEANS, SANDWICH, GRILLEDCHEESES (no two the same length) | 0 / 160, 0 fills, 1 s | 0 / 160, 0 fills, 2 s |
| Fixtures with at least one checked fill | 1 of 6 | 4 of 6 |

The benchmark also checks every built layout and fill without engine code (rotational symmetry, one connected region, no answer under three letters, word count in range, no match with a catalog layout in any rotation or reflection, every answer listed with a score of 50 or more and not excluded, no repeated answer, theme answers in place) and found no problem. What limits success is the fill. With the Familiar wordlist, crossings through real theme letters often have no answer, and the engine reports those layouts unfillable as soon as it starts on them. The Clean list found checked fills for four of the six fixtures, including the Sunday set and the Down rebus set. A 12-letter bottom-right revealer with two 11-letter answers produced no layout that met the shape rules in 160 tries, and four answers of unequal lengths cannot be given separate symmetric rows in a 15 × 15 grid; both are reported as such. No success rate is claimed for arbitrary theme sets. The longest single engine step was 164 ms, so the screen stays responsive and a cancellation takes effect within one step.

### Timeouts and limits

In the host Phase 2 benchmark the constrained 21 × 21 Sunday rebus fixture (`fixtures/phase2/rebus-21.json`) remained unresolved within its 20 s cold allowance, as in earlier versions; its near-complete and edit cases completed in a few milliseconds. These are Linux host and emulator measurements; no phone timings were taken, and no owner-authenticated AI request was made.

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
