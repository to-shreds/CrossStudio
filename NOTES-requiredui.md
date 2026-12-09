# NOTES-requiredui (REQUIRED helper, wave 2)

Started: Wed Dec 9 17:40:59 UTC 2026 (`date -u`). Worktree `/home/user/wt/requiredui`, branch `wt/requiredui`, base 72b31b0.

Assignment: `wip-1.1/briefs/22-required.md` with `00-common.md` and `20-common-wave2.md`.

## Status

- [x] Stage 0: read the briefs, plan section 6, HANDOFF section, API.md "Required Words", NOTES-required, NOTES-foundation, NOTES-quality (what other work must match), `tooling/ui_host/README.md`.
- [x] Baseline before any change (17:50 UTC): `node engine/build.mjs` (bundle 426111 bytes), `bash tooling/cloud_session.sh compile` "Compiled 71 sources.", `python3 tests/run_java.py` 19 suites pass.
- [x] Stage 1 (18:10 UTC): model `RequiredWords.java`, `Puzzle` and `ProjectStore` fields, `FillRequest` required field. Compile "Compiled 72 sources.", `python3 tests/run_java.py` 19 suites pass (an empty list changes no request, so the recorded `FillFlowTest` exchange replays as before).
- [x] Stage 2 (18:25 UTC): recorder `tests/RequiredEngineCheck.java` (19 scenes against the real engine in host Javet: 179 checks, 30 searches in 27 s, 34 s in all), fixture `tests/fixtures/required/exchange-15.json` (48 calls, 574036 bytes), `tests/RequiredWordsTest.java` added to `tests/run_java.py` (131 assertions on the model and saving, 378 on the recorded exchange). 20 suites pass.
- [ ] Stage 3: `EngineController` planner calls, `RequiredWordsScreen.java`, `MainActivity` hooks
- [ ] Stage 4: host scenario `required`, pictures on `phone` and `narrow`
- [ ] Stage 5: final verification and report

(The sections below are filled in as the work goes on.)
