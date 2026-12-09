# SOLVER: more layouts filled, more fills with a pangram and no repeats, bounded steps

Worktree `/home/user/wt/solver`, branch `wt/solver` (no earlier work). Engine only. Read `00-common.md` first, then `docs/PLAN-1.1.md` sections 2 and 4 in full, `tests/evidence/1.1/README.md`, the phase table rows A and C at the top of `HANDOFF.md`, and `wip-1.1/README.md` section 5 (S1 to S3, which are fixed, and C10).

This is the owner's first priority for the release: "substantially improve automatic fill", "raise fill rates", "pangrams far more consistently", and "do not merely improve scoring metrics". The numbers have to be real, on real layouts, judged independently.

## What exists

- `engine/src/fill2.js`: the search core `FillSearch` (propagation over word bitmaps with a trail, candidate sampling, family keys so a fill cannot repeat a word, letter requirements, required words, restarts, a region proof).
- `engine/src/fillrun.js`: the runner `FillRunner`. Stage construct (a race of searches: open, seeded, plain, complete, prove), then repair (re-solve a window to bring in a missing letter), then polish (replace weak answers); limits per intensity in `FILL_LIMITS` (quick, balanced, best, deep).
- `engine/tools/bench.mjs` runs an engine over a fixture set and records every fill; `engine/tools/bench-evaluate.mjs` rereads each fill and judges it independently (structure, vocabulary, pangram, repeats, quality, weak answers) and checks every `impossible` report with its own plain search. Use `--clock cpu` for every comparison: ten helpers share this machine and wall-clock budgets would give you noise. Scratch scripts of the coordinator that run a sample in shards and summarize it are in `/home/user/work/sample.sh` and `/home/user/work/summ.mjs`; copy and adapt them in a scratch directory of your own (they do not pass `--clock`, and they use four shards; use two).
- `engine/tests/fill2-brute.test.mjs` compares the search with brute force on small grids. It is the guard on soundness: it must keep passing, and any new search mode or proof you add gets the same comparison.

## Where the numbers stand (cloud host, one seed, Quick: 15 s on 15 x 15 and 40 s on 21 x 21, both requirements on)

- Daily sample (every third of the 162 daily layouts of `fixtures/bench-1.1/catalog.json`, 54 layouts), Curated: 49 filled, 38 with a pangram and no strict repeat. Familiar: 37 and 18. Clean: 54 and 47. (Curated after the S1 fix; the other two before it.)
- Sunday sample (every eighth of the 126 Sunday layouts, 16 layouts), Curated, before the S1 fix: 12 filled, 10 meeting both, one reported unfillable.
- The 1.0.0 engine on the same daily sample with Familiar: 34 filled, 6 meeting both.
- The plan's stretch targets, on the whole gallery under the same allowances: daily at least 95 percent filled and at least 85 percent meeting both; Sunday at least 90 percent filled. The plan also asks for an honest account when a target is not met.

## What to do, in this order

1. Diagnose before changing anything. For every layout of the two samples that is not filled or does not meet both requirements, with Curated and with Familiar, at two seeds: what was missing (no fill at all; a fill without all 26 letters, and which letters; a fill with a repeat), where the time went (the runner's `policyStats` per stage), and what the failing layouts have in common (stacks of long answers, few places that can hold a rare letter, heavily crossed corners). Write this down in your notes before the first change; it decides what is worth trying.
2. Test competing approaches and choose by evidence. Each candidate is measured against the unchanged base on the same layouts, seeds and allowances, with the independent evaluator, and you keep the per-layout outcomes, not only totals. Report the ideas that did not help as well. Some directions, none of them prescribed: conflict-driven variable ordering and restarts that learn; value ordering that finds a first fill fast and improves quality afterwards against quality-first; deciding the homes of the rare letters early in construction instead of repairing for them afterwards; larger or adaptive repair windows; repair for repeats as well as for letters; how the allowance is split between first fill, requirements and polish; a better share of time among the racers; for 21 x 21, building in regions. An improvement must hold on the second seed and must not be bought with worse answers: watch mean quality and weak answers per fill in the evaluator's output.
3. Check for overfitting on layouts you did not tune on: the daily layouts at index 1 modulo 3 and the Sunday layouts at index 4 modulo 8. Run them rarely (to confirm a decision, not to make one) and say how often you did. Never run `fixtures/bench-1.1/heldout.json`: it is kept for the release benchmark.
4. Bound the step (C10). A `step` call with `budgetMs` 18 ran up to about 61 ms on 15 x 15 and 48 ms on 21 x 21, and earlier runs showed up to about 140 ms, in propagation chains that run past the deadline. The app calls `step` on a worker thread and needs to cancel and to stay responsive, so a step must return close to its budget on both sizes: find the code paths that overrun (the bench records `maxStepMs` per case), bound them, and report the largest step before and after under `--clock cpu` across the samples. The same holds for the region proof and for anything you add.
5. Recheck what was claimed before the S1 fix: that sunday-21-023 and sunday-21-031 cannot be filled even with Clean (an area proof), and the impossible reports on `fixtures/bench-1.1/constrained.json`. Then the 14 Sunday layouts the 1.0.0 engine reported impossible (find them in `tests/evidence/1.1/baseline/`): does the 1.1 search fill each one, prove it unfillable (confirmed by the evaluator's own search), or run out of time?
6. Deep. The `deep` intensity will get 180 s on 15 x 15 and 300 s on 21 x 21 in the app. Check on a few hard layouts that a long allowance is used productively (it keeps finding better fills or proves something) rather than idling, and fix what you find.
7. Clean up. Remove search options that end up unused (`diverse`, slot order modes 1 to 5, lookahead, probe, lastConflict are candidates) once you have decided they do not earn their place. Show that default-option behavior is identical before and after the removal: the same fills for the same seeds under the counted virtual clock the tests use.

## What must hold

- Every engine test passes, the frozen traces included. Requests without `"solver":2` are untouched.
- The request contract, the states, proofs and diagnostics stay as they are (CONTRACT is documenting them now). A timeout is never reported as impossible.
- For one seed and the counted virtual clock, a search repeats exactly (the tests rely on it).
- Memory stays where it is (a Node run peaks near 400 MB resident today; the bench records `peakRssMb`).
- Do not tune toward the current repeat classifier's quirks: CLASSIFIER is fixing it now (more inflections will count as the same word; some false families will go), so the absolute "meets both" counts will move. Compare base and candidate under the same classifier and rely on fills and pangrams where a decision depends on the difference.
- Yours: `engine/src/fill2.js`, `engine/src/fillrun.js`, their tests, new tools under `engine/tools/` if you need them. Not yours: `engine/src/policy.js` (CLASSIFIER), `engine/src/adapter.js` (CONTRACT, with REQ-ENGINE on required words; REQ-ENGINE may also make small, listed edits to the required-word code in your two files, so keep your changes away from that code where you can and list what you touched there).

## Evidence to leave

Under `tests/evidence/1.1/solver-dev/`: the diagnosis, one table per experiment (base against candidate: filled, pangram, no strict repeat, both, median and p95 first fill, median time to qualify, largest step, mean quality, weak answers per fill), the per-layout outcome lists for the final candidate at two seeds on both samples and on the two confirmation sets, and the commands that produced them. Mark all of it as development evidence measured with the CPU clock on a shared host; the release benchmark is run later by the coordinator.

## Time

Aim to deliver within about four hours. If the first two hours show that an approach helps, finish and verify it before starting another.
