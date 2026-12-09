# CONTRACT helper notes (wave 1, second start)

Worktree `/home/user/wt/contract`, branch `wt/contract`. Assignment: `wip-1.1/briefs/06-contract.md`.
Scratch (outside the repository): `/home/user/work/contract-scratch/`.

Started: Wed Dec 9 13:37:00 UTC 2026.

## Status

- [ ] Baseline measurements (start latency, per-edit ops, memory)
- [ ] C1 profile isolation
- [ ] C10 start latency and per-edit ops
- [ ] C4 diagnostics shapes
- [ ] C8 locked exact duplicate
- [ ] `engine/tests/contract.test.mjs`
- [ ] `engine/API.md` 1.1 additions
- [ ] `bash tooling/cloud_session.sh check`

## Log

- 13:37 Read 00-common.md, 06-contract.md, wip-1.1/README.md (sections 3 to 6), docs/PLAN-1.1.md, AGENTS.md,
  engine/API.md, engine/src/*.js, the review-contract scripts for C1, C4, C8, C10, and the briefs of
  FOUNDATION, REQ-ENGINE, CLASSIFIER and SOLVER (to know what they change in the same files).
- 13:41 `node engine/build.mjs` builds (280298 bytes) with Node 24.22.3.

## Decisions (with reasons)

D-1 (C1, design). A "profile" object holds everything derived from one request's vocabulary settings
(eligible words, the Crosshare word index, ordering and bands, and the Fill2 lexicon once a solver 2
search used it). Built profiles sit in a bounded least-recently-used cache keyed by the complete
key ensureProfile already computed. The module variables other files read (`eligible`, `ordering`,
`bandOf`, `profileSerial`, and the index inside `WordDB`) stay, and always belong to the selected
profile; `useProfile(p)` switches them. `dispatch` selects the profile at the entry of every op:
the session profile by default, the search's own for `step`, `candidates`, `validate` and
`policyReport`, the planner's own for the theme, repair and improve ops. A search or planner keeps a
reference to its profile object (`current.vocab`, `planner.vocab`), so eviction or a reload of the
quality inputs cannot change it under a running search.

D-2 (C1, which profile a request without vocabulary fields means). "Session profile" = the profile
of the latest `loadDictionary`, `start`, `themeStart`, `repairStart` or `improveStart`
(`ensureProfile` sets it; stateless ops do not). `qualityReview`, `wordQuality` and `dictionaryInfo`
use their own vocabulary fields when they carry any of `minScore`, `banned`, `familiarOnly`,
`profile`, `advanced`, `ratings` (defaults for the ones left out, as `start` does), else the session
profile. Reason: the 1.0 app sends `qualityReview` with no vocabulary fields and expects the
puzzle's settings; with this rule it gets them, and an `eligibility` call in between no longer
changes the answer. `eligibility` keeps its 1.0 meaning: its own fields, defaults for the rest,
never the session.

D-3 (C10). The index is built by a direct builder (`indexLength`), not `WordDB.rawBuild`: rawBuild
spends about 0.6 s scanning every word once per letter and position; the direct builder sets each
word's bits once (about 0.06 s). The output is the same structure (verified deep-equal on the real
wordlist; the test op `profileStats` with `audit:true` rebuilds with rawBuild and compares). A new
profile that differs from a cached one only in exclusions or ratings shares every word length those
words do not touch and rebuilds only the lengths they do; the Fill2 lexicon is derived the same way
through fillrun.js's own `lexiconForProfile` (no copy of its value formula).

D-4 (C8). See the C8 section below once implemented.

## Measurements

(each with the command that produced it)

## Edits outside my own files

(none so far)

## Open questions for the coordinator

(none so far)
