# Puzzle library

Open **Puzzles → Solve puzzles**. A puzzle opened from an archive is downloaded to this device. **Downloads** resumes your letters offline. **Favorites** and **Completed** refer to this library. Use **Sources** to choose which publishers appear. **Archive** pages through a publisher's catalog and **Random puzzle** chooses from the selected sources. You can also import a solution-bearing American-style PUZ or IPUZ, including a constructor-enabled Crosshare export.

## Source adapters

Each registration in `solving/sources.js` supplies a stable source ID, publisher name, home page, paginated listing and puzzle loader. Routes in `solving/routes.json` specify the exact HTTPS destination and allowed argument for each upstream request. CrossWeb serves these routes from its own API. CrossStudio reads the same registry in its Android WebView client. Both validate clue numbering, answer lengths and crossings before storing a puzzle. IndexedDB indexes publisher references as well as a SHA-256 of the grid, solution and ordered clues. A duplicate from another file or source keeps the original play record.

Publisher metadata and downloaded puzzles stay on the solver's device. The service worker caches the web solving screen for offline reopening. Native assets ship in the APK. Archive access is on demand. The server discards puzzle responses after each request. No third-party puzzle collection is distributed with either app.

## Verified public catalogs

On December 10, 2026, Chromium opened each of these published puzzles in the solving screen. The same test imported a second copy of a completed mini as an IPUZ and kept its favorite, completion and progress after an offline reload.

| Catalog | Puzzle | Size | Clues |
| --- | --- | --- | ---: |
| Daily Princetonian minis and midis | Fourth and Inches, Ethan Cole | 5 × 5 | 10 |
| Daily Princetonian minis and midis | Namesake, marked MIDI in the archive | 11 × 11 | |
| Daily Princetonian crosswords | The Whole Ten Yards, Ethan Cole | 15 × 15 | 78 |
| Brendan Emmett Quigley | Inside Tracks | 15 × 15 | 76 |
| Andrew Marc Greene | Feast of (Back) Lots | 23 × 23 | 178 |

The Android 11 QA app also opened a live puzzle from each of the four catalogs in WebView 83. Its imports had 10, 78, 76 and 178 entries respectively. The managed test network used its existing proxy CA for the publisher domains in an isolated QA variant. The package's solver code and nine solver assets matched the distributable build. The production package uses normal Android TLS trust.

The Princetonian adapter uses the publisher's public archive and clue endpoints. The Quigley and Greene adapters follow PUZ links the constructors offer on their own sites. Recent entries, archive paging, a randomly selected puzzle, source preferences, local file import and offline completion are exercised through the actual browser library. [Daily Princetonian](https://crossword.dailyprincetonian.com/) · [Brendan Emmett Quigley](https://brendanemmettquigley.com/) · [Andrew Marc Greene](https://www.greenehouse.com/a/puzzles/)

New sources need a permitted, free retrieval path and a successful import through the solving screen. Use the existing xword-dl and Forkyz adapters to locate publisher endpoints and check the publisher's current access rules. Crosshare supports constructor-enabled exports. Its crawling restrictions are respected. [xword-dl](https://github.com/thisisparker/xword-dl) · [Forkyz](https://gitlab.com/Hague/forkyz) · [Crosshare](https://crosshare.org/)
