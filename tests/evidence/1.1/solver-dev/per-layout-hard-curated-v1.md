### Hard subset (layouts base failed on), Curated: variant V1 against base on the 25 runs V1 made

Base `base-daily-curated` (engine 12f77f74318b), candidate `v1-hard-curated` (engine 8ae893fdc50a).

| Engine | Runs | Median start call | Filled | Pangram | No strict repeat | Both | Median first fill | p95 first fill | Median time to qualify | Largest step | Mean quality | Weak answers per fill | Reported impossible | Peak RSS |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| base, all seeds | 25 | 2,282 ms | 23 (92.0%) | 4 | 23 | 4 (16.0%) | 3,142 ms | 10,411 ms | 9,531 ms | 55 ms |  |  | 0 | 681 MB |
| candidate, all seeds | 25 | 2,901 ms | 21 (84.0%) | 10 | 21 | 10 (40.0%) | 3,794 ms | 6,927 ms | 8,385 ms | 52 ms |  |  | 0 | 637 MB |
| base, seed 1 | 13 | 2,306 ms | 13 (100.0%) | 4 | 13 | 4 (30.8%) | 3,408 ms | 10,411 ms | 9,531 ms | 55 ms |  |  | 0 | 681 MB |
| candidate, seed 1 | 13 | 2,812 ms | 11 (84.6%) | 5 | 11 | 5 (38.5%) | 3,794 ms | 6,927 ms | 5,282 ms | 52 ms |  |  | 0 | 616 MB |
| base, seed 2 | 12 | 2,275 ms | 10 (83.3%) | 0 | 10 | 0 (0.0%) | 3,138 ms | 11,342 ms | none | 49 ms |  |  | 0 | 647 MB |
| candidate, seed 2 | 12 | 2,972 ms | 10 (83.3%) | 5 | 10 | 5 (41.7%) | 3,936 ms | 14,117 ms | 8,385 ms | 47 ms |  |  | 0 | 637 MB |

Only the runs that both result sets hold are compared; mean quality and weak answers per fill are not shown for a part of a result file.

Runs that meet both requirements with the candidate and not with base: 8. The reverse: 2.
Runs filled by the candidate and not by base: 1 (themeless-15-013@2). The reverse: 3 (themeless-15-004@1, themeless-15-007@2, themeless-15-013@1).
First fill on the 20 runs both filled: base median 3,138 ms, candidate median 3,794 ms; candidate later on 14, earlier on 6.
Time to qualify on the 2 runs both qualified: base median 13,876 ms, candidate median 5,282 ms; candidate later on 0, earlier on 2.

Per layout (base -> candidate, one entry per seed):

- original-15-5: seed 1: both -> both (first fill 3090 ms, qualified 3750 ms); seed 2: lacks Z -> both (first fill 3261 ms, qualified 7600 ms)
- theme-rails-15-2: seed 1: both -> both (first fill 3794 ms, qualified 5282 ms); seed 2: lacks Q -> both (first fill 3728 ms, qualified 9461 ms)
- theme-rails-15-11-down: seed 1: lacks Z -> lacks Q (first fill 3438 ms); seed 2: lacks Q -> lacks QX (first fill 4834 ms)
- themed-daily-15-012: seed 1: lacks Q -> both (first fill 2630 ms, qualified 2929 ms); seed 2: lacks Q -> both (first fill 3039 ms, qualified 4470 ms)
- themed-daily-15-042: seed 1: lacks Q -> both (first fill 6927 ms, qualified 10272 ms); seed 2: lacks J -> lacks Z (first fill 6122 ms)
- themed-daily-15-057: seed 1: both -> lacks X (first fill 3919 ms); seed 2: lacks QX -> both (first fill 2974 ms, qualified 10175 ms)
- themed-daily-15-063: seed 1: lacks Q -> both (first fill 4399 ms, qualified 8938 ms); seed 2: lacks Q -> both (first fill 3757 ms, qualified 8385 ms)
- themeless-15-001: seed 1: lacks QX -> lacks QX (first fill 3261 ms); seed 2: lacks Q -> lacks Q (first fill 3956 ms)
- themeless-15-004: seed 1: lacks J -> no fill; seed 2: no fill -> no fill
- themeless-15-007: seed 1: lacks JQ -> lacks JQ (first fill 3667 ms); seed 2: lacks QZ -> no fill
- themeless-15-010: seed 1: lacks JQXZ -> lacks GJQVXZ (first fill 6907 ms); seed 2: lacks FQX -> lacks JQX (first fill 3936 ms)
- themeless-15-013: seed 1: both -> no fill; seed 2: no fill -> lacks JQ (first fill 14117 ms)
- themeless-15-016: seed 1: lacks Q -> lacks JQX (first fill 4293 ms)
