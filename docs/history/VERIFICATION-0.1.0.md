# Crossword Studio 0.1.0 verification

This report records the first Android development build for 15 × 15 and 21 × 21 American newspaper construction. The intended use is hands-on testing of actual automatic complete-grid filling, manual entry, and local project preservation. It is not a claim that publication features or personalized editorial optimization are finished.

## What was checked

| Check | Result |
| --- | --- |
| Production engine correctness | 12 tests passed |
| Puzzle model, both sizes | 40 checks passed |
| Project/IPUZ preservation, both sizes | 32 checks passed |
| Original starter completions | Both valid; 78 and 144 distinct answers |
| Manual construction scenarios | Eight cases passed independent checking |
| Rapid-edit fixture positions | 13 intermediate revisions passed independent checking |
| Real changing-word refills | All 12 final results passed separate verification |
| Embedded Javet/V8 integration | Production dictionary, Familiar profile, both sizes passed |
| Native cancellation and recovery | Running search interrupted; newer request succeeded in the same runtime; stale results rejected |
| APK build | Native Java compiled, DEX generated, APK signed and alignment verified |
| Android installation and interaction | Final device evidence is recorded below |

The engine tests include actual solution construction, crossing infeasibility despite locally matching words, duplicate-answer rejection, custom manual words, dictionary-cache invalidation, strict vocabulary settings, stale revisions, validated warm starts, and comparison with independent exhaustive enumeration on small crossing problems.

The Java checks cover the distinction between fixed letters and provisional suggestions, both dimensions, undo snapshots, symmetry, structural problems, navigation, and serialization. The import/export regressions verify preservation of source clues, safe refusal of changed clue-bearing IPUZ export, partial IPUZ solution cells, precedence of visible external edits over stale embedded state, and removal of an older source solution when an imported grid becomes incomplete.

## Actual complete-grid search

Every published witness must match all current manual letters and black squares. Every automatic Across and Down answer must satisfy the chosen source threshold, Familiar gate when selected, and bans. Answers must be distinct. The engine discards invalid witnesses rather than displaying them.

The final default profile permits 64,831 entries, with source scores of at least 50 and all 123 starter exclusions. The reviewed 15 × 15 and 21 × 21 reference completions contain 78 and 144 eligible answers, respectively. Neither relies on a manually exempted answer.

The twelve real edit tests replace whole words that differ from the previous complete solution. They accumulate manual choices and require new complete witnesses. A separate Python verification checks the results against those accumulated choices, geometry, duplicates, source scores, bans, and the production familiarity policy.

A direct contradiction or a fully exhausted unrestricted exact search can establish that no completion exists under the current settings. Timed-out searches, bounded original Crosshare searches, and failed local repair attempts do not establish that. Separate tests cover those distinctions.

## Measured performance

These are measurements on the development host. They are not Android phone timings. Loading the dictionary is separate from the subsequent search.

| Measurement | 15 × 15 | 21 × 21 |
| --- | ---: | ---: |
| Cold Node/V8 search, seed 1, no cached completion | 308 ms | 2,532 ms |
| Cold Javet/V8 search, seed 1, no cached completion | 302 ms | 1,808 ms |
| Six actual changing-word edits, Node/V8 | 6–420 ms | 304–9,103 ms |

The Node dictionary load was 1,435 ms. The Javet dictionary load was 1,356 ms. These are observed runs, not averages or performance guarantees.

The 15 × 15 replacements took 134, 420, 8, 9, 40, and 6 ms. The 21 × 21 replacements took 9,103, 697, 2,054, 442, 436, and 304 ms. The slow Sunday example replaces ALABAMA with ARTFORM. All resulting grids passed independent validation with zero manual vocabulary exceptions.

Before bounded randomized restarts were added, a cold Sunday attempt did not complete within 30 seconds and the difficult Sunday edit did not complete within 15 seconds. Those records are retained and explicitly labeled historical. The restart fix improved those observed cases, but does not eliminate hard instances or guarantee immediate refill on a phone.

