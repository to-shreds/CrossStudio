# NOTES-harness (HARNESS helper, wave 1 second start)

Started: Wed Dec 9 13:36:58 UTC 2026 (`date -u`). Worktree `/home/user/wt/harness`, branch `wt/harness`, starting commit 48935a5.

## State found at the start

- `tooling/ui_host/` from the interrupted helper (commit ecc09f7): `build_resources.py` (a resource APK writer without aapt2), Java host (`UiHost`, `Device`, `Renderer`, `Scenarios`, `UiShots`, `Main`), stand-ins for androidx.test monitor classes.
- No lock file, no `tooling/ui_shots.sh`, no README. `.build-tools/robolectric/` held only `nativeruntime-dist-compat-1.0.19.jar` (the version Robolectric 4.17 depends on), so 4.17 was the intended version.
- Never run. Everything below is what I ran in this session.

## Log

- 13:37 to 13:42 UTC. Read the briefs and the existing code. Chose Robolectric 4.17: its `nativeruntime` POM depends on `nativeruntime-dist-compat` 1.0.19 (already cached), and `DefaultSdkProvider` in `robolectric-4.17.jar` (javap) maps SDK 36 to `android-all-instrumented-16-robolectric-13921718-i7` and requires Java 21 (the session has 21.0.13). Downloaded every jar from repo.maven.apache.org and compared each with the `.sha1` Maven Central publishes; `tooling/ui_host/robolectric-lock.json` pins URL, SHA-1, SHA-256 and size.
- androidx.test:monitor (a Robolectric dependency) is only on Google's Maven host, which is out of bounds. Scanned the Robolectric jars for `androidx/` references: the stand-ins under `tooling/ui_host/standins` cover every class Robolectric loads on this path (`RoboMonitoringInstrumentation`); the others (`LocalUiController`, `LocalActivityInvoker`, ...) are only loaded through androidx.test's own ServiceLoader, which is not used here.
- 13:43 UTC. Wrote `tooling/ui_host/run.py` and `tooling/ui_shots.sh`. Failures met and fixed, in order: (1) ecj `-17` cannot resolve java.lang.String next to the android jar, so the harness is compiled at `-8` like the app; (2) JUnit reads `@Config` outside the sandbox and needs `android.app.Application`, so the plain framework jar goes last on the runtime classpath; (3) `org.conscrypt.OpenSSLProvider` is needed by reflection over `AndroidTestEnvironment`, so `conscrypt-openjdk-uber-2.6.2.jar` is pinned; (4) `com.almworks.sqlite4java` is needed by `Shadows.reset()`, so `sqlite4java-1.0.392.jar` is pinned; (5) Java 21 needs `--add-opens` for `jdk.internal.access` and others (list `OPENS` in run.py).
- 13:46 UTC, first real screen. `bash tooling/ui_shots.sh grid-15`: `SNAPSHOT build/ui-shots/grid-15.png 1081x2401 px 250348 bytes 1 window hardware rendering`, `waited 1793 ms for a complete fill`, `engine idle after 30839 ms`, whole command 52 s. I read the PNG: header, toolbar, status text, the 15 x 15 grid with a real fill (ALMOST, SEAWAR, PANERA ...), numbers, the entry row and the letter keys, all with real glyphs and button shadows. The engine is the real bundle running in host Javet inside the Robolectric sandbox.
- 13:47 to 14:05 UTC (commit 32a4ab2). Rewrote the driver (`UiHost.java`) and the scenarios (`Scenarios.java`); added saved projects (`tooling/ui_host/make_projects.py` writes `tooling/ui_host/projects/daily-15.json`, `daily-15-noclues.json`, `sunday-21.json` from the reviewed fills under `fixtures/benchmarks/`), the keyboard inset, the text dump in dp with a `checks:` section, the row measurement and the scenarios listed below. Every scenario passed on the default device, each in its own JVM: grid-15, grid-15-typed, grid-21, new-21, menu, settings, words, all-clues, clue, quality, clue-rows.
- Scenario waits: a saved project made `waitForEngine` wait 12 to 27 s (the app keeps the engine busy after opening a filled grid), so the scenarios that only need the screen use `settle()` (view tree unchanged for 250 ms). Scenario times fell to 6 to 10 s.
- 14:05 to 14:13 UTC. Looked at every PNG of the first full set (new-21-grid, menu-2, menu-3, settings-2 and settings-6, quality-2, clue-keyboard, clue-rows-written-default): all are real renders. Then the other devices, `bash tooling/ui_shots.sh grid-21@narrow grid-21@land grid-15@land all-clues@bigfont all-clues@narrow settings@narrow menu@land clue@bigfont quality@narrow`: 9 of 9 passed (397 s with a JVM per scenario). Looked at grid-21--narrow, grid-15--phone-land, grid-21--phone-land, all-clues--phone-bigfont, all-clues--narrow, menu-1--phone-land.
- 14:14 to 14:18 UTC (commit 9f52777). `grid-15-typed` failed once after I made it tap two squares: the second tap opened the long-press dialog. Cause: a tap was timed by the wall clock, and on the busy machine more than 400 ms passed between press and release. Fix: the press lasts an exact time on the app's paused clock (`UiHost.advance`). Added `selftest-missing` (runs only when named): `FAILED selftest-missing@phone: control not found: No such control | Nor this one. On screen: [...]`, a `-FAILED` snapshot, and the scenario after it still ran.
- 14:18 to 14:21 UTC. `bash tooling/ui_shots.sh --root /home/user/wt/clues all-clues clue clue-rows`: 3 of 3 passed in 175 s on the clue helper's work in progress (36 app sources, commit c52c204 plus one uncommitted file). Nothing was written into that checkout: `engine/dist` and `android/app/src/main/assets` are still absent there and the checksum of its `build/` listing is unchanged (9a7638b3... before and after).
- 14:22 to 14:30 UTC (commit 2da6ab2). `--render software` works (same screens without shadows). All scenarios in one JVM take about half the time, so that is now the default; a scenario the JVM did not finish is run again in a JVM of its own (`selftest-crash` halts the JVM on purpose: the scenarios after it were rerun and `quality` passed). `--isolate` gives a JVM per scenario. Added the `CUT OFF` check (a label wider than the room inside its view) after seeing the clue helper's two-part switch with touching labels; first version flagged wrapped lines because of their trailing space, fixed with `Layout.getLineMax`.
- 14:29 UTC. Download path checked through the tool: moved `javax.inject-1.jar` out of the cache, `bash tooling/ui_shots.sh --list` printed `downloading javax.inject-1.jar` and the new file has the pinned SHA-256. Appended a byte to the cached jar: `does not match its pin; downloading it again`. A lock entry with another host: `the lock file names a host other than Maven Central`. A wrong pin: `Pinned SHA-256 mismatch`, nothing left behind.
- 14:30 to 14:34 UTC. Clean tree: `git archive HEAD | tar -x -C build/clean-checkout`, a `.build-tools` link, then `bash tooling/ui_shots.sh grid-15 settings clue-rows` inside it: 3 of 3 passed in 221 s, same row counts. The folder was removed afterwards.
- 14:34 to 14:39 UTC. The whole default set from an empty output folder, `bash tooling/ui_shots.sh`: `RESULT 11 of 11 scenario(s) passed in 215.4 s`, `ui_shots: 11 of 11 scenario runs passed in 256 s`, one JVM with `-Xmx1500m`, 66 files in `build/ui-shots/`. Looked at grid-15.png and all-clues-keyboard.png of that run (5 whole rows above the keyboard block, as measured).
- 14:40 UTC. Wrote `tooling/ui_host/README.md` and `tooling/ui_host/standins/README.txt`. The README's example scenario (Word ratings from the menu) and `clue@land+bigfont` were run before the text was kept: 2 of 2 passed; the example is not left in `Scenarios.java`.
- 14:41 to 14:45 UTC (commit 913cc6b). `tapCell` and `longPressCell` now read the three numbers `GridView` itself uses to turn a touch into a square (`cell`, `originX`, `originY`), with the 1.0 arithmetic as a fallback. Checked with `bash tooling/ui_shots.sh --root /home/user/wt/grid grid-15-typed grid-21 grid-21@narrow` (3 of 3, 44 s; the grid helper's `GridView` computes its geometry differently) and `bash tooling/ui_shots.sh grid-15-typed` here (passed). Also `--root /home/user/wt/quality quality settings`: 2 of 2; the quality helper's new one-page Puzzle Quality rendered without a scenario change.
- 14:45 UTC. I started `bash tooling/cloud_session.sh check` too early (more edits were still coming), stopped my own background task after about ninety seconds and ran it once at the end instead (below). A first attempt to stop it with a process-name pattern was refused by the session's safety check, rightly: the pattern could have matched another helper's run. Nothing of another helper was touched.
- 14:47 to 14:53 UTC (commit 10b1923). The whole default set again on the final driver code: `RESULT 11 of 11 scenario(s) passed in 297.1 s`, `ui_shots: 11 of 11 scenario runs passed in 331 s`.
- 14:53 to 14:59 UTC (commit 87e967b). Two runs for the same sources would both rebuild `build/ui-host/<name>` (I did not let that happen; I saw it coming while a long run was in progress), so a run now takes a lock there: a second run started six seconds after the first printed `another ui_shots run is using .../build/ui-host/self; wait for it to end` and exit code 2. Runs for different `--root` values at the same time work (clues and grid together: 2 of 2 and 1 of 1). Added `selftest-popup`: the drop-down of the "Show clues" spinner is a popup window and is captured in place over All Clues (looked at the PNG).
- 15:00 to 15:07 UTC. Other devices again (the first set of device pictures had been cleared), with the measurement on two more devices: `bash tooling/ui_shots.sh grid-21@narrow grid-21@land grid-15@land all-clues@narrow all-clues@bigfont menu@land settings@narrow clue-rows@narrow clue-rows@bigfont`: 9 of 9 passed in 391 s (load average near 20). Numbers are in the measurement section.
- 15:07 to 15:10 UTC. `bash tooling/ui_shots.sh --all-devices --out build/ui-shots-alldev clue`: 4 of 4 passed in 117 s (phone, narrow, land, bigfont).
- 15:10 to 15:16 UTC (commit c14e1f0). Looking at `clue-keyboard--narrow.png` I saw the clue field out of sight above the keyboard block. On a phone the keyboard appears because a field has the focus, and a scrolling screen then keeps that field in view; my simulation had no focused field. The `all-clues` and `clue` scenarios now give a clue field the focus first (`UiHost.focus`, a plain `requestFocus`, because a simulated touch also brought up the cursor handle and a "Select all" bubble). Rerun on phone and narrow: 4 of 4 passed; with the focus the narrow single-clue view scrolls so that "Your clue" and its field are above the keyboard block, the answer heading scrolled away. `clue-rows` is unchanged (it scrolls the list to its top before counting).
- 14:59 to 15:22 UTC. `bash tooling/cloud_session.sh check`, run once to the end: `Session host checks passed.`, exit code 0, 23 min 25 s of wall time on the loaded machine (engine tests: 79 passed, 0 failed). It started on commit 87e967b. The commits after it change only files under `tooling/ui_host/` and this notes file, and no step of the check reads those (its steps: engine build and tests, `tests/run_java.py`, `tests/submission/run.py`, the `tooling/V8*.java` smoke tests, the benchmarks, `tooling/fill_baseline.py`). I did not run it a second time on the last commit: 23 more minutes of a machine at load 20 for a result that cannot differ.
- 15:16 to 15:22 UTC. The whole default set on commit c14e1f0: `RESULT 11 of 11 scenario(s) passed in 328.3 s`, `ui_shots: 11 of 11 scenario runs passed in 372 s`. Same row counts as before (9 and 5, 14 and 8, 9 and 5, 15 and 9). Looked at `all-clues-keyboard.png`: the first clue field has the focus line and five whole rows sit above the keyboard block.
- 15:23 to 15:27 UTC (commit 0dda85a). A device sample into the main output folder: `bash tooling/ui_shots.sh grid-21@narrow grid-21@land grid-15@land all-clues@narrow all-clues@bigfont clue@narrow clue@land clue@bigfont settings@narrow menu@land quality@narrow`: 11 of 11 passed in 207 s. `build/ui-shots/` now holds 65 PNG files with their text dumps (32 from the default set on c14e1f0, 33 from this run), plus `clues/`, `grid/` and `quality/` from the other checkouts. Looked at `grid-15-answer-actions.png` ("1 Across · PLANET · protected" with its seven actions), `words.png`, `clue--phone-land.png` and `quality-1--narrow.png` of these last runs.

## Decisions (nobody could be asked)

- Robolectric 4.17 with the SDK 36 instrumented framework jar (the app targets 35; 36 is the platform jar the host check already compiles against). 28 pinned jars, 415,474,641 bytes (396 MiB on disk) in `.build-tools/robolectric/`, all from `https://repo.maven.apache.org/maven2/`. `.build-tools` is the shared tool cache the briefs name; it is a link to `/home/user/CrossStudio/.build-tools`, so the jars physically sit under the coordinator's checkout, in a folder git ignores.
- One JVM runs all scenarios by default (about twice as fast as a JVM each); a failing scenario is reported and the next starts, and scenarios the JVM did not finish (crash, time limit of 300 s per scenario) are run again in a JVM each. `--isolate` gives every scenario its own JVM. Heap limit `-Xmx1500m` (`--heap`).
- `--root <checkout>` never writes into that checkout: the app sources, engine sources and data are copied to `build/ui-host/<name>/root` in my worktree and the checkout's own `engine/build.mjs` and `tooling/prepare_assets.py` run inside the copy. Output goes to `build/ui-shots/<name>/` so a comparison with this branch's pictures is two folders side by side.
- The soft keyboard is simulated: the window insets are re-dispatched with the keyboard height as the bottom system inset and `Type.ime()`, and a labeled gray rectangle is drawn in the PNG. Robolectric has no input method window. A scenario gives a field the focus first (`focus`), so a scrolling screen keeps that field in view as it does on a phone.
- Rows in the All Clues measurement: children of the largest scrolling list that hold a text field; a row counts when it lies wholly inside the list viewport, clipped by the keyboard area.
- The measurement scenario sets the 1.0 key `clueListCompact` and the key the clue helper's work in progress reads (`clueDensity` = dense, normal, roomy; seen in `/home/user/wt/clues`, read only). On this branch's code the `clueDensity` variants give the default numbers because 1.0 does not read that key.

## Measurements

All Clues rows fully visible, this branch's code (the 1.0 screens), device phone (412 x 915 dp at 2.625). Command: `bash tooling/ui_shots.sh clue-rows` (output also in `build/ui-shots/clue-rows.measure.txt`). List viewport 411.8 x 686.1 dp without the keyboard and 411.8 x 409.9 dp with the 300 dp keyboard.

| project | setting | rows, no keyboard | rows, 300 dp keyboard | row height dp (min, median, max) |
| --- | --- | --- | --- | --- |
| 46 of 78 clues written | default (1.0 roomy) | 9 (1 more partly) | 5 (1 more partly) | 69.7, 69.7, 125.7 |
| 46 of 78 clues written | clueListCompact=true | 14 (1 more partly) | 8 (1 more partly) | 41.9, 41.9, 91.0 |
| no clues written | default (1.0 roomy) | 9 (1 more partly) | 5 (1 more partly) | 69.7, 69.7, 69.7 |
| no clues written | clueListCompact=true | 15 (1 more partly) | 9 (1 more partly) | 41.9, 41.9, 41.9 |

I counted the rows in `clue-rows-written-clueListCompact-true.png` by eye: 14 whole rows, the same as the measurement.

Other devices, this branch's code, `bash tooling/ui_shots.sh clue-rows@narrow clue-rows@bigfont` (part of a nine-scenario run at 15:00 UTC, 9 of 9 passed in 391 s on a machine with a load average near 20):

| device | project | setting | rows, no keyboard | rows, 300 dp keyboard | list viewport dp | row height dp (median) |
| --- | --- | --- | --- | --- | --- | --- |
| narrow 360 x 640 | 46 of 78 written | default | 5 | 1 | 360 x 412, 136 with keyboard | 69.5 |
| narrow 360 x 640 | 46 of 78 written | clueListCompact=true | 8 | 2 | same | 42.0 |
| narrow 360 x 640 | none written | default | 5 | 1 | same | 69.5 |
| narrow 360 x 640 | none written | clueListCompact=true | 9 | 2 | same | 42.0 |
| phone, font scale 1.3 | 46 of 78 written | default | 7 | 4 | 411.8 x 680.8, 404.6 with keyboard | 80.4 |
| phone, font scale 1.3 | 46 of 78 written | clueListCompact=true | 12 | 7 | same | 48.8 |
| phone, font scale 1.3 | none written | default | 7 | 4 | same | 80.4 |
| phone, font scale 1.3 | none written | clueListCompact=true | 13 | 7 | same | 48.8 |

Every line also reported "1 more partly". At font scale 1.3 I had counted eight rows by eye in the picture; the measurement says seven whole rows, the eighth is cut in its bottom padding. The count from the view tree is the one to use.

Timings seen (the machine is shared by ten helpers, so these are indicative): build step (copy, engine bundle, assets, compile, resources) about 10 s per invocation; grid-15 52 s for the whole command (the engine goes idle about 31 s after launch; the first fill arrives in 1.8 to 2.7 s); settings 15 s per JVM; clue 12 s; quality 14 s; grid-21 17 s; grid-15-typed 26 s; words 22 s; new-21 32 s; clue-rows 54 s (20 launches).

## Findings about the app (seen in the harness, to confirm on a device or emulator)

- Settings does not fit the system windows: `SettingsScreen` is a ScrollView that never calls `setFitsSystemWindows(true)`, and with edge-to-edge enforced (targetSdk 35 on a newer framework) its content starts at y = 6.1 dp, under the 24 dp status bar ("‹ Grid" lies at 6.1 to 54.1 dp). The other screens are padded by the bars.
- The text dump flags three ellipsized spinner texts on Settings at 412 dp: "Balanced · then keep the best fill found briefly", "Require · keep searching until all 26 letters appear", "Require · never add a clear repeat automatically".
- Narrow phone (360 x 640 dp), 21 x 21: `GridView` gets 360 x 172 dp (text dump of `grid-21--narrow`), so the grid is drawn about 164 dp wide, under 8 dp a square, because the toolbar, status, entry row and letter keys take the height. The same picture from the grid helper's checkout at ff3ebfd looked the same size. On the default phone the view is 411.8 x 446.9 dp (about 27 dp a square at 15 x 15, 19 dp at 21 x 21).
- Landscape (915 x 412 dp): `GridView` gets 584.8 x 207.6 dp, so the grid is about 201 dp (13 dp a square at 15 x 15, under 10 dp at 21 x 21), and the letter keys beside it are cut in the third row with the last row out of sight (the panel scrolls) in `grid-15--phone-land.png` and `grid-21--phone-land.png`. The menu dialog shows four items a page there.
- Font scale 1.3, All Clues: "16A LETSPASS" touches its clue field and the search hint is cut ("Search answers anc"; the text checks do not look at hints or text fields, so this one is seen only in the picture). Narrow phone, All Clues: the filter spinner is ellipsized ("All clu…"), flagged by the text dump; on the narrow 21 x 21 main screen the status text is ellipsized too.
- Landscape, single-clue view without a keyboard: the clue field is cut through the middle of its text by the bottom of the scrolling area (`clue--phone-land.png`).
- A saved project whose squares are all kept opens with the status "Searching for a complete fill…" and the engine busy for 12 to 27 s. I did not look into why; it is the 1.0 behavior with my project files.

## Measured on the clue helper's work in progress (for comparison only)

`bash tooling/ui_shots.sh --root /home/user/wt/clues clue-rows` at 14:18 UTC, their commit c52c204 plus one uncommitted file, device phone; list viewport 411.8 x 734.5 dp, 458.3 dp with the keyboard. Their code changes after this, so these are a snapshot, not a result of theirs.

| project | setting | rows, no keyboard | rows, 300 dp keyboard | row height dp (min, median, max) |
| --- | --- | --- | --- | --- |
| 46 of 78 clues written | default (dense) | 22 | 14 | 26.3, 26.3, 73.1 |
| 46 of 78 clues written | clueDensity=normal | 17 | 11 | 36.2, 36.2, 87.6 |
| 46 of 78 clues written | clueDensity=roomy | 12 | 7 | 51.4, 51.4, 104.4 |
| no clues written | default (dense) | 25 | 15 | 26.3, 26.3, 42.7 |

Seen in the picture of that moment: the two-part switch "One clue | All clues" had labels that touched (each button 49.9 dp wide, no room around the text), and two long answers wrapped under their number ("16A" above "LETSPASS", "39A" above "CARTOON"). That output folder was deleted by a later clean run. I rendered their checkout again at 14:56 UTC (their commit 6a884a7, nothing uncommitted; `build/ui-shots/clues/all-clues.png` and `clue.png` are from that run): the switch now has room around both labels, and the two long answers still wrap under their number.

## Differences from a real device that I know of

The README section "What it cannot show" is the list for users. In short: fonts are the ones bundled with Robolectric's native runtime; the status and gesture bars are insets only, not drawn; the soft keyboard is a simulated inset with a gray block (no real keyboard, no full-screen editor in landscape); dialogs and popups are real windows composed by the harness, so the window's own shadow, rounded outline and animations are missing, toasts are logged, not drawn, and screens of other apps cannot appear; rendering is the device renderer on the CPU (shadows and the grid's hardware layer are drawn), `--render software` has no shadows; `GridView` is drawn by its own code, but pinch zoom and dragging are not driven; touch goes to the root view (no multi-touch, fling, TalkBack or rotation of a running activity); the clock is paused and moved by the harness, so nothing is caught mid-animation; the engine is the real bundle on the host's V8, so speed and what a timed search finds differ from a phone; the framework is Robolectric's Android 16 with shadowed services, not a device image.

## Not done, known defects

- The third fallback of the brief (legacy graphics with only a text dump) is not a separate mode. Native graphics work here, `--render software` is the canvas fallback, and the text dump is written next to every PNG. If the native runtime cannot load on some machine the tool stops instead of degrading to text.
- No pinch, drag or multi-touch driver. No scenario rotates a running activity.
- `--render software` was run for five scenarios, not for all of them.
- The other devices were run for a sample, not for every scenario on every device: grid-21, all-clues, clue, settings, quality and clue-rows on `narrow`; grid-15, grid-21, menu, clue on `land`; all-clues, clue and clue-rows on `bigfont`; clue on `land+bigfont`. `--all-devices` was run for `clue` only.
- The text checks do not look at hints, at text fields, or at views cut by a scrolling parent (the landscape letter keys). Those show only in the picture.
- The V8 runtime's native memory is outside the `-Xmx1500m` heap limit; I did not measure the process's total memory.
- `waitForFill` depends on the label "Keep word" being enabled while a suggestion is shown.

## Edits outside my own files

None. `git diff --stat 48935a5 HEAD` lists only `NOTES-harness.md`, `tooling/ui_shots.sh` and files under `tooling/ui_host/` (the lock file is `tooling/ui_host/robolectric-lock.json`). `.gitignore` did not need a line (`build/`, `.build-tools/` and `__pycache__/` were already ignored). I did not touch `HANDOFF.md`, `wip-1.1/`, ProjectStatus or any other repository (the repository rule about ProjectStatus is the coordinator's to carry out for this merge).

## For the coordinator

- Labels the scenarios look for. Main screen: "Menu", "Clues", "Words", "Keep word" (enabled means a fill is shown). Menu: "Settings", "Puzzle quality" (or "Puzzle Quality"), "New 21 × 21 puzzle", then "Use this layout" in the gallery. Clues: a screen with five or more text fields is taken as the list; otherwise "All clues" (or "All Clues") is tapped to reach the list and "One at a time", "Individual clues" or "One clue" to reach the single view. The spinner self-test uses the content description "Show clues". A renamed label gives `control not found: NAME`; add the new name to the same `tap(...)` call.
- Preference file `studio`: `current` (project id), `clueView` (`all` or `one`), `clueListCompact` (1.0), `clueDensity` (`dense`, `normal`, `roomy`; the key the clue helper's code reads). Project files go to `<files>/puzzles/<id>.json`, the shape `ProjectStore` writes (format `crossword-studio`, version 2).
- `tapCell` reads the private fields `cell`, `originX`, `originY` of `GridView` (fallback: `puzzle.size` and the 1.0 arithmetic). If the grid helper renames all of them, `tapCell` needs the new names.
- To confirm: Robolectric 4.17 and its 415 MB of pinned jars in the shared cache; one JVM for all scenarios by default; `--root` output under `build/ui-shots/<name>/`.
- Pictures of other helpers' work in progress are in `build/ui-shots/clues`, `grid` and `quality` (not committed; each folder's `SOURCE.json` names the commit). They are snapshots of a moment, not results of those helpers.

## Final state

- Branch `wt/harness`, 11 commits after the starting commit 48935a5. The last code and README commit is 0dda85a; the commit after it holds only this file.
- `bash tooling/cloud_session.sh check`: passed (`Session host checks passed.`, exit code 0), run once from 14:59 to 15:22 UTC, started on 87e967b. `git diff --stat 87e967b HEAD -- . ':!tooling/ui_host' ':!NOTES-harness.md'` prints nothing: everything committed after that start is under `tooling/ui_host/` or is this file, and the check reads neither.
- `bash tooling/ui_shots.sh` (all 11 default scenarios): 11 of 11 passed on c14e1f0, the last commit that changed harness code.
- No process of mine is left running. Scratch logs are in `/tmp/uihost-*.log`; nothing else was written outside the worktree except the jar cache `.build-tools/robolectric/` (the shared tool cache).

