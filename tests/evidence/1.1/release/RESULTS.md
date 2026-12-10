# 1.1.0 release benchmark: results

Every run declared in [PLAN.md](PLAN.md) finished: 112 shards between 20:09 UTC on December 9 and 04:15 UTC on December 10, 2026, in the Claude cloud session (Node 24.22.3, four cores, CPU clock). Nothing was dropped or added. Four shards of run B were interrupted by a restart of the cloud container and run again from the start (the note at the end of PLAN.md). Every result below is the judgement of `engine/tools/bench-evaluate.mjs` of the release commit, with the 1.1.0 bundle (SHA-256 `4bd22d72a17a612487cc2b4a803646d52908c34f10918e316a54184fe42448ec`) as the reference dictionary, rereading each recorded grid itself; neither engine's own claim that a fill qualifies is counted. No time here is a phone time.

## In short

- **Release gate (plan line 30, material improvement): met.** At the 1.0.0 default, same words and same allowance (run A, whole gallery, both seeds), the 1.1.0 engine fills 73.1% of daily runs where 1.0.0 filled 56.8%, and meets both requirements (all 26 letters, no strict repeat) on 47.2% where 1.0.0 did on 12.3%. On Sunday grids it fills 28.2% against 9.1% and meets both on 21.8% against 2.0%. It filled every layout that 1.0.0 filled. With the 1.1.0 vocabulary (Curated, run B) the daily figures are 91.0% and 81.5%, and Sunday 65.1% and 58.7%.
- **Stretch targets: not met.** On the declared runs (B and A, whole gallery, both seeds) none of the four targets is reached. The nearest is run B daily: 91.0% filled against 95% and 81.5% meeting both requirements against 85%. On the 52 held-out layouts, never used for tuning, run B reaches 97.2% and 86.1% daily. Clean words (run C, the setting Jon uses) reach 96.3% and 86.4% daily. The fill problem is not solved for Sunday grids or for open themeless daily grids, and this release does not claim it is.
- **Why the targets are missed** is set out below: a fixed set of open themeless daily layouts on which no fill was found in 15 s, fills that lack Q (and sometimes J, X or Z), Sunday layouts that cannot be filled at all with the chosen word list (proved), and Sunday layouts on which 40 s of search found nothing (not proved either way). The repeated-word requirement never caused a miss on a cold grid: no fill of the 1.1.0 engine in runs A to D and G has a strict repeat. The one 1.1.0 fill with strict repeats in the whole benchmark is the best fill it found in 15 s for a required-word case (run F, `required-known-15-1`, Familiar), which the engine itself reported as not meeting the requirements.
- **Integrity:** no invalid fill in 3,585 judged runs, and no "impossible" report of either engine was refuted by the evaluator's own search. The 1.1.0 engine's own count of fills meeting both requirements equals the evaluator's in every group; 1.0.0's does not, because it applies 1.0's repeat rules (on the whole gallery in run A it claimed 56 such fills where the evaluator counts 45).

## Targets

From PLAN.md: on the whole gallery (catalog), cold empty grids, Quick, 15 s per 15 x 15 and 40 s per 21 x 21, both seeds. "Layouts proven to have no fill" are those for which the evaluator confirmed an engine's proof in any run with the same word list, or the gallery audit proved it; no engine can fill them with that list.

**Run B, Curated words (the 1.1.0 fresh-install list), 1.1.0 engine** (catalog, seeds 1 and 2 together)

| Size | Complete fill | Target | Joint (all 26 letters, no strict repeat) | Target | Layouts proven to have no fill | Fill, those layouts left out | Joint, those layouts left out |
|---|---|---|---|---|---|---|---|
| 15 x 15 | 295 of 324 (91.0%) | 95%: not met | 264 of 324 (81.5%) | 85%: not met | 0 | 295 of 324 (91.0%) | 264 of 324 (81.5%) |
| 21 x 21 | 164 of 252 (65.1%) | 90%: not met | 148 of 252 (58.7%) | 80%: not met | 9 | 164 of 234 (70.1%) | 148 of 234 (63.2%) |

**Run A, Familiar words (the 1.0.0 default), 1.1.0 engine** (catalog, seeds 1 and 2 together)

| Size | Complete fill | Target | Joint (all 26 letters, no strict repeat) | Target | Layouts proven to have no fill | Fill, those layouts left out | Joint, those layouts left out |
|---|---|---|---|---|---|---|---|
| 15 x 15 | 237 of 324 (73.1%) | 95%: not met | 153 of 324 (47.2%) | 85%: not met | 0 | 237 of 324 (73.1%) | 153 of 324 (47.2%) |
| 21 x 21 | 71 of 252 (28.2%) | 90%: not met | 55 of 252 (21.8%) | 80%: not met | 37 | 71 of 178 (39.9%) | 55 of 178 (30.9%) |

**Run A, Familiar words, 1.0.0 engine, for comparison** (catalog, seeds 1 and 2 together)

| Size | Complete fill | Target | Joint (all 26 letters, no strict repeat) | Target | Layouts proven to have no fill | Fill, those layouts left out | Joint, those layouts left out |
|---|---|---|---|---|---|---|---|
| 15 x 15 | 184 of 324 (56.8%) | 95%: not met | 40 of 324 (12.3%) | 85%: not met | 0 | 184 of 324 (56.8%) | 40 of 324 (12.3%) |
| 21 x 21 | 23 of 252 (9.1%) | 90%: not met | 5 of 252 (2.0%) | 80%: not met | 37 | 23 of 178 (12.9%) | 5 of 178 (2.8%) |

