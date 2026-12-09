# CLASSIFIER: the repeated-word classifier and the Curated vocabulary gate

Worktree `/home/user/wt/classifier`, branch `wt/classifier` (no earlier work). Engine and data only. Read `00-common.md` first, then `docs/PLAN-1.1.md` sections 4 (the two paragraphs on Curated) and 5 in full, `HANDOFF.md` section "Additional owner construction and quality-screen requirements" (the released-source findings about JETS / JET and EMS / ORSOITSEEMS), `data/CURATED_NOTICE.md`, and `wip-1.1/README.md` section 5 items C6, C7 and C9. The reproductions are in `wip-1.1/review-contract/` (`repro_classifier.mjs` with its saved output `rerun/repro_classifier.txt`, sections A to E; `t10` to `t14`; `scanA.json`, `scanB.json`; `t20` to `t22` for Curated). They read the engine at `/home/user/CrossStudio`; copy what you need to a scratch directory outside the repository and point the `REPO` constant in `lib.mjs` at your worktree.

This is the owner's top priority area: every count of fills "with no repeated words" depends on this classifier, the solver uses it while it builds a fill, and the app will highlight what it reports in the grid. A false positive makes the solver throw away good fills and shows the constructor a warning that is wrong; a false negative lets a real repeat through.

## Part 1: the repeat classifier (`engine/src/policy.js`)

Reproduced faults:

- Missed entirely, because `inflectionBase` takes the first candidate base that is a known word and does not follow chains: drop-E and doubled-consonant forms (CHANGE / CHANGED, SERVE / SERVING, WIN / WINNING, PUT / PUTTING), ES and IES plurals (PASS / PASSES, CARRY / CARRIES), plurals of words ending in ING or EE (MEETING / MEETINGS, SPRING / SPRINGS, SPEED / SPEEDS), three-letter verbs in E (USE / USED, ICE / ICED, TIE / TIED).
- Reported strict although unrelated: ARE / ARES, MAR / MARS, LAO / LAOS, VEGA / VEGAS, INN / INNING, WICK / WICKED, RUG / RUGGED, and wrong splits of run-together answers (BUYSIN and FITSIN against SIN, PEEPER / PEE, RIPEST / RIP, PARSEC / PAR, DECLAW / LAW).

Required behavior (plan section 5): exact duplicates, inflections of the same word and confident shared meaningful components count as strict (JET / JETS; LEGO SET / ART SET; ICE CREAM / ICE CUBE). Unrelated substring coincidences do not count at all (SET / ASSET, CAT / CATCH). EMS against OR SO IT SEEMS must be investigated and must not be strict. Ambiguous splits, uncertain morphology and near matches are advisory, never strict. Function words, particles and light words shared by two phrases are not repeats (the existing lists). Intent is never inferred from typing, keeping or locking; only an explicit allowance suppresses a repeat, and it is shown as allowed.

What to build:

1. A sound treatment of inflection: among the candidate bases choose the most plausible one using evidence (the frequency and lemma data the quality model already loads; see what `qualityModel` offers and what `data/quality-tokens.txt` and `data/phrase-lemmas.txt` contain), follow chains to a canonical key, handle doubled consonants, dropped E, ES and IES, and short words. A form that is an ordinary word in its own right and more plausibly unrelated to the shorter word (ARES, MARS, LAOS, VEGAS, INNING, WICKED, RUGGED) must not be tied to it; decide by evidence first and keep a small reviewed exception list in a data file only for what evidence cannot settle, with the reason for each entry.
2. A sound treatment of components: an answer is split into words only when the split is supported (a documented phrase or lemma sequence, or an unambiguous segmentation into common words), and a single ordinary dictionary word is not split at all. A component shared by two answers is strict only when both splits are confident and the component is a meaningful word; otherwise advisory or nothing.
3. A labeled fixture, `fixtures/repeats-1.1/pairs.json`: must be strict, must not be reported, advisory at most, each with a note. Start from the plan's examples, the lists above and the reviewers' scans, then widen it systematically: take a few hundred common words, generate their regular inflections, and keep the pairs where both forms are in the wordlist; add look-alike pairs found by scanning the wordlist for words that differ by a suffix but are unrelated; add multiword answers that share a real component and ones that only share letters. Judge every pair yourself before it goes in, and say how many pairs the fixture holds in each class.
4. Measure before and after on that fixture (false negatives, false positives), and on real fills: the recorded fills of earlier sample runs are in `/home/user/work/runs/*.json` (read only; `engine/tools/bench-evaluate.mjs` shows how a recorded fill is judged). List every strict family the old and the new classifier report in those fills, review each by hand, and report how many fills change between "has a repeat" and "has none" in each direction, with examples.
5. Speed: the solver asks for the keys of every candidate word while searching, so key computation must stay cached and cheap. Compare the time of a fixed set of fills before and after with `engine/tools/bench.mjs --clock cpu`, and the time to build the keys for the whole wordlist.
6. C9: the caches of the classifier (`partsCache` and any you add) are cleared whenever `loadQuality` or `loadDictionary` runs again.
7. Keep the contract: `familyKeys(word)` returns `{strict, advisory}`, and `repeatFamilies` and the policy report keep their shape, because the solver (`fill2.js`, `fillrun.js`), the benchmark evaluator and three app screens read them. If you add a field (for example a clearer reason per family), add it without changing existing ones and name it in your notes.
8. Tests in `engine/tests/policy.test.mjs` (extend) driven by the fixture, plus the unit cases for chains, families of three or more answers, allowances, locked repeats and partial grids that are there now.

## Part 2: the Curated gate (`curatedAccepts`, `curatedSet`, `parseCuratedRules` in `engine/src/adapter.js`; `data/curated-rules.txt`; `data/CURATED_NOTICE.md`; `engine/tests/curated.test.mjs`)

Reproduced faults (C7): the inflection rule asks the frequency model for the base instead of asking whether the base is in Curated, so plurals of restored words are out while the word is in (VEXES, EPEES, QTIPS, ADZES, JETES, JILTS), and forms of removed answers come in (JUDDS, KITTS, THEAS, TITOS, EPALABS).

What to build:

1. Regular inflections follow their base: in when the base is in Curated and the form is in the Clean list, out when the base was removed. Ordinary words that merely look like forms of a removed name stay in (ARIES, BREAD, BREED, LILIES, RAPPED, RAPPING, REESES).
2. Look at real Curated fills for weak answers: take the recorded Curated fills under `/home/user/work/runs/` (for example `s54cur-fix1-*.json`) and list the answers a solver would call obscure, forced or not a real phrase. Fix classes of problems by rule where a rule is sound; use `data/curated-rules.txt` for individual, defensible cases with the reason in `data/CURATED_NOTICE.md`. Stay within the plan: CORA, INA, LILI and YASIR out; OBOE, EON, QUIP, VEX, ZITI, JINX and EPEE in; no blanket ban on names, cultural references, common foreign-derived words or abbreviations; short rare-letter hosts are valuable because pangrams depend on them.
3. The pinned sizes in `engine/tests/curated.test.mjs` (95,783 answers with the starting exclusions; 95,997 with the Advanced corrections) will change on purpose. Update the pins with a comment, and put the full lists of added and removed answers in a file under `tests/evidence/1.1/` with a summary in your report (counts by reason and twenty examples of each), so the coordinator and the owner can review the change.
4. The licensing constraints in `data/CURATED_NOTICE.md` stay true: no merged wordlist is stored; each rule reads the separately licensed models at run time.

## Files

Yours: `engine/src/policy.js`; in `engine/src/adapter.js` only `curatedAccepts`, `curatedSet` and `parseCuratedRules`; the data files and tests named above; new fixtures and evidence files. Other helpers are editing the rest of `adapter.js` (CONTRACT: profiles and diagnostics; REQ-ENGINE: required words), `fill2.js` and `fillrun.js` (SOLVER) right now. If the classifier needs a change at a call site in those files, make it minimal and list it.

## Time

Aim to deliver within about three and a half hours. Part 1 comes first.