The app starters contain independently checked complete examples for a quick first view. A compatible example is revalidated against the selected settings before display. It remains a disposable suggestion. The cold tests above exclude that cache; the edit tests require actual refilling after incompatible word changes.

## Android evidence

The exact final APK was installed successfully on the Android API 30 test device. Its on-device SHA-256 matched the release file, and the application launched successfully. Fresh Daily 15 and Sunday 21 starters displayed complete checked fills using the default Familiar profile. The full grids fit the short portrait screen after the Keys control was added, and showing/hiding the keyboard worked. Final evidence is `android-final-15.png`, `android-final-21.png`, and `android-final-keys.png`, saved separately with the release artifacts.

Typing a manual letter, Undo, Redo, switching projects, and autosave were also observed during earlier development-build checks. Those checks are distinguished from the exact final-build checks in `tooling/android-validation.json`; they are not presented as new final-build measurements.

The test environment uses software CPU emulation without hardware acceleration. Android system watchdog and System UI interruptions occurred during setup. Those infrastructure failures are distinct from an application exception, and their wall-clock timings are not representative phone benchmarks.

The APK is a native Android application with ARM64 and x86_64 runtime libraries and a minimum Android version of 10. The dictionary, frequency model, solver, and native V8 runtime are bundled. The manifest requests no internet permission.

## Remaining product limits

The Familiar profile is a conservative eligibility filter, not proof that every word is ordinary or every phrase is idiomatic. It reduces the esoterica admitted by the source list, and users can add bans or explicitly choose a wider list. A full manually entered word can remain as an intentional exception.

The original Crosshare optimizer is retained after a completion is found. Its source cost bands treat all ratings of 50 and above equally. This build therefore does not yet provide meaningful personal ranking among those equally rated words. The UI describes checking alternatives without claiming continual editorial improvement.

Guided minimum-change repair of the constructor’s fixed answers, clue editing, rebuses, circles, and publication layouts remain future work. Physical-phone performance, battery use during extended search, and comfort on Jon’s particular device remain to be tested.

## Reproducible evidence

- `engine/tests/engine.test.mjs`
- `tests/PuzzleTest.java`
- `tests/ProjectFormatTest.java`
- `engine/benchmarks/latest-familiar-1.json`
- `engine/benchmarks/live-edits-familiar-15.json`
- `engine/benchmarks/live-edits-familiar-21.json`
- `fixtures/benchmarks/independent-validation.json`
- `fixtures/benchmarks/scenario-validation.json`
- `fixtures/benchmarks/live-edit-independent-validation.json`
- `tooling/runtime-validation.json`
- `tooling/android-validation.json`
- `tooling/apk-validation.json`

The final production engine SHA-256 is `c2248235f831209ee2416e14274b2b19b284573d3dd57e24b8b5f6b9aac0fbfd`. The runtime validation file also records exact hashes for the dictionary, exclusions, token model, exceptions, and reviewed reference fixtures. The source archive supplies the complete build inputs and a per-file hash manifest.

Final APK SHA-256: `ad54f0b49e7ac46c3eb0d345d1ad37d138f5f36f57017d138a5c72176f0e969f`. Size: 53,999,544 bytes. Package: `com.jon.crosswordstudio`. Version: 0.1.0, versionCode 1. Signing certificate SHA-256: `00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90`.

## Final screenshots

[android-final-15.png](https://chatgpt.com/library?file_id=libfile_fde3_f-40b75a2023d88191a54e4594cb3cc7b6_99f1f14d4cf0819198ac44cebfa740fa&account_id=personal)

[android-final-21.png](https://chatgpt.com/library?file_id=libfile_fde3_f-d4d19ceb043481919cc429b13c70110c_99f1f14d4cf0819198ac44cebfa740fa&account_id=personal)

[android-final-keys.png](https://chatgpt.com/library?file_id=libfile_fde3_f-d18216ab17fc81919670ca5160c13e6e_99f1f14d4cf0819198ac44cebfa740fa&account_id=personal)
