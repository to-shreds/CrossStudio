# STARTUP: the cost of the first fill request after the app starts

Worktree `/home/user/wt/startup`, branch `wt/startup`. Read `wip-1.1/notes/NOTES-contract.md` first (the profile cache, `prepareLexicon`, `deriveLexicon`, what was measured).

## The finding

In a fresh engine the first `start` with `"solver":2`, Curated and Advanced scoring takes a median 2.5 s of host CPU before the first search step (1.9 to 4.2 s over 108 runs; a mid-range phone is several times slower). The first fill then follows about 0.3 s later. A CPU profile of one such request (`node --cpu-prof engine/tools/bench.mjs --engine <bundle> --config '{"profile":"curated","scoring":"advanced","policy":{"pangram":"require","duplication":"require","intensity":"quick"},"budget":{"15":3000,"21":40000},"extra":{"solver":2}}' --ids open-15-2 --seeds 1 --clock cpu --out /tmp/x.json`) shows where it goes: about 1.35 s in `best` (the phrase segmentation inside `createQualityModel`, called once per word through `qualityOf` for the whole word list), 0.26 s in `segment`, then `curatedAccepts`, `qualityOf`, `createQualityModel`, `analyze`, `curatedSet`, `indexLength`, `profileFor`, each 0.1 to 0.2 s; `loadDictionary` is 0.28 s. The allowance of a request counts from `start`, so this time is also taken from the search.

## The job

Cut the cold start without changing any result. In order of preference:

1. Make the per-word quality computation fast (the dynamic program in `best` uses a `Map` memo and allocates per word; typed arrays, an early exit for words that cannot be split, and a token lookup that does not build substrings are obvious candidates), and the same for the other functions on the list.
2. Compute only what the request needs, when it needs it, if that is cheaper and keeps results identical.
3. Only if 1 and 2 leave the start above about 0.8 s on this host: propose (do not build) a precomputed table as a data asset, with its size and how it would be pinned, and stop there. A new asset changes the APK inputs and is the coordinator's decision.

"Without changing any result" is checked, not assumed: (a) the quality value of every word of the source list and the corrections is bit-identical before and after (write a script that dumps `wordQuality` for all words from the base bundle and from yours and compares; keep it under `engine/tools/`); (b) `engine/tools/fill2-identity.mjs` shows identical searches on its requests; (c) the frozen traces and every engine test pass: `node --test --test-isolation=none engine/tests/*.test.mjs` (about five minutes; run it once at the end); (d) the Curated and profile pins in `engine/tests/curated.test.mjs` and `engine/tests/contract.test.mjs` are untouched.

Report the start time before and after as the median of at least 20 fresh-engine starts on the CPU clock, for Curated, Familiar and Clean with Advanced scoring, and for a 1.0 request (no `"solver":2`) to show it did not get slower. Add a test that fails if the cold start regresses grossly in work done (count operations, not milliseconds: a timing test is flaky on a shared machine).

## Files

Yours: the quality model source `scripts/data/quality.js` (`createQualityModel` and what it calls; `engine/build.mjs` embeds it, and the data scripts under `scripts/data/` use the same file, so its results must stay identical for them too), and in `engine/src/adapter.js` only `qualityOf`, `curatedAccepts`, `curatedSet`, `indexLength`, `profileFor`, `prepareLexicon`, `deriveLexicon` and the helpers they call. Not yours: `fill2.js`, `fillrun.js` (SOLVER2 is changing them now), `policy.js`, `required.js`, the app. Time box: about ninety minutes.
