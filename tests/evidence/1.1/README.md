# 1.1 fill benchmark evidence

Everything here is a host measurement (Node 24.22.3 in a Claude cloud session, four cores), never a phone timing. A run that ends without a fill ran out of its allowance; it is not proof that a layout cannot be filled.

## baseline/ : the published 1.0.0 engine, reproduced

`base-default-familiar-{0,1,2}.json` are the three shards of one run of `engine/tools/bench.mjs` over all 288 gallery layouts (`fixtures/bench-1.1/catalog.json`, cold empty grids, seed 1) with the engine bundle built from tag v1.0.0 (SHA-256 `85991fc9166b3c50dfc2827d7284da816f34dfda807c71ff642463ab57fcba20`) and the 1.0.0 app default: Familiar words, Advanced scoring, pangram Require, repeats Require, Quick, 15 s per 15 x 15 and 40 s per 21 x 21.

| Size | Layouts | Filled | Met both requirements | Reported impossible | Median first fill | p95 first fill |
|---|---|---|---|---|---|---|
| 15 x 15 | 162 | 97 | 26 | 0 | 2,144 ms | 12,659 ms |
| 21 x 21 | 126 | 11 | 0 | 14 | 4,902 ms | 41,735 ms |

The daily counts equal the historical 1.0 record (97 and 26 of 162). The Sunday count is 11 fills against the historical 10; timing on a different host explains one layout near the limit. The 14 Sunday "impossible" reports come from the 1.0 engine itself and are to be examined, not trusted.

## interim/ : development samples of the 1.1 solver (not the release benchmark)

`sample35-familiar-quick-{0..3}.json` is one run of the 1.1 solver (`"solver":2`, engine SHA-256 `44d25882a639fefde36e83349542a34e46c2f04f5b6ec4d13885312a6993a9ff`) under the same configuration, on the 35 layouts of `sample35-ids.txt`: every third daily layout, keeping those that either engine filled in an earlier run. The sample was chosen before this run and is used for tuning, so it is not a held-out result.

| Engine | Layouts | Filled | Met both requirements | Median first fill | p95 first fill | Median time to qualify |
|---|---|---|---|---|---|---|
| 1.0.0 | 35 | 34 | 6 | 2,919 ms | 17,880 ms | 4,637 ms |
| 1.1 solver at this checkpoint | 35 | 34 | 22 | 1,293 ms | 3,511 ms | 4,324 ms |

"Met both requirements" is each engine's own report here. The release benchmark applies one independent evaluator and the 1.1 repeat classifier to both engines' fills, uses several seeds and runs on GitHub with both engines in the same job.

Known at this checkpoint: the open themeless layouts mostly do not fill with Familiar words in either engine at 15 s (vocabulary breadth, not search order, is the limit there), and about a third of filled layouts still lack one or two rare letters at 15 s.
