# Embedded engine API

Evaluate `dist/crossword-engine.js` once in an isolated JavaScript runtime. All calls use `CrosswordEngine.command(JSON_string)`, which returns a JSON string synchronously. Run this runtime on a background thread. Keep all accesses serialized. A host may terminate an expensive call when cancelling, then start a new search.

## Dictionary

`{"op":"loadDictionary","text":"SIR;50\nORE;50\n..."}` loads normalized A–Z entries of length 3 through 21 and original numeric scores 0 through 100. Invalid lines are counted and rejected. Duplicate entries keep the highest score. The returned count identifies loaded and eligible entries. The default eligible threshold is 50.

Production callers also supply `familiarTokens` and `familiarExceptions`, the text of the two independently licensed vocabulary assets. The bundle includes the shared `createFamiliarityGate` implementation from `scripts/data/familiarity.js` and computes which source entries meet that policy in memory. It does not change the source scores. Token lines are `WORD;W` for whole words or `WORD;C` for words also accepted as phrase components. Exceptions contain one normalized entry per line. Both files support comment lines beginning with `#`.

Use `familiarOnly:true` with `minScore:50` on both dictionary loading and every search for the default Familiar profile. Use `familiarOnly:false,minScore:50` for source Clean and `familiarOnly:false,minScore:40` for Broader. Bans apply to all three profiles. Profile changes rebuild the index and clear matching caches. Requesting Familiar without a valid model is an error; the engine never silently broadens it. The returned dictionary information includes `familiarEntries` and `familiarityModelCounts`; `eligibleEntries` is the count after the actual score, ban, and familiarity filters. The lower-level API defaults `familiarOnly` to false for explicit compatibility with baseline tests; the Android interface defaults it to true.

A `familiarText` newline allowlist input exists for isolated tests and takes precedence over token inputs. Production packaging must retain the separate source dictionary, token model, and editorial exceptions instead of distributing their combined intersection. Familiarity is an approximate word-and-phrase preference policy, not a guarantee that every answer will be familiar to every person.

## Advanced fill and personal ratings

Both are optional. A `start` or `themeStart` without `advanced:true` and without Preferred or Discouraged ratings takes exactly the 0.3.0 code path: the same profile key, index, candidate order and random sequence, so Standard results are unchanged.

`{"op":"loadQuality","qualityTokens":"...","phraseLemmas":"...","scoreCorrections":"...","familiarTokens":"...","familiarExceptions":"..."}` loads the word-quality inputs described in `data/QUALITY_NOTICE.md`. Load it only when Advanced is first used; Standard never needs it. The familiarity texts are optional and decide which corrected entries may join the Familiar profile; the gate built from them is released afterward. The result reports `corrections`, `familiarCorrections` and `qualityModelCounts`. `loadDictionary` also accepts the three quality texts together, for tools.

`advanced:true` on `start` scores every eligible answer from 0 to 100 (frequency, WordNet phrase breaks and source rating), orders each slot's shuffled candidates by that score before the usual crossing-flexibility ranking, and gives the background optimizer quality bands instead of source-score bands. It also admits the enumerated score corrections, which are absent from the Standard wordlist. Advanced without loaded quality inputs is an error, never a silent fallback.

`ratings:{"preferred":[...],"discouraged":[...]}` applies personal ratings to automatic answers. Excluded words belong in `banned`. Preferred answers are tried first and get the best optimizer band. Discouraged answers are tried last and get the worst band, and a previous fill that uses one is kept only as a repair hint, so the answer is replaced whenever a fill without it can be found. A word that is banned is never also preferred or discouraged. Ratings never apply to answers the constructor typed.

With Advanced or ratings active, `validation` adds `preferredAnswers` and `discouragedAnswers`, and with Advanced also `averageQuality` and `minQuality`; all four describe automatic answers only. Snapshots add `advanced:true` when it is on. `candidates` adds `rating` (`preferred` or `discouraged`) and, with Advanced, `quality`, and sorts Preferred first and Discouraged last, then by quality.

## Search

`{"op":"start","revision":1,"width":15,"height":15,"cells":[...],"minScore":50,"banned":["ESNE"],"seed":1}` starts a search from the manual grid. Cells are uppercase tokens, a space for empty, and a period for a block. An ordinary token contains one A–Z letter; a rebus token contains 2–12 A–Z letters. Every supplied token is fixed. Automatic suggestions must never be passed back as manual cells unless the constructor explicitly accepts them.

`{"op":"step","revision":1,"budgetMs":20}` advances the search cooperatively. Repeat while `searching` is true. The default budget is 20 ms and the accepted range is 1 to 50 ms. This is a target, not a hard latency guarantee.

Every snapshot includes `revision`, `state`, `searching`, `solution`, `resultSerial`, `elapsedMs`, `steps`, `improvements`, `candidateVisits`, `eligibleEntries`, `minScore`, `familiarOnly`, `diagnostics`, and `validation`. `solution` is either null or a complete, validated array matching the grid dimensions. `resultSerial` changes when a new witness appears; this lets the host avoid repainting an identical board. `validation` includes `valid`, `minWordScore`, `averageWordScore`, `manualExceptions`, and `entryCount`.

The default `strategy` is `hybrid`: exact arc-consistency/MRV feasibility search over Crosshare’s dictionary, followed by Crosshare’s score-based optimizer. Supplying `strategy:"crosshare"` retains the original algorithm as a comparison path for ordinary single-letter grids. Rebus grids use the exact finder and finish after a verified complete fill; they do not enter the single-letter Crosshare optimizer. A complete witness is always independently validated before either path publishes it. Snapshot `phase:"optimizing"` means a full witness has already been found and the Crosshare optimizer is checking further possibilities. Candidate visit counts from different strategies are not directly comparable performance metrics.

| State | Meaning |
|---|---|
| searching | No witness yet; search continues. |
| filled | A verified full grid is available; search continues. |
| complete | The bounded search ended with a verified full grid. This is not a global optimality claim. |
| no_completion_found | The bounded search ended without a witness. It does not prove impossibility. |
| impossible | A direct contradiction, or exhaustive global feasibility search, proved no completion within the configured dictionary and constraints. |
| invalid_grid | The grid contains short answers or disconnected open cells. |
| cancelled | The host stopped searching; an existing valid witness may remain. |
| error | Input or runtime error. |

