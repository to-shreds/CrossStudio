# Clues, historical references and theme AI

## Clue workshop

The main-screen Clues button opens a separate workshop. The fill engine pauses while that screen is open, so a proposed answer cannot change underneath a clue being written. Across and Down selectors, an entry picker, Previous, Next and Next unfinished support frequent movement between entries. Grid returns to construction at the selected entry.

Clue text and optional factual source notes save as they are edited. The progress line reports written, missing and review-needed clues. A clue belongs to a stable entry identity consisting of its direction and cell indices, and records the answer it was written for. Renumbering does not reassign clues by number. If the answer changes, the draft stays visible with a review notice until the constructor explicitly accepts it for the current complete answer. Editing that draft preserves the earlier answer signature. A suggested answer can be kept using the explicit Keep this answer action.

When a layout change removes an entry, its clue and source stay in retained drafts. A retained draft can be copied into the current entry, with a replacement check when that entry already has a clue. Its old answer signature remains available for review.

## Historical clue references

Clue history / wording check makes a single-answer request to Crosshare’s public historical-clue endpoint. The NYT filter uses the source’s NYT flag. Results show clue wording, last-seen year and use count. Matching wording ignores case and punctuation; an overlapping-word hint identifies some similar wording. These comparisons are local and do not send the constructor’s draft clue to Crosshare.

The app does not guarantee originality. The archive can be incomplete, and identical ideas can be worded differently. A separate XWord Info button opens that service’s answer-history page. Access to any paid features is governed by that service.

On December 7, 2026, the public ALABAMA lookup returned HTTP 200, 201 historical rows and 25 rows marked NYT. The latest year in that particular response was 2022. This verifies a working reference endpoint, not that every answer has the same date coverage. The app displays the latest year for the actual returned results.

The app bundles no historical clue archive. It keeps at most 32 recent answer responses in memory, caps response sizes, and falls back to an unavailable message if the third-party endpoint fails. Network access happens after the constructor requests references. Offline clue writing remains available.

Primary implementation sources:

- [Crosshare clue endpoint](https://github.com/crosshare-org/crosshare/blob/master/app/pages/api/clues/%5Bword%5D.ts)
- [Crosshare clue suggestion interface](https://github.com/crosshare-org/crosshare/blob/master/app/components/ClueSuggestionOverlay.tsx)
- [Crosshare / Ginsberg response schema](https://github.com/crosshare-org/crosshare/blob/master/app/lib/ginsbergCommon.ts)
- [XWord Info answer-history example](https://www.xwordinfo.com/Finder?w=ALABAMA)

## Managed theme AI

The Theme assistant offers brainstorming and critique. It sends the entered brief, grid size, theme description, existing theme words, familiarity preference and revealer-position preference. It does not include clue drafts, the whole grid or submission contact information.

AI returns bounded theme ideas with a mechanism, proposed answers, explanations, exactly one revealer per idea and concerns to review. The Android client and gateway both reject unknown fields, duplicate answers, missing or multiple revealers, unsupported types and answers longer than the chosen 15- or 21-square grid. AI output cannot supply grid coordinates or write the grid. Choosing a theme set hands its words to the ordinary deterministic placement workflow. The exact solver decides whether a placement admits a complete fill.

The managed gateway endpoint is `https://jon-apps-ai.vercel.app/api/assist`; the task and central feature ID are `crossword-themes`. The backend uses the existing private gateway authorization and Project Manager provider routing. It refuses to use an unmanaged provider fallback when the routing-service connection is absent. Existing provider switches, configured model order and direct OpenAI budget controls remain in force.

### Connect the Android app

1. Open Theme assistant, then Gateway connection.
2. Keep the existing managed endpoint, or enter an authorized HTTPS endpoint ending in `/api/assist`.
3. Enter the existing personal gateway access token. This is the gateway’s `AI_ACCESS_TOKEN` credential, not a provider API key. No new OpenAI, OpenRouter or 1min key is required in the app.
4. Save, enter a theme brief and tap Ask AI. The app reports connection success only after a validated successful request.

The token is encrypted with AES-GCM using a key in Android Keystore. It is not saved in puzzle JSON, `.puz`, PDF or source files. Changing gateway hosts requires entering the appropriate credential again. Forget removes the saved connection and its app-specific encryption key. See the [Android Keystore documentation](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec) for the underlying API.

Copy brief remains available for use with an external AI conversation. It is a separate convenience, not a simulated connected AI service.

## Verification and remaining live acceptance

Host-side Java regression checks cover clue provenance, source preservation, retained drafts, reference parsing and wording comparisons, theme request privacy, strict response validation and HTTPS connection boundaries. These checks use synthetic clues and theme data. Backend tests exercise private authorization, consent, managed pause and fallback behavior, response validation, diagnostics and existing route regressions with mocked provider responses.

The historical-clue endpoint was tested live. The theme backend, central router, and Project Manager update are now deployed to their production aliases. Production builds passed their tests; the shared health route returned HTTP 200, and an unauthenticated theme request was correctly rejected with HTTP 401. All 20 deployed Project Manager source-file hashes matched the saved manifest. Exact deployments and verification limits are recorded in [Managed theme service verification](MANAGED-AI-DEPLOYMENT.md).

Authenticated theme generation from the owner’s phone remains unverified. It requires entering the existing personal gateway credential on the device and making a real request. Deployment and authorization checks do not prove successful model generation. No personal gateway credential was retrieved, printed, or embedded during development. Native screen usability and device encryption remain separate acceptance checks.
