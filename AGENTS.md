# CrossStudio engineering

Jon makes product decisions and installs APKs. Own cloud builds, tests, fixes, checkpoints and releases. Use the existing CrossStudio repository (public since December 11, 2026, by Jon's decision) and the private ProjectStatus. No always-on personal machine is available. Obtain approval for additional recurring costs or changes affecting privacy, security or product behavior. Use the smallest required permission. Give a direct link, exact controls and completion check when an owner action is necessary.

## Start and checkpoint

Read HANDOFF.md, RECOVERY.md, README.md, engine/API.md, docs/VERIFICATION.md, docs/ROADMAP.md and the current ProjectStatus README and projects/crossword-studio/STATUS.md. Resolve remote heads and preserve later work. The original 0.2.0 source is 89359af4a8f7152169f77af0280dc031672d2a80. Check read and write access, tools, build inputs, testing, artifact storage and release identity. Demonstrate remote persistence before substantial development.

At each meaningful milestone run the affected checks, record exact evidence and limitations, update HANDOFF.md, commit, push and read the remote ref back. Update and verify the ProjectStatus record after the checkpoint, and after every other change to this repository, however small (see "Project status tracking" in CLAUDE.md). Use a branch and pull request for experiments and incomplete releases. Never overwrite concurrent work. Leave enough commands, identities and next steps for a fresh cloud environment. A temporary workspace or local commit cannot serve as the only copy.

## Construction contract

Preserve native Android Java, a serialized Javet/V8 worker and the pinned Crosshare-derived engine. Every displayed fill and repair or theme plan needs an independently validated complete witness for the active revision. Preserve locked tokens, even at shared rebus crossings; an entered letter that is not locked may be replaced only by a search the constructor starts or a proposal the constructor applies. Keep suggestions visually and logically separate. Cancel obsolete searches. Never broaden vocabulary silently, substitute AI for validation, or represent a budget limit as an impossibility proof. Keep core construction, saves and history available offline. User initiation is required to transmit unpublished content. Keep managed provider configuration central and credentials in secure storage.

Preserve projects, fixed and suggested state, clues and retained drafts, theme roles, rebuses, circles, submission metadata, settings, atomic autosave and ordinary Undo/Redo across upgrades. Maintain separate source/data/runtime licenses and notices. Keep publisher defects, editorial guidance and exceptions distinguishable. No automatic submission or acceptance claim.

## Acceptance and delivery

Use the existing pinned build and test paths. Check representative and adversarial 15 × 15 and 21 × 21 grids, cancellation, UI response, vocabulary, memory, exports, migration, restart and offline behavior. Record independent fill verification. Separate fresh host, emulator and physical-device evidence from historical results. Never relax a test to pass a release.

Retain application ID com.jon.crosswordstudio, increasing versionCode and the original signer (SHA-256 00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90). Never generate a replacement release key. Exclude signing material, passwords, gateway tokens, provider credentials and internal combined wordlists from Git, artifacts and logs. Preserve exact checked signed APKs in private durable storage with checksums, source, build instructions, notes, evidence and known limits. Verify downloads and a compatible install-over update. Compilation alone cannot establish readiness. Tell Jon what works, what was tested, where to download the APK and whether he needs to act.

Ship and verify 0.3.0 before developing later solver releases. Keep Standard mode and independent optional controls, global defaults and puzzle overrides. Avoid extra searches when enhancements are disabled. Keep all heavy work cancellable and bounded. Follow the release-specific acceptance criteria in docs/ROADMAP.md.

## Cloud CI and owner interaction

Since the repository became public on December 11, 2026, GitHub-hosted Actions runners are free; use them for the Android and original-signer release gates. CircleCI statuses on this repository have not been shown to reflect real runs (see HANDOFF.md), so do not rely on them until their job logs are inspected. Otherwise follow docs/CIRCLECI.md and the zero-cost policy in ProjectStatus. The owner should only need to describe desired product changes; agents own triggering, inspecting, and resolving CircleCI runs at meaningful milestones once the event integration is verified. The all-push trigger must stay off. Never ship an obsolete APK just to test the runner. The current owner request permits a fresh install if the original signer is unavailable for the next intended release; this is a narrow exception to the original-signer requirement above, not authorization to lose data unnecessarily, rotate keys now, or weaken acceptance.
