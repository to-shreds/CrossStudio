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
