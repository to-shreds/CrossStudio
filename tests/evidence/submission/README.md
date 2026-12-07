# Export verification evidence

Checked December 7, 2026. These are engineering fixtures with synthetic clue labels and fictional contact details.

The host suite passed 62 exporter/preflight assertions and 10 Java import assertions. puzpy 0.6.0 independently read four Unicode PUZ files and two legacy files, checked checksums, clue order, rebuses and circles, and wrote reference round-trip files. `host-validation.json` identifies the source and file hashes.

The actual Android API 30 PDF harness generated eight PDFs totaling 54 pages. `native-pdf-validation.json` records their SHA-256 values, page counts, native runtime and production-source hashes. Every editor clue was compared after ordinary Unicode ligature normalization; all text spans were checked against page margins. The PDF cover contact sheet shows all eight output cases. Detailed rendered clue and continuation pages accompany it.

Visual review found legible grid numbers and letters, preserved circles, clear full-token rebus legends, aligned clue/answer columns, and correct long-clue continuation without clipping or overlap. The large page counts deliberately stress very long clues and are not a typical puzzle’s print length.

The PDF files themselves are generated under `build/submission-pdfs/` and can be reproduced with the separate `tooling/pdf-smoke/` harness. The real application’s projects are not changed by that harness.
