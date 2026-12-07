# Final engine evidence

The final production bundle is `engine/dist/crossword-engine.js`, SHA-256 `c2248235f831209ee2416e14274b2b19b284573d3dd57e24b8b5f6b9aac0fbfd`. The final engine unit and exhaustive small-grid suite has 12 passing tests. Runtime and UI gates performed through Javet have separate records under the project’s `build/` directory.

The authoritative final Node records are:

* `latest-familiar-1.json`: actual cold searches on the 15×15 and 21×21 layouts, seed 1, with one extra second of optimizer execution after the first complete witness.
* `live-edits-familiar-15.json`: six changes that actually invalidate the preceding 15×15 witness.
* `live-edits-familiar-21.json`: six changes that actually invalidate the preceding 21×21 witness.

Each final record identifies the exact bundle and vocabulary input hashes. The profile is Familiar, minimum original source score 50, all 123 default exclusions, and the unchanged separate token/exception model. There are 64,831 eligible answers. Every published answer set in these runs passes independent engine validation, contains no repeated answer, and has zero manual vocabulary exceptions. Each edit record stores the complete resulting grid for another implementation to verify.

| Measurement | 15×15 | 21×21 |
|---|---:|---:|
| First complete cold fill, seed 1 | 308 ms | 2,532 ms |
| Global feasibility restarts before cold result | 0 | 2 |
| Valid Across and Down answers per grid | 78 | 144 |
| Six successive changing-word fill times | 134, 420, 8, 9, 40, 6 ms | 9,103, 697, 2,054, 442, 436, 304 ms |

These are host Node/V8 measurements, not physical Android device measurements. They exclude the initial dictionary/model load, which took 1,435 ms in the final cold run. A requested search slice is a cooperative target. The longest observed slice in these final edit runs was 185 ms, and the native host must retain its background execution and hard cancellation support.

The edit target is a different preexisting valid fill. It is used only to choose reproducible, known-feasible manual words. The solver receives those manual words and the previous displayed witness as hints; it never receives the target completion. Compatible words already present in the newly computed witness are skipped when selecting the next measured edit. Manual choices accumulate across the six edits.

The difficult 21×21 change from ALABAMA to ARTFORM took 9,103 ms and six restarts in the final run. It previously failed to find a completion within a 15-second trial without restarts. Cold 21×21 seed 1 previously produced no witness within 30 seconds. Those observed failures are retained in `before-restarts-live-edits-familiar-21.json` and `before-restarts-cold-familiar-1.json`. The former is explicitly identified as a record reconstructed from the actual command output after the standard report was replaced by a subsequent trial.

Other records in this directory are development comparisons. Some use source Clean instead of Familiar, earlier exclusion sets, or the separate Python fixture generator. They do not establish performance or vocabulary eligibility for the final production profile. Python fixture-generation timings are never app timings. The retained Crosshare comparison path has its own bounded search behavior; its candidate-visit counts are not directly comparable to those of the exact feasibility finder.

These cases establish real complete refilling under the stated constraints. They do not establish that every edit, every block layout, or every impossible position can be resolved immediately. A time limit or restart remains an uncertain search state; only a direct contradiction or actual exhaustive global feasibility search establishes impossibility within the active dictionary.
