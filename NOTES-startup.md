# STARTUP helper notes (wave 2)

Worktree `/home/user/wt/startup`, branch `wt/startup`. Assignment: `wip-1.1/briefs/25-startup.md`.
Scratch (outside the repository): `/home/user/work/startup-scratch/` (the base bundle, profiles, outputs in `out/`).

Started: Wed Dec 9 17:40:57 UTC 2026, from commit 72b31b0.

## Setup

- Node 24.22.3. `node engine/build.mjs` on the unchanged source gave the base bundle, kept as `/home/user/work/startup-scratch/base-engine.js` (sha256 12601bf523bc...).
- `engine/tools/start-cost.mjs` (new): one sample is a new Node process that loads the bundle, calls `loadDictionary` with all data files and no vocabulary setting (as `bench.mjs` does), then times the first `start` and the first `step` on the thread CPU clock. Layout `open-15-2`, both requirements, Quick, default exclusions banned.

## Where the time goes (base bundle)

`node --cpu-prof engine/tools/start-cost.mjs --one --engine base-engine.js --config curated`, self time under `start` (2917 ms with the profiler on): `best` 1417, `curatedAccepts` 166, `analyze` 164, `curatedSet` 119, `qualityOf` 103, `Lexicon.build` 90 (fill2.js, not mine), `score` 81, `reduceStep` 78 and `reduceStepRaw` 70 (policy.js, reached from `curatedAccepts` through `formBase`), `segment` 73, `indexLength` 57, `knownWord` 55, `tokenZipf` 54, `lemmaParts` 43, `profileFor` 37.

## Baseline (base bundle, before any change)

`node engine/tools/start-cost.mjs --engine /home/user/work/startup-scratch/base-engine.js --runs 20 --out out/cost-base.json` (17:46 to 17:55 UTC, load average 1.2 to 2.0), CPU ms of the `start` call, 20 fresh processes per row:

| request | median | min | max |
|---|---|---|---|
| Curated, Advanced, solver 2 | 2594 | 1789 | 3414 |
| Familiar, Advanced, solver 2 | 1009 | 752 | 1299 |
| Clean, Advanced, solver 2 | 1547 | 1205 | 1995 |
| 1.0 request (Familiar, Advanced, no solver) | 884 | 617 | 998 |

`loadDictionary` (not part of the start): median 1181 to 1376 ms. First step: 19 to 28 ms.

## Findings while measuring

