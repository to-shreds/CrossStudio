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

## 1.1 additions

This section is the contract of the 1.1 fill request and of the operations around it, as the engine behaves now; `engine/tests/contract.test.mjs` pins its rules for states, revisions, cancel, vocabulary profiles, diagnostics, locked repeats and what a reply says about the fill it shows.

A request without `"solver":2` still runs the 1.0 search and fills as 1.0 did. Four things around it changed for every request: `duplicate_fixed` is one entry per repeated word (Diagnostics); `snapshot` and `cancel` flag a revision that is not the current one (Revisions); `candidates` without a current grid is refused in the standard error shape; and an operation that asks about another vocabulary no longer changes the word list of a request in progress (Vocabulary profiles).

### The 1.1 fill request

`{"op":"start","solver":2,"revision":7,"width":15,"height":15,"cells":[...],"hints":[...],"required":["JUKEBOX"],"policy":{"pangram":"require","duplication":"require","intensity":"quick","budgetMs":15000,"allowedRepeats":[]},"minScore":50,"profile":"curated","advanced":true,"banned":[...],"ratings":{"preferred":[],"discouraged":[]},"seed":1}`

| Field | Meaning |
|---|---|
| `solver` | `2` selects the 1.1 search. Anything else, or leaving it out, is a 1.0 request. |
| `revision` | A nonnegative integer chosen by the host. Every reply names the revision it answers for. |
| `width`, `height` | 3 to 21. |
| `cells` | One entry per square, row by row: `"."` for a block, `" "` for an open square, a letter for a locked square (2 to 12 letters for a locked rebus square). In a 1.1 request `cells` holds the locks only. A locked letter is never changed, and an answer whose squares are all locked is the constructor's own: it need not be in the word list (it is counted in `validation.manualExceptions`). |
| `hints` | Optional, same length as `cells`: the letters shown now that are not locked. The search may keep or replace them. `null`, `""` and `" "` mean no hint. A list of another length is ignored. |
| `warmSolution` | Read as `hints` when `hints` is absent. |
| `reroll` | `true` ignores `hints` and `warmSolution`, so the search starts cold. |
| `seed` | Integer, default 1. With the same engine build, inputs and seed, a search driven by the same `step` calls makes the same choices; time slices are real time, so replies can still differ between runs on a wall clock. |
| `policy` | Optional. `pangram` and `duplication` are `off`, `prefer` or `require` (anything else is `off`); `intensity` is `quick`, `balanced`, `best` or `deep` (default `balanced`); `budgetMs` is the allowance for the whole request, 500 to 600000 (default by intensity: 20000, 30000, 60000, 180000); `allowedRepeats` lists words that may repeat; `rareLetters` (default `JKQVXZ`), `rareTarget` (1 to 3, default 2), `doublePangram` and `overused` are as in 1.0. A 1.1 request without `policy` runs with both rules off, Quick, 20000 ms. A rule other than `off` for `duplication` needs the quality inputs. |
| `minScore` | 0 to 100, default 50. |
| `familiarOnly`, `profile` | The word list: `"profile":"curated"` is Curated, else `"familiarOnly":true` is Familiar, else the source list (Clean). |
| `advanced` | `true` uses Advanced word values and the score corrections. |
| `banned` | Words left out of the list for this request. |
| `ratings` | `{preferred:[...],discouraged:[...]}`, as in 1.0. |
| `required` | Words that must appear as whole answers: strings, or `{word, direction, slots}`. See Required Words. |
| `settle` | Being implemented (FOUNDATION). In this build a 1.1 request ignores it; a 1.0 request with a `policy` honors it as in 1.0. |

`start` never returns a fill. Its reply has `state:"searching"` (or one of the end states below when the request cannot start), `solution:null`, and every field of the snapshot. The host then calls `{"op":"step","revision":7,"budgetMs":20}` while `searching` is true.

### Snapshot of a 1.1 request

`start`, `step`, `snapshot` and `cancel` all return the snapshot: `ok`, `revision`, `state`, `searching`, `solution`, `resultSerial`, `elapsedMs`, `steps`, `improvements`, `phase`, `strategy`, `restarts`, `candidateVisits`, `eligibleEntries`, `minScore`, `familiarOnly` (with `profile:"curated"` for Curated and `advanced:true` for Advanced), `diagnostics`, `validation`, `policy`, `policyState`, `policyDiagnostics`, `policyReason`, `policyStats`, `alternativesCount`, `intensity`, `budgetMs`, and `stale:true` when the call named another revision.

