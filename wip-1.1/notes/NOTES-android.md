# NOTES-android (wave 3, ANDROID helper)

Start: Wed Dec  9 20:13:35 UTC 2026 (`date -u`).
Brief: `wip-1.1/briefs/33-android.md`. Worktree `/home/user/wt/android`, branch `wt/android`, base d186265.

## Status

- [x] 1. Version 1.1.0 / 7 (stage 1 commit)
- [x] 2. Previous release = 1.0.0 (check_android.py, release.yml; verify.yml had no 0.4.1 reference)
- [x] 3. android_smoke.py: seed 1.0.0, upgrade, check 1.1, 1.1 tour (written and checked on the host; never run on a device)
- [x] 4. APK pins + recompute command (`python3 tooling/verify_apk.py --repin`)
- [x] 5. Source package (REQUIRED_FILES extended, wip-1.1 excluded by name)
- [x] 6. Release notes path and other version-named reads (listed below; no change needed)

## Log


### Stage 1 (version, previous release, workflows, pins, package)

- `gh api repos/to-shreds/CrossStudio/releases/tags/v1.0.0` (read-only REST): tag v1.0.0, target
  c979d6e41ad8bcce90463374fcb361b77c16d8f5, not draft, not prerelease; asset `Crossword-Studio-1.0.0.apk`,
  54938049 bytes, digest sha256:6c6966dc14bf059597bc9f6485d87a686177a26609a5a922191b9bd5cb57ba86.
  `gh api repos/to-shreds/CrossStudio/git/ref/tags/v1.0.0`: object type commit, sha c979d6e4... Both match the brief.
- `AndroidManifest.xml`: versionCode 7, versionName 1.1.0.
- `check_android.py`: PREVIOUS_RELEASE = c979d6e (v1.0.0); outputs `previous-1.0.0-signed.apk`, `previous-1.0.0-qa.apk`.
  Rehearsed the parts that need no Android tools: `git archive c979d6e` extracted, `node v100/engine/build.mjs`
  ("Built 179132 bytes"), `python3 v100/tooling/prepare_assets.py` (15 assets), manifest says 1.0.0 / 6.
- `release.yml`: signed-upgrade step name says 1.0.0; candidate downloads `Crossword-Studio-1.0.0.apk` from
  v1.0.0 and checks SHA-256 6c6966dc...ba86; new `if: failure()` uploads in release-tests
  (`release-tests-failure-<run>-<attempt>`) and candidate (`candidate-failure-<run>-<attempt>`: device-check
  json, xml, png, qa-*.txt, emulator.log; no dist, no signing files; the signing removal step runs before it);
  signed-upgrade also uploads `qa-steps.txt`, `screen-*.png`, `emulator.log`. Every pinned action SHA unchanged.
- APK pins: every 1.0 pin still matches its file and v1.0.0 (checked with a script: wordlist, familiar tokens and
  exceptions, default exclusions, templates, catalog, quality tokens, phrase lemmas, score corrections).
  New `inputs1_1` (curated-rules.txt, licenses/CURATED_NOTICE.md, layout-audit.json) and `repeatRules1_1`
  (data/repeat-rules.txt, embedded by engine/build.mjs as REPEAT_RULES_TEXT in crossword-engine.js; verify_apk
  checks the bundle carries `const REPEAT_RULES_TEXT=<JSON of the file>;`, tested against the built bundle: True).
  `python3 tooling/verify_apk.py --repin`: recomputes only the 1.1 pins, refuses when a frozen earlier pin no
  longer matches its file. Run here: `changed: []`, 9 frozen pins checked; with one byte appended to
  fixtures/layout-audit.json it reported that one pin (then restored); with one byte appended to data/wordlist.txt
  it failed "Frozen earlier pins no longer match their files" (then restored).
- Synthetic APK test (`build/scratch/apktest/fake_apk_check.py`, aapt2 and zipalign stubbed, not committed):
  good APK passes with 13 frozen inputs; the audit replaced in the build input without repin is caught
  ("Pinned input differs from its reviewed version: assets/layout-audit.json"); missing CURATED_NOTICE.md is
  caught (KeyError from the existing build-input loop, which fails the run).