1. A Node vm context answers every global name through an interceptor. `Math.pow`, `Math.min`, `Math.imul` and so on in a per-word loop cost several hundred nanoseconds each there, more than the arithmetic. Every tool and test of this repository runs the bundle in a vm context; the app (Javet) does not. So part of the host figure is an effect of the harness. One sample each with `--plain` (bundle run in the process's own context), base bundle: Curated 1899 ms where the vm context gave 2471. The quality model now reads the Math functions once (`const pow = Math.pow` ...), which is the same arithmetic everywhere and removes the effect from its loops.
2. On this shared host one lookup in a large string-keyed Map costs 150 to 450 ns (cache misses; measured with a loop over the word list). After the segmentation was fixed, the count of such lookups per word is what the start costs.

## What changed (by function)

`scripts/data/quality.js` (`createQualityModel`):

- `segment` and its inner `best` are replaced by `split`, `scan`, `best`, `buildTable`, `grow`, `splitParts`, `splitLastPart`. Same rule, same order of additions, same tie-break. A piece of the word is a number in base 27 (11 letters fit a double exactly; a token of up to 21 letters is one or two numbers). Tokens of 3+ letters sit in two open-addressing tables of doubles next to their cost `pow(10, -zipf)`; three bit sets (3-letter and 4-letter beginnings of all tokens, exact; one bit per token under a second hash) answer most "is this piece a token" questions without a table read. Pieces from one position are looked up once per word (not once per search state), states are memoized in typed arrays reused between words. No substring is made except for the parts of the answer returned.
- `analyze`: same result object (`zipf`, `kind`, `parts`, `flags`), uses `split`.
- `score`: computes the value with the same branches and arithmetic as `analyze` but without building the parts list or the result object.
- `phraseZipf` replaces `combine(lemma.map(...)) - PHRASE_DISCOUNT` with a loop (same sum order).
- New `score.work` = `{segmentations, probes, states}` counters (probes are table reads).
- The tables are built at the first segmentation, not at model creation, so a session that never uses Advanced or Curated never builds them. Memory: 2.1 MB for the main table (131,072 entries of 16 bytes), 0.26 MB for the table of tokens of 12+ letters, 0.2 MB for the bit sets, small scratch arrays.

`engine/src/adapter.js`:

- `qualityOf`: one `allWords.get` in place of `has` then `get`; counts `qualityComputed`.
- `curatedAccepts`: the last two ways in (the answer's own evidence through `analyze`; being a form of an admitted word through `formBase`) are asked in the other order. Either is enough and neither changes what the other reads (`formBase` only fills policy.js's memo caches), so the result is the same; the form classifier now runs for 28,534 words in a Curated build, not for every word that reaches that point. New helper `curatedStemmed` (the "begins like a removed answer" test with one lookup of the shortest beginning first).
- `curatedSet`: no longer examines the whole source list. It returns an object with `has(word)` (answers kept in a Map, the word must be in the list or the corrections, as before) and `places` (one byte per word of the source list, by position). `loadDictionary` and `loadQuality` reset it exactly as before (`curatedWords=null`; not edited).
- `profileFor` (whole build only): Curated answers are read and kept by position (`places`), so a build examines only words that pass the minimum score and the bans; admitted words are also kept by length in admission order (`p.lists`) with a note whether that order is ascending.
- `indexLength`: `(i/30)|0` in place of `Math.floor(i/30)` (no global lookup per word).
- New module state next to `qualityOf`: `startWork` and an enumerable getter `work` on `profileStats`, so the existing `profileStats` operation reports the counts without an edit to `dispatch`.

Edits outside the functions the brief names (see the end of this file): `buildIndex` (reads `p.lists`), new helper `highestFirst`, one field in the profile object literal, the `work` getter.

## Stage 1 verification (bundle sha256 f99a1732c208...)

- `node engine/tools/quality-identity.mjs --a base-engine.js --b engine/dist/crossword-engine.js --qa base-quality.js --qb scripts/data/quality.js --random 20000`: `wordQuality` (value and flags) of 183,934 words (183,720 of the list, 214 corrections): 0 different, sha256 00a6761a295060da on both. Lists: Curated 97,180, Familiar 65,042, Clean 120,478, Curated at minimum score 0 137,266, membership of all 183,934 words: 0 different each. The three profiles audit as equal to the plain build (`eligible:true, index:true`). Model alone: `analyze` and three scores for 284,875 strings, shipped tokens and a token model with gaps (13,548 NaN values): 0 different. Output: `out/identity-3.txt`. An earlier run on the same segmentation code with 200,000 made-up strings (429,475 strings in all, 207,372 segmented, 32,175 NaN): 0 different (`out/identity-2.txt`).
- `node --test --test-isolation=none engine/tests/startup.test.mjs engine/tests/curated.test.mjs engine/tests/advanced.test.mjs engine/tests/engine.test.mjs engine/tests/policy.test.mjs`: 42 of 42 pass.

## Identical searches (stage 1 bundle f99a1732c208 against the base bundle 12601bf523bc)

`node engine/tools/fill2-identity.mjs --a base-engine.js --b new-engine-stage1.js --out out/fill2-identity.json` (default allowance 3000 virtual ms, the whole list, 18:11:40 to 18:28:40 UTC): `30 requests, 0 different. A 12601bf523bc B f99a1732c208`, exit 0. Every request reports "same": the three lists, 15 x 15 and 21 x 21, locked, typed, edited and required cases, all four policy mixes. Output: `out/fill2-identity.txt`.

## Engine tests and frozen traces (bundle f99a1732c208, commit 066a291 source)

- `node --test --test-isolation=none engine/tests/*.test.mjs` (18:28:53 to 18:37:51 UTC): tests 138, pass 138, fail 0 (the 134 that existed and the 4 of `startup.test.mjs`), 537 s. Output: `out/engine-tests.txt`. `engine/tests/curated.test.mjs` and `engine/tests/contract.test.mjs` are not edited.
- `python3 tooling/fill_baseline.py traces tests/evidence/0.4.0/baseline/standard-0.3.0-summary.json --out out/standard-traces.json`: `"passed": true, "failures": [], "cases": 46, "eligibleEntries": 64831, "verifiedFills": 39`, candidate engine f99a1732c208.

## New test: `engine/tests/startup.test.mjs` (4 tests)

- Three tests, one per list (Curated, Familiar, Clean, each with Advanced scoring, solver 2, fresh engine): after the first `start` the `work` counts of `profileStats` are within bounds: one word value per eligible word exactly; Curated examines no more than the words that pass the score and the bans (plus the corrections) and less than 80% of the source list; bounds on segmentations, table reads, search states and form-classifier calls about a third to a half above the measured counts; a second `start` (solver 2, then a 1.0 request) under the same settings changes no count.
- One test compares the fast model with a plain copy of the old rule (kept in the test file as the specification) on 39,344 inputs: every 12th word of the list, all corrections, all words of 16+ letters, 4,000 made-up strings, odd inputs, each with the shipped tokens and with a token model that lacks six short words (the NaN path). Values compared with `Object.is`.
- Measured counts (a fresh engine, the layout `open-15-2`): Curated: values 97,180, examined 120,478, form-classifier calls 28,534, segmentations 73,943, table reads 594,861, states 597,841. Familiar: values 65,042, segmentations 29,985, table reads 271,999, states 267,473. Clean: values 120,478, segmentations 61,474, table reads 500,830, states 502,463.
- Teeth, shown by a run: with the three bit-set checks deleted from the built bundle (the source untouched, the bundle rebuilt afterwards and back at f99a1732c208), the three cold-start tests fail (`Curated probes: 1605106 is over the bound of 900000`, `Familiar probes: 740523 is over the bound of 410000`, Clean likewise) and the value test still passes, as it should: the bit sets change the work, not the values. Not shown by a run: the bound on words examined (the eager Curated set of the base examined all 183,934 words; the bound is the 120,478 that pass). On the base bundle `profileStats` has no `work`, so the first assertion fails there.

## Start time before and after (the figures for the report)

`node engine/tools/start-cost.mjs --engine base-engine.js --compare new-engine-stage1.js --runs 20 --out out/cost-compare.json` (18:43:11 to 18:50:26 UTC; load average 7.3 to 9.7, other helpers and a benchmark were running). One sample is a fresh Node process; the two bundles are sampled in turn. CPU ms of the first `start` (thread CPU clock), median of 20 (min to max):

| request | before (base 12601bf523bc) | after (f99a1732c208) |
|---|---|---|
| Curated, Advanced, solver 2 | 2289 (1946 to 2879) | 906 (660 to 1158) |
| Familiar, Advanced, solver 2 | 879 (667 to 1261) | 398 (328 to 528) |
| Clean, Advanced, solver 2 | 1419 (1122 to 1858) | 604 (473 to 777) |
| 1.0 request (Familiar, Advanced, both requirements, no `"solver":2`) | 721 (573 to 937) | 257 (209 to 363) |

`loadDictionary` (before the start, not part of it): median 1064 to 1120 before, 989 to 1084 after. First `step`: 16 to 27 before, 17 to 32 after. Output: `out/cost-compare.txt`.

The base alone, earlier and on a quieter machine (17:46 to 17:55, load 1.2 to 2.0), gave medians 2594, 1009, 1547, 884 (table above), so the machine state moves these figures by 10 to 20 percent. Single samples of the final code taken at 18:05 (load about 2 to 3; before the table was halved in size, same counts): Curated 698, Familiar 452, Clean 759, 1.0 request 222.

In the runtime the phone uses (Javet V8 6.0.4, on this host; scratch harness `/home/user/work/startup-scratch/javet/ColdStart.java`, thread CPU, one or two samples each, not a median): Curated 2050 and 2126 before, 733 and 714 after; Familiar 681 before, 387 after; Clean 1131 before, 378 after; 1.0 request 607 before, 257 after. `tooling/V8AdvancedSmoke` and `tooling/V8EngineSmoke` pass on the new bundle (compiled into the scratch directory).

Where the rest goes (one profiled Curated start of the final code, profiler on, 965 ms; inclusive, the parts overlap a little): `profileFor` 546, of which `curatedAccepts` 446 (the form classifier `formBase` in policy.js 130, the one-time `buildTable` 63); `buildIndex` 364, of which `qualityOf` 227; `lexiconForProfile` 182, of which `Fill2.Lexicon` 143 (fill2.js and fillrun.js, not mine). The solver 2 Familiar start costs 141 ms more than the 1.0 Familiar start (medians 398 and 257).

## The 0.8 s mark, and the proposal the brief asks for

Curated is at a median of 906 ms under the load of the comparison run (min 660) and at about 700 to 740 in single samples on a quieter machine and under Javet. That is around the mark, not safely under it, so here is the proposal. Nothing of it is built.

A precomputed table of word values, as a data asset:

- Content: one byte per word of the engine's word list, in the order `loadDictionary` and `loadQuality` produce (the source list in file order, then the corrections the list omits): the Advanced value (0 to 100) times two, plus one bit "Curated admits it". On the shipped data: 183,934 words, 183,934 bytes, 158 distinct byte values; 133,627 bytes with gzip -9; as base64 text 245,248 characters (162,252 with gzip). Measured with `/home/user/work/startup-scratch/table-size.mjs`.
- Pinning: a header with the SHA-256 of every input the values follow from (`wordlist.txt`, `score-corrections.txt`, `quality-tokens.txt`, `phrase-lemmas.txt`, `familiar-tokens.txt`, `familiar-exceptions.txt`, `curated-rules.txt`, `repeat-rules.txt`, because Curated follows forms) and of the rule sources. A generator under `engine/tools/` writes the table from the engine's own `wordQuality` and `eligibility` replies (the dump `quality-identity.mjs` already makes), and a host test regenerates it and compares byte for byte, so the asset can never differ from what the engine computes. The asset joins the list of pinned APK inputs.
- Use: an optional argument of `loadQuality`. The engine accepts it only when its recorded counts and input fingerprint match what was loaded, and computes as now otherwise (another dictionary, changed inputs). With it a profile build reads the Curated answer and the value by position.
- What it would save: in the profiled run above the Curated examination and the word values are about two thirds of the start. What stays is the index, the 1.1 lexicon and the Map of eligible words. Not measured.

Cheaper steps that need no asset, not taken:

- Build the token table when the quality model is created (in `loadQuality`), not at the first segmentation: moves a one-time cost (63 ms in the profiled run, less without the profiler) out of the first `start` into the load. It shifts work, it does not remove it.
- `Fill2.Lexicon` and the runner construction are now about a fifth of a solver 2 start (SOLVER2's files).
- Giving every word a position once and keeping answers, values and membership in arrays by position (instead of Maps keyed by the word) would remove most remaining lookups; it reaches into `useProfile`, `buildIndex` and fillrun.js's `lexiconForProfile`.

## Edits outside the functions the brief names (all in `engine/src/adapter.js`)

- `buildIndex` (three lines): uses the per-length lists of a whole build (`p.lists`) in place of filtering the whole dictionary through the profile, and clears them.
- New helper `highestFirst` (called by `buildIndex`), new helper `curatedStemmed` (called by `curatedAccepts`).
- New module state `startWork`, and an enumerable getter `work` defined on the existing `profileStats` object, so the `profileStats` operation returns `work` without an edit to `dispatch`. `engine/API.md` (not edited) lists the fields of `profileStats` and does not name `work`.
- Not edited: `loadDictionary`, `loadQuality`, `useProfile`, `auditProfile`, `dispatch`, `parseCuratedRules`, `fill2.js`, `fillrun.js`, `policy.js`, `required.js`, any existing test, `HANDOFF.md`, `wip-1.1/`.

New files: `engine/tools/start-cost.mjs`, `engine/tools/quality-identity.mjs`, `engine/tests/startup.test.mjs`, this notes file.

## What other work must match

- `curatedSet()` returns `{places, has(word)}`, not a `Set`. Only `profileFor` and `auditProfile` call it, and both use `has`. Code that needs the whole Curated list must ask word by word.
- `curatedAccepts` asks the answer's own evidence before the form classifier. A change to the Curated rule (CLASSIFIER) keeps working in either order as long as the two tests stay independent.
- `qualityModel.work` and `profileStats.work` are new. `segment` inside the quality model is gone; `analyze`, `tokenZipf`, `isLemma`, `lemmaParts`, `modelCounts` are unchanged.
- A profile has a new field `lists` (non-null between a whole build and its index build).
- Host benchmarks run the bundle in a Node vm context, where every `Math.x` in a loop costs several hundred nanoseconds; the app does not pay that. A comparison of two search variants that differ in how often they name a global is skewed on the host.

## Not verified

- Nothing was measured on a phone. All figures are host figures (Node 24.22.3 vm context, and a few Javet samples).
- `bash tooling/cloud_session.sh check` was not run (wave 2 rule). Also not run: `bash tooling/cloud_session.sh compile`, `python3 tests/run_java.py`, `EngineFlowCheck`, `bash tooling/ui_shots.sh` (no Java file, request shape or screen changed), the four other Javet harnesses, the benchmarks (`phase2-benchmark`, `standard-benchmark`, `verify-phase2`), the export checks.
- The start when `loadDictionary` itself is given the vocabulary settings (the app does that when a fill is asked for while the engine starts) was not timed; the profile is then built inside the load by the same functions.
- Memory was not measured. From the array sizes: the token tables are 2.1 MB and 0.26 MB, the bit sets 0.2 MB, `places` one byte per source word; the Set of all Curated words that the old `curatedSet` built is no longer made.
- Of the new bounds, only the one on table reads was shown to fail by a run; see the test section.
- ProjectStatus and `HANDOFF.md` were not updated (the coordinator does that after integration).

## Report (the same facts as the final message)

1. Done, by file: `scripts/data/quality.js` (fast segmentation, `score` without allocation, counters), `engine/src/adapter.js` (`qualityOf`, `curatedAccepts`, `curatedStemmed`, `curatedSet`, `profileFor`, `indexLength`, `buildIndex`, `highestFirst`, `startWork`), `engine/tests/startup.test.mjs` (4 tests), `engine/tools/start-cost.mjs`, `engine/tools/quality-identity.mjs`.
2. Verified: identical word values and lists (`quality-identity.mjs`, 0 different), identical searches (`fill2-identity.mjs`, 30 requests, 0 different), engine tests 138 of 138, frozen traces 46 cases passed, two Javet harnesses. Start times in the table above.
3. Not done: the precomputed table (proposed only). Curated is around the 0.8 s mark, not safely under it on a busy machine.
4. Edits outside the named functions: listed above.
5. To confirm: the edit to `buildIndex`; `curatedSet` returning a lazy object; `work` in `profileStats` (and a line for it in `engine/API.md`); whether to take the precomputed table or the cheaper steps.
6. Last commit: see `git log` (the commits after 066a291 change only this file and `start-cost.mjs`; the engine source and the bundle f99a1732c208 that every check ran on are those of 066a291). `bash tooling/cloud_session.sh check` was not run.
