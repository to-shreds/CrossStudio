# Construction fixtures

The default templates and test positions are original project-generated grids. They are construction examples without clues, not finished newspaper puzzles or recreations of copyrighted newspaper grids.

## Shipped templates

`templates.json` is the authoritative app format. Its rows use `#` for a block and `.` for an empty square. Benchmark and engine fixtures instead use a period for a block and a space for an empty square. The builder performs this conversion explicitly.

| Template | Dimensions | Blocks | Answers | Answer lengths | Reference |
| --- | --- | --- | --- | --- | --- |
| Daily 15 | 15×15 | 40 | 78 | 3–8 | `benchmarks/daily15-reviewed.json` |
| Sunday 21 | 21×21 | 76 | 144 | 3–9 | `benchmarks/sunday21-reviewed.json` |
| Sunday practice | 21×21 | 76 | 144 | 3–9 | Same Sunday reference with two manually fixed sample entries |

Each block pattern has 180-degree rotational symmetry, connected white squares, no answer shorter than three letters, and a crossing in both directions for every letter. Both final reference completions use the default Familiar profile: original source scores of at least 50, the separately licensed frequency gate, and all 123 starter exclusions. Every entry is unique. There are no manually exempted entries in these references.

The reference rows are cached evidence and optional warm-start hints. They must pass the active profile and current manual constraints before use. They must never be rendered as a new successful search without validation, used as manual constraints, or used to fake a response to an edit. The engine performs actual constraint search after changes and independently validates every published completion.

The Sunday practice entries are sample anchors. They are not presented as a coherent theme. The broader dictionary and engine support answers through 21 letters; these two chosen default patterns do not themselves exercise a 21-letter slot.

## Evidence and performance scope

Both final references were found by the production hybrid JavaScript engine on the host, from blank manual grids. The selected reference witnesses came from earlier seed2 runs: 265 ms for Daily and 1,183 ms for Sunday. After the engine added bounded randomized restarts, the final bundle `c2248235f831209ee2416e14274b2b19b284573d3dd57e24b8b5f6b9aac0fbfd` was measured again from blank grids with seed1. It found a complete Daily fill in 308 ms and a complete Sunday fill in 2,532 ms. The current evidence is `engine/benchmarks/latest-familiar-1.json`.

The earlier Sunday seed1 run that remained searching after 30 seconds is historical evidence from before the restart change, retained in `engine/benchmarks/before-restarts-cold-familiar-1.json`. It is not the current cold-search result. All these measurements are host Node/V8 timings, not Android device guarantees. Search order and the particular manual constraints can still materially change completion time.

`benchmarks/independent-validation.json` records the separate Python verification of geometry, fixed letters, duplicates, source scores, bans, and complete eligibility. The Python verifier calls the shared familiarity policy to avoid diverging from the exact model used in production, then independently extracts and checks every Across and Down answer.

Exactly 12 production edit results were also independently validated against the final bundle and asset hashes: six Daily edits and six Sunday edits. Every full completion preserved the accumulated manual letters and passed the same geometry, uniqueness, score, ban, and familiarity checks. Daily edits took 6–420 ms; Sunday edits took 304–9,103 ms on the host. The slow Sunday case is a real limitation of this version. Full evidence appears in `engine/benchmarks/live-edits-familiar-15.json` and `engine/benchmarks/live-edits-familiar-21.json`; the independent audit is `benchmarks/live-edit-independent-validation.json`.

Earlier benchmark files deliberately remain as historical experiments. They include broader source-Clean fills, unsuccessful cold searches, and separate Python fixture-generation results. They must not be mistaken for current default-profile performance or quality. The two `*-reviewed.json` files and `templates.json` identify the final references.

## Functional positions

`scenarios.json` indexes eight 15×15 and 21×21 positions: two anchored entries, dispersed manual entries, a genuinely unresolved upper-left region in a mostly complete puzzle, and a direct dictionary contradiction. Every positive case includes a real independently checked completion. Every negative case has an unfinished slot with a verified impossible prefix; the fixture deliberately avoids treating a complete custom theme answer as an invalid automatic word.

`edit-histories.json` indexes two rapid-edit histories, one for each supported size. They begin with a real full warm witness and type the letters of a different real complete fill into a selected entry. Every intermediate manual position has a known completion. The histories test preservation of manual letters, disposal of stale results, and the distinction between suggested and fixed letters. They do not guarantee instant completion for every intermediate position.

`microcases.json` contains a separate microscopic test dictionary and 3×3 grids for exact correctness checks. It is not the app’s dictionary and is not offered as a user template. Its cases distinguish a real completion, a changed manual word, direct infeasibility, explicit threshold relaxation, an overriding ban, and rapid revision changes.

## Reproduction

Run the scripts from the repository root with Python3 and Node available. `generate_templates.py` and `generate_open_patterns.py` reproduce the selected patterns from their saved seeds. `benchmark_familiar.mjs` performs actual production searches under the Familiar profile. `build_fixtures.py` publishes the selected reviewed witnesses, `build_edit_histories.py` constructs the rapid histories, and `verify_scenarios.py` verifies their content.

The optional independent CSP in `engine/tools/generate-fixture.py` was used to obtain additional test witnesses. Such witnesses are labeled as fixture-generated. They do not establish production search speed. Its optional fourth argument accepts a temporary internal allowlist created from the shared frequency policy. Do not redistribute that combined list or the temporary wordfreq build environment.