- `solution` is null or a complete fill that passed validation, and `validation` and `policy` (the report) describe exactly that fill. A fill once shown is never withdrawn; it is replaced only by a better one, and `resultSerial` changes exactly when the shown fill does.
- `eligibleEntries` is the size of the request's own word list.
- `phase` is the stage of the search: `construct` (building a first fill), `repair` (a fill is shown, and missing letters or repeats are being worked on), `polish` (improving weak answers), `prove` (checking whether the requirements can be met at all). A request that ended at `start` reports `global`.
- `policyStats` is for diagnosis: per stage `[attempts, improvements, ms]` under `construct`, `letter`, `polish` and `prove`, and `outcomes` with counts of how area attempts ended.
- `strategy` and `restarts` are 1.0 fields with no meaning for a 1.1 request.

### States

| State | `searching` | Meaning |
|---|---|---|
| `idle` | (absent) | No request yet: `snapshot`, `step` and `cancel` answer `{ok:true,state:"idle",revision}`. |
| `searching` | true | No fill yet. |
| `filled` | true | A checked fill is shown and the search continues. |
| `complete` | false | The search ended with a checked fill. `policyState` says whether it meets the requirements. |
| `impossible` | false | A proof exists that the request has no fill at all, or (locked repeat, below) none that can meet a required rule. `diagnostics` says why. No fill is shown. |
| `no_completion_found` | false | The allowance ended with no fill and no proof. Nothing is claimed: `diagnostics` is empty. |
| `invalid_grid` | false | The grid has an answer shorter than three squares or is not connected. |
| `cancelled` | false | The host stopped the request, or another request took the engine. A fill that was shown stays, with its validation and report. |

A request moves from `searching` to `filled` to `complete`, or ends from `searching` as `impossible`, `no_completion_found` or `cancelled`, or from `filled` as `cancelled`. One step can find a fill and end the search, so a host may never see `filled`: a request with every square locked is `searching` at `start` and `complete` after its first step. After an end state nothing moves: `step` returns the same snapshot.

`impossible` is only ever the result of a proof: a check at `start` (an answer no word fits, a required word with no place, a locked repeat under a required rule) or a search that ran to exhaustion. A search that ran out of time ends as `no_completion_found`, whatever it had ruled out by then. A reply with `ok:false` is `{ok:false,state:"error",revision,error}`; `error` is not a state of the request, and `revision` is the revision of the latest `start` or planner start, accepted or not.

`policyState` describes the requirements, apart from `state`:

| `policyState` | Meaning |
|---|---|
| `searching` | No fill yet, or the shown fill does not meet the requirements and the search continues. |
| `qualified` | The shown fill meets every required rule. |
| `impossible` | A fill is shown and a proof exists that no fill can meet the requirements (`policyDiagnostics` says why). |
| `not_found` | The search has stopped and no shown fill meets the requirements, without a proof. Also the value when the request ended with no fill. |

`policyReason` says how the search ended: `settled` (polish finished, requirements met), `settled_unmet` (polish finished, requirements not met), `budget`, `budget_unmet`, `budget_no_fill` (the allowance ended with a qualifying fill, with a fill that does not qualify, with none), `impossible` (the search proved that no fill exists), `locked_repeat` (locked answers defeat a required repeat rule), `nothing_to_change` (every answer is locked). It is null while the search runs, after a cancel, and for a request that ended at `start` for any reason but a locked repeat.

### Revisions, cancel, and what a new request does to the one before

- `step`, `snapshot`, `candidates` and `cancel` with a `revision` that is not the current request's change nothing and return the current request's snapshot with `stale:true` (for `candidates`, in place of the list). `alternatives` returns `{ok:true,revision,stale:true,alternatives:[]}`. Without a `revision` they act on the current request, and `snapshot` never says `stale`.
- `validate` and `policyReport` take no revision of their own: they answer for the current grid and name its revision.
- `{"op":"cancel","revision":7}` stops a searching request: `state:"cancelled"`, `searching:false`, and the shown fill, if any, stays with its `validation` and `policy`. `candidates`, `alternatives`, `validate` and `policyReport` still answer for it. Cancelling twice changes nothing. A cancel after `complete`, `impossible`, `no_completion_found` or `invalid_grid` changes nothing either: the outcome stands. (A 1.0 request keeps the 1.0 rule: a cancel marks it `cancelled` even after it ended.)
- A new `start`, `themeStart`, `repairStart` or `improveStart` takes the engine. A 1.1 request that was still searching is left `cancelled`. This also holds when the new request is then refused for its revision, policy or vocabulary. A `start` refused for its grid (dimensions, squares, minimum score) leaves the earlier fill search running. Any `start` call, refused or not, ends an active theme, repair or improve search, as in 1.0.

