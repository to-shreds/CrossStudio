# Android build and runtime tooling

Run `python3 tooling/bootstrap.py` once, then `bash android/build.sh`.
The build uses the checked dependency hashes, Android API 36 stubs and build tools 36.0.0,
Eclipse Java compiler 3.40.0, D8, zipalign, and apksigner. Java 21 is sufficient; Gradle and
a separate JDK compiler are not required. The app itself uses Java 8 syntax.

The native runtime is Javet 6.0.4 / V8 15.8.62.52. Android code uses the Android AAR
classes; host tests use the JVM JAR and the Linux x86_64 native JAR. The default APK
includes ARM64 and x86_64, requires Android 10 (API 29), and compresses native libraries.
The app manifest must set `android:extractNativeLibs="true"`. Both selected native
libraries have 16 KB ELF load alignment. The target Android version comes from the
application manifest. Runtime licensing is bundled from the upstream AAR.

## Signing

Release builds read the existing crossword-studio.p12 and password.txt from the private CROSSWORD_SIGNING_DIR (default .signing). The builder checks the original public certificate before compilation and again on the signed APK. It fails if the original identity is absent. Keep both files private. A clean checkout can run ./build.sh --unsigned for compilation, or ./build.sh --emulator-test for an isolated application with the .qa suffix. Only that explicit test mode uses an ephemeral emulator certificate. Use the regular ./build.sh for an upgrade release.

Run python3 tooling/verify_recovery.py in a full clone to reproduce the frozen 0.2.0 source ZIP at its original SHA-256. Run bash tooling/check_host.sh for the pinned dependencies, regressions, Javet cancellation, performance cases and independent witness verifier. Test reports are written under build/checks. Runtime downloads are unnecessary on the phone.

### One-time release backup setup

The secret was configured in December 2026 and the 0.3.0 release signed with it. Repeat these steps only to replace it.

1. Copy your private original signing backup ZIP to your device and leave it zipped. It was previously kept in the ChatGPT File Library, which is no longer used.
2. On the helper's GitHub file page, select **Download raw file** and open the downloaded HTML file on your device. Select **Choose file**, choose the ZIP, then select **Copy GitHub secret value**. The helper runs offline. [Offline helper](https://github.com/to-shreds/CrossStudio/blob/main/tooling/prepare-release.html)
3. In the new GitHub Actions secret form, enter `CROSSSTUDIO_SIGNING_ZIP_B64` in **Name** and paste the copied value into **Secret**. Select **Add secret**. Confirm the name appears in the repository secrets list, close the helper and clear the clipboard. Keep the ZIP and copied value private. [New CrossStudio secret](https://github.com/to-shreds/CrossStudio/settings/secrets/actions/new)

For engineering continuation, run **CrossStudio release → Run workflow** on **main** with **check** to verify presence. Choose **candidate** to run the host, Android and original-key upgrade checks and archive the signed APK privately. Choose **publish** to run the same checks and also publish the verified files under a permanent version tag. The workflow downloads and checks the files from both release URLs. Native authoring and the signed upgrade use separate new Android runners. The successful test evidence is saved before the signing job starts. The signed runner retrieves it from the same workflow run and adds the production upgrade and release identity reports. The separate **CrossStudio checks** workflow can preserve source and test evidence before signing. [Release workflow](https://github.com/to-shreds/CrossStudio/actions/workflows/release.yml)

## Host runtime smoke

```sh
mkdir -p build/host
java -jar .build-tools/ecj-3.40.0.jar -8 -encoding UTF-8 -cp .build-tools/javet-6.0.4.jar -d build/host tooling/V8Smoke.java
java -cp build/host:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar V8Smoke
```

For production integration and cancellation checks, compile the other harnesses into
the same directory, then run them from the project root:

```sh
java -jar .build-tools/ecj-3.40.0.jar -8 -encoding UTF-8 -cp .build-tools/javet-6.0.4.jar -d build/host tooling/V8EngineSmoke.java tooling/V8FixtureBenchmark.java tooling/V8ProductionCancellationTest.java
java -cp build/host:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar V8EngineSmoke
java -cp build/host:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar V8ProductionCancellationTest
java -cp build/host:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar V8FixtureBenchmark fixtures/benchmarks/open-15-2.json fixtures/patterns/original-21-4.json
```

The benchmark uses the production dictionary, Familiar token and exception assets,
and default exclusions. `CROSSWORD_BENCHMARK_SEED` selects the reproducible search
seed, and `CROSSWORD_BENCHMARK_MS` sets a per-fixture budget. Cancellation
testing interrupts a real 21 by 21 search from another thread, then verifies that a
newer request can return a valid completion while preserving a manual letter in the
same V8 context. These are host integration tests; they do not measure phone speed.
`runtime-validation.json` records the final measured inputs and their SHA-256 hashes.

The harnesses load the extracted native library from `.build-tools/javet-host`.
This avoids collisions when isolated command environments reuse the same process ID.

## Optional emulator

`python3 tooling/setup_emulator.py` downloads the official API 30 system image and
Linux emulator, about 1 GB. Then run `python3 tooling/emulator_service.py`. The service
runs emulator and adb in the same process namespace. It uses software CPU emulation
when KVM is unavailable, so its timings are not representative of a physical phone.
Its first boot can take more than ten minutes without hardware acceleration.

The service writes `.build-tools/emulator-service.json`. Once ready, atomically write
a command to `.build-tools/emulator-command.json`, for example:

```json
{"id":"install","args":["install","-r","/absolute/path/to/app.apk"],"timeout":180}
```

Its output is `.build-tools/emulator-result-install.json`. For screenshot commands,
include `"output":"tests/evidence/screenshot.png"`; binary stdout is saved to that
project-relative path. Send `{"id":"stop","shutdown":true}` to stop the service.
The service uses a temporary read-only disk overlay so a previous AVD remains intact.

The runtime-only native smoke build can be made with:

```sh
bash android/build.sh --app tooling/runtime-smoke --abis x86_64 --output .build-tools/runtime-smoke.apk
```

## Upstream references

- https://www.caoccao.com/Javet/tutorial/basic/installation.html
- https://github.com/caoccao/Javet/tree/6.0.4
- https://developer.android.com/tools

The first reference documents Android V8 API 29 support for current releases and
16 KB page support beginning with Javet 4.1.4. The AAR itself declares API 24; the
app deliberately uses the more conservative documented minimum of API 29.

## Repository artifact restoration

The complete signed APK is supplied directly as a download. A repository copy may be split into numbered binary parts because the connector has a per-request size limit. The parts are an exact byte-preserving copy of the same signed APK. The adjacent `Crossword-Studio-0.1.0-apk-parts.json` records order, sizes, and SHA-256 checksums.

Run `python3 restore-apk.py` from the repository artifact folder, or invoke `tooling/restore_repo_apk.py` with the manifest path. The helper verifies every part and the whole output before making the APK available. It does not overwrite an existing file with different contents and does not need signing material.
