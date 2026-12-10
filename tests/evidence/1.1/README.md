# 1.1 fill benchmark evidence

Everything here is a host measurement (Node 24.22.3 in a Claude cloud session, four cores), never a phone timing. A run that ends without a fill ran out of its allowance; it is not proof that a layout cannot be filled.

## baseline/ : the published 1.0.0 engine, reproduced

`base-default-familiar-{0,1,2}.json` are the three shards of one run of `engine/tools/bench.mjs` over all 288 gallery layouts (`fixtures/bench-1.1/catalog.json`, cold empty grids, seed 1) with the engine bundle built from tag v1.0.0 (SHA-256 `85991fc9166b3c50dfc2827d7284da816f34dfda807c71ff642463ab57fcba20`) and the 1.0.0 app default: Familiar words, Advanced scoring, pangram Require, repeats Require, Quick, 15 s per 15 x 15 and 40 s per 21 x 21.

| Size | Layouts | Filled | Met both requirements | Reported impossible | Median first fill | p95 first fill |
|---|---|---|---|---|---|---|
| 15 x 15 | 162 | 97 | 26 | 0 | 2,144 ms | 12,659 ms |
| 21 x 21 | 126 | 11 | 0 | 14 | 4,902 ms | 41,735 ms |

The daily counts equal the historical 1.0 record (97 and 26 of 162). The Sunday count is 11 fills against the historical 10; timing on a different host explains one layout near the limit. The 14 Sunday "impossible" reports come from the 1.0 engine itself and are to be examined, not trusted.

## release/ : the 1.1.0 release benchmark

`release/PLAN.md` was committed at 20:09 UTC on December 9, 2026 (commit f5aa71c), before any run started. It fixes the two engines (E0, the published 1.0.0 engine built from tag v1.0.0; E1, the 1.1.0 release engine), the runs A to G, the sets (`fixtures/bench-1.1/catalog.json`, `heldout.json`, `constrained.json`), the seeds, the targets and how results are judged. A run is added or dropped only with a dated note at the end of that file.

The runs use `engine/tools/bench.mjs` of commit b4a0a44 with `--clock cpu` in the Claude cloud session, split into shards that run as separate processes. Each shard writes one raw result file here. Every raw file is then judged by `engine/tools/bench-evaluate.mjs` of the release commit with the E1 bundle as the reference dictionary, which rereads every recorded grid itself and applies the 1.1 repeat classifier to both engines' fills; the judged summaries are kept beside the raw files. An engine's own claim that a fill qualifies is never counted, and an "impossible" report counts as proven only when the evaluator's separate search confirms it.

Files in `release/`:

- `RESULTS.md`: the results, with the targets, the like-for-like comparison, every run, layout-by-layout comparisons, fills read and notes on the runs.
- `raw/<run>-<engine>-...-s<seed>-<shard>.json`: the 108 raw result files of `bench.mjs`, one per shard, exactly as written (the gallery audit's four shards are in `../gallery-audit/`).
- `eval/<group>.json`: the evaluator's judgement of each group of shards (one run, one engine, one set, one seed), with the lists of unfilled runs, fills that miss a requirement and "impossible" reports with their check.
- `tools/`: the scripts that ran and judged the benchmark in the cloud session: `jobs.txt` (every command, in queue order), `runner.py` (the detached queue), `queue-e1.sh`, `tables.py` and `judge-loop.sh` (judging), `results.py` (the tables in RESULTS.md, checked against the evaluator's own totals), `assemble.py` with `RESULTS-head.md` and `RESULTS-body.md` (the text RESULTS.md is assembled from), `compare.py` and `readfill.py`. The `.sh` files are not part of the source archive, whose allowlist for `tests/` has no shell scripts. Their paths are those of the session (`/home/user/work/release`, with the runner's checkout of b4a0a44 in `tree/`).
- The partial files of the four shards interrupted by the container restart were set aside and are not part of the results.

## interim/ : development samples of the 1.1 solver (not the release benchmark)

`sample35-familiar-quick-{0..3}.json` is one run of the 1.1 solver (`"solver":2`, engine SHA-256 `44d25882a639fefde36e83349542a34e46c2f04f5b6ec4d13885312a6993a9ff`) under the same configuration, on the 35 layouts of `sample35-ids.txt`: every third daily layout, keeping those that either engine filled in an earlier run. The sample was chosen before this run and is used for tuning, so it is not a held-out result.

| Engine | Layouts | Filled | Met both requirements | Median first fill | p95 first fill | Median time to qualify |
|---|---|---|---|---|---|---|
| 1.0.0 | 35 | 34 | 6 | 2,919 ms | 17,880 ms | 4,637 ms |
| 1.1 solver at this checkpoint | 35 | 34 | 22 | 1,293 ms | 3,511 ms | 4,324 ms |

"Met both requirements" is each engine's own report here. The release benchmark (`release/`, above) applies one independent evaluator and the 1.1 repeat classifier to both engines' fills and uses two seeds where its plan says so. It runs in the Claude cloud session on the CPU clock, not on GitHub: the owner chose to keep GitHub Actions minutes for Android builds, emulator tests and signing, and the CPU clock gives both engines the same amount of computing however busy the shared host is.

### Three vocabulary profiles on one sample (54 daily layouts)

`sample54-{familiar,curated,clean}-quick-{0..3}.json` are three runs of the 1.1 solver on every third daily layout of the gallery (54 of 162, chosen by position, not by result), each with Advanced scoring, pangram Require, repeats Require, Quick and 15 s. The numbers below come from `engine/tools/bench-evaluate.mjs`, which rereads every recorded grid, checks each answer against the profile, and applies the 1.1 repeat classifier itself rather than trusting the engine's report. Engine bundles: Familiar `6a6ce8c501b4dcfae388cc553569d0d48c5e782a465e5028f699382328a71a22`, Curated `31c51c2da0d58ac8804d0560fbe3cd202e7b6540f8d3465b300bc2046543a96d`, Clean `1c9cc59d5ed22b6d211695d06fa14ec024a600b390401b58134113c21f5ac3c1` (the solver did not change between them; the Curated rules and tests did).

| Profile | Filled | Pangram | No strict repeat | Both | Median first fill | Mean quality | Weak answers per fill | Answers outside Curated per fill |
|---|---|---|---|---|---|---|---|---|
| Familiar | 37 of 54 | 18 | 37 | 18 | 1,891 ms | 68.1 | 0.4 | 0.3 |
| Curated | 49 of 54 | 41 | 49 | 41 | 2,826 ms | 64.5 | 3.7 | 0 |
| Clean | 54 of 54 | 47 | 54 | 47 | 2,395 ms | 61.4 | 7.3 | 9.2 |

No recorded fill was invalid and no run claimed a layout impossible. The 1.0.0 engine filled 34 of these 54 layouts and met both requirements on 6 with Familiar words, measured earlier in the same session on a host that was running faster, so the fair comparison is the release benchmark on the CPU clock (`release/`), not this table. The sample guided tuning and the Curated short-word review, so it is development evidence, not a held-out result.

Known at this checkpoint: the open themeless layouts mostly do not fill with Familiar words in either engine at 15 s (vocabulary breadth, not search order, is the limit there), and about a third of filled layouts still lack one or two rare letters at 15 s.
