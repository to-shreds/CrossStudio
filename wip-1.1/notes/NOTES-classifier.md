# NOTES: CLASSIFIER helper (repeat classifier and Curated gate)

Worktree `/home/user/wt/classifier`, branch `wt/classifier`. Brief: `wip-1.1/briefs/07-classifier.md`.

Started: Wed Dec 9 13:36:59 UTC 2026. Base commit e07e80e.

Scratch directory (outside the repository): `/home/user/work/classifier-scratch/`. It holds the
engine bundles used for before and after comparisons (`engine-old.js` built from e07e80e,
`engine-new-part1.js` from a2d9e34, `engine-ee59b1b.js`, `engine-new-final.js` from 452824d) and
the scan scripts named below. Nothing in it is part of the deliverable.

## Status

- [x] Part 1 code: repeat classifier (`engine/src/policy.js`, `data/repeat-rules.txt`)
- [x] Part 1 fixture and tests (`fixtures/repeats-1.1/pairs.json`, `engine/tests/policy.test.mjs`)
- [x] Part 1 measurements: fixture, recorded fills, reviewers' reproductions, speed
- [x] Part 1 follow-up after the first commit (a2d9e34): plain S plurals, compound verb forms,
      STAMPED, the classes seen in recorded fills (see "After the first Part 1 commit")
- [x] Part 1 last stage (452824d): a sure split must also beat readings that use a rarer real word
- [x] Part 2: Curated gate (`engine/src/adapter.js`: `curatedAccepts`, `curatedRemoved`,
      `parseCuratedRules`), `data/curated-rules.txt`, `data/CURATED_NOTICE.md`, the pins in
      `engine/tests/curated.test.mjs`, `tests/evidence/1.1/curated-form-rule-changes.txt`
- [x] Full host suite (`bash tooling/cloud_session.sh check`): passed on ee59b1b and again on
      452824d (see "Tests run")
- [x] Final report (last section of this file)

