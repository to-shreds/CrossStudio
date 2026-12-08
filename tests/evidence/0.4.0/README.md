# 0.4.0 fill measurements · December 8, 2026

All files here come from `tooling/fill_baseline.py` and `engine/tools/fill-baseline.mjs` on one Linux host with 4 x86_64 cores and Node 22.23.5. They are host measurements on Node and V8, not phone timings.

## Standard gate

`baseline/standard-0.3.0-summary.json` is the frozen 0.3.0 engine bundle (SHA-256 d2836f436177…, as recorded in the 0.3.0 evidence). `baseline/standard-0.3.0-virtual.json` is one of its two deterministic runs. `standard-0.4.0-summary.json` is the 0.4.0 engine (SHA-256 39a06a1faacf…). Both summaries were recorded with the same tool, Node and host: two virtual-clock runs that had to agree exactly, then five wall-clock trials, each in a fresh Node process.

`standard-comparison.json` is the gate, and it passed. All 46 deterministic traces are identical, the eligible vocabulary is the same 64,831 entries, and no fill was invalid. Completion rates are unchanged in every case. The total of the 39 per-case wall medians went from 35,081 to 35,149 ms (1.002×), peak memory from 451.5 to 456.4 MiB (1.011×) and CPU from 192.8 to 192.8 s (1.000×). Among cases of 100 ms or more, the largest change was 21-cold-reference-layout seed 2, 664 to 720 ms (1.08×). The gate fails any case, total, memory or CPU median more than 20% worse; differences under 25 ms are treated as timer noise.

An earlier comparison failed one case, 21-cold-reference-layout seed 3, at 298 to 359 ms. That baseline had been recorded with Node 24.22.3 and an earlier version of the measuring tool; the candidate used Node 22.23.5 and the current tool. Recorded like for like, 0.3.0 itself measures 359 ms on that case. The 0.3.0 baseline was re-recorded, the gate was not changed, and the deterministic traces in the old and new baselines are identical, so the CI trace check is unaffected.

## Advanced

`standard-quality.json` and `advanced-quality.json` are virtual-clock runs of the 0.4.0 engine on the same 46 cases, with `--score-quality 1`. That option scores every automatic answer with the word-quality rule rebuilt from the raw data files, independently of the engine. Both completed 39 verified fills with no invalid fill. Across the 38 cases where both produced a scored fill, mean answer quality went from 65.5 to 69.1 and the share of answers scoring below 35 fell from 0.8% to 0.2%. Measured in engine work, Advanced reaches its first fill at the same median pace as Standard on 15 × 15 grids (1.0×) and about 2.5 times slower on 21 × 21.

`advanced-summary.json` is the same wall-clock record for Advanced, with three trials, and `advanced-comparison.json` sets it beside the Standard record above. Advanced is measured separately and is not gated. Its total of per-case medians was 43,612 ms against 35,149 ms for Standard (1.24×), with peak memory 544.1 against 456.4 MiB (1.19×, mostly the word-quality data) and CPU time 199.4 against 192.8 s (1.03×). At the median, Advanced reached its first fill faster than Standard on 15 × 15 cases (0.89×) and slower on 21 × 21 (1.54×). Within the 20-second limit each mode completed one case the other did not: Advanced filled the 21 × 21 cold rebus grid (seed 2) and missed the 15 × 15 geometry-only preset (seed 2). Neither produced an invalid fill.
