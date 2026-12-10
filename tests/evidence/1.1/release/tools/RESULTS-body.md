
## Targets

From PLAN.md: on the whole gallery (catalog), cold empty grids, Quick, 15 s per 15 x 15 and 40 s per 21 x 21, both seeds. "Layouts proven to have no fill" are those for which the evaluator confirmed an engine's proof in any run with the same word list, or the gallery audit proved it; no engine can fill them with that list.

{{TARGETS}}

## Why the targets are missed

Run B (Curated), whole gallery, both seeds:

- **Daily, no fill (29 of 324 runs).** Every one is on 12 open themeless layouts (`themeless-15-003`, `-008`, `-011`, `-012`, `-014`, `-015`, `-020`, `-022`, `-024`, `-026`, `-027`, `-030`), and every one ended because the 15 s allowance ran out. None is proved to have no fill, so these runs say nothing about whether one exists; the gallery audit, which gives such a layout a second seed, found none on these 12 either (and none on one more, `themeless-15-013`, which this benchmark filled).
- **Daily, filled but missing a requirement (31 runs).** All 31 lack rare letters: Q in 27, J and Z in 14 each, X in 10. None has a strict repeat.
- **Sunday, no fill (88 of 252 runs).** 18 runs are on the 9 layouts proved to have no Curated fill at all, which no engine can fill with this list. 68 runs ran out of the 40 s without a fill on 36 layouts not proved impossible (4 of these layouts were filled by the other seed). 2 runs, both on `sunday-21-031`, are "impossible" reports that the evaluator's 60 s search could not confirm, counted as unfilled. In all, 33 Sunday layouts got no fill in either seed and are not proved to have none.
- **Sunday, filled but missing a requirement (16 runs):** Q in 14, J in 4. None has a strict repeat.

Leaving out the layouts proved to have no fill does not reach the Sunday targets either (70.1% filled, 63.2% meeting both). With Familiar words (run A) the Sunday target is out of reach for any engine: 37 of the 126 Sunday layouts are proved to have no Familiar fill.

## Like for like: 1.0.0 against 1.1.0 (run A)

Familiar words, Advanced, pangram and repeats Require, Quick, 15 s and 40 s of CPU, both seeds. "Both" is a checked fill with all 26 letters and no strict repeat under the 1.1 classifier, applied to both engines' fills alike (1.0.0 judged its own fills by its older rules, so some fills it called qualifying are not counted here).

{{RUN_A_TABLE}}

Layout by layout (a layout counts when any of its runs succeeded):

{{RUN_A_LAYOUTS}}

The 1.1.0 engine filled every layout that 1.0.0 filled and met both requirements on every layout where 1.0.0 did.

## The 1.1.0 vocabulary and the shipped default (runs B and D)

{{RUN_BD_TABLE}}

Run D is the 1.1.0 app as installed (Curated, Balanced, 30 s on both sizes). Against the 1.0.0 app as installed (run A on E0, Familiar, Quick, 15 s and 40 s), daily fills go from 56.8% to 92.6% and fills meeting both requirements from 12.3% to 80.9%; Sunday from 9.1% to 65.9% and from 2.0% to 60.3%. The two defaults differ in word list and allowance as well as engine, so this is the difference a user sees, not the engine alone.

## Clean words (run C)

{{RUN_C_TABLE}}

## Requirements off (run E)

{{RUN_E_TABLE}}

With both requirements off the 1.1.0 app sends the 1.0 request, and the 1.1.0 engine answers it with the 1.0 search. Both engines filled the same 97 of the 162 daily layouts with Advanced ordering; the 1.1.0 engine reaches its first fill sooner (median 1,346 against 2,047 ms of CPU) because it starts faster. Standard ordering on 1.1.0 also fills 97, 91 of them the same layouts. With no requirement, no fill of either engine has all 26 letters.

## Constrained starts (run F)

{{RUN_F_TABLE}}

Typed and edited starts are ordinary fill in 1.1, so a search may replace typed letters; locked answers and required words must stand. Every "impossible" report on these cases was confirmed by the evaluator's own search. The two engines answer different contracts here: 1.0.0 keeps typed letters fixed (so it filled 2 of the 12 typed starts, where 1.1.0 filled all 12) and has no required words (its 15 required-word cases are recorded as unsupported). On locked answers, the one contract they share, 1.0.0 filled 10 of 20 cases and proved 6 impossible; 1.1.0 filled 11 and proved 7 with Familiar words (one case left open at 21 x 21 and one at 15 x 15), and filled 13 and proved 7 with Curated words. Fills meeting both requirements on locked cases: 1.0.0 1, 1.1.0 8 (Familiar) and 13 (Curated). Of the 15 required-word cases, 1.1.0 filled 7 with Familiar words and 9 with Curated words, keeping every required word, and proved 6 and 5 impossible.

## Deep search (run G)

Held-out Sunday layouts (16), 300 s of CPU each, seed 1. Reported separately; never used for a default-speed target.

