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
