# Wave 2 (December 9, 2026): what changed since wave 1

Read `00-common.md` first; every rule there still holds. This file lists the differences.

## State

- Wave 1 is merged into the coordinator's branch. Your worktree `/home/user/wt/<name>` on local branch `wt/<name>` starts from that merged state. The host check passed on it (134 engine tests, 19 model suites, six Javet harnesses, 46 frozen traces).
- Each wave 1 helper's notes are in `wip-1.1/notes/NOTES-<name>.md`: decisions, shapes, names, known limits. Read the ones your assignment names before you design anything. `engine/API.md` now documents the 1.1 engine additions (sections "1.1 additions" and "Required Words").
- Four helpers work side by side in this wave: SOLVER2 (engine search only), REQUIRED (Required Words screen and its model), LIVE (grid screen: live repeat marks, status row, small-screen layout), MENU (accordion menu, narration removal, Settings and Help). Each brief names the files it owns. `MainActivity.java` is shared: stay inside the methods your brief gives you and list every other line you touch.

## Tools added in wave 1

- `bash tooling/ui_shots.sh [scenario[@device] ...]` renders the real screens on the host (Robolectric, real engine) into `build/ui-shots/` as PNG plus a text dump with layout checks (`ELLIPSIZED`, `CLIPPED`, `CUT OFF`, `NO LABEL`). Read `tooling/ui_host/README.md`. Devices: `phone` (412 x 915 dp), `narrow` (360 x 640), `land`, `bigfont`. Add a scenario for every screen you build or change (`tooling/ui_host/java/.../Scenarios.java`), run it, and open the PNG with the Read tool before you describe the screen. A host render is not a device: say "host render" in your notes.
- `java -cp build/model-regressions:.build-tools/json-20240303.jar:.build-tools/javet-6.0.4.jar:.build-tools/javet-v8-linux-x86_64-6.0.4.jar com.jon.crosswordstudio.EngineFlowCheck .` runs the app's own request code against the real engine (after `node engine/build.mjs` and `python3 tests/run_java.py`). If you change a request shape, record again with `record` (see the file's header) so `FillFlowTest` replays the new exchange.
- `engine/tools/bench.mjs --clock cpu` and `engine/tools/bench-evaluate.mjs` as before; `engine/tools/gallery-audit.mjs` (gallery audit); `engine/tools/quality-fixtures.mjs` (regenerate `fixtures/quality-1.1/reviews.json` after an engine change that alters reports, then `python3 tests/run_java.py`).

## Rules that differ from wave 1

- Do NOT run `bash tooling/cloud_session.sh check`. The coordinator runs it once after merging. Run instead: `bash tooling/cloud_session.sh compile`, `python3 tests/run_java.py`, the engine test files your change can affect, `EngineFlowCheck` if you touch requests, and `bash tooling/ui_shots.sh` for your screens. Say in the report exactly which of these you ran.
- The machine has four cores for four helpers and a benchmark. At most one heavy process each (SOLVER2: two). Never leave a process running when you finish; `ps` before your final message.
- Work economically: read what you need, build, verify, stop. No survey documents, no exploratory rewrites of code you do not own.
- The notes file is `NOTES-<name>.md` at your worktree root, as before. Commit per stage.
- Interface rule, restated by the owner: "Do the thing, don't narrate the thing." Anything you add has compact labels and no explanatory sentence. An explanation belongs only where a person must choose with consequences (a destructive step, a consent).
- Labels other work relies on (the device test script and the host scenarios find controls by text): keep these exactly unless your brief tells you to change them, and list every label you add or change in your report: "Menu", "New fill", "Undo", "Redo", "Zoom", "Hide keys", "Show keys", "Repair", "Words", "Clues", "Keep word", "Delete word", "Settings", "Puzzle quality", "All clues", "One clue", "Use this layout", "Show all", "Filters and sort", "‹ Grid".
