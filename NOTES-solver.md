# NOTES-solver (helper SOLVER, branch wt/solver)

Started: Wed Dec 9 13:37:00 UTC 2026. Brief: `wip-1.1/briefs/08-solver.md`, rules `00-common.md`.

All measurements below are development evidence on a shared cloud host with the CPU clock
(`engine/tools/bench.mjs --clock cpu`), never a phone timing and not the release benchmark.

## Setup

- Scratch directory (outside every worktree): `/home/user/solver-scratch` (`run.sh`, `ids.mjs`, `runs/`, `engines/`).
- Base engine: built from e07e80e with `node engine/build.mjs`, SHA-256
  `12f77f74318b12e49ff9154e8a80f4985eb13cdd931abaf2f98cc2a093ab8b69`, kept as
  `/home/user/solver-scratch/engines/base.js` so every comparison runs against the same file.
- Samples (by position in `fixtures/bench-1.1/catalog.json`): daily = the 15 x 15 layouts at index 0 mod 3
  (54), Sunday = the 21 x 21 layouts at index 0 mod 8 (16). Confirmation sets: daily index 1 mod 3 (54),
  Sunday index 4 mod 8 (16). `heldout.json` is never run.
- Configuration unless said otherwise: Advanced scoring, pangram Require, repeats Require, Quick,
  15 s per 15 x 15 and 40 s per 21 x 21 (CPU time of the engine thread), `"solver":2`, seeds 1 and 2.
- Two benchmark processes at a time (two shards of one run).

## Edits outside my own files

