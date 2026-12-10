# Clues, historical references and theme AI

## Clue views

The main-screen Clues button opens the clue view used last. Both views edit the same saved clues, and the fill engine pauses while either is open, so a proposed answer cannot change underneath a clue being written.

- **One clue** (the clue workshop): Across and Down selectors, an entry picker, Previous, Next and Next unfinished support frequent movement between entries. ‹ Grid returns to construction at the selected entry.
- **All clues**: every clue in one list of answer and clue rows, edited in place, with filters, search, Across and Down headings and the remembered filter. Its density button chooses Dense (the default), Normal or Roomy rows, and Text and spacing sets the text size, row padding and row height; Menu > Settings & help > Appearance holds the same choices. A 1.0 user who had chosen Compact opens on Dense; one who used the list without Compact opens on Normal until another density is chosen.

Clue text and optional factual source notes save as they are edited. The progress line reports written, missing and review-needed clues. A clue belongs to a stable entry identity consisting of its direction and cell indices, and records the answer it was written for. Renumbering does not reassign clues by number. If the answer changes, the draft stays visible with a review notice until the constructor explicitly accepts it for the current complete answer (Use this clue for the current answer). Editing that draft preserves the earlier answer signature. A suggested answer can be kept using the explicit Keep this answer action.

When a layout change removes an entry, its clue and source stay in retained drafts (Drafts). A retained draft can be copied into the current entry, with a replacement check when that entry already has a clue. Its old answer signature remains available for review.

## Autoclue and estimated difficulty

Open Autoclue from Clues & review or All clues. Choose a Monday through Saturday target, a strategy, and whether to allow the nearest difficulty. A Sunday puzzle requires an explicit choice. Only complete answers with eligible NYT-marked reference wording can receive a clue. Existing drafts are preserved by default. Confirm replacement to include authored drafts. New clue in the individual workshop rerolls a historical clue. The preview lists replacements and actual estimated days. Apply is one Undo step. Historical provenance travels with the project and publisher preflight calls for original replacement wording.

With no clue file selected, **Preview** looks up missing complete answers one at a time from the public Crosshare answer-history endpoint. Opening Autoclue makes no request. The app explains the answer-only scope before Preview. It skips preserved drafts and cached answers, deduplicates repeats, and waits at least 2.2 seconds between lookups. Cancel stops the run. A refusal, lost connection or service limit stops further requests. The preview distinguishes an answer the source could not serve, answers still unqueried, and a successful lookup with no qualifying wording. It preserves usable results. A fresh daily can take several minutes.

For offline use, choose **Clue file…** once and select an uncompressed Ginsberg `cluedata` file you may use. Android retains read access. **Clue source…** lets you change it or disconnect it to resume online lookup. Your clue drafts, grid and local file stay on the device.