Commits on `wt/classifier`: a9fce58 and 19bce34 (notes), a2d9e34 (Part 1), ee59b1b (Part 2 and
the Part 1 follow-up), 452824d (rarer-word rival test), then the commit that holds this write-up.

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
     corrections or frequency model), and must not itself be a form (ERASES is never ERAS plus ES).
     A base in E must have another vowel. A base with no vowel at all is allowed: it is an
     abbreviation or a sound and takes endings like any word (VCRS, RSVPED, TSKS).
   - Plural S: a hard CH takes a plain S (EPOCHS, STOMACHS, MONARCHS) as well as ES, and a name or
     compound in consonant plus Y takes a plain S (KENNEDYS, STANDBYS) as well as IES.
   - S forms are accepted unless the base ends in A, I, O or U and the form is more common than the
     base by more than 0.15 Zipf (VEGAS, CHAOS, LAOS, ARES are other words, not plurals).
   - ED and ING forms have two strengths. Strong: the base's other verb form exists (ING for an ED
     form, ED for an ING form) or the base is a listed irregular verb. Weak: only the base's S form
     exists, or the base has six letters or more; then the word must have no form of its own (a
     noun like INNING, MORNING, HUNDRED), and for bases in ER or OR and for long bases an unlisted
     answer that is a documented phrase or reads more cheaply as a run of words is left to that
     reading (CODE RED, SMOKE RING, KEEN EYED). A weak reading never beats a strong one.
     Forms that belong to the same word with a final E do not count as the word's own forms:
     STAMPEDED and STAMPEDING belong to STAMPEDE, so STAMPED is still STAMP plus ED.
     The cheaper-run test does not apply when the base is that same run with its last word
     unformed (MIS DATED and MISDATE, AURA FARMING and AURA FARM): a form of a compound or prefixed
     verb is a form of that verb. I measured applying the cheaper-run test to every weak reading
     (`diff_weak.mjs`): it would untie 86 forms, many of them real (DRAWLED, FURLED, PERMED), so it
     stays limited to bases in ER or OR and long bases; the few wrong ties it would have caught
     are reviewed entries instead (OPENTOED, ATHING, THREED, SUNDRIED, AIRDRIED).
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
   with its reason. Sections and sizes now: `[not-forms]` 87 (never a form: MARS and MAR),
   `[distinct]` 18 (related but not a form, shown as worth a look: NEWS and NEW, EVENING and EVEN,
   MOPED and MOPE, AVES and AVE), `[forms]` 80 (the base where the spelling rules or frequency
   would pick the wrong word: BATHED is BATHE, UNITED is UNITE, EDDIES is EDDY, DRIVELED is
   DRIVEL), `[irregular-plurals]` 82, `[irregular-verbs]` 157 (a form marked `?` is only possible:
   LEAVES and LEAF, WON and WIN) and `[single]` 67 (single words, and a few answers whose true
   reading the splitter cannot make, that would be read as common words: PARSEC, LINEATE, CARTAGE,
   INNOUT). The file is embedded in the bundle by `engine/build.mjs` (two lines, listed under
   outside edits), so the app needs no new asset and no new load argument.
   The entries were found by scanning, not by guessing: every ED and ING form with two possible
   bases that differ by a final E (`scan_rivals.mjs e`, 395 forms read), every IES plural with
   both an IE and a Y singular (`scan_rivals.mjs ie`, 109 read), every tie that the long-base rule
   adds (`diff_longbase.mjs`, 134 read), earlier scans of plural-dominant pairs, vowel-final
   plurals and doubled forms (`scan_forms.mjs`), every strict family in the recorded fills, every
   answer whose word changed between two builds (`diff_steps.mjs`, `lost_ties.mjs`), and the 297
   sure splits with a rival reading that uses a rarer word (`scan_rare2.mjs`).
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
5. A sure split must also beat readings that use a rarer real word (commit 452824d). Words under
   Zipf 3 cannot stand in a run, because the frequency model is full of scraps at that level. The
   cost was that GAPE AT was read as GAP EAT and SPANISH OMELET as SPAN IS HOME LET, both sure,
   both wrong (the reviewers' list C has GAPEAT and EAT). Now a reading that would be sure is
   tested once more against the "wide" reading, in which a Clean answer of four letters or more
   with Zipf 2 to 3 (or a form of one) may stand at its own cost, provided WordNet does not
   document it as a phrase (EATIN is EAT IN) and it cannot itself be read as a run of common words
   (ICAN is I CAN, BEANBAG is BEAN BAG, ABET may be A BET). If the wide reading is cheaper, or
   within the 1.0 margin, the answer is ambiguous: the words of both readings become advisory keys
   and none is strict. This follows the plan: ambiguous splits are advisory, never strict.
   Measured on the whole Clean list (`diff_keys.mjs engine-ee59b1b.js <new>`): 63 of 120311
   answers change, all by losing strict keys. 57 come from the rule and I read every one: 40 were
   wrong splits that lose false clear repeats, and with them the clear status of any right word
   in the same answer (ABUTSON, AMBIGRAMS, BOBSAGET, DAMSELFISH, DOTEDON,
   GAPEAT, ITSKISMET, LEMONSORBET, MOONSCAPE, PANSEAR, SEEPIN, SPANISHOMELET, TABLESCAPE,
   THEESPYS and others) and 17 were right splits that are now only worth a look (BEDROLL because
   of BE DROLL, BETAMALE and BETAMALES because of BE TAMALE, CAPTAINSLOG, ITSATIE because of IT
   SATIE, TOPHATANDTAILS because of TO PHAT, RUNAMOK, RANAMOK, RUNNINGAMOK, YOUREHIRED,
   DASHITALL, DASHOFFALETTER, DONTMINDIFIDO, FOLDONESTENT, CANITALKNOW, BENDSOMEONESEAR,
   WASHONESHANDSOF). The other 6 come from reviewed entries (AVES, AVESTAN, GIGATON, INNOUT,
   INNOUTS, PERTEST). An earlier form of the rule without the "cannot itself be read as a run"
   condition changed 587 answers and demoted a great many right splits (I CAN HELP because ICAN
   is listed, LAY A BET because of ABET); that form was rejected.
6. EVEN and EVENING stay worth a look, as in 1.0 (EVENING the score is a form of EVEN, so the
   morphology is uncertain, not absent). SHILLING and SHILL, CEILING and CEIL, INCOMING and INCOME,
   MOPED and MOPE, AVES and AVE are treated the same way. ARMS, MEANS, PANTS, WITS and SPECTACLES
   are ordinary plurals or verb forms as well as words of their own, so they are clear repeats of
   ARM, MEAN, PANT, WIT and SPECTACLE; only S words that cannot be a form (NEWS, GOODS, ODDS,
   RICHES, POLITICS) are advisory.
7. C9 is fixed inside `policy.js` without touching the loaders: the classifier caches
   (`familyCache`, `partsCache`, `stepCache`, `lemmaCache`) remember which word list, corrections
   and quality model they were built from and clear themselves when any of the three is replaced
   (`repeatCachesCurrent`). `loadDictionary` and `loadQuality` always replace them. A test loads
   new quality inputs and a new dictionary and checks the keys change; the same steps on the 1.0
   bundle show the fault (`c9_old.mjs`: TEASET keeps SET and TEA after the phrase is gone).
8. New names in `policy.js`, for anyone who needs them: `formBase(word)` (the word an answer is
   directly a form of, or null; the Curated gate uses it), `lemmaOf(word)` (the end of the chain,
   or the answer itself), `lemmaInfo`, `reduceStep`, `regularForms`, `formEvidence`,
   `segmentAnswer(word, wide)`, `rareWordZipf`, `derivedCost`, `answerParts` (its result may now
   carry `also`, the words of a rival reading), `parseRepeatRules`, `repeatCachesCurrent`,
   `SHORT_WORDS`, and the bundle constant `REPEAT_RULES_TEXT`. The old `inflectionCandidates` is
   gone. Nothing was added to what `familyKeys`, `repeatFamilies`, the `wordFamilies` operation or
   the policy report return.
9. Curated gate (Part 2). A regular form follows its word, and the word is decided by the
   classifier (`formBase`, one step at a time), not by asking the frequency model for a base.
   Order of the rules in `curatedAccepts`: on `[remove]`: out; on `[restore]`: in; a form of a
   removed answer (to four steps): out, before the Familiar rule, so JUDDS and EPALABS go even
   though Familiar lists EPALABS; Familiar: in; fewer than five letters: out (three- and
   four-letter answers enter only through the reviewed list and Familiar, so AAAS, ACLS and ALLS
   stay out even though their word is in); a frequency token: in; a WordNet phrase of known
   words: in; a form whose word is in Curated: in; then the two rules for longer phrases as
   before. The base's own source score is not consulted: the base only has to be accepted by the
   same rules. Consequence, by design of the rule: where the word is not in Curated its regular
   forms are not either. 33 answers left for that reason (DOFFS, DOLTS, JUTES, KAYOS, SCADS,
   SOUSED, ESSES and others; full list in the evidence file). DOFF, DOLT, JUTE, KAYO, RAZZ, LADE
   and SCAD have source score 40, below the Clean line, so putting them on `[restore]` would not
   bring them or their forms back; I left the rule strict and list them for the coordinator.
   A stem prefilter (`curatedRules.stems`, `curatedRules.stemLengths`, built in
   `parseCuratedRules`) keeps the classifier off answers that cannot be a form of a removed
   answer; the set is identical with and without it (`cur_same.mjs`: 137266 answers accepted
   over all scores, 0 differences).
10. Seven reviewed removals were added to `[remove]` (123 to 130): ACUMENS and STRIFES (plurals of
   mass nouns) and ARLENES, DIANNES, EDNAS, ERNESTS, HELENES (plural first names that the new
   form rule would otherwise bring in). The reasons are in `data/CURATED_NOTICE.md`.
11. Rejected for Curated: a rule admitting confident runs of very common words (`cur_runs.mjs`:
   2683 answers, among them partial phrases and wrong splits). No blanket rule against names,
   cultural references, foreign-derived words or abbreviations was added, as the plan says.

## Known limits (labeled in the fixture with `known_limit`, 50 pairs)

- A form is tied to one word only. Where two real words share a form (PUTTING for PUT and PUTT,
  CADDIED for CADDIE and CADDY, MARQUISES, AUNTIES, DISSED) the rarer word is not tied.
- Comparatives and superlatives are not treated as forms (BIG and BIGGER, TALL and TALLEST). ER
  words on a stem of four letters or more are worth a look, as in 1.0.
- Answers under five letters are never split (I SEE and SEE). SAW is not tied to SEE (also the
  tool), nor are other irregular forms that are words of their own; the `?` forms are advisory.
- A phrase with one rarer word is not a confident split (SAGE TEA, GAG GIFT, NEON SIGN, LEMON
  SORBET); the shared word is shown as worth a look, not as a clear repeat.
- Two readings can cost about the same (BAR NONE and BARN ONE, WET ONE and WE TONE); the answer
  then gets advisory keys.
- A rarer real word can make a right split ambiguous (BED ROLL and BE DROLL, CAPTAINS LOG and
  CAPTAIN SLOG): 17 Clean answers, listed in decision 5; 8 such pairs are pinned.
- A shifted plural can still win as a sure split: HOTS LAW for HOT SLAW, COTTONS EDGE for COTTON
  SEDGE, SHEEPS HEARING for SHEEP SHEARING; and HEALTHY SELF for HEAL THYSELF (THYSELF reads as
  THY SELF, so it is not a rival). These four pairs are pinned as known false clear repeats.
  `scan_rare2.mjs` lists the 297 sure splits that have a two-word rival with a rarer word; the
  rule in decision 5 covers the ones whose rival is cheap enough.
- A name that reads as common words is split (NICOLE KID MAN, KATE WINS LET): the surname is
  listed by the frequency model below Zipf 3 and also reads as a run, so it is not a rival.
- Closed compounds listed as one word are not split (BASEBALL and BALL, EARRING and EAR).
- HAD A GO reads as HAD AGO (strict AGO); HIGHER ED is not split (ED is not read as a word).
- Seven real repeats seen in recorded fills are only worth a look: REARSEAT and SEAT, ICEAGE and
  THINICE, SIT and SITATOP, ANYIDEA and HERESANIDEA, LATESTART with SHESLATE and with STARTHERE,
  EASE and EASESON.
- Rare single words that happen to read as common words were reviewed only where a scan showed
  them; `[single]` holds the 67 found.

## Measurements

Each with the command that produced it. Scripts are in the scratch directory unless a path is given.

Before any change (bundle built from e07e80e):

- `node dump_keys.mjs engine-old.js keys-old.json`: Clean 120264, Familiar 64831, Curated 95783.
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
lists; `node eval_fixture.mjs old|new|<bundle path>`):