### Vocabulary profiles

A profile is everything that follows from one set of vocabulary settings (`minScore`, `banned`, `familiarOnly` or `profile`, `advanced`, `ratings`). Every operation runs under the profile of its own request:

- A request keeps the profile it started with until it is replaced: `step`, `snapshot`, `candidates`, `alternatives`, `validate`, `policyReport` and `cancel` use it, whatever was asked in between.
- The session profile is the profile of the latest `loadDictionary`, `start`, `themeStart`, `repairStart` or `improveStart`. The planners' step, snapshot and cancel operations run under it.
- `eligibility` answers from its own settings (defaults for the ones left out) and selects nothing.
- `qualityReview`, `wordQuality` and `dictionaryInfo` use the settings their request names (defaults for the ones left out) when it names any of `minScore`, `banned`, `familiarOnly`, `profile`, `advanced`, `ratings`, else the session profile. None of them changes the session or the current request.
- `wordFamilies` reads no profile: families come from the quality inputs alone.

Up to three profiles are kept (`PROFILE_CACHE_LIMIT`), least recently used dropped first; the session profile and the current request's profile are never dropped. A `start` under kept settings builds nothing. Settings that differ from a kept profile only in banned or rated words copy that profile's list and rebuild only the word lengths those words have. Settings with another minimum score, list or scoring build a whole profile once (about 0.3 to 0.7 s of CPU on the development host for the shipped list). A whole kept profile holds 18 to 32 MB there. `loadDictionary` forgets every profile; `loadQuality` forgets those that read the quality inputs (Advanced, Curated), and a request in progress keeps its word list, though word values come from the new inputs from then on.

