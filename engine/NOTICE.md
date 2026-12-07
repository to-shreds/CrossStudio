# Hybrid filling engine provenance

The vendored TypeScript files are copied unmodified from [Crosshare](https://github.com/crosshare-org/crosshare), commit `cab5517f42e379e09ecc0fcc88b172db8f42cb0f`. Crosshare is licensed under the GNU Affero General Public License, version 3. The full license is in `vendor/crosshare/LICENSE`. Crosshare contributors retain their copyright. Crossword Studio modifications are licensed under the same license.

Upstream source paths are `app/lib/Autofiller.ts`, `app/lib/autofillGrid.ts`, `app/lib/WordDB.ts`, `app/lib/gridBase.ts`, and `app/lib/bitArray.ts`.

`build.mjs` reproducibly adapts those files and bundles them with `src/adapter.js`, `src/witness.js`, and the shared original `scripts/data/familiarity.js` policy helper. It fails if an expected upstream patch no longer matches. No package manager or external build dependency is needed; the build uses Node.js 24’s TypeScript transform.

## Current production search

`src/witness.js` is original Crossword Studio code. It performs exact constraint propagation and search over the same Crosshare word database: crossing-letter arc consistency, elimination of repeated answers, selection of the slot with the fewest remaining words, and bounded cooperative search through actual word assignments. BigInt masks encode candidate sets. It returns only complete grids; it does not estimate that a partial position is likely to work.

This witness search runs first because measurements of the original Crosshare algorithm showed slow cases under the strict clean vocabulary profile, especially on larger grids. Once it finds a complete result and the separate validator accepts it, Crosshare’s score-based optimizer continues in the background. The original source search remains available through `strategy: "crosshare"` for comparison. The default strategy is `hybrid`.

The Python script `tools/generate-fixture.py` is a separate test-fixture generator. Its timings are not measurements of the Android app. Final runtime benchmark records identify the exact JavaScript runtime and vocabulary profile.

## Adaptations

* Remove React hooks, IndexedDB persistence, and browser loading from WordDB; retain the upstream bitmap index, matching routines, and score costs.
* Supply the small grid constants and direction enum used by the standalone engine.
* Clear memoized matching results whenever the dictionary changes. Limit each matching cache to 2,000 entries.
* Reject a duplicate answer created by completing a crossing, as well as duplicates chosen directly by the solver.
* Make the existing solver’s search loop cooperative using a generator. It yields at entry boundaries and every eight candidate visits, preserving its ordering, score bounds, subdivision, continuations, and limited-discrepancy backtracking. A step has a requested time budget, not a hard deadline; a single candidate operation or garbage collection can exceed it.
* Support seeded randomness for reproducible tests and alternative fills.
* Add a JSON boundary with revision tagging, strict dictionary filtering before indexing, explicit bans, structural checks, independently checked complete witnesses, and truthful search states.
* On a manual edit, optionally use the last full witness as a repair hint. The same solver tries up to three expanding neighborhoods, each with a 250 ms search allowance, then resumes an unrestricted search using only the actual manual letters. Every repair result is checked against the original manual grid and dictionary. A failed local search never establishes global impossibility.
* Restart a slow global feasibility attempt with another deterministic random seed, alternating previous-fill word preferences, initially after one second of search work. The allowance doubles every four attempts. This addresses measured seed-dependent cold fills and edit cases. A restart never proves impossibility or releases a manual constraint.

The optimizer is an adaptation of the Crosshare algorithm. No Rust engine is used. A timed-out or bounded search is not presented as global unsatisfiability. The adapter reports `impossible` only for a direct contradiction, such as an unfinished slot with zero matching eligible words or duplicate fixed answers, or when the exact unrestricted feasibility finder has exhausted every remaining candidate assignment. A failed local repair never establishes global impossibility.

## Vocabulary and manual entries

The dictionary supplies original editorial scores. Minimum score and banned words are hard filters for automatically generated answers. Crosshare’s original four cost bands are retained after filtering. Thus, entries scoring 50 or higher all share its highest cost band; this first build does not yet provide a richer editorial optimizer within that band.

The default Android Familiar profile adds an independent word-frequency token model and a small editorial exception list. The shared helper admits familiar whole words and conservatively segmented phrases. Source dictionary scores remain unchanged. The source crossword list, frequency-derived token model, and editorial exceptions remain separate assets with separate notices in `data/`; their intersection is computed in memory. This gate reduces obscure fill but cannot establish universal familiarity or editorial quality. Constructors may choose the broader source Clean or Broader profile explicitly, and may ban any additional unwanted answer.

Fully manual entries are explicit constructor choices and may be outside the dictionary, including theme answers. The validator records these as manual exceptions. A newly generated crossing may never use that exception. No automatic result is accepted unless every generated answer is eligible, every manual letter and block is preserved, the grid is complete, and answers do not repeat.

## Build and test

Run `node engine/build.mjs` from the project root, followed by `node --test engine/tests/engine.test.mjs`. The distributable JavaScript file is `engine/dist/crossword-engine.js`. Build output and benchmark records must distinguish host measurements from Android device measurements.

`node engine/benchmark.mjs <fixture.json> ...` benchmarks actual cold searches using Familiar, score 50, and the current default exclusions. `CROSSWORD_PROFILE=clean` explicitly selects the source Clean comparison profile. `CROSSWORD_SEED` selects a reproducible seed. The records include SHA-256 hashes of the bundle and every vocabulary input. `engine/edit-benchmark.mjs` measures repeated manual edits toward a second valid fill, while giving the solver only the preceding witness as a repair hint.