`{"op":"cancel","revision":1}` stops the specified search. `{"op":"snapshot"}` reads current state. A mismatched revision on step, candidates, or cancel cannot advance or cancel the newer search. A host must also ignore any response whose revision is older than the visible manual grid.

An optional `warmSolution` on start can preserve a previous complete witness if it still meets every new constraint. The adapter also checks its last witness automatically. If a manual edit invalidates that witness, it is used only as a private repair hint. The visible solution stays null until a new complete witness passes validation. Repair tries affected entries and increasingly wider crossing neighborhoods, then falls back to the full manual-only grid. Snapshot `phase` identifies `repair-1`, `repair-2`, `repair-3`, or `global`. `reroll:true` on start skips warm-witness reuse and local repair, so a different seed can search for another full fill.

The feasibility finder explores all remaining candidate assignments unless cancelled or paused by the host. If its unrestricted global search actually exhausts them, the snapshot reports `impossible` with an `exhaustive_contradiction` diagnostic. A failed repair neighborhood, a host time limit, or the original Crosshare algorithm’s bounded failure cannot produce that proof state. On hard grids, a proof can take much longer than finding a single viable completion.

To escape an unfavorable branch order, global feasibility search restarts after one second of actual search work with a new deterministic seed, alternating use of the previous fill as a preference. Its per-attempt allowance doubles after every four restarts. Restarting does not imply impossibility and never publishes a partial result. `restarts` records the count. Fixed letters, the active vocabulary, and independent validation remain identical across attempts.

## Suggestions

`{"op":"candidates","revision":1,"cell":0,"direction":0,"limit":40}` returns candidates for the Across slot containing cell 0. Direction 1 means Down. Results contain `number`, `direction`, `pattern`, `cells`, `total`, and `candidates:[{word,score,verified,cellTokens}]`. Apply `cellTokens` to the listed physical cells; do not split `word` into individual letters when a rebus is present.

`verified` is true only when the candidate is the selected entry in a validated complete grid. Other candidates are pattern matches and have not been proven to admit a full completion. Applying any candidate must start a fresh actual fill search.

`{"op":"validate","solution":[...]}` independently checks a supplied solution against the current manual grid and dictionary. It returns `valid`, failure details, and vocabulary statistics. This is also used internally before publishing any solver result.

## Rebus semantics

A rebus occupies one physical cell and has the same literal token in its Across and Down answers. For example, `['C','AND','Y']` is a three-cell answer spelling CANDY; the crossing Down answer also contains AND at that cell. Answer domains use the expanded letter length, while crossings, numbering, grid dimensions, and solution arrays use physical cells. The witness validator checks both representations and rejects token-width changes or overflow into adjacent cells.

The constructor specifies a rebus token explicitly. Unknown empty cells remain one-letter cells; the solver does not invent rebus locations or unknown multi-letter tokens. Adding, changing, or removing a fixed rebus invalidates incompatible old witnesses. An older fill may guide private local repair, including when the token width changed, but no repaired fill is displayed until it passes full validation. Fixed custom answers retain the existing manual-exception policy; automatically chosen answers must meet the active score, Familiar, and exclusion filters.

The bundled source dictionary contains entries of 3–21 expanded letters. A fully specified manual or theme answer may be longer, but an unfinished automatic answer longer than 21 letters has no eligible source candidates. Different Across/Down readings of the same square, punctuation tokens, and symbolic images are not supported by this engine contract.

## Layout catalog

`fixtures/layout-catalog.json` has a top-level `templates` array. Each preset includes `id`, `name`, `size`, `width`, `height`, `rows`, `metrics`, `category`, `geometryVerified`, and `fillVerified`. In `rows`, `#` is a block and `.` is empty. The original Daily 15, Sunday 21, and Sunday practice starters remain available.

The catalog has 48 presets: 22 at 15 × 15 and 26 at 21 × 21. Geometry checks confirm rotational symmetry, connectivity, and a minimum answer length of three physical cells. Metrics include word count, block count, block percentage, three-letter count, and an answer-length histogram. Long-theme layouts include even and odd theme lengths, with rotated options for Down themes. Metrics do not assert that the dictionary can fill a layout.

`fillVerified:true` means the preset includes an actual complete `referenceSolutionRows` witness. Four catalog entries have such witnesses, representing three distinct geometries because the two original Sunday starters share a shape. Other presets are explicitly geometry-only. The original Sunday has 144 entries; lower-count Sunday options include 124–140 entries but currently lack a saved Familiar reference witness. Publication eligibility is a separate submission-preflight concern.

`{"op":"gridMetrics","width":15,"height":15,"cells":[...]}` computes the current grid’s structural metrics without starting a fill search. The catalog is reproducible with `python3 scripts/data/build_layout_catalog.py`.

## Theme placement

Theme search is an incremental deterministic constraint search over supplied layouts. It assigns the requested answers to actual slots, preserves every existing manual cell, checks requested revealer and symmetry constraints, and searches for a complete fill around each assignment. A result is published only with an independently validated full solution. No language model participates in placement or feasibility decisions.

Begin with an operation of this form:

```json
{
  "op": "themeStart",
  "revision": 42,
  "themeWords": [
    {"answer": "STRING"},
    {"answer": "CARTOON", "revealer": true}
  ],
  "layouts": [
    {
      "id": "current-grid",
      "name": "Current grid",
      "width": 15,
      "height": 15,
      "cells": [],
      "warmSolution": []
    }
  ],
  "revealerPosition": "center",
  "acrossOnly": true,
  "requireThemeSymmetry": false,
  "maxResults": 3,
  "perAttemptMs": 5000,
  "maxAttempts": 80,
  "maxTotalMs": 45000,
  "minScore": 50,
  "familiarOnly": true,
  "banned": [],
  "seed": 2
}
```

Replace the empty arrays with actual grid cells and, optionally, a previous complete solution. Catalog layouts can instead supply `size`, `rows`, and `referenceSolutionRows` directly. Up to 160 layouts are accepted; identical geometry and manual-cell arrays are deduplicated. Up to 12 distinct theme answers and at most one revealer are accepted. A bare string in `themeWords` is equivalent to an object with `answer`. Spaces and punctuation in `answer` are removed when normalizing.

