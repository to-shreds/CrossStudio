# NOTES-solver2 (helper SOLVER2, branch wt/solver2)

Started: Wed Dec 9 17:40:59 UTC 2026. Briefs: `wip-1.1/briefs/00-common.md`, `20-common-wave2.md`, `21-solver2.md`.

All measurements are development evidence on a shared cloud host with the CPU clock
(`engine/tools/bench.mjs --clock cpu`), never a phone timing.

## Setup

- Scratch directory (outside every worktree): `/home/user/solver2-scratch` (`engines/`, `runs/`, scripts).
- Base engine: `node engine/build.mjs` on commit 72b31b0, SHA-256 12601bf523bc... (identical to
  `/home/user/work/integ/engines/i1.js`), kept as `/home/user/solver2-scratch/engines/base.js`.
- Samples as in the coordinator's `measure.sh`: daily = 15 x 15 catalog cases at index 0 mod 3 (54),
  sunday = 21 x 21 at index 0 mod 8 (16), controls dailyc (1 mod 3) and sundayc (4 mod 8).
  `heldout.json` is never run.
- Configuration: Curated, Advanced scoring, pangram Require, repeats Require, Quick, 15 s per
  15 x 15 and 40 s per 21 x 21 (CPU clock), `"solver":2`, seeds 1 and 2.

## Edits outside my own files

