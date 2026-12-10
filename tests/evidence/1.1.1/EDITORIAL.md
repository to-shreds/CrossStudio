# Editorial comparison

Same eight cases from fixtures/bench-1.1 (catalog, heldout and constrained), seed 11, CPU clock, solver 2, Advanced Curated, Quick, both requirements, 15 s daily and 40 s Sunday. The before run used an unmodified checkout at 3c804a0, including its original rules. The after run used the reviewed vocabulary. The independent bench-evaluate tool reconstructed every entry, checked eligibility, blocks, constraints, letters and repeat families. The two JSON reports beside this record include all completed grids. The two reported contradictions in the after run were independently confirmed.

| Measure across eight runs | 1.1.0 | 1.1.1 |
|---|---:|---:|
| Valid completions | 8 | 3 |
| Pangrams | 7 | 2 |
| No strict repeated family | 8 | 3 |
| Both requirements | 7 | 2 |
| Invalid witnesses | 0 | 0 |
| Median total time, CPU clock | 4.16 s | 15.30 s |
| Median process CPU | 5.16 s | 15.82 s |
| Peak process RSS | 682 MiB | 435 MiB |

Read across and down without using a frequency score, the previous grids included STEPLOG, ESPTEST, HASTERT, SNAPLESS, HIATT, TYGER, IDEST and LAOTSE. Several ask for uncommon reference knowledge or artificial phrasing. The current completed grids contain recognizable longer answers including MINECRAFT, QUEENBEE, ANNIHILATION and TABLESAW. SRS, TSO, UTE, DIT, ERG, HEROS, EGOT and HQS still warrant editorial review. The small sample and fewer completed grids limit comparisons. No completion was found on three daily layouts within the allowance. Two other fixtures had independently confirmed contradictions. A next experiment is to review the short restored abbreviations against constructor judgments using a fresh held-out sample.

Current Standard profile counts with the shipped starting exclusions are 24,699 Familiar, 26,934 Curated, 120,258 Clean, and 183,591 Broader. Advanced Curated admits 27,148. Personal ratings remain separate. Tests retain the exact 1.1.0 Curated rules for historical size and admission regressions. The 46 frozen Standard traces load their original inputs.
