# CONTRACT helper notes (wave 1, second start)

Worktree `/home/user/wt/contract`, branch `wt/contract`. Assignment: `wip-1.1/briefs/06-contract.md`.
Scratch (outside the repository): `/home/user/work/contract-scratch/` (measurement scripts and their output in `out/`).

Started: Wed Dec 9 13:37:00 UTC 2026. The session was interrupted twice (context limit), at about 14:35 and at about 15:14, and resumed each time from these notes and a summary.

## Status

- [x] Baseline measurements (start latency, per-edit ops, memory)
- [x] C1 profile isolation (adapter.js)
- [x] C10 start latency and per-edit ops (adapter.js)
- [x] C4 diagnostics shapes (adapter.js)
- [x] C8 locked exact duplicate (adapter.js; fill2.js not touched)
- [x] `engine/tests/contract.test.mjs`: 20 tests, all pass (run alone: 96 s). On the unchanged baseline bundle 17 of the first 19 fail (the two that pass test behavior that did not change: proofs versus allowance, and the candidates order); the twentieth, added last, also pins behavior that did not change (what a reply says about the fill it shows) and passes on both bundles.
- [x] `engine/API.md`: section "1.1 additions", placed before "Phase 2 verification and observed limits" (REQ-ENGINE's section goes at the end of the file, so the two do not touch). It ends with the empty heading "Required Words".
- [x] `bash tooling/cloud_session.sh check`: passed on 4a3381f, the last commit that changes anything but this notes file (and before that on 28eaddf). Details under Measurements.
- [x] Trial merge with the four other branches that touch the engine, in a scratch clone: three textual conflicts, four small edits needed in other helpers' code and tests. See "Trial merge".

## What changed in `engine/src/adapter.js` (every function touched)

New module state: `PROFILE_CACHE_LIMIT` (3), `profileCache`, `activeProfile`, `sessionProfile`, `profilesMade`, `universe`, `profileStats`.

New functions: `wordUniverse`, `indexLength`, `sameFamily`, `changedLengths`, `nearestProfile`, `buildIndex`, `keepLexicon`, `deriveLexicon`, `prepareLexicon`, `profileFor`, `useProfile`, `requestProfile`, `opProfile`, `auditProfile`, `lockedRepeatDiagnostic`, `stopSearch`.

Changed functions:

- `ensureProfile`: replaced. It now selects (or makes) the profile and records it as the session's. Same signature, so theme.js, repair.js and improve.js call it unchanged.
- `loadDictionary`: one added line that forgets every kept profile.
- `loadQuality`: drops the kept profiles that read quality inputs (Advanced, Curated); the old line `profileKey=null` stays.
- `validateWitness`: for a solver 2 request, the same word in two or more locked answers is not a failure; it is listed in `lockedDuplicates`. Everything else, and every 1.0 request, as before.
- `start`: `stopSearch()` in place of `runner=null`; `current.vocab` and `prepareLexicon()` after `current` is built; the fixed-answer loop keeps the answers per word and writes one `duplicate_fixed` per word (1.0 requests only); the C8 block after the loop.
- `syncFill2`: the `exhaustive_contradiction` diagnostic (flat `detail`, `required_unplaceable` named, messages).
- `snapshot`: `eligibleEntries` is read from the request's own profile.
- `policySnapshot`: the `locked_repeat` diagnostic is built by `lockedRepeatDiagnostic` (adds `cells` and each answer's `cells`).
- `qualityReview`: one added line, `useProfile(requestProfile(args))`.
- `candidates`: error shape without a current grid; the ranking keeps only the best `limit` words.
- `dispatch`: profile selection at entry; `stopSearch()` in place of `runner=null` in `themeStart`, `repairStart` and `improveStart`; `snapshot` with a stale revision; `eligibility` without selecting; `wordQuality` and `dictionaryInfo` under the request's profile; `cancel` rules; new op `profileStats`.

Not touched: `requiredWord`, the `required` loop in `startFill2`, `customRequired` and `customFits` in `start`, the `settle` path in `startFill2`, `curatedAccepts`, `curatedSet`, `parseCuratedRules`, and every other file under `engine/src`.

## Decisions (with reasons)

D-1 (C1, design). A profile object holds everything that follows from one set of vocabulary settings: the eligible words (`eligible`), bands and order (`bandOf`, `ordering`), the Crosshare index (`index`, made of one part per word length in `parts`) and, once a 1.1 fill ran on it, the Fill2 lexicon (`lexicon`). A profile is never changed after it is built. Profiles sit in `profileCache`, keyed by the complete key `ensureProfile` already computed, least recently used first. The module names other files read (`eligible`, `ordering`, `bandOf`, `profileSerial`, the index inside `WordDB`, `fillLexicon` in fillrun.js) always belong to the selected profile; `useProfile(p)` switches all of them together. `dispatch` selects the profile at the entry of every op (`opProfile`): `step`, `snapshot`, `candidates`, `alternatives`, `validate`, `policyReport` and `cancel` run under the current request's profile (`current.vocab`); everything else runs under the session profile until its own code selects another. No other source file needed a change: the planners call `ensureProfile` in their constructors, which makes their profile the session's, and their step ops then run under the session profile.

D-2 (C1, which profile a request without vocabulary fields means). The session profile is the profile of the latest `loadDictionary`, `start`, `themeStart`, `repairStart` or `improveStart`. `qualityReview`, `wordQuality` and `dictionaryInfo` use their own vocabulary fields when they carry any of `minScore`, `banned`, `familiarOnly`, `profile`, `advanced`, `ratings` (defaults for the ones left out, as `start` does), else the session profile. Reason: the 1.0 app sends `qualityReview` with no vocabulary fields and expects the puzzle's settings; it still gets them, and an `eligibility` call in between no longer changes the answer. `eligibility` keeps its 1.0 meaning (its own fields, defaults for the rest) and no longer selects anything.

D-3 (C10). The index is built by a direct builder (`indexLength`), not `WordDB.rawBuild`, which scans every word once per letter and position. The output is the same structure: `profileStats` with `audit:true` rebuilds the profile with `rawBuild` and a whole lexicon and compares, and the contract tests call it after every kind of derivation. A new profile that differs from a kept one of the same list settings (minimum score, gate, Advanced) only in bans or ratings copies and patches that profile's word map, rebuilds only the index parts of the word lengths those words have, and shares the rest; the Fill2 lexicon is derived the same way through fillrun.js's own `lexiconForProfile` (no copy of its value formula), with guards that fall back to a whole build.

D-4 (C8). For a solver 2 request with the repeat rule required: the request ends at once as `impossible` only when the same word is locked in two or more answers and that family is still strict under the request's allowances (`repeatFamilies(lockedWords, policy.allowed)`); the diagnostic is `locked_repeat` and `policyReason` is `locked_repeat`. An allowance must cover the repeated word itself (allowing SET does not allow TEASET twice; `policy.js` decides, I did not change it). With an allowance, or with the rule off or preferred, the search runs; `validateWitness` accepts a repeat only when every occurrence is a locked answer and lists the words in `validation.lockedDuplicates`; the policy report shows the family under `duplication.allowed` (allowed), or under `duplication.strict` with `lockedConflicts` (preferred), or not at all (off). A locked family repeat that is not an exact duplicate (TEASET with ARTSET) keeps the behavior pinned in fill2.test.mjs: the search runs and the fill carries a `locked_repeat` entry in `policyDiagnostics`. fill2.js needed no change.

D-5 (stale snapshot). `snapshot` with a `revision` that is not the current request's returns the current snapshot with `stale:true`, like `step`. Without a revision it never says stale.

D-6 (cancel). For a solver 2 request, `cancel` after `complete`, `impossible`, `no_completion_found` or `invalid_grid` changes nothing (1.0 relabeled a finished request as `cancelled`, which would turn a proof into "cancelled"). A cancel that names a revision matching nothing returns the snapshot with `stale:true`. 1.0 requests keep the 1.0 rule (a cancel marks them cancelled even after the end); the 1.0 app never sends `cancel`.

D-7 (errors). `candidates` without a current grid now throws like `validate` and `policyReport` do, so the reply is the standard `{ok:false,state:'error',revision,error}` (it used to be `{ok:false,error}` without `state` and `revision`).

D-8 (C4, `exhaustive_contradiction`). One shape: `type`, `message`, the top-level fields of the case, and `detail:{type, slot?, word?}`, never nested. Cases: `required:true` (the required words cannot all be placed); `required:true` with `word` (one required word fits nowhere; the runner's proof type `required_unplaceable`, which was reported in the generic shape with the proof nested); `area:true` with `cells`; `number`, `direction`, `cells` (the contradiction surfaced at one answer); none of them (generic). Message changes: the slot-named one said "with the locked letters around it" even on a grid with no locked letter; it now reads "No word from the selected word list fits N Across. Change the blocks or locked letters around it, or use a broader word list." No test or app code reads the old texts, `detail`, or the type names of the entries whose shape changed, beyond the `type` checks in the engine tests (grep over `android/`, `tests/`, `tooling/`, `scripts/`, `engine/tests/` and `engine/tools/`, run again at the end with the right directory names). The app on this branch shows the first entry's `message` and marks every entry's `cells`, whatever the type (`MainActivity.java`), so one `duplicate_fixed` entry per word marks the same squares as before.

D-9 (C4, `duplicate_fixed`, 1.0 requests only). One diagnostic per repeated word: `word`, `cells` (every square once, ascending), `answers:[{number,direction,cells}]`. 1.0 pushed one diagnostic per extra occurrence, with a crossing square listed twice and three equal answers reported as two overlapping pairs. `type`, `message` and the meaning of `cells` are unchanged. The frozen traces hold no `duplicate_fixed` case.

D-10 (C4, `locked_repeat`). Same shape in `diagnostics` (request refused at start) and in `policyDiagnostics` (shown with a fill): `type`, `message`, `cells` (union, ascending), `families:[{key, answers:[{number,direction,word,cells}]}]`. The message now names the answers.

D-11 (a refused `start` has already stopped the previous search). `start` clears the runner and planners before it validates the rest of its arguments, so a `start` that is then refused (for example Advanced without quality inputs) leaves no search running. 1.0 behavior, left as is and documented.

D-12 (quality reload). `loadQuality` drops kept profiles that read the quality inputs (Advanced values, corrections, Curated). A request in progress keeps the word list it started with (`current.vocab`), but word values (`qualityOf`) come from the new inputs from then on: the quality model is one global in adapter.js and policy.js. The app loads quality inputs once at start, before any request.

D-13 (cache bound, from the memory measurement below). `PROFILE_CACHE_LIMIT = 3`. A whole kept profile costs 18 to 32 MB on the shipped list; three keeps the worst case (three different whole lists) at two more whole profiles, about 64 MB over what 1.0 holds (16% of the 400 MB Node peak the brief names; four would allow 96 MB, 24%). Three covers every case the brief names: one more ban, one changed rating, a switch to another list and back, and two lists used in turn while bans change. The session profile, the selected profile and the current request's profile are never dropped.

D-14 (test op). `profileStats` is new, for tests and measurements: counters, the bound, what is kept, and with `audit:true` a comparison of one profile against the plain build. It selects nothing.

D-15 (a request that is superseded). `stopSearch()` replaces `runner=null` in `start` and in the three planner starts: a 1.1 request that was still searching when another request or a planner took the engine is left `cancelled`. Before, a `start` that was refused after that point (bad revision, policy without quality inputs, a list that is not loaded), or a planner start, left the old request reading `filled` or `searching` with `searching:false` forever. 1.0 requests are left as they were. A `start` refused for its grid (dimensions, squares, minimum score) is refused before that point and leaves the earlier fill search running, as in 1.0; any `start` call ends an active planner first, as in 1.0. A new planner start that REQ-ENGINE adds should call `stopSearch()` in place of `runner=null` to get the same rule.

D-16 (API section, what was run and what was read). Every statement in the section was checked against a run: the contract tests, or the probes in the scratch directory (`probe_api.mjs` to `probe_api5.mjs`, `probe_diag.mjs`, `probe_phase.mjs`, `proofs2.mjs`, and at the end `probe_final.mjs`, `probe_final2.mjs`, `probe_seq.mjs`, `probe_policy.mjs`, outputs in `out/`). One entry is read from the code only: `invalid_result` (it reports an engine defect and I have no input that produces one). Three groups of statements were first read from the code and then run at the end:

- `policyState:"searching"` while a fill that does not qualify is shown. Seen on the shipped list: a request that requires a pangram and no repeats, given a fill made with both rules off as hints, replies `filled`, phase `repair`, `policyState:"searching"`, `policy.qualifies:false` (Familiar, layout `open-15-4`: 21 such replies, missing K, Q, X, Z, then X, then a fill that qualifies). The small synthetic lists never show it: the search reaches a qualifying fill or a proof first (`probe_seq.mjs`). The twentieth contract test checks the rule in every reply and prints the count, and does not require that the case arises, because that depends on the route the search takes (SOLVER is changing it).
- The policy fields: `budgetMs` below 500 gives 500, above 600000 gives 600000, and a value that is not a positive number gives the default of the intensity (20000, 30000, 60000, 180000); an unknown `intensity` is `balanced`; `rareLetters` keeps letters only, each once; `rareTarget` is held to 1 to 3 (0 gives 2); `doublePangram:true` adds `doublePangram` and `doubleMissing` to the report; `overused` lowers `objective`; a rule value other than `prefer` or `require` is `off`.
- All five family reasons through `wordFamilies` on the shipped quality inputs: `same` (CAT, CAT), `forms` (JET, JETS; TRY, TRIED), `shared` (ICECREAM, ICE), `possible` (STARTED, STARTER, advisory), `similar` (MISUNDERSTAND, UNDERSTANDING, advisory).

`settle` was run on a 1.1 request and has no effect in this branch (FOUNDATION adds it), which is what the section says. In the same probes, for every fill a request showed (26 fills over four searches), the `policyReport` operation given that fill and the request's policy returned exactly the `policy` and `validation` of the reply; the twentieth contract test pins that.

## Measurements

Host: 4 cores shared by ten helpers; load average was 6 to 21 while these ran, so wall times are inflated and CPU times (process.cpuUsage around the one command) are the figures to compare. `baseline-engine.js` is the bundle built from the unchanged source (commit e07e80e).

Start latency, 15 x 15, solver 2, Curated + Advanced, shipped list. Command: `node lat.mjs <bundle> 5` in the scratch directory. Baseline output `out_lat_baseline.txt`, final output `out/lat_new_final.txt`. CPU ms (before: median of five; after: first repetition / median of the later four):

| start after | before | after |
|---|---|---|
| nothing changed | 4.5 (wall 1.6) | 5.3 / 1.2 |
| one more banned word (never banned before) | 773 | 52 / 29 |
| that banned word removed again | 688 | 2.3 / 1.7 |
| one rating changed (a new Preferred word) | 767 | 18 / 20 |
| switch Curated to Familiar | 499 | 343 the first time, then 0.9 |
| switch back, Familiar to Curated | 740 (wall 1135) | 0.9 |
| switch Curated to Clean | 940 | 699 the first time, then 1.1 |
| 1.0 request, nothing changed | 0.9 | 1.8 / 1.7 |
| 1.0 request, one more banned word | 361 | 32 / 32 |

`loadDictionary` (Curated + Advanced built there): 3545 ms CPU before, 2974 ms after.

Per-edit ops on a filled 21 x 21 (144 answers), same runs, CPU ms median of five repeats: `wordFamilies` 0.3 before, 0.4 after; `policyReport` 0.8, 0.8; `validate` 0.2, 0.2; `candidates` at 1 Across with limit 100: 47.3 before, 15.4 after; a long Down: 15.1 before, 2.9 after; `snapshot` 0.0; `alternatives` 0.6; `qualityReview` 1.4 before, 2.6 after (noise: the code path is unchanged apart from one profile lookup); `wordQuality` 0.1; `eligibility` 0.1.

`candidates` alone, 60 calls per case on the same filled 21 x 21: `node bench_cand.mjs <bundle>`. CPU ms median for limit 40 / limit 200 by answer length. Before: 3 letters 2.6 / 3.3; 4: 11.3 / 12.9; 5: 14.7 / 15.7; 6: 32.9 / 24.1; 7: 46.7 / 44.1; 8: 41.6 / 39.6; 9: 45.9 / 38.3; largest single call after the first 76.5. After (run at 14:20, load about 10): 3: 0.3 / 0.7; 4: 0.7 / 0.9; 5: 1.1 / 1.2; 6: 2.1 / 2.3; 7: 3.7 / 3.1; 8: 2.0 / 2.3; 9: 2.2 / 2.5; largest 7.0. After, again on the later bundle (`out/bench_cand_final.txt`, load about 13): 3: 0.3 / 0.3; 4: 0.5 / 0.6; 5: 0.9 / 0.9; 6: 1.2 / 1.4; 7: 5.6 / 8.6; 8: 5.6 / 7.6; 9: 6.2 / 5.8; largest 12.5. `candidates` was the only per-edit op over 30 ms.

`candidates` output is unchanged: `node diffcand.mjs baseline-engine.js new-engine.js` (both bundles on counted clocks, five profiles, a 15 x 15 and a 21 x 21, 1.0 requests) compared 9,536 replies byte for byte (9,400 `candidates`, 20 `start`, 10 `snapshot`, 106 `step`): 0 different. (Run on the 14:20 bundle; the ranking code has not changed since.)

Memory of kept profiles, shipped list: `node --expose-gc mem2.mjs <bundle>` (`out/mem2_new.txt`) and `node --expose-gc mem.mjs <bundle>` (`out/mem_new.txt`). Each figure is the growth of heapUsed + arrayBuffers after forced collections.

- Data every profile shares (dictionary, quality inputs, familiarity model): 38.9 MB.
- Engine with one profile, as 1.0 holds it (Curated + Advanced after a 1.1 request): 78.6 MB.
- Familiar + Advanced (65,042 words): word map 1.8 MB, index 9.8 MB, Fill2 lexicon 6.1 MB: 17.6 MB.
- Clean + Advanced (120,478 words): word map 3.5 MB, index 17.7 MB, lexicon 10.9 MB: 32.1 MB.
- Curated + Advanced (95,997 words), measured first, so its figure includes one-time caches (the Curated set, word values): 8.6 + 17.7 + 7.9 = 34.3 MB.
- A profile that differs from a kept one by one more banned word: 4.5 MB (the copied word map and one word length). By one rating: 0.9 MB (the map is shared).

Existing engine tests, each file run alone, one after another, from a snapshot copy of commit 4523b31 (`run_all_snap.sh`, summary `out/test_summary_3.txt`): engine 12 of 12, advanced 9 of 9, phase2 9 of 9, repair 10 of 10, curated 5 of 5, policy 10 of 10, generate 4 of 4, fill2 13 of 13 (229 s), fill2-brute 7 of 7 (192 s). All pass. `adapter.js` changed once more after that run (`stopSearch()`, commit 28eaddf); the host check below ran every engine test file again on the final source.

Contract tests: `node --test --test-isolation=none engine/tests/contract.test.mjs`: 20 of 20 pass on commit 43e10ca (`out/contract_run11.txt`, 96 s). The last commit that touches the file (4a3381f) changes one assertion and one comment; on it the changed test was run alone (pass) and the whole file ran inside the host check below (20 of 20). The first 19 against the baseline bundle (`out/teeth_baseline.txt`): 17 fail, each at the behavior it pins (for example, after `eligibility` under a lower minimum score the baseline's `validate` accepts the other list's fill and `candidates` lists 12 words instead of 6; a late cancel relabels a finished request; the disturbed searches take a different number of steps). The twentieth against the baseline bundle passes (`out/teeth_new_test.txt`) with the same counts as on the new bundle (3 fills shown, 21 replies showing a fill that falls short while searching): it pins behavior that did not change.

Host check, `bash tooling/cloud_session.sh check` with Node 24.22.3 first in `PATH` (outputs `out/host_check.txt`, `out/host_check2.txt`, `out/host_check3.txt`):

- On commit 28eaddf, 15:15:22 to 15:37:11 UTC: passed ("Session host checks passed.", exit 0). Engine tests 98 of 98.
- A run on 43e10ca was stopped by me after nine minutes, when the trial merge (below) showed that one more test change was wanted. It had reported no failure; it proves nothing.
- On commit 4a3381f, the last commit that changes anything but this notes file, 15:58:01 to 16:11:43 UTC: passed ("Session host checks passed.", exit 0). Engine tests 99 of 99 in one process (79 in the nine earlier files, 20 contract tests). Model suites: 40, 32, 446, 40, 44 and 89 checks, and 44, 726, 58, 8 and 6960 assertions, all passed. Exports: 75 checks, 4 PUZ exports validated by puzpy, 10 import checks. The six Javet harnesses passed. `verify-phase2` checked 120 fills. Frozen traces: passed, 46 cases, no failure, 64,831 eligible entries, 39 verified fills.
- `verify-phase2` lists one unresolved benchmark in every run (rebus, 21 x 21, cold: still searching after 20 s). The coordinator's checkout shows the same entry in its run of 13:13, before the helpers started (`/home/user/CrossStudio/build/checks/phase2-independent.json`), and so do the other worktrees. It is not from this branch, and the check does not count it as a failure.

C1 reproductions from the review (`t05_profile_leak.mjs`, `t05b_profile_validate.mjs` in the scratch directory) on the new bundle: a Curated request still refuses the Clean-only fill after `eligibility` under Clean (`eligibleEntries` stays 95,997, candidates total stays 6,199); a search under Clean with `eligibility` under Familiar between steps completes with 0 invalid results; a Familiar search with `eligibility` under Clean between steps ends with no answer outside Familiar.

## Trial merge with the other engine branches (a scratch clone, nothing written to any worktree)

To find what the other branches must match, I cloned the repository to `/home/user/work/contract-scratch/merge-trial` (a local clone, no network), and merged into this branch the committed state of `wt/required` (36b9d2d), `wt/solver` (a706346), `wt/classifier` (a2d9e34; that worktree also had uncommitted changes to `adapter.js` and `policy.js`, not included) and `wt/locks` (defa924). No other branch changes `adapter.js`.

Textual conflicts, all in `adapter.js`, all resolved by keeping both sides:

1. Top of `dispatch` (with `wt/required`): my profile selection line and their `requiredPlanner` line. Keep both, in either order.
2. The `cancel` case (with `wt/required`): keep their `requiredPlanner` line, then my block for `current`.
3. `candidates` (with `wt/locks`, which adds an optional `cells` argument and a local `slots`): keep my two lines with `slots` in place of `current.slots` in the `used` line, that is `const used=new Set(slots.filter(...))` and `const matched=WordDB.matchingWords(...)` without the `.filter`.

What the merged engine then showed, each seen by a run on the merged bundle:

- A. `settle:true` with a complete fill as hints answers `{ok:false,state:"error",error:"slots is not defined"}`. `wt/required` removed `const slots=current.slots;` from `startFill2` and the settle path of `wt/locks` uses `slots`; git merges the two without a conflict. Fix: `validateWitness(solution,current,current.slots)`. Not my code; found here.
- B. `requiredCheck` under other settings changes the session profile (the session's list went from 6 to 12 words in the probe), because the planner's constructor calls `ensureProfile` also when it is built for a check. A theme, repair or improve search in progress would then step under the check's list. Fix in `required.js`: for a check, `useProfile(profileFor(...))` in place of `ensureProfile(...)`.
- C. After `requiredStart`, a 1.1 request that was searching reads `state:"searching"` with `searching:false`. Fix: `stopSearch()` in place of `runner=null` in the `requiredStart` case (D-15).
- D. `engine/tests/settle.test.mjs` ("two locks that conflict are reported") expects `duplicate_fixed` for a 1.1 request with TEASET locked twice under a required rule. C8 makes that `locked_repeat` (same state, same squares in `cells`). The test needs that one word changed, with a comment.
- E. `required_no_slot` gains the field `because` in `wt/required`. My test pinned the exact key set and failed on the merge; it now allows that one field (commit 4a3381f).
- F. The last contract test prints "fills shown: 4; replies showing a fill that falls short while searching: 2" on the merge (3 and 21 on this branch): SOLVER's search takes another route, which is why the count is not asserted.

The exact edits are in the scratch clone: branch `trial` is the merge with the three conflicts resolved, branch `trial-fixed` adds A, B, C and D (`git -C /home/user/work/contract-scratch/merge-trial diff trial trial-fixed`). The clone is scratch and can be deleted.

With the three conflicts resolved and A, B, C, D applied in the scratch clone (four small edits), run on the merged bundle: `contract.test.mjs` 20 of 20, `settle.test.mjs` 7 of 7, `required.test.mjs` 9 of 9, `fill2.test.mjs` 13 of 13, and `engine`, `policy`, `curated`, `advanced`, `phase2`, `repair`, `generate` together 61 of 61 (outputs `out/merge_fixed_*.txt`). Not run on the merge: `fill2-brute.test.mjs`, the Java suites, the Javet harnesses, the benchmarks and the frozen traces.

What the merged `engine/API.md` needs in my section, read in the other branches' code and not run by me (the two sections merge without a conflict; REQ-ENGINE's is at the end of the file, and my empty heading "Required Words" could point to it): the `required_no_slot` row gains `because`, and `required_locked_elsewhere` is a new type; `validation.failures` gains `required-misplaced:WORD`; a malformed `required` list refuses a `start` before anything changes, so it joins the cases that leave the earlier search running; `candidates` gains `cells` (FOUNDATION), whose refusal is `{ok:false,error}` without `state` and `revision` (it could throw, as "No current grid." now does); and the `settle` row should say what FOUNDATION's path does.

For the app (FOUNDATION), read in `FillFlow.java` and `FillRequest.java` of `wt/locks`, not run: `FillFlow.diagnostics` shows the engine's message of a `locked_repeat` refused at start and marks its `cells`. In stage 1 it rewrites "Locked answers" to "Entered answers", but the message goes on "Unlock one of them or allow the repeat."; `requirementMessage` already has the stage 1 wording for the same diagnostic in `policyDiagnostics` and could serve both.

## Things other helpers' work must match

- REQ-ENGINE: see B, C and E above. A planner that starts work calls `ensureProfile(...)` at its start, as theme.js, repair.js, improve.js and now required.js do; its steps then run under that profile (the session's) with no further code. An op that only asks a question under its own settings must not change the session: `useProfile(requestProfile(args))`, `useProfile(profileFor(...))`, or read `profileFor(...)` without selecting. Calling `prepareLexicon()` before `lexiconForProfile()` gives the cheap lexicon when a near profile is kept (required.js calls `lexiconForProfile()` alone, which is correct and builds a whole one).
- SOLVER: adapter.js relies, with guards that fall back to a whole build, on `fillLexicon` being `{serial, lex}`, on `lexiconForProfile()` building from `eligible`, `ordering` and `profileSerial`, and on `Fill2.Lexicon` having exactly the own fields `byLen` and `size`, with each length's table independent of the other lengths. If a lexicon gains a field or a cross-length table, `deriveLexicon` returns null (whole build, correct but slower); if the per-length tables change meaning without changing shape, the `audit` in the contract tests fails. On the trial merge with `wt/solver` at a706346 the audits pass.
- CLASSIFIER: my lines in `loadDictionary` and `loadQuality` are separate lines next to the cache resets, and the committed state of `wt/classifier` merges without a conflict. A change in what Curated admits takes effect for profiles built after the next `loadQuality` or `loadDictionary` (kept Curated profiles are dropped there).
- FOUNDATION: see A and D above, and the two notes on `candidates` and on the stage 1 wording.
- `ImprovePlanner` and `RepairPlanner.verify` validate in 1.0 mode (their requests carry no `solver:2`), so a fill with an allowed locked repeat is refused there. Not changed (not my files).

## Edits outside my own files

None.

## Known defects and open points

- See D-11 and D-12.
- A profile made from a kept one whose turn it is to be dropped can lose that neighbor before its index is built; it then shares with the next nearest kept profile or builds whole. Correct, sometimes slower than it could be.
- The first `start` under a list that is not kept still builds a whole profile: 0.3 to 0.7 s of CPU on this host for the shipped list (343 ms Familiar, 699 ms Clean). Only the second and later uses are cheap.
- `invalid_result` in the API section is read from the code; I have no input that produces one.

## Not verified

- Nothing was measured on a phone. Every timing and memory figure is from this host under load; the memory bound is argued from host figures against the 400 MB the brief names.
- The app was not built or run. I read the Java that calls `candidates` and found no reader of the old diagnostic texts; that is a reading, not a test.
- The Legacy command shape and the 1.0 search are covered only by the host check (46 frozen traces, the Javet harnesses, the 1.0 engine tests), which passed.
- On the trial merge: `fill2-brute.test.mjs`, the Java suites, the Javet harnesses, the benchmarks and the frozen traces were not run, and the uncommitted work in `wt/classifier` was not included.

## Open questions for the coordinator

- Confirm D-4 (what ends at once and what an allowance must cover), D-6 (late cancel), D-13 (bound of 3), D-15 (a superseded 1.1 request reads cancelled).
- Decide the four small edits of the trial merge (A, B, C in other helpers' code, D in FOUNDATION's test). I did not make them: none is in my files.

## Report (the same facts as my final message)

1. Done, by file. `engine/src/adapter.js`: C1, C10, C4, C8, the stale and cancel rules, `stopSearch`, the test op `profileStats` (functions listed above). `engine/tests/contract.test.mjs`: new, 20 tests. `engine/API.md`: the section "1.1 additions". `NOTES-contract.md`: this file.
2. Verified: see Measurements (latency, per-edit ops, memory, contract tests on both bundles, the host check) and Trial merge. Not verified: see the section above.
3. Not done, and defects: nothing in the assignment is left open. Defects and limits: Known defects and open points.
4. Edits outside my files: none. `HANDOFF.md`, `wip-1.1/` and ProjectStatus were not touched, and nothing was pushed. The coordinator updates ProjectStatus.
5. To confirm, and to match: Open questions, Trial merge, Things other helpers' work must match.
6. Last commit that changes code, tests or API.md: 4a3381f; the host check passed on it. The commit after it changes only this file.