## Why the targets are missed

Run B (Curated), whole gallery, both seeds:

- **Daily, no fill (29 of 324 runs).** Every one is on 12 open themeless layouts (`themeless-15-003`, `-008`, `-011`, `-012`, `-014`, `-015`, `-020`, `-022`, `-024`, `-026`, `-027`, `-030`), and every one ended because the 15 s allowance ran out. None is proved to have no fill, so these runs say nothing about whether one exists; the gallery audit, which gives such a layout a second seed, found none on these 12 either (and none on one more, `themeless-15-013`, which this benchmark filled).
- **Daily, filled but missing a requirement (31 runs).** All 31 lack rare letters: Q in 27, J and Z in 14 each, X in 10. None has a strict repeat.
- **Sunday, no fill (88 of 252 runs).** 18 runs are on the 9 layouts proved to have no Curated fill at all, which no engine can fill with this list. 68 runs ran out of the 40 s without a fill on 36 layouts not proved impossible (4 of these layouts were filled by the other seed). 2 runs, both on `sunday-21-031`, are "impossible" reports that the evaluator's 60 s search could not confirm, counted as unfilled. In all, 33 Sunday layouts got no fill in either seed and are not proved to have none.
- **Sunday, filled but missing a requirement (16 runs):** Q in 14, J in 4. None has a strict repeat.

Leaving out the layouts proved to have no fill does not reach the Sunday targets either (70.1% filled, 63.2% meeting both). With Familiar words (run A) the Sunday target is out of reach for any engine: 37 of the 126 Sunday layouts are proved to have no Familiar fill.

## Like for like: 1.0.0 against 1.1.0 (run A)

Familiar words, Advanced, pangram and repeats Require, Quick, 15 s and 40 s of CPU, both seeds. "Both" is a checked fill with all 26 letters and no strict repeat under the 1.1 classifier, applied to both engines' fills alike (1.0.0 judged its own fills by its older rules, so some fills it called qualifying are not counted here).

| Run | Set | Size | Engine, words | Runs | Filled | Both | Pangram | No strict repeat | First fill, median / p95 (CPU ms), per seed | Largest step (ms) |
|---|---|---|---|---|---|---|---|---|---|---|
| A | catalog | 15 x 15 | 1.0.0, Familiar | 324 | 184 of 324 (56.8%) | 40 of 324 (12.3%) | 60 of 324 (18.5%) | 76 of 324 (23.5%) | 2384 / 11526 + 1982 / 16423 | 123 |
| A | catalog | 21 x 21 | 1.0.0, Familiar | 252 | 23 of 252 (9.1%) | 5 of 252 (2.0%) | 13 of 252 (5.2%) | 5 of 252 (2.0%) | 8049 / 25968 + 11537 / 49844 | 102 |
| A | catalog | 15 x 15 | 1.1.0, Familiar | 324 | 237 of 324 (73.1%) | 153 of 324 (47.2%) | 153 of 324 (47.2%) | 237 of 324 (73.1%) | 637 / 7234 + 587 / 6480 | 86 |
| A | catalog | 21 x 21 | 1.1.0, Familiar | 252 | 71 of 252 (28.2%) | 55 of 252 (21.8%) | 55 of 252 (21.8%) | 71 of 252 (28.2%) | 3545 / 29854 + 2966 / 24678 | 55 |
| A | held-out | 15 x 15 | 1.0.0, Familiar | 72 | 43 of 72 (59.7%) | 14 of 72 (19.4%) | 18 of 72 (25.0%) | 23 of 72 (31.9%) | 2467 / 11094 + 2081 / 7596 | 92 |
| A | held-out | 21 x 21 | 1.0.0, Familiar | 32 | 0 of 32 (0.0%) | 0 of 32 (0.0%) | 0 of 32 (0.0%) | 0 of 32 (0.0%) | None / None + None / None | 99 |
| A | held-out | 15 x 15 | 1.1.0, Familiar | 72 | 57 of 72 (79.2%) | 37 of 72 (51.4%) | 37 of 72 (51.4%) | 57 of 72 (79.2%) | 793 / 14039 + 661 / 5170 | 32 |
| A | held-out | 21 x 21 | 1.1.0, Familiar | 32 | 2 of 32 (6.2%) | 2 of 32 (6.2%) | 2 of 32 (6.2%) | 2 of 32 (6.2%) | 11917 / 11917 + 2495 / 2495 | 40 |

Layout by layout (a layout counts when any of its runs succeeded):

**Catalog**

- 15 x 15 (162 layouts): filled in some run by 1.0.0 99, by 1.1.0 121; by 1.1.0 only 22, by 1.0.0 only 0 (none), by neither 41. Met both requirements in some run: 1.0.0 28, 1.1.0 86; 1.0.0 only 0 (none).
- 21 x 21 (126 layouts): filled in some run by 1.0.0 14, by 1.1.0 37; by 1.1.0 only 23, by 1.0.0 only 0 (none), by neither 89. Met both requirements in some run: 1.0.0 5, 1.1.0 31; 1.0.0 only 0 (none).

**Held-out**

- 15 x 15 (36 layouts): filled in some run by 1.0.0 23, by 1.1.0 30; by 1.1.0 only 7, by 1.0.0 only 0 (none), by neither 6. Met both requirements in some run: 1.0.0 10, 1.1.0 20; 1.0.0 only 0 (none).
- 21 x 21 (16 layouts): filled in some run by 1.0.0 0, by 1.1.0 1; by 1.1.0 only 1, by 1.0.0 only 0 (none), by neither 15. Met both requirements in some run: 1.0.0 0, 1.1.0 1; 1.0.0 only 0 (none).

