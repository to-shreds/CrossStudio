# NOTES: GALLERY helper (wt/gallery)

Start: Wed Dec 9 13:37:00 UTC 2026 (`date -u`). Base commit e07e80e.

Assignment: `wip-1.1/briefs/10-gallery.md` (audit tool, compact audit output, `LayoutAudit.java`, gallery marks and default view, starter loading, tests, a pilot).

## Status

- [x] Reading (briefs, plan sections 2 and 4, API, evidence, bench tools, picker, filter, MainActivity methods)
- [x] `engine/tools/gallery-audit.mjs`
- [x] `engine/tests/gallery-audit.test.mjs` (14 tests)
- [x] Compact output format and `fixtures/layout-audit.json` (the pilot export, marked `"pilot": true`)
- [x] `LayoutAudit.java` and `tests/LayoutAuditTest.java`
- [x] Gallery (`LayoutPicker.java`, `LayoutFilter.java`, `showLayouts`, `fromTemplate`)
- [x] `tooling/prepare_assets.py` line
- [x] Pilot (12 daily, 4 Sunday, Curated, `--clock cpu`), records in `tests/evidence/1.1/gallery-pilot/`
- [x] Full host check: passed on b562e16, the last commit that changes code (and before that on 7f1a302 and 129b5c1; details at the end of Measurements). Later commits change only this file.

Not done, on purpose: the full audit of 288 layouts in three profiles (the coordinator runs it after the engine is frozen; commands below). Not possible here: seeing any screen.

## What is where

- `engine/tools/gallery-audit.mjs`: the tool. Modes: run (`--out`), `--summary`, `--export` (the compact file), `--verify` (is a compact file stale). Header comment has the usage.
- `engine/tests/gallery-audit.test.mjs`: 14 tests, synthetic word lists, counted clock.
- `tests/evidence/1.1/gallery-pilot/`: `pilot-curated-quick-0.json`, `pilot-curated-quick-1.json` (records), `pilot-summary.txt` (commands and result).
- `fixtures/layout-audit.json`: the compact file, here the pilot's (35,967 bytes).
- `android/.../LayoutAudit.java`: reader, no views. `LayoutFilter.java`: `showAll`, `list()`, `Listing`, `listedByDefault`, `tier`, `countLine`. `LayoutPicker.java`: marks, count row, Show all.
- `tests/LayoutAuditTest.java`: registered in `tests/run_java.py`.

## Decisions

