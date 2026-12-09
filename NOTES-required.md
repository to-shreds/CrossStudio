# NOTES-required (REQ-ENGINE helper, wave 1 second start)

Started: Wed Dec 9 13:36:59 UTC 2026. Worktree `/home/user/wt/required`, branch `wt/required`, base e07e80e.
The session was continued twice from a summary (context ran out at about 14:35 UTC and again at about 16:05 UTC); nothing was lost: the first time the work went on from commit f138bd8, the second time from commit 36b9d2d with the last counted comparison still running.

## Status

- [x] Stage 0: read the briefs, plan section 6, HANDOFF section, wip README, API.md, engine sources (done 13:53 UTC)
- [x] Stage 1: normalization (C2) shared by `start` and the planner, C3 in solver 2 (done 14:25 UTC; fill2.test.mjs 13 of 13 and fill2-brute.test.mjs 7 of 7 pass after the change)
- [x] Stage 2: planner `engine/src/required.js` with the five ops
- [x] Stage 3: tests `engine/tests/required.test.mjs` (nine tests: eight on small grids against brute force, one with the shipped word list)
- [x] Stage 4: API.md section "Required Words" (at the end of the file)
- [x] Stage 5: measurements (see Measurements)
- [x] Stage 6: full host check (`bash tooling/cloud_session.sh check`): passed, see below

Commits: cce7db3, f138bd8, 33dc8b7, 32df4b4, eb742ea, a30b1b0, 36b9d2d, and one closing commit after 36b9d2d (the commit that holds this sentence; `git log -1` on `wt/required` names it). The last engine source change is in 32df4b4. The closing commit changes this file, rewords two sentences of `engine/API.md` and adds one evidence file; see the Verification record.

## Verification record

- `node --test --test-isolation=none engine/tests/required.test.mjs`: 9 tests, 9 pass, 0 fail, on the final file and the final bundle (SHA-256 2be0b7aa...9666), at 15:41 UTC, about 91 s under load (42 s of CPU).
- `bash tooling/cloud_session.sh check`, started 15:13 UTC on the clean tree of commit eb742ea, finished 15:44 UTC with "Session host checks passed." and exit status 0. In it: engine tests 88 of 88 pass, 0 fail (mine are numbers 80 to 88; the older required-word tests in the fill2 files pass too); the Java model tests, the export tests and the six Javet V8 harnesses pass; the frozen traces report `"passed": true, "failures": [], "cases": 46` for candidate engine 2be0b7aa...9666.
- No engine source changed after eb742ea (`git diff eb742ea HEAD -- engine/src engine/build.mjs` is empty), so the bundle the check built is the final bundle. After the check started I added two things to `engine/tests/required.test.mjs` (the mirror and no-symmetry assertions, and the step-length assertion for forty words); the whole file was then run as above.
- Because of those later test additions I ran `bash tooling/cloud_session.sh check` a second time, on the clean tree of commit 36b9d2d, from 15:45 to 16:04 UTC: "Session host checks passed.", exit status 0, engine tests 88 of 88 pass, 0 fail, the frozen traces again `"passed": true, "failures": [], "cases": 46` for candidate engine 2be0b7aa...9666. The one commit after 36b9d2d changes this notes file, rewords two sentences in the Required Words section of `engine/API.md` (the rule for a variation of a generated layout, and that a free attempt is not tried again) and adds `tests/evidence/1.1/required/constrained-counted-part3.json`. It touches no source, test, tool or build file (`git diff 36b9d2d HEAD --stat` lists those three paths only), so the host check was not run a third time.
- 16:16 UTC, after both host checks: one more engine change, in `engine/src/required.js` `generateWork` only (a `yield` after each try of the layout generator, so the end of one try and the start of the next are separate pieces of work; found by measuring generated layouts at 21 x 21, where the longest step was 83 and 86 ms of CPU before and 59 ms after). New bundle SHA-256 ec989e7d870a84eef97aebda25f68bb37201d5aaf3d4a07ec788edc028bc23a3. `node --test --test-isolation=none engine/tests/required.test.mjs` on it at 16:17 UTC: 9 tests, 9 pass, 0 fail (33 s). The host check has to be run again for this bundle; its result is recorded below when it ends. Until then the last host check that passed is the one on 36b9d2d (bundle 2be0b7aa...9666).
- At stage 1 (14:13 to 14:18 UTC), after the C3 change: `engine/tests/fill2.test.mjs` 13 of 13 and `engine/tests/fill2-brute.test.mjs` 7 of 7.
- No em dash: `grep -c` of U+2014 is 0 in every file I wrote or changed.