The 1.1.0 engine filled every layout that 1.0.0 filled and met both requirements on every layout where 1.0.0 did.

## The 1.1.0 vocabulary and the shipped default (runs B and D)

| Run | Set | Size | Engine, words | Runs | Filled | Both | Pangram | No strict repeat | First fill, median / p95 (CPU ms), per seed | Largest step (ms) |
|---|---|---|---|---|---|---|---|---|---|---|
| B | catalog | 15 x 15 | 1.1.0, Curated | 324 | 295 of 324 (91.0%) | 264 of 324 (81.5%) | 264 of 324 (81.5%) | 295 of 324 (91.0%) | 716 / 2776 + 635 / 3982 | 53 |
| B | catalog | 21 x 21 | 1.1.0, Curated | 252 | 164 of 252 (65.1%) | 148 of 252 (58.7%) | 148 of 252 (58.7%) | 164 of 252 (65.1%) | 1175 / 14708 + 1176 / 22906 | 71 |
| B | held-out | 15 x 15 | 1.1.0, Curated | 72 | 70 of 72 (97.2%) | 62 of 72 (86.1%) | 62 of 72 (86.1%) | 70 of 72 (97.2%) | 605 / 4197 + 670 / 3273 | 35 |
| B | held-out | 21 x 21 | 1.1.0, Curated | 32 | 14 of 32 (43.8%) | 12 of 32 (37.5%) | 12 of 32 (37.5%) | 14 of 32 (43.8%) | 1161 / 36748 + 1981 / 32618 | 68 |
| D | catalog | 15 x 15 | 1.1.0, Curated, Balanced, 30 s | 162 | 150 of 162 (92.6%) | 131 of 162 (80.9%) | 131 of 162 (80.9%) | 150 of 162 (92.6%) | 685 / 4617 | 33 |
| D | catalog | 21 x 21 | 1.1.0, Curated, Balanced, 30 s | 126 | 83 of 126 (65.9%) | 76 of 126 (60.3%) | 76 of 126 (60.3%) | 83 of 126 (65.9%) | 1094 / 10252 | 44 |

Run D is the 1.1.0 app as installed (Curated, Balanced, 30 s on both sizes). Against the 1.0.0 app as installed (run A on E0, Familiar, Quick, 15 s and 40 s), daily fills go from 56.8% to 92.6% and fills meeting both requirements from 12.3% to 80.9%; Sunday from 9.1% to 65.9% and from 2.0% to 60.3%. The two defaults differ in word list and allowance as well as engine, so this is the difference a user sees, not the engine alone.

## Clean words (run C)

| Run | Set | Size | Engine, words | Runs | Filled | Both | Pangram | No strict repeat | First fill, median / p95 (CPU ms), per seed | Largest step (ms) |
|---|---|---|---|---|---|---|---|---|---|---|
| C | catalog | 15 x 15 | 1.0.0, Clean | 162 | 144 of 162 (88.9%) | 95 of 162 (58.6%) | 117 of 162 (72.2%) | 111 of 162 (68.5%) | 2153 / 8207 | 236 |
| C | catalog | 21 x 21 | 1.0.0, Clean | 126 | 62 of 126 (49.2%) | 31 of 126 (24.6%) | 61 of 126 (48.4%) | 31 of 126 (24.6%) | 2698 / 15149 | 198 |
| C | catalog | 15 x 15 | 1.1.0, Clean | 162 | 156 of 162 (96.3%) | 140 of 162 (86.4%) | 140 of 162 (86.4%) | 156 of 162 (96.3%) | 507 / 2354 | 55 |
| C | catalog | 21 x 21 | 1.1.0, Clean | 126 | 103 of 126 (81.7%) | 99 of 126 (78.6%) | 99 of 126 (78.6%) | 103 of 126 (81.7%) | 808 / 11075 | 51 |

## Requirements off (run E)

| Run | Set | Size | Engine, words | Runs | Filled | Both | Pangram | No strict repeat | First fill, median / p95 (CPU ms), per seed | Largest step (ms) |
|---|---|---|---|---|---|---|---|---|---|---|
| E | catalog daily | 15 x 15 | 1.0.0, Familiar, Advanced | 162 | 97 of 162 (59.9%) | 0 of 162 (0.0%) | 0 of 162 (0.0%) | 32 of 162 (19.8%) | 2047 / 11602 | 73 |
| E | catalog daily | 15 x 15 | 1.1.0, Familiar, Advanced | 162 | 97 of 162 (59.9%) | 0 of 162 (0.0%) | 0 of 162 (0.0%) | 32 of 162 (19.8%) | 1346 / 11929 | 72 |
| E | catalog daily | 15 x 15 | 1.1.0, Familiar, Standard | 162 | 97 of 162 (59.9%) | 0 of 162 (0.0%) | 0 of 162 (0.0%) | 33 of 162 (20.4%) | 1191 / 11519 | 151 |

With both requirements off the 1.1.0 app sends the 1.0 request, and the 1.1.0 engine answers it with the 1.0 search. Both engines filled the same 97 of the 162 daily layouts with Advanced ordering; the 1.1.0 engine reaches its first fill sooner (median 1,346 against 2,047 ms of CPU) because it starts faster. Standard ordering on 1.1.0 also fills 97, 91 of them the same layouts. With no requirement, no fill of either engine has all 26 letters.

## Constrained starts (run F)

