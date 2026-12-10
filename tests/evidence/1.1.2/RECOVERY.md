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

## Additional cold starts and local construction

We also tested every matching NYT themeless daily layout without a bundled Curated starter, a deliberately more difficult group than the eight matched cases. Under Advanced Curated, Quick, both requirements and seed 31, 1 of 13 completed and none met both requirements. The completed grid missed GJQXY and repeated the RACE family. The other 12 reached the search allowance. These layouts remain visible with their unverified status. The 23 bundled starters are the dependable starting choice. Two known-solvable one-square Repairs kept 182 daily and 362 Sunday letters. Improve Around This Square raised daily mean quality from 72.6 to 73.9 and removed a strict repeat on Sunday. Each witness and protected area was checked independently. [All cases, fills and validations](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/artifacts/Crossword-Studio-1.1.2-Additional-checks.json)

## Gallery starters

The 288 layout geometries are byte-identical to 1.1.0 and 1.1.1. The checker reviewed archived rows from both tags against the current engine, current word data, exclusions, repeats, pangram and geometry. The Sunday manual-practice layout needed a new solution that agreed with its opening CONSTANTS and DOESSHOTS. Two fresh seeded solves supplied candidate rows. The full set now has 233 Curated starter layouts, 149 daily and 84 Sunday. Of those, 211 meet both requirements. Familiar has 155 and Clean 256. The audit contains 344 distinct stored starters across all profiles. Unknown layouts carry no inherited cold-search labels. [Sunday candidate rows](manual-sunday.json)

Reproduce the checked audit with `node engine/build.mjs`, export `fixtures/layout-audit.json` from the v1.1.0 and v1.1.1 tags to two separate files, then run `node engine/tools/recheck-starters.mjs <1.1.0-audit> fixtures/layout-audit.json <1.1.1-audit> tests/evidence/1.1.2/manual-sunday.json`. Verify it with `node engine/tools/gallery-audit.mjs --verify fixtures/layout-audit.json`. To reproduce the search comparison, use `engine/tools/bench.mjs --clock cpu` with the recorded case set and configuration, then `engine/tools/bench-evaluate.mjs` on its results. Warm gallery openings count separately from cold solves.

## Practical construction

The hardware-rendered Android activity opened each checked gallery template through its production `fromTemplate` method. The production engine accepted all 900 layout/profile pairs at the opening revision. A separate evaluator reconstructed all Across and Down answers, checked structure and vocabulary, and compared every candidate to the hint supplied by the activity. Broader shares Clean's 256 checked layouts. [Before](gallery-1.1.1.png) · [After](gallery-1.1.2.png)

On the 68-entry `themeless-15-001`, the 78-entry `open-15-2`, and the Sunday `original-21-4`, the constructor received a blank grid with its opening hint discarded. Background fill found a checked solution. The New fill toolbar produced a different checked grid, Keep word advanced, and erasing one gray square made a partial draft. The draft survived reopening. Fill missing completed the hole while keeping every retained square, and Undo returned to the same partial draft. The independent evaluator accepted all nine resulting grids. These activity runs use host Android rendering and the actual Javet worker. The separate production-signed upgrade is exercised on an Android emulator.

To repeat, run `tooling/ui_shots.sh recovery-gallery@narrow recovery-starters construction-themeless-15-001 construction-open-15-2 construction-original-21-4`, followed by `node engine/tools/check-gallery-openings.mjs build/ui-shots`. The evidence from the engine samples is independent of these UI runs and of the gallery opening hints.

## Autoclue with an empty cache

The released action read only the in-memory cache. With a complete 70-entry `original-15-1`, no authored clues and no reference history, the new activity distinguishes 70 answers awaiting lookup from 70 histories with no eligible wording. Selecting a local Ginsberg `cluedata` file enables an offline scan of every eligible answer. The test fixture contains only generated test wording in the original binary format. On the daily it produced 30 exact and 40 nearest matches. On `original-21-4` it produced 77 exact and 67 nearest. The narrow Android activity applied all 70 as one edit, undid, redid, reopened the project and rerolled one entry. No archive is included in the APK. No full third-party binary was downloaded or tested.

A separately controlled single-answer transport started at zero cached answers, handled 70 and 144 unique answers serially and produced 35/35 and 72/72 exact/nearest matches. The tests check skips for existing and cached clues, repeated answers, spacing, cancellation, late results, offline/rate-limit failure, provenance, and undo/reopen. One real public APPLE reference returned 493 rows, 55 marked NYT. Whole-puzzle requests to the live Crosshare service remain disabled. The adapter accepts missing histories in a single invocation for sources that support it. The external service's bulk-use terms could not be verified. The comparable xd public records expose only publication year. [Reference source and restrictions](../../../docs/CLUES-AND-AI.md)

A live empty-cache single-entry test ran the production Java HTTP parser, selection and storage path for public APPLE. One HTTP 200 response yielded 378 distinct usable rows, including 53 NYT rows. A Wednesday clue retained the recorded 2014 year and seven uses after reopening. A separate 83,249,985-byte synthetic local file with 3,000,002 records was queried in 0.55 seconds on a host JVM limited to 48 MiB of heap. These are host measurements.

A source-format boundary test matched the original unsigned 16-bit frequency, difficulty and year fields. The first reader dropped a row with 65,535 uses. The corrected reader retained it as Monday and retained a 10,000-use Saturday row with aggregate difficulty 60,000. Combining 36,000 records also retained Saturday when their aggregate difficulty exceeded a signed 32-bit integer.
