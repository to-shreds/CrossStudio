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
- The tables are built at the first segmentation, not at model creation, so a session that never uses Advanced or Curated never builds them. Memory: about 2 MB for the main table (131,072 entries of 16 bytes), 0.2 MB for the bit sets, small scratch arrays.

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
