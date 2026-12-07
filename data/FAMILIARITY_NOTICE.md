# Familiarity model attribution and scope

The frequency token model in `familiar-tokens.txt` is derived from **wordfreq 3.1.1**, by **Robyn Speer**, using its English large word list. The model is distributed under **Creative Commons Attribution-ShareAlike 4.0 International**: https://creativecommons.org/licenses/by-sa/4.0/ . It remains separate from the crossword dictionary, whose CC BY-NC-SA terms continue to apply to that dictionary.

Source project: https://github.com/rspeer/wordfreq . Pinned package: https://pypi.org/project/wordfreq/3.1.1/ . The package wheel SHA-256 is `4b1c6ecffc6198be3396d5cf871c4423ca71c907c231348d352dd54d62b97473`. Its English data file SHA-256 is `dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c`.

The wordfreq software used at build time is Apache-2.0 licensed. Its source notice and license are retained in `wordfreq-UPSTREAM-CREDITS.md` and `wordfreq-CODE-LICENSE.txt`. The application includes the small derived token model, not the Python package or its complete frequency database. Do not describe the model as original wordfreq data or as an endorsed wordfreq product.

## Source credits

Wordfreq combines several sources. In particular, it includes freely available **SUBTLEX** word-frequency data created by **Marc Brysbaert and colleagues**. The upstream credits identify SUBTLEX-US, SUBTLEX-UK, SUBTLEX-CH, SUBTLEX-DE, and SUBTLEX-NL and their authors. The data remains freely available at http://crr.ugent.be/programs-data/subtitle-frequencies . The original credits and research citations are preserved in the accompanying upstream-credits file.

Other credited sources include Google Books Ngrams and Syntactic Ngrams, the University of Leeds Internet Corpus, Wikipedia, ParaCrawl, and OPUS OpenSubtitles 2018. OpenSubtitles data originates from https://www.opensubtitles.org/ and is credited here and in the upstream notice. The model contains aggregate frequency classifications; it does not republish social-media posts, subtitles, or book passages.

Suggested software citation from upstream: Robyn Speer. (2022). *rspeer/wordfreq: v3.0 (v3.0.2).* Zenodo. https://doi.org/10.5281/zenodo.7199437 . This build uses package version 3.1.1, as separately pinned above.

## Changes made for this project

`scripts/data/build_familiarity.py` reads the pinned English wordfreq data and no crossword dictionary. It retains letter tokens with estimated Zipf frequency at least 3.0, normalizes case and diacritics, removes apostrophes, and limits normalized token length to 3–21. It does not join arbitrary punctuation or spaces. Tokens at or above 3.8 are additionally marked as possible phrase components. The output records only these two classifications, not numeric word frequencies.

The authored exceptions in `familiar-exception-surfaces.txt` and `familiar-exceptions.txt` are a separate **CC0 1.0** contribution: https://creativecommons.org/publicdomain/zero/1.0/ . They preserve a small set of familiar contemporary references, culturally varied names, foods, common initialisms, and independently authored long phrases that the historical corpus can miss. An exception does not raise a crossword dictionary score or override a user ban.

At runtime, `scripts/data/familiarity.js` tests each candidate from the crossword dictionary against the separate frequency model. A candidate passes through a whole token, an editorial exception, or conservative segmentation into known components. Segmented answers must contain at least two components of at least three letters, may use at most two members of an explicit 20-word function-word list, and have at most four segments, or five for answers of at least 16 letters. Arbitrary one- and two-letter splitting is rejected. The result is an in-memory eligibility set, not a newly relicensed combination of the source databases.

Source crossword ratings remain unchanged. The default Familiar profile applies a source minimum of 50, this additional gate, and the constructor’s bans. The source Clean and Broader profiles can explicitly widen the choice. Complete custom answers deliberately entered by the constructor remain permitted by the engine.

## Practical limits

Frequency is an estimate of exposure, not a proof that an entry is familiar, suitable, current, or pleasant. This is an English-language model whose underlying usage mostly reflects material through about 2021. It may undercount recent names and communities that were poorly represented in its source corpora. The small exceptions list cannot repair all such gaps.

Segmentation checks component familiarity. It does not prove that the combined phrase is idiomatic. A rare proper name can also coincide with familiar components. Source dictionary scores, the conservative segmentation rules, starter exclusions, editable personal bans, and direct review are complementary checks. The finished crossword still needs editorial review.

Keep the model, this notice, source credits, and license links together when redistributing it. This notice does not alter the separate terms of Spread the Word(list), the original long-phrase supplement, or the application code.
