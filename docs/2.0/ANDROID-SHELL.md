# The 2.0 Android shell

In 2.0 the Crossword Studio interface is CrossWeb, compiled and packaged inside the APK. This repository supplies what only Android can: the local origin that serves the bundle, a restricted message channel, native routes for the two network services, the Complete Puzzle foreground service, the system file dialog, notifications and a read-only view of the 1.x data for migration. Nothing is loaded from Vercel or any other remote host; the interface works offline except for the two network features that need the network in 1.x too (historical clue lookups and puzzle downloads).

## Parts

| Part | File | Role |
|---|---|---|
| Activity | `StudioActivity.java` | The launcher in 2.0. Hosts one WebView at `https://appassets.androidplatform.net/`, edge to edge with insets applied (required from Android 15). File, content, geolocation, pop-up and mixed-content access are off. Same-origin navigation stays in the WebView; other `https` links open in the browser only after a tap. A renderer crash recreates the WebView; saved work is in storage. |
| Routes | `StudioRoutes.java` | What the origin serves. `/` and `/index.html` serve `web/index.html` with a Content Security Policy (`default-src 'self'`, `connect-src 'self'`, no inline scripts, no frames, no forms); `/assets/<hashed name>` the bundle; `/solving/` the solving tools; a fixed list of root data files; `/licenses/` the Javet, V8 and unorm notices for Help and credits, by name only; `/api/clue-history`, `/api/solve-source` and `/api/clue-file` (the kept clue file’s content, streamed from its document and never cached) natively. Everything else is refused: other hosts, schemes and ports (403), other methods (405), encoded or relative paths and unlisted files (404). |
| Clue history | `ClueHistoryProxy.java` | The native `/api/clue-history?answer=<A-Z>`. The address is still built only by `ReferenceLookup`; the same Accept and User-Agent headers, timeouts, 2 MB limit and no redirects as 1.x. 429 and 503 pass through with Retry-After; a 15-second pause after three failures; a 24-hour cache (150 answers, 16 MB); at most 160 requests a minute and ten at once; identical requests in flight share one fetch. |
| Puzzle sources | `SolveSource.java` | The native `/api/solve-source`, the route-restricted fetcher the 1.x solving screen already used (moved out of `SolvingActivity`, unchanged). |
| Channel | `StudioBridge.java` | The protocol between the page and Android (below). Plain Java, tested on the host. |
| 1.x data | `LegacyData.java` | Reads the 1.x projects, checkpoints, word ratings, history and fill settings (with keys-at-start and vocabulary tracking), the vocabulary tracking index, the layout gallery's saved filter with its favorites and recent layouts, and the look and button layout settings (each key under its 1.x name, only with the type 1.x stores) for the interface to bring in. It never writes, renames or deletes a 1.x file. |
| Bundle | `shared/crossweb/web/`, `shared/crossweb.lock.json` | The compiled CrossWeb interface, pinned by commit with the SHA-256 of every file. `tooling/sync_crossweb.py <CrossWeb checkout>` builds and copies it; `tooling/check_crossweb_pin.py` checks it (and with `--rebuild` rebuilds at the pinned commit and requires identical bytes). Vocabulary files the interface reads must equal `data/`, so the APK packages them once. |

## The channel

After each page load the activity creates a `WebMessageChannel` and posts one port to the page with the message `crossstudio-bridge/1`, only when the page is the interface itself (`/` or `/index.html` at the shell origin; the solving pages never get it). Messages on the port are JSON strings: a request `{id, method, params}`, a reply `{id, result}` or `{id, error}`, an event `{event, data}`. No Java object is bound into the page (`addJavascriptInterface` is not used), and a message from any page other than the interface is ignored.

| Method | What it does |
|---|---|
| `app.info` | Version name and code. |
| `files.save {name, mime, base64}` | Opens the system "save as" dialog with a suggested name (letters, accented ones included, digits, space, apostrophes and `._()-` only, as an NYT submission PDF named Surname_Title.pdf needs; no leading dot, path or control character, and at most 255 bytes). Replies `saved` or `cancelled`. One at a time. |
| `print.html {title, html}` | Lays out the interface's print page (Print or PDF) in a separate WebView with scripts, file access and network off, then opens Android printing, which prints or saves a PDF. Replies `shown`, or `unavailable` if printing could not open. Pages over 4 MB are refused. |
| `notifications.enable` | Asks for the notification permission on Android 13 and later. |
| `jobs.list`, `jobs.run {id, state}`, `jobs.control {id, value}`, `jobs.discard {id}` | Complete Puzzle searches in `CompleteJobService` (see [BACKGROUND-JOBS.md](BACKGROUND-JOBS.md)). One search at a time; asking for the search already running never starts a copy. |
| `legacy.inventory`, `legacy.project {id}`, `legacy.checkpoint {puzzleId, file}`, `legacy.complete {version, summary}` | The 1.x data for migration (below). |
| `themes.status`, `themes.connect`, `themes.ask {request}` | The 1.x theme assistant (`ThemeAssistant`) for the interface's AI theme workshop. `themes.status` is the 1.x connection label; `themes.connect` opens the 1.x Managed AI connection dialog (gateway URL and access token, the token encrypted with Android Keystore; the same saved connection Classic uses) and replies once it closes; `themes.ask` accepts only the exact 1.x request (task `crossword-themes`, the brief, the theme description, theme words, revealer position and size, consent) and sends it from a thread of its own to the saved gateway with the token, replying with the gateway's result after the 1.x checks, its provider and model, or the 1.x failure message. It is the only method that reaches the network, and the page never sees the token. |
| `clues.file`, `clues.choose`, `clues.forget` | The Ginsberg clue file the app keeps (`KeptClueFile`), as 1.x did. `clues.choose` opens the system file picker (local documents, starting in Downloads or at the kept file) and takes a persistable read grant; the choice is kept in the 2.0 `studio2` preferences under `clueFile`. Until a file is chosen or disconnected in 2.0, the file chosen in Classic (`studio` `autoclueLocalCluedata`) is used, read only. `clues.file` replies the kept file’s name and size, or null when there is none or its grant is gone; `clues.forget` stops keeping it. A grant is released only for a file 2.0 chose and Classic does not use. The page reads the content from `/api/clue-file` only when Autoclue or a search uses it. |
| `app.backHandled`, `app.exit` | The page's answer to the back gesture. |

