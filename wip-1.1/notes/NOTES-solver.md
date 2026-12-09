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
- Nothing else. New files of mine: `engine/tools/fill2-identity.mjs` (the identity tool of step 7),
  `tests/evidence/1.1/solver-dev/` (evidence, with `table.mjs`, `rechecks.mjs`, `steps.mjs`), this
  file. One test added to `engine/tests/fill2-brute.test.mjs`; no existing test was changed.
  `engine/src/policy.js` and `engine/src/adapter.js` are untouched.

## What I touched near the required-word code (for REQ-ENGINE)

`engine/src/fill2.js`:

- `step()`: the loop header (clock rule, one seeding move per pass). The required-word decision
  block inside the loop is unchanged.
- `beginRun()`: the lines before `this.requiredQueue=...` (seeding state). That line is unchanged.
- The frame object lost the fields `direct` and `tried`, and the backtrack section lost the two
  branches of the removed options, which read `frame.required`
  (`if(!frame.required&&this.useLast)...`, `if(!frame.required&&frame.direct&&this.useProbe...)`).
- `prepareRoot()` is unchanged.

`engine/src/fillrun.js`:

- `racer()`: word searches get a `life` field; the `complete` racer (required words) is unchanged.
- `startConstruct()` and `stepConstruct()`: the `complete` racer joins the race in a piece of
  work of its own (the function returns after building it); when it joins is unchanged.
- `beginBuild()`: the home search is built with `required:this.required` (the c7 fix), so it
  reads the runner's list of required words. If that list changes shape, this line follows it.
- `this.required`, `openTest()`, `offer()` are unchanged.

## Log

- 13:38 base engine built, `engine/tests/fill2.test.mjs` 13 of 13 pass on the unchanged sources.
- 13:40 base runs started in the background (daily Curated, Sunday Curated, daily Familiar, Sunday
  Familiar; seeds 1 and 2).
- 13:51 base daily Curated done (two shards). The remaining base runs continue in one process so
  that one slot is free for short lab runs (never more than two heavy processes).
- 14:04 base Sunday Curated done.
- 14:30 first engine change (experiment E1 below) written; 14:39 `fill2-brute.test.mjs` 7 of 7 and
  `fill2.test.mjs` 13 of 13 pass on it; committed.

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

### Base, daily sample, Familiar (108 runs: 54 layouts x seeds 1 and 2)

Engine's own report (`runs/base-daily-familiar-0.json`), written before the first engine change:
filled 77 (71.3%), both 31 (28.7%); seed 1: 37 filled and 16 both, seed 2: 40 and 15. The
independent evaluator, run on the same file at 16:22, gives the same counts (filled 77, pangram
31, no strict repeat 77, both 31, no invalid fill) and mean quality 68.2, weak answers per fill
0.5, answers outside Curated per fill 0.5. First fill median 1,926 ms and p95 10,047 ms, of which the
`start` call is 1,284 ms. Largest step 58 ms, peak RSS 638 MB.

- No fill, 31 runs. Both seeds on 14 layouts: theme-rails-15-4-down, theme-rails-15-11-down,
  themed-daily-15-042, -063, open-daily-15-038, themeless-15-001, -004, -007, -010, -013, -016,
  -022, -025, -028. One seed: original-15-5 (s1), themed-daily-15-033 (s1), themeless-15-019 (s1).
  All 31 runs ended `no_completion_found`; none claimed an impossibility.
- A fill without all 26 letters, 46 runs: Q missing in 37, J 21, Z 18, X 14, K 4, B 2, W 2, V 1,
  Y 1. In 20 of the 46 exactly one letter is missing. No strict repeat was the obstacle in any.
- Where the time went, all 108 runs together: construct 770 s (164 open, 33 seeded and 14 plain
  builds finished, 143 rebuilds ran out of their share), letter repair 432 s, polish 47 s, area
  proof attempts 79 s. In repair, 1,131 large-block attempts ran out of time (360 ms each, about
  407 s of the 432 s) against 106 block attempts that improved the fill.

So with Familiar the picture is the Curated one, stronger: the first fill is the limit on the
open layouts (the word list is smaller), Q is the letter that is missing, the fresh builds mostly
do not finish in their share, and almost all the repair time goes to block attempts that time out.
The same holds in the Curated runs: 711 block attempts timed out (about 256 s of the 277 s of
repair in 108 runs) for 127 that improved the fill; rebuilds took about 180 s for 26 improvements.

### Base, Sunday sample, Familiar: partial

The Sunday Familiar base run was stopped after 7 of its 32 runs (decision at 15:02: the machine
load average was 21 on 4 cores, each benchmark process was getting about 40% of a core, and the
run would have held one of the two benchmark slots for another 40 minutes; the slots are needed
for candidate comparisons). The 7 runs, kept as `runs/base-sunday-familiar-partial.log`:
original-21-4 filled and met both at both seeds (first fill 1,866 and 1,754 ms); original-21-1
(both seeds), theme-rails-21-12 (both seeds) and theme-rails-21-13-down (seed 1) ended without a
fill after 40 s. The other 25 runs were not made. The 1.0.0 baseline filled 11 of 126 Sunday
layouts with Familiar words, so few fills are to be expected there with either engine; this is
not verified for the 1.1 solver beyond these 7 runs and the 14 rechecks of step 5.