1. The judging code is the evaluator's own, not a copy. `engine/tools/bench-evaluate.mjs` ran its command line on import and kept its functions on module state, so I wrapped the functions in an exported `createEvaluator({source,data,banned})` and put the command line under an "is this the program" test. No function body changed or was re-indented. Its output is byte-identical before and after on four inputs (see Measurements).
2. Every search runs in a fresh engine from an empty grid, like `bench.mjs` and `catalog-fill.mjs`. The dictionary is loaded with the search's own profile so the word list is built once. Cost: about 5 s of CPU per search before the search starts. Reusing one engine per profile would remove most of it, but then a resumed run is no longer the same computation as an uninterrupted one; not done.
3. The search request is the benchmark's: `"solver":2`, Advanced scoring, pangram and duplication `require`, rare letters JKQVXZ target 2, default exclusions, intensity and allowance as declared.
4. Best fill: meets both requirements, then fewest weak answers (quality below 35, the evaluator's threshold), then highest mean quality, as the brief says. Ties after that: fewer missing letters, fewer strict repeats, then the rows as text (only to make the choice reproducible).
5. All seeds run by default. `--stop-when-qualified` skips a layout's remaining seeds once a fill meets both requirements. A confirmed proof always skips the remaining seeds.
6. `impossible` needs both the engine's proof and the evaluator's `checkImpossible` saying `confirmed`. `refuted` and a rejected fill are problems and end the run with exit code 2; `unconfirmed` is listed and the state stays `unfilled`. A request the engine refuses is recorded (`engine_refused`) and the run goes on.
7. Two levels, kept apart. The records hold, per layout and profile, the state from that profile's own cold searches only. The compact file for the app is about what the app can show: a profile is `q` or `f` when any checked fill valid for that profile exists (found under another profile, or the catalog's own reference fill, judged the same way), each fill tagged with where it came from (`from`), so a starter is never counted as a cold solve. `impossible` is never inferred across profiles.
8. The compact file has an entry for every catalog layout, also the ones not searched (state `-`, or `q`/`f` from the catalog's reference fill). The app falls back to catalog evidence only when an entry is missing or stale.
9. "Starter rows with the narrowest profile they are valid for": each fill lists every audited profile it is valid for (`valid`), because Familiar is not strictly inside Curated (the removal list), so one "narrowest profile" would be wrong for some fills. One fill serves every profile it is valid for: profiles are taken from Familiar to Clean, and a wider profile gets a fill of its own only when that fill meets a requirement the shared one misses.
10. Staleness. In the app: a per-layout geometry fingerprint (FNV-1a 32 bit over the rows joined by `/`, eight hex digits; `LayoutAudit.fingerprint` computes the same), every fill is checked against the layout's blocks, the missing letters are counted from the rows and not read from the file, and a state without its fill is not trusted. On the host: `--verify` compares the engine, data and catalog hashes and judges every starter again; exit code 1 when stale.
11. Broader (minimum score 40) is not audited (the brief names three profiles). In the app it uses Clean's fills (a fill valid for Clean is valid for Broader); `u`, `i` and `-` under Clean become "not tested" for Broader.
12. A layout with demonstration letters (`manualRows`, one layout: `sunday-manual-practice`): its state is about the blocks alone; the best fill that agrees with the letters is kept as well, and the app offers only a starter that agrees with them.
13. The recorded hash of `data/default-exclusions.txt` is the file's own SHA-256 (so `sha256sum` matches).
14. Gallery wording. Marks: `✓ All 26 letters · no repeats`, `✓ Fills · no J Q · 1 repeat`, `? No fill found`, `? Not tested`, `× No fill exists`, and `✓ Starter fill` for the catalog fallback; each has a spoken description and a color. The check mark and the cross (U+00D7, as in "15 × 15") are characters the app already draws; I first used U+2715 for the cross and changed it because no device was at hand to confirm that it has a glyph everywhere. Count line: `97 layouts · 15 × 15 · 65 hidden · Familiar list · sorted by recommended` (the real line for the pilot file; it still begins "N layouts · 15 × 15", and `tooling/android_smoke.py` reads both " layouts · " and "layouts · 21 × 21" from it). The line is built by `LayoutFilter.countLine`, so the host tests pin it. Button: `Show all` / `Verified only`.
15. Show all is saved with the filters and survives "Reset filters" (it is a choice of view, like the size, not a filter).
16. The 1.0 checkbox "Only layouts with a checked starter fill" stays (an existing filter, and the device smoke script clicks it). In the audit-aware list it keeps layouts with a checked fill for the active profile.
17. I removed the two explanatory paragraphs of the filter panel (interface rule: no explanatory paragraphs). The "Theme slots" hint moved into that field's content description.
18. Fallback when the audit has nothing current for a layout: a catalog starter counts as "fills" and is marked `✓ Starter fill`; otherwise "not tested". The catalog's reference rows are always the last-resort warm start, as in 1.0.
19. `--export` without `--pilot` refuses records that do not cover every layout under all three profiles, and refuses a file of 500 KB or more.
20. `LayoutPicker` has one constructor, with the audit and the profile. I did not keep the old four-argument one: a caller that forgot the audit would silently show the fallback view.
21. Order. "Verified first, both requirements before that" is the order of the default sort (Recommended) and the tie-break of Favorites first. A sort the user picks by name (fewest words, most black squares and so on) keeps its own order within what is shown, because the brief says the existing sorts keep working. "Fastest host fill" still orders by the catalog's 1.0 host times (`fillEvidence`); the compact file carries no times. Whether that sort should stay, be renamed or get times from the full audit is the coordinator's call.
22. A card's fill line is now the mark alone. The 1.0 sentence about the host test (`LayoutFilter.fillLabel`) is no longer shown on the card; the method stays because `OnePointZeroTest` checks it.

## Measurements

Host Node/V8 24.22.3 on a shared four-core machine (load average 3 to 23 while I worked). Never a phone measurement. Every number below came from a command run in this session.

- Evaluator edit, output before and after, compared with `cmp` (.json and .txt each time), command `node engine/tools/bench-evaluate.mjs --fills --out X.json <inputs> > X.txt`:
  - `tests/evidence/1.1/interim/sample54-curated-quick-*.json`: identical (checked on the first and on the final version of the edit).
  - `tests/evidence/1.1/interim/sample54-familiar-quick-*.json`: identical (first version of the edit; the final version differs only in how it decides that it is the program).
  - `tests/evidence/1.1/interim/sample54-clean-quick-*.json`: identical (final version).
  - `tests/evidence/1.1/baseline/base-default-familiar-0.json` (the 1.0 engine; includes six "impossible" reports, five confirmed): identical (final version).
- First real run: `node engine/tools/gallery-audit.mjs --ids open-15-4 --profiles curated --seeds 1 --budget15 8000 --clock cpu --out /tmp/gallery-scratch/try.json`: qualified, first fill 213 ms, search 1747 ms (engine CPU clock), whole search call 5874 ms wall and 5947 ms CPU, peak 502 MB.
- `node --test --test-isolation=none engine/tests/gallery-audit.test.mjs`: 14 pass, 0 fail (about 11 s).
- `python3 tests/run_java.py`: every suite passes; `PASS LayoutAuditTest: 118463 assertions`, `PASS OnePointZeroTest: 6960 assertions` (that file is untouched).
- Mutation run of `LayoutAuditTest` (17 wrong edits to `LayoutAudit.java` and `LayoutFilter.java`, one at a time, on copies of the sources; script kept outside the repository): 16 failed the suite at first; the 17th (letters accepted where a layout has blocks) passed, so I added that case; then 17 of 17 fail the suite.
- Time limit and resume through the real command line (two layouts, `--budget15 2000`): `--minutes 0.01` stopped with 0 of 2, `--minutes 0.6` stopped with 1 of 2, the next run searched only the second layout, a further run searched nothing; without `--resume` the existing file is refused; another allowance is refused.
- Pilot (commands in `tests/evidence/1.1/gallery-pilot/pilot-summary.txt`; Curated, Quick, 15 s and 40 s, seeds 1 and 2, CPU clock):
  - 15 x 15: 12 layouts: 10 qualified, 2 filled (each misses letters), 0 unfilled, 0 impossible. 24 searches, median first fill 296 ms, median search 3125 ms. With seed 1 alone: 9 qualified, 3 filled.
  - 21 x 21: 4 layouts: 2 qualified, 1 filled, 1 unfilled, 0 impossible. 8 searches. With seed 1 alone: 2 qualified, 2 unfilled.
  - No problem listed: no rejected fill, no refuted or unconfirmed proof, no engine report that differs from the judgment.
  - CPU per whole search call (engine start and data loading included): 15 x 15 mean 11.2 s (6.3 s search, 4.9 s start); a qualified search 8.0 s, one that did not qualify about 20 s. 21 x 21 mean 26.3 s (21.4 s search, 5.0 s start); qualified 7.7 s, not qualified about 45 s. Wall time was 3.2 times the CPU time at 15 x 15 because the machine was busy.
  - Peak memory of one process: 944 MB.
- Compact file from the pilot: 35,967 bytes, 288 layouts, 122 starter fills (107 are the catalog's own, referenced and not copied). States: Familiar 26 q, 81 f, 181 not tested; Curated 25 q, 47 f, 1 u, 215 not tested; Clean 38 q, 76 f, 174 not tested. `--verify` says it matches the engine, the data and the catalog and that every starter still holds. A fill with rows costs 369 bytes (15 x 15) or 602 bytes (21 x 21); so the full audit's file is about 148 KB with one stored fill per layout, 281 KB with two, 413 KB if every layout needed three different fills.
- The starter on the app's two request paths, measured with the engine in Node (scripts kept outside the repository):
  - 1.0 path, as this branch sends it (`warmSolution`, no `"solver":2`): `open-15-2` with its audit starter: the fill is in the reply to `start` (32 ms), equal to the starter, and stays (185 of 185 squares).
  - `"solver":2` in this branch's engine, starter as `warmSolution` or `hints`: not kept. First fill after 0.4 to 1.2 s, final fill shares about 20 of 185 squares with the starter. The 1.1 search uses a hint only when the hinted word happens to be among the words it samples.
  - `"solver":2` with FOUNDATION's `settle` (their bundle read from `/home/user/wt/locks/engine/dist/crossword-engine.js`, SHA-256 beginning db48b85b, a branch still changing; starter as `hints` with `"settle":true`, which is what their `FillFlow.background` sends): in the reply to `start` (9 to 12 ms), equal to the starter, for `open-15-2`, `themeless-15-017` (a starter that misses letters) and `original-21-4`. With one word of the starter excluded (SENSEI) the starter is not kept and the final fill does not contain the word.
- The reader against the tool, on the packaged file (a scratch Java program outside the repository, then made part of `LayoutAuditTest.shipped`): the states `LayoutAudit.verdict` gives for all 288 layouts are exactly the tool's `counts` (Familiar 26 qualified, 81 filled, 181 not tested; Curated 25, 47, 1 unfilled, 215; Clean 38, 76, 174; Broader as Clean). Starters offered: Familiar 107, Curated 114, Clean 114, Broader 114 (the catalog's reference fill is the last resort, as in 1.0). The new assertion fails on two doctored copies of the file (a wrong count in the header; a stored fill that no longer fits its layout) and passes on an untouched copy. `python3 tests/run_java.py` after the change: every suite passes, `PASS LayoutAuditTest: 118483 assertions`.
- The full-run commands below, tried exactly as written but with `--minutes 0.001` and the output in `/tmp`: each shard starts, reports "0 of 864 searches done" and stops; run again with `--resume` it says the same; `--summary` of the two files reports 0 of 1728 searches (INCOMPLETE); `--export` of them is refused ("These records do not cover every layout under every profile.").
- Host check, first run (`bash tooling/cloud_session.sh check` on commit 7f1a302, 14:47 to 15:10 UTC, load average 17 to 22): exit code 0, "Session host checks passed." Engine tests: 93 tests, 93 pass, 0 fail (the 14 tests of the tool are numbers 47 to 60); every Java suite passes (`PASS LayoutAuditTest: 118463 assertions`, `PASS OnePointZeroTest: 6960 assertions`); export checks pass (75, 4 PUZ exports, 10 imports); the six Javet harnesses pass; the benchmarks and the frozen 0.3.0 traces pass (46 cases, 39 verified fills, no failures). The phase-two benchmark lists one unresolved case (21 x 21 rebus, cold, still searching at its 20 s limit); the committed baseline `tests/evidence/0.3.0/baseline/phase2-independent.json` lists the same case, so it is not new. The check left no tracked file changed; the engine bundle is still 12f77f74.
- After the first check: `python3 tooling/prepare_assets.py` copies the new asset (byte-identical to `fixtures/layout-audit.json`; the generated, git-ignored assets folder was removed again). The two asset lines of `MainActivity.onCreate`, run in a scratch Java program with files in place of the AssetManager: 288 layouts, 288 audit entries, pilot true, 72 layouts verified under Curated, 114 starters; with the audit file missing: an empty audit, and the 107 catalog starters are the fallback.
- Real count lines with the pilot file (scratch Java program over the packaged catalog and audit): default view Familiar 97 daily (65 hidden) and 10 Sunday (116 hidden); Curated 65 (97 hidden) and 7 (119 hidden); Clean and Broader 102 (60 hidden) and 12 (114 hidden); Show all 162 and 126 with 0 hidden; the starter filter under Show all gives the default view's numbers. Without an audit file every profile shows 97 and 10 (the catalog's starters).
- Host check, second run (`bash tooling/cloud_session.sh check` on commit 129b5c1; 15:20 to 15:42 UTC, load average 15 to 23, output in `/tmp/gallery-scratch/check2.log`): exit code 0, "Session host checks passed." Engine tests: 93 tests, 93 pass, 0 fail; every Java suite passes (`PASS LayoutAuditTest: 118483 assertions`, `PASS OnePointZeroTest: 6960 assertions`); export checks, the six Javet harnesses, the benchmarks and the frozen traces pass as in the first run (46 cases, 39 verified fills, no failures; the same one unresolved 21 x 21 rebus case). No tracked file changed; the bundle is still 12f77f74; `--verify fixtures/layout-audit.json` afterwards: matches the engine, the data and the catalog, and every starter still holds.
- After the second check I read `tooling/android_smoke.py` again and found that its line 660 looks for "layouts · 21 × 21", which my count line had split ("N layouts · M hidden · 21 × 21"). I moved the hidden count behind the size, moved the line into `LayoutFilter.countLine` with four assertions in `LayoutAuditTest`, and made the Show all button 44 dp high like its neighbours. `python3 tests/run_java.py`: every suite passes, `PASS LayoutAuditTest: 118487 assertions`.
- Host check, third run (`bash tooling/cloud_session.sh check` on commit b562e16, the last commit that changes code; 15:47 to 16:05 UTC, load average about 10, output in `/tmp/gallery-scratch/check3.log`): exit code 0, "Session host checks passed." Engine tests: 93 tests, 93 pass, 0 fail; every Java suite passes (`PASS LayoutAuditTest: 118487 assertions`, `PASS OnePointZeroTest: 6960 assertions`); export checks, the six Javet harnesses, the benchmarks and the frozen traces pass (46 cases, 39 verified fills, no failures; the same one unresolved 21 x 21 rebus case). No tracked file changed; the bundle is still 12f77f74. Commits after b562e16 change only this notes file.

