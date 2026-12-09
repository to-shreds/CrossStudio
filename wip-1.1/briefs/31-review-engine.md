# REVIEW-ENGINE: independent review of the 1.1 engine and the benchmark tools, then freeze it

Worktree `/home/user/wt/review-engine`, branch `wt/review-engine`, notes `NOTES-review-engine.md`. Read `00-common.md`, `20-common-wave2.md` and `30-common-wave3.md` first.

You own: `engine/src/**`, `engine/tests/**`, `engine/tools/**`, `engine/API.md`, `scripts/data/quality.js`, `fixtures/quality-1.1/**`. Nothing else.

## Why

The engine is about to be frozen: the bundle built from your final commit is the one the release benchmark measures and the one 1.1.0 ships. Nobody has reviewed it as a whole. Waves 1 and 2 changed it in pieces (`git diff v1.0.0 -- engine/src scripts/data/quality.js`; per-piece notes in `wip-1.1/notes/NOTES-{contract,solver,solver2,required,startup,classifier,gallery,harness}.md`; two earlier partial reviews and their probes in `wip-1.1/review-contract/` and `wip-1.1/review-solver/`, findings in `wip-1.1/README.md` section 5). Review it as a skeptic who expects to find something.

## What to look at, in this order

1. **False answers.** A fill that breaks a locked letter, a required word, the grid or the vocabulary; a `complete` or `qualifies` that is not true; an `impossible` that is not proven (area proof, required-word conflict, locked repeat, any other diagnostic). Try to break each claim with small adversarial grids and the brute-force helpers in `engine/tests/fill2-brute.test.mjs`.
2. **State that leaks between requests.** The active vocabulary profile and its caches (`useProfile`, `ensureProfile`, `opProfile`, `profileFor`), the Required Words planner (`requiredPlanner`, `REQUIRED_ENDED_BY`), revisions and `cancel`, `settle`, `reroll`, a `step` after a new `start`, a `requiredCheck` or `candidates` call during a running fill. The app sends these in any order (`EngineController.java`, `FillRequest.java`, `FillFlow.java`, `MainActivity.java` under `android/app/src/main/java/com/jon/crosswordstudio/`): read how it calls them.
3. **The 1.0 request path.** A request without `"solver":2` must behave exactly as 1.0 (46 frozen traces; Legacy / fast keeps the 0.4.1 command shape). Check that nothing added for 1.1 (profiles, startup changes, `qualityOf`) can change a 1.0 request's word list, order or scores.
4. **Bounded steps and cancellation.** No `step` should hold the worker far beyond its `budgetMs`; `cancel` ends a search, a proof, a required check and a polish stage.
5. **The benchmark tools** (`engine/tools/bench.mjs`, `bench-evaluate.mjs`, `gallery-audit.mjs`). They decide the published numbers. Check that `bench.mjs` gives the 1.0.0 engine and the 1.1 engine the same case (cells, seed, profile, policy, allowance; typed letters as fixed letters for 1.0 and as hints for 1.1), that the CPU clock replaces both engines' clocks the same way, and that the evaluator trusts nothing an engine says (structure, locked letters, vocabulary per profile, all 26 letters counted from squares including rebus tokens, the repeat classifier applied alike, impossibility claims checked). **The release runs already use `bench.mjs` of commit b4a0a44.** If you find a defect in `bench.mjs` that changes what a run measures, stop and put it at the top of your report and notes; do not fix it silently. Defects in the evaluator or the audit tool you may fix (their output is produced later).

Do not tune: no change to ordering, scoring, heuristics, allowances or anything that changes which fill a correct search finds, unless it fixes a defect of type 1 to 4, and then say so plainly.

## Freeze (the last step, and only if every condition holds)

When your review is done, all your fixes are committed, and on your final commit:

- `node engine/build.mjs` succeeded and the full engine suite passes (`node --test --test-isolation=none engine/tests/*.test.mjs`, in the background with output to a file; rerun a timing failure alone),
- the frozen traces pass (`python3 tooling/fill_baseline.py traces tests/evidence/0.4.0/baseline/standard-0.3.0-summary.json --out /tmp/review-engine-traces.json`, plus the three benchmark commands before it in `tooling/check_host.sh`),
- `bash tooling/cloud_session.sh compile` and `python3 tests/run_java.py` pass, and `EngineFlowCheck` and `RequiredEngineCheck` pass against your bundle (commands in `20-common-wave2.md` and `tests/RequiredEngineCheck.java`),
- `fixtures/quality-1.1/reviews.json` is current (`node engine/tools/quality-fixtures.mjs`, then `git diff --stat`; commit it if it changed),
- and no open finding of yours would change a fill or a proof,

then queue the release runs for that exact bundle:

```
bash /home/user/work/release/queue-e1.sh /home/user/wt/review-engine/engine/dist/crossword-engine.js
```

Run it once. It prints the SHA-256; put that and your final commit id in the report. If any condition fails, do not run it, and say which and why. If you found nothing to fix, the freeze is still yours to do (on the unchanged engine).

Time: about 90 minutes of review before the freeze. Report as soon as the freeze is done.
