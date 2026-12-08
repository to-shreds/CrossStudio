# Publisher sources

## New York Times profile in 0.3.0

The source for this implementation is the constructor-supplied guideline text dated November 25, 2026, recorded in HANDOFF.md. The usual entry limits are 78 themed daily, 72 themeless daily and 140 Sunday. The profile checks actual Across and Down entries, open-cell connectivity, fully checked squares, three-square minimum, rotational symmetry, contact details, completion and clue review. Symmetry and over-limit exceptions require editorial consideration. Block distribution, duplicate answers, flagged crossings, abbreviations, long partials, theme consistency and original cluing receive editorial prompts. Local clue comparisons and the included small editorial review list have limited coverage. The PDF includes the numbered solution and contact details on the same page and double-spaced clues with corresponding answers flush right. The filename uses LastName_PuzzleTitle. Published rights, queue guidance and any time-limited notice are shown with the supplied profile. Check the official portal before sending. No automated submission is provided.

## Historical 0.2.0 source review


Checked December 7, 2026. Profiles describe American newspaper crosswords, not cryptic submissions. All output remains on the constructor’s device until the constructor explicitly shares it. The app does not send submissions.

## Wall Street Journal

Primary source: editor Mike Shenk’s currently linked specifications, https://mikeshenk.com/wsj/WSJCrosswordSpecs.pdf . Editor index: https://mikeshenk.com/wsj/ . Retrieved directly and through web retrieval.

Regular crossword submissions use Across Lite PUZ or a text file/email containing the answer grid and tab-delimited clue/answer rows. The PDF button in this app therefore creates a review copy, not a claimed WSJ submission attachment. All submissions need the constructor’s name, mailing address, email, and telephone number. Both sizes need a title. Normal maxima are 78 answers for 15 × 15 and 140 for 21 × 21; up to 144 may be considered in exceptional Saturday 21 × 21 cases. Rebuses are used sparingly. These exception-sensitive editorial rules produce warnings rather than an invented universal ban.

The separate WSJ cryptic specifications require different material and are not applied to ordinary American newspaper grids.

## Los Angeles Times

Primary chain: editor Patti Varol’s site, https://www.pattivarol.com/about , links the current submission document at https://docs.google.com/document/d/1wGDDHu82YSwtLkIV500CHyr10AmMBDEP/edit . The document’s filename says 2022, but its text identifies Katie Hale and is signed pv/kh 2/10/23. Both public export TXT and original DOCX were retrieved and checked. Canonical public TXT: https://docs.google.com/document/d/1wGDDHu82YSwtLkIV500CHyr10AmMBDEP/export?format=txt . The dated document is the one the editor currently links; the app does not invent a newer revision.

The editor prefers CCW, CFP, or PUZ files, expressly rejects Word documents and PDFs, and permits only one letter per square. LAT submission preflight therefore treats a rebus as incompatible. PDF output is a review copy.

Daily themed maxima are 78 answers, with at least 45 theme squares and preferably four or more theme entries; three 15-letter themers may be acceptable. Fewer than 43 blocks is preferred. Themeless 15 × 15 maxima are 72 answers. Sunday maxima are 144 answers, at least six theme entries and 84 theme squares, with well under 80 blocks preferred. Daily puzzles have no title; Sundays need a theme-related title. The code separates hard structural requirements from editorial preferences and reports theme-square checks only from entries explicitly marked as themes.

The guidelines ask for at most three unanswered submissions and one puzzle per email. A specific subject line and a theme-entry/clue list are helpful; the app prepares these for review without transmitting them.

## New York Times

Official guidelines: https://www.nytimes.com/article/submit-crossword-puzzles-the-new-york-times.html . Official portal: https://www.nytimes.com/puzzles/submissions/crossword . Both returned HTTP 403 in direct retrieval, and the web retrieval tools could not read their contents. This is a material verification limit.

The app can produce a traditional NYT-style PDF with a numbered filled grid, contact details, and double-spaced clues on the left with answers at the right, using US Letter pages. This is labeled a formatting draft until the constructor checks the current official instructions. It is not represented as currently verified NYT submission compliance. No submission-window date, payment rate, AI prohibition, or originality standard is invented from an inaccessible primary page.

## PUZ interchange

Primary implementation reference: https://github.com/alexdej/puzpy/blob/master/FileFormat.md and https://github.com/alexdej/puzpy/blob/master/puz.py . This is the puzpy authors’ reverse-engineered format documentation, not a publisher’s submission policy. The app independently implements the binary format and tests its output with puzpy. The default output uses PUZ 2.0 UTF-8, retaining curly quotes and other Unicode text. Crossword Compiler’s own update history explicitly confirms version 2.x PUZ import/export and Unicode clue/info support: https://www.crossword-compiler.com/history.html . An explicit legacy PUZ 1.3 option normalizes curly quotes, long dashes, and ellipses to simple punctuation and rejects other text outside Latin-1 rather than replacing it silently. Its UI must show the compatibility note before that choice. Grid letters remain ASCII, with full multi-letter answers represented in GRBS/RTBL rebus extensions. Circled cells use GEXT. The reader validates header/global/masked checksums and extension checksums before use.

Across Lite’s own text-format documentation: https://www.litsoft.com/across/docs/AcrossTextFormat.pdf .