{{RUN_G_TABLE}}

With Familiar words, five minutes hardly helps on these layouts: 1.0.0 filled none and 1.1.0 one, and the evaluator confirmed that 4 of the 16 have no Familiar fill at all. With Curated words, Deep search on 1.1.0 filled 10 of the 16 and 8 met both requirements, against 7 filled (6 meeting both) per seed for the quick search of run B.

## Time, steps and memory

Time from the start of a search to a fill meeting both requirements, CPU ms, median / 95th percentile, over runs whose final fill the evaluator judged qualifying and for which the engine reported that moment (1.0.0 judged its fills by its own older rules and reports no moment for a few of them):

{{TIME_TABLE}}

The median time to the first complete fill (tables above and below) falls from about 2.0 to 2.4 s to about 0.6 s on daily grids at the 1.0 default. The largest single step, the longest the engine holds its worker between two progress reports, is at most 86 ms for 1.1.0 in any group with a requirement on, against up to 236 ms for 1.0.0 (run C). The 1.0 search, which 1.1.0 keeps for requests without requirements, reached 72 ms with Advanced ordering (1.0.0: 73 ms) and 151 ms with Standard ordering (run E). Peak memory of the host process is higher for 1.1.0 (up to 1,145 MB against 877 MB); it is a Node process measure that includes the runner, not a phone measure.

## Word quality, and fills read

The evaluator rates each answer with the 1.1 word-quality model. Mean quality per fill is about the same for both engines on Familiar words (run A: 1.0.0 67.3 to 67.9, 1.1.0 68.8 to 69.1). Curated fills score lower (about 65 daily, 63.5 Sunday) and carry more answers the model calls weak: 3.6 to 3.7 per daily fill and 7.2 to 7.9 per Sunday fill, against 0.3 to 0.9 with Familiar words. Read in sample fills, those weak answers are mostly short crossword staples that Curated adds to Familiar on purpose (ASEA, INRE, ETAS, PSST, SST, RELO, ATON, EPEES, HEPA, EGOT, STN), with some plural and inflected forms (RSVPS, QBS, NERFS, AQUAS) and a few less common long answers (CHARYBDIS, CALENDULA, ALKANES). No Curated fill of an empty grid contains an answer outside Curated; in run F the only such answers are required words, which may come from outside the list.

Fills read in full (rows and answers with `python3 tools/readfill.py`):

- `themed-daily-15-009`, seed 1, run A. 1.0.0 needed 4.5 s to a qualifying fill with EATLESS, ISITART, EARTIPS, TREENUT and MCMILLAN; 1.1.0 took 0.8 s, with BOTTOM DOLLAR, TRANSMISSION, ECHO DOT, TAP WATER, EUROPOP and I'M IN AWE, and one odd entry from the Familiar list, ASONANT. The Curated fill of the same layout (run B, 0.6 s) reads STARTING LINE, VANTAGE POINT, SPLIT END, SAD TALE, MINISUB and AGENTRY.
- `open-daily-15-012`, seed 1, run B: ANALGESIA, GASOLINES, WIZENED, DISPATCH, KENNEDYS, AIRFARE, VARIETIES, EVEN WORSE, THINK OVER, AS NEEDED, RISK-FREE, YOU BETTER.
- `sunday-21-061`, seed 1, run A, 1.1.0 (32 s to qualify): DRESSED TO THE NINES, CARIBBEAN RESORT, ANOTHER DAY AT THE OFFICE, NO PLACE LIKE HOME, LOST IN TRANSLATION, IT'S A ME MARIO, I LOVE A PIANO, I'M ON A DIET, SET SCREW, BASS SOLOS.

## Notes on the runs

- The container restarted once (about 00:15 UTC). The rerun shards of run B and the interrupted partial files of the same shards start the engine in 468 to 527 ms and 510 to 570 ms of CPU (medians per shard); across shards that ran without a restart the medians range from 528 to 590 ms. The CPU clock makes the allowance independent of how busy the host is; it does not remove small differences between hosts, so differences of a few percent between runs are noise.
- Runs that ended because the allowance ran out are counted as failures of the engine, never as proof. An "impossible" report counts as proved only when the evaluator's separate search confirms it within 60 s; an unconfirmed one counts as a run without a fill.
- Every "impossible" report was checked: 1.0.0 made 38 (29 confirmed, 9 not confirmed within 60 s), 1.1.0 made 137 (125 confirmed, 12 not confirmed). None was refuted. In run A, 1.0.0 called 13 and 14 Sunday layouts impossible (seeds 1 and 2); 9 of each were confirmed and the rest could not be confirmed in 60 s.

## Files

`raw/` holds the 108 result files exactly as `bench.mjs` wrote them; `eval/` the evaluator's judgement of each group; `tools/` the scripts that queued, ran and judged the runs and built the tables here (`python3 tools/results.py` prints them again from `eval/` and `raw/`, checking each count against the evaluator's own totals). See `../README.md`.

## Every judged group

{{ALL_TABLE}}
