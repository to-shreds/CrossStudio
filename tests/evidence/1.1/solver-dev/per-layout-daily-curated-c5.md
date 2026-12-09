### Daily sample, Curated, seeds 1 and 2: candidate c5 against base

Base `base-daily-curated` (engine 12f77f74318b), candidate `c5-daily-curated` (engine bbd18fab2e79).

| Engine | Runs | Median start call | Filled | Pangram | No strict repeat | Both | Median first fill | p95 first fill | Median time to qualify | Largest step | Mean quality | Weak answers per fill | Reported impossible | Peak RSS |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| base, all seeds | 108 | 2,282 ms | 102 (94.4%) | 79 | 102 | 79 (73.1%) | 2,452 ms | 6,885 ms | 3,231 ms | 73 ms | 64.2 | 3.7 | 0 | 708 MB |
| candidate, all seeds | 108 | 2,876 ms | 102 (94.4%) | 86 | 102 | 86 (79.6%) | 3,102 ms | 6,031 ms | 3,461 ms | 47 ms | 64.1 | 4.0 | 0 | 698 MB |
| base, seed 1 | 54 | 2,306 ms | 51 (94.4%) | 41 | 51 | 41 (75.9%) | 2,486 ms | 7,180 ms | 3,246 ms | 56 ms |  |  | 0 | 694 MB |
| candidate, seed 1 | 54 | 2,989 ms | 51 (94.4%) | 43 | 51 | 43 (79.6%) | 3,145 ms | 6,031 ms | 3,519 ms | 37 ms |  |  | 0 | 698 MB |
| base, seed 2 | 54 | 2,261 ms | 51 (94.4%) | 38 | 51 | 38 (70.4%) | 2,439 ms | 6,885 ms | 3,231 ms | 73 ms |  |  | 0 | 708 MB |
| candidate, seed 2 | 54 | 2,796 ms | 51 (94.4%) | 43 | 51 | 43 (79.6%) | 2,999 ms | 13,618 ms | 3,393 ms | 47 ms |  |  | 0 | 662 MB |

Runs that meet both requirements with the candidate and not with base: 10. The reverse: 3.
Runs filled by the candidate and not by base: 2 (themeless-15-013@2, themeless-15-004@2). The reverse: 2 (themeless-15-007@2, themeless-15-025@2).
First fill on the 100 runs both filled: base median 2,446 ms, candidate median 3,088 ms; candidate later on 86, earlier on 14.
Time to qualify on the 76 runs both qualified: base median 3,173 ms, candidate median 3,338 ms; candidate later on 45, earlier on 31.

Per layout (base -> candidate, one entry per seed):