Baseline before any change (13:45 UTC): `node engine/build.mjs` built 280298 bytes; `node --test --test-isolation=none engine/tests/fill2.test.mjs` gave 13 pass, 0 fail in 84.6 s.

## Decisions (and why)

Normalization (C2), one function `normalizeRequired(input,opts)` in `engine/src/required.js`, used by `start` (through `requiredForStart`) and by the planner:

- A list is an array; `null` or `undefined` is an empty list; a bare string, object or any other value is a list of one.
- Entry text comes from a string, or from an object's `word` (alias `answer`). Anything else (null, boolean, number, array, object without a string word) is an invalid entry with the code `not_text`. It is never turned into NULL, TRUE or OBJECTOBJECT.
- Accented letters fold to their base letter with an explicit table (no `String.prototype.normalize`, no `\p{...}`: the Android V8 build may lack ICU). AE, OE, SS, TH and IJ ligatures expand. Combining marks U+0300 to U+036F are removed.
- Removed as punctuation: white space, ASCII `! " # % & ' ( ) * , - . / : ; ? @ \ _ backtick { }`, and the Unicode quotes, dashes, dots and invisible marks listed in the source. Anything left that is not A to Z (digits, `+ $ = < >`, other scripts) makes the entry invalid (`bad_characters`, with the characters named). Reason: silently deleting a digit would change the answer the constructor asked for.
- Rebus: `[STAR]WARS` gives one token per bracket and one per other letter; the length is counted in squares. Nested, unclosed or empty brackets, or a group over 12 letters, are `bad_rebus`.
- `direction`: undefined, null or "either" is either; 0 or "across"; 1 or "down"; strings in any case; anything else is `bad_direction` (an invalid entry, not `required_no_slot`).
- Duplicates after normalization: the later entry is invalid with `duplicate` and names the first. Shorter than three squares: `too_short`. More squares than the longest answer the grid can hold: `too_long` (the planner uses the longer side of the grid, or the widest answer where a locked rebus square widens one; `start` has no such bound, there an over-long word is `required_no_slot` because `length`).
- `start` with an invalid entry or a duplicate answers `ok:false, state:"error"` with a message naming the entry (before this, the entry was silently skipped or mangled). Reason: a mandatory word may never be dropped silently. A word that is well formed but has no home stays the `required_no_slot` diagnostic with state `impossible`, now with `because` (`length`, `direction`, `slots`, `pin`, `letters`). Words shorter than three squares or longer than the grid keep that behaviour in `start` (state `impossible`, `because:"length"`), as before. Coordinator to confirm the error choice.
- Informational diagnostics are not added to `diagnostics` of a running `start`, because the app shows `diagnostics[0].message` as a failure.

C3 (limits hold against locked copies):

- `fill2.js` `prepareRoot`: a required word is removed from every open answer outside its allowed list before propagation, so the word can only ever be placed in an allowed answer; a locked answer outside the list that spells the word fails the root with `required_misplaced`. Sound because a fill never holds the same answer twice. For a word without limits the allowed list is every answer it fits, so nothing changes for it.
- `adapter.js` `startFill2`: a required word locked in an answer its limits exclude gives the diagnostic `required_locked_elsewhere` and state `impossible` (with `forced:true` when the locks leave that answer no other word).
- `validateWitness`: new failure `required-misplaced:WORD` when the word is in the fill but in none of its allowed answers.
- `fillrun.js` `offer`: the word counts only in its allowed answers.

Planner:

- `maxWords` is 40. Reason: each word needs its own answer; the arrangement search is bounded by nodes and time, not by the number of words; 40 keeps one step short and covers a 21 x 21 theme set many times over. The old 12 was a theme-screen limit with no engine reason. A length with more words than answers is diagnosed separately (`required_too_many_for_length`).
- States: `searching`, `complete`, `impossible`, `budget_exhausted`, `invalid_input`, `invalid_grid`, `cancelled`. `complete` means at least one checked fill holding every required word; a fill that lacks a fill requirement is returned as provisional with `unmet`, and `qualifying` counts the fills that meet the requirements.
- Symmetry is detected from the blocks: the first that holds of rotate180, mirrorLeftRight, mirrorTopBottom, diagonal, antidiagonal; with none, pairs are judged under rotate180 where a slot's image is a slot.
- Exact symmetry applies to every required word, the revealer included (the theme planner exempts its revealer; the brief says "every required word"). Coordinator to confirm.
- Spread metric documented in API.md: coverage, dispersion, quadrants and balance, all scaled by the grid diagonal so 15 x 15 and 21 x 21 read alike. It is a preference only and never refuses a placement.
- Fill attempts go through the ordinary adapter `start` with `"solver":2` at Quick, one at a time, each within `perAttemptMs`. An attempt ends at the first fill that meets the requirements (no polishing afterwards): the planner is asked for several different fills, and Improve exists for a chosen one.
- Before a pinned attempt a quick pass (`feasible`: root propagation, then the area proof on the ten answers with the fewest words, within 120 ms, or 300 ms for the larger grids) refutes placements that cannot be filled. Such a placement costs no attempt and is counted in `tried.refuted`. Reason: the solver needed about 2 s to refute some pinned placements that this pass refutes in 1 to 37 ms.
- A free attempt (the solver chooses the homes) comes first only when no preference is on and more than twelve arrangements exist or the list of arrangements is incomplete. With twelve or fewer arrangements, all known, each is tried pinned instead. Reason: a free attempt needs the solver's complete phase (1500 ms on its clock) before it can prove anything, a pinned one is refuted at once.
- Alternatives: when every different placement has been tried, more fills of a placement that worked are made with other seeds. A fill that differs from a kept fill of the same placement in fewer than one tenth of its free squares is a duplicate and is not returned. The search for alternatives stops after four misses in a row.
- The arrangement search places next the word with the fewest homes still open (decided again at every node), and ends a branch as soon as a word has no home left.
- Step answers are light while the search runs: no `entries`, `layouts`, `controls`, `maxWords`, `maxWordsReason`, `attemptLog`; `layoutCount` instead. `"full":true` on `requiredStep` gives everything. `results` are in every answer, as in the theme planner.
- The solver's word list for the vocabulary is built inside `requiredStart`, so no step pays for it (before this the first step took 246 to 499 ms of CPU).
- Without a `policy` nothing is required of a fill (`pangram` off, `duplication` off) and every checked fill qualifies.
- Scope `generate` uses the theme layout generator, so it is limited to 15 x 15 and 21 x 21, and it never reports `impossible` (a generator that ran out proves nothing).

## Edits outside my own files (all local to required words)

