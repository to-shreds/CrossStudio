# CrossStudio 0.4.0

Standard fill is unchanged and remains the default. Everything new is optional.

**Advanced fill.** Menu → Fill method chooses Standard or Advanced for all puzzles, and optionally Always Standard or Always Advanced for the puzzle you are working on. Advanced also scores every eligible answer with free, openly licensed word-quality data and tries the better-scored answers first. It may take longer than Standard, and it never relaxes your wordlist choice. With Advanced off, no extra data is loaded and no scoring runs.

**Fairer phrases.** Run-together phrases such as ICEDTEA and ONTHEGO are scored on their words, using WordNet 3.0 word breaks and wordfreq frequencies. In Advanced only, 214 obviously misscored phrases such as PIECEOFCAKE (scored 0 by the source list) are available at a corrected score of 50. Each one is a verified dictionary phrase whose words are all common.

**Word ratings.** Menu → Word ratings holds one list that applies to automatic fill in every puzzle. Preferred answers are tried first. Discouraged answers are used only when the grid cannot be completed without them. Excluded answers are never filled automatically. Your 0.3.0 banned words are now your Excluded words, unchanged. Long-press a word in Words to leave it out of this puzzle only, which never changes your ratings, or to rate it for every puzzle.

**Your typing is never flagged.** Anything you type, including phrases and words outside the list, is kept and never warned about. The submission desk's publisher checks are unchanged.

**About / credits** lists every attribution and opens each bundled license and notice.

The APK keeps the existing application ID and original signing certificate, with versionCode 4, for Android 10 or later on ARM64 and x86_64. On the phone where CrossStudio is installed, open the APK and choose **Update**, then **Open**. Existing projects, history and word lists stay in app storage.

## Verification and limits

Standard was frozen before any solver change: 46 fixed-seed cases on both grid sizes (cold, edited, partly manual, theme-only, near-complete, contradiction, proved-impossible, geometry-only, rebus and theme placement), run on a counted virtual clock so every result reproduces exactly. The 0.4.0 engine reproduces all 46 traces byte for byte, with the same 64,831 eligible Familiar entries, and every host check run repeats that comparison. The packaged wordlist, familiarity model, starter exclusions and layouts are byte-identical to 0.3.0. Recorded like for like on the same host, Standard's total fill time, peak memory and CPU time are within 1.1% of 0.3.0, and no case is more than 20% slower; among cases of 100 ms or more the largest change was 8%.

Advanced was measured separately on the same 46 cases. It completed the same number of fills as Standard (39 verified, the rest proved impossible or unresolved in both), with no invalid fill. Across the 38 cases both completed, the mean word-quality score of automatic answers rose from 65.5 to 69.1 and the share of weak answers (below 35) fell from 0.8% to 0.2%. On the host, Advanced took 1.24 times Standard's total time and 1.19 times its peak memory, mostly for the word-quality data. It was faster than Standard on a typical 15 × 15 and about 1.5 times slower on a 21 × 21. These are host measurements on Node and V8, not phone timings. Scores are editorial aids, not proof that an answer is familiar or pleasant, and the finished puzzle still needs your review.

Data licenses: wordfreq-derived frequencies CC BY-SA 4.0; WordNet 3.0 under the Princeton WordNet license; score corrections restate Spread the Word(list) entries under CC BY-NC-SA 4.0. They are shipped as separate files and combined only on the device. See `data/QUALITY_NOTICE.md`.