- `engine/tools/bench.mjs`: one additive field in each result, `stats` (the runner's `policyStats`),
  so the diagnosis can read where the time went. Nothing else in the tool changed; the evaluator
  ignores the field.

## Log

- 13:38 base engine built, `engine/tests/fill2.test.mjs` 13 of 13 pass on the unchanged sources.
- 13:40 base runs started in the background (daily Curated, Sunday Curated, daily Familiar, Sunday
  Familiar; seeds 1 and 2).
- 13:51 base daily Curated done (two shards). The remaining base runs continue in one process so
  that one slot is free for short lab runs (never more than two heavy processes).
- 14:04 base Sunday Curated done.

## Diagnosis (step 1), written before the first engine change

Commands: `/home/user/solver-scratch/run.sh base-daily-curated engines/base.js daily curated 1,2`
(and `sunday`), i.e. `node engine/tools/bench.mjs --engine <base> --config '{"profile":"curated",
"scoring":"advanced","policy":{"pangram":"require","duplication":"require","intensity":"quick"},
"budget":{"15":15000,"21":40000},"extra":{"solver":2}}' --ids <sample> --seeds 1,2 --shard k/2
--clock cpu`, then `node engine/tools/bench-evaluate.mjs --reference <base> <files>`.

### Base, daily sample, Curated (108 runs: 54 layouts x seeds 1 and 2), independent evaluator

filled 102 (94.4%), pangram 79, no strict repeat 102, both 79 (73.1%); seed 1: 51 filled and 41
both; seed 2: 51 and 38. First fill median 2,452 ms and p95 6,885 ms, of which the `start` call
(building the Curated profile in a fresh engine) is 2,282 ms; quality 64.2, weak answers per fill
3.7, largest step 73 ms, peak RSS 708 MB (CPU clock run, each case in a fresh context).

What was missing in the 29 runs that did not meet both:

- No fill at all, 6 runs, all on open themeless layouts with stacked long answers: themeless-15-022
  (both seeds), -004 (seed 2), -013 (seed 2), -025 (seed 1), -028 (seed 1). The construct race ran
  the whole allowance (about 11.6 s in one build) and the area proof attempt used about 3.2 s
  without a result.
- A fill without all 26 letters, 23 runs. No fill had a strict repeat, so the repeat rule is not
  what stops fills from qualifying. Missing letters, counted over the 23: Q in 18, X 6, J 5, Z 5,
  F 1, V 1. In 14 runs the only missing letter is Q (11) or Z (2) or J (1).
  Layouts: original-15-5 (s2 Z), theme-rails-15-2 (s2 Q), theme-rails-15-11-down (s1 Z, s2 Q),
  themed-daily-15-012 (Q, Q), -042 (Q, J), -057 (s2 QX), -063 (Q, Q), themeless-15-001 (QX, Q),
  -004 (s1 J), -007 (JQ, QZ), -010 (JQXZ, FQX), -016 (Q, Q), -019 (s1 Q), -025 (s2 QX),
  -028 (s2 JQVXZ).

Where the time went in those runs (the runner's stats): 5 to 9 whole-grid builds taking 2 to 9 s
together, then 100 to 400 letter-repair attempts taking 6 to 12 s with 0 to 5 successes. Repair
outcomes are dominated by attempts ruled out at the start (the named square cannot take the letter
with its surroundings pinned) and by `region_time`: the every-fourth "large block" attempt gets
360 ms and mostly runs out of it (for example original-15-5 seed 1: 24 of 26 block attempts timed
out, about 8.6 s of 9.7 s of repair, for 2 successes; the 118 named-square attempts took about 1 s
for 2 successes).

What the failing layouts have in common: 68 to 72 answers, open corners with three stacked 7s (the
theme-rails and original layouts) or stacked 15s (themeless). A whole-grid build there costs 0.4 to
1.5 s instead of 30 to 130 ms on the layouts that qualify, so the 15 s hold only about ten builds,
and the fills of an `open` build lack 3 to 4 of Q, Z, J, X (lab: theme-rails-15-11-down, 12 open
builds: Q missing in 11, Z 9, J 9, X 8; `seeded` with Q: 1.9 letters missing on average).
A trace of one build (theme-rails-15-2) shows most of its time at depth 3 to 5: each corner stack
is solved by trying up to 8 words per answer, each try a full propagation over large domains, and
`jumps` stays 0: a candidate skipped as a repeat blames every earlier decision, so the backjump
always degenerates to the previous decision.

Lab measurements that decide what to try (scratch scripts `build.mjs`, `homes.mjs`, base engine,
CPU clock, Curated, builds capped at 2.5 to 3 s):

- Propagation is 85% of search time (`revise` 53%, `narrow` 32% in a CPU profile of 12 builds).
- Seeding all four rare letters (Q, Z, J, X) before a build gives a pangram outright on the easy
  layouts (open-15-2: 12 of 12 builds, 30 ms each; over the 54 layouts, 8 builds each: a pangram
  in under 1.5 s of building on 33 layouts) but with the present `seed()` it stops harder layouts
  from filling at all inside 2.5 s (0 of 8 on theme-rails-15-2, -4-down, -11-down, themed-daily-15-042,
  -048 and all ten themeless layouts).
- Ranking a letter's homes by the room the grid keeps once the letter is placed alone at the root
  (one propagation per home, 50 to 90 ms per layout for four letters) fills more of the four-seed
  builds: theme-rails-15-2 2 of 8 (0 with `seed()`), original-15-5 6 of 8 with 4 pangrams (7 and
  0), theme-rails-15-9 6 of 8, all pangrams (2 of 8).
- The existing options did not change build time on theme-rails-15-2 beyond noise (16 builds each,
  median ms): default 655, lookahead 4 453, lookahead 8 738, tryLimit 24 645, slotOrder 3 912 (14
  of 16 filled), lastConflict 482; longer runs between restarts and tryLimit up to 192 did not fill
  themeless-15-022 in 20 s.

### Base, Sunday sample, Curated (32 runs: 16 layouts x seeds 1 and 2)

filled 22 (68.8%), pangram 20, both 20 (62.5%); seed 1: 9 filled, seed 2: 13. sunday-21-023 is
reported impossible at both seeds (area proof after 14 s) and the evaluator's own search confirms
both reports. No fill and no proof: sunday-21-007 and sunday-21-031 (both seeds), theme-rails-21-12,
sunday-21-039, -047, -063 (seed 1 only; each fills at seed 2, in 5 to 31 s). So the first fill on
21 x 21 is heavy-tailed: the same layout fills in 5 s at one seed and not in 40 s at the other.
Filled without Q: sunday-21-015 (s2), sunday-21-047 (s2). Largest step 84 ms.

(Familiar base runs are still running; their part of the diagnosis follows below.)