- 2447 pairs: 1773 must be strict (44 of them marked as known limits), 555 must not be reported
  (5 known limits), 119 advisory at most (1 known limit). By group: plan 22; the assignment's
  examples 31 (missed 13, false 15, parts 3); the reviewers' scans (scanA.json and scanB.json,
  every pair judged again) 813; two fixed samples of common words (Zipf 4.0 or more) with their
  regular forms 326 and 325; irregular forms 41, chains 20, pairs of two forms 13; look-alikes a
  suffix apart 200; multiword answers sharing a real word 228; multiword answers sharing only
  letters 103; phrases sharing only a function word 26; phrases sharing only a particle or light
  word 20; near matches and derived words 25; known limits 33; recorded fills 70; plain S 53;
  compound verb forms 53; rarer-word rivals 45. Eleven candidate pairs were dropped because a
  word is not in the word list.
- 1.0 classifier, outside the known limits: of 1729 that must be strict it reports 1160 (569
  false negatives: 57 only worth a look, 512 nothing); of 550 that must not be reported it
  reports 95 as clear repeats and 1 as worth a look; of 118 advisory at most it reports 33 as
  clear repeats. False positives 128 in all.
- New classifier (452824d), outside the known limits: 1729 of 1729 strict; 550 of 550 not
  reported; 118 of 118 not strict (71 worth a look, 47 nothing).
