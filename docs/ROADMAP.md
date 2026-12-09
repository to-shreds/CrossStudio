# Development and release roadmap

**Release 1.1.0.** The controlling assignment is [PLAN-1.1.md](PLAN-1.1.md); what changed for the constructor is in [the 1.1.0 release notes](RELEASE-1.1.0.md) and the tests, reviews, benchmark and limits in [VERIFICATION.md](VERIFICATION.md). Historical fixed-letter and protection descriptions below describe earlier releases; the 1.1 lock contract applies to new development. Last published release is 1.0.0 until 1.1.0 is published.

Delivered in 1.1 (built, reviewed and frozen; the release benchmark, the gallery audit and the Android upgrade test decide the release):

- One explicit lock model for every search: only locked answers are hard constraints; typed, kept and suggested letters are expendable, held only as the scope of the first background stage, with a second stage offered as a proposal. Padlock toggle, Lock answer and Unlock answer, Locked answers. Placed theme answers lock by default and an explicit unlock persists. 1.0 projects migrate their explicit protections and identifiable theme placements without inferring locks from typing or keeping.
- Curated vocabulary as a per-puzzle choice and the fresh-install default; existing puzzles keep their list.
- The 1.1 fill search (`engine/src/fill2.js`, `engine/src/fillrun.js`) for every request with a requirement, with settling of a chosen fill, proofs separated from timeouts, and Deep search. Requests without a requirement and Balanced keep the 1.0 search, and the 46 frozen Standard traces reproduce.
- The rebuilt repeated-word classifier (`engine/src/policy.js`, `data/repeat-rules.txt`) with families, live grid marks, the compact status row and its drill-downs.
- Required words: the engine planner (`engine/src/required.js`: up to 40 words, Anywhere, Symmetric, Spread out, limits by direction, answer, row, column or region, current grid, gallery or new layouts) and its screen; the list is kept in every later 1.1 fill.
- The accordion menu, New fill in the toolbar, Delete word and long press on ⌫, narration removed and Help rewritten, Settings in one compact list, Appearance by view, Dense All clues, automatic NYT references after opt-in, the Puzzle quality overview, and gallery marks from a fill audit.
- Tools: `engine/tools/bench.mjs` with the CPU clock, the independent judge `engine/tools/bench-evaluate.mjs`, `engine/tools/gallery-audit.mjs`, host screen renders (`tooling/ui_shots.sh`), and an Android test that seeds 1.0.0 through its own screens before the upgrade.

**Release 1.0.0.** Jon approved combining the former 0.4.2 and 0.5.0 plans and additional owner-requested usability/editorial features into one release. The controlling specification and phased acceptance criteria are in [PLAN-1.0.md](PLAN-1.0.md); what shipped is in [the 1.0.0 release notes](RELEASE-1.0.0.md) and its measurements and limits in [VERIFICATION.md](VERIFICATION.md). The formerly separate 0.4.2 and 0.5.0 items were internal milestones, not public releases. Advanced fill replaces Standard as the global default; Standard is retained as an explicit choice, and explicit existing preferences and per-puzzle overrides are preserved. The old off-by-default description below applies to the historical 0.4.0 release only.

## After 1.1

What remains, from the app and engine reviews and the fill measurements. None of it is promised for a particular release.

- Fill: the share of fills with all 26 letters and no repeat is the main gap. The second solver round did not raise it. Open themeless 15 × 15 layouts mostly lack Q, J, X or Z within the Quick allowance; one themeless layout (themeless-15-022) has no Curated fill known, and Sunday layouts fill less often than daily ones. The release benchmark gives the rates against the plan's targets.
- The Required words and theme planners still take long steps while they generate layouts (`engine/src/generate.js` was not changed in 1.1).
- A theme workshop plan for the current grid can replace an unlocked required word (the theme planner does not read the list); either the planner reads `required` or the app confirms before applying such a plan.
- Legacy / fast ignores required words; Improve fill keeps only the required words already in the grid, and Repair only the entered ones.
- Puzzle quality shows no warning for a placed theme answer that was unlocked and replaced, or for an ambiguous 1.0 theme placement; the model has `Puzzle.themeStatus` and `missingThemeAnswers` for it.
- Opening a 1.0 puzzle whose saved suggested fill misses a requirement may replace that suggested fill, as 1.0 did; the owner has to say whether that should change.
- The Required words screen offers no gallery scope, no limit to a row, column or region and no revealer position, although the engine planner supports them; 21 × 21 new layouts were not measured.
- The theme workshop still shows some explanatory sentences.
- The benchmark judge lists a false claim about a named area as unconfirmed rather than refuted.
- Not yet checked: phone timings, a screen reader, a live request of the automatic clue references in 1.1, and a first owner-authenticated managed AI request.

## 0.3.0 · construction and release reliability