## Experiments (step 2)

Each entry: what was tried, how it was measured, what came out. Lab measurements use scratch scripts
that load the built engine in a `vm` context with the CPU clock; sample runs use `bench.mjs --clock cpu`
and the independent evaluator.

### E0. Existing search options, no code change (did not help)

Base engine, Curated, whole-grid `open` builds, 16 builds each on theme-rails-15-2 (median ms):
default 655, `lookahead` 4 453, `lookahead` 8 738, `tryLimit` 24 645, `slotOrder` 3 912 (14 of 16
filled), `lastConflict` 482. The default's own median was 788 ms in another set of 16 builds, so
the two that look better (lookahead 4, lastConflict) are inside the spread between random streams.
`restartBase` 15, 100, 200, 1000 and "never restart" and `tryLimit` 24, 32, 192 did not fill
themeless-15-022 in 20 s of one build. Conclusion: none of the unused options is worth keeping
for speed or for first fills; they go in the cleanup (step 7).

### E0b. Warm whole-grid search with one letter forced at a ranked square (did not help)

Idea: keep the fill in hand as the value order and force the missing letter at a square chosen by the
home ranking, searching the whole grid instead of a window. theme-rails-15-11-down, 312 attempts of
150 ms: 2 successes; attempts stall at depth 11 to 36 of 68. Not better than the window repair that
exists. Dropped.

### E0c. Seeded builds: other `scarce` and `letterBonus` values (no effect beyond noise)

Other values of `scarce` and `letterBonus` for seeded builds were tried in the lab on
theme-rails-15-11-down and original-15-5. The differences in missing letters per fill were inside
the spread between random streams; the individual numbers were not kept. Left as they are.

### E1. Cheaper propagation and exact blame for repeat skips (kept)

Changes in `engine/src/fill2.js` (search core, nothing in the required-word code):

1. The propagation queue takes the entry with the fewest remaining words first instead of first in,
   first out (a wipeout is found after fewer revisions).
2. `narrow` has a path for the common case where one letter is forced or removed (no temporary mask
   union), and `revise` finds supports for the letters that lost theirs either by scanning the word
   blocks per letter (few letters lost) or by one pass over the remaining words (many lost),
   whichever is cheaper.
3. A candidate skipped because it repeats an answer in the grid (same word, or a strict repeat
   family) now blames the decisions that fixed that other answer, not every decision so far. The
   search keeps `wordOwner` and `keyOwner` maps for this, undone with the trail. Soundness: the
   skipped word is impossible exactly because the other answer holds its word, and that answer is
   fixed because of the decisions in its reason set, so the conflict set is still a superset of a
   true explanation. Checked by the brute-force comparison (7 of 7).

Measured with `build.mjs` (12 `open` builds, CPU clock, Curated), base then E1:
theme-rails-15-2 total 6,883 ms to 5,258 ms, 301 to 177 us per search visit; themeless-15-001
11,352 to 10,176 ms, 273 to 189 us per visit; open-15-2 unchanged (builds of 30 ms are dominated
by setup). Backjumps stay rare (7 to 14 and 80 to 96 over the 12 builds): the exact blame is
correct but is not where the time is. Sample-level effect is measured together with E2.

### E2. Seeded build rounds with ranked homes, fresh first-fill searches, step bounds (variant V1)

What changed (files `engine/src/fill2.js`, `engine/src/fillrun.js`; nothing in the required-word code):