- Known limits (50 pairs): 44 must-be-strict pairs are not strict with the new classifier (29
  worth a look, 15 nothing); of 5 that must not be reported 3 are clear repeats and 2 worth a
  look; the 1 advisory-at-most pair is a clear repeat. The 1.0 classifier reports 13 of those 44
  as clear repeats (BEDROLL and BED among them): on those the new classifier is the weaker one.
- Earlier commits on this final fixture, outside the known limits where the script counts them
  (`eval_fixture.mjs <bundle>`): a2d9e34 has 80 false negatives and 35 non-strict pairs reported
  as clear repeats; ee59b1b has 0 false negatives and 31 non-strict pairs reported as clear
  repeats; 452824d has 0 and 4 (the 4 are the known limits just named).
- These numbers are not an unbiased estimate for the new classifier. The fixture grew with the
  work: each time a scan or a comparison showed a class I had missed, I fixed the class and added
  its pairs, so the fixture is a regression pin, not a held-out test. The one held-out measurement
  was the second sample of common words: 342 pairs judged after the code of the first commit was
  finished, `node heldout.mjs new` 0 not strict, `node heldout.mjs old` 16 not strict (CRY and
  CRIES, SPRING and SPRINGS, DIE and DIED, SHOP and SHOPPING and others). 325 of them were then
  added to the fixture (17 were already in it).

Recorded fills (`node fills_scan.mjs`, every result file under `/home/user/work/runs`, read only;
rerun on the final build at 16:25 UTC with the same numbers as on ee59b1b):

- 69 result files, 1310 recorded solutions, 1123 distinct fills, 87722 answers.
- Fills with a clear repeat: 1.0 classifier 131, new classifier 234; both 125; neither 883.
- "Has a repeat" to "has none": 6 fills (SIT and SITATOP; ASH and ENDASH; GETSTALE and SADTALES;
  EST and TIREDEST; ENTERSON and ONLYSON in two fills). Five are right (those were not repeats);
  SIT and SITATOP is a real repeat that is now only worth a look.
- "Has none" to "has a repeat": 109 fills. Most frequent new families: MAN and MEN in 6 fills,
  USE and USED 5, SEEN and SEES 5, LIEABEDS and LYINGLOW 4, ATE and EATEN 3, ATE and EAT 3,
  ATE and EATINTO 3, ARM and ARMS 3.
- Distinct strict families 273: 153 reported by both, 23 by the 1.0 classifier only, 97 by the
  new one only. Every one was read by hand. Old only: 14 are not repeats (ANTEDATE with ATE,
  ARTIEST with EST, ASH with ENDASH, CARSALE with ONECARAT, ENTERSON with ONLYSON, EST with RAWEST,
  EST with TIREDEST, GETSTALE with SADTALES, INNING with INNS, MONEYMEN with SAYSAMEN twice,
  RONSANTO with SAN, STAYSAT with TRIPSAT, TONEARM with WETONE), 2 are derived words no longer
  reported (ADDTOCART with CARTAGE, PRESORT with SORT), 7 are real repeats now only worth a look
  (the seven named under known limits). New only: 92 clear repeats the 1.0 classifier missed, 5
  debatable (TRI and TRIS, ABLESEAMEN and MILLIONMANMARCH, AREAMAN and SHIPMEN, EATATON and
  OVERATE, GETUSEDTOIT and ONEUSE), none plainly wrong after the fixes (before them 4 were wrong:
  EAT and LINEATE, EATHERE and LINEATE, EATIT and KHANATE, SEETHE and SEETHINGS).
- Advisory families: 1.0 classifier 395 in 331 fills, new classifier 412 in 350 fills.

The reviewers' reproductions (`repro/repro_classifier.mjs`, a scratch copy of their script
pointed at this build; final build, 16:25 UTC):

- A, 71 plain inflections the 1.0 classifier missed: 71 of 71 strict.
- B, 40 unrelated answers it reported as forms: 37 nothing, 3 worth a look (AVE and AVES, TIDE and
  TIDING, PEKE and PEKING), 0 strict.
- C, 33 wrong splits: 27 nothing, 6 worth a look (ITSHOT and SHOT, GAPEAT and EAT, LEGIT and LEG,
  PUTIN and PUT, EATON and EAT, RECREATION and CREATION), 0 strict.
- D, 27 shared words it missed (mirrors of C and closed compounds): 5 strict, 4 worth a look, 18
  nothing. Closed compounds and derived words stay unreported by design (decision 4).