- `package_source.py`: REQUIRED_FILES adds data/curated-rules.txt, data/CURATED_NOTICE.md, fixtures/layout-audit.json,
  data/repeat-rules.txt, tooling/apk-validation.json; `wip-1.1` added to EXCLUDED_PARTS. The tree allowlist already
  took every 1.1 file. `python3 tooling/package_source.py --dry-run --list`: 580 files; every tracked file is in it
  except CLAUDE.md, wip-1.1/ (115 files) and four binary 0.3.0 evidence files (png, log, tar.gz), as before.
  fixtures/bench-1.1/*, tooling/ui_host/*, fixtures/quality-1.1, live-repeats, repeats-1.1, lock-migration fixtures: in.
  `python3 tooling/package_source.py`: wrote and verified dist/Crossword-Studio-1.1.0-source.zip, 580 files,
  5102887 bytes, sha256 78c82f82e8eb8fecb70529993b604727485c71a1380e6d222e3d0ee420d0080d (local, not a deliverable).

### Stage 2 (device check, commits bae3f7c, a7a6f4d and the follow-up)

`tooling/android_smoke.py` rewritten. Order on the device (both modes unless marked QA):

1. Install 1.0.0 (QA: test build from v1.0.0 source; production: the published APK) and seed it through its own
   screens: first fill; rename UpgradeMarker; Keep entire suggested fill ("Keep fill" or "Keep anyway"); Protected
   answers: uncheck 1 Across and 1 Down, Save, then check 1 Across again, Save (entryLocks one true, one false); the
   2 Down answer of the kept fill becomes a theme answer in the Theme workshop; a clue on 1 Across, then rebus OWL and
   a circle in square 0 (the clue becomes a stale draft); Settings: Always Standard here, Clean source list, global
   Pangram Prefer; a pinned checkpoint; global rating ZEBRA Preferred; export and check. Second project from the
   gallery: fill, rename SecondMarker, leave the checked answer out from the Words list, type Q, lock the partly
   typed answer; export and check. QA: navigation timing.
2. Install 1.1.0 over it. Saved puzzles lists both; each project is exported through the picker and compared with
   its 1.0 export: every authoring field, clue text and answer, no `profile`, lockModel 1, and entryLocks,
   lockTokens and themePlacements equal to the documented rule restated in `migrated()` (D7). Word ratings: "This
   puzzle only: 1 left out", ZEBRA Preferred, the first default exclusion Excluded. Settings: Standard, Clean,
   Prefer. The pinned checkpoint. A letter typed in an unlocked square (Entry › until the square is in no locked
   answer) gives an enabled Undo; Undo, force-stop, relaunch: letters and locks unchanged.
3. QA only (run-as): history off keeps autosave; IPUZ export asks to review the stale clue; project export and a
   real content-URI import keep cells, circles, clues, theme, lockTokens, themePlacements; AtomicFile recovery;
   an ordinary save failure (typed in an unlocked square) and its retry; a standard IPUZ through import and export;
   offline edits checked by `verify-phase2.mjs --device-witness`; the system picker reopens the export.
4. Clean install of the same APK: default puzzle fills; Settings show the Puzzle.DEFAULT_PROFILE name (Curated),
   Advanced, Pangram and Repeated words Require.
5. 1.1 tour on the clean install: accordion opens and closes Construction; New fill from the toolbar ends in a
   checked fill with Undo enabled; Puzzle quality with the Theme and Required Words row; All clues takes an
   inline clue; Test solve check and reveal; Layout gallery 21 x 21, Theme workshop, Submission desk; Keep word then
   Delete word ("1 deleted this session"); Required words counts JUKEBOX ("1 of N", with or without "· 1 custom",
   never "to fix") and is cleared again.

On failure: `qa-failure-log.txt` (failed step, which app's screens, traceback, last 350 logcat lines),
`last-screen.xml`, `last-failure.png`, and the report with `passed: false`, `failedStep`, `error`. Every step is
also appended to `qa-steps.txt`. verify.yml already uploads *.json, *.xml, *.png, qa-*.txt; release.yml now does in
all three device jobs.

Host checks run:

- `python3 -m py_compile tooling/android_smoke.py tooling/verify_apk.py tooling/package_source.py tooling/check_android.py`: clean.
- Migration rule: `migrated()` equals the app's own ProjectStore decode/encode result (Java harness
  build/scratch/migr, not committed) on tests/fixtures/lock-migration/project-1.0.0-15.json and -21.json
  (entryLocks, lockTokens, themePlacements, lockModel all equal); `same_project` passes them and fails a dropped
  lock and a changed letter.
- `move_to_unlocked` (build/scratch/move_test.py, not committed) on both fixtures: from square 0 and 1, both
  directions, it lands on a square in no locked answer; with every answer locked it raises.
- `menu_model()` reads 32 actions under 6 headings from MenuModel.java (Required words under Construction);
  `default_profile()` reads Curated.
- `bash tooling/ui_shots.sh grid-15@narrow grid-15-typed@narrow grid-21@narrow new-21@narrow menu@narrow
  settings@narrow words@narrow all-clues@narrow clue@narrow quality@narrow required@narrow delete-key@narrow`:
  12 of 12 scenario runs passed in 406 s.
- `bash tooling/cloud_session.sh compile`: Compiled 79 sources. `python3 tests/run_java.py`: 22 PASS, no FAIL.
- Workflows parse (PyYAML); timeouts: verify android 55; release signed-upgrade 50, release-tests 90, candidate 50.

### Label check

Every literal the script waits for or taps, from `build/scratch/labels.py` (AST of the script, then the first
source line holding the text; for 1.1 also the first narrow host dump holding it). 1.0 texts were looked up in
the v1.0.0 sources (git archive of c979d6e). Built strings are listed with the line that builds them.

1.0 side (v1.0.0 sources):

| Text | Where |
|---|---|
| Puzzles (grid anchor) | MainActivity.java:118 |
| Rename / save, New 15 × 15 puzzle | MainActivity.java:631 (menu); Save: MainActivity.java:1149 |
| Keep entire suggested fill, Rebus / circle this square, Theme workshop / word placement | MainActivity.java:632 |
| Protected answers, Word ratings | MainActivity.java:633 |
| Keep fill / Keep anyway | MainActivity.java:700 |
| Protect these answers (title), Save | MainActivity.java:1203-1204 |
| Clues, Words | MainActivity.java:167, 166 |
| Write an original clue… | ClueEditorView.java:76 (hint); ‹ Grid ClueEditorView.java:52 |
| Circle this square, Apply | MainActivity.java:1082-1083 (no lock check in rebusDialog) |
| Follow all puzzles (Advanced), Always Standard here | SettingsScreen.java:71 (built; FillSettings.advanced defaults true) |
| Wordlist for this puzzle: (prefix) | SettingsScreen.java:84; Clean source list · more unusual entries MainActivity.java:1155 |
| Require · keep searching until all 26 letters appear, Prefer · favor fills with all 26 letters | SettingsScreen.java:90 (global, pref pangramPolicy) |
| History of this puzzle | MainActivity.java:1138; Puzzle history HistoryDialog.java:44 |
| New checkpoint, Pin this checkpoint, Save | HistoryDialog.java:55, 67, 69 |
| ★ UpgradeCheckpoint (prefix) | HistoryDialog.java:41 (built "★ " + label) |
| ＋ Rate a word or phrase, Next, Preferred · try first | MainActivity.java:1318, 1324, 1334 |
| Use this layout | LayoutPicker.java:141 |
| ✓ complete fill checked (contains) | MainActivity.java:598 |
| Leave out of this puzzle | MainActivity.java:1349 |
| Save, Downloads (system picker) | DocumentsUI; device-proven by the 1.0.0 release run |

1.1 side (current sources and narrow dumps):

| Text | Where |
|---|---|
| Menu, New fill, Undo, Clues, Keep word, Delete word, Entry › | grid-15--narrow / delete-key--narrow; MainActivity.java:166, 186, 247, 248, 277 |
| Accordion headings; Construction, collapsed (desc) | MenuModel.java:10; menu-1-puzzles-2--narrow |
| Saved puzzles, Layout gallery, Puzzle history / checkpoints, Settings | MenuModel.java:14; menu-1-puzzles-1--narrow |
| Rebus / circle this square, Required words, Theme workshop / word placement, Delete word | MenuModel.java:15; menu-2-construction-1--narrow |
| Word ratings | MenuModel.java:16; menu-3-fill-repair-1--narrow |
| Puzzle quality, Submission suite / PDF / PUZ, Test solve | MenuModel.java:17; menu-4-clues-review-1--narrow |
| Export project, Export IPUZ, Import project / IPUZ / PUZ | MenuModel.java:18; menu-5-import-export-1--narrow |
| Saved puzzles row "N entered letters" | MainActivity.java:1687 |
| This puzzle only: 1 left out; … · 1 deleted this session | MainActivity.java:1856 (built) |
| ZEBRA · Preferred; WORD · Excluded | MainActivity.java:1857; WordRatings.java:65, 67 |
| Word scoring, this puzzle / Word list, this puzzle / Pangram / Repeated words / Word scoring (desc) | SettingsScreen.java:71-95, 153; settings-1..4--narrow |
| Puzzle history, ★ name, · history off, 5 min, Off, Apply, Close | HistoryDialog.java:29, 41, 48, 100-102, 107, 30 |
| Checked fill on screen. / The fill search is unavailable. / New fill search running (desc) | FillFlow.description; grid-15--narrow |
| Puzzle quality, Theme and Required Words | QualityScreen.java:99, 61; quality-1--narrow |
| All clues, Search answers and clues (desc), Clue for 1 Across (desc), One clue, ‹ Grid | ClueListView.java:129, 172; all-clues--narrow |
| Clue workshop, Write an original clue… | ClueEditorView.java:70, 95; clue--narrow |
| TEST SOLVE, ‹ Construction, Check, Reveal, This square | SolveScreen.java:44, 43, 57, 58, 114 |
| 21 × 21, layouts · 21 × 21 | new-21-layouts--narrow |
| AI theme workshop | ThemePlannerView.java:47 |
| Submission desk, Target day | SubmissionScreen.java:45, 59 |
| 1 of N[ · 1 custom] | RequiredWords.java:377-383 (countLine) |
| Review clues whose answers changed (prefix), OK | ProjectStore.java:225; MainActivity.java:2164 |
| Your latest changes could not be saved. (prefix) | MainActivity.java:1951 |

### Decisions (for the coordinator to confirm)

- The 1.0-era repair workshop and stuck-typing checks were dropped: 1.1 removed the auto-offer setting and changed
  the repair labels and model. The Standard/Advanced witness switch and the gallery filter counts were dropped too.
  Leave out is seeded in 1.0 and checked after the upgrade instead of being done in 1.1.
- Production mode (`--production`) also runs the clean install and the 1.1 tour, so the signed candidate's own
  screens are exercised.
- The clean-install word list is read from Puzzle.DEFAULT_PROFILE, not hard-coded.
- The content-URI import comparison checks lockTokens and themePlacements, which decide what is locked in 1.1. It
  does not compare entryLocks (the explicit choices); I did not trace which import path keeps them.
- Typing steps press Entry › until the square is in no locked answer, because typing into a locked square asks to
  unlock it first (MainActivity.enterLetter, unlockThen).
- Device job timeouts raised: verify android 40 to 55; release signed-upgrade 40 to 50, release-tests 75 to 90,
  candidate 40 to 50. No device run exists to size them; the seeding adds two fills and a second project before the upgrade.

### Item 6: what the workflows read by version

- Candidate (release.yml): version from build/device-checks/release-identity.json (the APK's versionName); copies
  `docs/RELEASE-$version.md` to dist/Release-notes.md, so **docs/RELEASE-1.1.0.md must exist on main**; tags
  `candidate-$version-<run>-<attempt>`; publish creates `v$version`.
- Candidate also downloads `Crossword-Studio-1.0.0.apk` from `v1.0.0` and checks its SHA-256 (fixed values).
- preserve-tested-apk (hold-upgrade-<run> tag): `Crossword-Studio-$version.apk`,
  `$checked-source/docs/RELEASE-$version.md`, tag `tested-$version-<run>`.
- publish-checked (publish-checked-<version> tag) runs tooling/publish_checked_release.sh, which reads
  `tests/evidence/$version/release/inputs.json`, `host-performance.json`, `standard-version-comparison.json`,
  `release/five-trial-results.tar.gz` and `docs/RELEASE-$version.md`. For 1.1.0 that is `tests/evidence/1.1.0/...`,
  not the existing `tests/evidence/1.1/`; only matters if that path is used.
- build_apk.py names `dist/Crossword-Studio-<versionName>.apk`; package_source.py
  `dist/Crossword-Studio-<versionName>-source.zip`; verify_apk.py checks the badging versionName and code.
- check_android.py's PREVIOUS_RELEASE and the 1.0.0 output names are fixed values (stage 1).

### Not done, not verified

- Nothing ran on an emulator or device; there is no Android SDK here. Every label is checked against sources and
  host dumps, not a device.
- The 1.0 side: the Protected answers row order (1 Across, 1 Down, 2 Down first) and that the kept fill's 2 Down
  word appears exactly once are read from the 1.0 code, not observed.
- The real APK path of verify_apk.py (aapt2, zipalign) ran only with stubs in the synthetic test.
- `bash tooling/cloud_session.sh check` was not run (wave 2/3 rule).
