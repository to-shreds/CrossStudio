# Advanced fill word-quality data: attribution and scope

Advanced fill is optional and off by default. It reorders eligible answers by an estimated word quality and admits a short, enumerated list of corrected entries. Standard fill reads none of these files. Three separately licensed inputs are shipped as separate files and combined only in memory on the device, by `scripts/data/quality.js`. No combined database is distributed or relicensed.

## 1. Word frequencies: `quality-tokens.txt`

Derived from **wordfreq 3.1.1** by **Robyn Speer**, English large word list, and distributed under **Creative Commons Attribution-ShareAlike 4.0 International**: https://creativecommons.org/licenses/by-sa/4.0/ . Source project: https://github.com/rspeer/wordfreq . The English data file SHA-256 is `dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c`, the same pinned data as the Familiar model.

wordfreq combines several sources. It includes freely available **SUBTLEX** word-frequency data by **Marc Brysbaert and colleagues** (http://crr.ugent.be/programs-data/subtitle-frequencies), Google Books Ngrams and Syntactic Ngrams, the University of Leeds Internet Corpus, Wikipedia, ParaCrawl and OPUS OpenSubtitles 2018 (https://www.opensubtitles.org/). The full upstream credits are retained in `wordfreq-UPSTREAM-CREDITS.md`, and the wordfreq software, used only at build time, is Apache-2.0 (`wordfreq-CODE-LICENSE.txt`).

Changes: `scripts/data/build_quality_model.py` reads the pinned wordfreq data and no crossword dictionary. It keeps letter tokens with an estimated Zipf frequency of at least 2.0, normalizes case and diacritics, removes apostrophes, limits tokens to 1 through 21 letters, and records each token's Zipf frequency rounded to one decimal place. It is not original wordfreq data and is not endorsed by its author.

## 2. Phrase word breaks: `phrase-lemmas.txt`

Derived from **Princeton WordNet 3.0** (https://wordnet.princeton.edu/), from the archive at https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip with SHA-256 `cbda5ea6eef7f36a97a43d4a75f85e07fccbb4f23657d27b4ccbc93e2646ab59`. The file lists multiword lemmas, uppercased with their word breaks, so that a run-together phrase such as PIECEOFCAKE is scored as PIECE OF CAKE rather than as an unknown word.

WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved. It is used under the WordNet 3.0 license, reproduced in full in `WORDNET-LICENSE.txt`, which permits use, copying, modification and distribution without fee provided the copyright notice, statements and disclaimer appear on all copies. THE DATABASE IS PROVIDED "AS IS" AND PRINCETON UNIVERSITY MAKES NO REPRESENTATIONS OR WARRANTIES, EXPRESS OR IMPLIED. The name of Princeton University may not be used in advertising or publicity pertaining to distribution of the software and/or database.

## 3. Score corrections: `score-corrections.txt`

Each line restates an entry from the pinned **Spread the Word(list)** snapshot by **Brooke Husic and Enrique Henestroza Anguiano** with a corrected score of 50. The restated entries remain under **CC BY-NC-SA 4.0**, like the dictionary they come from; its authors do not endorse Crossword Studio. The selection of entries and the review notes in `score-corrections-review.txt` are original project work dedicated to **CC0 1.0**.

An entry is included only when `scripts/data/build_score_corrections.py` verifies all of these: it exists in the upstream snapshot with a score below 40, it is absent from the application wordlist, its word breaks are a WordNet 3.0 multiword lemma, and every content word has a wordfreq Zipf frequency of at least 4.0 (short function words at least 3.0). The result is 214 entries, listed with their evidence in `score-corrections.json`. They are used only in Advanced fill; the Standard wordlist, its 64,831 Familiar entries and every upstream score are unchanged.

## How the score is used

A word's quality is 70 percent frequency (whole word, or for a WordNet phrase the combined frequency of its words less a small phrase discount) and 30 percent source rating, less a fixed penalty for an apparent abbreviation or an unproven split that ends in a function word. A split that WordNet does not confirm is capped well below a confirmed phrase. The score only orders eligible candidates and the background optimizer's preference; it never decides whether a fill is valid, which the exact solver and independent validator still check.

Personal ratings sit above the score: Preferred answers come first, Discouraged answers only when nothing else completes the grid, Excluded answers never. Answers the constructor types are never scored, flagged or rejected.

## Practical limits

Frequency estimates exposure in text through about 2021, not editorial quality, and can undercount recent names and communities poorly represented in the source corpora. WordNet 3.0 dates from 2006; a missing lemma does not mean a phrase is unnatural. The corrections fix specific, verifiable scoring errors; they are not a claim that the remaining scores are right. The finished crossword still needs editorial review.

Keep these files, this notice, the upstream credits and the license texts together when redistributing them.
