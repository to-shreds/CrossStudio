# NOTES: CLASSIFIER helper (repeat classifier and Curated gate)

Worktree `/home/user/wt/classifier`, branch `wt/classifier`. Brief: `wip-1.1/briefs/07-classifier.md`.

Started: Wed Dec 9 13:36:59 UTC 2026. Base commit e07e80e.

Scratch directory (outside the repository): `/home/user/work/classifier-scratch/`. It holds the
unmodified engine bundle built from e07e80e (`engine-old.js`, SHA-256 12f77f74...3ab8b69) for
before and after comparisons, and the scan scripts named below.

## Status

- [x] Part 1 code: repeat classifier (`engine/src/policy.js`, `data/repeat-rules.txt`)
- [x] Part 1 fixture and tests (`fixtures/repeats-1.1/pairs.json`, `engine/tests/policy.test.mjs`)
- [x] Part 1 measurements on recorded fills and speed (numbers being written up below)
- [x] Part 1 follow-up after the first commit (a2d9e34): plain S plurals, compound verb forms,
      STAMPED, and the classes seen in recorded fills (see "After the first Part 1 commit")
- [x] Part 2: Curated gate (`engine/src/adapter.js`: `curatedAccepts`, `curatedRemoved`,
      `parseCuratedRules`), `data/curated-rules.txt`, `data/CURATED_NOTICE.md`, the pins in
      `engine/tests/curated.test.mjs`, `tests/evidence/1.1/curated-form-rule-changes.txt`
- [x] Full host suite (`bash tooling/cloud_session.sh check`) on ee59b1b: "Session host checks
      passed.", exit 0 (16:05 to 16:15 UTC)
- [x] Part 1, last stage (16:15 to 16:25 UTC): a sure split must also beat readings that use a
      rarer real word (`rareWordZipf`, `segmentAnswer(word, wide)`, `also` on the result of
      `answerParts`); 63 Clean answers change (`diff_keys.mjs`, all read); reviewed entries AVES,
      INNOUT, AVESTAN, GIGATON, PERTEST; fixture group `rare-word-rivals` (45 pairs, 17 of them
      known limits); fixture now 2447 pairs with 50 known limits; policy tests 12 of 12 and
      curated tests 5 of 5 pass on this stage
- [ ] Full host suite again on the commit that holds this stage, then the final write-up below
      (the sections under this checklist still describe the state at a2d9e34 and are being rewritten)

## Read before starting

`00-common.md`, `07-classifier.md`, `docs/PLAN-1.1.md` (all), `AGENTS.md`, `wip-1.1/README.md` (all),
`HANDOFF.md` (all), `data/CURATED_NOTICE.md`, `engine/src/policy.js`, `engine/src/adapter.js`,
`scripts/data/quality.js`, `engine/tests/policy.test.mjs`, `engine/tests/curated.test.mjs`,
`engine/tools/bench-evaluate.mjs`, the reviewers' scripts `repro_classifier.mjs`, `t10` to `t14`,
`t20` to `t22`, `t24` and their saved output.

## Decisions

Recorded as made. The plan (docs/PLAN-1.1.md sections 4 and 5) decides when the brief is silent.

1. The contract and the solver's soundness rule stay as they are. `familyKeys(word)` returns
   `{strict, advisory}` and every judgment is expressed through keys of single answers, because the
   solver (`fillrun.js` line 58, `fill2.js` `repeats()`) prunes any candidate that shares a strict
   key with a placed answer and can then prove `repeat_unavoidable`. "Two answers share a strict
   key" stays exactly the same thing as "`repeatFamilies` reports a strict family with both"; the
   fixture test checks this for every pair.