An explicitly bracketed rebus theme should be parsed by the host into `tokens`, for example `{"answer":"CANDY","tokens":["C","AND","Y"]}`. The token list contains 3–21 physical cells, each with 1–12 letters. If both `answer` and `tokens` are supplied, their expanded text must agree. Do not supply `tokens` for ordinary answer text unless the host deliberately means to require that exact physical tokenization. An ordinary answer can fit a slot that already contains a fixed rebus.

Advance using `{"op":"themeStep","revision":42,"budgetMs":18}`. Read with `{"op":"themeSnapshot"}` and cancel with `{"op":"themeCancel","revision":42}`. The planner owns the same isolated solver instance as ordinary refill. The host must pause ordinary steps while planning, then start a fresh ordinary search for the selected plan or restored current grid. An ordinary `start` clears the planner. Mismatched revisions cannot advance or cancel newer theme work.

### Placement constraints

- `acrossOnly` defaults to true. With false, either direction is allowed; each selected slot still holds exactly one requested theme answer.
- `revealerPosition` is `center`, `bottomRight`, or `either` (default). A center Across revealer is on the exact middle row. A center Down revealer is on the middle column and spans the middle cell. Bottom-right means the first row is in the bottom 35% of rows and the answer reaches the rightmost 35% of columns. These are explicit placement conventions, not publisher rules.
- Layout rotational symmetry and theme-placement symmetry are distinct. `requireThemeSymmetry:true` requires every non-revealer theme slot to have a non-revealer theme slot at its 180-degree counterpart, in the same direction. A self-symmetric central slot satisfies that condition. The revealer is exempt. With false, theme pairing is a ranking preference only.
- Current-grid mode is represented by supplying the current manual cells as the sole layout. Catalog mode supplies empty catalog layouts and should create a new project only after the constructor selects a result.

### Results and limits

Theme snapshots contain `revision`, `state`, `searching`, `elapsedMs`, `attempts`, `failedAttempts`, `generatedNodes`, `layoutsConsidered`, `results`, `requireThemeSymmetry`, `diagnostics`, and `ranking`. States are `searching`, `complete`, `no_placement_found`, and `cancelled`.

Each result contains `layoutId`, `name`, dimensions, `manualCells`, complete token-array `solution`, `placements`, `validation`, `metrics`, `score`, and `verified:true`. Each placement contains `answer`, `revealer`, `number`, `direction`, physical `cells`, `cellTokens`, and `inputIndex`. The returned `manualCells` includes the chosen theme answers plus preexisting manual cells. Other fill remains a suggestion.

Results are ranked by a small preference for fewer three-letter answers and paired theme positions. `score` is an internal ordering value, not a 0–100 answer-quality grade. It can exceed 100. Only the placements examined within the budget are compared; the engine does not claim globally optimal word placement or globally best fill.

Defaults are 3 results, 80 attempts, 5 seconds per fill attempt, and 45 seconds overall. Allowed maxima are 8 results, 500 attempts, 30 seconds per attempt, and 300 seconds overall. Hosts may set a longer overall allowance. Budgets are cooperative targets rather than hard wall-clock guarantees. Reaching a budget or exhausting the bounded assignment pass with no verified result yields `no_placement_found`; this never asserts that no valid theme placement exists.

## Repair workshop

`repairStart` looks for the smallest changes to typed letters that make a complete fill possible. It never changes anything by itself: each proposal is an offer the host shows and applies only after the constructor approves it.

Arguments: `revision`, `width`, `height`, `cells` (the exact current grid, typed tokens included), `protectedCells` (indices of squares repair must keep; typically every typed square of a protected answer, so a square shared by a protected and an unprotected answer stays protected), the usual `minScore`, `banned`, `familiarOnly`, optional `advanced` and `ratings`, and the scope: `maxChanges` (1 or 2 answers per repair, default 2), `maxProposals` (1 to 8, default 3), `perAttemptMs` (100 to 30,000; default 2,500 up to 15 × 15 and 6,000 for larger grids), `budgetMs` (100 to 120,000, default 20,000), `seed`, an optional `warmSolution` hint, and `skipAsIs:true` when the host already knows the unchanged grid has no fill.

Order of work: the unchanged grid once (unless `skipAsIs`), then every single answer that holds an unprotected typed letter, ranked by candidate domains and crossing dependencies (an answer whose release gives an empty or tight crossing slot its candidates back comes first, fewer letters first), then pairs of the ten best-ranked answers, but only when no single change produced a repair. Releasing an answer blanks its unprotected single-letter squares; a fixed rebus is never changed. Each attempt is an ordinary exact search on the released grid, with the same vocabulary, exclusions, ratings and Advanced ordering as `start`.

Snapshots (`repairStep`, `repairSnapshot`, `repairCancel`) contain `mode:'repair'`, `revision`, `state`, `searching`, `elapsedMs`, `budgetMs`, `perAttemptMs`, `maxChanges`, `maxProposals`, `scope` (`changeableAnswers`, `releasableLetters`, `protectedCells`), `tried` (`attempts`, `singles`, `totalSingles`, `retries`, `pairs`, `totalPairs`; a single change left unsettled by its allowance is retried once with a fresh seed before any pair), `provenImpossible`, `unresolved`, `bottlenecks` (the five tightest partly typed slots with their candidate counts), `proposals`, `fillableAsIs`, `diagnostics` and `ranking`. A step or cancel for another revision returns `stale:true` and does nothing.

States: `searching`; `complete` (at least one proposal); `fillable_as_is` (a fill keeps every typed letter, given in `fillableAsIs`); `no_repair_found` (every change in scope was tried; the diagnostic says whether all were ruled out by proof or some were unresolved); `budget_reached` (the allowance ended first; this never claims that no repair exists); `nothing_to_change` (every typed letter is protected); `invalid_grid`; `cancelled`.

Each proposal contains `id`, `rank`, `revision`, `changes` (every answer with a changed typed letter: `number`, `direction`, `cells`, `before` with `·` for blanks, `after`, `changedCells`, and `quality` when Advanced is on), `changedCells`, `protectedCells`, `released`, the complete token-array `solution`, `disruption` (`letters`, `answers`), the search `validation`, a separate `verification`, and `verified:true`. The separate check rebuilds every answer from the proposed fill with its own code and confirms that blocks, protected squares and every other typed letter are unchanged, that every answer not made only of the constructor's own unchanged letters is eligible, and that no answer repeats. A result that fails is discarded and reported in `diagnostics`. Proposals are ranked by fewest changed letters, then fewest changed answers, then Advanced word quality when Advanced is on or source score when it is not. They are the best found within the stated scope and allowance, not a global optimum.

