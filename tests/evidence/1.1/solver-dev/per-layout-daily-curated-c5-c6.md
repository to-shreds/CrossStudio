### Daily sample, Curated: c5 (as base) against c6 (as candidate), two measurements of one strategy

Base `c5-daily-curated` (engine bbd18fab2e79), candidate `c6-daily-curated` (engine 62645274789d).

| Engine | Runs | Median start call | Filled | Pangram | No strict repeat | Both | Median first fill | p95 first fill | Median time to qualify | Largest step | Mean quality | Weak answers per fill | Reported impossible | Peak RSS |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| base, all seeds | 108 | 2,876 ms | 102 (94.4%) | 86 | 102 | 86 (79.6%) | 3,102 ms | 6,031 ms | 3,461 ms | 47 ms | 64.1 | 4.0 | 0 | 698 MB |
| candidate, all seeds | 108 | 2,857 ms | 102 (94.4%) | 83 | 102 | 83 (76.9%) | 3,121 ms | 5,951 ms | 3,546 ms | 45 ms | 64.2 | 3.7 | 0 | 693 MB |
| base, seed 1 | 54 | 2,989 ms | 51 (94.4%) | 43 | 51 | 43 (79.6%) | 3,145 ms | 6,031 ms | 3,519 ms | 37 ms |  |  | 0 | 698 MB |
| candidate, seed 1 | 54 | 2,863 ms | 51 (94.4%) | 41 | 51 | 41 (75.9%) | 3,045 ms | 7,706 ms | 3,580 ms | 45 ms |  |  | 0 | 693 MB |
| base, seed 2 | 54 | 2,796 ms | 51 (94.4%) | 43 | 51 | 43 (79.6%) | 2,999 ms | 13,618 ms | 3,393 ms | 47 ms |  |  | 0 | 662 MB |
| candidate, seed 2 | 54 | 2,857 ms | 51 (94.4%) | 42 | 51 | 42 (77.8%) | 3,213 ms | 5,602 ms | 3,546 ms | 38 ms |  |  | 0 | 686 MB |

Runs that meet both requirements with the candidate and not with base: 1. The reverse: 4.
Runs filled by the candidate and not by base: 3 (themeless-15-007@2, themeless-15-025@2, themeless-15-028@1). The reverse: 3 (themeless-15-013@1, themeless-15-013@2, themeless-15-004@2).
First fill on the 99 runs both filled: base median 3,081 ms, candidate median 3,076 ms; candidate later on 47, earlier on 52.
Time to qualify on the 82 runs both qualified: base median 3,432 ms, candidate median 3,546 ms; candidate later on 45, earlier on 37.

Per layout (base -> candidate, one entry per seed):

