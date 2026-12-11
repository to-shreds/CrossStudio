# Private build and release automation

CrossStudio PR #20 proved that marking a private PR ready starts CircleCI and that GitHub reports the result against the correct revision. Its pilot also scheduled two jobs for one event. The development configuration removes the probe and defines two mutually exclusive workflows. A PR-ready milestone schedules one Android machine that checks the recovered source, host tests, unsigned package, native upgrade, authoring and PDFs. A private release uses a separate trusted-main workflow. [Verified pilot](https://github.com/to-shreds/CrossStudio/pull/20)

## Milestones and releases

Keep the verified GitHub App trigger on “PR marked ready for review”. Agents keep ordinary work in draft and check the Free plan and remaining credits before starting a milestone. GitHub Actions retains its existing verification commands as a manual fallback.

With an authenticated CircleCI connection, an agent can run `python3 tooling/circleci_pipeline.py BRANCH`. For a production-ready main revision the release command is `python3 tooling/circleci_pipeline.py main --release`. It resolves the verified project, its GitHub App definition and GitHub's exact branch head. It reuses an already successful or active workflow on that revision, then monitors its conclusion. Use `--resume PIPELINE_ID` after a connection interruption. The API parameter pins the expected commit at checkout.

The release first passes the complete unsigned suite and five benchmark trials. Only the dependent main-branch job receives the organization's restricted `crossstudio-private-release` context. Scope it to the private CrossStudio project, trusted main API releases and no SSH reruns, using CircleCI organization restrictions. It needs the original encrypted backup `CROSSSTUDIO_SIGNING_ZIP_B64` and a repository-scoped `GH_TOKEN` with private release write access. The runner verifies its public certificate against the original fingerprint. Organization credentials are provisioned through the provider's secret store.

On a disposable QA emulator, `tooling/android_smoke.py --phase` can repeat the online clue, offline clue, direct 1.1.1 upgrade or historical upgrade checks independently. Each phase writes a distinct JSON receipt. The signed job requires the complete suite, including an export that resumes after Android restarts the app in the system file picker.

The signing gate downloads and hashes the published 1.0.0, 1.1.0 and 1.1.1 APKs. It exercises a direct install over 1.1.1 and a separate migration via the pinned unpublished 1.1.2 fixture. It signs the dual-ABI APK, checks package identity, upgrades, authored data and clean install. The private candidate and stable release are assembled as drafts. The job downloads, hashes and inspects the exact uploaded files before publishing, then repeats readback. A retry can resume a draft and validates an existing candidate against the commit and reproducible source archive.

The current plan balance, secure release context and an actual signed build must be verified in the connected CircleCI organization. ProjectStatus records the latest verified execution and publication. [Project status](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/STATUS.md)
