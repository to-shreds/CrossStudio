# CrossStudio 0.4.1

**Repair workshop.** When no complete fill fits the letters you typed, Menu, Repair workshop looks for the smallest change that makes one possible. It searches only when you ask, unless you turn on Repair settings, Offer repair when automatic fill is stuck, in which case a stuck fill offers a search. It never changes anything by itself.

**Protected answers.** Answers you type in full and theme answers are protected by default, so repair never changes them. Repair workshop, Protected answers lets you allow repair to change a particular answer, or protect a partly typed one. A square stays protected while any answer through it is protected, so unlocking one answer never frees a square its crossing answer still protects. Puzzles from 0.4.0 open with their typed and theme answers already protected.

**One answer before two.** Repair first tries changing a single answer, starting where the grid is tightest, and tries two answers together only when no single change works. Each change gets 2.5 seconds to settle (6 on a 21 × 21 grid), and one that cannot settle in time is retried once from a fresh start before any pair is tried. It stops at the stated allowance (10, 20 or 40 seconds; 20 by default) and says so plainly when it did not try everything; running out of time is never presented as proof that no repair exists.

**See before you change.** Each repair lists the answers it changes with their old and new letters, shows the grid with changed squares in red and protected squares in blue, and comes with a complete fill that has been checked separately from the search. Repairs are ranked by fewest changed letters, then fewest changed answers, then word quality (Advanced scoring only when Advanced fill is on). Apply repair changes the puzzle; Undo puts your previous letters back. A repair found for an earlier version of the grid, or before you changed which answers are protected, is refused rather than applied.

Standard and Advanced fill, word ratings and everything else from 0.4.0 are unchanged.

The APK keeps the existing application ID and original signing certificate, with versionCode 5, for Android 10 or later on ARM64 and x86_64. On the phone where CrossStudio is installed, open the APK and choose **Update**, then **Open**. Existing projects, history and word lists stay in app storage.

## Verification and limits

Ten new engine tests cover a protected crossing square, single changes before pairs, a grid where everything is protected, a limited budget, stale and cancelled searches, a grid that only needed a longer search, a full search that rules out every change by proof, and a one-letter repair on real 15 × 15 and 21 × 21 grids; all 40 engine tests pass. 726 Java assertions on both sizes cover the protection defaults, shared crossings, lock migration from 0.4.0, the search request, the app's own check of each repair, out-of-date repairs, apply and undo. In the embedded V8 runtime the phone uses, with the production dictionary, the 15 × 15 one-letter repair took 128 ms and the 21 × 21 one 9.4 s. On an Android emulator, 0.4.1 installed over a 0.4.0 build and kept its saved project, per-puzzle settings and word ratings without adding any lock; a repair on a stuck 15 × 15 changed only the wrong letter after approval, kept the protected answer, produced a fill the independent checker accepted, and Undo restored the letters.

Standard fill is unchanged: the 46 frozen fixed-seed traces still reproduce exactly. Repair searches one or two answers within its allowance. A grid that needs larger changes reports that no repair was found in that scope, which is not proof that none exists. These timings are host measurements, not phone timings.