2. Inflection is decided by evidence, not by the first candidate that happens to be a word.
   - A candidate base must be able to produce the form by the regular spelling rules
     (`regularForms`: doubled consonant, dropped E, ES, IES, IED, YING, and C plus K only where the
     word with K does not exist, so DOCKED is DOCK and not DOC), must be a known word (word list,
     corrections or frequency model), must have a vowel besides a final E, and must not itself be a
     form (ERASES is never ERAS plus ES).
   - S forms are accepted unless the base ends in A, I, O or U and the form is more common than the
     base by more than 0.15 Zipf (VEGAS, CHAOS, LAOS, ARES are other words, not plurals).
   - ED and ING forms have two strengths. Strong: the base's other verb form exists (ING for an ED
     form, ED for an ING form) or the base is a listed irregular verb. Weak: only the base's S form
     exists, or the base has six letters or more; then the word must have no S form of its own (a
     noun like INNING, MORNING, HUNDRED), and for bases in ER or OR and for long bases an unlisted
     answer that is a documented phrase or reads more cheaply as a run of words is left to that
     reading (CODE RED, SMOKE RING, KEEN EYED). A weak reading never beats a strong one.
   - The frequency model drops apostrophes (data/QUALITY_NOTICE.md), so possessives sit in it as S
     forms about 1.5 Zipf below the name. Three rules use that: a verb base is no more plausible
     than its own S form plus a half (MATTED is MAT, not the name MATT; CHANGED is CHANGE, not
     CHANG); an S form far rarer than the word does not make the word a noun (DECEASEDS); a
     three-letter base more than 1.0 rarer than the form is an accident (CALLING is not CAL).
   - Between two readings that differ by a final E the plural belongs to the E word (DOSES is DOSE,
     not DOS) and between a doubled and a single final S or Z the form belongs to the doubled word
     (LASSES is LASS, CUSSED is CUSS), unless the other word is at least 1.5 Zipf more common
     (BUSSES is BUS).
   - Chains are followed to the end (MEETINGS, MEETING, MEET), at most six steps.
   - A regular past of an irregular verb is still a form (SHOWED, BURNED, DIVED, LIED). An earlier
     draft blocked every ED form of a listed irregular verb; that was wrong and is gone. PUTTED is
     given to PUTT by a reviewed entry instead.
3. What evidence cannot settle is in one reviewed data file, `data/repeat-rules.txt`, each entry
   with its reason. Sections: `[not-forms]` (never a form: MARS and MAR), `[distinct]` (related but
   not a form, shown as worth a look: NEWS and NEW, EVENING and EVEN), `[forms]` (the base where
   the spelling rules or frequency would pick the wrong word: BATHED is BATHE, UNITED is UNITE,
   EDDIES is EDDY), `[irregular-plurals]`, `[irregular-verbs]` (a form marked `?` is only possible:
   LEAVES and LEAF, WON and WIN) and `[single]` (rare single words that would be read as two
   words: PARSEC). The file is embedded in the bundle by `engine/build.mjs` (two lines, listed under
   outside edits), so the app needs no new asset and no new load argument.
   The entries were found by scanning the whole Clean list, not by guessing: every ED and ING form
   with two possible bases that differ by a final E (`scan_rivals.mjs e`, 395 forms read), every
   IES plural with both an IE and a Y singular (`scan_rivals.mjs ie`, 109 read), every tie that
   the long-base rule adds (`diff_longbase.mjs`, 134 read), and earlier scans of plural-dominant
   pairs, vowel-final plurals and doubled forms (`scan_forms.mjs`).
4. Components. A single word the frequency model lists, and any answer under five letters, is
   never split unless WordNet documents it as a phrase. A WordNet phrase supplies its own word
   breaks; when the run-together spelling is also a listed word and one of the words is a function,
   joining or two-letter word other than UP (PUT IN and PUTIN, LEG IT and LEGIT) the split is only
   worth a look. Anything else is reduced by inflection first, then read either as one derived word
   (stem plus NESS, ABLE, EST, ISH, LET, ER, LY, ST, R, ING, ED, D, with doubling and Y to I, or a
   prefix DE, UN, RE, PRE, NON, MIS) or as a run of words, whichever costs less. A word in a run
   costs `9 - Zipf + 1.5`; a run ending on an article or possessive costs 3 more; words must be
   joining, function or listed two-letter words (`SHORT_WORDS`: IF OK PM AD TV ID PC DJ EX OH AH HI
   MR MS DR) or have three letters and Zipf 3 or more (a form the model omits counts one below its
   word, so BARGED IN is read). A run whose words are too rare for its length (rarity above 1.65
   per letter) is rejected (DES ICC ATE for DESICCATE). A run is confident only when the next best
   run costs at least 1.0 more and every meaningful word, or its base word, has Zipf 4 or more.
   A confident run gives strict keys to its meaningful words; any other run gives advisory keys
   only. Function words and words under three letters are never keys; particles and light words
   are advisory keys only.
   I compared the confidence rule with a looser one (every word 3.5 or more and one word 4.5 or
   more, `sure_calib.mjs`): the looser rule would make 4078 more answers confident but about 8
   percent of a sample of 260 were wrong splits of names and single words (BAN DER SNATCH, LYNN RED
   GRAVE, PARDON ABLE), against about 4 percent for the rule kept. A wrong strict key makes the
   solver avoid or "prove unavoidable" a repeat that is not one, so I kept the stricter rule; the
   cost is that phrases with one rarer word (SAGE TEA, OWL EYES) are only worth a look.
