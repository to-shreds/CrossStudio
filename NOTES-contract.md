# CONTRACT helper notes (wave 1, second start)

Worktree `/home/user/wt/contract`, branch `wt/contract`. Assignment: `wip-1.1/briefs/06-contract.md`.
Scratch (outside the repository): `/home/user/work/contract-scratch/` (measurement scripts and their output in `out/`).

Started: Wed Dec 9 13:37:00 UTC 2026. The session was interrupted once (context limit) at about 14:35 and resumed from these notes and a summary.

## Status

- [x] Baseline measurements (start latency, per-edit ops, memory)
- [x] C1 profile isolation (adapter.js)
- [x] C10 start latency and per-edit ops (adapter.js)
- [x] C4 diagnostics shapes (adapter.js)
- [x] C8 locked exact duplicate (adapter.js; fill2.js not touched)
- [x] `engine/tests/contract.test.mjs`: 19 tests, all pass (run alone: 122 s under load). On the unchanged baseline bundle 17 of the 19 fail (the two that pass test behavior that did not change: proofs versus allowance, and the candidates order).
- [x] `engine/API.md`: section "1.1 additions", placed before "Phase 2 verification and observed limits" (REQ-ENGINE's section goes at the end of the file, so the two do not touch). It ends with the empty heading "Required Words".
- [ ] `bash tooling/cloud_session.sh check`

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

D-8 (C4, `exhaustive_contradiction`). One shape: `type`, `message`, the top-level fields of the case, and `detail:{type, slot?, word?}`, never nested. Cases: `required:true` (the required words cannot all be placed); `required:true` with `word` (one required word fits nowhere; the runner's proof type `required_unplaceable`, which was reported in the generic shape with the proof nested); `area:true` with `cells`; `number`, `direction`, `cells` (the contradiction surfaced at one answer); none of them (generic). Message changes: the slot-named one said "with the locked letters around it" even on a grid with no locked letter; it now reads "No word from the selected word list fits N Across. Change the blocks or locked letters around it, or use a broader word list." No test or app code read the old texts (grep over `app/`, `tests/`, `engine/tests`).

D-9 (C4, `duplicate_fixed`, 1.0 requests only). One diagnostic per repeated word: `word`, `cells` (every square once, ascending), `answers:[{number,direction,cells}]`. 1.0 pushed one diagnostic per extra occurrence, with a crossing square listed twice and three equal answers reported as two overlapping pairs. `type`, `message` and the meaning of `cells` are unchanged. The frozen traces hold no `duplicate_fixed` case.

D-10 (C4, `locked_repeat`). Same shape in `diagnostics` (request refused at start) and in `policyDiagnostics` (shown with a fill): `type`, `message`, `cells` (union, ascending), `families:[{key, answers:[{number,direction,word,cells}]}]`. The message now names the answers.

D-11 (a refused `start` has already stopped the previous search). `start` clears the runner and planners before it validates the rest of its arguments, so a `start` that is then refused (for example Advanced without quality inputs) leaves no search running. 1.0 behavior, left as is and documented.

D-12 (quality reload). `loadQuality` drops kept profiles that read the quality inputs (Advanced values, corrections, Curated). A request in progress keeps the word list it started with (`current.vocab`), but word values (`qualityOf`) come from the new inputs from then on: the quality model is one global in adapter.js and policy.js. The app loads quality inputs once at start, before any request.

D-13 (cache bound, from the memory measurement below). `PROFILE_CACHE_LIMIT = 3`. A whole kept profile costs 18 to 32 MB on the shipped list; three keeps the worst case (three different whole lists) at two more whole profiles, about 64 MB over what 1.0 holds (16% of the 400 MB Node peak the brief names; four would allow 96 MB, 24%). Three covers every case the brief names: one more ban, one changed rating, a switch to another list and back, and two lists used in turn while bans change. The session profile, the selected profile and the current request's profile are never dropped.

D-14 (test op). `profileStats` is new, for tests and measurements: counters, the bound, what is kept, and with `audit:true` a comparison of one profile against the plain build. It selects nothing.

D-15 (a request that is superseded). `stopSearch()` replaces `runner=null` in `start` and in the three planner starts: a 1.1 request that was still searching when another request or a planner took the engine is left `cancelled`. Before, a `start` that was refused after that point (bad revision, policy without quality inputs, a list that is not loaded), or a planner start, left the old request reading `filled` or `searching` with `searching:false` forever. 1.0 requests are left as they were. A `start` refused for its grid (dimensions, squares, minimum score) is refused before that point and leaves the earlier fill search running, as in 1.0; any `start` call ends an active planner first, as in 1.0. A new planner start that REQ-ENGINE adds should call `stopSearch()` in place of `runner=null` to get the same rule.

D-16 (API section, what was run and what was read). Every statement in the section was checked against a run (the contract tests, or the probes `probe_api.mjs`, `probe_api2.mjs`, `probe_api3.mjs`, `probe_api4.mjs`, `probe_diag.mjs`, `probe_phase.mjs`, `proofs2.mjs` in the scratch directory), except these, which are read from the code only: the `invalid_result` entry (it reports an engine defect and I have no input that produces one); `policyState:"searching"` while a fill that does not qualify is shown (the fixtures prove the requirement impossible at once); the policy fields `rareLetters`, `rareTarget`, `doublePangram`, `overused` and the upper bound of `budgetMs` (1.0 fields, from `normalizePolicy`); the family reasons `forms`, `possible` and `similar` (`same` and `shared` were seen). `settle` was run on a 1.1 request and has no effect in this branch (FOUNDATION adds it), which is what the section says.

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

Existing engine tests on the bundle of commit 4523b31 (the final adapter.js), each file run alone, one after another, from a snapshot copy (`run_all_snap.sh`, summary `out/test_summary_3.txt`): engine 12 of 12, advanced 9 of 9, phase2 9 of 9, repair 10 of 10, curated 5 of 5, policy 10 of 10, generate 4 of 4, fill2 13 of 13 (229 s), fill2-brute 7 of 7 (192 s). All pass.

Contract tests: `node --test --test-isolation=none engine/tests/contract.test.mjs`: 19 of 19 pass (`out/contract_run8.txt`). The same file against the baseline bundle (`out/teeth_baseline.txt`): 17 fail, each at the behavior it pins (for example, after `eligibility` under a lower minimum score the baseline's `validate` accepts the other list's fill and `candidates` lists 12 words instead of 6; a late cancel relabels a finished request; the disturbed searches take a different number of steps).

C1 reproductions from the review (`t05_profile_leak.mjs`, `t05b_profile_validate.mjs` in the scratch directory) on the new bundle: a Curated request still refuses the Clean-only fill after `eligibility` under Clean (`eligibleEntries` stays 95,997, candidates total stays 6,199); a search under Clean with `eligibility` under Familiar between steps completes with 0 invalid results; a Familiar search with `eligibility` under Clean between steps ends with no answer outside Familiar.

## Things other helpers' work must match

- REQ-ENGINE: a planner start of yours should call `stopSearch()` where the other planner starts did `runner=null` (D-15). A planner or op of yours that starts work should call `ensureProfile(...)` at its start, as theme.js, repair.js and improve.js do; its steps then run under that profile (the session's) with no further code. An op that only asks a question under its own settings and must not change the session should call `useProfile(requestProfile(args))`, or read `profileFor(...)` without selecting. Calling `prepareLexicon()` before `lexiconForProfile()` gives the cheap lexicon when a near profile is kept.
- SOLVER: adapter.js relies, with guards that fall back to a whole build, on `fillLexicon` being `{serial, lex}`, on `lexiconForProfile()` building from `eligible`, `ordering` and `profileSerial`, and on `Fill2.Lexicon` having exactly the own fields `byLen` and `size`, with each length's table independent of the other lengths. If a lexicon gains a field or a cross-length table, `deriveLexicon` returns null (whole build, correct but slower); if the per-length tables change meaning without changing shape, the `audit` in the contract tests fails.
- CLASSIFIER: my lines in `loadDictionary` and `loadQuality` are separate lines next to the cache resets. A change in what Curated admits takes effect for profiles built after the next `loadQuality` or `loadDictionary` (kept Curated profiles are dropped there).
- `ImprovePlanner` and `RepairPlanner.verify` validate in 1.0 mode (their requests carry no `solver:2`), so a fill with an allowed locked repeat is refused there. Not changed (not my files).

## Edits outside my own files

None.

## Known defects and open points

- See D-11 and D-12.
- A profile made from a kept one whose turn it is to be dropped can lose that neighbor before its index is built; it then shares with the next nearest kept profile or builds whole. Correct, sometimes slower than it could be.

## Open questions for the coordinator

- Confirm D-4 (what ends at once and what an allowance must cover), D-6 (late cancel), D-13 (bound of 3), D-15 (a superseded 1.1 request reads cancelled).
