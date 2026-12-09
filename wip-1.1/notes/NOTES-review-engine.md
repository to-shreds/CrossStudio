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
| RE-4 | minor (evaluator) | engine/tools/bench-evaluate.mjs checkImpossible, named area | reading: when an engine names an area and that area has a consistent lettering, the check returns "unconfirmed" and never tries the whole grid, so a false area claim is listed as not confirmed rather than refuted. Never counts a false claim as proven. | open (not changed: an extension, not a defect fix) |
| RE-5 | minor | engine/src/fillrun.js:596-620 (nextLetterTask) with :422-428 (openTest) and :474-487 (startTask) | `BASE=20217 N=1 node .probes/api-debug.mjs` (from the seed-20000 fuzz): a forced-letter repair task may pick a square of a required answer (openTest freezes those squares for windows, but the candidate loop at :596 skips only locked squares, and :619 adds the cell to the freed set unconditionally). The forced letter turns the required answer into a fully lettered "fixed" answer that is not a word (ECDBD becomes ACDBD); the area search accepts fixed answers as given, its result fails validateWitness (ineligible + required-missing) and offer() discards it with an invalid_result diagnostic. No wrong output (validation holds); the attempt is wasted. Real case: required-15-5 (Familiar, both Require, Quick, 15 s CPU): 1 discarded result in 23 letter tasks, still qualified; required-15-1: 0. Suggested fix: skip squares frozen by openTest() in the loop at :596. | fixed by the coordinator after this helper was interrupted (20:55 UTC): the loop now skips every square openTest() refuses; requests without required words are unaffected (openTest freezes nothing else). Test: fill2-brute.test.mjs "a letter repair task never reopens a square of a required answer (case 20217)", failed before (eight invalid_result), passes after; `BASE=20000 N=300 node .probes/api-fuzz.mjs`: 202 cases, 0 failures; `.probes/required-invalid.mjs`: required-15-1 and -5 qualified, invalid_result 0 and 0. |
| RE-3 | minor (info) | engine/src/policy.js classifier, 1.0 request path | .probes/legacy-leak.mjs: a 1.0-shaped request (no solver 2) WITH a policy and duplication require gives a different trajectory than 1.0.0 (visits 3493 vs 3361, same final fill); with duplication off it is identical. Cause: the 1.1 repeat classifier (C6, intended). The app never sends a 1.0 request with a policy (FillRequest.java:123 adds solver 2 with every policy). | open, no change proposed |

## bench.mjs review (b4a0a44, used by the release runs)

- Same case for both engines: same cells (blocks and locked letters), seed, profile arguments, scoring flag, policy (with budgetMs) and banned list; typed rows go as fixed cells to any engine without the lock model and as hints to a request with extra.solver 2 (queue-e1.sh passes extra {solver:2} on every E1 policy run). Typed rows contain every locked letter and block of the case rows (checked on all 18 typed/edited cases of constrained.json: 0 mismatches).
- CPU clock: Date is replaced inside each engine context before the bundle runs (constructor without arguments and Date.now); neither bundle uses performance.now or any other clock (grep: 0 uses). Both engines set their deadline after ensureProfile (1.0.0 adapter start, 1.1 adapter start line 786/792); 1.1 additionally pays prepareLexicon inside its allowance.
- Bench loop limit is budget plus max(5 s, 25%) grace for both; the engines stop on their own deadline.
- No defect found that changes what a run measures.

## Note for the coordinator on the queued runs

- queue-e1.sh queues the gallery audit with engine/tools/gallery-audit.mjs of the release tree (b4a0a44), which imports that tree's bench-evaluate.mjs, so the audit runs use the evaluator without RE-1 and RE-2. RE-1 cannot arise there (cold empty layouts have no locked answers). RE-2 needs a layout whose only lettering repeats an answer; on 15 x 15 and 21 x 21 gallery layouts that is not expected, but an audit "refuted" result should be rechecked with the fixed evaluator before it is published.
- The release results are judged later with bench-evaluate.mjs of the release commit (PLAN.md), which includes both fixes.

## Measurements (command, result)

- `CORE=1 BASE=40000 N=600 node .probes/api-fuzz.mjs` (the search-core brute-force comparison of fill2-brute.test.mjs, seeds 40000..40599, with its count thresholds): all assertions held ("core OK").
- `BASE=20000 N=1500 node .probes/api-fuzz.mjs`: 1018 cases; no false impossible, no invalid fill returned, no false policy proof; 1 failure of the check "a search result failed validation" (seed 20217), which is RE-5 (a discarded internal result, not a wrong answer).
- `BASE=30000 N=800 DUP=1 node .probes/api-fuzz.mjs`: 553 cases, 0 failures.
- `node .probes/required-invalid.mjs` (required-15-1 and required-15-5, CPU clock, 15 s): both complete and qualified; invalid_result 0 and 1.

- `BASE=5000 N=400 node .probes/api-fuzz.mjs` (the public-API brute-force comparison of fill2-brute.test.mjs on seeds 5000..5399): 274 cases, 0 failures (85 complete, 187 impossible, 23 policy impossible, 2 no_completion_found).
- `BASE=7000 N=250 DUP=1 node .probes/api-fuzz.mjs` (repeat rule on, seeds 7000..7249): 164 cases, 0 failures.
- `.probes/legacy-leak.mjs` (1.0 request shape; 1.0.0 bundle fresh, 1.1 fresh, 1.1 after 1.1 traffic on a 5 x 5 grid: Curated solver-2 fill, eligibility, wordQuality, candidates, requiredCheck, cancel, Familiar solver-2 fill; and a control: 1.0.0 after its own 1.0 history). With the integer virtual clock (RATE=1, 1 ms per Date.now call; 200 steps): all four identical for Familiar Advanced with both requirements, with pangram only, and for Clean Standard without policy (visits 23540, same trace hash). With RATE=8 the runs after any history drift by a few visits (e.g. 223052 / 223036 against 223068) in BOTH engines, the 1.0.0 control included: an artifact of the counter's phase, not a leak.
- `node .probes/quality-same.mjs`: the 1.1 quality model (scripts/data/quality.js) against v1.0.0's on every word of data/wordlist.txt and the score corrections: 183934 words, 0 different values, 0 different flags. scripts/data/familiarity.js and engine/src/witness.js are unchanged since v1.0.0 (`git diff v1.0.0 --stat`).
- `.probes/leak11.mjs` (a running solver-2 fill with candidates, requiredCheck under Curated, eligibility, wordQuality under another profile, policyReport, snapshot and alternatives between its steps; virtual clock saved and restored around them): identical trace hash, visits and outcome to the plain run for open-15-2 Familiar (77 steps, qualified), open-15-2 Curated (76 steps, qualified) and cluster-21-2 Curated (382 steps, no_completion_found at 8000 virtual ms; on this grid the probe's requiredCheck was refused for a size mismatch in the probe, so only the other operations ran there).
- Earlier run, open-15-2, seed 3, RATE=8, fresh engines only: no policy (clean, Standard), 600 steps: 1.0.0 and fresh 1.1 identical (visits 478268, same trace hash). Familiar Advanced pangram require, duplication off: identical (visits 3232). Duplication require: differs (RE-3).

## Interruption

The helper session ended about 20:47 UTC during the freeze checks (`.probes/freeze-checks.sh`, first step done, the engine suite running). The coordinator stopped that run, fixed RE-5, and runs the freeze checks again on the new commit.

## Edits outside my files

(none)

## Open questions
