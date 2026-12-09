# Wave 1, second start (December 9, 2026): rules for every helper

You are one of ten helpers working side by side on CrossStudio 1.1.0, an Android crossword construction app (native Java, programmatic views, an embedded JavaScript fill engine). The owner is Jon. The coordinator (the session that started you) integrates everyone's work afterwards. Your own assignment is the other file named in your prompt. This file applies to all of you.

## What controls

1. `docs/PLAN-1.1.md` is the owner's specification. Read the sections your assignment names, in full. It wins over older documents.
2. `wip-1.1/README.md` section 3 holds the decisions already taken (the lock model D1 to D15), section 4 the earlier wording of the assignments, section 5 the defects two reviews reproduced (S1 to S3 are fixed since; C1 to C10 are open and are assigned in this wave).
3. `AGENTS.md` is the engineering contract of the repository. `HANDOFF.md` (top section and phase table) says where the work stands.

## Where you work

- Only in your own worktree, `/home/user/wt/<name>`, on its local branch `wt/<name>`. It is already created and merged with the current branch.
- Never write in `/home/user/CrossStudio` (the coordinator's checkout) or in another helper's worktree. You may read them.
- Never push. Never call GitHub. Never edit `HANDOFF.md`, anything under `wip-1.1/`, or another repository.
- Do not start helpers of your own (no Agent or Task tool).
- Stay inside the files your assignment gives you. When an edit outside them is unavoidable, keep it minimal and list it in your notes and report: another helper is editing those files right now and the coordinator has to merge both.

## Saving your work (an interruption must not lose it)

- Keep a notes file at the worktree root, `NOTES-<name>.md`: start time (`date -u`), what is done, decisions and why, measurements with the command that produced them, open questions, every edit outside your own files. Update it as you go, not at the end.
- Commit on your branch at every stage that compiles and passes its tests, notes file included. If you must stop with something unfinished, commit it too and say in the commit message that it is work in progress and what is broken.
- Every commit message ends with these two lines:

  ```
  Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_01BDNyddnDDuueh59GQk1N8L
  ```

- Your final message is the complete report (see the end of this file). The coordinator may never see it if the session is interrupted, so the notes file must hold the same facts.

## Tools in this session

- Node 24.22.3: `export PATH=/home/user/tools/node-v24.22.3-linux-x64/bin:$PATH` (the system Node is older and rejects the test flags).
- `.build-tools` in your worktree is a link to the shared tool cache. Do not delete it. It is ignored by git.
- `bash tooling/cloud_session.sh compile` compiles the app and the host tests in a few seconds.
- `python3 tests/run_java.py` runs the Java model suites. A new suite is added to the `tests` list in that file.
- `node engine/build.mjs` builds `engine/dist/crossword-engine.js` (not tracked by git); engine tests: `node --test --test-isolation=none engine/tests/<file>.test.mjs`.
- `bash tooling/cloud_session.sh check` is the whole host suite (engine tests, model suites, exports, six Javet harnesses, the frozen traces; about five minutes on an idle machine, longer now). Run it once, at the end, and say plainly in the report if you did not or if anything failed.
- There is no Android SDK, emulator or APK build here (dl.google.com is blocked). Java compiles against the Android API 36 classes only; views cannot be drawn in the model suites. What needs a device is checked later in GitHub Actions. Do not claim something was seen on a screen unless you saw it.
- Java prints "Picked up JAVA_TOOL_OPTIONS" lines; ignore them.
- Four cores and 15 GB are shared by ten helpers. Run at most two heavy processes at a time, never leave a process running when you finish, and keep a foreground command under about eight minutes (longer jobs go to the background with their output in a file). A timing-sensitive test that fails under load is rerun alone before you conclude anything. Wall-clock timings on this machine are indicative only. For solver comparisons use `engine/tools/bench.mjs --clock cpu`, which gives every search the same amount of computing however busy the machine is.

## Rules that are never relaxed

- Never use an em dash (U+2014), in code, comments, interface text, notes or messages.
- Never invent a result. Every number you report comes from a command you ran in this session. Say what you did not run or could not verify.
- Do not weaken, skip or delete a test to make it pass. A test that changes because behavior changed on purpose gets a comment that says why, and stays at least as strict.
- A search that ran out of time proves nothing. Only an exhaustive search proves that something is impossible.
- Requests without `"solver":2` run the 1.0 search and must behave exactly as before: 46 frozen fixed-seed traces are checked by the host suite. The Legacy / fast path keeps the exact 0.4.1 command shape.
- Saved projects from 1.0 must open without losing letters, clues, history, ratings or settings.
- No new libraries, no new network calls, no credentials or signing material in any file, nothing downloaded except what your assignment names.
- Interface text follows the owner's rule "Do the thing, don't narrate the thing": compact labels, icons with content descriptions, counts and results. No explanatory paragraphs, no routine success toasts. Keep actionable errors, confirmations of destructive steps and consent text at the point of choice.
- The app is Java 8 source level (compiled with ecj `-8`), views are built in code (no XML layouts), style is dense. Match the file you are in.

## The engine contract in brief (read the code for detail)

- One entry point, `CrosswordEngine.command(JSON)`, dispatched in `engine/src/adapter.js` (`dispatch`). `engine/API.md` documents 1.0; the 1.1 additions are not written there yet (the CONTRACT helper is writing them), so read `start`, `startFill2`, `syncFill2`, `snapshot` and `policySnapshot` in `adapter.js`, and the tests `engine/tests/fill2.test.mjs`, `policy.test.mjs`, `curated.test.mjs` and `fill2-brute.test.mjs` for usage.
- A `start` request with `"solver":2` uses the 1.1 search (`engine/src/fill2.js`, `engine/src/fillrun.js`): `cells` holds blocks and locked letters only (hard); `hints` (same shape, or `warmSolution`) holds the letters now shown, which the search may keep or replace; `reroll:true` ignores them; `required` lists words that must appear as whole answers (strings or `{word, direction, slots}`); `policy` is `{pangram, duplication: off|prefer|require, intensity: quick|balanced|best|deep, budgetMs, allowedRepeats}`; the vocabulary is `minScore` plus `familiarOnly`, or `"profile":"curated"`; `banned` and `ratings` as in 1.0.
- States: `searching` (with `filled` once a fill exists), `complete`, `impossible` (a proof exists; diagnostics say why), `no_completion_found` (the allowance ran out; not a proof), `invalid_grid`, `cancelled`. `policyState` and `policy` (the report: `pangram`, `duplication` with repeat families, `qualifies`) describe the requirements.
- The repeat report lists families (`engine/src/policy.js`, `repeatFamilies`): one family per repeated word with every answer in it, a kind (strict, allowed or advisory) and a reason. Print a real report with Node before you write code that reads one.

## Your report (final message, and the same facts in the notes file)

1. What you did, by file.
2. What you verified and how: the commands and their results (counts, pass or fail). What you did not verify.
3. What is not done, and known defects in what is done.
4. Every edit outside your own files.
5. Decisions you took that the coordinator should confirm, and anything another helper's work must match (names, keys, shapes).
6. The last commit id on your branch and whether `bash tooling/cloud_session.sh check` passed on it.
