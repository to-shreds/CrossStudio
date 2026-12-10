# Repair and Improve Around This Square on production dictionaries

The tests started from the checked Advanced Curated gallery fills in `fixtures/layout-audit.json` with pangram and repeat requirements. A separate evaluator reconstructed every across and down answer, checked vocabulary and duplicates, and compared all cells outside the allowed changes. Rows and columns below start at one.

| Layout | Starting edit | Result |
|---|---|---|
| Daily `open-15-2`, Repair | Changed the first square from R to Q, erased the square to its right and the one below it, and locked AREAS. | The independent search confirmed a contradiction. Repair changed Q back to R, completed the two blanks and retained the other 182 entered letters. |
| Sunday `original-21-4`, Repair | Made the same corner edit and locked MINDS. | The independent search confirmed a contradiction. Repair restored R, completed the blanks and retained the other 362 entered letters. |
| Daily `open-15-2`, Improve Around | Changed row 7, column 6 to A to create a valid fill with one repeated family. Locked ROBBIE elsewhere. | The 5 × 5 search changed one square, taking DRAGS to DRUGS and ATE to UTE. The independently counted repeated families fell from one to zero. |
| Sunday `original-21-4`, Improve Around | Changed row 13, column 21 to I to create a valid lower-scoring fill. Locked ROBERTO elsewhere. | The region clipped at the right edge. One square changed, taking FIE to FEE and LEI to LEE. The independently evaluated mean answer score rose from 70.5 to 70.9. Q was still missing. |

All four examples also passed through the real Android activity under Robolectric. The tests opened Repair workshop or Improve around this square, chose a result, previewed it, tapped Apply, and undid it. A separate evaluator read the applied grids and checked all 78 daily entries and 144 Sunday entries against Advanced Curated. The one-square edits, lock tokens and rollback matched the table.

The finite two-witness Java/V8 fixture separately applied and undid positive Repair and Improve proposals on both sizes. Its known answers establish the expected one-square result independently of the production dictionary ranking.
