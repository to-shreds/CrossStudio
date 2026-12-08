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