## 1.0 additions

### Personal fill requirements

`policy` on `start` (and on `improveStart`, `themeStart` generate mode) is `{"pangram":"off|prefer|require","duplication":"off|prefer|require","intensity":"quick|balanced|best","budgetMs":30000,"rareLetters":"JKQVXZ","rareTarget":2,"doublePangram":false,"allowedRepeats":[...],"overused":[...]}`. The app sends pangram and duplication Require, Balanced, rare letters JKQVXZ with a target of 2 by default. Duplication needs the quality inputs (`loadQuality`). The search first finds an ordinary checked fill, then searches its neighborhood for a fill that meets the requirements within `budgetMs` (Quick 20 s, Balanced 30 s, Best 60 s by default). The best fill so far never gets worse. A snapshot carries `policy` (the requirement report of the shown fill: `qualifies`, `pangram.missing`, `duplication.strictConflicts`, advisory pairs and rare-letter counts) and `policyReason` when the budget ended before qualifying. Without `policy`, `start` behaves exactly as in 0.4.1; the 46 frozen Standard traces cover that.

`{"op":"policyReport","policy":{...},"solution":[...]}` reports any complete fill of the current grid. `{"op":"wordFamilies","words":[...],"authored":[...],"allowedRepeats":[...]}` returns each answer's strict and advisory repeat keys and the repeated pairs. `{"op":"alternatives","revision":1}` lists the distinct checked fills kept during the current search (`solution`, `summary`, `policy`, `validation`, `changes` against the shown fill).

### Improve fill and region

`{"op":"improveStart","revision":1,"width":15,"height":15,"cells":[...],"solution":[...],"policy":{...},"region":[...],"seed":1}` looks for better complete fills that keep every typed square, starting from the supplied checked `solution`. `region` (optional) limits changes to the listed open squares. Quick is raised to Balanced because the constructor asked. `improveStep`, `improveSnapshot` and `improveCancel` follow the usual pattern. Each proposal is independently validated and marked `better` only when it improves on the starting fill; nothing is applied by the engine.

### Quality review

`{"op":"qualityReview","width":15,"height":15,"cells":[...],"solution":[...],"policy":{...}}` is stateless and leaves any running search alone. It returns the requirement report, every answer with its source score, Advanced quality, word-frequency (Zipf) value and flags, uncommon crossings (two answers below Zipf 2.6 sharing a square), and counts of three-letter answers, abbreviations and partials. Frequencies are heuristics; nothing claims a solver's or an editor's judgment.

### Layout catalog version 2

`fixtures/layout-catalog.json` (version 2) has 288 original layouts: 162 at 15 × 15 and 126 at 21 × 21. Besides the earlier fields, each template has `kind` (themed, themeless or either), `metrics.longSlots` and `metrics.themeCapacity`, and most have `fillEvidence` from `engine/tools/catalog-fill.mjs` (`firstFillMs`, `qualifiedMs`, `qualifies`, `missingLetters`, `clearRepeats`, `averageQuality`, the engine hash, policy and budget). A layout with `witnessSource` beginning `engine/tools/catalog-fill.mjs` has an independently checked witness in `referenceSolutionRows`. Evidence is one cold host test, not a phone measurement or a guarantee. Structure comes from `scripts/data/build_catalog_1_0.py`; `scripts/data/build_layout_catalog.py` merges structure and evidence.

### Theme placement in new layouts

`themeStart` with `"generate":true,"width":15` (or 21) builds original rotationally symmetric layouts around the theme answers instead of using `layouts`. Options: `wordRange` (default [68,78] or [130,140]), `revealerPosition`, `generateDirection` (`across`, `down` or `either`), `requireThemeSymmetry` (refuse answers without a same-length partner unless centred), `generateLayouts` (default 10, at most 24), `generateTries` (default 120), `knownLayouts` (rows of existing layouts; a match under rotation or reflection is not offered as new) and the usual `perAttemptMs`, `maxAttempts`, `maxTotalMs`, `maxResults`, `policy` and vocabulary settings.

Each layout places equal-length answers as symmetric pairs, one unpaired centred answer in the middle row, and a bottom-right revealer ending at the right edge in the lower third. Theme rows stay off the two outer rows and as far apart as the lengths allow. Black squares are then chosen by a bounded search that keeps 180° symmetry, connectivity and three-letter minimums, checks that every crossing through a theme letter has words in the active list, and scores word count, long open runs, stacks beside theme answers and black-square shape. Building yields every few hundred moves, so `themeStep` stays short and `themeCancel` works between moves. Each built layout gets exactly one fill attempt with its planned placement, with the requirements (Quick) inside the per-attempt allowance.

The snapshot adds `generation` (`layouts`, `tries`, `rejected` reasons with counts, `wordRange`) and `generatedLayouts` (`id`, `name`, `rows`, `plan`, `metrics`, `outcome`). `outcome` is `verified fill`, a reason the fill failed (for example no fill exists with these theme letters and this wordlist, or no fill within the allowance), or `searching`. Results are only verified fills; with a `policy`, fills that meet it rank first and the others carry their requirement report so the host can label them provisional. Nothing is created in the app until the constructor chooses a result or a layout.

`variations:true` with preset `layouts` adds each preset's left-right mirror image (also 180° symmetric) with id suffix `-mirrored`. Preset searches accept up to 400 layouts.

## Phase 2 verification and observed limits

Run `node --test engine/tests/engine.test.mjs engine/tests/phase2.test.mjs` for exact correctness cases. Run `node engine/phase2-benchmark.mjs` for production Familiar theme and rebus work, and `node engine/tools/verify-phase2.mjs` for an independent check of every recorded completed fill against source vocabulary, exclusions, manual tokens, geometry, and unique answers. Timing reports identify host Node/V8, not Android device performance.

The checked examples cover genuine new complete fills for both supported sizes, including rebus edits from ordinary prior fills. A completely blank 21 × 21 rebus grid can still remain unresolved after 20 seconds. Several geometry-only Sunday presets also remained unresolved after 15-second cold attempts. These observations justify progress and cancellation controls; they do not justify a dead-end warning. A saved reference or a nearby previous fill often makes repair substantially faster, but does not guarantee immediate completion for an arbitrary theme set or layout.

## Required Words

