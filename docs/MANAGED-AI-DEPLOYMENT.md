# Managed theme service verification

Crossword Studio 0.2.0 uses the existing private managed AI service for theme brainstorming and critique. Ordinary fill and word placement stay in the Android exact solver.

## Deployed source

- SharedAI and central routing: `to-shreds/Misc` commit `02f423c7c39ea70221ce933c114f5d4bc856e476`.
- Project Manager source manifest: `to-shreds/ProjectStatus` commit `2fdd4e77f6508047205997926d5f1269f0d9bd71`.
- SharedAI production deployment: `dpl_9bV9dXef4HRaM9gM51dzDTMz5GZP`, serving `https://jon-apps-ai.vercel.app`.
- Central router production deployment: `dpl_DZ66aoxvUFMsFozb2JB2MsRh1j7F`, serving `https://pongbot-drill-generator.vercel.app`.
- Project Manager production deployment: `dpl_Am5R4AN8JAdC85uCojdTdPH91Lre`, serving `https://private-key-manager.vercel.app`.

All three reported READY with their existing production aliases. The manager uses `manager-v11.js`, registers the Crossword Studio row through the central `crossword-themes` feature, and retains the existing family-device link and earlier assets. All 20 deployed manager source-file hashes matched the saved deployment manifest.

## Checks performed

The complete available host suite passed 76 tests: 36 SharedAI, 38 router/generation/storage, and two Project Manager checks. Vercel independently ran and passed all 36 SharedAI tests and all 38 routing-service tests during the production builds. Tests cover theme schemas, privacy boundaries, authorization, consent, central routing, provider fallback, diagnostics, existing generation routes, storage, and budget controls with synthetic provider responses.

Live SharedAI health returned HTTP 200 and reported the gateway token and managed routing configured. The router health returned HTTP 200 and identified the new production deployment. A live unauthenticated request for `crossword-themes` returned HTTP 401. These are deployment and authorization checks, not a claim of live model generation.

No provider keys, gateway tokens, route choices, switches, or spending records were read or changed. The new task requires the existing personal gateway token and central service connection; it cannot use the tokenless Arcade path. The owner enters the existing gateway credential on the Android device, which stores it using Android Keystore encryption. No provider credential is embedded in the APK or puzzle exports.

## Remaining acceptance

Authenticated theme generation from the owner’s phone has not been exercised. Open the app’s AI theme workshop, configure the existing gateway connection, and try a brief. The app reports a successful connection only after receiving and validating a real response. Actual authenticated Project Manager interaction was not exercised; its source, tests, production deployment and source hashes were verified.