`{"op":"profileStats"}` is for tests and measurements: `limit`, the counters `built`, `derived`, `hits`, `selected`, `evicted`, `lengthsBuilt`, `lengthsShared`, `lexiconsBuilt`, `lexiconsDerived`, and `profiles` (`serial`, `eligibleEntries`, `indexed`, `lexicon`, `active`, `session`, `current`). With `"audit":true` it also rebuilds one profile (the one the request names, else the session's) the plain way and returns `audit:{eligible,index,lexicon}`, each true when the kept profile is identical (`lexicon` is null when that profile has none yet). The app has no use for it.

### Diagnostics

`diagnostics` holds what is wrong with the request itself; when it is not empty the state is `impossible` or `invalid_grid`. `policyDiagnostics` holds what is known about the requirements while a fill is shown. Every entry has `type` and `message`; squares are indexes into `cells`, `direction` is 0 for Across and 1 for Down, and `cells` lists each square once.

| `type` | Where | Fields besides `type` and `message` |
|---|---|---|
| `short_entries` | `diagnostics`, `invalid_grid` | `cells`: the squares of every answer shorter than three. |
| `disconnected` | `diagnostics`, `invalid_grid` | none. |
| `no_candidates` | `diagnostics`, at `start` | `number`, `direction`, `pattern`, `cells`: an answer that no word of the list fits with its locked letters. One entry per such answer. |
| `required_no_slot` | `diagnostics`, at `start` | `word`: a required word with no answer of its length (and direction or place, when given). |
| `locked_repeat` | `diagnostics` at `start`, or `policyDiagnostics` with a fill | `cells` (every square of the answers named, ascending) and `families:[{key, answers:[{number, direction, word, cells}]}]`: locked answers that repeat a word under a required repeat rule. |
| `duplicate_fixed` | `diagnostics`, at `start`, 1.0 requests only | `word`, `cells` (ascending) and `answers:[{number, direction, cells}]`: the same fixed answer more than once. One entry per word, however often it appears. |
| `exhaustive_contradiction` | `diagnostics`, after a search | A proof that the request has no fill. `detail:{type, slot, word}` says what the search found (`slot` and `word` only when there is one; `detail` is never nested), and the top-level fields say which case it is, below. |
| `pangram_impossible` | `policyDiagnostics` | `letters`: letters no answer can hold with these locked letters and this list. |
| `requirements_impossible` | `policyDiagnostics` | `cause:"repeat"` when the repeat rule alone rules every fill out; no other field when every fill was ruled out against the active requirements. |
| `invalid_result` | `policyDiagnostics` | `details` (up to six validation failures, when there are any): a fill the search produced failed the separate check and was discarded. It reports a defect in the engine and never accompanies an unchecked fill. |

The cases of `exhaustive_contradiction` (a 1.1 request that ends with this proof has exactly one such entry):

| Top-level fields | `detail.type` | Meaning |
|---|---|---|
| `required:true` | `required` | No fill holds every required word. |
| `required:true`, `word` | `required_unplaceable` | That one required word fits none of the answers it could go in. |
| `area:true`, `cells` | `area` | The squares listed have no lettering by themselves. |
| `number`, `direction`, `cells` | as the search reports it (`contradiction` in the tests), with `slot` | The contradiction surfaced at that answer; `slot` is its index in numbering order, Across before Down at one square. |
| none | as the search reports it (`exhausted` in the tests) | Every assignment was ruled out. |

A 1.0 request's `exhaustive_contradiction` has `type` and `message` only, as before.

### Locked answers that repeat a word

For a 1.1 request, the same word locked in two or more answers is the constructor's own repeat and is judged by the repeat rule:

- `duplication:"require"` and no allowance that covers the word: `start` replies `state:"impossible"` with one `locked_repeat` entry in `diagnostics` naming the answers, and `policyReason:"locked_repeat"`. Nothing is searched.
- `duplication:"require"` with the word in `allowedRepeats`: the search runs and fills the rest; the fill qualifies and the family is listed under `policy.duplication.allowed`. The allowance must name the repeated word: allowing SET does not allow TEASET twice.
- `duplication:"prefer"`: the search runs; the fill qualifies (a preferred rule never blocks), and the repeat is shown as open: a family under `policy.duplication.strict`, `lockedConflicts` 1 and the family again under `lockedRepeats`.
- `duplication:"off"` or no `policy`: the search runs; the report lists no families.

In the three cases that run, `validation.valid` is true and `validation.lockedDuplicates` lists the repeated words. A word that appears twice where at least one of the answers was the search's to choose is still a `duplicate:WORD` failure. Two locked answers of one family that are not the same word (TEASET and ARTSET) under a required rule do not end the request at `start`: the search fills the grid, the state ends `complete` with `policyState:"impossible"`, `policyReason:"locked_repeat"` and a `locked_repeat` entry in `policyDiagnostics`.

A request without `"solver":2` keeps the 1.0 answer in every mode: `impossible` at `start` with `duplicate_fixed`.

### The check and the policy report

`validation` (in the snapshot, and from `validate` and `policyReport`): `valid`, `failures`, `minWordScore`, `averageWordScore`, `manualExceptions`, `entryCount`; `requiredWords` and `requiredExceptions` when the request has required words; `lockedDuplicates` when locked answers repeat a word; and the personal summary of 1.0 when ratings or Advanced are on. `failures` entries are `wrong-size`, `block-changed:i`, `incomplete-or-token-width:i`, `manual-changed:i`, `duplicate:WORD`, `ineligible:WORD` and `required-missing:WORD`.

`policy` (the report): `qualifies`, `pangram`, `duplication`, `objective`, `averageValue`, `valueKind` (`quality` under Advanced, else `source score`), `weakAnswers`, `obscureCrossings`, `automaticAnswers`, `rankMissing`, `rankStrict`.

- `pangram`: `mode`, `counts` (26 numbers, A to Z, each square once and every letter of a rebus square), `missing`, `rare`, `rareTarget`, `rareDeficits`, `satisfied`, and `doublePangram` with `doubleMissing` when asked for.
- `duplication`: `mode`, `strictConflicts`, `advisories`, `lockedConflicts`, `lockedRepeats`, `strict`, `advisory`, `allowed`, `satisfied` (no strict family). With `mode:"off"` the lists are empty.
- A repeat family in `strict`, `advisory` or `allowed` is `{key, keys, kind, reason, answers, also}`: the shared word shown (`key`) and every shared key (`keys`); `kind` is `strict` (two or more answers clearly carry the key and no allowance covers them), `allowed` (the same, waived by `allowedRepeats`) or `advisory` (worth a look only); `reason` is `same` (the same word), `forms` (a word and its plural or verb form), `shared` (a word of a phrase), `possible` (advisory) or `similar` (two long answers nearly alike); `answers` and `also` are lists of `{number, direction, word, locked, authored, cells}`, where `locked` is true when every square of the answer is locked in the request (`authored` has the same value).
- `lockedRepeats` is `[{key, answers}]`: the strict families among the locked answers alone, which no fill can cure; `lockedConflicts` is their count.
- `qualifies` is true when every rule set to `require` is met. A rule set to `prefer` never makes it false.

### Operations around the request

- `{"op":"validate","revision":7,"solution":[...]}` checks any fill against the current grid, locks, word list and required words, and returns `{ok, revision}` with the validation fields above. It needs a current grid.
- `{"op":"policyReport","solution":[...],"policy":{...}}` returns `{ok, revision, validation, policy}` for any complete fill of the current grid, judged under the `policy` given here (both rules off when left out) and validated under the current request. Without `solution` it reports the shown fill. It needs a current grid, and a fill.
- `{"op":"candidates","revision":7,"cell":0,"direction":0,"limit":40}` lists words for the answer through that square: `{ok, revision, number, direction, pattern, cells, total, candidates}`. `pattern` is the answer's locked letters with spaces for open squares, `total` counts every match, and `candidates` holds the best `limit` (1 to 200, default 40) as `{word, score, verified, cellTokens}`, with `rating` for a rated word and `quality` under Advanced. Order: the word of the shown fill first (`verified:true`), then Preferred, unrated, Discouraged, then quality under Advanced, then score, then the word. Words locked in another answer are left out. A square with no answer in that direction returns `{ok, revision, candidates:[], total:0}`. It needs a current grid.
- `{"op":"alternatives","revision":7}` returns `{ok, revision, alternatives}`: the distinct checked fills kept during the current search, each `{id, current, solution, summary, policy, validation, changes}`; `alternativesCount` in the snapshot is their number.
- `{"op":"eligibility","words":[...],...settings}` returns `{ok, eligibleEntries, words:[{word, eligible}]}` under the settings it names. Words are read as upper-case letters only.
- `{"op":"wordQuality","words":[...]}` returns `{ok, words:[{word, quality, flags}]}`. `flags` is empty unless the profile in effect is Advanced. It needs the quality inputs.
- `{"op":"wordFamilies","words":[...],"allowedRepeats":[...]}` returns `{ok, keys, families}` (`authored` is accepted and no longer read: who entered an answer does not change its families): `keys[i]` is `{word, strict, advisory}` for answer i, or null for an entry that is null, empty or not all letters (an answer not complete yet keeps its index); `families` are repeat families as above with `answers` as words, `indexes`, `also` and `alsoIndexes`. It needs the quality inputs.
- `{"op":"dictionaryInfo"}` returns `{ok, entries, eligibleEntries, familiarEntries}`, with `qualityAvailable` and `corrections` when the quality inputs are loaded.

With no current grid, `validate`, `policyReport` and `candidates` are refused (`No current grid.`); `alternatives` returns an empty list.

### Required Words


## Phase 2 verification and observed limits

Run `node --test engine/tests/engine.test.mjs engine/tests/phase2.test.mjs` for exact correctness cases. Run `node engine/phase2-benchmark.mjs` for production Familiar theme and rebus work, and `node engine/tools/verify-phase2.mjs` for an independent check of every recorded completed fill against source vocabulary, exclusions, manual tokens, geometry, and unique answers. Timing reports identify host Node/V8, not Android device performance.

The checked examples cover genuine new complete fills for both supported sizes, including rebus edits from ordinary prior fills. A completely blank 21 × 21 rebus grid can still remain unresolved after 20 seconds. Several geometry-only Sunday presets also remained unresolved after 15-second cold attempts. These observations justify progress and cancellation controls; they do not justify a dead-end warning. A saved reference or a nearby previous fill often makes repair substantially faster, but does not guarantee immediate completion for an arbitrary theme set or layout.