- `FillSearch.startHomes/stepHomes`: for a letter, the 24 squares with the most words through both
  crossing answers are tried one at a time: place the letter alone at the root, propagate, record
  the room left (sum of log2 of remaining words per open answer, less the root's). Time-sliced.
- Seeds are placed from that ranking (`seedOptions`: top 8 squares that still take the letter,
  chosen with weight exp((room - best) / 1.5), squares near an earlier seed penalised), and
  seeding is done one propagation per search move (`seedNext`) instead of all at once.
- Runner: after the first fill, fresh builds come in rounds (`startRound`, `nextBuild`). A build
  seeds the letters that fills so far missed most often (Q, Z, J, X stand in), `seedCount` of
  them: 4 when the first build took at most 300 ms, 3 up to 1 s, else 2; one more after a build
  that took less than half the round's share, one fewer after a build that ran out of it. The
  open racer no longer runs beside the seeded build. A first fill that lacks Q, Z, J or X (or any
  quick layout) goes to a round first, otherwise to letter repair first as before. Round share:
  max(1.5 s, min(4 x first build, remaining / 4)); it was max(0.6 s, ...).
- While there is no fill, each whole-grid search is replaced by a fresh one after 1.5 s of its own
  time (3 s on 21 x 21), each replacement getting twice as long (the "fresh" idea).
- Step bound: the clock is read every eighth move or after 20,000 word-list chunks of propagation
  (about 1 ms here), whichever comes first; see C10 below.

Lab numbers behind the design (Curated, 10 builds, 3 s cap, engine-ranked homes, CPU clock):

| Layout | Seeds | Filled | Pangram | Median ms | Missing in the fills |
|---|---|---|---|---|---|
| original-15-5 | QZJX | 9 | 4 | 1,374 | F 2, K 2, W 1 |
| original-15-5 | QZ | 10 | 0 | 371 | X 8, J 7, V 3, F 2, K 1 |
| theme-rails-15-2 | QZJX | 1 | 0 | 1,202 | W 1 |
| theme-rails-15-2 | QZJ | 9 | 3 | 1,464 | X 5, V 2, K 1, W 1, F 1 |
| theme-rails-15-2 | QJX | 7 | 1 | 1,004 | Z 6, W 1, F 1 |
| theme-rails-15-2 | QZ | 10 | 1 | 978 | J 9, X 4 |
| theme-rails-15-2 | JX | 10 | 0 | 867 | Q 10, Z 7, V 1 |

So a scarce letter is in the fill when it was seeded and mostly absent when it was not, and the
number of seeds a layout can carry differs (four on original-15-5, three on theme-rails-15-2):
hence the count that adapts. The first share of 0.6 s was too short for four seeds on a quick
layout (median 1.4 s), hence 1.5 s.

V1 on the hard subset (17 layouts that did not meet both in base, seeds 1 and 2, Curated, Quick,
15 s, CPU clock; `runs/v1-hard-curated-partial.log`). Stopped after 25 of 34 runs to free the slot
once the question it was run for was answered. Engine's own report, same 25 runs:
base met both in 4 (original-15-5 s1, theme-rails-15-2 s1, themed-daily-15-057 s1,
themeless-15-013 s1) and had no fill in 2; V1 met both in 10 (original-15-5 both seeds,
theme-rails-15-2 both, themed-daily-15-012 both, -042 s1, -057 s2, -063 both) and had no fill in 4.
Lost against base: themed-daily-15-057 s1 (both -> not), themeless-15-013 s1 (both -> no fill),
themeless-15-004 s1 and themeless-15-007 s2 (fill -> no fill). Gained a fill: themeless-15-013 s2.

Finding: the "fresh" replacement costs fills on 15 x 15. The base records show why: the slow first
fills come from the search without letter preference (`plain`): 7 of the 9 Curated daily first
fills later than 2.5 s, both Sunday fills later than 20 s, and 11 of 17 slow Familiar fills. That
search needs several seconds in one piece on the open layouts, and replacing it after 1.5 s threw
its work away three times for one fill gained. Decision: no replacement on 15 x 15. On 21 x 21 it
stays, with 3 s for the search with letter preference and 6 s for the one without, because of
these lab numbers (whole-grid builds, E1 engine, 20 s cap): sunday-21-063 `open` fills after
402, 491, 1,463, 9,204 and 15,333 ms (heavy tail); sunday-21-039 `open` 2 of 5 and `plain` 2 of 5
(about 4 s when it fills, more than 20 s otherwise); `phase: 0` (no remembered words) was worse on
sunday-21-039 (0 of 5) and about the same on sunday-21-063 (4 of 5), so it is not used. The
Sunday sample comparison below is the test of this decision at the level of whole requests.

### E3. Shorter block attempts in letter repair (kept)

`scratch/blocks.mjs` times every repair attempt by outcome (base engine, Curated, five hard
cases: theme-rails-15-11-down s1, themeless-15-007 s1, themed-daily-15-063 s1, original-15-5 s2,
themed-daily-15-012 s1). Named-square attempts: 1,698 ruled out at the start in 274 ms together,
20 ran out of their 60 ms, 1 succeeded. Block attempts: 458 ruled out at the start, 111 ran out
of their 360 ms (39.8 s, 95% of all repair time), 4 succeeded, after 13, 34, 100 and 326 ms.
So a block attempt now gets twice an ordinary attempt (120 ms in Quick) instead of six times:
three of the four successes fit, at a third of the cost per failure. Not measured separately at
the sample level; it is part of the final candidate.

### Step 7 done early: unused options removed (commit 8b16e23)

`diverse`, slot order modes 1 to 5 with `degreePower`, `lookahead` (with `lookaheadMin`,
`lookaheadQuality`), `probe` (with `probeBack`, `alive`) and `lastConflict` are gone from
`fill2.js`; E0 above is why. Done before the final measurements, not after, so that the final
numbers are measured on the code that is delivered. Identity of default behavior: bundle before
(`c3b.js`, commit 1b7e979) against bundle after (`c4.js`, commit 8b16e23) with
`engine/tools/fill2-identity.mjs` under the counted virtual clock; see "Identity check" below.

## Decision at 15:21: measurement plan cut to what the machine allows

Measured with `ps` over 30 s: every helper session gets about 37% of one core in total, however
many processes it runs (my two processes got 5 and 6 CPU-seconds in 30 s; single processes of
other helpers got 11 to 12). So the benchmark capacity left is about 0.37 CPU-minutes per minute,
roughly 55 CPU-minutes until 17:50, against about 140 for the plan in the brief (final candidate
on both samples with two profiles at two seeds, both confirmation sets for base and candidate,
the rechecks, Deep, the host suite). By the plan (sections 2 and 4: honest measured evidence
before claims), the order of what is run, most important first:

1. Final candidate on the daily sample, Curated, seeds 1 and 2 (the main comparison).
2. Final candidate on the Sunday sample, Curated, seed 1 first, seed 2 if time allows.
3. Rechecks of step 5: sunday-21-023 and -031 with Clean; the 14 Sunday layouts 1.0.0 called
   impossible; the constrained set.
4. A reduced confirmation set (overfitting check).
5. One Deep run.
6. The host suite once at the end.

Not run, and reported as not verified: the final candidate with Familiar words on either sample,
the full confirmation sets, and whatever of 2 to 5 does not fit. No further engine change is made
after the candidate `c5` unless a test fails, because nothing could be measured again.

## C10: bounding a step (step 4)

Where a `step` call ran past its `budgetMs` in the base engine (read from the code, and attributed
with a wall-clock probe on theme-rails-15-11-down, budget 18, largest step 34 ms on a busy machine,
pieces of up to 14 ms each):

1. `FillSearch.step` and `stepRegion` read the clock only every eighth move. A move is one word
   tried with its whole propagation; on a hard grid eight of them take 16 to 40 ms.
2. `seed()` placed every seed letter in one go: up to three propagations per letter, no clock.
3. Building a search and propagating the request once (`new FillSearch`, `prepareRoot`) cannot be
   interrupted: measured 1 to 3 ms and 4 to 10 ms of CPU for a whole grid (`scratch/calib.mjs`).
   The runner started such a search whenever the previous piece ended, however little of the
   call's time was left.

Changes:

1. The clock is read every eighth move or after 20,000 word-list chunks of propagation work,
   whichever comes first (`WORK_SLICE`; `this.work` is counted in `narrow`, `revise` and
   `crossCount`). Measured: 16,000 to 22,000 chunks per CPU millisecond on the hard layouts, so
   the clock is read about once a millisecond there. Light moves keep the old rhythm, so the
   counted virtual clock of the tests advances as before on easy grids.
2. Seeding is one propagation per move (`seedNext`), inside the same loop and under the same
   clock rule. The home ranking (`stepHomes`) reads the clock after every square it tries.
3. `FillRunner.step` does not start a search (an area attempt, a home ranking, or the first
   propagation of a whole-grid build) when the call has already done work and has less than 7 ms
   left (`START_MARGIN_MS`); the start waits for the next call.

Not bounded: one move (a word with its propagation chain), building one search and its first
propagation, and checking a finished fill (`validateWitness`, `evaluatePolicy`) are still single
pieces. A step can therefore still run past its time by the length of one such piece. The CPU
clock used for these measurements advances in 4 ms ticks on this host, so the figures below are
good to about 4 ms.

Largest `step` call under `--clock cpu` (the benchmark calls `step` with `budgetMs` 20, the app
uses 18; the figure covers the whole command with its reply). Before = base, after = c6 on the
samples and c7 on the rechecks; made with `tests/evidence/1.1/solver-dev/steps.mjs`:

| Result set | Runs | Largest step | p95 of the runs' largest step | Median | Runs over 50 ms |
|---|---|---|---|---|---|
| daily Curated, base | 108 | 73 ms | 47 ms | 31 ms | 4 |
| daily Curated, c5 | 108 | 47 ms | 33 ms | 27 ms | 0 |
| daily Curated, c6 | 108 | 45 ms | 40 ms | 27 ms | 0 |
| Sunday Curated, base | 32 | 84 ms | 72 ms | 44 ms | 12 |
| Sunday Curated, c5 (seed 1) | 16 | 44 ms | 44 ms | 35 ms | 0 |
| Sunday Curated, c6 | 32 | 53 ms | 48 ms | 29 ms | 1 |
| daily Familiar, base | 108 | 58 ms | 50 ms | 36 ms | 3 |
| 14 Sunday rechecks (area proofs), c5 | 14 | 76 ms | 76 ms | 43 ms | 1 |
| 14 Sunday rechecks (area proofs), c7 | 14 | 48 ms | 48 ms | 32 ms | 0 |

So the worst step fell from 73 to 45 ms on 15 x 15 and from 84 to 53 ms on 21 x 21, the typical
run's worst step is 27 to 29 ms for a budget of 20 (the budget, one 4 ms clock tick and a few
milliseconds), and the proof attempt no longer joins in one long piece (76 ms with c5, at most
39 ms in the 13 runs of c7 that ended in a proof). A step still does not always return close to
its budget: 25 to 33 ms over in the worst runs.

