# 1.1.0 release benchmark: plan, declared before the runs

Committed 2026-12-09 at 20:09 UTC (commit f5aa71c), before any run below started. The runs, the sets, the seeds and the way the results are judged are fixed here. A run is added or dropped only with a dated note at the end of this file that says why, and every run that was started is reported, whatever it shows.

## Engines

- **E0**: the published 1.0.0 engine, built from tag v1.0.0 (commit c979d6e41ad8bcce90463374fcb361b77c16d8f5) with `node engine/build.mjs`. Bundle SHA-256 `85991fc9166b3c50dfc2827d7284da816f34dfda807c71ff642463ab57fcba20`, the value recorded in `../README.md`.
- **E1**: the 1.1.0 release engine, built from the release commit. Its SHA-256 is recorded with the results. A run made with any other 1.1 bundle is discarded and run again, so every E1 number comes from the engine that ships.

E1 requests carry `"solver":2` (the 1.1 request the app sends when a requirement is on), except in run E, where the app itself sends the 1.0 request shape.

## Host, tools and clock

- Claude cloud session host, Node 24.22.3, four cores. Never a phone measurement.
- The runner is `engine/tools/bench.mjs` of commit b4a0a44 for every run of both engines (a separate checkout, so later edits cannot change a run halfway). Both engines read the same data files: the files 1.0.0 reads are unchanged since v1.0.0 (`git diff --stat v1.0.0 -- data/` lists only the new `curated-rules.txt`, `repeat-rules.txt` and `CURATED_NOTICE.md`).
- `--clock cpu`: each engine's clock is the CPU time of the thread that runs it, so an allowance buys the same amount of computing however busy the shared host is, and both engines are held to it identically. The times reported are therefore CPU milliseconds on this host, not seconds on a phone.
- Every run is split into shards that run as separate processes; a shard's results do not depend on which other shards run beside it.

## Judging

Every result file is judged by `engine/tools/bench-evaluate.mjs` of the release commit, with the E1 bundle as the reference dictionary (eligibility, repeated-word families and word quality). It rereads each recorded grid itself: structure and locked letters, every answer in the run's vocabulary profile, all 26 letters, and the 1.1 repeated-word classifier applied to both engines' fills alike. An engine's own claim that a fill qualifies is never counted. An "impossible" report counts as proven only when the evaluator's separate plain search confirms it; one it refutes is a failure of that engine.

"Filled" is a checked complete fill. "Both" (the joint rate) is a checked fill with all 26 letters and no strict repeat. Rates are over all attempted runs, so a layout without a fill counts against the engine.

## Runs

Sets: `fixtures/bench-1.1/catalog.json` (the whole gallery: 162 daily 15 x 15 and 126 Sunday 21 x 21 layouts, cold empty grids), `heldout.json` (52 layouts, 36 daily and 16 Sunday, never used for tuning) and `constrained.json` (54 cases: locked answers, a conflict, typed and edited fills, required words).

| Run | What it answers | Configuration | Engines | Sets | Seeds |
|---|---|---|---|---|---|
| A | Like for like: same words, same allowance | `default-familiar`: Familiar, Advanced, pangram Require, repeats Require, Quick, 15 s per 15 x 15 and 40 s per 21 x 21 (the 1.0.0 app default) | E0, E1 | catalog, heldout | 1, 2 |
| B | The 1.1 vocabulary at the same allowance | `default-curated`: as A with Curated words | E1 | catalog, heldout | 1, 2 |
| C | Clean words (the setting Jon uses) | `default-clean`: as A with Clean words | E0, E1 | catalog | 1 |
| D | Each release out of the box | the 1.1.0 app default: Curated, Advanced, both Require, Balanced, 30 s on both sizes (`balanced-curated`); compared with A on E0, the 1.0.0 app default | E1 | catalog | 1 |
| E | Requirements off, first fill only | `advanced-nopolicy-familiar` (E0, E1) and `standard-nopolicy-familiar` (E1); the 1.0 request shape, which 1.1 keeps for these settings | E0, E1 | catalog daily layouts | 1 |
| F | Constrained starts | `default-familiar` (E0, E1) and `default-curated` (E1); required-word cases are recorded as unsupported for E0, which has no such feature | E0, E1 | constrained | 1 |
| G | Optional Deep, separately | 300 s per 21 x 21: E0 at its strongest setting (`deep-familiar`, Best quality), E1 with the 1.1 Deep setting (intensity `deep`) with Familiar and with Curated words | E0, E1 | heldout Sunday layouts (16) | 1 |

Not part of this benchmark: Sunday layouts with requirements off (run E keeps the request that 1.0 already measured, and the frozen fixed-seed traces show the 1.1 engine answers it exactly as before), Standard ordering with requirements on, and anything on a phone or emulator.

## Targets

From `docs/PLAN-1.1.md`, on the whole gallery (catalog), cold empty grids, at the 1.0 allowance (Quick, 15 s and 40 s):

- daily complete fill at least 95%;
- daily joint rate (all 26 letters and no strict repeat) at least 85%;
- Sunday complete fill at least 90%;
- Sunday joint rate: target set here, from the 1.0.0 baseline (0 of 126 layouts in `../baseline/`) and the development samples (about 75%): at least 80%.

The targets are judged on run B (Curated words, the 1.1 fresh-install default) and, separately, on run A (Familiar words, the 1.0 default), both seeds, and both results are reported. Run D is reported as what the shipped default gives; it is not used to claim a target, because its allowance differs. The held-out set is reported beside the catalog as the check against tuning to the gallery. Deep (run G) is never used to claim a default-speed target.

## Also reported

Per run and per size: runs, filled, pangrams, fills without a strict repeat, joint, invalid fills (expected 0), "impossible" reports with how many the evaluator confirmed or refuted, median and 95th-percentile time to the first fill, median time to a fill meeting both, mean word quality, weak answers per fill, answers outside Curated per fill, peak memory, the largest single step (the longest the engine holds the worker between two progress reports) and CPU time. Layouts that neither engine fills, layouts proven to have no fill in a profile, and a few individual fills are named and read, not only averaged.

## Notes added during the runs

- 2026-12-10, 00:18 UTC: the cloud container restarted at about 00:15 UTC while four shards of run B, seed 2 (`B-e1-catalog-curated-s2-1` to `-4`) were running. No shard had finished, so all four were started again from the beginning with the same command; their partial files were set aside and are not judged. No other run was affected: every other shard had either finished before the restart or had not started.
