# Crossword Studio

A native Android crossword construction prototype for American-style 15 × 15 and 21 × 21 grids. The current application has a native Java canvas and controls, with an offline JavaScript filling engine running in embedded V8 on a background thread. It has no WebView, server dependency, account, AI API, or internet permission.

The constructor’s letters are fixed. Gray suggestions appear only after a complete grid passes an independent validation check. An edit invalidates incompatible suggestions immediately and starts a new actual completion search. Previous solutions can guide that search without becoming fixed entries.

See `docs/QUICK-START.md` for installation and the first construction session.

## Working features

- 15 × 15 and 21 × 21 grid editing, original templates, and blank grids.
- Full-grid live completion, background searching, interruption, and stale-result rejection.
- Separate fixed and suggested letters, acceptance of one suggested word or the entire fill, and alternative-fill search.
- Native touch keyboard with a show/hide control, Across/Down navigation, pinch zoom, panning, and landscape layout.
- Rotational block symmetry and structural checks for short entries and disconnected squares.
- Familiar (default), clean-source, and broader-source vocabulary profiles, editable exclusions, and permanent personal bans.
- Pattern suggestions that distinguish a word in a verified completion from an unchecked letter match.
- Undo, redo, atomic autosave, multiple local projects, and project/IPUZ import and export.

## Current scope

This is the first development build, not a finished publication suite. It does not yet provide clue editing, minimum-change repair of the constructor’s fixed words, rebuses, circled squares, PDF publication layouts, or a sophisticated editorial ranking within the clean wordlist tier. A completed grid still needs human editorial review. The native app has not been benchmarked on Jon’s physical phone.

The first screen uses a stored, independently validated template completion as a search hint. That cache is never treated as the constructor’s own work. Cold-start search and actual-edit benchmarks are reported separately. Search limits are not interpreted as mathematical proof that a puzzle cannot be filled.

## Build and verify

The build uses Node.js 24, Python 3, a Java 21 runtime with `keytool`, and pinned Android tooling downloaded by `tooling/bootstrap.py`. It does not require a preinstalled Gradle or Android Studio installation.

```bash
./build.sh
node --test engine/tests/engine.test.mjs
```

The APK appears in `dist/`. The default build contains ARM64 and x86_64 native runtime libraries and requires Android 10 or newer. The JavaScript engine, full selected wordlist, templates, and notices are bundled into the APK for offline use. See `tooling/README.md` for host V8 checks and software-emulator procedures.

The signing key is generated under `.signing/`, which is excluded from source archives and Git. Preserve the separate private signing backup for installable future updates. Never regenerate the key for an update to an installed app.

## Sources and licenses

`engine/vendor/crosshare/` pins Crosshare commit `cab5517f42e379e09ecc0fcc88b172db8f42cb0f`. The original source search remains available for comparison. The app adds exact constraint propagation and complete-witness search, local repair hints, independent result validation, and cancellation handling. See `engine/NOTICE.md` and `engine/API.md`.

Application code is AGPL-3.0. The wordlist data is licensed separately under CC BY-NC-SA 4.0, with a separately identified CC0 phrase supplement and preference list. An independent wordfreq token model is CC BY-SA 4.0. The app applies the familiarity rule in memory, keeping the distributed datasets and licenses separate. See `data/NOTICE.md`, `data/metadata.json`, and `data/familiarity-metadata.json` for provenance and rules. Runtime notices are under `tooling/licenses/`.

`HANDOFF.md` records the continuation state. The canonical readiness record is `to-shreds/ProjectStatus`, under `projects/crossword-studio/STATUS.md`.