- E, 8 that worked: 8 of 8 strict.

Scans of the Clean list with the new classifier:

- `node sure_calib.mjs`: 40236 unlisted answers get a split; 23250 confident under both rules
  compared, 2752 only under the rule kept, 4078 only under the looser rule, 10156 under neither.
- `node scan_rivals.mjs e`: 395 ED and ING forms with two possible bases; 21 were wrong and are
  now `[forms]` entries. `node scan_rivals.mjs ie`: 109 IES plurals; 8 entries added.
- `node diff_longbase.mjs`: the long-base rule adds 134 ties; 4 were wrong (`[not-forms]`) and 1
  needed its base named (`[forms]`).
- `node scan_rare2.mjs` (on ee59b1b): 41266 sure splits among Clean answers of six letters or
  more; 297 have a two-word rival reading with a rarer Clean word. An earlier, looser scan
  (`scan_rare.mjs`, "8083") counted nonsense rivals and measures nothing; ignore it.
- `node diff_keys.mjs engine-ee59b1b.js <final>`: 63 of 120311 Clean answers change (decision 5).

Speed:

- Keys for the whole word list (`node time_keys.mjs <bundle>`, 183720 answers, three cold passes
  and one warm pass, at 16:24 UTC with one other job running): 1.0 classifier 2309, 2114 and
  2053 ms cold, 17.3 ms warm, 386657 keys; ee59b1b 4837, 5062 and 5208 ms cold, 36.3 ms warm,
  379697 keys; final build 6520, 6065 and 4846 ms cold, 30.2 ms warm, 379802 keys. So a cold key
  costs about 26 to 35 microseconds against about 12, and a cached one is a map lookup. Earlier
  runs under heavier load gave 4769 to 6063 ms (1.0) and 10168 to 15092 ms (a2d9e34).
- Fixed fills (`node engine/tools/bench.mjs --engine <bundle> --set fixtures/bench-1.1/catalog.json
  --config '{"profile":"curated","scoring":"advanced","policy":{"pangram":"require",
  "duplication":"require","intensity":"quick"},"budget":{"15":15000,"21":40000},
  "extra":{"solver":2}}' --seeds 1 --ids open-15-2,theme-rails-15-9,themed-daily-15-003,
  themed-daily-15-015,themed-daily-15-027,themed-daily-15-039,open-daily-15-005,
  open-daily-15-017 --clock cpu`), the two builds run back to back at 16:27 to 16:29 UTC while
  the host suite was running. 1.0 build: 8 of 8 qualified; sums startMs 21674, firstFillMs 22341,
  engineQualifiedMs 36922, totalMs 48963, cpuMs 55385, visits 190682. Final build: 8 of 8
  qualified; sums startMs 21542, firstFillMs 23355, engineQualifiedMs 25749, totalMs 37897,
  cpuMs 44501, visits 155544. The first fill differs in all 8 cases (the Curated set and the
  repeat keys differ), so the two builds search different paths: from start to first fill 667 ms
  in sum with 1.0 and 1813 ms with the final build (two cases account for the difference,
  theme-rails-15-9 193 to 632 ms and themed-daily-15-015 96 to 723 ms; three cases are equal or
  faster), and from start to a qualifying fill 15248 ms against 4207 ms. So the bench shows no
  slowdown, but it is eight cases and one seed and not a controlled measure of key cost; the
  key timing above is. In this pair the 1.0 bundle read the current rules file, so its Curated
  set is 7 answers smaller than the true 1.0 set. An earlier pair (1.0 against a2d9e34, heavier
  load): cpuMs 52224 against 50141, start to first fill 749 against 938 ms in sum, 8 of 8
  qualified with both.
- Curated set build (`time_curated.mjs`, CPU time of the eligibility pass over the word list,
  under load): 0.85 to 1.23 s with the 1.0 gate, 1.07 to 1.38 s with the new gate and the stem
  prefilter (1.6 to 2.0 s before the prefilter).

## After the first Part 1 commit

The first Part 1 commit (a2d9e34) passed its fixture with no failure outside the known limits,
and it was not sound. Comparing the Curated set before and after the new form rule
(`cur_diff.mjs`), and then every answer whose word differed between builds (`diff_steps.mjs`,
`lost_ties.mjs`), showed whole classes the fixture had not sampled:

- plain S after a hard CH, after consonant plus Y, and after bases with no vowel (EPOCHS,
  KENNEDYS, VCRS were not tied to their words);
- STAMPED untied from STAMP because STAMPEDED exists;
- forms of compound and prefixed verbs untied by the cheaper-run test (MISDATED, AURAFARMING);
- DRIVELED read as DRIVE LED, LASES and LAZES given to LAS and LAZ, MOPEDS chained to MOPE,
  LORISES, SAUTEED, BUSED.

On the final fixture that commit has 80 false negatives and 35 false clear repeats. Each class
was fixed by rule where a rule is sound and by a reviewed entry otherwise, and its pairs were
added to the fixture (groups plain-s, compound-forms, recorded-fills). The hand review of the
recorded fills then showed single words in ATE and AGE read as two words (LINEATE beside EAT,
CARTAGE beside ICE AGE); 27 such words are `[single]` entries. Last, the reviewers' reproduction
still showed GAPEAT with EAT as a clear repeat, which led to decision 5.

