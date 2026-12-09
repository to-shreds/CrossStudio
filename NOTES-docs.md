# NOTES-docs (wave 3, DOCS helper)

Start: Wed Dec  9 21:08:42 UTC 2026. Worktree /home/user/wt/docs, branch wt/docs, base fe33e7e.

## Owned files

README.md, docs/ROADMAP.md, docs/RELEASE-1.1.0.md (new), docs/VERIFICATION.md, docs/CLUES-AND-AI.md, docs/QUICK-START.md, engine/API.md (1.1 errors and omissions only), tests/evidence/1.1/README.md.

## Progress

- [x] Read sources (PLAN-1.1, HANDOFF top, notes review-app, review-engine, android, foundation, menu, live, requiredui, clues, gallery, grid, quality, solver2; code labels in MenuModel, SettingsScreen, MainActivity, FillFlow, FillProposal, QualityOverview, AppearanceScreen, ClueEditorView, ReferencePanel, LayoutAudit; Puzzle.migrateLocks, DEFAULT_PROFILE, FillSettings defaults) 21:08 to 21:13
- [x] RELEASE-1.1.0.md (21:14, commit 32024ff): every label checked in the sources named in Decisions; placeholders `<!-- RESULTS: gallery audit -->`, `<!-- RESULTS: benchmark -->`, `<!-- RESULTS: device -->`
- [x] VERIFICATION.md "1.1 checks" (21:17, commit 5f7711d): placeholders `<!-- RESULTS: host check on the release commit -->`, `<!-- RESULTS: benchmark tables -->`, `<!-- RESULTS: gallery audit counts -->`, `<!-- RESULTS: device test -->`
- [x] tests/evidence/1.1/README.md (21:17, commit 4368407): section `release/` added; both sentences that put the release benchmark on GitHub corrected (cloud session, CPU clock, owner's choice per HANDOFF "Benchmarks therefore run in the cloud session (Jon's answer of December 9)"); placeholder `<!-- RESULTS: release file list -->`
- [x] README (21:20): 1.1 title, intro (only locks stay fixed), version summary, bullets for locks, Required words, repeats, status row, word lists, Deep search, Appearance; removed the 1.0 sentences that became false ("Your entered letters stay fixed", typed and theme answers protected by default, the Repair highlight setting, "107 include checked starter fills"); download line kept on 1.0.0 with placeholder `<!-- RESULTS: 1.1.0 download link -->`; Curated CC0 rule files in licenses.
- [x] ROADMAP (21:20): "Release 1.1.0" with what was delivered; new section "After 1.1" (fill gap, generate.js long steps, R3, R4, R6, R5, Required words screen limits, theme workshop narration, RE-4, unchecked device items); "after 1.0" section marked as written for 1.0.
- [x] QUICK-START (21:22): status row proposal and Deep search, Required words (cap 40, More, word limits, Legacy / fast and Improve/Repair exceptions, Lock on Apply), repeats drill-down from the status row, word list default for a new install and inheritance, Puzzle quality seven areas with state symbols, clue reference switches, theme current-grid plan replacing unlocked letters (R3), Appearance resets and All clues density. MenuTest reads this file: rerun `python3 tests/run_java.py` exit 0, 22 suites, MenuTest 1180 assertions (was 1178; the count grows with the Menu paths the guide names), VERIFICATION.md updated to 1,180.
- [x] CLUES-AND-AI (21:22): clue views (One clue, All clues, densities), lookup request exactly as in ReferenceTools.attempt (GET, Accept, User-Agent, 10 s / 15 s, no redirects), the two opt-in switches and the one notice, inline panel, debounce 400 ms, two in flight, pause rules (ReferenceLookup.finish), size bounds (2,000,000 bytes, 5,000 rows), cache 150 answers / 30,000 rows in memory only, opt-out abandons requests; verification paragraph for 1.1 (ReferenceLookupTest 69,800, stand-in transport render, no live request in 1.1).
- [x] engine/API.md (21:24), checked against `engine/src/adapter.js` (`start`, `startFill2`, `beginPolicy`, `snapshot`, `candidates`, `dispatch`, `opProfile`), `engine/src/policy.js` (`POLICY_DEFAULT_MS`, `normalizePolicy`, `policyState`), `engine/src/fillrun.js` (stages), `engine/src/required.js` (`requiredHomeDiagnostic`, planner vocabulary), `engine/src/improve.js`, and the list in NOTES-contract.md line 153. Fixed: `settle` row (FOUNDATION implemented it: complete fill that passes validateWitness kept at `start`, phase `settled`); "`start` never returns a fill"; `phase` values (`settled`); diagnostics table gains `because` and the row `required_locked_elsewhere`; `validation.failures` gains `required-misplaced:WORD`; a malformed `required` list leaves the earlier search running; `candidates` request `cells` and its refusal shape; which words `candidates` leaves out; `requiredCheck` no longer said to select a vocabulary (it uses `useProfile` and the next op reselects through `opProfile`; it changes neither the session profile nor a running request); `improveStart` keeps the letters of `cells` (1.1 app sends locks and shown required squares, `FillRequest.improve`). Every op in `dispatch` is named in API.md (grep, 34 ops). Not added: a section on `fixtures/layout-audit.json` (NOTES-gallery item 8), which is an app asset, not an engine operation.

