# NOTES: REVIEW-ENGINE (wave 3)

Start: Wed Dec  9 20:13:33 UTC 2026 (`date -u`). Branch `wt/review-engine` from d186265.

## Status

- bench.mjs (b4a0a44) read in full: no defect found that changes what a release run measures (details below).
- bench-evaluate.mjs: two defects in the impossibility check, fixed with tests (RE-1, RE-2).
- Engine: brute-force API fuzz on new seeds (0 failures), 1.0-path comparison against the 1.0.0 bundle.

## Findings

| id | severity | where | how shown | status |
|---|---|---|---|---|
| RE-1 | major (evaluator) | engine/tools/bench-evaluate.mjs checkImpossible, pools0 | engine/tests/bench-evaluate.test.mjs test 1: a wholly locked answer outside the profile made the check "confirm" a false impossible claim ("the fixed letters leave some answer with no word") | fixed |
| RE-2 | major (evaluator) | engine/tools/bench-evaluate.mjs checkImpossible, letters() | test 2: a lettering that repeats an answer (word square ABC/BDE/CEF) was taken as a fill and "refuted" a true impossible claim | fixed |
| RE-3 | minor (info) | engine/src/policy.js classifier, 1.0 request path | .probes/legacy-leak.mjs: a 1.0-shaped request (no solver 2) WITH a policy and duplication require gives a different trajectory than 1.0.0 (visits 3493 vs 3361, same final fill); with duplication off it is identical. Cause: the 1.1 repeat classifier (C6, intended). The app never sends a 1.0 request with a policy (FillRequest.java:123 adds solver 2 with every policy). | open, no change proposed |

## bench.mjs review (b4a0a44, used by the release runs)

- Same case for both engines: same cells (blocks and locked letters), seed, profile arguments, scoring flag, policy (with budgetMs) and banned list; typed rows go as fixed cells to any engine without the lock model and as hints to a request with extra.solver 2 (queue-e1.sh passes extra {solver:2} on every E1 policy run). Typed rows contain every locked letter and block of the case rows (checked on all 18 typed/edited cases of constrained.json: 0 mismatches).
- CPU clock: Date is replaced inside each engine context before the bundle runs (constructor without arguments and Date.now); neither bundle uses performance.now or any other clock (grep: 0 uses). Both engines set their deadline after ensureProfile (1.0.0 adapter start, 1.1 adapter start line 786/792); 1.1 additionally pays prepareLexicon inside its allowance.
- Bench loop limit is budget plus max(5 s, 25%) grace for both; the engines stop on their own deadline.
- No defect found that changes what a run measures.

## Measurements (command, result)

- `BASE=5000 N=400 node .probes/api-fuzz.mjs` (the public-API brute-force comparison of fill2-brute.test.mjs on seeds 5000..5399): 274 cases, 0 failures (85 complete, 187 impossible, 23 policy impossible, 2 no_completion_found).
- `BASE=7000 N=250 DUP=1 node .probes/api-fuzz.mjs` (repeat rule on, seeds 7000..7249): 164 cases, 0 failures.
- `.probes/legacy-leak.mjs` open-15-2, seed 3, virtual clock: no policy (clean, Standard), 600 steps: 1.0.0 and fresh 1.1 identical (visits 478268, same trace hash). Familiar Advanced pangram require, duplication off: identical (visits 3232). Duplication require: differs (RE-3).

## Edits outside my files

(none)

## Open questions