- open-15-2: seed 1: both -> both (first fill 2712 ms, qualified 2712 ms); seed 2: both -> both (first fill 2699 ms, qualified 2802 ms)
- original-15-5: seed 1: both -> both (first fill 3058 ms, qualified 4615 ms); seed 2: lacks Z -> both (first fill 2911 ms, qualified 6640 ms)
- theme-rails-15-9: seed 1: both -> both (first fill 3830 ms, qualified 4821 ms); seed 2: both -> both (first fill 2721 ms, qualified 3229 ms)
- theme-rails-15-4-down: seed 1: both -> both (first fill 3254 ms, qualified 9834 ms); seed 2: both -> lacks Q (first fill 2729 ms)
- themed-daily-15-003: seed 1: both -> both (first fill 3226 ms, qualified 3486 ms); seed 2: both -> both (first fill 2085 ms, qualified 2366 ms)
- themed-daily-15-009: seed 1: both -> both (first fill 3088 ms, qualified 3088 ms); seed 2: both -> both (first fill 2921 ms, qualified 3130 ms)
- themed-daily-15-015: seed 1: both -> both (first fill 3252 ms, qualified 3714 ms); seed 2: both -> both (first fill 3143 ms, qualified 3432 ms)
- themed-daily-15-021: seed 1: both -> both (first fill 3022 ms, qualified 3317 ms); seed 2: both -> both (first fill 2620 ms, qualified 2741 ms)
- themed-daily-15-027: seed 1: both -> both (first fill 2971 ms, qualified 3249 ms); seed 2: both -> both (first fill 3303 ms, qualified 3555 ms)
- themed-daily-15-033: seed 1: both -> both (first fill 2869 ms, qualified 5207 ms); seed 2: both -> both (first fill 3540 ms, qualified 4366 ms)
- themed-daily-15-039: seed 1: both -> both (first fill 3530 ms, qualified 3871 ms); seed 2: both -> both (first fill 2850 ms, qualified 3015 ms)
- themed-daily-15-045: seed 1: both -> both (first fill 3081 ms, qualified 4008 ms); seed 2: both -> both (first fill 2442 ms, qualified 2583 ms)
- themed-daily-15-051: seed 1: both -> both (first fill 2946 ms, qualified 3286 ms); seed 2: both -> both (first fill 2669 ms, qualified 3041 ms)
- themed-daily-15-057: seed 1: both -> both (first fill 2654 ms, qualified 6751 ms); seed 2: lacks QX -> both (first fill 3267 ms, qualified 11536 ms)
- themed-daily-15-063: seed 1: lacks Q -> both (first fill 3102 ms, qualified 11696 ms); seed 2: lacks Q -> both (first fill 3882 ms, qualified 13663 ms)
- themed-daily-15-069: seed 1: both -> both (first fill 2808 ms, qualified 2929 ms); seed 2: both -> both (first fill 3241 ms, qualified 3475 ms)
- open-daily-15-005: seed 1: both -> both (first fill 2757 ms, qualified 2927 ms); seed 2: both -> both (first fill 2884 ms, qualified 3072 ms)
- open-daily-15-011: seed 1: both -> both (first fill 2963 ms, qualified 3338 ms); seed 2: both -> both (first fill 2708 ms, qualified 3278 ms)
- open-daily-15-017: seed 1: both -> both (first fill 2664 ms, qualified 3069 ms); seed 2: both -> both (first fill 2964 ms, qualified 3070 ms)
- open-daily-15-023: seed 1: both -> both (first fill 3145 ms, qualified 3461 ms); seed 2: both -> both (first fill 2684 ms, qualified 3252 ms)
- open-daily-15-029: seed 1: both -> both (first fill 2425 ms, qualified 2425 ms); seed 2: both -> both (first fill 2558 ms, qualified 2558 ms)
- open-daily-15-035: seed 1: both -> both (first fill 2416 ms, qualified 3026 ms); seed 2: both -> both (first fill 3394 ms, qualified 4089 ms)
- themeless-15-001: seed 1: lacks QX -> lacks JQ (first fill 3493 ms); seed 2: lacks Q -> lacks Q (first fill 4376 ms)
- themeless-15-007: seed 1: lacks JQ -> lacks JQZ (first fill 4620 ms); seed 2: lacks QZ -> no fill
- themeless-15-013: seed 1: both -> lacks JQ (first fill 6031 ms); seed 2: no fill -> lacks QZ (first fill 15596 ms)
- themeless-15-019: seed 1: lacks Q -> lacks Z (first fill 2985 ms); seed 2: both -> lacks XZ (first fill 4002 ms)
- themeless-15-025: seed 1: no fill -> no fill; seed 2: lacks QX -> no fill
- original-15-2: seed 1: both -> both (first fill 3818 ms, qualified 5054 ms); seed 2: both -> both (first fill 3170 ms, qualified 3467 ms)
- theme-rails-15-2: seed 1: both -> both (first fill 3732 ms, qualified 5663 ms); seed 2: lacks Q -> both (first fill 3064 ms, qualified 6271 ms)
- theme-rails-15-1-down: seed 1: both -> both (first fill 2591 ms, qualified 3519 ms); seed 2: both -> both (first fill 2807 ms, qualified 3656 ms)
- theme-rails-15-11-down: seed 1: lacks Z -> lacks X (first fill 3952 ms); seed 2: lacks Q -> both (first fill 4974 ms, qualified 8821 ms)
- themed-daily-15-006: seed 1: both -> both (first fill 3283 ms, qualified 3283 ms); seed 2: both -> both (first fill 3125 ms, qualified 3393 ms)
- themed-daily-15-012: seed 1: lacks Q -> both (first fill 3067 ms, qualified 3541 ms); seed 2: lacks Q -> both (first fill 2539 ms, qualified 3547 ms)
- themed-daily-15-018: seed 1: both -> both (first fill 3516 ms, qualified 3690 ms); seed 2: both -> both (first fill 2999 ms, qualified 3177 ms)
- themed-daily-15-024: seed 1: both -> both (first fill 3172 ms, qualified 4138 ms); seed 2: both -> both (first fill 3823 ms, qualified 6099 ms)
- themed-daily-15-030: seed 1: both -> both (first fill 2409 ms, qualified 5645 ms); seed 2: both -> both (first fill 2937 ms, qualified 3455 ms)
- themed-daily-15-036: seed 1: both -> both (first fill 2327 ms, qualified 2627 ms); seed 2: both -> both (first fill 2672 ms, qualified 2833 ms)
- themed-daily-15-042: seed 1: lacks Q -> both (first fill 5389 ms, qualified 8453 ms); seed 2: lacks J -> both (first fill 5865 ms, qualified 9642 ms)
- themed-daily-15-048: seed 1: both -> both (first fill 4015 ms, qualified 7118 ms); seed 2: both -> both (first fill 3470 ms, qualified 6443 ms)
- themed-daily-15-054: seed 1: both -> both (first fill 3195 ms, qualified 3407 ms); seed 2: both -> both (first fill 3863 ms, qualified 4138 ms)
- themed-daily-15-060: seed 1: both -> both (first fill 2967 ms, qualified 3201 ms); seed 2: both -> both (first fill 2810 ms, qualified 3014 ms)
- themed-daily-15-066: seed 1: both -> both (first fill 2794 ms, qualified 3015 ms); seed 2: both -> both (first fill 2471 ms, qualified 2726 ms)
- open-daily-15-002: seed 1: both -> both (first fill 3165 ms, qualified 3790 ms); seed 2: both -> both (first fill 2827 ms, qualified 3270 ms)
- open-daily-15-008: seed 1: both -> both (first fill 2751 ms, qualified 3068 ms); seed 2: both -> both (first fill 3217 ms, qualified 3857 ms)
- open-daily-15-014: seed 1: both -> both (first fill 3303 ms, qualified 3553 ms); seed 2: both -> both (first fill 3506 ms, qualified 3657 ms)
- open-daily-15-020: seed 1: both -> both (first fill 3663 ms, qualified 3924 ms); seed 2: both -> both (first fill 2818 ms, qualified 3167 ms)
- open-daily-15-026: seed 1: both -> both (first fill 3174 ms, qualified 3317 ms); seed 2: both -> both (first fill 2857 ms, qualified 3079 ms)
- open-daily-15-032: seed 1: both -> both (first fill 2753 ms, qualified 2935 ms); seed 2: both -> both (first fill 2710 ms, qualified 2917 ms)
- open-daily-15-038: seed 1: both -> both (first fill 5373 ms, qualified 7488 ms); seed 2: both -> both (first fill 5137 ms, qualified 6459 ms)
- themeless-15-004: seed 1: lacks J -> lacks Q (first fill 6850 ms); seed 2: no fill -> lacks Q (first fill 13618 ms)
- themeless-15-010: seed 1: lacks JQXZ -> lacks JKQXZ (first fill 10886 ms); seed 2: lacks FQX -> lacks JQX (first fill 4229 ms)
- themeless-15-016: seed 1: lacks Q -> lacks Q (first fill 5572 ms); seed 2: lacks Q -> lacks QZ (first fill 4646 ms)
- themeless-15-022: seed 1: no fill -> no fill; seed 2: no fill -> no fill
- themeless-15-028: seed 1: no fill -> no fill; seed 2: lacks JQVXZ -> lacks FJKQVZ (first fill 16441 ms)