5. EVEN and EVENING stay worth a look, as in 1.0 (EVENING the score is a form of EVEN, so the
   morphology is uncertain, not absent). SHILLING and SHILL, CEILING and CEIL, INCOMING and INCOME
   are treated the same way. ARMS, MEANS, PANTS, WITS and SPECTACLES are ordinary plurals or verb
   forms as well as words of their own, so they are clear repeats of ARM, MEAN, PANT, WIT and
   SPECTACLE; only S words that cannot be a form (NEWS, GOODS, ODDS, RICHES, POLITICS) are advisory.
6. C9 is fixed inside `policy.js` without touching the loaders: the classifier caches
   (`familyCache`, `partsCache`, `stepCache`, `lemmaCache`) remember which word list, corrections
   and quality model they were built from and clear themselves when any of the three is replaced
   (`repeatCachesCurrent`). `loadDictionary` and `loadQuality` always replace them. A test loads
   new quality inputs and a new dictionary and checks the keys change; the same steps on the 1.0
   bundle show the fault (`c9_old.mjs`: TEASET keeps SET and TEA after the phrase is gone).
7. New names in `policy.js`, for anyone who needs them: `lemmaOf(word)` (the word an answer is a
   form of, or the answer itself; Part 2 uses it), `lemmaInfo`, `reduceStep`, `regularForms`,
   `formEvidence`, `segmentAnswer`, `derivedCost`, `answerParts`, `parseRepeatRules`,
   `repeatCachesCurrent`, and the bundle constant `REPEAT_RULES_TEXT`. Nothing was added to the
   objects `familyKeys`, `repeatFamilies` or the policy report return.

## Known limits (labeled in the fixture with `known_limit`, 25 pairs)

- A form is tied to one word only. Where two real words share a form (PUTTING for PUT and PUTT,
  CADDIED for CADDIE and CADDY, MARQUISES, AUNTIES, DISSED) the rarer word is not tied.
- Comparatives and superlatives are not treated as forms (BIG and BIGGER, TALL and TALLEST). ER
  words on a stem of four letters or more are worth a look, as in 1.0.
- Answers under five letters are never split (I SEE and SEE). SAW is not tied to SEE (also the
  tool), nor are other irregular forms that are words of their own; the `?` forms are advisory.
- A phrase with one rarer word is not a confident split (SAGE TEA, GAG GIFT, NEON SIGN); the
  shared word is shown as worth a look, not as a clear repeat.
- Two readings can cost about the same (BAR NONE and BARN ONE); the answer then gets advisory
  keys from the cheaper one.
- Closed compounds listed as one word are not split (BASEBALL and BALL, EARRING and EAR).
- HAD A GO reads as HAD AGO (strict AGO); HIGHER ED is not split (ED is not read as a word).
- Rare single words of seven letters or more that happen to read as common words were reviewed
  only where a scan showed them; `[single]` holds the 36 found.

## Measurements

Each with the command that produced it. Scripts are in the scratch directory unless a path is given.

Before any change (bundle built from e07e80e):

- `node dump_keys.mjs engine-old.js keys-old.json`: Clean 120264, Familiar 64831, Curated 95783.
- `node time_keys.mjs engine-old.js`: `familyKeys` for all 183720 answers, cold passes 1559, 1525
  and 1667 ms, warm pass 17 ms, 386657 keys in all.
- `node scan1.mjs`: of the 95783 Curated answers 44492 are frequency tokens only, 10713 WordNet
  phrases only, 820 both, 39758 neither. The old splitter gave strict part keys to 23751 of the
  39758, and to 754 of the 820 (false ones seen: BUTTON as BUTT ON, DRAGON as DRAG ON, PUTIN as
  PUT IN, LEGIT as LEG IT, RECREATION as RE CREATION).