- open-15-2: seed 1: both -> both (first fill 2848 ms, qualified 2848 ms); seed 2: both -> both (first fill 2848 ms, qualified 2947 ms)
- original-15-5: seed 1: both -> both (first fill 2942 ms, qualified 4427 ms); seed 2: both -> both (first fill 3287 ms, qualified 9330 ms)
- theme-rails-15-9: seed 1: both -> both (first fill 3121 ms, qualified 3833 ms); seed 2: both -> both (first fill 2953 ms, qualified 3452 ms)
- theme-rails-15-4-down: seed 1: both -> lacks Z (first fill 3569 ms); seed 2: lacks Q -> lacks J (first fill 3810 ms)
- themed-daily-15-003: seed 1: both -> both (first fill 2906 ms, qualified 3122 ms); seed 2: both -> both (first fill 3439 ms, qualified 3706 ms)
- themed-daily-15-009: seed 1: both -> both (first fill 2352 ms, qualified 2352 ms); seed 2: both -> both (first fill 3213 ms, qualified 3398 ms)
- themed-daily-15-015: seed 1: both -> both (first fill 2415 ms, qualified 3021 ms); seed 2: both -> both (first fill 2638 ms, qualified 2924 ms)
- themed-daily-15-021: seed 1: both -> both (first fill 3400 ms, qualified 3727 ms); seed 2: both -> both (first fill 2730 ms, qualified 2915 ms)
- themed-daily-15-027: seed 1: both -> both (first fill 3497 ms, qualified 3711 ms); seed 2: both -> both (first fill 2590 ms, qualified 2793 ms)
- themed-daily-15-033: seed 1: both -> both (first fill 3240 ms, qualified 4708 ms); seed 2: both -> both (first fill 3556 ms, qualified 4532 ms)
- themed-daily-15-039: seed 1: both -> both (first fill 2712 ms, qualified 2942 ms); seed 2: both -> both (first fill 3526 ms, qualified 3716 ms)
- themed-daily-15-045: seed 1: both -> both (first fill 2985 ms, qualified 3975 ms); seed 2: both -> both (first fill 3283 ms, qualified 3533 ms)
- themed-daily-15-051: seed 1: both -> both (first fill 3479 ms, qualified 3705 ms); seed 2: both -> both (first fill 2820 ms, qualified 3193 ms)
- themed-daily-15-057: seed 1: both -> both (first fill 3016 ms, qualified 7540 ms); seed 2: both -> lacks Z (first fill 4247 ms)
- themed-daily-15-063: seed 1: both -> both (first fill 2721 ms, qualified 9324 ms); seed 2: both -> lacks Q (first fill 2942 ms)
- themed-daily-15-069: seed 1: both -> both (first fill 3319 ms, qualified 3523 ms); seed 2: both -> both (first fill 3076 ms, qualified 3462 ms)
- open-daily-15-005: seed 1: both -> both (first fill 3972 ms, qualified 4211 ms); seed 2: both -> both (first fill 3689 ms, qualified 3860 ms)
- open-daily-15-011: seed 1: both -> both (first fill 2677 ms, qualified 3189 ms); seed 2: both -> both (first fill 3513 ms, qualified 4057 ms)
- open-daily-15-017: seed 1: both -> both (first fill 3512 ms, qualified 3855 ms); seed 2: both -> both (first fill 3003 ms, qualified 3169 ms)
- open-daily-15-023: seed 1: both -> both (first fill 2320 ms, qualified 2718 ms); seed 2: both -> both (first fill 2871 ms, qualified 3612 ms)
- open-daily-15-029: seed 1: both -> both (first fill 2938 ms, qualified 2938 ms); seed 2: both -> both (first fill 2706 ms, qualified 2706 ms)
- open-daily-15-035: seed 1: both -> both (first fill 3024 ms, qualified 3580 ms); seed 2: both -> both (first fill 2589 ms, qualified 2800 ms)
- themeless-15-001: seed 1: lacks JQ -> lacks QX (first fill 2864 ms); seed 2: lacks Q -> lacks Q (first fill 3911 ms)
- themeless-15-007: seed 1: lacks JQZ -> lacks QXZ (first fill 3884 ms); seed 2: no fill -> both (first fill 5602 ms, qualified 9014 ms)
- themeless-15-013: seed 1: lacks JQ -> no fill; seed 2: lacks QZ -> no fill
- themeless-15-019: seed 1: lacks Z -> lacks WY (first fill 2926 ms); seed 2: lacks XZ -> lacks Q (first fill 3033 ms)
- themeless-15-025: seed 1: no fill -> no fill; seed 2: no fill -> lacks Q (first fill 17659 ms)
- original-15-2: seed 1: both -> both (first fill 4284 ms, qualified 5430 ms); seed 2: both -> both (first fill 3261 ms, qualified 3670 ms)
- theme-rails-15-2: seed 1: both -> both (first fill 3960 ms, qualified 5683 ms); seed 2: both -> both (first fill 2902 ms, qualified 6325 ms)
- theme-rails-15-1-down: seed 1: both -> both (first fill 3127 ms, qualified 4027 ms); seed 2: both -> both (first fill 2529 ms, qualified 3035 ms)
- theme-rails-15-11-down: seed 1: lacks X -> lacks Q (first fill 3555 ms); seed 2: both -> both (first fill 4889 ms, qualified 16601 ms)
- themed-daily-15-006: seed 1: both -> both (first fill 2820 ms, qualified 2820 ms); seed 2: both -> both (first fill 3357 ms, qualified 3546 ms)
- themed-daily-15-012: seed 1: both -> both (first fill 2852 ms, qualified 3259 ms); seed 2: both -> both (first fill 3847 ms, qualified 9680 ms)
- themed-daily-15-018: seed 1: both -> both (first fill 4281 ms, qualified 4538 ms); seed 2: both -> both (first fill 2908 ms, qualified 3104 ms)
- themed-daily-15-024: seed 1: both -> both (first fill 3416 ms, qualified 3951 ms); seed 2: both -> both (first fill 3037 ms, qualified 5039 ms)
- themed-daily-15-030: seed 1: both -> both (first fill 3185 ms, qualified 7449 ms); seed 2: both -> both (first fill 3421 ms, qualified 4283 ms)
- themed-daily-15-036: seed 1: both -> both (first fill 3344 ms, qualified 3605 ms); seed 2: both -> both (first fill 4186 ms, qualified 4350 ms)
- themed-daily-15-042: seed 1: both -> lacks J (first fill 4399 ms); seed 2: both -> both (first fill 4221 ms, qualified 8198 ms)
- themed-daily-15-048: seed 1: both -> both (first fill 3045 ms, qualified 6084 ms); seed 2: both -> both (first fill 3082 ms, qualified 8938 ms)
- themed-daily-15-054: seed 1: both -> both (first fill 2955 ms, qualified 3306 ms); seed 2: both -> both (first fill 2675 ms, qualified 2820 ms)
- themed-daily-15-060: seed 1: both -> both (first fill 2884 ms, qualified 3128 ms); seed 2: both -> both (first fill 2463 ms, qualified 2667 ms)
- themed-daily-15-066: seed 1: both -> both (first fill 2632 ms, qualified 2901 ms); seed 2: both -> both (first fill 1829 ms, qualified 1948 ms)
- open-daily-15-002: seed 1: both -> both (first fill 1977 ms, qualified 2331 ms); seed 2: both -> both (first fill 3265 ms, qualified 3704 ms)
- open-daily-15-008: seed 1: both -> both (first fill 2407 ms, qualified 2593 ms); seed 2: both -> both (first fill 2183 ms, qualified 2848 ms)
- open-daily-15-014: seed 1: both -> both (first fill 2542 ms, qualified 2690 ms); seed 2: both -> both (first fill 2229 ms, qualified 2334 ms)
- open-daily-15-020: seed 1: both -> both (first fill 2832 ms, qualified 3030 ms); seed 2: both -> both (first fill 3293 ms, qualified 3752 ms)
- open-daily-15-026: seed 1: both -> both (first fill 2691 ms, qualified 2860 ms); seed 2: both -> both (first fill 2435 ms, qualified 2538 ms)
- open-daily-15-032: seed 1: both -> both (first fill 3208 ms, qualified 3372 ms); seed 2: both -> both (first fill 2878 ms, qualified 3101 ms)
- open-daily-15-038: seed 1: both -> both (first fill 5951 ms, qualified 9569 ms); seed 2: both -> both (first fill 5050 ms, qualified 8289 ms)
- themeless-15-004: seed 1: lacks Q -> lacks JQ (first fill 9605 ms); seed 2: lacks Q -> no fill
- themeless-15-010: seed 1: lacks JKQXZ -> lacks BJQVXZ (first fill 7706 ms); seed 2: lacks JQX -> lacks JQX (first fill 3300 ms)
- themeless-15-016: seed 1: lacks Q -> lacks QX (first fill 4225 ms); seed 2: lacks QZ -> lacks QZ (first fill 3733 ms)
- themeless-15-022: seed 1: no fill -> no fill; seed 2: no fill -> no fill
- themeless-15-028: seed 1: no fill -> lacks JQXZ (first fill 14008 ms); seed 2: lacks FJKQVZ -> lacks QXYZ (first fill 10466 ms)