## Part 2: the Curated gate

- Fault C7 as found: the inflection rule asked the frequency model for the base instead of asking
  whether the base is in Curated. VEXES, EPEES, QTIPS, ADZES, JETES and JILTS were out while VEX,
  EPEE and the rest were in; JUDDS, KITTS, THEAS, TITOS and EPALABS were in while their words are
  on `[remove]`.
- Now (`curatedAccepts`, decision 9): VEXES, EPEES, QTIPS, ADZES, JETES, JILTS, NIXES, HEXED are
  in; JUDDS, KITTS, THEAS, TITOS, EPALABS are out; ARIES, BREAD, BREED, LILIES, RAPPED, RAPPING,
  REESES stay in (they only look like forms of ARIE, BREA, BREE, LILI, RAPP, REES); CORA, INA,
  LILI, YASIR stay out; OBOE, EON, QUIP, VEX, ZITI, JINX, EPEE stay in. All of these are
  assertions in `engine/tests/curated.test.mjs`.
- Sizes (`cur_diff.mjs`, old bundle with the old rules file against the new bundle): Curated
  95783 to 96966; with the Advanced score corrections 95997 to 97180. Added 1237: form of another
  Curated word 646, form of a Familiar word 500, form of a reviewed short word 91. Removed 54: its
  word is not in Curated 33, no longer read as a form of a listed word 9 (ADAMSES, BLURSED,
  BRATING, DRIVERSED, GOMISSING, HIGHERED, INTHING, MAXXING, NONEED), reviewed removal 7, form of a
  removed answer 5. Every added and removed answer is listed, with its word, in
  `tests/evidence/1.1/curated-form-rule-changes.txt`. The size table by length in
  `data/CURATED_NOTICE.md` was recomputed.
- Familiar answers not in Curated: 36 (the 35 removed ones and EPALABS).
- The pins in `engine/tests/curated.test.mjs` changed on purpose and carry comments: 95783 to
  96966, 95997 to 97180 (two places), `[remove]` 123 to 130, Familiar answers dropped 35 to 36
  (the extra one must be exactly EPALABS, and the test confirms through `wordFamilies` that each
  such answer is a form of a removed answer). No assertion was weakened.
- Licensing: nothing merged is stored. `data/curated-rules.txt` and `data/repeat-rules.txt` are
  original lists of answers with reasons; every rule reads the separately licensed models at run
  time. `data/CURATED_NOTICE.md` says so and names `repeat-rules.txt` as an input.
- Weak answers in real Curated fills (`cur_fills.mjs`: 435 recorded Curated fills, 13524 distinct
  answers, 4142 of them not Familiar). Classes seen: plural first names and other forced plurals
  (the worst were removed, decision 10); obscure names admitted because the frequency model lists
  them (EMEKA, NADJA, CILIC, DOERR and others); short abbreviations from the reviewed list. I did
  not write a rule against names or abbreviations (the plan forbids a blanket one) and did not
  remove individual names beyond the seven; that list is for the coordinator and the owner.

## Tests run

- `node --test --test-isolation=none engine/tests/policy.test.mjs`: 12 tests, 12 pass (on
  452824d, 16:23 UTC).
- `node --test --test-isolation=none engine/tests/curated.test.mjs`: 5 tests, 5 pass (on the
  code of 452824d, 16:21 UTC).
- `bash tooling/cloud_session.sh check` (the whole host suite), run twice in the background with
  the output in a file: on ee59b1b (16:05 to 16:15 UTC) and on 452824d (16:25 to 16:34 UTC).
  Both end with "Session host checks passed." and exit 0. In both the engine test group reports
  81 tests, 81 pass, 0 fail, and the last block, the frozen fixed-seed traces of the 1.0 search,
  reports `"passed": true`, `"failures": []`, `"cases": 46` (candidate engine 4772ab27... on
  ee59b1b and 04bc3c73... on 452824d). The commit that holds this write-up comes after 452824d
  and changes only this notes file.
- Not run separately: the other engine test files (`fill2`, `fill2-brute`, `generate`, `engine`,
  `phase2`, `repair`, `advanced`); the host suite runs them. No Android build, emulator or
  device test (none is possible here). The Java side was not touched.

## Edits outside my own files

- `engine/build.mjs`: two lines added before `policy.js` is appended. They embed
  `data/repeat-rules.txt` in the bundle as the constant `REPEAT_RULES_TEXT`. Nothing else in the
  file changed. For the coordinator: `tooling/package_source.py` already packages `data/*.txt`;
  if `REQUIRED_FILES` there should name every file the build needs, `data/repeat-rules.txt` is
  now one of them (I did not edit that file).
- In `engine/src/adapter.js` I added one function beside `curatedAccepts`, `curatedRemoved`, and
  two fields on the parsed rules (`stems`, `stemLengths`). They are inside the Curated functions
  the assignment gives me, but they are new names in a shared file.
- Nothing else. `HANDOFF.md`, `wip-1.1/` and other repositories were not touched; nothing was
  pushed. The repository's rule about updating ProjectStatus after every change is left to the
  coordinator, as `00-common.md` requires.