- `node scan2.mjs`: old faults seen among Curated answers: LOGSIN as LOG SIN, PENSIN, FITSIN,
  HITSON as HIT SON, EATSAT as EAT SAT, ASKSIRI as ASK SIR, JOEJONAS as JOE JON, and rare single
  words split (LITCHI, POTAGE, MENTHE, SEEDER, RIPEST, RAWEST, INTONE, WINNOW, LEONINE, WINGLET).
- `node seg_calib.mjs` (gold: 12158 WordNet phrases that are word list answers and not tokens;
  negatives: 7536 rare single tokens): the old linear cost splits 11577 right and 581 wrong
  (95.2 percent). A log frequency cost `(9 - zipf) + 1.5` per word with a penalty of 3 for ending
  on an article or possessive splits 12067 right and 91 wrong (99.3 percent); requiring a margin
  of 1.0 over the next best keeps 11988 splits with 44 wrong (precision 99.6 percent, recall 98.2
  percent). The remaining wrong ones are plural shifts (CAPSCREW as CAPS CREW, COINSLOT).

The fixture (`fixtures/repeats-1.1/pairs.json`, built by `build_fixture.mjs` from hand-judged
lists; `node eval_fixture.mjs old` and `node eval_fixture.mjs new`):

- 2219 pairs: 1607 must be strict (24 of them marked as known limits), 524 must not be reported
  (1 known limit), 88 advisory at most. By source: plan and assignment 53; the reviewers' scans
  (scanA.json 667 entries and scanB.json 206, every pair judged again) 814; two fixed samples of
  common words (Zipf 4.0 or more) with their regular forms 651; irregular forms, chains and pairs
  of two forms 74; look-alikes a suffix apart 200; multiword answers sharing a real word 228;
  multiword answers sharing only letters 103; phrases sharing only a function word 26; phrases
  sharing only a particle or light word 20; near matches and derived words 25; known limits 25.
  Seven candidate pairs were dropped because a word is not in the word list.
- 1.0 classifier on the 2194 pairs outside the known limits: of 1583 that must be strict it reports
  1052 (531 false negatives: 57 only worth a look, 474 nothing); of 523 that must not be reported
  it reports 75 as clear repeats and 1 as worth a look; of 88 advisory at most it reports 14 as
  clear repeats. False positives 89 in all.
- New classifier: 1583 of 1583 strict; 523 of 523 not reported; 88 of 88 not strict (45 worth a
  look, 43 nothing). Known limits: 24 must-be-strict pairs are not strict (10 worth a look, 14
  nothing) and 1 coincidence is shown as worth a look.
- These numbers are not an unbiased estimate for the new classifier. Its first run on the first
  1895 pairs had 52 false negatives and 12 false positives; I then fixed the classes behind them
  (TH and THE verbs, C plus K, irregular verbs with regular pasts, long bases, possessive tokens,
  doubled S plurals, two-letter words in phrases) and marked the rest as known limits. The one
  held-out measurement is the second sample of common words: 342 pairs judged after the code was
  finished, `node heldout.mjs new` 0 not strict, `node heldout.mjs old` 16 not strict (CRY and
  CRIES, SPRING and SPRINGS, DIE and DIED, SHOP and SHOPPING and others). 325 of them were then
  added to the fixture (17 were already in it).

Scans of the Clean list with the new classifier:

- `node sure_calib.mjs`: 40236 unlisted answers get a split; 23250 confident under both rules
  compared, 2752 only under the rule kept, 4078 only under the looser rule, 10156 under neither.
- `node scan_rivals.mjs e`: 395 ED and ING forms with two possible bases; 21 were wrong and are
  now `[forms]` entries. `node scan_rivals.mjs ie`: 109 IES plurals; 8 entries added.
- `node diff_longbase.mjs`: the long-base rule adds 134 ties; 4 were wrong (`[not-forms]`) and 1
  needed its base named (`[forms]`).

## Edits outside my own files

- `engine/build.mjs`: two lines added before `policy.js` is appended. They embed
  `data/repeat-rules.txt` in the bundle as the constant `REPEAT_RULES_TEXT`. Nothing else in the
  file changed. For the coordinator: `tooling/package_source.py` already packages `data/*.txt`;
  if `REQUIRED_FILES` there should name every file the build needs, `data/repeat-rules.txt` is
  now one of them (I did not edit that file).

## Open questions

(none so far)
