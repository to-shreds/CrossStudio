# Restoring ordinary crossword construction

The actual shipped 1.1.1 gallery and its model both reproduced zero Curated NYT themeless daily layouts. Its default held back all 36 matches. Persisting the starter-only checkbox additionally made the count say zero hidden. In the recovered gallery all 36 appear in Recommended order and 23 have checked starters. The NYT themeless limit remains 72 entries. An empty audit, favorites, numeric filters and saved starter-only preferences have separate regression cases.

## Matched search

The eight [cases](matched-cases.json) are the same daily, Sunday, held-out and constrained geometries used in the 1.1.1 editorial comparison. Six are cold and two contain specified entries. Advanced Curated, both requirements, seed 11, Quick and CPU budgets of 15 seconds for daily and 40 seconds for Sunday were identical. Every completion was reconstructed and judged independently.

| Eight searches | Released 1.1.0 reference | Released 1.1.1 rerun | 1.1.2 |
|---|---:|---:|---:|
| Valid complete fills | 8 | 3 | 8 |
| All 26 letters and no strict repeat | 7 | 3 | 6 |
| Invalid fills | 0 | 0 | 0 |
| Median total CPU-clock time | 4.16 s | 13.30 s | 3.17 s |
| Peak host process RSS | 682 MiB | 419 MiB | 926 MiB |

The 1.1.2 fills included YOULOOKFAMILIAR, EXITSTRATEGY, ANGERMANAGEMENT and ZEBRAMUSSEL. WIDECUT, ARAGONES, TRIS, CDR and STE are still editorial tradeoffs. The seven owner-rejected answers remain ineligible in all four automatic profiles, including when preferred. Eight entries flagged in the earlier grid review receive a soft Advanced ranking penalty. User ratings, manual entries, locks and required words keep their original precedence. The full answer lists and timings are available in the raw grid records. Time and process peak memory are host measurements. Counts of qualifying fills can vary within a CPU allowance. The previous published 1.1.1 run found three fills and two qualified. [Older comparison](../1.1.1/EDITORIAL.md) · [1.1.1 evaluated sample](matched-1.1.1.json) · [1.1.2 evaluated sample](matched-1.1.2.json)

## Gallery starters

The 288 layout geometries are byte-identical to 1.1.0 and 1.1.1. The checker reviewed archived rows from both tags against the current engine, current word data, exclusions, repeats, pangram and geometry. The Sunday manual-practice layout needed a new solution that agreed with its opening CONSTANTS and DOESSHOTS. Two fresh seeded solves supplied candidate rows. The full set now has 233 Curated starter layouts, 149 daily and 84 Sunday. Of those, 211 meet both requirements. Familiar has 155 and Clean 256. The audit contains 344 distinct stored starters across all profiles. Unknown layouts carry no inherited cold-search labels. [Sunday candidate rows](manual-sunday.json)

Reproduce the checked audit with `node engine/build.mjs`, export `fixtures/layout-audit.json` from the v1.1.0 and v1.1.1 tags to two separate files, then run `node engine/tools/recheck-starters.mjs <1.1.0-audit> fixtures/layout-audit.json <1.1.1-audit> tests/evidence/1.1.2/manual-sunday.json`. Verify it with `node engine/tools/gallery-audit.mjs --verify fixtures/layout-audit.json`. To reproduce the search comparison, use `engine/tools/bench.mjs --clock cpu` with the recorded case set and configuration, then `engine/tools/bench-evaluate.mjs` on its results. Warm gallery openings count separately from cold solves.
