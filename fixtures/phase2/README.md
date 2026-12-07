# Phase 2 engine evidence

These fixtures exercise physical multi-letter rebus cells and the distinction between checked layout geometry and an actual complete fill. All recorded full fills use the shipped Familiar profile, source score threshold 50, and default exclusions. They contain no manual vocabulary exceptions.

`rebus-15.json` places the token OCKET in one cell. The crossing answers are SOCKETS and ROCKETMAN. `rebus-21.json` places RATE in one cell, crossing CUTRATE and FLATRATE. Each file contains an otherwise empty `cells` grid, a `nearCompleteCells` test that leaves the two crossing entries open, and a separately checked full `solution`. These are literal letter-sequence rebuses: a single token is read identically in both directions. The files preserve the 15 × 15 and 21 × 21 physical dimensions.

Reproduce them with `node scripts/data/build_rebus_fixtures.mjs`. The generator considers a replacement only when both new answers and every unchanged answer remain in the production Familiar vocabulary, and all answers remain distinct. It reads source vocabulary and the Familiar gate directly rather than asking the engine whether its own solution is valid.

`catalog-open-15-4.json` is an actual cold-fill witness for the 74-word original preset `open-15-4`. The catalog builder incorporates this evidence into `fixtures/layout-catalog.json`. Other nonstarter geometries remain `fillVerified:false` unless a corresponding verified fixture is supplied. A bounded unsuccessful run is not evidence that a layout cannot be filled.

## Reproduction

From the project root:

```sh
python3 scripts/data/build_layout_catalog.py
node engine/build.mjs
node --test engine/tests/engine.test.mjs engine/tests/phase2.test.mjs
node engine/phase2-benchmark.mjs
node engine/tools/verify-phase2.mjs
```

`engine/benchmarks/phase2.json` records the exact engine and vocabulary hashes, host Node/V8 timings, complete solutions when found, and unresolved search states. `engine/benchmarks/phase2-independent.json` checks every completed benchmark, rebus fixture, and catalog reference using a separate physical-cell extractor and direct source eligibility checks.

The theme benchmark deliberately asks for answers from a different valid fill than the supplied warm starter: STRING with CARTOON as the central revealer for Daily 15, and ARTFORM with TRASHCANS as the central revealer for Sunday 21. The old reference is incompatible with these assignments, so success requires a newly checked complete fill. The benchmark requests one result, seed 2, 5 seconds per assignment, 12 assignments, and a 30-second overall allowance. It disables hard theme symmetry because each demonstration has a single non-revealer answer.

The standard benchmark also tests cold rebus solving, a nearly completed grid, and adding a rebus to an existing ordinary complete grid. Cold 21 × 21 solving may remain unresolved at the 20-second benchmark limit even when a nearby previous fill repairs quickly. These host measurements do not establish Android response times or guarantee immediate completion for arbitrary input.

`engine/catalog-benchmark.mjs` produced the cold catalog exploration in `engine/benchmarks/catalog-phase2.json`. `engine/catalog-repair-fixtures.mjs` records a separate bounded attempt to create a smaller-word-count Sunday reference. The latter found no new fixture. Those reports retain the engine hashes actually used for each historical run; they are not relabeled as measurements of a later bundle.