## Open questions for the coordinator

1. 33 regular forms left Curated because their word is not in it (DOFFS, DOLTS, JUTES, KAYOS,
   SCADS, SOUSED, ESSES, MPEGS, EVALS and others). If any should stay, the clean way is to admit
   the word (seven of the words have source score 40 and cannot be restored by the rules file).
2. 9 run-together phrases left Curated because the classifier no longer reads them as forms
   (DRIVERSED, HIGHERED, NONEED, GOMISSING, INTHING, MAXXING, ADAMSES, BLURSED, BRATING). Some are
   fair answers (DRIVERS ED, HIGHER ED, NO NEED, GO MISSING); they had been admitted by accident
   of the old inflection rule. `[restore]` can bring back any the owner wants.
3. Advisory instead of strict for ambiguous splits costs 17 real repeats their clear status
   (decision 5). I judged a false clear repeat worse than a missed one, as the plan says.
4. Sizes that other files still show as 95783 and 95997 (HANDOFF.md line 19, reviewers' timing
   outputs, possibly other helpers' tests) are now 96966 and 97180.
5. Recorded fills from other helpers' runs were made with the 1.0 classifier and the 1.0 Curated
   set; any pinned fill or count that depends on either will move when this branch is merged.

## Final report

### 1. What I did, by file

- `engine/src/policy.js` (mine). The repeat classifier is rebuilt behind the same contract.
  Inflection is decided by evidence (`regularForms`, `formEvidence`, `reduceStep`, `lemmaInfo`),
  with chains (MEETINGS, MEETING, MEET) and a reviewed rules file for what evidence cannot settle.
  Components come from WordNet phrases, from one derived word, or from a run of words scored by
  log frequency with a margin, a rarity cap and a confidence rule; a sure split must also beat
  readings that use a rarer real word. Function words are never keys; particles and light words
  are advisory only. The caches clear themselves when the word list, the corrections or the
  quality model is replaced (C9). `formBase(word)` is new and serves the Curated gate.
- `data/repeat-rules.txt` (new, mine). 491 reviewed entries, each with its reason, in six
  sections: `[not-forms]` 87, `[distinct]` 18, `[forms]` 80, `[irregular-plurals]` 82,
  `[irregular-verbs]` 157, `[single]` 67. Original editorial data, CC0; it stores no word list.
- `fixtures/repeats-1.1/pairs.json` (new, mine). 2447 hand-labeled pairs: 1773 strict, 555 none,
  119 advisory at most; 50 carry `known_limit`.
- `engine/tests/policy.test.mjs` (mine). The fixture test (every pair, plus the check that shared
  strict keys and strict families agree), unit cases, and the C9 cache test. 12 tests.
- `engine/src/adapter.js` (only the Curated functions). `curatedAccepts` now lets a regular form
  follow its word; `curatedRemoved` (new) and the stem prefilter in `parseCuratedRules`.
- `data/curated-rules.txt` (mine). `[remove]` 123 to 130 (ACUMENS, ARLENES, DIANNES, EDNAS,
  ERNESTS, HELENES, STRIFES). `[restore]` unchanged at 1817.
- `data/CURATED_NOTICE.md` (mine). The rule list, how a form is decided, the seven removals with
  reasons, the recomputed size table, `repeat-rules.txt` named as an input.
- `engine/tests/curated.test.mjs` (mine). New assertions for the C7 words and the look-alikes;
  pins moved on purpose with comments.
- `tests/evidence/1.1/curated-form-rule-changes.txt` (new, mine). Every answer added to or
  removed from Curated, with its word and the reason class.
- `engine/build.mjs` (not mine; two lines). Embeds `data/repeat-rules.txt` as `REPEAT_RULES_TEXT`.
- `NOTES-classifier.md`. This file.

### 2. What I verified and how

Every number below came from a command run in this session; the commands are named in
"Measurements" above.

- Fixture, final classifier: outside the 50 known limits 1729 of 1729 strict pairs are reported
  as clear repeats, 550 of 550 coincidences are not reported, 118 of 118 uncertain pairs are
  never clear repeats. The 1.0 classifier on the same pairs: 569 false negatives and 128 false
  clear repeats. The fixture grew with the work and is a regression pin, not a held-out test.
  The one held-out check (342 pairs of common words judged after the first commit's code was
  done) gave 0 misses against 16 for 1.0.
- Recorded fills (1123 distinct fills, 87722 answers, read only): fills with a clear repeat 131
  with the 1.0 classifier, 234 with the new one. 109 fills go from "has none" to "has a repeat"
  (MAN and MEN in 6 fills, USE and USED in 5, SEEN and SEES in 5, ATE and EAT in 3 and others); 6
  go the other way (five were not repeats; SIT and SITATOP is real and now only worth a look).
  All 273 distinct strict families were read by hand: of the 97 only the new classifier reports,
  92 are clear repeats and 5 are debatable; of the 23 only 1.0 reports, 14 are not repeats, 2 are
  derived words and 7 are real repeats now shown as worth a look.
- Reviewers' reproductions on the final build: A 71 of 71 strict; B 0 of 40 strict (37 nothing,
  3 worth a look); C 0 of 33 strict (27 nothing, 6 worth a look); D 5 strict, 4 worth a look,
  18 nothing of 27; E 8 of 8.
