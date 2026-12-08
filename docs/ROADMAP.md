# Development and release roadmap

## 0.3.0 · construction and release reliability

1. Resolve both GitHub heads and create a read-back-verified remote checkpoint. Reproduce the historical source ZIP at its recorded checksum, verify the manifest, packaged assets, vocabulary, and signer. Run the recovered tests and measure both grid sizes on a named host. Record each newly executed check separately from recovery records.
2. Make a clean checkout install dependencies, run host, Javet and Android checks and produce an APK. Development tests can use an isolated test identity. Release builds require the historical certificate. Preserve private release downloads, source, evidence, notes and SHA-256 checksums. Verify the served bytes after publication.
3. Add independent local history to atomic current-project saves. Support 1, 5, 10, 15 and 30 minute intervals, disabling, named and pinned versions, bounded retention, previews, explicit reversible restore and last successful save time. Test with an injected clock, interrupted writes, process restart, complete authored state, migration, puzzle isolation and retention. Stop obsolete solver work and independently validate again on restore.
4. Apply the constructor-supplied NYT profile of November 25, 2026. Count actual Across and Down entries, check connectivity, checked squares, minimum length, symmetry and the usual 78/72/140 limits. Treat the 144-entry starter as over the Sunday limit. Distinguish defects, exceptions and editorial warnings. Test the filled numbered grid with contact details, double-spaced left clues and far-right answers, rebus/circle notation, filename and readiness gating. Keep WSJ, LAT, general PDF, PUZ and IPUZ exports.
5. Exercise layout/filter, keyboard/navigation, clues/research, themes/revealer, rebuses/circles, project switch/save/import/export, submission desk, managed AI and central provider controls with synthetic data. Verify offline behavior and native UI on regular phone dimensions. Record unavailable authenticated paths. Test installs and upgrades with seeded authored projects, inspect PDFs and compare the published APK certificate, version, package, embedded files and checksum. Pass acceptance before delivering a signed two-ABI 0.3.0.

## 0.4.0 · optional vocabulary quality

Freeze a reproducible Standard baseline before solver changes. Keep hard eligibility and bans in one layer. Add optional finer candidate ordering from source scores, familiarity, natural phrases, obscurity, crosswordese, abbreviations and partials where supported by licensed evidence. Cache derived scores. Independently toggle scoring and editable, local Preferred / Neutral / Discouraged / Excluded ratings. Preserve hard exclusions and allow discouraged entries when necessary. A rejection for one grid never becomes an implicit standing preference. Compare blinded human judgments with first-witness latency, completion rate, memory and scores on the same seeds.

## 0.4.1 · repair workshop

Use candidate domains and crossing dependencies to rank bottlenecks. Keep hypothetical searches isolated. Add migrated entry locks with shared-cell ownership and protect themes by default. Try single-answer changes before combinations. Each preview identifies the exact fixed answers, protected cells, other changes and an independently verified completion. Rank by disruption and quality with an explicit scope and budget. Require approval and provide undo. Test locked crossings, limited budgets, cancellation and stale proposals. On-demand is the default, with an independent automatic offer when ordinary search stalls.

## 0.4.2 · fill optimization

Keep the current feasibility search and Standard behavior. Quick Fill stops at the first verified completion. Balanced and Best Quality publish that witness immediately, then retain the best verified result under an explicit bounded objective. Add local improvement on request with warm starts, bounded neighborhoods, controlled restarts and candidate ordering. Preserve fixed answers and guard clues attached to changed answers. Benchmark rebus-aware optimization, cancellation, time budgets and responsiveness.

## 0.5.0 · theme-based grid workshop

Start with symmetrical variations of known patterns, then generate original patterns around physical theme lengths, rebuses, rotational pairs and revealer position. Prune disconnected, unchecked, short-entry and unsuitable word-count structures early. Assess block distribution, publisher limits and editorial quality separately from geometry. Run the existing deterministic filler and independently verify actual completions before ranking layouts as fillable. Offer an explicitly initiated workshop, progress, cancellation, budgets and truthful unresolved results.

## Measurements and settings across releases

Use global defaults and optional per-puzzle overrides for fill mode, editorial scoring, personal preferences, repairs, automatic offers, theme protection and search budgets. Start with Standard, optional searches off. Keep grid generation and neighborhood improvement explicit. Exercise both sizes with blank, constrained, rebus, previous-witness, impossible and unresolved cases. Compare identical fixtures/seeds, wall budgets and device class, report sample size, median/p95, completion rate, time to first witness, edit cancellation, peak memory, CPU and UI frame latency. Gate correctness on zero invalid/stale witnesses, lost authored state or unexpected eligibility changes. Investigate a reproducible latency or memory increase above 20% or a drop in completion on the fixed seeds before promoting a solver change. Measure repair and generator success separately. Calibrate performance tolerances from repeat runs on like hardware before relying on them as release thresholds.