What is left, measured at 16:50 with `scratch/calib.mjs` on bundle c8 (CPU time, quiet machine):
the first propagation of a whole-grid search takes 8 to 22 ms on sunday-21-047 and sunday-21-039
(4 to 9 ms on themeless-15-016), in one piece, and one `step(1)` call of a running search took
up to 15 to 17 ms on those two layouts (11 ms on the 15 x 15 one). The runner starts such a search
whenever at least 7 ms of the call are left, so a call can run about 15 ms past its time on
21 x 21 for that reason alone. Next step, not taken because the result could not be measured
again in the time left: give a whole-grid search start a call of its own in the construct stage
(`if(worked&&this.startsSearch()&&(this.stage==='construct'||slice<START_MARGIN_MS))return;`),
which would bound a call to about the length of the start itself; and after that, time-slice
`prepareRoot()`. Also not bounded: a fill rejected by the runner's `accept` filter costs one
`evaluatePolicy` call that the work counter does not see, and several can fall between two
readings of the clock in a small window search. Not measured to matter (three of c6's six
longest daily steps, on layouts that finish in a few seconds, were run again singly with the
trace script and stayed at 24 to 26 ms, so part of the long steps in the benchmark is something
outside the engine's own work, probably garbage collection after the previous case).

## 15:46 to 15:56: first results of candidate c5, and candidate c6

At 15:46 the machine load fell (load average 21 to about 9) and my two processes together got about
1.3 CPU-seconds per second, so more of the plan in the brief fits after all. What is run is listed
in `scratch/jobs.txt` (two at a time); what was finally run and what was not is in the report.

Candidate c5 (commit a706346, bundle SHA-256 bbd18fab...) so far:

- Daily sample, first half (27 layouts by position in the sample, seeds 1 and 2, 54 runs),
  engine's own report: c5 filled 51 and met both in 43; base filled 52 and met both in 42 on the
  same runs. Met both with c5 and not base: original-15-5 s2, themed-daily-15-057 s2,
  themed-daily-15-063 s1 and s2. The reverse: theme-rails-15-4-down s2, themeless-15-013 s1,
  themeless-15-019 s2. Fill lost: themeless-15-007 s2, themeless-15-025 s2. Fill gained:
  themeless-15-013 s2. So the gain on the whole half sample is one run, far less than the hard
  subset suggested: the hard subset was chosen as base's failures, so base could only look worse
  there (regression to the mean). The outcome of one run on the open layouts moves with the random
  stream in both engines.
- What the losses have in common: rounds whose seeded builds run out of their share (4 of 6
  builds on theme-rails-15-4-down s2, 4 of 5 on themeless-15-013 s1, 3 of 6 on themeless-15-019
  s2), 8 to 11 s of the 15 s in the construct stage. Where base met both on these runs it did so
  by letter repair within 2 to 4 s of the first fill. Ideas not tried for lack of measuring time:
  letter repair before the first round on every layout, halving a round's share after a build
  runs out of it, giving up seeded builds for the request after the first one that does not finish.
- Sunday sample, seed 1 (16 runs), evaluator: c5 filled 12, met both in 11; base 9 and 9. Fills
  gained: theme-rails-21-12, sunday-21-039, sunday-21-063 (the three layouts that fill at one seed
  and not the other in base, which is what replacing a search that has had its time is for).
  None lost. sunday-21-023 reported impossible, confirmed by the evaluator. Largest step 44 ms
  (base 72 ms at seed 1).
- Step 5 with c5: all 14 Sunday layouts that 1.0.0 called impossible were reported impossible by
  c5 with Familiar words as well, after 7.4 to 29.6 s (area proofs). The evaluator's check of
  these was stopped to free the slot and is repeated on the c6 runs. With Clean, sunday-21-023 was
  reported impossible after 20.6 s (the evaluator's own search ran out of its 60 s on it: not
  confirmed, not refuted) and sunday-21-031 ended without a fill and without a proof after 40 s
  (the proof attempt had 9.1 s).
- Largest step in the 14 rechecks: 76 ms (sunday-21-006), at the moment the proof attempt joins
  the race: `racer('prove')` built the search, `startRegion` propagated the request and the first
  slice of the proof ran, all in one piece (trace: 47 ms at that moment).

Candidate c6 = c5 plus only this: search starts in the construct stage are pieces of their own.
`startRegion` leaves the first propagation to the first `stepRegion` call; a search that joins the
race (plain, complete, prove) or replaces one (fresh) is built in a piece of its own; a round's
next build is set up by the next piece (`nextBuild` marks it, `beginBuild` does it); and
`FillRunner.startsSearch()` is the one rule for what counts as a start for the 7 ms margin. No
change to what is searched or in what order. c5's runs are kept as a second measurement of the
same strategy (it shows how far two runs of one strategy differ); c6 is the final candidate and
is measured again on both samples. `fill2.test.mjs` 13 of 13 on c6.

## 16:00 onward: measuring c6, and how far base and candidate runs can be compared

State at 16:10: commit 88234f4 (c6) is the final code unless a test or the Deep check forces a change.
`fill2.test.mjs` 13 of 13 and `fill2-brute.test.mjs` 7 of 7 on it. Running from the job list
`/home/user/solver-scratch/jobs.txt` (two jobs at a time, output in `runs/pool.out`): c6 on the daily
sample (two shards), then a Deep trace, c6 on the Sunday sample, the rechecks of step 5, both
confirmation sets (base and c6), the host suite, the identity check part 2, the constrained set,
a Deep trace on 21 x 21, and c6 with Familiar words on half the daily sample.

A control that matters for every time in the tables: the `start` call (building the profile; the
same code in base and candidate) took a median 2,306 and 2,261 ms of thread CPU time in the base
daily runs (13:40 to 13:51, quieter machine) and 2,989 and 2,796 ms in the c5 daily runs (15:25 to
16:02, load average 9 to 21). So one unit of work cost about a quarter more CPU time during the
candidate runs: the CPU clock removes waiting from the measurement but not the slowdown of a busy
machine (shared caches, cores shared between threads). Consequences:

- The candidate was measured with less computing inside the same 15 s and 40 s than base was. Counts
  on the two samples are therefore biased against the candidate, and so are its times.
- The confirmation sets are run differently for that reason: base and c6 at the same time, each on
  half the set, then the halves swapped (`base 0/2 then c6 0/2` beside `c6 1/2 then base 1/2`), so
  both engines meet the same load. That comparison is the one to trust for times.
- Tables give the median `start` time of each run set, so the reader can see the load it met.

Mistake found and fixed at 16:03: a job that waited for the c5 run with `pgrep -f <pattern>` matched
its own command line and waited for ever; killed, and the c6 shard queued again. Two minutes lost,
no result affected.

Step 3 bookkeeping (how often the confirmation sets were run): each confirmation set is run once
with base and once with c6 (Curated, seed 1), after the candidate was final. Nothing was tuned
afterwards. Two layouts of the Sunday confirmation set (sunday-21-003, sunday-21-043) are among
the 14 layouts of step 5 and were therefore also run with Familiar words, once with c5 and once
with c6, as rechecks. `heldout.json` was never run; its 52 ids were only compared with the ids
that were run (no overlap with the catalog).

## 16:17: a defect in my own new code, found by rereading and fixed (bundle c7, commit 7543454)

While the c6 runs were going I reread the home ranking for the edge I had listed as unreachable
(a home search whose first propagation fails). It is reachable, and it threw:

- `stepHomes` sets `homesDone` when `prepareRoot()` fails. The runner keeps one home search per
  request and asks it again at the next seeded build (`startHomes` for the letters still
  unranked). The second `stepHomes` found `rootReady` set, skipped `prepareRoot()` and called
  `undo(this.rootMark)` with no mark: `TypeError: Cannot read properties of undefined`.
  Reproduced at the level of the search core (`/home/user/solver-scratch/t/homes-root.mjs`: a
  3 x 3 request whose answers each have words but whose first propagation fails; the second
  call threw on the source of commit 3f1ecfd).
- When it can happen through the runner: the home search was built without the request's
  required words, so it saw fewer words than the builds. The throw needs a contradiction that
  only propagation finds: every answer has listed words of its own, but the request is
  consistent only with a required word from outside the wordlist (for example locked letters in
  several answers that cross the required word's answer, which together rule out every listed
  word for it). The first seeded build would then run without homes and the second would throw
  inside `step`. Corrected at 16:35 after reading the constructor: when an answer has no listed
  word at all (a length the list lacks, or locked letters on the answer itself that only the
  outside word matches) the search is marked infeasible when it is built, and the ranking ended
  without homes on every call even before the fix; the commit message of 7543454 names that
  wider case and is wrong on this point. I did not reproduce the throw through the public API
  (no time to construct such a request); the reasoning is from the code, and the reproduction
  is on the search core.
- Fix, two lines: `stepHomes` ends without homes whenever no root mark exists
  (`||!this.rootMark`), on every call; and the runner gives the home search the request's
  required words (`required:this.required`), so the ranking sees the words the builds see.
  Regression test added to `engine/tests/fill2-brute.test.mjs` ("home ranking: a request whose
  first propagation fails has no homes, however often it is asked"); it passes, and the same
  scenario throws on the source before the fix.
- What this means for the measurements: for a request without required words the two lines
  change nothing (`required` is the empty list as before, and a root mark exists whenever the
  first propagation succeeded). Every catalog run is such a request. The daily and Sunday sample
  runs were made with c6 (commit 88234f4, bundle 62645274...); everything started after 16:21
  (the rechecks, both confirmation sets, the constrained set, the 21 x 21 Deep trace) runs with
  c7 (commit 7543454, bundle e09531da...). An identity check of c6 against c7 under the counted
  virtual clock on eight requests, four of them with required words, is queued
  (`runs/identity-c6-c7.txt`).
- This touches code REQ-ENGINE may care about: `FillRunner.beginBuild` now passes
  `required:this.required` to one more `FillSearch`. Nothing in the required-word code itself
  changed.

## Step 6 (Deep), first trace: theme-rails-15-11-down, Curated, seed 1, Deep, 180 s (bundle c6)

`node /home/user/solver-scratch/trace.mjs theme-rails-15-11-down curated 1 engines/c6.js deep 180000`
(CPU clock; a line is printed whenever the stage or the best fill changes; output kept as
`runs/deep-theme-rails-15-11-down.txt`):

- first fill at 3.9 s (the `start` call is 3.3 s of that), lacking J and Q; J found by letter
  repair at 9.5 s;
- 9.5 s to 77.1 s: Q missing all the time. Five rounds of fresh builds of about 2.5 s each
  alternate with letter-repair bursts of about 12 s each. No progress in 68 s;
- 77.9 s: a seeded build is a pangram (objective 54.9). Polish raises it to 59.9 by 81.5 s;
- 81.5 s to 155.4 s: polish finds nothing better (74 s); then four improvements between 155.4
  and 156.7 s (objective 74.9); nothing more until the allowance ends at 183.2 s.
- The runner's account: construct 10 builds, 13.4 s (5 seeded builds finished, 4 ran out of
  their share); letter repair 776 attempts, 60.8 s, 1 success; polish 1,000 attempts, 105.1 s,
  9 improvements. Result: complete, qualified, reason `budget`. Largest step 41 ms.

Reading: the long allowance is not idle (the engine works throughout, reaches the pangram that
Quick does not reach on this layout and seed, and still improves the fill at 156 s), but two
long stretches produce nothing. In the letter phase Deep spends five sixths of its time in
repair bursts (`repairMs` 12,000 for Deep) that yielded one letter in 776 attempts, and one
sixth in the builds that produced the pangram. That matches the diagnosis (repair succeeds
early in a burst or not at all; block attempts mostly run out of time). Candidate fix: a shorter
repair burst for Deep (`FILL_LIMITS.deep.repairMs` 12,000 to about 4,000), which would have
given about three times as many rounds in the same 68 s. Not changed: it is one trace on one
layout, and a change to the Deep limits needs its own comparison on several layouts and seeds,
which does not fit in the time left (the host suite must run on the final code). Reported as a
recommendation with this evidence. The polish plateau (74 s without an improvement, then four
within 1.3 s) is the nature of the random local search over windows; a restart from a different
qualifying fill is the idea not tried.

## 16:27: a comparison for the Deep finding, with the rule fixed before the runs

The machine is quieter now (load average about 5), so the comparison I had ruled out fits after
all. Variant `c7d` = c7 with one constant changed, `FILL_LIMITS.deep.repairMs` 12,000 to 4,000
(built outside the worktree from a copy of commit 7543454; bundle 3c8ee4da...). Both bundles run
side by side: theme-rails-15-11-down, themed-daily-15-063 and themeless-15-016 (three layouts on
which base's Quick fills lacked a scarce letter at both seeds), Curated, seeds 1 and 2, Deep,
90 s of CPU time per run (not the app's 180 s: twelve runs of 180 s do not fit).

Rule, written before the runs: adopt 4,000 for Deep if it qualifies at least as many of the six
runs as 12,000 does and its median time to qualify on the runs both qualify is not later.
Otherwise keep 12,000 and report the numbers. Six pairs are few and first fills are heavy-tailed,
so whatever comes out is weak evidence; the reason to try the change at all is the trace above
together with the diagnosis (repair succeeds early in a burst or not at all). If it is adopted,
the delivered bundle differs from c7 in that one Deep constant, which no Quick, Balanced or Best
request reads, and the host suite is run again on it; c7 stays the checked fallback.

## 16:32: the host suite passes on c7; c6 and c7 identical on eight requests

- `bash tooling/cloud_session.sh check` on commit ee3b3d0 (the code of 7543454, bundle e09531da...;
  the tree was clean): 16:22:23 to 16:32:23, exit 0, "Session host checks passed." Engine tests
  80 of 80 (among them all of `fill2.test.mjs`, `fill2-brute.test.mjs` with the new regression
  test, and the public API against brute force); the Java model, export and Javet checks; the
  frozen traces of the 1.0 search `"passed": true, "cases": 46, "failures": []`. Output kept
  as `runs/host-check-c7.txt` in the scratch directory.
- `node engine/tools/fill2-identity.mjs --a c6.js --b c7.js --budget 3000 --only 0,3,7,15,26,27,28,29`:
  "8 requests, 0 different" (open-15-2, original-15-5, themed-daily-15-012 with Familiar,
  sunday-21-063, and required-15-1 to required-15-4 with Familiar). So the samples measured with
  c6 stand for c7 as far as this check and the argument above go.

## 16:42: the Deep comparison, and the change it decided (bundle c8, final)

`runs/deepab-c7-0.json` (repair burst 12,000 ms, bundle c7) and `runs/deepab-c7d-0.json` (4,000 ms,
bundle 3c8ee4da...), run side by side, Curated, Deep, 90 s, evaluated with `bench-evaluate.mjs`:

| Deep repair burst | Runs | Filled | Both requirements | Mean quality | Weak answers per fill | Largest step |
|---|---|---|---|---|---|---|
| 12,000 ms (c7) | 6 | 6 | 1 | 59.8 | 6.0 | 28 ms |
| 4,000 ms | 6 | 6 | 5 | 60.5 | 5.0 | 39 ms |

Per run (12,000 then 4,000): theme-rails-15-11-down seed 1 lacks Q, then both at 50.1 s; seed 2
lacks V, then both at 88.1 s; themed-daily-15-063 seed 1 both at 58.7 s, then both at 47.9 s;
seed 2 lacks Q, then both at 14.7 s; themeless-15-016 seed 1 lacks Q and X, then both at 53.0 s;
seed 2 lacks Q and Z, then lacks F and Q. Four runs gained, none lost, and the one run both
qualified is earlier with 4,000. The rule written before the runs is met, so
`FILL_LIMITS.deep.repairMs` is 4,000 from here on. Six pairs remain weak evidence; what carries
the decision is that the direction matches the diagnosis and the first trace.

The edit is that one constant. The worktree bundle after it has SHA-256 3c8ee4da..., the same file
that was measured as `c7d`; it is kept as `engines/c8.js`. No Quick, Balanced or Best request
reads `FILL_LIMITS.deep`, so every Quick measurement made with c6 or c7 stands for c8. The host
suite is run again on this commit, and c7 against c8 is put through the identity tool on two
Quick requests and one Deep request.

## Results on the two samples (evaluator; tables and per-layout lists in `tests/evidence/1.1/solver-dev/`)

Daily sample, Curated, Quick, 15 s, seeds 1 and 2, 108 runs:

| Engine | Filled | Both | Seed 1 both | Seed 2 both | Mean quality | Weak per fill | Largest step | Median start call |
|---|---|---|---|---|---|---|---|---|
| base | 102 | 79 (73.1%) | 41 | 38 | 64.2 | 3.7 | 73 ms | 2,282 ms |
| c5 | 102 | 86 (79.6%) | 43 | 43 | 64.1 | 4.0 | 47 ms | 2,876 ms |
| c6 | 102 | 83 (76.9%) | 41 | 42 | 64.2 | 3.7 | 45 ms | 2,857 ms |

c5 and c6 are two measurements of one strategy and differ on 5 runs in "both" and on 6 runs in
whether there is a fill. Stable against base: 7 runs gained in both measurements, 3 lost in
both; 4 gained in one only, 1 lost in one only. Honest reading: not worse than base, a gain of
4 to 7 runs in 108 that is about as large as the difference between two runs of the same code,
no change in quality, measured while the machine was about a quarter slower for the candidate.
At seed 1 c6 equals base. The open themeless layouts are not helped: there the seeded builds
mostly run out of their share.

Sunday sample, Curated, Quick, 40 s, seeds 1 and 2, 32 runs (start calls equal, 2.54 s and 2.56 s):

| Engine | Filled | Both | Seed 1 filled / both | Seed 2 filled / both | Mean quality | Weak per fill | Largest step |
|---|---|---|---|---|---|---|---|
| base | 22 (68.8%) | 20 (62.5%) | 9 / 9 | 13 / 11 | 63.0 | 8.1 | 84 ms |
| c6 | 25 (78.1%) | 21 (65.6%) | 12 / 11 | 13 / 10 | 63.3 | 7.9 | 53 ms |
| c5, seed 1 only | 12 of 16 | 11 of 16 | 12 / 11 | not run | | | 44 ms |

Three fills gained, all at seed 1, on layouts base fills at seed 2 (theme-rails-21-12,
sunday-21-047, sunday-21-063); none lost. One "both" lost at seed 2 (sunday-21-039: filled
earlier than base, Q not found in the time left). sunday-21-007 and sunday-21-031: no fill and
no proof at either seed in either engine. sunday-21-023: impossible at both seeds in both
engines, each report confirmed by the evaluator.

## Step 5 results (bundle c7; lists in the evidence README)

- The 14 Sunday layouts 1.0.0 reported impossible (Familiar, Quick, 40 s, seed 1): none filled;
  13 reported impossible by an area proof after 7.5 to 11.9 s, and the evaluator's own search
  confirms all 13 ("every lettering of the named area fails", areas of 46 to 72 squares);
  sunday-21-003 ended without a fill and without a proof after 40 s (its proof attempt had
  9.1 s). With c5 the same layout was reported impossible after 29.6 s on an area of 101
  squares; the evaluator's check of the c5 reports is queued. Largest step 48 ms (c5: 76 ms).
- Clean words (Quick, 40 s, seed 1): sunday-21-023 reported impossible after 21.6 s on an area
  of 54 squares, confirmed by the evaluator this time (with c5 the evaluator had run out of its
  60 s of wall time on a busier machine). sunday-21-031: no fill and no proof in 40 s (proof
  attempt 9.1 s, still running at the end). So the old claim holds for 023 and is not
  reproduced for 031. A run of 300 s with Clean words on 031 is queued.
- The constrained set: queued.

## 16:54: the host suite passes on c8; c7 and c8 identical on three requests

- `bash tooling/cloud_session.sh check` started 16:46:06 on commit 528bd2d (engine code of commit
  8ea6a59, bundle 3c8ee4da..., which the trace check names as `candidateEngine`; the only
  uncommitted change was a notes edit) and ended 16:53:36 with exit 0, "Session host checks
  passed.": engine tests 80 of 80, frozen traces `"passed": true, "cases": 46, "failures": []`.
  Output: `runs/host-check-c8.txt` in the scratch directory, copied to the evidence directory.
- `fill2-identity.mjs --a c7.js --b c8.js --only 0,3,12`: "3 requests, 0 different" (two Quick
  requests and one Deep request that qualifies at once and so never enters letter repair).
- No engine file changes after commit 8ea6a59. Everything later is notes and evidence.
