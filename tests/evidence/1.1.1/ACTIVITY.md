# Android activity checks

The release branch's UI scenarios use the real activity and views under Robolectric with Android hardware rendering. The native emulator acceptance runs separately.

| Case | Observation |
|---|---|
| Fill missing | Keep advanced, a suggested square was erased, the toolbar restored the hole, Undo restored the partial draft, and the Fill & repair action completed it again. |
| Button layout | All eight native previews and applied arrangements passed in portrait on a 412 × 915 dp phone, at 360 × 640 dp with 1.3x fonts, and on a 915 × 412 dp landscape Sunday grid. The search revision, selected square and letters stayed the same. A named preset moved an action from top to bottom and the per-puzzle reset restored inheritance. |
| Settings | Opened all ten groups, exposed inherited overrides, explicitly set a puzzle override equal to its global value, then removed the override. Returning from Appearance restored the open group. |
| Historical references | A stand-in single-answer response showed the Wednesday estimate in full history with filtering and sorting. |
| Autoclue | Preview left the grid and clues untouched. Apply stored historical provenance. Undo removed the draft, Redo restored it, and New clue chose a different eligible wording. The transport recorded one explicit lookup. The batch and reroll made zero requests. |

The following images are reduced copies of actual activity renders. The reference wording in the Autoclue test is synthetic.

[Construction preview](preview-Construction.webp) · [Applied arrangement](grid-Construction.webp) · [Collapsed Settings](settings-1.webp) · [Weekday history](weekday-history.webp) · [Autoclue preview](autoclue-preview.webp)
