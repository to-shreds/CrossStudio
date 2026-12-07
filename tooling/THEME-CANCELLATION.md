# Native theme cancellation verification

`V8ThemeCancellationTest.java` loads the production JavaScript engine, production dictionary, Familiar vocabulary assets and default exclusions into the host Javet native runtime. It starts a genuine theme placement search, interrupts a `themeStep` through native `terminateExecution` from another Java thread, and reuses the same V8 context for ordinary fill.

The synchronization hook wraps `Date.now` and returns its real timestamp unchanged. Its only added effect is a one-shot Java callback after six clock calls while the real theme step is executing. The harness checks that native termination occurred before the active call returned. It does not substitute an artificial busy loop for the theme search.

Two cycles exercise ordinary recovery using the reviewed 15×15 and 21×21 rebus fixtures. Both preserve the manually entered ordinary letter, the existing multi-letter rebus and every other fixed token. Each completion must pass the engine’s independent witness validation. Subsequent old theme-step, theme-snapshot and ordinary-step requests must fail or be marked stale without changing the new completion.

## Recorded result

The final recorded run passed both cycles, with 78 validated entries on 15×15 and 144 on 21×21. The rebus tokens were `OCKET` and `RATE`. Both interrupted theme calls had zero completed theme steps when termination was observed. The same native V8 context remained usable after each interruption, and stderr was empty.

Observed time from the Java thread’s termination request to verified ordinary recovery was 40 ms for the 15×15 cycle and 11 ms for the 21×21 cycle in this run. These are host observations, not Android phone measurements or response-time guarantees. The fixtures supplied already reviewed warm witnesses to make the recovery assertion deterministic; this does not measure cold fill speed.

`theme-cancellation-validation.json` contains the actual run result, timestamp and SHA-256 hashes of the tested engine, vocabulary inputs, fixtures and harness. The tested engine SHA-256 is `d2836f436177a331d4e074ecf004d3e6210a6c6c9e9853b4507fddb815887866`.

## Reproduce

Run from the Crossword Studio project directory after the normal tooling bootstrap:

```sh
java -jar .build-tools/ecj-3.40.0.jar -8 -encoding UTF-8 -cp .build-tools/javet-6.0.4.jar -d build/theme-cancellation-host tooling/V8ThemeCancellationTest.java
java -cp build/theme-cancellation-host:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar V8ThemeCancellationTest
```

This test uses its own class-output directory and does not touch the Android build output. It verifies the engine’s native cancellation and recovery path directly. Android view lifecycle and `EngineController` callback delivery remain separate device checks.
