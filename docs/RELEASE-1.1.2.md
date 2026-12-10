# Crossword Studio 1.1.2

Install this private Android update over 1.1.1 and choose **Update**. Package `com.jon.crosswordstudio`, version code 9, Android 10 or newer, ARM64 and x86_64.

- **Layout gallery** opens with all matching grids. On the default Curated list, 15 × 15, New York Times and Themeless now shows 36 layouts. Recommended puts checked starters first. **Verified only** narrows the list to 23. **Show all** reveals every matching layout even if a saved starter-only filter is active. An empty result explains the filter and offers **Reset filters**. Your favorites, publisher, word limit and other filters carry over.
- **Automatic fill** restores the normal Familiar and Curated coverage on existing installations. All seven rejected answers stay excluded from automatic construction, including ITOOSINGAMERICA and TYROL. PEDALTOTHEMETAL remains eligible. Eight marginal answers now rank lower in Advanced fill. Existing personal ratings, required words and deliberate manual entries are preserved.
- **Fill missing** keeps the letters you left on the grid. **New fill** can replace unlocked answers. Keep word advance, button layouts, clue history, offline construction and saved projects retain the 1.1.1 behavior.

- **Autoclue** can now look up the entire puzzle offline after you choose one local Ginsberg `cluedata` file. **New clue** can fetch one answer from Crosshare with an empty cache. Missing histories, source failures and true difficulty misses have distinct counts. Whole-puzzle online lookup still needs a verified source. [Clue reference details](CLUES-AND-AI.md)

The gallery has 233 Curated layouts with checked starters, including 149 daily and 84 Sunday. These are warm openings. Eight separately tested Curated searches all produced valid completions, up from three on 1.1.1. Six met both the pangram and repeat requirements. Constrained fills can still reach their time limit or contain short crossword staples and unfamiliar references. [Recovery measurements](../tests/evidence/1.1.2/RECOVERY.md)

A further test covered the 13 NYT themeless daily layouts without a bundled Curated starter. With one seed on Quick, one produced a complete grid and it missed both editorial targets. Use **Verified only** for the 23 layouts with checked starts. [Independent results](https://github.com/to-shreds/ProjectStatus/blob/main/projects/crossword-studio/artifacts/Crossword-Studio-1.1.2-Additional-checks.json)