## Decisions

- RELEASE-1.1.0.md follows RELEASE-1.0.0.md: bold lead-in per feature, then installation, then "Verification and limits". It is longer than 1.0's (about 1,900 words against 1,300) because 1.1 has thirteen user-visible changes.
- Facts and where they come from: lock migration from `Puzzle.migrateLocks` (Puzzle.java:612) and `enteredWord` (Puzzle.java:486); fresh-install word list `Puzzle.DEFAULT_PROFILE` = Curated, applied only when no saved puzzle exists (MainActivity.java:120), new puzzles inherit (`openNewPuzzle`, `inheritVocabulary`, also in 1.0.0); 1.0 request shape only when both requirements Off and Balanced (`FillSettings.Resolved.legacy`, `FillRequest` line 123); Deep 180 / 300 s (`FillSettings.deepSeconds`); Required words cap 40 and labels (NOTES-requiredui); repeat marks and status row (NOTES-live, FillFlow.label); All clues 31 / 16 and 18 / 9 rows (NOTES-clues, ClueAppearanceTest); density fallback (ClueAppearance.java:62 to 69); clue lookup (ReferenceLookup.java:39 to 44, ReferenceTools.disclosure and about); Quality areas (QualityOverview.java:381 to 673), states (CheckState.java); gallery marks (LayoutAudit.java:46 to 53); Appearance groups and presets (Appearance.java:58, 265); version 1.1.0 / 7, minSdk 29 (AndroidManifest.xml), ABIs (build_apk.py default).
- Curated size "about 97,000" from HANDOFF (96,966, 97,180 with corrections); Familiar "about 65,000" (64,831 eligible, frozen traces); Clean "about 120,000" (120,264, HANDOFF line 138). Examples OBOE, EPEE, QUIP, ZITI, JINX are on the `[restore]` list of data/curated-rules.txt.
- Known limits in the release notes: R3, R4, R5, R6 (NOTES-review-app), acceptance rows 6.6, 6.7, 6.10, 6.16, 7.1, 7.12, 5.13; fill limits from NOTES-solver2 (themeless layouts lacking Q J X Z, themeless-15-022 no Curated fill known, sunday-21-023 and -031 proved without a Curated fill) written in plain words without layout names; clue lookups tested only against a stand-in transport (NOTES-clues); managed AI still not exercised (CLUES-AND-AI.md).

## Measurements

- 21:16 `nice -n 10 python3 tests/run_java.py` on this worktree (code of fe33e7e, only documents changed): exit 0, 22 suites pass, 18 s wall. Counts quoted in VERIFICATION.md: LockModelTest 2290; FillFlowTest 345 and 698; PolicyTextTest 24; PolicyReportTest 14983; QualityOverviewTest 20083; LiveRepeatsTest 3247; ReferenceLookupTest 69800; ClueAppearanceTest 49168; AppearanceTest 102800; LayoutAuditTest 118487; MenuTest 1178 (33 actions under 6 headings, 29 from 1.0); RequiredWordsTest 131 and 378; OnePointZeroTest 6960; RepairTest 742. Output in /tmp/docs-runjava.txt (not committed).
- Host scenarios registered in `tooling/ui_host/.../Scenarios.java`: 21 (grep of `add("`).

## Unverified statements

## Placeholders for the coordinator

## Edits outside owned files

None.
