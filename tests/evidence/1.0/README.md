# 1.0 evidence

Host measurements from a 4-core cloud session host with Node 24.22.3 (not a phone), December 8, 2026. docs/VERIFICATION.md ("1.0 checks") summarizes them.

- `standard-traces-result.json`, `standard-traces.json`: the 46 frozen fixed-seed Standard traces rerun on the final 1.0 engine and compared with `tests/evidence/0.4.0/baseline/standard-0.3.0-summary.json` (`python3 tooling/fill_baseline.py traces ...`). All match.
- `policy-benchmark/*.json`: `engine/tools/policy-benchmark.mjs` with the app's profile (Familiar words, minimum score 50). `legacy15`/`legacy21` are Standard scoring with no requirements, measured with 10 s of optimizing after the first fill as the app runs it; `quick*`, `balanced*` and `best*` are Advanced with pangram and repeated words required at 20, 30 and 60 s. `advnopolicy` is Advanced without requirements on the two slowest 15 × 15 cases. Three configurations ran at a time on the 4-core host.
- `theme-generator/familiar.json`, `theme-generator/clean.json`: `engine/tools/theme-generator-benchmark.mjs`, the app's "About 3 minutes" request on six theme sets, with independent geometry and wordlist checks of every built layout and fill.
- `summary.json`: the aggregates of both benchmarks.

Reproduce from a checkout after `node engine/build.mjs`, for example `node engine/tools/policy-benchmark.mjs --layouts open-15-2,original-15-1 --seeds 1,2,3 --intensity balanced --budget 30000 --out out.json` or `node engine/tools/theme-generator-benchmark.mjs --vocabulary familiar --out out.json`.
