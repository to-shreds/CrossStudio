# NOTES: CLASSIFIER helper (repeat classifier and Curated gate)

Worktree `/home/user/wt/classifier`, branch `wt/classifier`. Brief: `wip-1.1/briefs/07-classifier.md`.

Started: Wed Dec 9 13:36:59 UTC 2026. Base commit e07e80e.

Scratch directory (outside the repository): `/home/user/work/classifier-scratch/`. It holds the
unmodified engine bundle built from e07e80e (`engine-old.js`, SHA-256 12f77f74...3ab8b69) for
before and after comparisons, and the scan scripts.

## Status

- [ ] Part 1: repeat classifier (`engine/src/policy.js`)
- [ ] Part 2: Curated gate (`engine/src/adapter.js`: `curatedAccepts`, `curatedSet`, `parseCuratedRules`)
- [ ] Full host suite (`bash tooling/cloud_session.sh check`)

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
   key" must stay exactly the same thing as "`repeatFamilies` reports a strict family with both".
2. Inflection is decided by evidence, not by the first candidate that happens to be a word:
   a candidate base must be able to produce the form by the regular spelling rules (doubled
   consonant, dropped E, ES, IES, YING, CK), must be a known word (word list, corrections or
   frequency model) and must not itself be an inflected form (so ERASES is never ERAS + ES).
   S forms are accepted by default. ED forms need the base's ING form to exist and the form must
   have no verb forms of its own (SEED has SEEDED and SEEDING, so it is not SEE + D). ING forms need
   the base's ED form or an irregular verb. Weaker evidence (the base only has an S form) gives an
   advisory key for bases of four or more letters, never a strict one. Among several strict
   candidates the most plausible wins (frequency, capped by the frequency of the base's other
   forms, so MATTED belongs to MAT and not to the name MATT). Chains are followed to the end
   (MEETINGS, MEETING, MEET).
3. What evidence cannot settle is in one reviewed data file, `data/repeat-rules.txt`, each entry
   with its reason: forms that are never forms of the shorter word (MARS and MAR), related words
   that are lexicalized (NEWS and NEW, advisory), forced bases, irregular forms (MEN and MAN) and
   rare single words that would otherwise be read as two words. The file is embedded in the bundle
   by `engine/build.mjs` (one line, listed under outside edits) so the app needs no new asset or
   load argument.
4. Components: a single frequency-listed word that is not a WordNet phrase is never split. A
   WordNet phrase supplies its own word breaks; when the run-together spelling is also an ordinary
   listed word and one of the words is a function word or two-letter word (PUT IN and PUTIN, LEG
   IT and LEGIT) the split is only advisory. Anything else is first reduced by inflection, then
   checked for a derived single word (stem plus ER, EST, LY and the like, or a common prefix), then
   segmented with a log frequency cost that is confident only when the next best different
   segmentation is clearly worse and every meaningful word is common. Unsure splits give advisory
   keys only. Closed compounds listed as one frequency token (BASEBALL and FOOTBALL) are therefore
   not reported; this is a known limit.
5. EVEN and EVENING were advisory in 1.0. They are unrelated words, so they are no longer reported
   at all (the plan: unrelated coincidences do not count). The test line changes on purpose.
6. C9 is fixed inside `policy.js` without touching the loaders: the classifier caches remember
   which word list, corrections and quality model they were built from and clear themselves when
   any of the three is replaced. `loadDictionary` and `loadQuality` always replace them.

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

## Edits outside my own files

(none so far)

## Open questions

(none so far)