- Speed. Keys for all 183720 answers: about 2.1 to 2.3 s cold with 1.0, 4.8 to 6.5 s cold with
  the final build, 17 against 30 ms warm (cached). Eight fixed fills with `engine/tools/bench.mjs
  --clock cpu` (Curated, solver 2, seed 1): all 8 qualify with both builds; summed CPU 55385 ms
  with 1.0 and 44501 ms with the final build; the fills differ in all 8 cases, so this shows no
  slowdown but is not a controlled measure of key cost. Curated set build: about 0.2 s of CPU
  more than before on this host.
- C9: a test loads new quality inputs and a new dictionary and checks that the keys change.
- Curated: 95783 to 96966 answers (97180 with the Advanced corrections, from 95997); 1237 added,
  54 removed, all listed in the evidence file; the C7 words and the look-alikes are assertions.
- Tests: `policy.test.mjs` 12 of 12 and `curated.test.mjs` 5 of 5 on 452824d.
  The whole host suite (`bash tooling/cloud_session.sh check`) passed on ee59b1b and again on
  452824d: "Session host checks passed.", exit 0, engine tests 81 of 81, and the 46 frozen
  fixed-seed traces of the 1.0 search pass, so requests without `"solver":2` behave as before
  on those traces.

Not verified: no Android build, emulator or device run. The other engine test files were run
only through the host suite. The bench is eight cases, one seed, on a shared host. Requests
without `"solver":2` were checked only through the suite's 46 frozen traces.

### 3. What is not done, and known defects

- 50 fixture pairs are known limits, pinned by the test: 44 real repeats that are not clear
  repeats (29 worth a look, 15 not reported), 5 coincidences that are reported (3 as clear
  repeats: HOTSLAW and LAW, COTTONSEDGE and EDGE, SHEEPSHEARING and HEARING) and HEALTHYSELF
  with HEALTHY. On 13 of the 44 the 1.0 classifier was right and the new one is weaker.
- A phrase with one rarer word is only worth a look (SAGE TEA, LEMON SORBET); closed compounds
  and comparatives are not tied (BASEBALL and BALL, BIG and BIGGER); a form is tied to one word
  only (PUTTING to PUT, not PUTT); answers under five letters are never split.
- Names that read as common words are still split (NICOLE KID MAN).
- Curated still holds obscure names that the frequency model lists (EMEKA, NADJA, CILIC, DOERR)
  and plural names beyond the five removed; I wrote no blanket rule, as the plan requires.
- A cold key costs two to three times what it did (about 12 against 26 to 35 microseconds on
  this host); cached keys are a map lookup as before.

### 4. Every edit outside my own files

- `engine/build.mjs`, two lines, to embed `data/repeat-rules.txt`.
- New names inside my area of `engine/src/adapter.js`: `curatedRemoved`, `curatedRules.stems`,
  `curatedRules.stemLengths`.
- Nothing else. Nothing pushed. `HANDOFF.md`, `wip-1.1/` and ProjectStatus untouched; the
  ProjectStatus update the repository rule asks for is left to the coordinator.

### 5. Decisions to confirm, and what other work must match

- Curated sizes are now 96966 and 97180 (were 95783 and 95997). `HANDOFF.md` line 19 and any
  other pin or timing output with the old sizes must follow.
- 33 forms left Curated because their word is not in it (DOFFS, DOLTS, JUTES, KAYOS, SCADS,
  SOUSED, ESSES and others) and 9 run-together phrases left because they are no longer read as
  forms (DRIVERSED, HIGHERED, NONEED, GOMISSING and others). Confirm, or name the ones to restore.
- Seven answers were added to `[remove]`. Confirm.
- Ambiguous splits are advisory, never strict: with the rarer-word rival test 40 wrongly split
  answers lose their false clear repeats and 17 rightly split ones are now only worth a look
  (decision 5 in the notes). Confirm.
- `tooling/package_source.py`: if `REQUIRED_FILES` names every file the build needs,
  `data/repeat-rules.txt` belongs there now.
- Names others may rely on: `familyKeys(word)` returns `{strict, advisory}` as before;
  `repeatFamilies` and the `wordFamilies` operation keep their shape; new in `policy.js`:
  `formBase`, `lemmaOf`, `lemmaInfo`, `reduceStep`, `regularForms`, `formEvidence`,
  `segmentAnswer`, `rareWordZipf`, `derivedCost`, `answerParts`, `parseRepeatRules`,
  `repeatCachesCurrent`, `SHORT_WORDS`, `REPEAT_RULES_TEXT`; `inflectionCandidates` is gone.
- Any fill or count another helper pinned with the 1.0 classifier or the 1.0 Curated set will
  move when this branch is merged, because repeats the old classifier missed are now avoided.

### 6. Last commit and the host suite

The code and data are at 452824d, and `bash tooling/cloud_session.sh check` passed on that
commit ("Session host checks passed.", exit 0). The commit that holds this file comes after it
and changes only this file; its id is given in the report message, since a commit cannot name
itself.
