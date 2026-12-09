# NOTES-required (REQ-ENGINE helper, wave 1 second start)

Started: Wed Dec 9 13:36:59 UTC 2026. Worktree `/home/user/wt/required`, branch `wt/required`, base e07e80e.

## Status

- [x] Stage 0: read the briefs, plan section 6, HANDOFF section, wip README, API.md, engine sources (done 13:53 UTC)
- [x] Stage 1: normalization (C2) shared by `start` and the planner, C3 in solver 2 (done 14:25 UTC; fill2.test.mjs 13 of 13 and fill2-brute.test.mjs 7 of 7 pass after the change)
- [ ] Stage 2: planner `engine/src/required.js` with ops (written, first tests pass, work in progress)
- [ ] Stage 3: tests `engine/tests/required.test.mjs`
- [ ] Stage 4: API.md section "Required Words"
- [ ] Stage 5: measurements
- [ ] Stage 6: full host check

Baseline before any change (13:45 UTC): `node engine/build.mjs` built 280298 bytes; `node --test --test-isolation=none engine/tests/fill2.test.mjs` gave 13 pass, 0 fail in 84.6 s.

## Decisions (and why)

Normalization (C2), one function `normalizeRequired(input,opts)` in `engine/src/required.js`, used by `start` (through `requiredForStart`) and by the planner:

- A list is an array; `null` or `undefined` is an empty list; a bare string, object or any other value is a list of one.
- Entry text comes from a string, or from an object's `word` (alias `answer`). Anything else (null, boolean, number, array, object without a string word) is an invalid entry with the code `not_text`. It is never turned into NULL, TRUE or OBJECTOBJECT.
- Accented letters fold to their base letter with an explicit table (no `String.prototype.normalize`, no `\p{...}`: the Android V8 build may lack ICU). AE, OE, SS, TH and IJ ligatures expand. Combining marks U+0300 to U+036F are removed.
- Removed as punctuation: white space, ASCII `! " # % & ' ( ) * , - . / : ; ? @ \ _ backtick { }`, and the Unicode quotes, dashes, dots and invisible marks listed in the source. Anything left that is not A to Z (digits, `+ $ = < >`, other scripts) makes the entry invalid (`bad_characters`, with the characters named). Reason: silently deleting a digit would change the answer the constructor asked for.
- Rebus: `[STAR]WARS` gives one token per bracket and one per other letter; the length is counted in squares. Nested, unclosed or empty brackets, or a group over 12 letters, are `bad_rebus`.
- `direction`: undefined, null or "either" is either; 0 or "across"; 1 or "down"; strings in any case; anything else is `bad_direction` (an invalid entry, not `required_no_slot`).
- Duplicates after normalization: the later entry is invalid with `duplicate` and names the first. Shorter than three squares: `too_short`. Longer than the grid: `too_long`.
- `start` with an invalid entry or a duplicate answers `ok:false, state:"error"` with a message naming the entry (before this, the entry was silently skipped or mangled). Reason: a mandatory word may never be dropped silently. A word that is well formed but has no home stays the `required_no_slot` diagnostic with state `impossible`, now with `because` (`length`, `direction`, `slots`, `letters`). Coordinator to confirm the error choice.
- Informational diagnostics are not added to `diagnostics` of a running `start`, because the app shows `diagnostics[0].message` as a failure.

C3 (limits hold against locked copies):

- `fill2.js` `prepareRoot`: a required word is removed from every open answer outside its allowed list before propagation, so the word can only ever be placed in an allowed answer; a locked answer outside the list that spells the word fails the root with `required_misplaced`. Sound because a fill never holds the same answer twice.
- `adapter.js` `startFill2`: a required word locked in an answer its limits exclude gives the diagnostic `required_locked_elsewhere` and state `impossible` (with `forced:true` when the locks leave that answer no other word).
- `validateWitness`: new failure `required-misplaced:WORD` when the word is in the fill but in none of its allowed answers.
- `fillrun.js` `offer`: the word counts only in its allowed answers.

Planner:

- `maxWords` is 40. Reason: each word needs its own answer; the arrangement search is bounded by nodes and time, not by the number of words; 40 keeps one step short and covers a 21 x 21 theme set many times over. The old 12 was a theme-screen limit with no engine reason. A length with more words than answers is diagnosed separately (`required_too_many_for_length`).
- States: `searching`, `complete`, `impossible`, `budget_exhausted`, `invalid_input`, `invalid_grid`, `cancelled`.
- Symmetry is detected from the blocks: the first that holds of rotate180, mirrorLeftRight, mirrorTopBottom, diagonal, antidiagonal; with none, pairs are judged under rotate180 where a slot's image is a slot.
- Exact symmetry applies to every required word, the revealer included (the theme planner exempts its revealer; the brief says "every required word"). Coordinator to confirm.
- Spread metric documented in API.md: coverage, dispersion, quadrants and balance, all scaled by the grid diagonal so 15 x 15 and 21 x 21 read alike.

## Edits to existing files (all local to required words)

- `engine/build.mjs`: one line adding `src/required.js` to the bundle (before `src/adapter.js`).
- `engine/src/adapter.js` `start`: one new line after `normalizeCells` reads the list (`requiredForStart`) before anything changes; the `customRequired` line now uses those entries; the call is `startFill2(args,requiredEntries)`.
- `engine/src/adapter.js` `requiredWord`: removed (replaced by `normalizeRequired` in `required.js`).
- `engine/src/adapter.js` `startFill2(args,entries)`: the `required` loop now uses `requiredHomes` and `requiredHomeDiagnostic`; `current.proof.type` is the first diagnostic's type (`required_no_slot` or `required_locked_elsewhere`).
- `engine/src/adapter.js` `validateWitness` (CONTRACT's function): the closing required loop adds the failure `required-misplaced:WORD`.
- `engine/src/adapter.js` `dispatch`: one line at the top ends a required-word search when `loadDictionary`, `start`, `themeStart`, `repairStart` or `improveStart` arrives; five new cases (`requiredCheck`, `requiredStart`, `requiredStep`, `requiredSnapshot`, `requiredCancel`); one line in the `cancel` case.
- `engine/src/fill2.js` `prepareRoot`: a block before the first propagation (C3).
- `engine/src/fillrun.js` `offer` (the required check there): the word counts only in `r.slots`.
- `engine/tests/support/brute.mjs` and `engine/tests/fill2-brute.test.mjs`: not changed. Their reading of `requiredSlots` still lets an entirely locked answer count; no case in those tests depends on it (7 of 7 pass after C3).

## Measurements

(command, then result)

## Open questions

(none yet)