| Engine and words | Size | Kind | Cases | Filled | Both | Said impossible (confirmed) | Unsupported |
|---|---|---|---|---|---|---|---|
| 1.0.0, Familiar | 15 | conflict | 1 | 0 | 0 | 1 (1) | 0 |
| 1.0.0, Familiar | 15 | edited | 4 | 4 | 1 | 0 (0) | 0 |
| 1.0.0, Familiar | 15 | locked | 13 | 7 | 1 | 4 (4) | 0 |
| 1.0.0, Familiar | 15 | required | 0 | 0 | 0 | 0 (0) | 10 |
| 1.0.0, Familiar | 15 | typed | 10 | 2 | 1 | 1 (1) | 0 |
| 1.0.0, Familiar | 21 | edited | 2 | 2 | 0 | 0 (0) | 0 |
| 1.0.0, Familiar | 21 | locked | 7 | 3 | 0 | 2 (2) | 0 |
| 1.0.0, Familiar | 21 | required | 0 | 0 | 0 | 0 (0) | 5 |
| 1.0.0, Familiar | 21 | typed | 2 | 0 | 0 | 0 (0) | 0 |
| 1.1.0, Familiar | 15 | conflict | 1 | 0 | 0 | 1 (1) | 0 |
| 1.1.0, Familiar | 15 | edited | 4 | 4 | 3 | 0 (0) | 0 |
| 1.1.0, Familiar | 15 | locked | 13 | 7 | 4 | 5 (5) | 0 |
| 1.1.0, Familiar | 15 | required | 10 | 6 | 4 | 3 (3) | 0 |
| 1.1.0, Familiar | 15 | typed | 10 | 10 | 7 | 0 (0) | 0 |
| 1.1.0, Familiar | 21 | edited | 2 | 2 | 2 | 0 (0) | 0 |
| 1.1.0, Familiar | 21 | locked | 7 | 4 | 4 | 2 (2) | 0 |
| 1.1.0, Familiar | 21 | required | 5 | 1 | 1 | 3 (3) | 0 |
| 1.1.0, Familiar | 21 | typed | 2 | 2 | 2 | 0 (0) | 0 |
| 1.1.0, Curated | 15 | conflict | 1 | 0 | 0 | 1 (1) | 0 |
| 1.1.0, Curated | 15 | edited | 4 | 4 | 4 | 0 (0) | 0 |
| 1.1.0, Curated | 15 | locked | 13 | 8 | 8 | 5 (5) | 0 |
| 1.1.0, Curated | 15 | required | 10 | 7 | 5 | 2 (2) | 0 |
| 1.1.0, Curated | 15 | typed | 10 | 10 | 10 | 0 (0) | 0 |
| 1.1.0, Curated | 21 | edited | 2 | 2 | 2 | 0 (0) | 0 |
| 1.1.0, Curated | 21 | locked | 7 | 5 | 5 | 2 (2) | 0 |
| 1.1.0, Curated | 21 | required | 5 | 2 | 2 | 3 (3) | 0 |
| 1.1.0, Curated | 21 | typed | 2 | 2 | 2 | 0 (0) | 0 |

Typed and edited starts are ordinary fill in 1.1, so a search may replace typed letters; locked answers and required words must stand. Every "impossible" report on these cases was confirmed by the evaluator's own search. The two engines answer different contracts here: 1.0.0 keeps typed letters fixed (so it filled 2 of the 12 typed starts, where 1.1.0 filled all 12) and has no required words (its 15 required-word cases are recorded as unsupported). On locked answers, the one contract they share, 1.0.0 filled 10 of 20 cases and proved 6 impossible; 1.1.0 filled 11 and proved 7 with Familiar words (one case left open at 21 x 21 and one at 15 x 15), and filled 13 and proved 7 with Curated words. Fills meeting both requirements on locked cases: 1.0.0 1, 1.1.0 8 (Familiar) and 13 (Curated). Of the 15 required-word cases, 1.1.0 filled 7 with Familiar words and 9 with Curated words, keeping every required word, and proved 6 and 5 impossible.

## Deep search (run G)

Held-out Sunday layouts (16), 300 s of CPU each, seed 1. Reported separately; never used for a default-speed target.

| Run | Set | Size | Engine, words | Runs | Filled | Both | Pangram | No strict repeat | First fill, median / p95 (CPU ms), per seed | Largest step (ms) |
|---|---|---|---|---|---|---|---|---|---|---|
| G | held-out Sunday | 21 x 21 | 1.0.0, Familiar, Best, 300 s | 16 | 0 of 16 (0.0%) | 0 of 16 (0.0%) | 0 of 16 (0.0%) | 0 of 16 (0.0%) | None / None | 60 |
| G | held-out Sunday | 21 x 21 | 1.1.0, Familiar, Deep, 300 s | 16 | 1 of 16 (6.2%) | 1 of 16 (6.2%) | 1 of 16 (6.2%) | 1 of 16 (6.2%) | 10185 / 10185 | 43 |
| G | held-out Sunday | 21 x 21 | 1.1.0, Curated, Deep, 300 s | 16 | 10 of 16 (62.5%) | 8 of 16 (50.0%) | 8 of 16 (50.0%) | 10 of 16 (62.5%) | 5400 / 150670 | 44 |

With Familiar words, five minutes hardly helps on these layouts: 1.0.0 filled none and 1.1.0 one, and the evaluator confirmed that 4 of the 16 have no Familiar fill at all. With Curated words, Deep search on 1.1.0 filled 10 of the 16 and 8 met both requirements, against 7 filled (6 meeting both) per seed for the quick search of run B.

## Time, steps and memory