Required words are answers the constructor wants in the grid. A required word is never dropped, replaced or relaxed: a list that cannot be met is reported, with the reason when one can be proved. `requiredCheck` reads a list against a grid without searching. `requiredStart`, `requiredStep`, `requiredSnapshot` and `requiredCancel` run the planner, which places every word and returns several different complete fills, each checked. The source is `engine/src/required.js`; the tests are `engine/tests/required.test.mjs`.

### One reading of a list

`start` (with `"solver":2`), `requiredCheck` and `requiredStart` read a list with the same function (`normalizeRequired`). A list is an array. A single string or object is a list of one. `null` or a missing list is an empty list.

An entry is a string, or an object `{"word":"...","direction":...,"pin":{...},"slots":[...],"revealer":true}` (`answer` is accepted for `word`). Every entry gives one record, in order; nothing is dropped:

| Field | Meaning |
| --- | --- |
| `index` | Position in the list, from 0. |
| `text` | The text as typed, or `null` when the entry is not text. |
| `word` | The answer as A to Z letters, or `null` when the entry is invalid before that point. |
| `tokens` | One element per square. A rebus square holds several letters. |
| `length` | Length in squares. `letters` is the number of letters. `rebus` is true when a square holds more than one letter. |
| `direction` | 0 (Across), 1 (Down) or `null` (either). |
| `revealer` | True when the entry is marked as the revealer. |
| `pin`, `slots` | Present when given (see below). |
| `inVocabulary` | The word is in the vocabulary selected by the request (`minScore`, `familiarOnly`, `profile`, `banned`, `advanced`, `ratings`). |
| `inDictionary` | The word is in the loaded source list at any score (or among the score corrections). |
| `custom` | A valid word outside the selected vocabulary. It is allowed as that one answer and counted in `validation.requiredExceptions`. |
| `valid` | No problem was found. |
| `problems` | `[{code, message, ...}]`, empty when valid. |
| `homes` | `requiredCheck` and the planner with scope `current` only: how many answers of the grid the word may use. |

Reading rules:

- Letters become upper case. Accented letters fold to their base letter (CAFÉS is CAFES); Æ, Œ, ß, Þ and Ĳ become AE, OE, SS, TH and IJ. The table is explicit, so the result does not depend on the runtime's Unicode data.
- White space, hyphens, apostrophes and other ordinary punctuation are removed, as are combining marks and invisible characters.
- Anything else that is not A to Z (a digit, `+`, `$`, `=`, a letter of another script) makes the entry invalid. It is not deleted, because that would change the answer.
- Square brackets make a rebus square: `[STAR]WARS` is five squares, `STAR`, `W`, `A`, `R`, `S`. A group holds 1 to 12 letters. The same answer typed with and without brackets is one answer.
- `direction` is 0, 1, `"across"`, `"down"` or `"either"` in any case (`"0"` and `"1"` are accepted as before). `null` or a missing value is either.

Problem codes:

| `code` | When | Extra fields |
| --- | --- | --- |
| `not_text` | The entry is `null`, a boolean, a number, a list, or an object without a string `word`. | `given` |
| `empty` | No letters are left. | |
| `bad_characters` | A character cannot be part of an answer. | `characters` |
| `bad_rebus` | Brackets are nested, unclosed, unopened, empty, or hold more than 12 letters. | `detail` (`nested`, `unclosed`, `unopened`, `empty`, `long`) |
| `too_short` | Fewer than three squares. | `length` |
| `too_long` | More squares than the longest answer the grid can hold (its longer side, or more letters where a locked rebus square widens an answer). | `length`, `maxSquares` |
| `duplicate` | The same answer appears earlier in the list. | `duplicateOf` (index of the first) |
| `bad_direction` | The direction is none of the accepted values. | |
| `bad_slots` | `slots` is not a list of answer indexes. | |
| `bad_pin` | The pin cannot be read. | |

Limits on one word:

- `direction` limits the word to Across or Down answers.
- `pin` limits where it may go. `{"number":17,"direction":"across"}` names one answer (without `direction`, either answer with that number). `{"row":4}` or `{"row":[4,5]}` and `{"column":...}` keep every square of the word in those rows or columns (zero-based). `{"region":{"top":0,"left":0,"bottom":6,"right":14}}` (inclusive, zero-based) or `{"region":[cell indexes]}` keeps every square inside. Keys combine.
- `slots` is a list of answer indexes (the order of `candidates`: numbered squares in reading order, Across before Down). It is what `start` already accepted.

### Required words in `start`

`"required"` on a `start` with `"solver":2` is read as above. Changes from 1.0:

- An invalid entry or a duplicate refuses the request: `{"ok":false,"state":"error","error":"Required words: Entry 2 is not text."}`. The previous search, if any, is left as it was. Before, such an entry was silently skipped or turned into letters (`NULL`, `TRUE`, `OBJECTOBJECT`).
- A word with no answer to go in gives state `impossible` with one diagnostic per word: `{"type":"required_no_slot","word":"BOXTOP","because":"direction","message":"BOXTOP has no Down answer of 6 letters to go in."}`. `because` is `length` (no answer of that size; this includes words shorter than three squares or longer than the grid), `direction`, `slots`, `pin`, or `letters` (the locked letters of every allowed answer disagree with the word).
- A limit holds against locked letters. A word counts as placed only in an answer its limits allow. When the word is already locked in an answer its limits exclude, or the locked letters leave such an answer no other word, no valid fill exists (no fill holds the same answer twice) and the request ends at once: state `impossible`, diagnostic `{"type":"required_locked_elsewhere","word":"TEASET","number":1,"direction":0,"cells":[...],"message":"TEASET is locked at 1 Across, where its limits do not allow it."}`, with `"forced":true` when the answer is only partly locked.
- A word locked inside its limits stays there: that answer is its place.
- In `start` a rebus square of a required word must already be locked in `cells`; the planner below writes it.
- `validation.failures` and the `validate` op report `required-misplaced:WORD` for a fill that holds the word only outside its limits, beside `required-missing:WORD`.
- Solver proofs name the same facts: `required_misplaced` and `required_excluded` are new values of `proof.detail.type` beside `required_unplaceable`.

A request without `"solver":2` does not read `required` at all, as before.

### `requiredCheck`

