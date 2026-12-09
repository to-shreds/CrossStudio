# SOLVER2: pangrams and fills on open layouts, bounded steps

Worktree `/home/user/wt/solver2`, branch `wt/solver2`. You own `engine/src/fill2.js` and `engine/src/fillrun.js`. You may make small, listed edits in `engine/src/generate.js` (step bound only) and add tests under `engine/tests/`. Do not touch `policy.js`, `adapter.js`, `required.js`, the app, or any fixture. Read `wip-1.1/notes/NOTES-solver.md` in full first (the first solver round: diagnosis, experiments that failed, what was kept); do not repeat its failed experiments without a new reason.

## Where the merged engine stands (coordinator's measurement, evaluator-judged, CPU clock, Curated, Quick, 15 s daily and 40 s Sunday, seeds 1 and 2)

- Daily sample (54 layouts, every third daily case of `fixtures/bench-1.1/catalog.json`): 108 runs, 103 filled (95.4%), 84 meet both requirements (77.8%), no fill has a clear repeat, largest step 78 ms.
- 19 of the 24 runs that do not meet both are on the ten themeless layouts of the sample (`themeless-15-001, 004, 007, 010, 013, 016, 019, 022, 025, 028`): five runs find no fill in the allowance (`themeless-15-013` seed 2, `-022` both seeds, `-007` seed 2, `-025` seed 1), the rest fill and miss letters. The other five are `theme-rails-15-4-down` (both seeds), `theme-rails-15-11-down`, `themed-daily-15-042`, `themed-daily-15-063` (seed 1 each).
- Sunday sample: see `/home/user/work/integ/runs/i1-sunday-curated.eval.txt` when it exists (running as this is written). Earlier, on the first-round engine: 25 of 32 filled, 21 both.
- Records: `/home/user/work/integ/runs/i1-daily-curated-*.json` (every run with its fill and stats), `.eval.json` and `.eval.txt`. The engine bundle measured is `/home/user/work/integ/engines/i1.js` (SHA-256 12601bf5...), which is what `node engine/build.mjs` gives in your worktree before you change anything. Script: `/home/user/work/integ/measure.sh <tag> <absolute engine path> <daily|sunday|dailyc|sundayc> <profile> <seeds> <shards>` (copy it and write your runs to a folder of your own, for example `/home/user/solver2-scratch/`; do not write into `/home/user/work/integ/`).

The owner's targets (PLAN-1.1 section 4, stretch goals, not promises): daily cold complete fill at least 95%, daily fills meeting pangram and no unpermitted repeat at least 85%, Sunday cold complete fill at least 90% of the layouts that can be filled at all. The plan also says: do not merely improve scoring metrics; the fills must be good fills.

## The job

1. Diagnose before changing: for the failing runs above, where does the time go, and which letters are missing? Is the first fill late, or does the letter repair fail? Use the `stats` field of the records and your own traces.
2. Raise the share of runs that meet both requirements on open layouts without lowering it elsewhere and without lowering fill quality (the evaluator's mean quality and weak answers per fill must not get worse by more than noise; report them). Ideas the first round did not exhaust: placing rare-letter words first in the long answers of an open layout when a pangram is required (the words with Q, Z, X, J that fit long slots are few; choose homes whose crossings survive), a cheaper and better aimed letter repair (the first round found most of its time goes to block attempts that time out), using the remaining allowance after a first fill for restarts that are seeded differently instead of one long repair. Choose by measurement.
3. No-fill cases: `themeless-15-022`, `-013`, `-007`, `-025`. Find out whether a fill exists in Curated at all (a longer run, or Clean) and what blocks the first fill.
4. Bounded steps: one `step` call must return promptly on a phone. The largest step measured is 78 ms on this host (the first round had 45 ms before the new repeat classifier made cold keys dearer). Find what the long steps do and bound them (target: no step over 50 ms on the host CPU clock with the sample above). The Required Words planner overruns while generating layouts (up to 81 ms at 21 x 21, cause in `generate.js` `attempt`, see `wip-1.1/notes/NOTES-required.md` "Known limits"): bound that too if it is a small change.
5. Keep every rule of the contract: a search that ran out of time is `no_completion_found`, never `impossible`; proofs stay exhaustive; requests without `"solver":2` are untouched (the frozen traces); determinism for a given seed and step schedule stays as it is today (`engine/tools/fill2-identity.mjs`).

## Method

- Compare candidate against base on the same layouts and seeds with `--clock cpu`, judged by `engine/tools/bench-evaluate.mjs` with the candidate bundle as `--reference`. Develop on `daily` and `sunday`; confirm once at the end on the control samples `dailyc` and `sundayc` (never tune on them) and never touch `fixtures/bench-1.1/heldout.json`.
- Two heavy processes at most. A full daily sample with two seeds is about 15 CPU-minutes.
- Tests: `node --test --test-isolation=none engine/tests/fill2.test.mjs engine/tests/fill2-brute.test.mjs engine/tests/contract.test.mjs engine/tests/required.test.mjs engine/tests/settle.test.mjs` must pass at the end; add a test for each behavior you add.
- Time box: aim to finish within about two hours. If the targets are not reached, stop with the best verified state and say precisely what limits it. Do not keep a change whose gain is inside the noise between seeds.

## Report

The numbers table (base and final, daily, sunday, dailyc, sundayc: runs, filled, both, quality, weak per fill, largest step), the diagnosis, what you changed by function, what you tried and dropped, and the tests you ran.
