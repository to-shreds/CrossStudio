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

## Decisions (nobody could be asked)

- Robolectric 4.17 with the SDK 36 instrumented framework jar (the app targets 35; 36 is the platform jar the host check already compiles against). 28 pinned jars, about 415 MB in `.build-tools/robolectric/`.
- One JVM per scenario by default (`--one-jvm` runs all in one). A crash or a hang in one scenario cannot stop the others, and the heap stays under `-Xmx1500m` (`--heap`).
- `--root <checkout>` never writes into that checkout: the app sources, engine sources and data are copied to `build/ui-host/<name>/root` in my worktree and the checkout's own `engine/build.mjs` and `tooling/prepare_assets.py` run inside the copy. Output goes to `build/ui-shots/<name>/` so a comparison with this branch's pictures is two folders side by side.
- The soft keyboard is simulated: the window insets are re-dispatched with the keyboard height as the bottom system inset and `Type.ime()`, and a labeled gray rectangle is drawn in the PNG. Robolectric has no input method window.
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

Timings seen (the machine is shared by ten helpers, so these are indicative): build step (copy, engine bundle, assets, compile, resources) about 10 s per invocation; grid-15 52 s for the whole command (the engine goes idle about 31 s after launch; the first fill arrives in 1.8 to 2.7 s); settings 15 s per JVM; clue 12 s; quality 14 s; grid-21 17 s; grid-15-typed 26 s; words 22 s; new-21 32 s; clue-rows 54 s (20 launches).

## Findings about the app (seen in the harness, to confirm on a device or emulator)

- Settings does not fit the system windows: `SettingsScreen` is a ScrollView that never calls `setFitsSystemWindows(true)`, and with edge-to-edge enforced (targetSdk 35 on a newer framework) its content starts at y = 6.1 dp, under the 24 dp status bar ("‹ Grid" lies at 6.1 to 54.1 dp). The other screens are padded by the bars.
- The text dump flags three ellipsized spinner texts on Settings at 412 dp: "Balanced · then keep the best fill found briefly", "Require · keep searching until all 26 letters appear", "Require · never add a clear repeat automatically".
