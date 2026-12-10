# tooling/ui_host: see the app's screens without a phone

A development tool. It starts the real `MainActivity` on the host JVM (Robolectric 4.17, Android 16
framework classes, the native graphics runtime), runs the real fill engine through host Javet, drives
the app by the labels a person sees and writes a PNG and a text dump of each screen. It is not part
of the app, of the host check or of a release, and it does not change the app's runtime code.

## Run it

```
bash tooling/cloud_session.sh setup        # once per session
bash tooling/ui_shots.sh                   # every scenario on the default phone, into build/ui-shots/
bash tooling/ui_shots.sh --list            # the scenarios
bash tooling/ui_shots.sh all-clues settings@narrow clue@land+bigfont
bash tooling/ui_shots.sh --all-devices grid-21
bash tooling/ui_shots.sh --root /path/to/another/checkout all-clues clue-rows
```

The first run downloads 28 jars (415 MB) from Maven Central into `.build-tools/robolectric/`.
`robolectric-lock.json` pins every URL, size and SHA-256; a jar that does not match is fetched again,
and a wrong download stops the run. Later runs do not use the network. When Maven Central or the
session's proxy answers 429 (too many requests) the tool waits as long as it is told, up to five
minutes at a time, and goes on; a first run can therefore take several minutes more.

| Option | Meaning |
| --- | --- |
| `--root <checkout>` | Render the app sources of another checkout with this checkout's harness. That checkout is only read: its sources are copied to `build/ui-host/<name>/root` here and built there. Output goes to `build/ui-shots/<name>/`. |
| `scenario@device` | One scenario on one device. Without `@device` the `--device` value is used (default `phone`). |
| `--all-devices` | Each named scenario on `phone`, `narrow`, `land` and `bigfont`. |
| `--render software` | Draw with `View.draw` on a plain canvas instead of the device renderer (no shadows). |
| `--isolate` | A JVM per scenario. By default one JVM runs them all and only scenarios it did not finish (a crash, the time limit) are run again on their own. |
| `--heap <MB>`, `--timeout <s>` | JVM heap limit (default 1500) and seconds allowed per scenario (default 300). |
| `--out <folder>` | Where the files go. |

Exit code 0 when every scenario passed, 1 when one failed, 2 when the setup could not be done.
Two runs for the same sources cannot overlap (the second stops with a message); runs with
different `--root` values can.

Devices are words joined by `+`: `phone` (412 x 915 dp, density 2.625, the default), `narrow`
(360 x 640 dp, density 2.0), `land` (landscape), `bigfont` (font scale 1.3), `nobars` (no system bar
insets). A 24 dp status bar and a 24 dp gesture bar are reserved unless `nobars` is given.

## What it writes

- `<name>.png` (with `--<device>` in the name for a device other than `phone`): the screen, every
  window composed in order, dialogs over a dimmed background.
- `<name>.txt`: the laid-out view tree of every window: class, bounds in dp, text, hint, content
  description, text size, line count, visibility and state. It ends with `checks:`, a list of things
  to look at: `ELLIPSIZED`, `CLIPPED` (text taller than its view), `CUT OFF` (a label wider than the
  room inside its view) and `NO LABEL` (a clickable view without text or content description).
- `<name>.measure.txt` for a measurement, `SOURCE.json` (checkout, commit, uncommitted files) and
  `<scenario>-FAILED.png/.txt` for a scenario that failed.
- Logs in `build/ui-host/<name>/run-*.log` (`self` is this checkout).

Always open the PNG before describing a screen; the text dump tells you what is laid out, not what
it looks like.

## Scenarios

`grid-15` (fresh install after the first fill), `grid-15-typed` (typing and the long-press actions),
`grid-21` (a saved 21 x 21), `new-21` (layout gallery, then a new 21 x 21), `menu`, `settings`,
`words`, `all-clues`, `clue` (the single-clue view), `quality`, and the measurement `clue-rows`.
`selftest-missing`, `selftest-crash` and `selftest-popup` test the harness itself (a missing control,
a JVM that dies, a drop-down list) and run only when named.

Saved projects are in `projects/` (written by `make_projects.py` from the reviewed fills under
`fixtures/benchmarks/`): `daily-15` has 46 of 78 clues, one long clue, one clue that contains its
answer and two clues that need review; `daily-15-noclues` and `sunday-21` have none.

The status row and the repeat marks: `repeats` (project `repeats-15`: one clear repeat and two
possible ones; the marks on the grid, then the Repeats drill-down) and `status-long` (project
`missing-15`: six missing letters; the status row, then the Pangram drill-down). Three checks fail
when the app misbehaves: `repeats-live` (the marks follow Dismiss, Allow in this puzzle, Undo, a
typed letter and a deleted letter), `delete-key` (a long press on the delete key, and Delete
word, clear the answer once, in one Undo step, and decline the word for the session only) and
`keys-21` (on `narrow` a 21 x 21 grid starts with the keys hidden, and Show keys and Hide keys
stand once chosen).

### Add a scenario

Add a few lines to the static block of `java/.../uihost/Scenarios.java`:

```java
add("word-ratings", "Word ratings, opened from the menu", ui -> {
    ui.project("daily-15").launch().settle();
    ui.menu("Word ratings");
    ui.snapshotPages("word-ratings", 6);
});
```

