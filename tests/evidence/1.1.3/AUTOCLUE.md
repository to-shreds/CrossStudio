# Autoclue from an empty cache

On December 10, 2026 the production Java request builder, HTTP reader, shared lookup queue, draft selection and project store ran against the public single-answer endpoint for the built-in `original-15-1` daily. The test began with zero cached answers, zero written clues and no local clue file. It chose Wednesday, Most used and nearest difficulty. The example contains 70 distinct complete answers. Only one answer was sent per request. No clue wording is reproduced here.

| Live result | Observed |
|---|---:|
| Successful individual HTTP responses | 70 of 70 |
| Wednesday selections | 50 |
| Nearest weekday selections | 6 |
| No qualifying historical clue | 14 |
| Total elapsed | 169.0 s |
| Minimum observed spacing | 2,334 ms |
| Distinct usable rows across answers | 17,054 |
| Rows marked NYT across answers | 2,075 |

All 56 clues applied in a single edit. The test checked the text, recorded year, use count, NYT flag and recomputed weekday for each choice after a project save and reopen. Undo restored zero clues and Redo restored 56. These were actual service responses processed on a host JVM. The timing and availability reflect this puzzle and this run.

A separate narrow Android activity run on the host kept the production HTTPS transport. Its built-in 70-entry puzzle had 68 authored clues and two missing (SHRINES and ESTONIA). The cold cache grew to two answers and both received exact Wednesday wordings. The activity preserved all 68 authored texts through Apply, Undo, Redo and restart. The options screen sent no request before Preview.

The full-size controlled transport tests use the shipped default lookup behavior with generated responses. From empty caches the 70-entry daily yields 35 exact and 35 nearest, and the 144-entry Sunday yields 72 of each. Coverage includes preservation of authored clues, shared cache hits and eviction, repeated answers, limits, failure classification, cancellation and stale responses, including pacing across an immediate restart. A 429 leaves partially retrieved clues usable and distinguishes the failed lookup from the answers still unqueried.

The narrow host-rendered Android activity also fetched 70 separate answers from an empty cache, showed 35 exact and 35 nearest, and passed Apply, Undo, Redo and restart. The offline file scenario passed independently. [Preview from the activity](autoclue-online.png)

The Android emulator independently completed the entire no-file 70-entry workflow, including accessible progress, 70 distinct paced requests, Apply, Undo, Redo and restart. The following offline fixture exposed a system picker still showing Recent. Its navigation was corrected to open the physical Download folder. [Native check](https://github.com/to-shreds/CrossStudio/actions/runs/48594792628)

On the next emulator the Download folder remained selected at the volume root after a coordinate tap. The test now focuses the real folder row and activates it with the keyboard. A replay covers the root remaining visible after its first key event and the exact file already visible in its directory. [Device failure](https://github.com/to-shreds/CrossStudio/actions/runs/48597762373)

Native activity and signed upgrade evidence is recorded in the private release receipts. The local Ginsberg file can also supply the whole puzzle offline. [Clue sources and controls](../../../docs/CLUES-AND-AI.md)