- `engine/tests/fill2-brute.test.mjs`: one test added ("searches that borrow their lookup tables one
  after another behave exactly like searches with their own"). No existing test was changed.
- Nothing else: `engine/src/generate.js`, `policy.js`, `adapter.js`, `required.js`, the app, the
  fixtures, `HANDOFF.md` and `wip-1.1/` are untouched. `engine/dist` is not tracked.

## Log

- 17:41 base bundle built and hash checked.
- 17:45 diagnosis of the coordinator's base records (`/home/user/work/integ/runs/i1-daily-curated-*.json`)
  with `/home/user/solver2-scratch/diag.mjs` (see "Diagnosis").
- 17:49 long runs of the no-fill layouts started (`longfill.sh`, base engine, CPU clock).
- 17:50 to 17:56 two search-level experiments in the lab (X1, X2 below): no gain, reverted.

## Diagnosis (base engine, coordinator's records; my own lab runs where said)

Daily sample, the 24 runs that do not meet both (command:
`node diag.mjs /home/user/work/integ/runs/i1-daily-curated.eval.json /home/user/work/integ/runs/i1-daily-curated-[0-9].json`):

- 5 runs have no fill: themeless-15-013 s2, -022 s1 and s2, -007 s2, -025 s1. All of the 15 s went to
  the construct race (11.6 to 14.7 s) and the area proof attempt (0.1 to 3.2 s, no result).
- 19 runs have a fill that lacks letters. Missing sets: Q alone 8 times, J alone 2, X alone 1, then
  JX, JQ, QX (twice), JQX, JXZ, JQXZ, FJQUXZ. Q is missing in 13 of the 19. No fill has a clear repeat.
- Where the time went in those 19 runs: construct 8.5 to 13.1 s (5 to 12 builds, of which 2 to 6
  seeded builds ran out of their share: outcome `build_time`), letter repair 0.3 to 6.1 s for 0 to 4
  letters gained. In repair almost all time is block attempts that run out of their 120 ms
  (`region_time` 30 to 50 per run); named-square attempts are ruled out at their first propagation
  (hundreds per run, a few ms each in total).
- Of the 84 runs that meet both, 4 do so with the first fill and 65 within 1.5 s of it, almost all by
  one seeded build (`build_seeded:1`). The runs that qualify later (2 to 11 s after the first fill)
  are on the same layouts that fail at the other seed (theme-rails, themed-daily-15-033, -042, -057,
  -063, themeless-15-016): there the outcome is luck of the random stream.
- Themeless layouts: 20 runs, 1 qualifies (themeless-15-016 s2).

Lab, base engine, whole-grid builds on themeless layouts (`build.mjs`, CPU clock, Curated, 6 or 8
builds, cap 4 or 5 s each):

| Layout | Build | Filled | Pangrams | Median ms | Letters missing per fill | Missing |
|---|---|---|---|---|---|---|
| themeless-15-001 | open | 8 of 8 | 0 | 1,111 | 3.25 | Q 8, X 7, J 5, Z 5, V 1 |
| themeless-15-001 | seed Q (bonus 8, scarce 12) | 7 of 8 | 1 | 1,770 | 1.71 | J 5, Z 4, X 3 |
| themeless-15-001 | seed QZ (bonus 5, scarce 6) | 3 of 8 | 0 | 1,855 | 2.33 | J 3, X 3, B 1 |
| themeless-15-010 | seed Q | 3 of 6 | 0 | 1,487 | 3.33 | J 3, X 3, F 2, Z 2 |
| themeless-15-010 | seed QZ | 0 of 8 | | | | |
| themeless-15-016 | open | 5 of 6 | 0 | 2,142 | 3.20 | J 5, Q 5, Z 4, X 2 |
| themeless-15-016 | seed Q | 0 of 6 | | | | |
| themeless-15-016 | seed QZ | 1 of 8 | 0 | 4,559 | 2.00 | J 1, X 1 |
| themeless-15-019 | open | 6 of 6 | 0 | 582 | 3.50 | Q 6, Z 6, J 5, X 3, W 1 |
| themeless-15-019 | seed Q | 6 of 6 | 0 | 687 | 2.67 | Z 6, X 4, J 3, V 1, F 1, W 1 |
| themeless-15-028 | open | 0 of 6 | | | | |
| themeless-15-028 | seed Q | 0 of 6 | | | | |
| themeless-15-022 | open | 0 of 8 (5 s each) | | | | |

Reading: on the themeless layouts one whole-grid build costs 0.6 to 2.5 s when it fills at all, an
open fill lacks three or more of Q, X, J, Z, and every letter placed in advance costs fills: one
seed is carried by some layouts (001, 019), none by others (016, 028), two by almost none. The
runner starts its seeded rounds with two letters on such layouts (`seedCount` 2 when the first
build took over 1 s), so most of those builds run out of their share. A pangram within 15 s on
these ten layouts is a rare event with the present search (1 pangram in 61 lab fills above), not
a matter of the time split alone.

### No-fill layouts with a longer allowance (step 3 of the brief)

`longfill.sh` (`trace.mjs <id> <profile> <seed> engines/base.js quick <budget>`), CPU clock, outputs
`/home/user/solver2-scratch/runs/long-*.txt`:

| Layout | Profile | Seed | Allowance | Result |
|---|---|---|---|---|
| themeless-15-022 | Curated | 1 | 90 s | no fill, no proof (construct 89.4 s, proof attempt 0.3 s) |
| themeless-15-022 | Clean | 1 | 60 s | first fill 2.3 s after the start call; lacks JKQVWXZ, ends lacking six letters |
| themeless-15-013 | Curated | 2 | 60 s | no fill, no proof (seed 1 fills after 13.9 s in the base record) |
| themeless-15-007 | Curated | 2 | 60 s | first fill 7.6 s after the start call (the 15 s base run at this seed had none); ends lacking Q and Z |
| themeless-15-025 | Curated | 1 | 60 s | no fill, no proof (seed 2 fills after 6.8 s in the base record) |

So -013, -007 and -025 have Curated fills (another seed or a longer run finds one): their first
fill is heavy-tailed, 7 to 14 s when it comes. For -022 no Curated fill is known: 90 s at seed 1,
15 s at seed 2 and 40 s of lab builds found none, and Clean fills it in 2.3 s, so the Curated list
is what is short there. Whether a Curated fill exists is not proved either way.

## Experiments

### X1. Placing a wanted letter during the search when few squares can still hold it (dropped)

`FillSearch` option `placeAt`: before choosing the next answer, a missing letter that at most N
squares can still hold gets a decision of its own (try up to three of those squares, then go on
without the letter). Lab, themeless-15-001, open builds, 8 each: N 6: 8 fills, 3.00 letters missing
(base open 3.25); N 12: 8 fills, 2.13 missing, 1 pangram, twice the build time (16.1 s against
7.3 s for the 8); N 24: 6 fills, 2.67 missing. A trace (`due.mjs`) shows why: the letters come due
at depth 17 to 30 of about 70, hundreds of placements pass propagation and then fail below, and the
branch goes on without the letter. Late squares are consistent on paper only. Not better per
second than a Q seed. Reverted. Patch kept: `/home/user/solver2-scratch/patch-placeAt-rareSample.diff`.

### X2. Adding scarce-letter words to the candidate sample (dropped)

`candidates()` ranks a random sample of 192 words when an answer has more; words with Q, Z, J, X are
a few in a hundred, so the letter bonus rarely sees them. Option `rareSample` added up to 24 such
words. Lab (`labset.sh`, five themeless layouts, 6 open builds each, letters missing per fill, base
then with the option): 001 3.17 to 2.83; 010 5.00 to 4.50; 016 3.20 to 3.83; 019 3.50 to 3.50; Q
still missing in 22 of 23 fills. No effect beyond the spread. Reverted (same patch file).

## Step 4: what the long steps are, and the fix (stage 1, kept)

Finding: the long steps are not search work. They are full garbage collections (V8 Mark-Compact)
that fall inside a step.

- `stepgc.mjs` (scratch; runs cases as `bench.mjs` does, fresh context per case, CPU clock, step
  budget 20 ms) with `node --trace-gc`, base engine, themeless-15-019 and sunday-144-21-025, seeds 1
  and 2 (`runs/stepgc-trace.log`): 1,671 steps, four over 38 ms: 102, 53 and 120 ms in
  themeless-15-019 seed 2 (repair) and 82 ms in sunday-144-21-025 seed 2 (polish). Each lies exactly
  on a Mark-Compact line of the trace with a pause of 101.9, 51.5, 105.4 and 61.8 ms. Every other
  step is at most 33 ms. An earlier run of the same tool without the trace gave 114, 60, 54 and
  104 ms on the same layouts.
- With the wall clock and the first round's `steptime.mjs` on theme-rails-15-4-down seed 1 (the run
  with the 78 ms step in the coordinator's record): 805 steps, largest 25.4 ms, largest single piece
  of engine work 10.5 ms (`prepareRoot`). The same case through `bench.mjs --clock cpu` here: largest
  step 28 ms at seed 1 and 27 ms at seed 2. So the 78 ms is not reproducible work of that request.
- Why the collections happen: every area attempt (letter repair, polish) builds a `FillSearch`,
  and each one allocated three tables of answers x 32 x 26 Int32 entries (crossing counts, their
  versions, support indexes): 0.72 MB at 72 answers, 1.4 MB at 140. A run makes 300 to 1,500
  attempts, so 200 MB to 1 GB of typed-array memory per request, and V8 answers memory allocated
  outside its heap with full collections (8 Mark-Compacts in two 15 s runs of
  theme-rails-15-4-down, 697 attempts, about 500 MB: one per 63 MB).
- Why they are so long in the benchmark: a full collection's pause grows with the live heap. One
  engine holds about 113 MB (5 to 22 ms pauses in the first case of a process); from the second
  case on the benchmark process also holds the previous case's engine (236 MB live), and the pauses
  were 51 to 105 ms. The app keeps one engine, so the benchmark overstates the pause length, but a
  phone is slower, so fewer full collections matter there too.

Fix: area attempts borrow the three tables from one object the runner keeps (`FillSearch` option
`tables`, `FillRunner.tables`, passed in `startTask` only: area attempts run strictly one after
another; whole-grid builds, the home ranking and proofs keep tables of their own because several
of them are alive at once). A stored count is valid only for the version it was stored with, so a
search that borrows tables starts its versions above every version the previous search reached; a
support index is only a hint and is checked against the words before use.

Measured (same tool, same four runs, bundle `p1`, `runs/stepgc-trace-p1.log`): Mark-Compacts 10 to 2
(one while loading, one between cases), 1,655 steps, largest 27 ms, none over 30 ms.

Behavior unchanged: `node engine/tools/fill2-identity.mjs --a base.js --b p1.js --budget 3000
--only 3,5,6,8,14,20,21`: "7 requests, 0 different" (original-15-5, theme-rails-15-2,
theme-rails-15-11-down, themeless-15-001, original-21-4, locked-conflict-15-1, typed-known-15-6;
the digest covers every fill, the step count, words tried and the runner's stats).

Test added: `engine/tests/fill2-brute.test.mjs`, "searches that borrow their lookup tables one
after another behave exactly like searches with their own" (60 chains of six searches on random
small grids, each compared field by field with a search that has its own tables; a grid of another
size gets new tables; versions of a later search lie above the earlier one's). Checked that it
fails when the version rule is removed (`this.version.fill(1)`): it does.
`node --test --test-isolation=none engine/tests/fill2.test.mjs engine/tests/fill2-brute.test.mjs`
on `p1` before the test was added: 21 of 21 pass.

### Lab: what a seeded build gives on the near-miss layouts (base engine)

`labset2.sh` (`build.mjs`, 8 builds, cap 4 s, ranked homes, bonus 8, scarce 12, Curated, CPU clock),
outputs `runs/lab2-k1.txt` to `lab2-k4.txt`. Filled of 8, pangrams, median ms of the fills:

| Layout | Q | QZ | QZJ | QZJX |
|---|---|---|---|---|
| theme-rails-15-4-down | 3, 1 pangram, 919 | 0 | 0 | 0 |
| theme-rails-15-11-down | 8, 0, 2,170 | 8, 0, 1,238 | 5, 0, 2,289 (all five lack only X) | 1, 0, 1,353 |
| themed-daily-15-063 | 8, 0, 337 | 7, 1, 1,236 | 6, 2, 743 | 4, 3, 2,876 |
| themed-daily-15-042 | not finished | 2, 0, 3,688 | not run | not run |

Reading: these layouts are coin flips inside 15 s. A build with enough seeds to be a pangram takes 1
to 3 s when it fills at all and is a pangram in a quarter to a third of the fills (063), or it
leaves one letter that repair then has to find (rails-11-down: X), or the layout carries one seed
at most (rails-4-down). The runner's adaptive seed count already moves toward the count a layout
carries; the cost is one or two rounds that run out of their share (1.5 s or more each) on the
way. I looked for a rule that would clearly beat it and did not find one I could verify:

- Keeping a build that ran out of its share and going on with it in the next round: by the numbers
  above not better than what the runner does now (063: QZJX needs about 3 s for a 3 in 4 chance of
  a pangram when it fills, half the time; dropping to QZJ gives a fill in 0.7 s and a pangram in 1
  of 3; per second the two are about equal). Not implemented.
- Lower starting seed counts: would save about one round on a dozen layouts. Expected gain one or
  two runs in 108, which is less than two measurements of the same code differ by (5 runs, first
  round's c5 against c6). Not implemented: it could not be told from noise.

## Decision at 18:20: what is delivered

The search-level experiments (X1, X2) gave nothing, and no change of the time split promises a gain
that can be told from the spread between seeds. The delivered change is therefore stage 1 alone
(bundle `p1`, SHA-256 44be9735dee9...): same search, same results for a given seed and step
schedule, no full garbage collections from area attempts. The share of runs meeting both
requirements is expected to be the base engine's within noise; the measurements below check that
and the step bound.

Measurement plan (CPU clock, Curated, Quick, 15 s and 40 s; the machine gives each of my two
processes about 45% of a core, load average 7 to 10): `p1` on daily and sunday at seeds 1 and 2
(base = the coordinator's records of the same base bundle, made earlier under another load); on the
control samples dailyc and sundayc base and `p1` at seed 1, the two engines on swapped halves side
by side so both meet the same load (`laneA.sh`, `laneB.sh`, log `runs/lanes.log`).

## Not done

- `engine/src/generate.js` (the Required Words planner's long steps while layouts are generated):
  not touched. The edit itself is small (give control back after `rails()`/`place()` and every 50
  moves instead of 200 at 21 x 21), but it changes how often the theme planner reads the clock at
  21 x 21, so `engine/tests/generate.test.mjs` (counted clock, 21 x 21 generation with allowances)
  and `required.test.mjs` have to be run on it and the planner's steps measured before and after;
  that did not fit beside the sample measurements on this machine.

## 18:25 to 18:32: a lead after the decision above: the seed squares are chosen badly

While the `p1` daily run was going I probed which squares the seeds stand in (`homeprobe.mjs`,
`homeprobe2.mjs`, scratch; Q seeded with bonus 8 and scarce 12, Curated, CPU clock).

- theme-rails-15-4-down, 10 Q-seeded builds of 3 s: 107 runs (a run is the search between two
  restarts; every run seeds again). 58 runs had Q at r5c10 and 48 at r10c5, the two squares with the
  most room (-21.7 and -22.1 bits); the next squares are 8 bits behind and with the weight
  exp(bits / 1.5) were chosen once. 5 of the 107 runs filled.
- The same layout with the seed forced to one square at a time, 4 builds of 2 s per square
  (filled of 4, runs used, CPU ms for the four builds):

  | Square | Room | Filled | Runs | ms |
  |---|---|---|---|---|
  | r5c10 | -21.7 | 3 | 41 | 6,641 |
  | r10c5 | -22.1 | 2 | 42 | 5,508 |
  | r6c9 | -29.9 | 1 | 49 | 8,017 |
  | r8c0 | -30.7 | 4 | 10 | 687 |
  | r9c6 | -30.8 | 0 | 59 | 8,033 |
  | r5c4 | -31.0 | 3 | 35 | 4,799 |
  | r8c1 | -31.4 | 3 | 22 | 2,855 |
  | r4c5 | -31.4 | 2 | 39 | 5,689 |
  | r9c0 | -31.4 | 4 | 26 | 3,701 |
  | r8c2 | -34.7 | 4 | 26 | 3,218 |

  The best square (r8c0: every build fills, in 0.1 to 0.2 s) is fourth by room and was never used.
- themeless-15-016, Q: best by room r0c1 (-25.8) 2 of 4 in 6.6 s, second r1c0 0 of 4; the tenth
  square r9c1 (-34.7) 3 of 4 in 3.5 s (fills after 0.2 to 0.8 s).
- themeless-15-001, Q: best by room r10c10 (-22.8) 1 of 4 in 6.7 s; r0c7 (-29.5) 4 of 4 in 2.0 s;
  r1c1 (-30.7) 4 of 4 in 2.7 s.
- theme-rails-15-4-down, Z: seven of the nine squares tried fill 4 of 4; the squares differ less.

So the room a square keeps (the ranking of the first round) does not say which squares lead to a
fill, and choosing almost only the top one or two squares is what makes Q-seeded builds slow or
hopeless on these layouts. That is the brief's "choose homes whose crossings survive".

Stage 2 (bundle `h1`): `seedOptions` takes all ranked squares that can still hold the letter (up
to 24) instead of the top eight, room counts mildly (4 bits behind the best: 1/e as often, was 1.5
bits), and each ranking entry carries a count of what runs showed: +1 for a run seeded there that
ended without a fill (weight times 0.3 each), -2 for a fill; bounds -2 and 12 (`noteSeeds`). The
entries are the runner's (`this.homes`), so later builds of a request start from what earlier
builds learned. The distance penalty between two seeds is as strong as before.

### Lab comparison of stage 2 (`h1`) against `p1`, and why it is not in the delivered engine

`labset3.sh` (`build.mjs`, 8 seeded builds per layout that share one ranking, so what one build
learns the next one has; cap 4 s; bonus 8, scarce 12; Curated; CPU clock; `p1` and `h1` side by
side), outputs `runs/lab3-p1.txt` and `runs/lab3-h1.txt`. Filled of 8 (median ms of the fills),
pangrams:

| Layout, seeds | `p1` | `h1` |
|---|---|---|
| theme-rails-15-4-down, QZ | 0 | 1 (3,398), 0 |
| themeless-15-016, Q | 0 | 3 (1,964), 0 |
| theme-rails-15-11-down, QZJ | 4 (2,647), 0 | 4 (2,764), 0 |
| themed-daily-15-063, QZJX | 4 (2,118), 3 | 4 (1,064), 3 |
| themeless-15-001, QZ | 1 (2,917), 0 | 4 (1,546), 0 |
| themed-daily-15-042, QZ | 1 (1,338), 0 | 0 |
| open-daily-15-002, QZJX (an easy layout) | 8 (144), 8 pangrams | 8 (148), 4 pangrams (W, K, V missing twice each) |

Hard layouts together: 10 of 48 seeded builds fill with `p1`, 16 of 48 with `h1`. On the easy
layout the fills are as fast but half as often a pangram: with room counting less, the seeds stand
in squares that leave less space for the other scarce letters. So `h1` as written trades a gain on
hard layouts for a loss on the 44 easy ones, where today one seeded build is a pangram.

Variant `h2` (commit 3a6bcaf, taken out again by 2081c99): room weighted as sharply as today (1.5
bits), all ranked squares eligible, a failed run costs a factor 0.2. Before any run has failed it
chooses as the base engine does, so easy layouts should be unaffected, and failures then move the
choice to other squares. Lab run queued (`runs/lab3-h2.txt`).

Neither variant is in the delivered engine: the brief asks for a sample comparison before a change
of behavior is kept, and one daily sample takes about 25 minutes here now (my two processes get
about 45% of a core each), with the full table for the delivered bundle still to measure. The
experiment is in the branch history (3a6bcaf) with its test ("seed squares: ...") so the next
round can start from it. What is known: the mechanism (per-square fill rates differ by a factor of
ten and room does not predict them) and the lab numbers above. What is not known: the effect on
whole requests.

## 18:42: a mistake of mine that affects the load during the `p1` daily run

The first draft of the new test looped for ever (an ordinary search on a grid without a fill never
ends), and one of its two `node --test` processes survived my `kill` and ran from 18:12 to 18:42
at about 80% of a core (process 27633, 1,454 CPU-seconds) before I saw it in `ps` and stopped it
with `kill -9`. For that half hour I had three heavy processes instead of two, and the `p1` daily
run (18:20 to 18:47, paused 18:32 to 18:39 for a lab run) was measured beside it. The CPU clock
keeps the allowance equal, but a busier machine does less per CPU millisecond (start call median
2,714 ms in this run against 2,502 ms in the coordinator's base run).

## Daily sample, `p1` (seeds 1 and 2, 108 runs, evaluator, `runs/p1-daily.eval.txt`)

`./measure.sh p1-daily engines/p1.js daily curated 1,2 2`: filled 100 (92.6%), pangram 84, no clear
repeat 100, both 84 (77.8%), invalid 0, quality 64.2, weak answers per fill 3.9, first fill median
2,969 ms (start call 2,714), largest step 120 ms.

Against the coordinator's base record (103 filled, 84 both, quality 63.9, weak 4, largest step
78 ms), `cmp.mjs`: both gained on theme-rails-15-4-down s1 and themed-daily-15-063 s1, both lost
on theme-rails-15-11-down s2 and themed-daily-15-057 s1; fills lost on themeless-15-004 s1, -013
s1, -025 s2, -028 s1 and gained on themeless-15-007 s2. The two bundles search identically (identity
tool), so these nine differences are what two measurements of one search differ by on this machine
(different load, and the time slices follow the clock): 2 runs each way in "both", 4 against 1 in
fills on the themeless layouts, whose first fill comes after 5 to 14 s when it comes.

Steps: largest step per run, base then `p1`: median 27 and 27 ms, 95th percentile 48 and 32 ms,
runs with a step over 40 ms 8 and 1, over 50 ms 4 and 1. The one long step of `p1` is 120 ms in
themed-daily-15-054 seed 2, an easy run (qualified 1.8 s after the start call, 80 polish attempts).
Run again with the trace (`node --trace-gc stepgc.mjs engines/p1.js
themed-daily-15-051,themed-daily-15-054,themed-daily-15-057 2`, `runs/stepgc-easy-p1.log`): 493
steps, largest 25 ms, and two full collections in the process: one while the dictionary loads and
one of 83.9 ms at 10.2 s that takes the heap from 322 to 200 MB, which is the previous case's
engine being collected. That one happens once per case in the benchmark process whatever the
engine does, and now and then it falls into a step. The app has one engine and no previous case.
So the target "no step over 50 ms in the sample" is not met as the benchmark counts it (1 run of
108), and what is left is not engine work. A benchmark that wants the engine's own steps would
collect between cases (`node --expose-gc`, `gc()` after each case's start call) or report steps
net of collections; `bench.mjs` is not my file and is unchanged.

## 18:51: `h2` in the lab, and the rule for adopting it (written before any sample run of `h2`)

Tests on the delivered tree (commit 2081c99, bundle 44be9735...), run 18:47 to 18:51 beside one
lab process: `node --test --test-isolation=none engine/tests/fill2.test.mjs
engine/tests/fill2-brute.test.mjs engine/tests/contract.test.mjs engine/tests/required.test.mjs
engine/tests/settle.test.mjs`: 58 of 58 pass (`runs/tests-final.txt`).

`./labset3.sh h2 engines/h2.js` (`runs/lab3-h2.txt`), same seven layouts, filled of 8 (pangrams),
`p1`, `h1`, `h2`:

| Layout, seeds | `p1` | `h1` | `h2` |
|---|---|---|---|
| theme-rails-15-4-down, QZ | 0 | 1 | 5 (median 767 ms) |
| themeless-15-016, Q | 0 | 3 | 3 |
| theme-rails-15-11-down, QZJ | 4 | 4 | 2 |
| themed-daily-15-063, QZJX | 4 (3) | 4 (3) | 2 (2) |
| themeless-15-001, QZ | 1 | 4 | 3 |
| themed-daily-15-042, QZ | 1 | 0 | 2 |
| open-daily-15-002, QZJX (easy) | 8 (8) | 8 (4) | 8 (8) |

Hard layouts together: 10, 16 and 17 fills of 48. The easy layout is untouched by `h2` (8 pangrams
of 8). Eight builds per cell are few: the totals point one way, single cells do not.

Decision: measure `h2` on the samples instead of completing the table for `p1`. Both cost about the
same computing (about 60 CPU-minutes), `p1` searches exactly as the base engine does, and whether
the seed-square lead helps whole requests is the question of this assignment. I expect to end
about 25 minutes past the two-hour mark because of it.

Rule for adopting `h2`, fixed now:

1. Daily sample, seeds 1 and 2: at least 89 of 108 runs meet both requirements (base 84 in the
   coordinator's run, `p1` 84 in mine: the same search twice), and at least 100 fills.
2. Control sample dailyc, seed 1, base and `h2` side by side on swapped halves: `h2` meets both in
   at least as many runs as base.
3. Daily sample: mean quality not more than 0.5 below base (63.9), weak answers per fill not more
   than 0.3 above base (4.0).
4. Sunday sample, seed 1: fills and "both" not more than one run below the base record's seed 1.

If any of the four fails, the delivered engine stays `p1` (commit 2081c99) and `h2` is reported as
an experiment with these numbers.

## 19:00: `h2` on the daily sample: the rule is not met, `h2` is not adopted

`./measure.sh h2-daily engines/h2.js daily curated 1,2 2` (18:51 to 19:00; the machine was quieter:
start call median 2,093 ms), evaluator (`runs/h2-daily.eval.txt`):

| Daily sample, 108 runs | Filled | Both | Mean quality | Weak per fill | Largest step | p95 of the runs' largest step | Runs with a step over 50 ms | Median start call |
|---|---|---|---|---|---|---|---|---|
| base (coordinator's record) | 103 | 84 | 63.9 | 4.0 | 78 ms | 48 ms | 4 | 2,502 ms |
| `p1` (delivered) | 100 | 84 | 64.2 | 3.9 | 120 ms | 32 ms | 1 | 2,714 ms |
| `h2` (experiment) | 102 | 83 | 64.3 | 4.3 | 55 ms | 36 ms | 1 | 2,093 ms |

Rule 1 asked for at least 89 runs meeting both; `h2` has 83. Against `p1` (`cmp.mjs`): both gained
on themed-daily-15-042 s1, -057 s1, themeless-15-019 s1; lost on theme-rails-15-4-down s1,
themed-daily-15-057 s2, -063 s1, themeless-15-016 s2. So the lead does not carry over to whole
requests. Why, from the runner's stats of the two runs: on the 40 runs of the hard layouts
(themeless, theme-rails, themed-daily-15-012, -033, -042, -057, -063) seeded builds finished 35
times and ran out of their share 71 times with `p1`, and 39 and 81 times with `h2`. The runner
raises the number of seeds after a build that finishes quickly and lowers it after one that runs
out, so quicker seeded builds are turned into builds with more seeds that run out again; and the
fills that come out still lack one of J, X, Z, which a seed square for Q does not help. The other
three points of the rule were not measured (the `h2` control and Sunday runs were stopped at once).

State: the delivered engine is `p1` (commit 2081c99, engine files as in 8f73856). `h2` stays in the
history as commit 3a6bcaf.

Remaining measurements, started 19:00 (`laneA3.sh`, `laneB3.sh`): control sample dailyc at seed 1,
base and `p1` on swapped halves side by side; Sunday sample `p1` seed 1; control sample sundayc at
seed 1, base and `p1`; Sunday sample `p1` seed 2. Then `laneC.sh`: the daily sample at seed 1 run
through `stepgc.mjs` with `node --expose-gc` and a collection forced after each start call, base
and `p1`, to see the steps without the previous case's engine in the heap.

## 19:09 to 19:21: control and Sunday measurements (delivered engine `p1`, bundle SHA-256 44be9735dee9...)

All with the CPU clock, Curated, Advanced, pangram and duplication Require, Quick, 15 s and 40 s,
`"solver":2`, judged by `engine/tools/bench-evaluate.mjs`. Two benchmark processes side by side.
The base rows of daily and Sunday are the coordinator's records (`/home/user/work/integ/runs/i1-*`,
seeds 1 and 2); the base rows of the two control samples are my own runs of `engines/base.js`
(seed 1), run next to `p1` on swapped halves.

| Set, engine | Runs | Filled | Both | Mean quality | Weak per fill | Largest step | Runs with a step over 50 ms | Runs with a step over 40 ms | Median start call |
|---|---|---|---|---|---|---|---|---|---|
| dailyc base, seed 1 | 54 | 48 (88.9%) | 45 (83.3%) | 65.2 | 3.5 | 45 ms | 0 | 1 | 2,136 ms |
| dailyc `p1`, seed 1 | 54 | 49 (90.7%) | 44 (81.5%) | 65.3 | 3.6 | 49 ms | 0 | 1 | 2,148 ms |
| sundayc base, seed 1 | 16 | 12 (75.0%) | 10 (62.5%) | 63.7 | 7.6 | 83 ms | 1 | 3 | 2,050 ms |
| sundayc `p1`, seed 1 | 16 | 12 (75.0%) | 11 (68.8%) | 63.8 | 6.8 | 46 ms | 0 | 2 | 2,231 ms |
| sunday `p1`, seed 1 | 16 | 13 (81.3%) | 12 (75.0%) | 63.6 | 7.3 | 78 ms | 1 | 1 | 1,954 ms |
| sunday `p1`, seed 2 | 16 | 13 (81.3%) | 12 (75.0%) | 63.3 | 7.6 | 36 ms | 0 | 0 | 1,968 ms |

Run by run (`cmp.mjs`):

- dailyc, base to `p1`: both lost on theme-rails-15-2-down s1 and theme-rails-15-3 s1, gained on
  themed-daily-15-061 s1; a fill gained on themeless-15-029 s1.
- sundayc, base to `p1`: both gained on sunday-21-019 s1 (base lacks Q); nothing lost.
- Sunday seed 1, base record to `p1`: a fill and both gained on sunday-21-047; theme-rails-21-12
  goes from both to lacking J. Seed 2: every run ends in the same class as in the base record
  (no fill on sunday-21-007, -023, -031; sunday-21-047 lacks Q).
- Sunday, both seeds: base record 25 filled, 24 both of 32; `p1` 26 filled, 24 both of 32.

These differences are one or two runs per set in both directions. `p1` runs the same search as the
base (identity tool: 7 requests, 0 different), so they are the spread between two runs of one
search under a different load, not an effect of the change. The share of runs meeting both
requirements is therefore not raised by what I deliver.

Runs' largest step, all four sets (from the run records): runs with a step over 50 ms, base 4 of
108 daily, 0 of 54 dailyc, 3 of 32 Sunday, 1 of 16 sundayc (8 of 210); `p1` 1, 0, 1, 0 (2 of 210).
Runs with a step over 40 ms: base 8, 1, 7, 3 (19 of 210); `p1` 1, 1, 1, 2 (5 of 210). The two `p1`
runs over 50 ms are themed-daily-15-054 s2 (120 ms) and sunday-21-031 s1 (78 ms); sunday-21-031 s1
found no fill, so it ran no area attempt at all, and its long step cannot come from the area
attempts' tables (it is in the proof or build search, or a collection of what the benchmark's
previous case left; not traced).

### The four fills that the first `p1` daily run lacks against the base record

themeless-15-004 s1, -013 s1, -025 s2, -028 s1 have a fill in the base record and none in the
`p1` daily run of 18:37 to 18:47 (and themeless-15-007 s2 the other way round). In all four `p1`
records the runner's stats show no area attempt (`letter` 0 tasks, `outcomes` empty): the request
never reached the code I changed, so base and `p1` ran the same code on it and the difference is
what the same search reached in its time. That run had my stray test process next to it for most
of its length (see 18:42). A second `p1` daily run on the quieter machine was started at 19:26
(`laneF.sh`, tag `p1-daily-r2`).

### An `impossible` answer the evaluator could not decide: sunday-21-031 at seed 2

In the Sunday `p1` run at seed 2 the engine answered `impossible` for sunday-21-031 after 32.0 s:
the area proof of the construct stage finished after 8.1 s of proof time and named an area of 54
squares (`impossibleBecause`: `exhaustive_contradiction`, `area`). The evaluator's own check of
that area ran out of its 60 s ("out of time"), so the claim is neither confirmed nor refuted there.
In the base record and in `p1` at seed 1 the same proof search used its whole share (9.1 s) without
finishing and the answer was `no_completion_found`. No run of mine or in the base record has a
Curated fill of this layout. The request found no fill, so no area attempt ran and the code path is
the base engine's. Checks, 19:29 to 19:32 (`laneE.sh`):

- `confirm.mjs` calls the evaluator's own check (`checkImpossible` of
  `engine/tools/bench-evaluate.mjs`, unchanged, imported) on that record with an allowance of 420 s
  instead of 60 s. Result after 118 s of CPU (`runs/confirm-031.txt`): `confirmed`, "every lettering
  of the named area (54 squares) fails". So sunday-21-031 has no Curated fill, like sunday-21-023,
  and the engine's answer was right. In the evaluator's summary it still counts as "not confirmed
  here" because the program's allowance is 60 s.
- The base bundle on the same request and seed (`trace.mjs sunday-21-031 curated 2 engines/base.js
  quick 40000`, `runs/trace-031-s2-base.txt`): `no_completion_found`, proof time 9,093 ms used
  without finishing; start call 2,164 ms there against 1,634 ms in the `p1` run that finished the
  proof. The area proof of this layout needs about as much as its share (9.1 s of the 40 s) on
  this host, so it finishes only when the machine is fast. Lead, not implemented: let the area
  proof go on when its share is used up and no fill has been found; the request would then end as
  a proven `impossible` instead of running to 40 s without an answer. The same may hold for
  sunday-21-007 (no fill in any run, proof share used up); not examined.
- Consequence for reading the Sunday numbers: of the 16 sample layouts two (sunday-21-023, -031)
  have no Curated fill, so at most 28 of the 32 runs can be filled; base fills 25, `p1` 26.

Sunday sample with both seeds in one evaluator group (copies of the four result files whose seed
list says 1,2, `runs/merged/`, `runs/p1-sunday-both.eval.txt`): `p1` 32 runs, 26 filled (81.3%),
24 both (75.0%), mean quality 63.4, weak per fill 7.5, largest step 78 ms, p95 of the runs'
largest step 36 ms, 1 run with a step over 50 ms, said impossible 3 (2 confirmed within the
evaluator's 60 s, the third confirmed as above), 0 invalid fills. Base record: 32 runs, 25 filled
(78.1%), 24 both (75.0%), 63.1, 7.8, 66 ms, p95 62 ms, 3 runs over 50 ms, said impossible 2 (2
confirmed).

## 19:26 to 19:43: the daily sample a second time with `p1`, on the quiet machine

`laneF.sh` (tag `p1-daily-r2`, seeds 1 and 2, the two halves one after the other next to one other
process of mine; load average about 2), evaluator `runs/p1-daily-r2.eval.txt`:

| Daily sample, 108 runs | Filled | Both | Mean quality | Weak per fill | Largest step | p95 of the runs' largest step | Runs with a step over 50 ms | Median start call |
|---|---|---|---|---|---|---|---|---|
| base (coordinator's record) | 103 (95.4%) | 84 (77.8%) | 63.9 | 4.0 | 78 ms | 48 ms | 4 | 2,502 ms |
| `p1`, run 1 (18:37, loaded machine, my stray process next to it) | 100 (92.6%) | 84 (77.8%) | 64.2 | 3.9 | 120 ms | 32 ms | 1 | 2,714 ms |
| `p1`, run 2 (19:26, quiet machine) | 103 (95.4%) | 82 (75.9%) | 64.3 | 4.1 | 49 ms | 30 ms | 0 | 2,223 ms |

Run 2 against the base record: both gained on themed-daily-15-063 s1; both lost on
theme-rails-15-11-down s2 (lacks X), themed-daily-15-042 s2 (lacks Q), themeless-15-016 s2 (lacks
QZ); fills gained on themeless-15-013 s2 and -025 s1, lost on themeless-15-004 s2 and -025 s2.
Run 2 against run 1 of the same bundle and seeds: 11 of 108 runs end in another class (both
gained 1, lost 3; fills gained 5, lost 2). So two runs of one bundle differ by 3 fills and 2 runs
meeting both on this sample. Every difference between base and `p1` in any of the four sets lies
inside that, and so did the 83 of the seed-square experiment `h2`.

## 19:20 to 19:42: steps with a collection forced after each start call (daily sample, seed 1)

`node --expose-gc stepgc.mjs <bundle> <the 54 daily sample layouts> 1`: the benchmark's loop (fresh
context per case, CPU clock, 20 ms steps), with `gc()` twice after each start call so that the
previous case's engine is not collected inside a step. One process per bundle, `p1` 19:20 to 19:29,
base 19:34 to 19:42 (`runs/stepgc-daily-p1.txt`, `runs/stepgc-daily-base.txt`).

| Bundle | Steps | Largest step | Steps over 50 ms | Steps over 40 ms | Steps over 30 ms | Requests with a step over 50 ms |
|---|---|---|---|---|---|---|
| base | 14,420 | 133 ms | 19 | 22 | 23 | 10 of 54 |
| `p1` | 15,413 | 54 ms | 1 | 1 | 1 | 1 of 54 |

Every long step of the base is in the repair stage (22 of the 23 over 38 ms) or polish (1), that
is, in area attempts: themed-daily-15-024, -042, -057, themeless-15-001, -004, -007, -010, -016,
-019, -028. The one long step of `p1` (54 ms) is in the construct stage of original-15-5, where
nothing of mine changed (builds, the square ranking and proofs still allocate their own tables);
it was not traced. All other 15,412 steps of `p1` are at most 30 ms. Forcing a collection changes
when V8 collects next, so these counts are for this condition and are not the benchmark's counts.

## Tests on the delivered tree (engine files of 8f73856, bundle SHA-256 44be9735dee9...)

- 18:51 `node --test --test-isolation=none engine/tests/fill2.test.mjs engine/tests/fill2-brute.test.mjs
  engine/tests/contract.test.mjs engine/tests/required.test.mjs engine/tests/settle.test.mjs`:
  58 tests, 58 pass (`runs/tests-final.txt`).
- 19:20 to 19:25 `node --test --test-isolation=none engine/tests/*.test.mjs` (all 14 files): 135
  tests, 135 pass, 0 fail, 304 s (`runs/tests-all-engine.txt`).
- 19:25 `bash tooling/cloud_session.sh compile`: exit 0, "Compiled 71 sources."
- 19:25 `python3 tests/run_java.py`: exit 0, 16 PASS lines, no failure.
- 19:26 `EngineFlowCheck` (the app's request code against `engine/dist/crossword-engine.js`): exit 0,
  "PASS EngineFlowCheck: 148 checks against the real engine, 34 searches in 30 s, 33 s in all."
- `engine/tools/fill2-identity.mjs` base against `p1`, `--only 3,5,6,8,14,20,21`: "7 requests, 0
  different" (18:10, before the test was added; the engine files have not changed since).
- Not run: `bash tooling/cloud_session.sh check` (the wave 2 brief says not to), anything on a
  phone or an emulator, the held-out set.

## Final state and table

Delivered: commit 8f73856 (engine code and test) plus notes commits; engine files unchanged since.
What it does: the area attempts of the repair and polish stages borrow their three large lookup
tables from the runner instead of allocating them for each attempt. Same search, same answers for a
given seed and step schedule. Not delivered: any gain in the share of runs meeting both
requirements, and nothing for `engine/src/generate.js`.

| Set | Engine | Runs | Filled | Both | Mean quality | Weak per fill | Largest step | Runs with a step over 50 ms |
|---|---|---|---|---|---|---|---|---|
| daily, seeds 1, 2 | base (coordinator's record) | 108 | 103 (95.4%) | 84 (77.8%) | 63.9 | 4.0 | 78 ms | 4 |
| daily, seeds 1, 2 | final, run 1 | 108 | 100 (92.6%) | 84 (77.8%) | 64.2 | 3.9 | 120 ms | 1 |
| daily, seeds 1, 2 | final, run 2 | 108 | 103 (95.4%) | 82 (75.9%) | 64.3 | 4.1 | 49 ms | 0 |
| sunday, seeds 1, 2 | base (coordinator's record) | 32 | 25 (78.1%) | 24 (75.0%) | 63.1 | 7.8 | 66 ms | 3 |
| sunday, seeds 1, 2 | final | 32 | 26 (81.3%) | 24 (75.0%) | 63.4 | 7.5 | 78 ms | 1 |
| dailyc, seed 1 | base (my run) | 54 | 48 (88.9%) | 45 (83.3%) | 65.2 | 3.5 | 45 ms | 0 |
| dailyc, seed 1 | final | 54 | 49 (90.7%) | 44 (81.5%) | 65.3 | 3.6 | 49 ms | 0 |
| sundayc, seed 1 | base (my run) | 16 | 12 (75.0%) | 10 (62.5%) | 63.7 | 7.6 | 83 ms | 1 |
| sundayc, seed 1 | final | 16 | 12 (75.0%) | 11 (68.8%) | 63.8 | 6.8 | 46 ms | 0 |

No invalid fill in any run. Said impossible: Sunday base 2 (sunday-21-023 at both seeds, confirmed),
Sunday final 3 (the same two, and sunday-21-031 at seed 2, confirmed by the evaluator's check with a
longer allowance, see above); none in the other sets.

## Not verified, not done

- The share of runs meeting both requirements is not raised; the target of the brief is not met.
- "No step over 50 ms": met in three of the five final runs (daily run 2, dailyc, sundayc), not in
  daily run 1 (one run, 120 ms) and Sunday (one run, 78 ms, sunday-21-031 seed 1). The 120 ms step
  was not itself traced; a rerun of that case with the trace had no step over 25 ms and showed the
  collection of the previous case's engine (83.9 ms). The 78 ms step and the 54 ms step of the
  forced-collection run were not traced. They are not in area attempts (the first request found no
  fill, the second step is in the construct stage).
- `engine/src/generate.js`: untouched (see "Not done").
- The Sunday layouts without a fill were not run with a longer allowance. sunday-21-023 and -031
  are proved to have no Curated fill; sunday-21-007 is open.
- themeless-15-022: no Curated fill known and no proof.
- Nothing was measured on a phone. All times are host CPU times on a shared machine.
- ProjectStatus is not updated and `HANDOFF.md` is not edited (the briefs leave both to the
  coordinator; the repository's `CLAUDE.md` asks for the ProjectStatus update after a change).

## Process notes

- Three heavy processes instead of two: the stray test process 18:12 to 18:42 (see 18:42), my home
  probes at 18:28, a one-minute `stepgc` trace at 18:48, and evaluator runs (20 s to 2 minutes each)
  next to two benchmark processes at 19:09, 19:12, 19:18 and 19:21.
- Time: started 17:41, so the two hours ended 19:41; the last measurement ended 19:43 and the
  report follows a few minutes later.
- At the end `ps` shows no process of mine.