`{"op":"requiredCheck","words":[...],"width":15,"height":15,"cells":[...]}` reads the list against a grid and reports what can be said without a search. It takes the same arguments as `requiredStart` (scope, controls and vocabulary), needs no `revision`, starts nothing and leaves a running search alone. Like `eligibility`, it selects the vocabulary it is given: while a search is running, pass that search's vocabulary.

It returns `ok`, `mode:"requiredCheck"`, `state`, `valid` (the list and the grid are well formed), `scope`, `controls`, `maxWords`, `maxWordsReason`, `entries` (the records above), `layouts` (as in the snapshot) and `diagnostics`. `state` is:

- `ready`: nothing rules the list out before a search.
- `impossible`: a proof already exists for every grid in scope; `diagnostics` holds it (the pre-search diagnostics listed below).
- `invalid_input` or `invalid_grid`, as below.

### `requiredStart`

`{"op":"requiredStart","revision":7,"words":[...],"width":15,"height":15,"cells":[...],"symmetric":"prefer","seed":1}` starts a search and returns the first snapshot. It ends any other search. `loadDictionary`, `start`, `themeStart`, `repairStart` and `improveStart` end a required-word search.

| Argument | Meaning |
| --- | --- |
| `revision` | Required, a nonnegative integer, as for every search. |
| `words` | The list (`required` is accepted as the name). At most `maxWords` entries. |
| `scope` | `current`, `layouts` or `generate`. Default: `generate` when `"generate":true`, `layouts` when `layouts` is given, else `current`. |
| `width`, `height`, `cells` | Scope `current`: the grid as for `start`. Blocks and locked squares are respected; every other square is free. `hints` and `warmSolution` are not read: letters that are merely shown bind nothing. |
| `layouts` | Scope `layouts`: 1 to 400 entries `{id, name, width, height, cells}` or `{id, name, width, height, rows}` (rows of `#` and `.`). Sizes from 3 to 21 may be mixed. |
| `width` (15 or 21) | Scope `generate`: new layouts are built for these words by the generator of `themeStart`. `wordRange`, `generateLayouts`, `generateTries`, `knownLayouts` and `lengthCap` are passed to it. |
| `symmetric` | `off` (default), `prefer` or `exact`. `true` means `prefer`. |
| `spread` | `off` (default) or `prefer`. `true` means `prefer`. |
| `direction` | `either` (default), `across` or `down`, for every word without a direction of its own. |
| `avoidIntersections` | `true`: no two required words share a square. |
| `preserveOrder` | `true`: the words stand in the grid in the order typed, by first square in reading order (at one square, Across before Down). |
| `revealerPosition` | For the entry with `"revealer":true`: `any` (default), `center`, `bottomRight`, `either` (center or bottom right) or `last` (after every other required word in reading order). `center` is the middle row for an Across answer, or the middle column across the middle square for a Down answer. `bottomRight` starts in the lower 35% of the rows and reaches the right 35% of the columns. |
| `symmetryKind` | `auto` (default) or one of `rotate180`, `mirrorLeftRight`, `mirrorTopBottom`, `diagonal`, `antidiagonal`. |
| `minScore`, `familiarOnly`, `profile`, `banned`, `ratings`, `advanced` | The vocabulary, as for `start`. |
| `policy` | The fill requirements, as for `start`. Each fill attempt runs at Quick within `perAttemptMs`. Without a policy nothing is required of a fill and every checked fill qualifies. |
| `seed` | Default 1. With the same seed and the same clock readings a search repeats exactly. |
| `maxResults` | 1 to 8, default 3. |
| `budgetMs` | The whole allowance, 200 to 600000. Default 45000, or 90000 when a grid has more than 300 squares (or the generated size is 21). |
| `perAttemptMs` | One fill attempt, 100 to 60000. Default 5000, or 12000 for the larger grids. |
| `maxAttempts` | Fill attempts, 1 to 2000, default 60. Placements refuted at once do not count. |

All controls combine. An unknown value of a control is an error (`ok:false`).

`requiredStart` selects the vocabulary and builds the solver's word list for it, as `start` does, so that no step pays for it (on first use of a vocabulary this is the longest single call).

The bound on a list is `maxWords`, 40. It replaces the theme screen's 12, which had no engine reason. Each required word needs an answer of its own; the search over placements is bounded by time, not by the size of the list, and 40 keeps every step short on a 21 × 21 grid. A list over the bound is refused with `required_too_many`. A size with more words than answers is reported separately (`required_too_many_for_length`).

### Symmetric placement

Symmetry here is about where the required answers stand, not about the black squares. The grid's own symmetry is detected from the block pattern: the first that holds of `rotate180`, `mirrorLeftRight`, `mirrorTopBottom`, `diagonal`, `antidiagonal` (`symmetryKind` overrides the choice). A grid with none of them is judged by half-turn wherever an answer's image is itself an answer (`gridSymmetric:false`). An answer and its image under that symmetry are a pair. A word is paired when the image of its answer holds another required word, or when its answer is its own image (`selfSymmetric`, for example the middle row).

- `prefer` tries the placements with the most paired words first and accepts unpaired words.
- `exact` demands that every required word is paired, the revealer included. A size with an odd number of words and no self-image answer has a word without a partner: this is proved before any search (`symmetry_unpairable`, naming the sizes and words).

### Spread out

`spread:"prefer"` ranks placements by how widely the required words lie; it never refuses a placement. Every result carries the measure, whatever the controls. With D the grid diagonal `hypot(width-1, height-1)`:

- `coverage` = 1 - (mean distance from each open square to the nearest required square) / (D/4), clamped to 0..1.
- `dispersion` = (smallest distance between the middles of two required answers) / (D/3), clamped to 0..1; 1 for a single word.
- `quadrants` = how many quadrants of the grid hold a required square (the middle row and column count for both sides), 0 to 4.
- `balance` = 1 - (distance from the middle of all required squares to the middle of the grid) / (D/4), clamped to 0..1.
- `score` = 0.40 `coverage` + 0.25 `dispersion` + 0.20 `quadrants`/4 + 0.15 `balance`, rounded to three places.
- `meanDistance` = mean distance between the middles of two required answers, divided by D; `minDistance` = the smallest such distance in squares. Both are `null` for a single word.

Every part is scaled by the diagonal, so 15 × 15 and 21 × 21 grids read alike. A long answer is represented by its middle and by every square it covers, so two long parallel answers are judged by the rows between them and not by their ends.

### How the search runs

