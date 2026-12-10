# Curated vocabulary

## Version 1.1.1

New and existing puzzles use the saved profile. The packaged rule file adds two sections, both original CC0 editorial data. The engine combines these inputs in memory. An automatic exclusion applies across every profile and takes precedence over personal preference during search. It does not modify any stored rating. A fully entered or locked answer and an explicitly required answer keep their existing exceptions. No stored puzzle needs conversion.

The Familiar gate now accepts whole frequency tokens and reviewed expressions. With these inputs a split into familiar words no longer suffices. Curated accepts the reviewed short list, whole editorial exceptions (including the original long-phrase supplement) and reviewed expressions such as PEDALTOTHEMETAL. Other short words need whole-token Zipf 3.9, longer words 3.55. A documented WordNet phrase can enter when its parts have Zipf 3.35 or higher (4 for one or two letters). An inflection needs whole-token evidence of at least 2.65 and a recognized base. Reviewed removals and their forms take precedence. No general rule excludes names, borrowed words or multiword answers.

Clean and Broader retain their source-score thresholds and gain the automatic exclusions. The 1.1.0 rules and measurements below describe the released historical inputs.

## Version 1.1.0

Curated is a vocabulary profile that sits between Familiar and Clean. It is computed in memory when the app loads its dictionary. No merged or rescored word list is distributed: the crossword dictionary, the frequency model, the phrase evidence and the rule file below stay separate files under their own terms.

## Inputs

- `wordlist.txt`, the pinned Spread the Word(list) dictionary (CC BY-NC-SA 4.0, see `NOTICE.md`). Its scores are not changed. Curated applies the same source minimum of 50 as Familiar and Clean.
- `familiar-tokens.txt` and `familiar-exceptions.txt`, the Familiar gate (see `FAMILIARITY_NOTICE.md`).
- `quality-tokens.txt` and `phrase-lemmas.txt`, the Advanced word-quality inputs derived from wordfreq 3.1.1 and WordNet (see `QUALITY_NOTICE.md` and `WORDNET-LICENSE.txt`). Curated needs these, so it is unavailable if they are missing.
- `curated-rules.txt`, original editorial data for this project, dedicated to the public domain under CC0 1.0: https://creativecommons.org/publicdomain/zero/1.0/ . It holds two plain lists of answers and nothing else: no scores, frequencies or definitions from any source.
- `repeat-rules.txt`, the reviewed exceptions of the repeated-word classifier, also original editorial data under CC0 1.0. Curated asks the classifier which word an answer is a form of (line 3 and line 6 below). The classifier decides that at run time from the dictionary, the frequency model and the phrase evidence above; the rule file only names the words where that evidence is not enough, each with its reason.

## The rule, in order

An answer that passes the source minimum and is not excluded by the constructor is in Curated when the first matching line says so:

1. It is on the `[remove]` list: out.
2. It is on the `[restore]` list: in.
3. It is a form of an answer on the `[remove]` list (JUDDS and JUDD): out.
4. Familiar admits it: in.
5. It has fewer than five letters: out. Short answers enter only through lines 2 and 4.
6. It is a form of an answer that this rule admits (VEXES and VEX, EPEES and EPEE): in.
7. The frequency model lists it as a whole word (estimated Zipf frequency 2.0 or more): in.
8. It is a documented phrase whose every word is in ordinary use (Zipf 2.8 or more, 3.0 for one- and two-letter words): in.
9. It has six or more letters and either is a documented phrase with whole-answer Zipf of 1.6 or more, or segments into at most four very common words (each Zipf 3.5 or more, 4.5 for one- and two-letter parts): in.
10. Otherwise: out.

A form is a plural or third-person form in S, a form in ED or ING, or a listed irregular form, as the repeated-word classifier reads it (`formBase` in `engine/src/policy.js`). The classifier needs evidence that the longer answer really is a form, so an ordinary word that only looks like a form of a removed name is not treated as one: ARIES, BREAD, BREED, LILIES, RAPPED and RAPPING stay in although ARIE, BREA, BREE, LILI and RAPP are removed. Until December 9, 2026 line 6 asked whether the frequency model listed a base of four or more letters. That left out forms of the reviewed short words (VEXES, EPEES, QTIPS, ADZES, JETES, JILTS) and admitted forms of removed answers (JUDDS, KITTS, THEAS, TITOS, EPALABS). Forms whose word is not in Curated (ESTOS, AVIAS, HOJOS, NENES) are no longer admitted on the strength of that word's frequency.

The constructor's personal exclusions and ratings always win. A custom, required or locked answer that the constructor designates is allowed for that puzzle only and does not widen the profile.