## The full run (for the coordinator, after the engine and the classifier are frozen)

From the repository root, with Node 24.22.3 on the path. The same two commands serve every chunk: run them again until both logs end with "complete". With `--minutes 20` a chunk ends after the search that is running when the 20 minutes are up; the longest search call of the pilot took 106 s of wall time (45 s of CPU) on a busy machine, so a chunk ends within about 22 minutes.

```
node engine/build.mjs
mkdir -p tests/evidence/1.1/gallery-audit
for k in 0 1; do
  nohup node engine/tools/gallery-audit.mjs --profiles familiar,curated,clean --seeds 1,2 --stop-when-qualified \
    --intensity quick --budget15 15000 --budget21 40000 --clock cpu --shard $k/2 --minutes 20 --resume \
    --out tests/evidence/1.1/gallery-audit/audit-$k.json >> tests/evidence/1.1/gallery-audit/audit-$k.log 2>&1 &
done
# later: the last line of each log says "Stopped at the time limit with N of M searches done" or "complete"
tail -n 1 tests/evidence/1.1/gallery-audit/audit-0.log tests/evidence/1.1/gallery-audit/audit-1.log
```

When both are complete:

```
node engine/tools/gallery-audit.mjs --summary tests/evidence/1.1/gallery-audit/audit-0.json tests/evidence/1.1/gallery-audit/audit-1.json
node engine/tools/gallery-audit.mjs --export fixtures/layout-audit.json tests/evidence/1.1/gallery-audit/audit-0.json tests/evidence/1.1/gallery-audit/audit-1.json
node engine/tools/gallery-audit.mjs --verify fixtures/layout-audit.json
python3 tests/run_java.py
```

