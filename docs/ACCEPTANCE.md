# Crossword Studio 0.2 acceptance criteria

The principal requirement remains actual complete-grid filling during manual construction. The new authoring tools must preserve that rule and the constructor’s work. [VERIFICATION.md](VERIFICATION.md) records results and pending checks; [historical acceptance criteria](history/ACCEPTANCE-0.1.0.md) retain the original scope.

| Requirement | Acceptance evidence |
| --- | --- |
| Both grid sizes | Separate 15 × 15 and 21 × 21 editor, fill, rebus, theme and export cases |
| Fixed work preserved | Every witness checked against all fixed cells and blocks; current-grid theme plans cannot overwrite fixed entries |
| Suggestions remain provisional | Save/restore and migration keep cached suggestions separate from fixed letters |
| Actual complete fill | Crossings, full rebus tokens, vocabulary eligibility and duplicate answers checked independently before display |
| Honest failure states | Contradiction or exhausted exact search distinguished from timeout, cancellation and bounded placement failure |
| Current edit wins | Revision isolation, cancellation and stale-result rejection |
| Layout choice | 48 presets with checked geometry, accurate counts and filters; only reference-backed presets labeled as having checked fills |
| Keyboard default | Construction keyboard initially visible, with a functioning hide/show control |
| Clue authoring | Main-screen access, autosave, navigation, factual sources, retained drafts, stable geometry identity and explicit review after answer changes |
| Clue history | NYT filter and source dates shown; local wording comparison; no uniqueness guarantee; offline writing survives service failure |
| Theme placement | Required words and revealer retained; location/symmetry preferences enforced; offered options include completed checked fills |
| Rebus and circles | One full 2–12-letter token shared by both crossings; circles and tokens survive saves and supported interchange |
| AI boundaries | Explicit network request; managed authorization; validated bounded response; no grid coordinates or unchecked grid edits from AI |
| Publisher preparation | Missing/stale clues and missing planned themes flagged; contacts, titles, counts and profile restrictions checked; current official links accessible |
| Interchange | Genuine PUZ checksums, numbering, Unicode/legacy behavior, rebus and circle extensions verified by an independent parser |
| PDF output | Actual native PDF generation, readable filled/blank grids, clue/answer columns, pagination, contact details, and full rebus legends |
| Correct submission format | WSJ PUZ/text distinguished from PDF review; LAT PDF/rebus incompatibility explicit; NYT current compliance unverified |
| State safety | Atomic saves, saved projects, authoring-preserving Undo/Redo, migration and failed-import preservation |
| Offline core | Filling, grid/clue editing, project storage and exports function without reference/AI services |
| APK update | Existing package/signing identity preserved; build/signature/alignment checked; final native upgrade and interaction evidence required |
| Optional network deployment | Backend regression results distinguished from production deployment and an authenticated successful request |

## Evidence standards

Report dictionary loading separately from search. Distinguish a compatible cached completion, a nearly complete manual grid, and a fresh solve after incompatible changes. Include unresolved cases alongside successful completions. Host Node/V8, host Javet/V8, and software-emulator measurements must not be described as physical-phone benchmarks.

Readiness claims follow the actual source revision and APK hash being tested. Older benchmark files stay available with their original hashes and release labels. A native PDF smoke app proves its exact production PDF classes on Android; it does not by itself prove every screen of the complete app.

## Editorial and product limits

A source rating and Familiar filter are eligibility rules. They do not prove that every answer is ordinary, idiomatic, or well suited to a particular editor. The app preserves user bans and allows deliberate manual exceptions. The source’s top score band is insufficient to claim a finished personal editorial optimizer.

Theme search is bounded and does not prove a global optimum. Historical clue matches do not certify originality. Publisher preflight cannot replace editorial judgment or inaccessible current instructions. The constructor reviews exported material before sending; the app does not submit it automatically.