For each grid in scope the planner lists the answers each word may use (its homes): the right size, its limits, agreement with locked letters, and no crossing answer left without a word. It then lists arrangements (every word in a different answer, equal letters where two required words cross, and the optional rules that are on), ranks them by the preferences and by how many words their crossing answers keep, and tries them through the ordinary `"solver":2` fill, one attempt at a time:

- A pinned attempt gives every word one answer. The quick solver pass (root propagation, then the area proof on the ten tightest answers) runs first; a placement it refutes costs no attempt.
- A free attempt lets the solver choose among all homes. It is used when no rule ties the words together (no exact symmetry, no avoided intersections, no order, no `last` revealer, no rebus square to write) and more than twelve arrangements exist or their list is incomplete: first when no preference is on, otherwise as a fallback when three pinned attempts on that grid have failed or every listed arrangement has been tried without a result.
- With several layouts, one attempt is made per layout in turn, so the first results come from different layouts. With a preference on, the layouts whose best arrangement ranks highest are tried first.
- When every different placement has been tried, further fills of a placement that worked are offered as alternatives; a fill that differs from a kept fill of the same placement in fewer than one tenth of its free squares is not counted.
- A generated layout is built around the words (the generator pairs equal lengths and spreads the rows), must pass the quick solver pass before any fill attempt, and gives at most one result. A layout that puts the words in the same squares as an earlier layout that reached a fill attempt is refused as a variation when fewer than N squares are black in one of the two and open in the other; N is 4% of the grid's squares and at least eight (9 at 15 × 15, 18 at 21 × 21).

The list of arrangements is bounded: a first pass of up to 20000 placement-search nodes and 600 arrangements per grid and, when that pass did not see every arrangement, up to sixteen sampling passes of 2500 nodes each (4000, 80, three and 800 when more than eight grids are in scope). A list that takes every answer of one size, such as 22 six-letter words on a layout with 22 six-letter answers, can exhaust that bound before one arrangement is found. A free attempt then still places the words; with a rule that ties the words together there is none, and the search ends as `budget_exhausted`. So does a search whose free attempt runs out of its allowance while no arrangement is listed: it is not tried again, even when part of the whole allowance is left.

Each fill is validated by the runner (`validateWitness`) and then checked again by the planner: blocks and locks unchanged, every required word a whole answer in an answer it may use, every rule that is on. A fill that fails is discarded and noted (`notes`), never returned.

An attempt ends when its fill qualifies, when the solver proves the placement has no fill, or at `perAttemptMs`; a fill that does not meet the requirements by then is returned as provisional.

### `requiredStep`, `requiredSnapshot`, `requiredCancel`

`{"op":"requiredStep","revision":7,"budgetMs":20}` advances the search for about `budgetMs` (1 to 50, default 18) and returns a snapshot. A step ends early when the next piece of work is a solver start (a long single piece), so that it gets a step of its own. A step cannot stop inside a piece of work, so it can run past `budgetMs` by one piece. Measured on the development host (thread CPU time, 20 ms asked), the longest step was 33 to 51 ms in searches over given grids and 44 to 81 ms while layouts were generated: 59 to 81 ms at 21 × 21, where one piece of the layout generator's own work is longer than a step. A step for another revision changes nothing and returns the snapshot with `"stale":true`. `{"op":"requiredSnapshot"}` returns the snapshot. `{"op":"requiredCancel","revision":7}` cancels (state `cancelled`); the plain `cancel` op does the same. Without an active required-word search these three answer `ok:false`.

While the search is running, a step's answer leaves out `entries`, `layouts`, `controls`, `maxWords`, `maxWordsReason` and `attemptLog` and gives `layoutCount` instead; pass `"full":true` to get them. `requiredStart`, `requiredSnapshot`, `requiredCancel` and the step that ends the search return everything.

Snapshot fields:

| Field | Meaning |
| --- | --- |
| `ok`, `mode` | `true`, `"required"`. |
| `revision`, `state`, `searching`, `elapsedMs` | As for every search. `elapsedMs` stops when the search ends. |
| `scope`, `controls` | The scope and the controls in force (`symmetric`, `spread`, `direction`, `avoidIntersections`, `preserveOrder`, `revealerPosition`, `symmetryKind`). |
| `maxWords`, `maxWordsReason` | The bound and why. |
| `maxResults`, `budgetMs`, `perAttemptMs`, `maxAttempts` | The limits in force. |
| `entries` | The records. |
| `layouts` | Up to 400 summaries: `id`, `name`, `width`, `height`, `symmetry` (`kind`, `grid`, `all`), `outcome`, `arrangements` (listed so far, `null` before the layout is visited), `arrangementsComplete`, `attempts`, `results`, `proven`, `diagnostics` when the layout is proved impossible or invalid, and `generated` with `rows` for a generated layout. `outcome` is `waiting`, `searching`, `filled`, `no fill within the allowance`, `no fill for the placements tried`, `impossible: ...`, `invalid: ...` or `rejected: ...`. |
| `tried` | Counts: `attempts` (fill attempts that searched), `pinned`, `free`, `refuted` (placements refuted without an attempt), `filled`, `provenImpossible` (attempts that ended in a solver proof), `unresolved` (attempts that ran out of their allowance), `discarded` (fills that failed the check), `duplicates`, `arrangements`, `nodes` (placement search). |
| `results`, `qualifying` | The checked fills, best first (below), and how many of them meet the fill requirements. The others are provisional. |
| `diagnostics` | Empty while searching and when the search succeeds; otherwise why not (below). |
| `notes` | `[{type:"invalid_result", message, details}]` for discarded fills. |
| `relaxations` | Which optional limit stood in the way (below). |
| `proof` | `{type, layouts}` when the state is `impossible`. |
| `reason` | Why the search ended (below). |
| `attemptLog` | The last 40 attempts: `attempt`, `layoutId`, `kind` (`pinned`, `free`, `plan`, `refill`), `outcome` (`filled`, `impossible`, `refuted`, `unresolved`, `discarded`, `duplicate`), `ms`, `answers`. |
| `generation` | Scope `generate`: `layouts`, `tries`, `rejected` (reasons with counts), `wordRange`, `unfillable` (refused by the quick solver pass), `similar` (refused as variations). |
| `ranking` | A sentence saying what the order means. |

States and `reason`:

| `state` | Meaning | `reason` |
| --- | --- | --- |
| `searching` | Call `requiredStep` again. | `null` |
| `complete` | At least one checked fill holding every required word. A fill may be provisional (it lacks a fill requirement and says which); `qualifying` counts the fills that are not. | `enough_results`, `all_tried` (everything in scope was tried) or `allowance` |
| `impossible` | Proved: no fill holds every required word under these limits, for every grid in scope. Never reported for scope `generate`. | `proof` |
| `budget_exhausted` | No fill was found and no proof either. This never claims that none exists. | `time`, `attempts` or `all_tried` (every placement listed was tried and some attempts ran out of their allowance) |
| `invalid_input` | The list is empty, too long, has two revealers or has an invalid entry. No search is made. | `invalid_input` |
| `invalid_grid` | The grid has an answer shorter than three squares or is not connected. | `invalid_grid` |
| `cancelled` | Cancelled, or another request took the solver. | `cancelled` or `displaced` |

A result:

| Field | Meaning |
| --- | --- |
| `id`, `attempt`, `kind` | `r1`, `r2`, ... in the order found; the attempt that made it; `pinned`, `free`, `plan` (a generated layout) or `refill`. |
| `layoutId`, `name`, `width`, `height` | The grid. A generated layout adds `generated:true` and `rows`. |
| `cells` | The request's cells for that grid: blocks, the caller's locks, and the rebus squares written for required words. |
| `solution` | The complete fill, one token per square. |
| `validation` | The runner's check, as for `start` (`valid`, `requiredWords`, `requiredExceptions`, scores). |
| `policy` | The requirement report for the fill, as for `start`. |
| `qualifies`, `provisional`, `unmet` | `qualifies` is the report's verdict (true when nothing is required). A provisional fill lists what it lacks: `{"criterion":"pangram","missing":[...]}` and `{"criterion":"repeats","count":n,"keys":[...]}`. |
| `placements` | One per required word, in list order: `index`, `word`, `text`, `slot` (answer index), `number`, `direction`, `cells`, `cellTokens`, `revealer`, `custom`, `paired`, `pairedWith` (the partner's `index` or `null`), `selfSymmetric`. |
| `pairing` | `symmetry`, `gridSymmetric`, `pairs` (pairs of `index`), `selfSymmetric`, `unpaired`, `pairedWords`, `words`. |
| `spread` | The measure above. |
| `intersections` | Squares shared by two required words. |
| `quality` | `averageValue`, `valueKind`, `weakAnswers` (a count), `objective` (from the report), `averageWordScore`, `minWordScore` (from the validation). |
| `score` | `averageValue`, plus 100 × the share of paired words when `symmetric` is `prefer`, plus 100 × `spread.score` when `spread` is `prefer`. |
| `verified` | Always `true`: only checked fills are returned. |

Ranking: every required word present and every lock kept is a condition of being a result at all. Results are ordered by `qualifies` first, then fewer missing letters and fewer clear repeats (the report's `rankMissing` and `rankStrict`), then `score`, then the order found. The order ranks the checked fills found; it is not a claim of a global optimum.

To accept a result the host writes `solution` into the grid and locks what the constructor chose: the required words (`placements[].cells` with `cellTokens`) or every square.

### Failure, and what to suggest

Diagnostics of `invalid_input`: `required_empty`; `required_too_many` (`count`, `maxWords`); `required_revealers` (`indexes`); `required_invalid`, one per problem of an entry (`index`, `text`, `word`, `code`, `message` and the problem's extra fields).

Diagnostics of `invalid_grid`: `short_entries` (`cells`) and `disconnected`, as for `start`.

Diagnostics of `impossible`, each a proof. With more than one grid in scope each carries `layoutId`.

| `type` | Meaning | Fields |
| --- | --- | --- |
| `required_no_slot` | A word has no answer it may use. Proved before any search, except `crossings`. | `word`, `because`: `length`, `direction`, `slots`, `pin`, `revealer`, `letters`, `plan` (a generated layout holds the word elsewhere) or `crossings` (wherever the word goes, a crossing answer has no word); `relax` when an optional limit is the cause |
| `required_locked_elsewhere` | The word is locked, or forced by locked letters, in an answer its limits exclude. | `word`, `number`, `direction`, `cells`, `forced`, `relax` |
| `required_too_many_for_length` | More words of one size than answers they may use. | `length`, `count`, `answers`, `words` |
| `symmetry_unpairable` | Exact symmetry cannot pair every word. | `symmetry`, `lengths` (`[{length, count, words}]`, the sizes without a partner), `words`, `relax` |
| `no_arrangement` | Every way of placing the words together breaks a limit (the list of arrangements is complete and empty). | |
| `every_arrangement_impossible` | Every arrangement was listed and each was refuted by the solver. | `arrangements` |
| `exhaustive_contradiction`, `no_candidates`, `duplicate_fixed` | The solver's own proof from a free attempt, passed through with `solver:true`. | as for `start` |

Diagnostics of `budget_exhausted`: first `{"type":"budget_exhausted","attempts":n,"unresolved":n,"provenImpossible":n,"elapsedMs":n,"message":"No fill holding every required word was found within the allowance (n fill attempts). This does not prove that none exists."}`, then the proofs for individual layouts, if any, each with `layoutId`.

`relax` on a diagnostic names the optional limit that caused it: `{"constraint":"symmetric","to":"prefer"}`, `{"constraint":"direction","to":"either"}` (the control), `{"constraint":"wordDirection","to":"either"}` (a word's own direction), `{"constraint":"pins","to":"none"}`, `{"constraint":"revealerPosition","to":"any"}`.

`relaxations` is filled when a search ends without a result. Arrangements are counted again with one optional limit lifted at a time, on up to twelve grids, within a small bound: `[{"constraint":"symmetric","to":"prefer","arrangements":12,"baseline":0,"layouts":1,"determined":true}]`. `constraint` is `symmetric`, `avoidIntersections`, `preserveOrder`, `revealerPosition`, `direction`, `wordDirection` or `pins`. `baseline` counts arrangements under the limits as given and `arrangements` with the one limit lifted (each count stops at 20 per grid); `layouts` is how many grids had none before and some after. `determined:true` means the limits as given allow no arrangement at all (every count of them ran to its end and found none) and lifting this one allows some: that limit stood in the way. With `determined:false` the entry only says more arrangements would be open. Only limits whose lifting opens more arrangements are listed. The planner never lifts a limit itself, and required inclusion is never among them.