This private app uses the same deliberate, paced single-answer access as the owner's CrossWeb preview. Crosshare's open-source handler accepts one answer and documented source fields provide frequency and difficulty. The upstream project offers no service guarantee for a complete puzzle. Any response imposing a wait is respected. The app builds no reference archive. [Reference handler](https://github.com/crosshare-org/crosshare/blob/master/app/pages/api/clues/%5Bword%5D.ts) · [Source aggregation](https://github.com/crosshare-org/crosshare/blob/master/app/scripts/buildGinsberg.ts) · [Private CrossWeb behavior](https://github.com/to-shreds/CrossWeb/blob/f2cbbdb5751b2c1a1d1b8d3dba44ceda70ee6495/docs/CLUE-SOURCES.md)

For each historical wording, the weekday is the rounded value of aggregate difficulty divided by uses, minus one, indexed from Mon through Sat. Counts, years and the NYT mark retain their previous meanings. Full history supports sorting and filtering by estimated difficulty, including unknown rows. A controlled single-answer APPLE lookup returned HTTP 200 and 493 rows including the aggregate and count fields. No archive rows are distributed with the application. [Crosshare display](https://github.com/crosshare-org/crosshare/blob/master/app/components/ClueSuggestionOverlay.tsx) · [Crosshare source fields](https://github.com/crosshare-org/crosshare/blob/master/app/lib/ginsbergCommon.ts)

## Historical clue references

A lookup is one HTTPS GET request to Crosshare's public historical-clue endpoint, `https://crosshare.org/api/clues/` followed by the answer, with `Accept: application/json`, the User-Agent `CrosswordStudio/1.1 (single-answer clue reference)`, a 10 s connect and 15 s read timeout and no redirects. Crosshare also receives ordinary request details such as the device's IP address. Draft clues, the grid and other puzzle data are never sent. The NYT filter uses the source's NYT flag. Results show clue wording, last-seen year and use count. Matching wording ignores case and punctuation; an overlapping-word hint identifies some similar wording. These comparisons are local.

The constructor controls when the app looks up answers.

- **On request.** Clue history and New clue look up the selected complete answer. A whole-puzzle Autoclue preview looks up each eligible missing answer in turn.
- **Automatically, after opt-in.** Settings > Clue references has two switches, both off by default: Automatic NYT clue references in the clue workshop (the same as Auto in the workshop), which looks up each complete answer opened there, and NYT reference line for the selected row in All clues, which looks up the answer of the selected row. Turning either on shows one notice of exactly what is sent, with Turn on and Cancel; Cancel leaves it off and nothing is sent. There is no notice under each answer. Settings > Clue reference source and privacy repeats the details on demand.

The workshop shows the references inline under the draft: the five most used NYT clues first (NYT only starts checked), More for the rest of the returned history, the matching wording marked, and Source for the details. Automatic lookups wait 400 ms after the last move, at most two requests run at a time, a repeated answer is asked once, and a result for an answer that is no longer selected is not shown. When the device is offline, or the service answers 429 or 503 or asks for a pause (Retry-After), automatic lookups pause (15 s, then 60 s, then 5 minutes; at least 5 minutes after a 429, and as long as the service asks, up to an hour). Any other unusable answer for one word is not asked again automatically for 5 minutes, and three in a row pause all lookups. A response over 2,000,000 bytes is refused, and at most 5,000 rows of one answer are kept (the most used). Up to 150 looked-up answers (30,000 rows) stay in memory until the app closes; nothing is saved to storage, so there is no cache to clear. Turning a switch off abandons the requests under way.

The app does not guarantee originality. The archive can be incomplete, and identical ideas can be worded differently. A separate XWord Info button opens that service's answer-history page. Access to any paid features is governed by that service.

On December 7, 2026, the public ALABAMA lookup returned HTTP 200, 201 historical rows and 25 rows marked NYT. The latest year in that particular response was 2022. This verifies a working reference endpoint, not that every answer has the same date coverage. The app displays the latest year for the actual returned results.

The app bundles no historical clue archive. If the endpoint fails, the panel says the clue history is unavailable, with Retry. Offline clue writing remains available.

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

Host-side Java regression checks cover clue provenance, source preservation, retained drafts, reference parsing and wording comparisons, theme request privacy, strict response validation and HTTPS connection boundaries. These checks use synthetic clues and theme data. In 1.1, ReferenceLookupTest (69,800 checks, no network) pins the request (method, address, headers, timeouts, no redirects, size bound), the gate on both switches, the debounce, the two-request limit, the cache bounds, the pause rules and the absence of any per-answer privacy sentence in the clue views; only the two lookup classes may name the service's host. A host render with a stand-in transport that recorded every address asked for exactly the base address plus the answer, once per answer, and nothing after Cancel on the opt-in notice. No live request was made from the 1.1 sessions; the request is the 1.0 lookup tested live above. Backend tests exercise private authorization, consent, managed pause and fallback behavior, response validation, diagnostics and existing route regressions with mocked provider responses.

The historical-clue endpoint was tested live. The theme backend, central router, and Project Manager update are now deployed to their production aliases. Production builds passed their tests; the shared health route returned HTTP 200, and an unauthenticated theme request was correctly rejected with HTTP 401. All 20 deployed Project Manager source-file hashes matched the saved manifest. Exact deployments and verification limits are recorded in [Managed theme service verification](MANAGED-AI-DEPLOYMENT.md).

Authenticated theme generation from the owner’s phone remains unverified. It requires entering the existing personal gateway credential on the device and making a real request. Deployment and authorization checks do not prove successful model generation. No personal gateway credential was retrieved, printed, or embedded during development. Native screen usability and device encryption remain separate acceptance checks.
