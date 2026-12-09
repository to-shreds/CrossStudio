# NOTES-clues (CLUES helper, wave 1 second start)

Started: Wed Dec 9 13:36:59 UTC 2026 (`date -u`). Worktree `/home/user/wt/clues`, branch `wt/clues`, starting commit 0753ae0.

Assignment: `wip-1.1/briefs/03-clues.md` with `00-common.md`. Specification: `docs/PLAN-1.1.md` section 7, `docs/CLUES-AND-AI.md`, `wip-1.1/README.md` section 4 item 5.

## State found at the start

- The interrupted helper's work (commit a172089) is on the branch: `ClueAppearance.java`, `ReferenceLookup.java`, `ReferencePanel.java`, rewritten `ClueListView.java`, `ClueEditorView.java`, `ReferenceTools.java`, 5 lines each in `MainActivity.java` and `SettingsScreen.java`.
- `bash tooling/cloud_session.sh compile`: "Compiled 47 sources." `python3 tests/run_java.py`: the 11 suites pass (ClueAiTest 44 checks).
- No test of the lookup, no test of the density numbers, no notes from that helper.

## Review of the inherited code (what was judged, what was kept, what was changed)

Lookup (`ReferenceLookup.java`, `ReferenceTools.java`), stage 1, done:

- Kept: the request (the 1.0 GET, address = fixed base + answer, validated twice: when built and again by the transport), LRU cache bounded by answers (150) and rows (30,000), one job per answer, 400 ms debounce for automatic lookups, two requests at a time with the transport's two threads, stale results kept in the cache but shown to nobody, the gate read when asked, when sent and when the result arrives, `optOut` abandoning requests under way.
- Changed, failure handling. The inherited code paused every automatic lookup for 15 s after any single failure (then 60 s, then 5 minutes). Whether Crosshare answers an unknown word with an empty list or with an error status is not known here (no request may be made from this session), and a constructor's theme answers are exactly the words an archive may not hold. So a failure is now classified by what the transport saw: no response at all (offline, timeout), 429, 503 or a Retry-After header pause everything as before; any other unusable response (404, 500, a body that is not the list, a body over 2,000,000 bytes) counts against that answer only, which is not asked for again automatically for 5 minutes; three of those in a row pause everything too. `Receiver.failed` now carries the HTTP status for this.
- Changed: a wait the service asked for (Retry-After, and at least 5 minutes for 429) is kept apart from the back-off, so a later manual success or a later shorter pause cannot shorten it (the inherited code overwrote `pausedUntil` on every failure and cleared it on every success).
- Changed: the HTTP request is now one static method, `ReferenceTools.attempt(url, opener, open)`, that never throws and takes the connection from an `Opener`. The app's opener is `URL.openConnection`; the host suite passes a stand-in `HttpURLConnection`, so the method, headers, body, redirects, timeouts, size bound and status handling are tested without a network.
- Changed: the words the views show moved to a pure class, `ReferenceText`, so the host suite pins every state. The headline now names the source ("8 NYT clues · latest 2023 · Crosshare").
- Added: `ReferenceTools.settingFor(channel)`, `disclosure(key)`, `disclosureTitle(key)` (pure, tested); `USER_AGENT` is package-visible for the test.

## Log

- 13:37 Read the briefs, PLAN section 7, CLUES-AND-AI.md, wip-1.1/README.md sections 3 to 5, AGENTS.md, HANDOFF.md top and phase table, the inherited sources and their 1.0.0 versions (`git show v1.0.0:...`).
- Stage 1 (lookup and its suite): `ReferenceLookup.java`, `ReferenceTools.java`, `ReferencePanel.java` changed, `ReferenceText.java` and `tests/ReferenceLookupTest.java` new, `tests/run_java.py` lists the suite.

## Decisions

- D-C1. Failure classes for the lookup as described in the review above (network or service failure pauses all automatic lookups; an answer's own unusable response does not). Reason: an archive miss must not stop references for the rest of the grid; being offline must not cost a request per answer. Coordinator to confirm.
- D-C2. HTTP 404 is "unavailable" for that answer, not "no results": it cannot be told apart from a moved endpoint without asking the service, and "no results" must not be shown for a lookup that did not work.
- D-C3. The cache stays in memory only (150 answers, 30,000 rows, gone when the process ends), so there is nothing persistent to clear and no clear action was added. The About text says so.
- D-C4. User-Agent "CrosswordStudio/1.1 (single-answer clue reference)" (1.0 sent "CrosswordStudio/0.2 (...)"; the inherited code had already changed it). Method, address, Accept header, timeouts and the no-redirect rule are 1.0's.

## Measurements

- `java -cp build/model-regressions:<classpath> com.jon.crosswordstudio.ReferenceLookupTest`: "PASS: 69631 clue reference lookup checks (no network)." (17 groups; most of the count is the invariant checks of 40 seeded random runs of 400 steps.)
- Mutation check of that suite (scratch script `/tmp/clues-scratch/mutate.py`, not in the repository: copies the sources, breaks one guarantee, compiles, runs the suite): 35 mutations, 35 killed, 0 survived. The first run had 1 survivor (the response size bound: the oversize body was not valid JSON, so the parser refused it anyway); the test now uses a body that parses, at the bound and one byte over.

## Edits outside my own files

- `tests/run_java.py`: `'ReferenceLookupTest'` appended to the `tests` list (the brief asks for this).

## Open questions

(none yet)
