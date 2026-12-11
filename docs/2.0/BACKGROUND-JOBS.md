# Complete Puzzle in the background (Android)

Crossword Studio 2.0 runs Complete Puzzle searches in a foreground service that does not depend on the WebView or any Activity. The search logic is not reimplemented here: the service runs CrossWeb's compiled Complete Puzzle runtime, the same orchestration the browser's Worker runs, with the construction engine, in its own Javet V8 runtime. Behavior and settings are documented in CrossWeb `docs/studio-2.0/COMPLETE-PUZZLE.md`.

## Parts

| Part | File | Role |
|---|---|---|
| Runtime | `shared/crossweb/complete-job-runtime.js` | CrossWeb `npm run build:android-jobs` output: the runtime, the engine (`225880ef…`), a timer and request outbox for plain V8, and a Unicode normalization polyfill (unorm, MIT; licence packaged as `licenses/unorm-LICENSE.md`). |
| Pin | `shared/crossweb.lock.json` | The CrossWeb commit, the SHA-256 of each packaged file, and of each vocabulary file the runtime loads from `data/` (they must equal CrossWeb `core/data`). `tooling/check_crossweb_pin.py` checks them; `--rebuild <CrossWeb checkout>` rebuilds at the pinned commit and requires identical bytes. |
| Runner | `CompleteJobRunner.java` | Owns one V8 runtime on one thread and is its event loop: delivers timers, clue responses and Pause or Stop, and reads requests, checkpoints and progress. No Java object is bound into V8. The only network request it makes is a GET of one answer's clue history, checked by `ReferenceLookup.answerOf` (the address is still defined only in `ReferenceLookup`), with the same two headers, timeouts, size limit and no redirects as 1.x. At most ten requests are in flight. |
| Store | `CompleteJobStore.java` | One JSON file per job in `files/complete-jobs/`, written to a synced temporary file and renamed, so a crash leaves the previous or the new checkpoint. Writes while running are throttled to one every three seconds; the final state is always written. |
| Service | `CompleteJobService.java` | Foreground service (`specialUse`), one job at a time. START runs a job already written to the store; RESUME marks an interrupted job, applies the shared resume rules and continues; PAUSE and STOP go to the running job. A request for the job already running is ignored, so reconnecting never duplicates it. |

## Behavior

- **Independent of the interface.** The service and its runtime keep running when the Activity or WebView is closed. Observers in the same process (the hybrid shell's bridge) receive progress; otherwise the job files hold the state.
- **Checkpoints.** A job found marked running when it is next resumed was interrupted (the process died); it continues from its last checkpoint, and answers already looked up are not requested again. The service is `START_NOT_STICKY`: it never restarts itself. After a force-stop nothing runs until the user continues the search.
- **Notifications.** An ongoing progress notification with Pause and Stop (updated at most once a second), and a result notification that opens the app at the job (`EXTRA_OPEN_JOB`) and offers Continue when the search can continue. On Android 13 and later these need the notification permission; without it the search still runs and the app shows its state.
- **Power.** A partial wake lock with a ten-minute timeout, renewed only while the search makes progress and released when it ends. No other wake lock is held.
- **Sources.** Background searches use the online clue source. A search that uses a local clue file runs in the app (the browser Worker), because the file is chosen there.

## Verification

- CrossWeb `src/platform/android/jobRuntime.test.ts`: the built bundle in a bare V8 context with a stand-in native loop (virtual time): a whole job with a rate limit, recovery after a kill, an unreachable source ending as unavailable with no exclusions, pause and stop.
- `tests/CompleteJobHostTest.java` (in `tooling/check_host.sh`): the runner and store classes in real Javet V8 on the host JVM with the pinned runtime, the app's vocabulary, and a local stand-in clue server: a complete 70-answer job (rate limit retried once, one answer without history excluded for this search only, at most ten requests in flight, final state written, checkpoints throttled); a kill after the first lookups and a resume in a new runtime from the file (71 requests before, 10 after); Pause from another thread and Stop.
- The service, manifest and resources compile and link into an APK (`build_apk.py --unsigned`).
- Not yet run: the service on an emulator or device (foreground start, notifications and permission, process kill and resume, wake lock release). That needs GitHub Actions and is scheduled with the 2.0 QA emulator run, which also exercises the hybrid interface that starts these jobs.