Controls are found by their visible text, content description or the hint of an empty field. A
missing control fails that scenario only, with one line:
`FAILED word-ratings@phone: control not found: Word ratings. On screen: [...]`.
Give several names when a label may differ between builds: `ui.tap("All clues", "All Clues")`.

What a scenario can do (`UiHost`):

| Step | Calls |
| --- | --- |
| Before the app starts | `pref(file, key, value)` (the app's file is `"studio"`), `project(name)`, `projectJson(json)` |
| Start and stop | `launch()`, `relaunch()`, `close()` |
| Wait | `waitForFill(ms)` (a complete fill is on the grid), `waitForEngine(ms)` (the engine is idle), `waitForText(label, ms)`, `waitFor(what, ms, check)`, `settle()` (the screen stopped changing), `pause(ms)` |
| Touch | `tap(labels...)`, `tapIfPresent(labels...)`, `longPress(labels...)`, `menu(item...)`, `tapCell(row, column)`, `longPressCell(row, column)`, `back()`, `scrollTo(labels...)` |
| Type | `type("PLANET")` (hardware keys, as the grid reads them), `enterText(label, text)` (a text field) |
| Keyboard | `focus(labels...)` puts the cursor in a text field; `keyboard(heightDp)` reserves the soft keyboard area (a screen that scrolls keeps the focused field in view); `keyboard(0)` removes it |
| Look | `snapshot(name)`, `snapshotPages(name, maxPages)` (scrolls the longest list page by page), `has(label)`, `count(ViewClass)`, `labels()`, `windows()` |
| Measure | `measureRows(name, note)` |

### The All Clues measurement

`bash tooling/ui_shots.sh clue-rows` opens All Clues for the two 15 x 15 projects, with each density
setting (`clueListCompact` of 1.0, `clueDensity` = `dense`, `normal`, `roomy`), and prints how many
rows lie wholly inside the list, without and with a 300 dp keyboard. A row is a child of the scrolling
list that holds a text field. A build that does not read a key shows its default for that line. Use
`--root` to measure another checkout; `clue-rows@narrow` or `clue-rows@bigfont` for other devices.

## What it cannot show

The pictures are close to a phone, not equal to one. Known differences:

- Fonts. Text is drawn with the fonts bundled in Robolectric's native runtime (Roboto). A phone may
  use another system font or weight, so widths and line breaks can differ by a little, and a symbol
  missing from a phone's fonts could still appear here (or the reverse).
- System bars. The status bar and the gesture bar are reserved as insets but not drawn (no clock, no
  icons, no handle); there is no display cutout. Edge-to-edge is in force, as on Android 15 and later.
- The soft keyboard. No keyboard exists. `keyboard(dp)` gives the app the bottom inset a keyboard of
  that height would cause and paints a gray block there. Whether a real keyboard opens, how tall it is
  and how the window animates are not shown. In landscape a phone's keyboard is lower than 300 dp and
  may switch to its full-screen editor, which is not simulated.
- Dialogs and popups. Each is a real window with real content; the harness composes the windows
  itself, with the dimming the window asks for. The window's own shadow, rounded outline and
  animations come from the system compositor and are missing. Toasts are not drawn (they are logged).
  Screens of other apps (file pickers, share sheets, permission prompts) cannot be shown.
- Hardware rendering. The device renderer runs on the CPU. Elevation shadows and hardware layers
  (the grid uses one) are drawn; small differences in anti-aliasing from a GPU are possible. With
  `--render software` there are no shadows.
- The grid (`GridView`) is drawn by its own code, so squares, numbers and letters are right. Pinch
  zoom and dragging are not driven (single taps and long presses only), and there is no haptic
  feedback.
- Touch goes to the window's root view, not through the system input pipeline: no multi-touch, no
  fling, no TalkBack, no rotation of a running activity (`land` starts in landscape).
- Time and speed. The app's clock is paused and moved by the harness, and a picture is taken once
  the view tree is stable, so no animation is caught midway. The engine is the real bundle but runs
  on the host's V8, not on a phone, so speed, and what a search finds within its time limit, differ.
  Fresh fills differ from run to run; the saved projects do not.
- The framework is Robolectric's Android 16 with shadowed system services, not a device image.
  Vendor changes (One UI and others), battery, memory pressure and process death are out of reach.

Final judgment of a screen still belongs on the emulator screenshots in CI and on a phone.

## Files

- `../ui_shots.sh`, `run.py`: fetch, copy the sources, build the engine bundle and assets, compile,
  write the resource archive, run.
- `robolectric-lock.json`: the pinned jars. To change a version, replace the entry and its hashes
  from the `.sha1` and the bytes Maven Central serves; nothing else may be downloaded.
- `build_resources.py`: writes the binary resource archive Robolectric reads, in place of aapt2
  (which is only on Google's Maven host). It supports what this app's resources use and stops with a
  message on anything else.
- `java/.../uihost/`: `UiHost` (the driver), `Scenarios`, `Device`, `Renderer`, `UiShots`, `Main`.
- `standins/`: small stand-ins for the androidx.test monitor classes Robolectric loads
  (see `standins/README.txt`).
- `projects/`, `make_projects.py`: the saved projects.
