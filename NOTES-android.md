# NOTES-android (wave 3, ANDROID helper)

Start: Wed Dec  9 20:13:35 UTC 2026 (`date -u`).
Brief: `wip-1.1/briefs/33-android.md`. Worktree `/home/user/wt/android`, branch `wt/android`, base d186265.

## Status

- [x] 1. Version 1.1.0 / 7 (stage 1 commit)
- [x] 2. Previous release = 1.0.0 (check_android.py, release.yml; verify.yml had no 0.4.1 reference)
- [ ] 3. android_smoke.py: seed 1.0.0, upgrade, check 1.1, 1.1 tour
- [x] 4. APK pins + recompute command (`python3 tooling/verify_apk.py --repin`)
- [x] 5. Source package (REQUIRED_FILES extended, wip-1.1 excluded by name)
- [ ] 6. Release notes path and other version-named reads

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