1. Resolve both GitHub heads and create a read-back-verified remote checkpoint. Reproduce the historical source ZIP at its recorded checksum, verify the manifest, packaged assets, vocabulary, and signer. Run the recovered tests and measure both grid sizes on a named host. Record each newly executed check separately from recovery records.
2. Make a clean checkout install dependencies, run host, Javet and Android checks and produce an APK. Development tests can use an isolated test identity. Release builds require the historical certificate. Preserve private release downloads, source, evidence, notes and SHA-256 checksums. Verify the served bytes after publication.
3. Add independent local history to atomic current-project saves. Support 1, 5, 10, 15 and 30 minute intervals, disabling, named and pinned versions, bounded retention, previews, explicit reversible restore and last successful save time. Test with an injected clock, interrupted writes, process restart, complete authored state, migration, puzzle isolation and retention. Stop obsolete solver work and independently validate again on restore.
4. Apply the constructor-supplied NYT profile of November 25, 2026. Count actual Across and Down entries, check connectivity, checked squares, minimum length, symmetry and the usual 78/72/140 limits. Treat the 144-entry starter as over the Sunday limit. Distinguish defects, exceptions and editorial warnings. Test the filled numbered grid with contact details, double-spaced left clues and far-right answers, rebus/circle notation, filename and readiness gating. Keep WSJ, LAT, general PDF, PUZ and IPUZ exports.
5. Exercise layout/filter, keyboard/navigation, clues/research, themes/revealer, rebuses/circles, project switch/save/import/export, submission desk, managed AI and central provider controls with synthetic data. Verify offline behavior and native UI on regular phone dimensions. Record unavailable authenticated paths. Test installs and upgrades with seeded authored projects, inspect PDFs and compare the published APK certificate, version, package, embedded files and checksum. Pass acceptance before delivering a signed two-ABI 0.3.0.

## 0.4.0 · optional vocabulary quality (delivered)

A reproducible Standard baseline was frozen before solver changes, and every host check now proves Standard still reproduces it exactly. Hard eligibility and bans stay in one layer. Advanced fill is a global setting with an optional per-puzzle override, off by default; it orders candidates by a cached word-quality score built only from free, openly licensed data (wordfreq frequencies, WordNet phrase breaks, source scores, abbreviation and partial-phrase penalties) and admits an enumerated list of verified score corrections. One global, editable list of Preferred / Neutral / Discouraged / Excluded ratings applies to automatic fill; Discouraged answers are used only when a search without them fails. A rejection for one grid never becomes a standing rating. Typed answers are never flagged. By the owner's decision there is no blinded study: the owner compares Standard and Advanced directly, supported by first-witness latency, completion rate, memory and independent quality scores on the same seeds.

## 0.4.1 · repair workshop (delivered)

Repair runs on demand, with an optional setting that offers it when ordinary search is stuck; it never applies a change by itself. Typed and theme answers are protected by default through per-answer locks; 0.4.0 puzzles open with those defaults, and a square shared with any protected answer stays protected. Candidate domains and crossing dependencies rank which answer to release; every single-answer change is tried before any pair, each as an isolated exact search under a stated scope and budget. Each preview shows the changed answers, the protected squares and a complete fill that a separate check verified. Proposals rank by fewest changed letters and answers, then quality (Advanced scoring only when Advanced is on). Applying requires approval, refuses a proposal made for an earlier grid or protection, and is undoable. Tests cover locked crossings, limited budgets, cancellation and stale proposals on both grid sizes.

## Former 0.4.2 · fill optimization (shipped in 1.0)

Keep the current feasibility search and Standard behavior. Quick Fill stops at the first verified completion. Balanced and Best Quality publish that witness immediately, then retain the best verified result under an explicit bounded objective. Add local improvement on request with warm starts, bounded neighborhoods, controlled restarts and candidate ordering. Preserve fixed answers and guard clues attached to changed answers. Benchmark rebus-aware optimization, cancellation, time budgets and responsiveness.

In 1.0: Quick, Balanced and Best quality with app allowances of 20, 30 and 60 seconds, pangram and repeated-word requirements as part of the objective, Improve fill, Improve around this square and Alternative fills (`engine/src/policy.js`, `engine/src/improve.js`). The shown fill is monotonic and every accepted fill is undoable. Legacy / fast keeps the 0.4.1 path, and the 46 frozen Standard traces still reproduce exactly.

## Former 0.5.0 · theme-based grid workshop (shipped in 1.0)

Start with symmetrical variations of known patterns, then generate original patterns around physical theme lengths, rebuses, rotational pairs and revealer position. Prune disconnected, unchecked, short-entry and unsuitable word-count structures early. Assess block distribution, publisher limits and editorial quality separately from geometry. Run the existing deterministic filler and independently verify actual completions before ranking layouts as fillable. Offer an explicitly initiated workshop, progress, cancellation, budgets and truthful unresolved results.

In 1.0: preset searches add the mirror image of every preset; `engine/src/generate.js` builds new symmetric layouts around the theme answers (middle or bottom-right revealer, symmetric pairs, rebus tokens, Across or Down, both sizes), rejects any layout matching a catalog pattern in any rotation or reflection, and fills each with the ordinary engine under the policy before ranking. Measured limit: with the default Familiar wordlist most layouts around real theme letters cannot be filled; success rates by fixture are in VERIFICATION.md.

## Possible next steps after 1.0 (as written for 1.0)

Measure fill and generator timing on Jon's phone. Raise the requirement success rate at 21 × 21 and generator success under the Familiar wordlist (more vocabulary-aware layout construction, longer optional searches). Check a first owner-authenticated managed AI request.

## Measurements and settings across releases

Use global defaults and optional per-puzzle overrides for fill mode, editorial scoring, personal preferences, repairs and search budgets. Since 1.1, protection is an explicit lock per answer, not a setting. Retain the legacy Standard path with enhancements off. For 1.0, use the defaults and explicit overrides in PLAN-1.0.md. Keep grid generation and neighborhood improvement explicit. Exercise both sizes with blank, constrained, rebus, previous-witness, impossible and unresolved cases. Compare identical fixtures/seeds, wall budgets and device class, report sample size, median/p95, completion rate, time to first witness, edit cancellation, peak memory, CPU and UI frame latency. Gate correctness on zero invalid/stale witnesses, lost authored state or unexpected eligibility changes. Investigate a reproducible latency or memory increase above 20% or a drop in completion on the fixed seeds before promoting a solver change. Measure repair and generator success separately. Calibrate performance tolerances from repeat runs on like hardware before relying on them as release thresholds.
