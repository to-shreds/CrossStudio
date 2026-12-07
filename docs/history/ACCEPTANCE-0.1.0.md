# First-build acceptance criteria

The principal product requirement is actual complete-grid filling during manual construction. Pattern matching, predicted fillability, or a reassuring color alone does not satisfy it.

| Requirement | Verification |
| --- | --- |
| Both grid sizes | Separate 15 × 15 and 21 × 21 fixtures, editor states, and completion checks |
| Fixed letters preserved | Full witness comparison against every manual square, plus edit regressions |
| Suggestions remain provisional | Save/restore tests ensure suggested letters never become fixed |
| Actual full completion | Every emitted answer must be eligible, crossings must agree, blocks must match, and duplicate answers must be absent |
| Dictionary restrictions | Exact score threshold and banned-word membership checked after search, not only before it |
| Current edit wins | Revision isolation and native hard-cancellation/context-reuse checks |
| Honest failure state | Direct contradictions distinguished from incomplete or bounded searches |
| Offline operation | Dictionary, solver, and runtime inside APK; no network permission |
| State safety | Atomic local saves, multiple projects, session undo/redo, and import failure preservation |
| APK viability | Java compilation, DEX conversion, native ABI and page alignment, APK signature, and installation/launch checks where available |

## Performance evidence

Report dictionary loading separately from search. Distinguish a compatible cached completion from a fresh solve. Record full-grid completions after actual changes to manually fixed words, for each size. Report timeouts and unsuccessful cases alongside successes. A host JVM/V8 or Node/V8 result is not a phone benchmark, and software-emulator timing must not be presented as a phone measurement.

## Editorial limits

A minimum source score is an eligibility rule, not a promise that every answer is familiar. Review the default sample fills for obvious obscure vocabulary, maintain explicit editable exclusions, and retain the original source ratings. The source’s top tier does not supply enough distinctions to claim a finished editorial optimizer.