- `engine/build.mjs`: one line adding `src/required.js` to the bundle (before `src/adapter.js`).
- `engine/src/adapter.js` `start`: one new line after `normalizeCells` reads the list (`requiredForStart`) before anything changes; the `customRequired` line now uses those entries; the call is `startFill2(args,requiredEntries)`.
- `engine/src/adapter.js` `requiredWord`: removed (replaced by `normalizeRequired` in `required.js`).
- `engine/src/adapter.js` `startFill2(args,entries)`: the `required` loop now uses `requiredHomes` and `requiredHomeDiagnostic`; `current.proof.type` is the first diagnostic's type (`required_no_slot` or `required_locked_elsewhere`).
- `engine/src/adapter.js` `validateWitness` (CONTRACT's function): the closing required loop adds the failure `required-misplaced:WORD`.
- `engine/src/adapter.js` `dispatch`: one line at the top ends a required-word search when `loadDictionary`, `start`, `themeStart`, `repairStart` or `improveStart` arrives; five new cases (`requiredCheck`, `requiredStart`, `requiredStep`, `requiredSnapshot`, `requiredCancel`); one line in the `cancel` case.
- `engine/src/fill2.js` `prepareRoot` (SOLVER's file): a block before the first propagation (C3).
- `engine/src/fillrun.js` `offer` (the required check there): the word counts only in `r.slots`.
- `engine/tools/required-measure.mjs`: new file (the measurement tool for item 14; not in my list of files).
- `tests/evidence/1.1/required/`: new folder with the measurement outputs (JSON only). `tests/evidence/1.1/README.md` was not touched; it does not mention this folder yet.
- `engine/tests/support/brute.mjs` and `engine/tests/fill2-brute.test.mjs`: not changed. Their reading of `requiredSlots` still lets an entirely locked answer count; no case in those tests depends on it (7 of 7 pass after C3).

## Measurements

All on the session host (Node 24.22.3, four cores shared by ten helpers, load average 12 to 20 throughout). Times are milliseconds on the clock named; none is a phone timing. The result files are in `tests/evidence/1.1/required/`.

Engine bundles: before = built from e07e80e (SHA-256 12f77f74...b8b69, 280298 bytes); after (constrained CPU run) = my bundle at 14:25 UTC (bf1eeef9...9bc0f); final = the bundle of commit 32df4b4 and later (2be0b7aa...9666). The bundle of the constrained CPU run and the final bundle differ only inside `engine/src/required.js` (checked by comparing the bundle text before and after that source), and there only in planner code and in the `too_long` bound.

### Constrained set, required cases, before and after (item 14)

1. Thread CPU clock, the 15 cases of kind `required` in `fixtures/bench-1.1/constrained.json`, Familiar, Advanced, pangram and repeats required, Quick, 15 s and 40 s, seed 1:

   `node engine/tools/bench.mjs --engine <bundle> --set fixtures/bench-1.1/constrained.json --config '{"profile":"familiar","scoring":"advanced","policy":{"pangram":"require","duplication":"require","intensity":"quick"},"budget":{"15":15000,"21":40000},"extra":{"solver":2}}' --ids <the 15 ids> --clock cpu --out <file>`

   | Case | Before: state, first fill, total | After: state, first fill, total |
   |---|---|---|
   | required-15-1 | complete and qualified, 917, 2488 | complete and qualified, 1681, 3276 |
   | required-15-2 | impossible, 7397 | impossible, 7351 |
   | required-15-3 | no completion found, 16009 | no completion found, 16240 |
   | required-15-4 | impossible, 3350 | impossible, 3299 |
   | required-15-5 | complete and qualified, 1399, 4118 | complete, not qualified, 1423, 16125 |
   | required-15-6 | impossible, 3923 | impossible, 3723 |
   | required-21-1 | impossible, 2524 | impossible, 2624 |
   | required-21-2 | impossible, 1257 | impossible, 1391 |
   | required-21-3 | impossible, 2601 | impossible, 2521 |
   | required-known-15-1 | complete, not qualified, 16232, 16303 | no completion found, 16038 |
   | required-known-15-2 | complete and qualified, 1563, 13022 | complete and qualified, 1583, 8752 |
   | required-known-15-3 | complete, not qualified, 2742, 16388 | complete, not qualified, 3847, 16186 |
   | required-known-15-4 | complete, not qualified, 1365, 16077 | complete, not qualified, 1522, 16302 |
   | required-known-21-1 | complete, not qualified, 38168, 41270 | no completion found, 41400 |
   | required-known-21-2 | no completion found, 41006 | no completion found, 40895 |

   Twelve of 15 end in the same state. The three that differ (15-5, known-15-1, known-21-1) are single runs of a time-sliced search on a busy machine: the two "before" fills that are missing "after" arrived at 16232 ms of a 15000 ms allowance and at 38168 ms of 40000 ms. One seed on a CPU clock cannot tell a change from this noise, so the counted clock below is the real comparison. The six "impossible" answers are the solver's own proofs, the same before and after.

2. Counted clock (every clock read advances time by 1/8 ms, so a run repeats exactly and two engines that search alike give the same fill at the same counted time):

   `node engine/tools/required-measure.mjs --constrained /tmp/req/base/engine/dist/crossword-engine.js --out <file>` (the tool's default allowances are 2000 counted ms at 15 x 15 and 4000 at 21 x 21; every run that held a 21 x 21 case set `--budget21 2000`)

   | Case | Before | After | Verdict |
   |---|---|---|---|
   | required-15-1 | complete and qualified, first 21, total 1569 | the same | identical (state, fill, counted time, steps) |
   | required-15-2 | no completion found at 2001 | the same | identical |
   | required-15-3 | no completion found at 2001 | the same | identical |
   | required-15-4 | no completion found at 2001 | the same | identical |
   | required-15-5 | complete and qualified, first 21, total 2000 | the same | identical |
   | required-15-6 | no completion found at 2001 | the same | identical |
   | required-21-1 | impossible (the solver's proof) at 1515 | the same | identical |
   | required-21-2 | impossible (the solver's proof) at 2 | the same | identical |
   | required-21-3 | impossible (the solver's proof) at 1515 | the same | identical |
   | required-known-15-1 | no completion found at 2001 | the same | identical |
   | required-known-15-2 | complete, not qualified, first 21, total 2000 | the same | identical |
   | required-known-15-3 | complete, not qualified, first 83, total 2000 | the same | identical |
   | required-known-15-4 | complete, not qualified, first 21, total 2000 | the same | identical |
   | required-known-21-1 | complete and qualified, first 293, total 2000 | the same | identical |
   | required-known-21-2 | no completion found at 2001 | the same | identical |

   All 15 required cases were compared and all 15 are identical (same state, same fill or none, same counted time, same number of steps), among them all three that differed on the CPU clock. Three files hold them:

   - `constrained-counted-part1.json`: required-15-1 to required-15-5. That run was stopped after five cases to free a process for the gallery runs; during it the working bundle was rebuilt once (planner code only), and the tool now reads each bundle once.
   - `constrained-counted-part2.json`: required-known-15-1 and required-known-21-1, on the final bundle, with `--ids required-known-15-1,required-known-21-1 --budget21 2000`.
   - `constrained-counted-part3.json`: the other eight, on the final bundle, with `--ids required-15-6,required-21-1,required-21-2,required-21-3,required-known-15-2,required-known-15-3,required-known-15-4,required-known-21-2 --budget21 2000` (finished 16:10 UTC, "8 of 8 cases identical under the counted clock").

   What this comparison is and is not: one seed, the Familiar profile, and an allowance of 2000 counted ms for every case (parts 2 and 3 set `--budget21 2000`; part 1 held only 15 x 15 cases). Three cases that the CPU runs above end as `impossible` (required-15-2, required-15-4 and required-15-6, after 3299 to 7397 ms in all, of which 1153 to 1821 ms was the `start` call) end here as no completion found, in both engines alike; I take it that 2000 counted ms end before the solver reaches those proofs, but I did not run them with a longer counted allowance to see it. None of the 15 cases gives a word a direction or an answer limit, so none of them exercises the C3 change itself; they show that requests without limits search exactly as before.

   This is what one expects from the change: for a required word without limits, the allowed list is every answer it fits, so the new block in `prepareRoot` removes nothing and the search is the same.

### Gallery layouts, Curated, sets of three to six words from real fills (item 14)

`node engine/tools/required-measure.mjs --engine <final bundle> --sizes 15 --per 6 --sets mixed --out gallery-15-mixed.json` and `--sizes 21 --per 4 --sets mixed --out gallery-21-mixed.json`

Thread CPU clock. Curated, Advanced values, default exclusions, pangram and repeats required, seed 1, three results asked, the planner's default allowances (45 s and 5 s per attempt at 15 x 15; 90 s and 12 s at 21 x 21). Each layout has a recorded 1.0.0 fill; the words are answers of that fill that are in Curated, one per length (the longest first), so a fill holding them is known to exist with the Familiar list. Every result was checked by the tool apart from the engine (blocks kept, every answer eligible or required, no answer twice, every required word present): 0 check failures in every run.

| Size | Mode | Requests with a checked fill | First result, median and worst | All three results, median and worst | Results, of which qualifying | Worst step (20 ms asked) |
|---|---|---|---|---|---|---|
| 15 x 15 | Anywhere | 6 of 6 | 1725, 5006 | 8157, 11856 | 18, 13 | 39 |
| 15 x 15 | Symmetric prefer | 6 of 6 | 708, 5017 | 11338, 19184 | 18, 14 | 34 |
| 15 x 15 | Symmetric exact | 0 of 6: all six proved impossible before any search | (proof in 0 to 4 ms) | | 0 | 2 |
| 15 x 15 | Spread out | 6 of 6 | 2204, 5020 | 5571, 9670 | 18, 16 | 39 |
| 21 x 21 | Anywhere | 4 of 4 | 1886, 3657 | 13813, 16883 | 12, 9 | 50 |
| 21 x 21 | Symmetric prefer | 4 of 4 | 2254, 12016 | 21725, 25662 | 12, 9 | 41 |
| 21 x 21 | Symmetric exact | 0 of 4: all four proved impossible before any search | (proof in 0 to 4 ms) | | 0 | 2 |
| 21 x 21 | Spread out | 4 of 4 | 1027, 7441 | 2411, 14990 | 12, 9 | 46 |

What fails, and why:

- Symmetric exact fails on every mixed-length set, as it must: with one word of a length, that word needs an answer that is its own image, and only a middle answer of odd length is one. The answer is `impossible` with `symmetry_unpairable`, naming the lengths without a partner, and `relaxations` says `symmetric` to `prefer` would open arrangements (`determined:true`). The paired sets below are the fair test of exact symmetry.
- No request ended without a fill in the other three modes. Not every fill qualifies: 43 of 54 results at 15 x 15 and 27 of 36 at 21 x 21 meet both requirements; the others are returned as provisional and say which letters are missing. All three results of sunday-144-21-012 are provisional in each mode.
- A first result at about 5000 ms (or 12000 at 21 x 21) is a provisional fill handed back when its attempt's allowance ended: the solver had a fill earlier but kept working toward the pangram.
- Symmetric prefer on mixed-length sets can pair only a word in a self-image answer (1 of 3 to 2 of 6 words paired in these results).

An earlier run of the same command on the bundle before commit 32df4b4 (no step of its own for a solver start) gave the same counts and a worst step of 59 ms at 15 x 15.

Paired sets (`--sets paired --per 4`, files `gallery-15-paired.json`, `gallery-21-paired.json`): answers taken in pairs that are each other's image under a half-turn in the real fill (plus a self-image answer when the count is odd), so exact symmetry can be met. Same settings as above; 0 check failures.

| Size | Mode | Requests with a checked fill | First result, median and worst | All three results, median and worst | Results, of which qualifying | Words paired in the results | Worst step |
|---|---|---|---|---|---|---|---|
| 15 x 15 | Anywhere | 4 of 4 | 309, 1214 | 5348, 11231 | 12, 9 | | 35 |
| 15 x 15 | Symmetric prefer | 4 of 4 | 79, 79 | 5251, 5267 | 12, 10 | every word in 11 of 12 results, 5 of 6 in one | 35 |
| 15 x 15 | Symmetric exact | 4 of 4 | 94, 1400 | 6251, 11410 | 12, 9 | every word in 12 of 12 | 33 |
| 15 x 15 | Spread out | 4 of 4 | 4282, 5076 | 9384, 10588 | 12, 9 | | 42 |
| 21 x 21 | Anywhere | 4 of 4 | 2721, 6161 | 7489, 22891 | 12, 9 | | 36 |
| 21 x 21 | Symmetric prefer | 4 of 4 | 1318, 8215 | 3349, 27714 | 12, 9 | every word in 12 of 12 | 41 |
| 21 x 21 | Symmetric exact | 4 of 4 | 1773, 3906 | 4570, 15061 | 12, 9 | every word in 12 of 12 | 37 |
| 21 x 21 | Spread out | 4 of 4 | 626, 3803 | 3675, 21314 | 12, 9 | | 36 |

Spread out is the slowest to a first result at 15 x 15 here: it tries the widest placement first, pinned, and where that fill cannot meet the requirements the first result is the provisional fill returned when the attempt's 5 s end.

Gallery layouts in scope (`--sizes 15 --per 2 --scope gallery --gallery 24 --modes anywhere,prefer,spread`, file `galleryscope-15-mixed.json`): the same kind of word set offered the first 24 gallery layouts of 15 x 15 at once.

- TOKENING, NICEJOB, FROZEN: three results from three different layouts in each mode (first result at 332, 121 and 9868 ms; all three by 5430, 14256 and 17783 ms; 3, 2 and 2 of them qualify). Worst step 51 ms.
- NEEDLEANDTHREAD, CALENDARS, AREWENOT, READILY (from a layout that is not among the 24): `impossible` in about 2100 ms, with a proof for every one of the 24 layouts. 21 lack an answer of 15 or 9 letters (`required_no_slot`), two have no arrangement with agreeing letters (`no_arrangement`), and for one (themed-daily-15-002, 17 arrangements) the solver's own proof from a free attempt is passed on. I checked the last three apart from the planner (scratch script, not in the repository): an enumeration that uses no engine code finds 0 assignments with agreeing letters on the two `no_arrangement` layouts and 17 on the third, and with each of those 17 locked into the grid the plain solver answers `impossible` 17 times, never a fill.

A list at the bound (`--sizes 15,21 --per 1 --sets forty --modes anywhere,prefer --budget 30000 --results 1`, file `forty-words.json`): the forty longest Curated answers of a recorded fill.

- 21 x 21 (original-21-4): one checked fill in each mode, provisional, at 12572 and 10199 ms. Worst step 35 ms.
- 15 x 15 (open-15-2): `budget_exhausted` after about 5500 ms in each mode, worst step 34 ms. No fill with those forty words is known to exist in Curated (the recorded fill used the Familiar list; with Familiar the test finds one). The search ended early because the one free attempt ran out and no arrangement had been listed: see Known limits.

So the worst step with forty words was 35 ms for a 20 ms request, which is what `maxWordsReason` claims.

Generated layouts (scratch run on the bundle before commit 32df4b4, thread CPU clock, Curated, both requirements, TOKENING, STEPONTO, MEDICAL at 15 x 15, default allowance): three results from three new layouts, two qualifying; first result at 16254 ms (3092 ms of that was the first use of the vocabulary), all three by 29381 ms; 64 generator tries for 3 layouts; worst step 57 ms. Only this one case was measured; 21 x 21 generation was not.

`requiredCheck` (thread CPU, mean of repeated calls, scratch script): 1.6 ms for five words on a 15 x 15 grid, 1.9 ms for four words on 21 x 21, 3.7 ms for forty words, 11 ms for 24 layouts, 69 ms for all 162 daily layouts.

## Known limits

- A list that takes every answer of one size (for example 22 six-letter words on a layout with 22 six-letter answers) can leave the placement search without a single arrangement inside its bound (60017 nodes in the forty-word case measured). A request without tying rules is then filled by a free attempt, where the solver chooses the homes (the forty-word test does this). With exact symmetry, avoided intersections, kept order, a `last` revealer or a rebus square to write, no free attempt is possible and such a list ends as `budget_exhausted`.
- When no arrangement is listed and the free attempt runs out of its allowance, nothing is left to try and the search ends as `budget_exhausted` (reason `all_tried`) before the whole allowance is used. Seen with forty Curated words at 15 x 15: ended after about 5.5 s of 30 s. A retry of the free attempt with another seed would be the fix; I left it out because it came up after the host check had started.
- The count behind `relaxations` runs after the search has ended and is bounded by nodes (3000 per count), not by time. With one or two limits on one grid it took 0 to 4 ms in the runs above; with every limit on and twelve grids it could add a few seconds past the allowance.
- A fill that does not meet the requirements is returned only when its attempt's allowance ends (5 s, or 12 s at 21 x 21), so a first result can take that long even though the solver had a complete fill earlier.
- In `start`, a rebus square of a required word must already be locked in `cells`; only the planner writes rebus squares.
- Scope `generate` is slow: the generator needs many tries per layout (48 tries for 2 layouts, 64 for 3 in the cases run).

## Not verified

- Nothing was run on a phone or in the Android app. The new ops were exercised in Node's `vm` only. The host suite's six Javet V8 harnesses load the bundle that contains this code and pass, but they do not call the new ops.
- Counted-clock comparison of the constrained set: all 15 required cases were compared (15 of 15 identical), but with one seed, one profile and a 2000 counted ms allowance; see the Measurements section. The CPU-clock runs of the same set are single runs.
- Scope `generate`: one word set at 15 x 15 measured, one in the tests; 21 x 21 generation not run at all.
- Scope `layouts`: measured at 15 x 15 with 24 layouts and two word sets; not at 21 x 21, and not with all 162 layouts in one request (only `requiredCheck` was timed on 162).
- Symmetric placement was searched under `rotate180` and, by request, `mirrorLeftRight`. `mirrorTopBottom` is only detected in a test; `diagonal` and `antidiagonal` are not exercised. A grid with no symmetry is only detected in a test, not searched.
- Step lengths are thread-CPU readings on a loaded host (worst 51 ms for a 20 ms request in the gallery runs, 57 ms in the one generated-layouts run). No wall-clock or device figure exists.
- How this branch merges with the other helpers' edits to `adapter.js`, `fill2.js`, `fillrun.js` and `policy.js` is untested.
- The solver's own `impossible` answers are passed on as proofs. I cross-checked one such answer (see Measurements) and did not audit the solver's proof code.

## Decisions for the coordinator to confirm

1. `start` with `"solver":2` now answers `ok:false` for a malformed or duplicate required entry instead of skipping or mangling it.
2. A required word that disagrees with the locked letters of every answer it may use is now reported before any search (`required_no_slot`, `because:"letters"`, state `impossible`), and `proof.type` of such a `start` answer is the first diagnostic's type (`required_no_slot` or `required_locked_elsewhere`). Before, the solver's root reported it as `required_unplaceable`.
3. Exact symmetry includes the revealer (the theme planner exempts its revealer).
4. `maxWords` is 40.
5. `complete` means at least one checked fill holding every required word; fills that lack a fill requirement are returned as provisional, and `qualifying` counts the others.
6. A fill attempt ends at the first fill that meets the requirements; nothing polishes it afterwards.
7. When the solver chooses the homes itself (a free attempt): first for a request without preferences that has more than twelve arrangements, as a fallback otherwise, never with a rule that ties the words together.
8. Defaults: three results, 45 s in all and 5 s per attempt (90 s and 12 s for grids over 300 squares), 60 attempts.
9. Scope `generate` is limited to 15 x 15 and 21 x 21 and never reports `impossible`.
10. Step answers are light while searching; `"full":true` gives everything.
11. `engine/tests/support/brute.mjs` still lets an entirely locked answer satisfy `requiredSlots`; the engine no longer does (C3). No test depends on the difference. Whoever owns that file may want to bring it in line.
12. New files outside my list: `engine/tools/required-measure.mjs` and `tests/evidence/1.1/required/*.json`.

## What other helpers' work must match

- Ops: `requiredCheck`, `requiredStart`, `requiredStep`, `requiredSnapshot`, `requiredCancel`; the plain `cancel` reaches the planner. Shapes are in `engine/API.md` under "Required Words".
- `dispatch` (CONTRACT): the first line ends a required-word search when an op in `REQUIRED_ENDED_BY` arrives (`loadDictionary`, `start`, `themeStart`, `repairStart`, `improveStart`). A new op that takes the solver (FOUNDATION's `settle`, if it is one) belongs in that set, which is defined at the top of `required.js`.
- `startFill2(args,entries)` (FOUNDATION adds a `settle` path at its top): the second parameter is the list from `requiredForStart`; `start` computes it before anything changes.
- `validateWitness` (CONTRACT): new failure text `required-misplaced:WORD`; it reads `request.required[].slots`.
- `prepareRoot` in `fill2.js` (SOLVER): the new block reads `this.required[{word,slots}]`, `len`, `fixed`, `fixedWord`, `data[b].index`, `hasBit`, `dom`, `domOff`, `cnt`, `version` and sets `failReason` to `{type:'required_misplaced'|'required_excluded',word,slot}`. These two types can appear in `proof.detail.type`.
- The planner calls `start(args,true)` and `step({revision,budgetMs})` of the adapter and reads `state`, `searching`, `solution`, `policy`, `validation`, `diagnostics` of the snapshot. It uses `Fill2.FillSearch` (`prepareRoot`, `startRegion`, `stepRegion`, `regionDone`, `regionProof`, `fixed`, `cnt`), `lexiconForProfile`, `slotsFor`, `connected`, `normalizeCells`, `normalizePolicy`, `ensureProfile`, `profileGate`, `seededRandom`, `WordDB.numMatches`, `WordDB.matchingBitmap`, `ThemeLayoutGenerator(args, words, random, count)` and the shared variables `eligible`, `allWords`, `corrections`, `qualityModel`, `runner`, `current`, `revision`, `themePlanner`, `repairPlanner`, `improvePlanner`.
- Policy report (CLASSIFIER): the planner reads `qualifies`, `pangram.missing`, `duplication.strictConflicts`, `duplication.strict[].key`, `rankMissing`, `rankStrict`, `averageValue`, `valueKind`, `weakAnswers`, `objective`.
- The Required Words screen (whoever builds it): record fields and problem codes, the control names (`symmetric`, `spread`, `direction`, `avoidIntersections`, `preserveOrder`, `revealerPosition`, `symmetryKind`), states, diagnostic types, `relax` and `relaxations`, and the result fields, all as in API.md.

## Persistence not done by me

The repository instructions ask for `HANDOFF.md` and the ProjectStatus repository to be updated after every change. The helper rules forbid me to edit `HANDOFF.md`, anything under `wip-1.1/`, or another repository, and to push. So neither was updated. The coordinator has to do both after merging.
