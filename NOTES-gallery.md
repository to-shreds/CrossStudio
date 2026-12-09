# NOTES: GALLERY helper (wt/gallery)

Start: Wed Dec 9 13:37:00 UTC 2026 (`date -u`). Base commit e07e80e.

Assignment: `wip-1.1/briefs/10-gallery.md` (audit tool, compact audit output, `LayoutAudit.java`, gallery marks and default view, starter loading, tests, a pilot).

## Status

- [x] Reading (briefs, plan sections 2 and 4, API, evidence, bench tools, picker, filter, MainActivity methods)
- [x] `engine/tools/gallery-audit.mjs` (runs, 12 tests pass)
- [x] `engine/tests/gallery-audit.test.mjs` (12 tests)
- [ ] Compact output `fixtures/layout-audit.json` (format done and tested; the file itself waits for the pilot)
- [ ] `LayoutAudit.java` and `tests/LayoutAuditTest.java`
- [ ] Gallery (`LayoutPicker.java`, `LayoutFilter.java`, `showLayouts`, `fromTemplate`)
- [ ] `tooling/prepare_assets.py` line
- [ ] Pilot (12 daily, 4 Sunday, Curated, `--clock cpu`): started 14:08 UTC, two shards in the background
- [ ] Full host check

## Decisions

1. The judging code is the evaluator's own, not a copy. `engine/tools/bench-evaluate.mjs` ran its command line on import and kept its functions on module state, so I wrapped the functions in an exported `createEvaluator({source,data,banned})` and put the command line under an "is this the program" test. 14 lines added, 3 removed; no function body changed or re-indented. Checked: its output on the committed interim sample is byte-identical before and after (see Measurements).
2. Every search runs in a fresh engine from an empty grid, like `bench.mjs` and `catalog-fill.mjs`. The dictionary is loaded with the search's own profile so the word list is built once. Cost: about 4 s of CPU per search before the search starts (see Measurements). Reusing one engine per profile would remove most of it, but then a resumed run is no longer the same computation as an uninterrupted one; not done.
3. The search request is the benchmark's: `"solver":2`, Advanced scoring, pangram and duplication `require`, rare letters JKQVXZ target 2, default exclusions, intensity and allowance as declared.
4. Best fill: meets both requirements, then fewest weak answers (quality below 35, the evaluator's threshold), then highest mean quality, as the brief says. Ties after that: fewer missing letters, fewer strict repeats, then the rows as text (only to make the choice reproducible).
5. All seeds run by default. `--stop-when-qualified` skips a layout's remaining seeds once a fill meets both requirements. A confirmed proof always skips the remaining seeds (a proof does not depend on the seed).
6. `impossible` needs both the engine's proof and the evaluator's `checkImpossible` saying `confirmed`. `refuted` and a rejected fill are listed as problems and end the run with exit code 2; `unconfirmed` is listed and the state stays `unfilled`.
7. Two levels, kept apart. The records hold, per layout and profile, the state from that profile's own cold searches only. The compact file for the app is about what the app can show: a profile is `q` or `f` when any checked fill valid for that profile exists (found under another profile, or the catalog's own reference fill, which is judged the same way), each fill tagged with where it came from (`from`), so a starter is never counted as a cold solve. `impossible` is never inferred across profiles.
8. The compact file has an entry for every catalog layout, also the ones not searched (state `-`, or `q`/`f` from the catalog's reference fill). The app falls back to catalog evidence only when an entry is missing or stale.
9. Staleness. In the app: a per-layout geometry fingerprint (FNV-1a 32 bit over the rows joined by `/`, eight hex digits; `LayoutAudit.fingerprint` computes the same). On the host: `--verify` compares the engine, data and catalog hashes and judges every starter again; exit code 1 when stale.
10. Broader profile (minimum score 40) is not audited (the brief names three profiles). In the app it uses the Clean column for fills (a fill valid for Clean is valid for Broader); `u`, `i` and `-` become "not checked" because Broader has more words.
11. A layout with demonstration letters (`manualRows`, one layout: `sunday-manual-practice`): its state is about the blocks alone, like every other layout; the best fill that agrees with the letters is kept as well, and the app offers only a starter that agrees with them.
12. The recorded hash of `data/default-exclusions.txt` is the file's own SHA-256 (so `sha256sum` matches), not a hash of the parsed list.

## Measurements

Host Node/V8 on a shared machine (four cores, load average 3 to 13 while I worked). Never a phone measurement.

- Evaluator edit, before and after (same committed inputs, `--fills --out`), compared with `cmp`:
  `node engine/tools/bench-evaluate.mjs --fills --out X.json tests/evidence/1.1/interim/sample54-curated-quick-*.json > X.txt`: identical (.json and .txt).
- First real run of the tool:
  `node engine/tools/gallery-audit.mjs --ids open-15-4 --profiles curated --seeds 1 --budget15 8000 --clock cpu --out /tmp/gallery-scratch/try.json`
  qualified, first fill 213 ms, search 1747 ms (engine CPU clock), whole search call 5874 ms wall and 5947 ms CPU, peak 502 MB. So about 4.1 s per search is engine start and data loading.
- `node --test --test-isolation=none engine/tests/gallery-audit.test.mjs`: 12 pass, 0 fail (about 11 s).

## Edits outside my own files

- `engine/tools/bench-evaluate.mjs`: see decision 1.

## Open questions

(none yet)
