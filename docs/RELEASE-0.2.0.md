# Crossword Studio 0.2.0 release notes

Version 0.2 expands the original filling workbench into a constructor’s workspace for layouts, clues, themes, rebuses, and submission preparation. The core rule is unchanged: suggestions and placement plans need an actual checked complete fill, and your fixed entries are preserved.

## What is new

**Layouts.** The gallery contains 48 original presets: 22 for 15 × 15 and 26 for 21 × 21. Previews show word counts, blocks, and longest entries. Minimum/maximum word counts and a block limit filter the list. Four cards include checked starter fills; other patterns require a live completion search.

**Clues.** A Clues button is directly on the main screen. The workshop autosaves text and factual references, shows progress, moves to the next unfinished clue, retains drafts from removed entries, and explicitly marks clues whose answers changed. Historical clue lookup includes an NYT filter and matching/similar wording indicators. A missing historical match is not proof of originality.

**Keyboard.** The native construction keyboard is visible by default; Hide keys remains available.

**Themes and placement.** Enter required answers and a revealer, choose its middle/lower-right preference, and search the current grid or preset layouts. Symmetric theme pairing and Across-only placement are optional. Only complete checked plans can be applied. Existing manual entries are preserved in current-grid mode.

**Rebuses and circles.** A square can contain up to 12 letters, shared in full by both crossing entries. Theme answers accept bracket notation. Circles, full rebus values, and clue associations persist through project saves and supported interchange.

**Theme AI.** The managed AI client can brainstorm or critique themes and return proposed entries, a revealer, explanations, and concerns. It hands accepted ideas to the ordinary placement solver. Provider selection remains in the managed gateway; the app stores only its encrypted gateway credential. The backend, central router, and Project Manager updates are deployed and verified. Authenticated generation from the owner’s phone remains a separate acceptance step; see [the deployment record](MANAGED-AI-DEPLOYMENT.md).

**Submission desk.** Constructor/contact metadata, theme marking, publisher checks, Unicode/legacy PUZ, three PDF modes, WSJ grid text, cover drafts, and a ZIP preparation packet are available. Missing planned theme answers and outdated clues are flagged. No submission is sent automatically.

## Publisher-specific behavior

| Profile | Preparation behavior |
| --- | --- |
| WSJ | PUZ or the documented grid/clue text; titles and contact fields checked; normal word limits and rebus caution shown; PDF is a review copy |
| LAT | PUZ preferred; daily/Sunday theme and word-count checks; one letter per square required; PDF is a review copy because the editor explicitly rejects PDFs |
| NYT | Traditional US Letter editor PDF, but always labeled as a formatting draft until current official instructions are checked |
| General | Printable puzzle/solution and interchange exports without a claim of publication acceptance |

See [the primary-source record](submissions/SOURCES.md), checked December 7, 2026. The currently linked LAT document is dated February 10, 2023. Current NYT primary instructions could not be retrieved, so exact compliance, submission windows, and AI-use rules are not invented.

## Update and preservation

Install the signed 0.2.0 APK over 0.1.0. The existing package and signing identity are retained. Project migration keeps fixed letters distinct from cached suggestions and retains imported clues. An exported project remains the fullest backup. Native upgrade and interaction results are recorded in [verification](VERIFICATION.md); pending checks are labeled there until evidence is available.

## Practical limits

Theme placement searches supplied patterns or the current grid; it does not generate arbitrary new block arrangements or prove a globally optimal placement. Not every catalog pattern has a known Familiar completion. One cold 21 × 21 rebus benchmark remained unresolved after 20 seconds, while less constrained or warm cases completed. Historical clues can be incomplete or dated. AI output still needs editorial review and deterministic placement checks.

Minimum-change repair of fixed answers, personal word-quality ranking, a full submission-history tracker, and exact current NYT certification remain unfinished. The app prepares a reviewable submission packet; it cannot guarantee originality, acceptance, or publisher compliance without current instructions and human review. Physical-phone performance remains to be measured.

Earlier 0.1 documents and benchmark conclusions are retained under [history](history/VERIFICATION-0.1.0.md). They are not presented as measurements of this release.
