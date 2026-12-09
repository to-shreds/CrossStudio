# NOTES-required (REQ-ENGINE helper, wave 1 second start)

Started: Wed Dec 9 13:36:59 UTC 2026. Worktree `/home/user/wt/required`, branch `wt/required`, base e07e80e.
The session was continued once from a summary (context ran out at about 14:35 UTC); nothing was lost, the work went on from commit f138bd8.

## Status

- [x] Stage 0: read the briefs, plan section 6, HANDOFF section, wip README, API.md, engine sources (done 13:53 UTC)
- [x] Stage 1: normalization (C2) shared by `start` and the planner, C3 in solver 2 (done 14:25 UTC; fill2.test.mjs 13 of 13 and fill2-brute.test.mjs 7 of 7 pass after the change)
- [x] Stage 2: planner `engine/src/required.js` with the five ops
- [x] Stage 3: tests `engine/tests/required.test.mjs` (nine tests: eight on small grids against brute force, one with the shipped word list)
- [x] Stage 4: API.md section "Required Words" (at the end of the file)
- [ ] Stage 5: measurements (constrained set before and after: done; gallery runs: running, see below)
- [ ] Stage 6: full host check (`bash tooling/cloud_session.sh check`), once, at the end

Commits so far: cce7db3, f138bd8, 33dc8b7 (all marked work in progress).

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
- `engine/tests/support/brute.mjs` and `engine/tests/fill2-brute.test.mjs`: not changed. Their reading of `requiredSlots` still lets an entirely locked answer count; no case in those tests depends on it (7 of 7 pass after C3).

## Measurements

(filled in below as the runs finish)

## Known limits

- A list that takes every answer of one size (for example 22 six-letter words on a layout with 22 six-letter answers) can leave the placement search without a single arrangement inside its bound (60017 nodes in the forty-word case measured). A request without tying rules is then filled by a free attempt, where the solver chooses the homes (the forty-word test does this). With exact symmetry, avoided intersections, kept order, a `last` revealer or a rebus square to write, no free attempt is possible and such a list ends as `budget_exhausted`.
- In `start`, a rebus square of a required word must already be locked in `cells`; only the planner writes rebus squares.
- Scope `generate` is slow: the generator needs many tries per layout (48 tries for 2 layouts, 64 for 3 in the cases run).

## Open questions

(none that block; decisions for the coordinator are marked above)