## The two lists

`[remove]` holds 130 answers. 123 are the individually selected obscure names and forced entries from the trial in `scripts/data/curated_trial.mjs`, including CORA, INA, LILI and YASIR. (YAZIR was reported by the owner but is not in the pinned dictionary.) Thirty-five of them would otherwise pass as Familiar; the rest are listed so later rule changes cannot readmit them. Seven were added on December 9, 2026 after reading the answers of 435 recorded Curated fills: ARLENES, DIANNES, EDNAS, ERNESTS and HELENES (plurals of first names, which a clue can only present as "more than one Arlene") and ACUMENS and STRIFES (plurals of words that have no plural in ordinary use). The singular words stay in. This is a list of specific answers, not a ban on names, cultural references, foreign-derived words or abbreviations.

`[restore]` holds 1,817 three- and four-letter answers. 1,290 come from the trial's reviewed list. 527 were added during 1.1 development (137 three-letter and 390 four-letter) by reading every remaining Clean answer of those lengths and keeping ordinary words, everyday abbreviations, household brands, well-known places and people, common interjections and natural short phrases, while leaving out partial phrases, obscure names, variant spellings and crossword-only entries. Examples kept: OBOE, EON, QUIP, VEX, ZITI, JINX, EPEE. Examples left out: ASTO, REAIR.

## Why the short list matters

The trial as first written (Familiar plus 9,780 restorations, 74,576 answers) reproduced exactly from the pinned data. Fill tests then showed where vocabulary limits fills. On the 35 hardest sampled daily layouts, adding every Clean three- and four-letter answer to a Curated candidate raised fills from 10 to 22, while adding every Clean answer of seven or more letters raised them only to 12. Short answers decide whether an open grid can be filled, so they were reviewed individually rather than admitted or rejected by frequency. The whole-word threshold for longer answers was also lowered from the trial's Zipf 2.7 to the model's floor of 2.0, and regular inflections and conservative compounds were added, because real fills kept needing ordinary words such as inflected verbs that the stricter line rejected.

## Size, with the starting exclusions and before personal ratings

| Letters | Familiar | Curated | Clean |
|---|---|---|---|
| 3 | 1,110 | 1,353 | 1,526 |
| 4 | 2,210 | 3,138 | 3,632 |
| 5 | 3,304 | 6,254 | 7,549 |
| 6 | 5,001 | 8,594 | 10,238 |
| 7 | 9,411 | 15,976 | 20,538 |
| 8 | 10,312 | 15,596 | 19,251 |
| 9 | 9,659 | 13,575 | 16,456 |
| 10 | 8,310 | 11,302 | 13,727 |
| 11 | 5,679 | 7,781 | 9,667 |
| 12 | 2,771 | 3,851 | 4,978 |
| 13 | 2,447 | 3,405 | 4,471 |
| 14 | 1,402 | 2,026 | 2,775 |
| 15 and longer | 3,215 | 4,115 | 5,456 |
| All | 64,831 | 96,966 | 120,264 |

With the Advanced score corrections applied, Curated holds 97,180 answers. Curated contains every Familiar answer except the 35 removed ones and EPALABS, the one Familiar form of a removed answer. The answers that the change of line 3 and line 6 added (1,237) and removed (47), and the seven new removals, are listed in `tests/evidence/1.1/curated-form-rule-changes.txt`. The engine test `engine/tests/curated.test.mjs` pins these sizes and examples, and checks that every search path (fill, word choices, repair, Improve, theme placement and independent validation) uses the same profile.

## Practical limits

Frequency and phrase evidence estimate exposure. They do not prove that an answer is fair, current or pleasant, and the usage data mostly reflects material through about 2021. Curated admits more marginal answers than Familiar: in development samples a Curated fill held about four answers the quality review flags as weak, against fewer than one for Familiar and about seven for Clean. It fills many more layouts than Familiar and fewer than Clean. The finished crossword still needs editorial review, and one tap on an answer's rating or exclusion overrides the profile.

Keep this notice, the rule file and the notices named above together when redistributing them. This notice does not alter the terms of the dictionary, the frequency model or the phrase evidence.

## 1.1.2 recovery

Familiar and Curated again recognize the expressions and inflections admitted by the 1.1.0 rules. The approved whole expressions supplement that coverage. The seven automatic exclusions from 1.1.1 still take precedence in every profile. Eight marginal entries observed in the matched editorial review receive a 15-point Advanced quality deduction, the same size as the existing partial-phrase deduction. Their eligibility and original source scores are unchanged. The strict 1.1.1 input is retained with its regression tests.
