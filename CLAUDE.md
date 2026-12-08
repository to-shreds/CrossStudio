# Instructions for Claude

Follow AGENTS.md. It is the controlling engineering contract for this repository, whichever assistant is working.

Before any work, read HANDOFF.md, then `to-shreds/ProjectStatus/projects/crossword-studio/STATUS.md`. The source in this repository controls substance; STATUS.md controls readiness and next steps. The release plan is docs/ROADMAP.md.

## Merge authorization

Jon has given standing authorization, stated December 7, 2026: when he has asked Claude to build, repair, add, delete or change code in this repository, Claude may merge the pull request it opened for that work into main without asking again. Merge only after every required check on the pull request has passed, and read the merged main ref back afterward. This covers only pull requests Claude opened for work Jon requested; it does not cover other people's pull requests or pull requests Claude opened on its own initiative.

Session notes:

- `gh` GraphQL commands such as `gh pr` and `gh release view` may be blocked in Claude cloud sessions. Use the REST API instead, for example `gh api repos/to-shreds/CrossStudio/releases` or `gh api repos/to-shreds/CrossStudio/pulls -f title=... -f head=... -f base=main`.
- Actions secrets cannot be listed or read from a session. Signing happens only inside the release workflow.
- Android builds, emulator tests and signing run in GitHub Actions. Host checks (`bash tooling/check_host.sh`) can run in a session after `python3 tooling/bootstrap.py`.
- Never use an em dash (U+2014) in anything written here.

## Project status tracking (required)

Jon's standing rule, stated December 8, 2026: every time Claude changes this repository (code, configuration, documentation, instructions, builds, deployments or releases), Claude also updates the matching project in `to-shreds/ProjectStatus`. This is required, not optional, and small changes are not exempt.

- Which project: `projects/crossword-studio/STATUS.md`. If the change also touches a part another project tracks (search `projects/*/STATUS.md` for this repository's name), update that project too.
- Before starting, attach `to-shreds/ProjectStatus` to the session if it is not already attached, and read the project's `STATUS.md`.
- After the change is verified, and merged or deployed where that applies, update this repository's `HANDOFF.md` if it has one and the continuation state changed. Then update the project's `STATUS.md` as the final step, following ProjectStatus's `README.md` and `CLAUDE.md`: the file ends with `## Plain-English Status` and exactly one `PROJECT_STATUS_FINAL:` line.
- If the update cannot be made, say so plainly in chat. Never report it as done until the change is on ProjectStatus's `main` branch.