Time from the start of a search to a fill meeting both requirements, CPU ms, median / 95th percentile, over runs whose final fill the evaluator judged qualifying and for which the engine reported that moment (1.0.0 judged its fills by its own older rules and reports no moment for a few of them):

| Run | 15 x 15 | 21 x 21 |
|---|---|---|
| Run A, 1.0.0 | 3922 / 12757 (38 runs) | 27479 / 31089 (3 runs) |
| Run A, 1.1.0 | 1703 / 11761 (153 runs) | 9286 / 34242 (55 runs) |
| Run B, 1.1.0 | 918 / 7546 (264 runs) | 2382 / 25390 (148 runs) |
| Run C, 1.0.0 | 3239 / 11301 (93 runs) | 5726 / 19294 (30 runs) |
| Run C, 1.1.0 | 676 / 5770 (140 runs) | 1463 / 24102 (99 runs) |
| Run D, 1.1.0 | 912 / 11943 (131 runs) | 2446 / 23039 (76 runs) |

The median time to the first complete fill (tables above and below) falls from about 2.0 to 2.4 s to about 0.6 s on daily grids at the 1.0 default. The largest single step, the longest the engine holds its worker between two progress reports, is at most 86 ms for 1.1.0 in any group with a requirement on, against up to 236 ms for 1.0.0 (run C). The 1.0 search, which 1.1.0 keeps for requests without requirements, reached 72 ms with Advanced ordering (1.0.0: 73 ms) and 151 ms with Standard ordering (run E). Peak memory of the host process is higher for 1.1.0 (up to 1,145 MB against 877 MB); it is a Node process measure that includes the runner, not a phone measure.

## Word quality, and fills read

The evaluator rates each answer with the 1.1 word-quality model. Mean quality per fill is about the same for both engines on Familiar words (run A: 1.0.0 67.3 to 67.9, 1.1.0 68.8 to 69.1). Curated fills score lower (about 65 daily, 63.5 Sunday) and carry more answers the model calls weak: 3.6 to 3.7 per daily fill and 7.2 to 7.9 per Sunday fill, against 0.3 to 0.9 with Familiar words. Read in sample fills, those weak answers are mostly short crossword staples that Curated adds to Familiar on purpose (ASEA, INRE, ETAS, PSST, SST, RELO, ATON, EPEES, HEPA, EGOT, STN), with some plural and inflected forms (RSVPS, QBS, NERFS, AQUAS) and a few less common long answers (CHARYBDIS, CALENDULA, ALKANES). No Curated fill of an empty grid contains an answer outside Curated; in run F the only such answers are required words, which may come from outside the list.

Fills read in full (rows and answers with `python3 tools/readfill.py`):

- `themed-daily-15-009`, seed 1, run A. 1.0.0 needed 4.5 s to a qualifying fill with EATLESS, ISITART, EARTIPS, TREENUT and MCMILLAN; 1.1.0 took 0.8 s, with BOTTOM DOLLAR, TRANSMISSION, ECHO DOT, TAP WATER, EUROPOP and I'M IN AWE, and one odd entry from the Familiar list, ASONANT. The Curated fill of the same layout (run B, 0.6 s) reads STARTING LINE, VANTAGE POINT, SPLIT END, SAD TALE, MINISUB and AGENTRY.
- `open-daily-15-012`, seed 1, run B: ANALGESIA, GASOLINES, WIZENED, DISPATCH, KENNEDYS, AIRFARE, VARIETIES, EVEN WORSE, THINK OVER, AS NEEDED, RISK-FREE, YOU BETTER.
- `sunday-21-061`, seed 1, run A, 1.1.0 (32 s to qualify): DRESSED TO THE NINES, CARIBBEAN RESORT, ANOTHER DAY AT THE OFFICE, NO PLACE LIKE HOME, LOST IN TRANSLATION, IT'S A ME MARIO, I LOVE A PIANO, I'M ON A DIET, SET SCREW, BASS SOLOS.

## Notes on the runs

- The container restarted once (about 00:15 UTC). The rerun shards of run B and the interrupted partial files of the same shards start the engine in 468 to 527 ms and 510 to 570 ms of CPU (medians per shard); across shards that ran without a restart the medians range from 528 to 590 ms. The CPU clock makes the allowance independent of how busy the host is; it does not remove small differences between hosts, so differences of a few percent between runs are noise.
- Runs that ended because the allowance ran out are counted as failures of the engine, never as proof. An "impossible" report counts as proved only when the evaluator's separate search confirms it within 60 s; an unconfirmed one counts as a run without a fill.
- Every "impossible" report was checked: 1.0.0 made 38 (29 confirmed, 9 not confirmed within 60 s), 1.1.0 made 137 (125 confirmed, 12 not confirmed). None was refuted. In run A, 1.0.0 called 13 and 14 Sunday layouts impossible (seeds 1 and 2); 9 of each were confirmed and the rest could not be confirmed in 60 s.

## Files

`raw/` holds the 108 result files exactly as `bench.mjs` wrote them; `eval/` the evaluator's judgement of each group; `tools/` the scripts that queued, ran and judged the runs and built the tables here (`python3 tools/results.py` prints them again from `eval/` and `raw/`, checking each count against the evaluator's own totals). See `../README.md`.

## Every judged group

