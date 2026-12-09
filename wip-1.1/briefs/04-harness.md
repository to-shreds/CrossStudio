# HARNESS: see the app's screens without a phone

Worktree `/home/user/wt/harness`, branch `wt/harness`. Read `00-common.md` first, then `wip-1.1/README.md` section 4 item 3, which is your specification, and the closing paragraph of `docs/PLAN-1.1.md` section 7 (what has to be inspected visually).

## Why this matters

This session cannot run an Android emulator or download GitHub Actions artifacts. Until your tool works, nobody can look at a screen of the app before the release build. Nine other helpers are changing those screens right now.

## Where the work stands

A helper before you was interrupted after about 50 minutes. On your branch (commit ecc09f7, then a merge with the solver fixes) there is `tooling/ui_host/`: `build_resources.py`, a Java host (`UiHost`, `Device`, `Renderer`, `Scenarios`, `UiShots`, `Main`) and stand-ins for a few androidx test classes. It has never been run from a clean checkout. Whether it renders anything is unknown. There is no `tooling/ui_shots.sh` yet, or it is untested.

Start by trying to run it. Judge the approach by what happens, not by how much is written.

## What to deliver

1. `bash tooling/ui_shots.sh [--root <checkout>] [scenario ...]` that, from a clean checkout after `bash tooling/cloud_session.sh setup`, fetches what it needs from Maven Central (pinned URLs and SHA-256 in a lock file; downloads cached under `.build-tools/robolectric/`), builds the app's classes and resources for the host, starts the real `MainActivity` and writes PNG files under `build/ui-shots/`. `--root` renders the app sources of another checkout (another helper's worktree, or the integrated branch), so the coordinator can look at each helper's screens. The app's runtime code is not changed for this.
2. Devices: about 412 x 915 dp at density 2.625 (the default), 360 x 640 dp, landscape, and font scale 1.3.
3. Real assets from `tooling/prepare_assets.py` and, if feasible, the real engine through the host Javet runtime already in `.build-tools` (`javet-6.0.4.jar`, `javet-v8-linux-x86_64-6.0.4.jar`; see how `tooling/V8EngineSmoke.java` loads the engine), so a grid shows a real fill. If the engine cannot run inside the harness, say so and feed the puzzle a recorded fill instead.
4. A small driver API: tap by text or content description, long press, type letters, wait until the engine is idle, set a preference, open a saved project from JSON, `snapshot(name)`; dialogs and menus are capturable.
5. Scenarios that find their controls by text or content description and fail one at a time without stopping the rest: main grid after a fill (15 x 15), main grid 21 x 21, menu, Settings, All Clues, the single-clue view, Puzzle Quality. Other helpers are renaming and moving controls right now, so a scenario must report "control not found: <name>" clearly, and adding a scenario must take a few lines.
6. A measurement scenario for All Clues: the number of rows fully visible in the 412 x 915 dp viewport, with and without a 300 dp keyboard inset, taken from the laid-out view hierarchy. Record the numbers for this branch's code (the 1.0 screens); the plan asks for the 1.1 numbers against them.
7. Fallbacks, in this order, if native graphics do not work here: legacy canvas rendering, then a text dump of the laid-out view hierarchy (class, bounds in dp, text, content description, visibility) for every scenario. The text dump is worth having in any case, next to each PNG: it lets a reviewer check sizes, clipped text and missing content descriptions without looking at pixels.
8. Look at your own PNGs (read the image files) and say honestly what they show: real text and a drawn grid, or blank areas, missing fonts, wrong sizes. A harness that renders wrongly is worse than none if it is trusted, so list every difference from a real device that you know of (fonts, hardware layers, the custom `GridView`, dialogs, the soft keyboard).
9. A short `tooling/ui_host/README.md`: how to run it, how to add a scenario, what it cannot show. No mention of it in the release documents; it is a development tool only and is not packaged in the source archive unless the coordinator adds it.

## Limits

- Keep the JVM heap bounded (for example `-Xmx1500m`); the machine is shared.
- Nothing outside `tooling/ui_host/`, `tooling/ui_shots.sh` and the lock file, except a line in `.gitignore` if needed. No change to app sources, to `tooling/cloud_session.sh` or to the host check.
- Time box: about two and a half hours. If after ninety minutes no real screen has been rendered, switch to the next fallback rather than going deeper.
