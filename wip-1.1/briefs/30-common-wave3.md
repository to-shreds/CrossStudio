# Wave 3 (December 9, 2026, from 20:30 UTC): review and release preparation

Read `00-common.md` and `20-common-wave2.md` first; every rule there still holds unless this file changes it. This file lists the differences.

## State

- Waves 1 and 2 are merged. Your worktree `/home/user/wt/<name>` on local branch `wt/<name>` starts from the commit that adds these briefs (the wave 2 checkpoint b4a0a44 plus the release benchmark plan). On b4a0a44 the host check passed: 140 engine tests, 22 model suites, export checks, six Javet harnesses, 46 frozen traces; `bash tooling/ui_shots.sh` rendered 19 of 19 scenarios with no layout finding.
- What every earlier helper did and decided is in `wip-1.1/notes/NOTES-*.md`. Read the ones your assignment names.
- Three helpers work side by side: REVIEW-ENGINE (engine and benchmark tools), REVIEW-APP (the app's model, screens and the plan's acceptance points), ANDROID (device test scripts, workflows, version, APK pins). The files each owns are in its brief. Nobody else edits them.

## The release benchmark is running on this machine

- The coordinator's benchmark (`tests/evidence/1.1/release/PLAN.md`) runs detached from `/home/user/work/release/` (three processes now, more later). Its numbers use the CPU clock, so your work does not distort them, but it makes the machine slow: wall-clock timings here mean nothing, and a timing-sensitive test that fails is rerun alone before you conclude anything.
- Never touch `/home/user/work/release/` (except the one script REVIEW-ENGINE's brief names) or `tests/evidence/1.1/release/`, and never stop a process you did not start.
- At most one heavy process of yours at a time. No benchmark runs of your own beyond short probes (a few layouts, two minutes of CPU at most).

## Commits

Every commit message ends with these two lines (the model changed since waves 1 and 2):

```
Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01BDNyddnDDuueh59GQk1N8L
```

## How to fix what you find

- A defect is fixed only with a test that fails before the fix and passes after it, in the same commit, and only inside the files you own. If the fix belongs in a file someone else owns, describe it (file, line, what to change, the failing test) in your notes and report; do not edit it.
- Small and certain beats broad: no refactoring, no renames, no style changes, no tuning. When a finding is real but the fix is uncertain or large, report it with a reproduction instead of fixing it.
- Behavior the owner asked for (`docs/PLAN-1.1.md`) wins over what an earlier helper decided; quote the plan line when you say a decision is wrong.

## Report

As in `00-common.md`, plus a findings table: id, severity (blocker: wrong data, lost work, a false proof, a crash; major: a plan requirement missing or a visible wrong result; minor: everything else), where (file:line), how you showed it (command or test), and fixed (commit) or open.