| Group | Size | Runs | Filled | Pangram | No strict repeat | Both | Invalid fills | Said impossible | First fill median / p95 (CPU ms) | Mean quality | Weak per fill | Outside Curated per fill | Peak MB | Largest step (ms) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| A-e0-catalog-s1 | 15 | 162 | 95 (58.6%) | 30 (18.5%) | 36 (22.2%) | 20 (12.3%) | 0 | 0 | 2384 / 11526 | 67.3 | 0.5 | 0.5 | 714 | 123 |
| A-e0-catalog-s1 | 21 | 126 | 11 (8.7%) | 7 (5.6%) | 3 (2.4%) | 3 (2.4%) | 0 | 13 (9 confirmed, 0 refuted, 4 unconfirmed) | 8049 / 25968 | 67.4 | 0.9 | 0.7 | 688 | 102 |
| A-e0-heldout-s1 | 15 | 36 | 22 (61.1%) | 8 (22.2%) | 10 (27.8%) | 7 (19.4%) | 0 | 0 | 2467 / 11094 | 67 | 0.4 | 0.6 | 642 | 73 |
| A-e0-heldout-s1 | 21 | 16 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | None / None | None | None | None | 617 | 99 |
| A-e1-catalog-s1 | 15 | 162 | 119 (73.5%) | 73 (45.1%) | 119 (73.5%) | 73 (45.1%) | 0 | 0 | 637 / 7234 | 68.8 | 0.3 | 0.3 | 855 | 40 |
| A-e1-catalog-s1 | 21 | 126 | 37 (29.4%) | 28 (22.2%) | 37 (29.4%) | 28 (22.2%) | 0 | 35 (33 confirmed, 0 refuted, 2 unconfirmed) | 3545 / 29854 | 68.9 | 0.6 | 0.9 | 885 | 54 |
| A-e1-heldout-s1 | 15 | 36 | 29 (80.6%) | 17 (47.2%) | 29 (80.6%) | 17 (47.2%) | 0 | 0 | 793 / 14039 | 68.7 | 0.1 | 0.2 | 704 | 30 |
| A-e1-heldout-s1 | 21 | 16 | 1 (6.2%) | 1 (6.2%) | 1 (6.2%) | 1 (6.2%) | 0 | 2 (2 confirmed, 0 refuted, 0 unconfirmed) | 11917 / 11917 | 70.2 | 1 | 0 | 653 | 40 |
| B-e1-catalog-curated-s1 | 15 | 162 | 147 (90.7%) | 129 (79.6%) | 147 (90.7%) | 129 (79.6%) | 0 | 0 | 716 / 2776 | 65 | 3.6 | 0 | 789 | 53 |
| B-e1-catalog-curated-s1 | 21 | 126 | 82 (65.1%) | 74 (58.7%) | 82 (65.1%) | 74 (58.7%) | 0 | 8 (6 confirmed, 0 refuted, 2 unconfirmed) | 1175 / 14708 | 63.7 | 7.2 | 0 | 816 | 57 |
| B-e1-heldout-curated-s1 | 15 | 36 | 35 (97.2%) | 31 (86.1%) | 35 (97.2%) | 31 (86.1%) | 0 | 0 | 605 / 4197 | 65.6 | 3.6 | 0 | 1145 | 30 |
| B-e1-heldout-curated-s1 | 21 | 16 | 7 (43.8%) | 6 (37.5%) | 7 (43.8%) | 6 (37.5%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | 1161 / 36748 | 63.6 | 8.3 | 0 | 989 | 60 |
| A-e0-catalog-s2 | 15 | 162 | 89 (54.9%) | 30 (18.5%) | 40 (24.7%) | 20 (12.3%) | 0 | 0 | 1982 / 16423 | 67.6 | 0.4 | 0.4 | 654 | 91 |
| A-e0-catalog-s2 | 21 | 126 | 12 (9.5%) | 6 (4.8%) | 2 (1.6%) | 2 (1.6%) | 0 | 14 (9 confirmed, 0 refuted, 5 unconfirmed) | 11537 / 49844 | 67.9 | 0.9 | 0.5 | 656 | 69 |
| A-e0-heldout-s2 | 15 | 36 | 21 (58.3%) | 10 (27.8%) | 13 (36.1%) | 7 (19.4%) | 0 | 0 | 2081 / 7596 | 67.4 | 0.5 | 0.3 | 616 | 92 |
| A-e0-heldout-s2 | 21 | 16 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | None / None | None | None | None | 617 | 61 |
| A-e1-catalog-s2 | 15 | 162 | 118 (72.8%) | 80 (49.4%) | 118 (72.8%) | 80 (49.4%) | 0 | 0 | 587 / 6480 | 69 | 0.4 | 0.4 | 733 | 86 |
| A-e1-catalog-s2 | 21 | 126 | 34 (27.0%) | 27 (21.4%) | 34 (27.0%) | 27 (21.4%) | 0 | 36 (34 confirmed, 0 refuted, 2 unconfirmed) | 2966 / 24678 | 69.1 | 0.9 | 0.5 | 738 | 55 |
| A-e1-heldout-s2 | 15 | 36 | 28 (77.8%) | 20 (55.6%) | 28 (77.8%) | 20 (55.6%) | 0 | 0 | 661 / 5170 | 68.5 | 0.5 | 0.2 | 722 | 32 |
| A-e1-heldout-s2 | 21 | 16 | 1 (6.2%) | 1 (6.2%) | 1 (6.2%) | 1 (6.2%) | 0 | 3 (3 confirmed, 0 refuted, 0 unconfirmed) | 2495 / 2495 | 70.8 | 2 | 0 | 684 | 30 |
| B-e1-catalog-curated-s2 | 15 | 162 | 148 (91.4%) | 135 (83.3%) | 148 (91.4%) | 135 (83.3%) | 0 | 0 | 635 / 3982 | 65.1 | 3.7 | 0 | 766 | 36 |
| B-e1-catalog-curated-s2 | 21 | 126 | 82 (65.1%) | 74 (58.7%) | 82 (65.1%) | 74 (58.7%) | 0 | 8 (7 confirmed, 0 refuted, 1 unconfirmed) | 1176 / 22906 | 63.5 | 7.9 | 0 | 777 | 71 |
| B-e1-heldout-curated-s2 | 15 | 36 | 35 (97.2%) | 31 (86.1%) | 35 (97.2%) | 31 (86.1%) | 0 | 0 | 670 / 3273 | 64.7 | 3.7 | 0 | 764 | 35 |
| B-e1-heldout-curated-s2 | 21 | 16 | 7 (43.8%) | 6 (37.5%) | 7 (43.8%) | 6 (37.5%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | 1981 / 32618 | 63.7 | 9.3 | 0 | 738 | 68 |
| C-e0-catalog-clean-s1 | 15 | 162 | 144 (88.9%) | 117 (72.2%) | 111 (68.5%) | 95 (58.6%) | 0 | 0 | 2153 / 8207 | 58.7 | 10.5 | 11.1 | 727 | 236 |
| C-e0-catalog-clean-s1 | 21 | 126 | 62 (49.2%) | 61 (48.4%) | 31 (24.6%) | 31 (24.6%) | 0 | 0 | 2698 / 15149 | 58.2 | 20.5 | 20.9 | 877 | 198 |
| E-e0-daily-advanced-nopolicy-s1 | 15 | 162 | 97 (59.9%) | 0 (0.0%) | 32 (19.8%) | 0 (0.0%) | 0 | 0 | 2047 / 11602 | 68.6 | 0.4 | 0.3 | 655 | 73 |
| F-e0-constrained-familiar-s1 (conflict) | 15 | 1 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | None / None | None | None | None | 813 | 0 |
| F-e0-constrained-familiar-s1 (edited) | 15 | 4 | 4 (100.0%) | 2 (50.0%) | 1 (25.0%) | 1 (25.0%) | 0 | 0 | 1086 / 1313 | 68.5 | 0 | 0 | 813 | 45 |
| F-e0-constrained-familiar-s1 (locked) | 15 | 13 | 7 (53.8%) | 1 (7.7%) | 4 (30.8%) | 1 (7.7%) | 0 | 4 (4 confirmed, 0 refuted, 0 unconfirmed) | 1236 / 6735 | 67 | 0.9 | 0.9 | 847 | 43 |
| F-e0-constrained-familiar-s1 (required) | 15 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | None / None | None | None | None | None | None |
| F-e0-constrained-familiar-s1 (typed) | 15 | 10 | 2 (20.0%) | 1 (10.0%) | 2 (20.0%) | 1 (10.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | 1101 / 1101 | 69.3 | 0 | 0 | 823 | 56 |
| F-e0-constrained-familiar-s1 (edited) | 21 | 2 | 2 (100.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 0 | 930 / 930 | 66.3 | 0 | 0 | 849 | 62 |
| F-e0-constrained-familiar-s1 (locked) | 21 | 7 | 3 (42.9%) | 2 (28.6%) | 0 (0.0%) | 0 (0.0%) | 0 | 2 (2 confirmed, 0 refuted, 0 unconfirmed) | 2220 / 3113 | 67.3 | 0.3 | 0.3 | 808 | 59 |
| F-e0-constrained-familiar-s1 (required) | 21 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | None / None | None | None | None | None | None |
| F-e0-constrained-familiar-s1 (typed) | 21 | 2 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 0 | None / None | None | None | None | 794 | 50 |
| G-e0-heldout21-deep-familiar-s1 | 21 | 16 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | None / None | None | None | None | 608 | 60 |
| C-e1-catalog-clean-s1 | 15 | 162 | 156 (96.3%) | 140 (86.4%) | 156 (96.3%) | 140 (86.4%) | 0 | 0 | 507 / 2354 | 63 | 6.8 | 8.5 | 973 | 55 |
| C-e1-catalog-clean-s1 | 21 | 126 | 103 (81.7%) | 99 (78.6%) | 103 (81.7%) | 99 (78.6%) | 0 | 2 (1 confirmed, 0 refuted, 1 unconfirmed) | 808 / 11075 | 61.5 | 14.1 | 17 | 1044 | 51 |
| E-e1-daily-advanced-nopolicy-s1 | 15 | 162 | 97 (59.9%) | 0 (0.0%) | 32 (19.8%) | 0 (0.0%) | 0 | 0 | 1346 / 11929 | 68.5 | 0.4 | 0.3 | 676 | 72 |
| F-e1-constrained-familiar-s1 (conflict) | 15 | 1 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | None / None | None | None | None | 609 | 0 |
| F-e1-constrained-familiar-s1 (edited) | 15 | 4 | 4 (100.0%) | 3 (75.0%) | 4 (100.0%) | 3 (75.0%) | 0 | 0 | 375 / 1579 | 68.6 | 0 | 0 | 689 | 31 |
| F-e1-constrained-familiar-s1 (locked) | 15 | 13 | 7 (53.8%) | 4 (30.8%) | 7 (53.8%) | 4 (30.8%) | 0 | 5 (5 confirmed, 0 refuted, 0 unconfirmed) | 375 / 712 | 68.4 | 0.6 | 0.9 | 700 | 29 |
| F-e1-constrained-familiar-s1 (required) | 15 | 10 | 6 (60.0%) | 4 (40.0%) | 5 (50.0%) | 4 (40.0%) | 0 | 3 (3 confirmed, 0 refuted, 0 unconfirmed) | 610 / 9462 | 68.9 | 0.5 | 0.3 | 720 | 39 |
| F-e1-constrained-familiar-s1 (typed) | 15 | 10 | 10 (100.0%) | 7 (70.0%) | 10 (100.0%) | 7 (70.0%) | 0 | 0 | 535 / 2842 | 69.1 | 0.5 | 0.5 | 669 | 36 |
| F-e1-constrained-familiar-s1 (edited) | 21 | 2 | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 0 | 0 | 958 / 958 | 71.2 | 0.5 | 0 | 623 | 27 |
| F-e1-constrained-familiar-s1 (locked) | 21 | 7 | 4 (57.1%) | 4 (57.1%) | 4 (57.1%) | 4 (57.1%) | 0 | 2 (2 confirmed, 0 refuted, 0 unconfirmed) | 451 / 825 | 69.9 | 0.3 | 1.8 | 701 | 32 |
| F-e1-constrained-familiar-s1 (required) | 21 | 5 | 1 (20.0%) | 1 (20.0%) | 1 (20.0%) | 1 (20.0%) | 0 | 3 (3 confirmed, 0 refuted, 0 unconfirmed) | 9805 / 9805 | 68.2 | 0 | 2 | 685 | 31 |
| F-e1-constrained-familiar-s1 (typed) | 21 | 2 | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 0 | 0 | 1145 / 1145 | 71.1 | 0.5 | 1 | 673 | 28 |
| G-e1-heldout21-deep-familiar-s1 | 21 | 16 | 1 (6.2%) | 1 (6.2%) | 1 (6.2%) | 1 (6.2%) | 0 | 6 (4 confirmed, 0 refuted, 2 unconfirmed) | 10185 / 10185 | 72.9 | 1 | 1 | 853 | 43 |
| D-e1-catalog-balanced-curated-s1 | 15 | 162 | 150 (92.6%) | 131 (80.9%) | 150 (92.6%) | 131 (80.9%) | 0 | 0 | 685 / 4617 | 67.1 | 2.9 | 0 | 789 | 33 |
| D-e1-catalog-balanced-curated-s1 | 21 | 126 | 83 (65.9%) | 76 (60.3%) | 83 (65.9%) | 76 (60.3%) | 0 | 7 (5 confirmed, 0 refuted, 2 unconfirmed) | 1094 / 10252 | 65.7 | 6.4 | 0 | 813 | 44 |
| E-e1-daily-standard-nopolicy-s1 | 15 | 162 | 97 (59.9%) | 0 (0.0%) | 33 (20.4%) | 0 (0.0%) | 0 | 0 | 1191 / 11519 | 65.2 | 0.6 | 0.6 | 677 | 151 |
| F-e1-constrained-curated-s1 (conflict) | 15 | 1 | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 (0.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | None / None | None | None | None | 578 | 0 |
| F-e1-constrained-curated-s1 (edited) | 15 | 4 | 4 (100.0%) | 4 (100.0%) | 4 (100.0%) | 4 (100.0%) | 0 | 0 | 587 / 631 | 68.4 | 4 | 0 | 714 | 24 |
| F-e1-constrained-curated-s1 (locked) | 15 | 13 | 8 (61.5%) | 8 (61.5%) | 8 (61.5%) | 8 (61.5%) | 0 | 5 (5 confirmed, 0 refuted, 0 unconfirmed) | 637 / 702 | 66.2 | 3.3 | 0 | 724 | 34 |
| F-e1-constrained-curated-s1 (required) | 15 | 10 | 7 (70.0%) | 5 (50.0%) | 7 (70.0%) | 5 (50.0%) | 0 | 2 (2 confirmed, 0 refuted, 0 unconfirmed) | 635 / 1215 | 63 | 4.4 | 0.1 | 701 | 29 |
| F-e1-constrained-curated-s1 (typed) | 15 | 10 | 10 (100.0%) | 10 (100.0%) | 10 (100.0%) | 10 (100.0%) | 0 | 0 | 641 / 893 | 66.5 | 3.8 | 0 | 714 | 30 |
| F-e1-constrained-curated-s1 (edited) | 21 | 2 | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 0 | 0 | 828 / 828 | 65.1 | 7 | 0 | 661 | 27 |
| F-e1-constrained-curated-s1 (locked) | 21 | 7 | 5 (71.4%) | 5 (71.4%) | 5 (71.4%) | 5 (71.4%) | 0 | 2 (2 confirmed, 0 refuted, 0 unconfirmed) | 692 / 957 | 65.4 | 8 | 0 | 704 | 29 |
| F-e1-constrained-curated-s1 (required) | 21 | 5 | 2 (40.0%) | 2 (40.0%) | 2 (40.0%) | 2 (40.0%) | 0 | 3 (3 confirmed, 0 refuted, 0 unconfirmed) | 956 / 956 | 63.4 | 6 | 0 | 709 | 31 |
| F-e1-constrained-curated-s1 (typed) | 21 | 2 | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 2 (100.0%) | 0 | 0 | 793 / 793 | 66.6 | 6 | 0 | 752 | 26 |
| G-e1-heldout21-deep-curated-s1 | 21 | 16 | 10 (62.5%) | 8 (50.0%) | 10 (62.5%) | 8 (50.0%) | 0 | 1 (1 confirmed, 0 refuted, 0 unconfirmed) | 5400 / 150670 | 64.5 | 7.3 | 0 | 856 | 44 |