Estimate, from the pilot's Curated rates applied to all three profiles (Familiar and Clean were not piloted, so this is an extrapolation):

- One seed: 486 daily searches at 11.2 s and 378 Sunday searches at 26.3 s: about 4.3 CPU-hours.
- Seeds 1 and 2 with `--stop-when-qualified` (the command above; at most 1728 searches, 864 per shard): about 7.3 CPU-hours (every first search, and a second one where the first did not qualify: 25% of the pilot's daily layouts, 50% of its Sunday layouts).
- Seeds 1 and 2 for every layout: about 8.5 CPU-hours.
- Ceiling for one seed if no search qualified (20.6 s and 45.0 s per search): about 7.5 CPU-hours.

On two cores with nothing else running that is about 2.2 hours (one seed), 3.7 hours (the command above) or 4.3 hours of wall time, so about 7, 11 or 13 chunks with `--minutes 20` (a chunk ends after the search that is running when the 20 minutes are up, so well inside 25 minutes). On a machine as busy as today's, wall time was up to 3.2 times the CPU time; each chunk still ends on time and there are more of them. Two processes need about 2 GB.

Leaving out `--stop-when-qualified` gives a second chance at a better starter for layouts that already qualify. A change of engine, data, catalog, allowance, intensity or clock is refused by `--resume`: start new files.

## Edits outside my own files

- `engine/tools/bench-evaluate.mjs`: decision 1 (17 lines added, 3 removed).
- `tests/run_java.py`: `'LayoutAuditTest'` added to the `tests` list.
- `MainActivity.java`: the field `layoutAudit` and the line that loads `layout-audit.json` next to the catalog line; `showLayouts` (the `LayoutPicker` call); `fromTemplate` (the starter). Nothing else.
- `tooling/prepare_assets.py`: the one line the brief names.
- Not touched: `Puzzle.java`, `EngineController.java`, `ThemePlannerView.java`, engine sources, `fixtures/layout-catalog.json`, `tooling/verify_apk.py`, `tooling/apk-validation.json`, `tooling/android_smoke.py`, `HANDOFF.md`, `wip-1.1/`, ProjectStatus.

## For the coordinator and other helpers

1. FOUNDATION (profile names). This branch has no Curated setting, so `showLayouts` and `fromTemplate` call `LayoutAudit.profile(puzzle.familiarOnly, puzzle.minScore)`. After the merge both calls must become `puzzle.profile()` (in `fromTemplate`: `active.profile()`); the names are the same four strings. Without that change a Curated puzzle is read as Familiar.
2. FOUNDATION (starter). The starter travels only as `Puzzle.warmSolution`. `openNewPuzzle` must keep copying the vocabulary settings to the new puzzle and the first background request must carry `warmSolution` as `hints` with `settle` (their `FillFlow.background` does this today). Without `settle` the 1.1 search does not keep a starter (measured above).
3. Engine and classifier. Any change makes the pilot file stale; `--verify` shows it. The full run comes after the freeze. Nothing in the host check runs `--verify` (on purpose: it would fail on every engine change until the audit is redone), so the release steps need `node engine/tools/gallery-audit.mjs --verify fixtures/layout-audit.json` once the engine is final. In the app a stale starter is not trusted blindly (the engine validates it again and replaces one that no longer holds), but a stale mark on a card stays wrong until the audit is redone.
4. HARNESS and anyone who constructs `LayoutPicker`: the constructor is now `LayoutPicker(Context, JSONArray catalog, LayoutAudit audit, String profile, int initialSize, Host host)`.
5. `tooling/android_smoke.py` (device, not run here; line numbers as of e07e80e). The gallery now opens on verified layouts (with the pilot file under Familiar: 97 of 162 daily and 10 of 126 Sunday layouts), so `one_point_zero_screens` fails at `assert total21>=100` (line 688) until one step is added: `click("Show all")` after `click("21 × 21")` on line 687. With that the rest of the flow should hold as written: line 660 still finds "layouts · 21 × 21", `layout_count()` still reads "N layouts", Show all survives "Reset filters" (line 693), `total15` is 162, and the starter checkbox narrows the list to 97. One more thing after the full audit: if every daily layout then has a checked fill under Familiar, `assert 0<starters<total15` (line 696) needs `<=`. None of this was run on a device.
6. `tooling/verify_apk.py` and `tooling/apk-validation.json`: the new asset `layout-audit.json` is not pinned; the coordinator pins the final file. As I read `verify_apk.py` (not run: no APK here), it compares every prepared asset with the APK byte for byte and checks its pinned list by name, so an asset that is not pinned yet does not fail it.
7. `ThemePlannerView` (not edited). To prefer verified layouts it needs the `LayoutAudit` and the active profile (two constructor arguments, as `LayoutPicker` now has), should send the preset layouts in the order of `LayoutFilter.tier(audit.verdict(t, profile).state)` (verified first, proved impossible last or left out), and should pass `audit.starter(t, profile)` as `warmSolution` where it now passes `referenceSolutionRows`.
8. Texts that describe the old gallery: the "LAYOUTS." paragraph of the in-app help in `MainActivity.java`, `docs/QUICK-START.md` ("A card says whether it includes a checked starter fill; 107 layouts do"), `README.md` (the "288 layouts" bullet, "107 include checked starter fills"), and `engine/API.md` has no section on `layout-audit.json` yet.
9. Size of the final file. None of the pilot's 15 Curated fills is valid for Familiar (each uses words outside the Familiar list), so expect the full audit to store about two fills for most layouts (one for Familiar, one for Curated and Clean): about 280 KB. `--export` prints the size and refuses 500 KB or more.

## The compact file, for whoever documents it

```
{"format":"crossstudio-layout-audit","version":1,"pilot":true (only for a pilot),"generated":"2026-12-09",
 "tool":..., "engineSha256":..., "catalogSha256":..., "inputs":{"data/<file>":sha256},
 "search":{intensity, budgetMs, clock, seeds, profiles, layouts, complete, ...},
 "profiles":["familiar","curated","clean"], "counts":{...}, "starters":n, "startersFromCatalog":n,
 "layouts":{"<id>":{"g":"<fingerprint>","s":"<one letter per profile>","fills":[
    {"valid":["curated","clean"],"from":"curated@2","rows":[...],"qualifies":true,"weak":0,"quality":73.4},
    {"valid":["familiar","clean"],"from":"catalog","catalog":true,"missing":"JV","repeats":2,"weak":1,"quality":65.7}]}}}
```

`s`: q qualified, f filled, u unfilled, i impossible, - no information. Fills are ordered best first; the first one valid for a profile is that profile's fill. `catalog:true` means the rows are the catalog's `referenceSolutionRows`.

## Open questions

- Seeds and intensity of the full run are the coordinator's choice; the commands above are my suggestion.
- The pilot file is what a build from this branch packages: the gallery then opens on 107 layouts under Familiar (the catalog's own starters), 72 under Curated and 114 under Clean, and everything else is under Show all. That is the pilot's state, not the audit's.
