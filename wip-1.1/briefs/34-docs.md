# DOCS: the 1.1.0 documents

Worktree `/home/user/wt/docs`, branch `wt/docs`, notes `NOTES-docs.md`. Read `00-common.md`, `20-common-wave2.md` and `30-common-wave3.md` first (their rules hold: no em dash, every fact checked against the code or a notes file, commit per stage with the Opus trailer, at most one heavy process).

You own: `README.md`, `docs/ROADMAP.md`, `docs/RELEASE-1.1.0.md` (new), `docs/VERIFICATION.md`, `docs/CLUES-AND-AI.md`, `docs/QUICK-START.md`, `engine/API.md` (only to correct what is wrong or missing about 1.1), `tests/evidence/1.1/README.md`. Nothing else.

## Why

1.1.0 is built, reviewed and frozen. Jon reads the release notes on his phone to decide whether to update and what changed; the other documents are the record a later session works from. Everything in `docs/PLAN-1.1.md` that was built must be described accurately, and everything that was not built, or only partly, must be stated plainly, not hidden.

## Sources (read these; do not guess)

- `docs/PLAN-1.1.md` (what was asked), `HANDOFF.md` top section (what was done, by wave), `wip-1.1/notes/NOTES-*.md` (each piece: what it does, decisions, limits, measurements), especially `NOTES-review-app.md` (the acceptance table: met / partly / missing, and findings R3 to R6) and `NOTES-review-engine.md`.
- The code for anything a sentence claims (labels, defaults, numbers). The labels Jon sees are in `MenuModel.java`, `SettingsScreen.java`, `RequiredWordsScreen.java`, `MainActivity.java`, `QualityScreen.java`, `ClueListView.java`, `ClueEditorView.java`, `AppearanceScreen.java`. Defaults are in `FillSettings.java` and `Puzzle.DEFAULT_PROFILE`.
- `docs/RELEASE-1.0.0.md` is the model for tone and form: plain English for a phone owner, a bold lead-in per feature, no internal names, then "Verification and limits".

## What to write

1. **`docs/RELEASE-1.1.0.md`**: what is new and changed for Jon, by feature, in the 1.0 form: the lock model and padlock (ordinary fill is expendable; explicit locks and placed theme answers are protected; what happens to his 1.0 puzzles on update, exactly as the lock migration does it); Curated words and the fresh-install default (his explicit Clean choice is kept); the new fill search (no numbers yet); Required Words; repeated-word families and live marks; the compact status row and collapsible menu, New fill at the top, Delete word and long-press backspace; appearance and density per view; All clues dense view and automatic NYT references (opt-in, what is sent, the cache and clearing it); Puzzle Quality overview; the gallery marks; removed narration. Then installation (versionCode 7, original certificate, installs over 1.0.0). Then "Verification and limits": leave the benchmark and device-test paragraphs as clearly marked placeholders (`<!-- RESULTS: benchmark -->`, `<!-- RESULTS: device -->`) that the coordinator fills, and write the limits that are already known: every "partly" or "missing" row of the acceptance table that a user would notice, findings R3 to R6 in plain words, anything a notes file says was not verified. Keep it short enough to read on a phone; the detail goes to VERIFICATION.md.
2. **`docs/VERIFICATION.md`**: a new section "1.1 checks" in the style of the existing ones: host checks with their counts (from the HANDOFF and notes: engine tests, model suites, harnesses, frozen traces, host renders), the three reviews and what they found, the release benchmark method (point to `tests/evidence/1.1/release/PLAN.md`; results placeholder `<!-- RESULTS: benchmark tables -->`), the gallery audit method (placeholder for counts), and the device test (placeholder).
3. **`tests/evidence/1.1/README.md`**: add a section for `release/` (the plan, the raw results the coordinator will add, the judged summaries) and correct the sentence that says the release benchmark runs on GitHub: it runs in the cloud session with the CPU clock, as `release/PLAN.md` says, because the owner chose that.
4. **`README.md`, `docs/ROADMAP.md`, `docs/QUICK-START.md`, `docs/CLUES-AND-AI.md`**: bring each up to date with 1.1 (what the app does now, where the controls are, what the reference lookup sends and when). ROADMAP: mark what 1.1 delivered and list what remains after it (from the acceptance table, the findings and the fill gaps named in HANDOFF and `NOTES-solver2.md`), without promises.
5. **`engine/API.md`**: read it against `engine/src/adapter.js` for the 1.1 operations and fields; fix only errors and omissions.

Interface names in the documents must match the app's labels exactly. Where the plan and the code differ, the code is what shipped: describe the code and list the difference as a limit.

Checks: `grep -n $'—'` on every file you touch must print nothing; every relative link you add must point to a file that exists. No build or test is needed unless you change `engine/API.md` code samples.

Time: about 75 minutes. Report the list of placeholders the coordinator must fill and every statement you could not verify.