Events: `jobs.progress` (at most five a second), `jobs.finished` (with the stored final state), `jobs.error`, `app.back`, `app.pause` (the page saves at once), `app.openJob` (a notification was tapped).

Back: the activity sends `app.back`; the page closes its top dialog and answers `app.backHandled`, or answers `app.exit` and the task moves to the background. A page that has not answered the previous back yet, or a solving page, gets the platform's own back behaviour (the solving pages go back in the WebView).

## Migration from 1.x

The first time the 2.0 interface opens on a device that has 1.x data, it brings that data into its own storage (IndexedDB `crossweb-local` at the shell origin). CrossWeb `src/platform/android/legacyImport.ts` does the work; this repository only reads. Details and the record of what is carried: CrossWeb `docs/studio-2.0/MIGRATION.md`.

- **Read only.** `LegacyData` reads `files/puzzles/<id>.json` (or, where AtomicFile left a backup, the `.json.bak` that AtomicFile itself would read; an unfinished `.json.new` is ignored), `files/history/<id>/*.snap|pin` (checked against each header's SHA-256, as 1.x does), the `studio` preferences and the `vocabulary` preferences (the tracking index, read within the 1.x `VocabularyTracker.fromJson` limits), and passes the gallery's saved `galleryFilter` as 1.x `LayoutFilter.fromJson` reads it. A host test writes real 1.x files with the 1.x code and checks that reading them changes no file, name or time.
- **Kept.** The 1.x files stay where they are, and the 1.x interface stays installed as "Crossword Studio Classic", so nothing depends on the import having been right. 2.0 writes its own note of the import only to a separate `studio2` preferences file.
- **Versioned, transactional, idempotent and retried.** The interface imports each project and its checkpoints in one IndexedDB transaction and reads it back, never reads or changes a project it already has, and records a versioned marker. A project that could not be imported is tried again at the next openings (three attempts in all); if the whole import fails, the interface still opens and the next opening tries again.
- The solving library needs no migration: it is already in the WebView's storage at the same origin.
- After the first opening the two interfaces keep separate copies; a puzzle edited in Classic later moves to 2.0 by export and import.

## Launchers

2.0 installs two launcher entries in the same app: "Crossword Studio" (`StudioActivity`, the 2.0 interface) and "Crossword Studio Classic" (`MainActivity`, the 1.x interface, unchanged and in its own task). Both use the same package, signer and files. Classic is kept for the 2.0 transition and is not extended.

## Verification

- Host: `tests/StudioShellTest.java` (routes, the clue route with a stand-in connection, the channel protocol and the 1.x reader) runs in `tests/run_java.py` and `tooling/check_host.sh`.
- Page: CrossWeb `npm run test:android-shell` serves the built bundle at the shell origin with the same CSP and routes, stands in for Android on the channel, and checks the job list, migration, back, file saving, printing, the Help and credits notices, a Complete Puzzle search run natively and reattached without a second start, pause and the absence of refused requests, CSP violations and page errors.
- Emulator: `tooling/check_shell_android.py` (run by `tooling/check_android.py` in the QA workflow). `legacy` on API 30 saves the 1.x data the 1.x screens wrote, opens the 2.0 launcher, requires every 1.x file unchanged once 2.0 has shown its WebView notice, then opens Classic and requires that no 1.x file is missing (Classic saves its open puzzle, as 1.x always did). `shell` on API 35 restores that data under the QA package and runs the real interface; `upgrade` installs 2.0 over the real signed 1.2.1.
- QA run [48857406078](https://github.com/to-shreds/CrossStudio/actions/runs/48857406078) (bundling CrossWeb `4d7749b`): host job passed; the API 30 upgrade chain from 1.0.0 through 2.0.0 passed and the WebView 83 notice appeared with its two buttons; the run stopped at the earlier form of the `legacy` file check described above, so `shell` and `upgrade` did not run.
- QA run [48876480484](https://github.com/to-shreds/CrossStudio/actions/runs/48876480484) (at `4356159`, bundling CrossWeb `46d920e`): host job passed and every API 30 upgrade-chain step passed; `legacy` failed because the 1.x screens left open by the smoke test saved their puzzle when 2.0 came to the front. `92a8068` closes Classic before the snapshot; not yet run on a device.
- Not yet run: a device, and the signed install-over test against the real 1.2.0 and 1.2.1 APKs from `main`.
