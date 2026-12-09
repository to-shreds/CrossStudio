# Curated vocabulary: what it is, where it comes from and its limits

Curated is a vocabulary profile that sits between Familiar and Clean. It is computed in memory when the app loads its dictionary. No merged or rescored word list is distributed: the crossword dictionary, the frequency model, the phrase evidence and the rule file below stay separate files under their own terms.

## Inputs

- `wordlist.txt`, the pinned Spread the Word(list) dictionary (CC BY-NC-SA 4.0, see `NOTICE.md`). Its scores are not changed. Curated applies the same source minimum of 50 as Familiar and Clean.
- `familiar-tokens.txt` and `familiar-exceptions.txt`, the Familiar gate (see `FAMILIARITY_NOTICE.md`).
- `quality-tokens.txt` and `phrase-lemmas.txt`, the Advanced word-quality inputs derived from wordfreq 3.1.1 and WordNet (see `QUALITY_NOTICE.md` and `WORDNET-LICENSE.txt`). Curated needs these, so it is unavailable if they are missing.
- `curated-rules.txt`, original editorial data for this project, dedicated to the public domain under CC0 1.0: https://creativecommons.org/publicdomain/zero/1.0/ . It holds two plain lists of answers and nothing else: no scores, frequencies or definitions from any source.

## The rule, in order

An answer that passes the source minimum and is not excluded by the constructor is in Curated when the first matching line says so:

1. It is on the `[remove]` list: out.
2. It is on the `[restore]` list: in.
3. Familiar admits it: in.
4. It has fewer than five letters: out. Short answers enter only through lines 2 and 3.
5. The frequency model lists it as a whole word (estimated Zipf frequency 2.0 or more): in.
6. It is a documented phrase whose every word is in ordinary use (Zipf 2.8 or more, 3.0 for one- and two-letter words): in.
7. It is a regular inflection (a plural or third-person form in S, or a form in ED or ING) of a listed word of four or more letters: in.
8. It has six or more letters and either is a documented phrase with whole-answer Zipf of 1.6 or more, or segments into at most four very common words (each Zipf 3.5 or more, 4.5 for one- and two-letter parts): in.
9. Otherwise: out.

The constructor's personal exclusions and ratings always win. A custom, required or locked answer that the constructor designates is allowed for that puzzle only and does not widen the profile.

## The two lists

`[remove]` holds 123 answers: the individually selected obscure names and forced entries from the trial in `scripts/data/curated_trial.mjs`, including CORA, INA, LILI and YASIR. (YAZIR was reported by the owner but is not in the pinned dictionary.) Thirty-five of them would otherwise pass as Familiar; the rest are listed so later rule changes cannot readmit them. This is a list of specific answers, not a ban on names, cultural references, foreign-derived words or abbreviations.

`[restore]` holds 1,817 three- and four-letter answers. 1,290 come from the trial's reviewed list. 527 were added during 1.1 development (137 three-letter and 390 four-letter) by reading every remaining Clean answer of those lengths and keeping ordinary words, everyday abbreviations, household brands, well-known places and people, common interjections and natural short phrases, while leaving out partial phrases, obscure names, variant spellings and crossword-only entries. Examples kept: OBOE, EON, QUIP, VEX, ZITI, JINX, EPEE. Examples left out: ASTO, REAIR.

## Why the short list matters

The trial as first written (Familiar plus 9,780 restorations, 74,576 answers) reproduced exactly from the pinned data. Fill tests then showed where vocabulary limits fills. On the 35 hardest sampled daily layouts, adding every Clean three- and four-letter answer to a Curated candidate raised fills from 10 to 22, while adding every Clean answer of seven or more letters raised them only to 12. Short answers decide whether an open grid can be filled, so they were reviewed individually rather than admitted or rejected by frequency. The whole-word threshold for longer answers was also lowered from the trial's Zipf 2.7 to the model's floor of 2.0, and regular inflections and conservative compounds were added, because real fills kept needing ordinary words such as inflected verbs that the stricter line rejected.

## Size, with the starting exclusions and before personal ratings

| Letters | Familiar | Curated | Clean |
|---|---|---|---|
| 3 | 1,110 | 1,353 | 1,526 |
| 4 | 2,210 | 3,138 | 3,632 |
| 5 | 3,304 | 6,199 | 7,549 |
| 6 | 5,001 | 8,551 | 10,238 |
| 7 | 9,411 | 15,824 | 20,538 |
| 8 | 10,312 | 15,403 | 19,251 |
| 9 | 9,659 | 13,336 | 16,456 |
| 10 | 8,310 | 11,133 | 13,727 |
| 11 | 5,679 | 7,631 | 9,667 |
| 12 | 2,771 | 3,809 | 4,978 |
| 13 | 2,447 | 3,356 | 4,471 |
| 14 | 1,402 | 1,999 | 2,775 |
| 15 and longer | 3,215 | 4,051 | 5,456 |
| All | 64,831 | 95,783 | 120,264 |

With the Advanced score corrections applied, Curated holds 95,997 answers. Curated contains every Familiar answer except the 35 removed ones. The engine test `engine/tests/curated.test.mjs` pins these sizes and examples, and checks that every search path (fill, word choices, repair, Improve, theme placement and independent validation) uses the same profile.

## Practical limits

Frequency and phrase evidence estimate exposure. They do not prove that an answer is fair, current or pleasant, and the usage data mostly reflects material through about 2021. Curated admits more marginal answers than Familiar: in development samples a Curated fill held about four answers the quality review flags as weak, against fewer than one for Familiar and about seven for Clean. It fills many more layouts than Familiar and fewer than Clean. The finished crossword still needs editorial review, and one tap on an answer's rating or exclusion overrides the profile.

Keep this notice, the rule file and the notices named above together when redistributing them. This notice does not alter the terms of the dictionary, the frequency model or the phrase evidence.
