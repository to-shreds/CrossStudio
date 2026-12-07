# Dictionary attribution and terms

The main dictionary is **Spread the Word(list)** by **Brooke Husic and Enrique Henestroza Anguiano**.

- Publisher: https://www.spreadthewordlist.com/
- License: **Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International**.
- License text: https://creativecommons.org/licenses/by-nc-sa/4.0/legalcode.en
- Publisher’s explanation: https://www.spreadthewordlist.com/faq/
- Retrieved on December 7, 2026 from the Crossword Nexus mirror:
  https://github.com/crosswordnexus/variety-constructor/blob/ba4492b79aebee2a8ba1ff712051f26193bc3b5e/resources/spreadthewordlist.dict
- Mirror commit labels the snapshot as the July 1, 2026 release.
- Original blob SHA: `18438e0ca9830113e89497c0990fec2e59b04047`.
- Original file SHA-256: `9aa4563eb82f9af45f3a9c4fbc7fe3c8c3e27da6b76cc48f5e09c499bd17e4ee`.

The upstream snapshot is kept unchanged in `upstream/`. The application copy uppercases entries, keeps A–Z answers of length 3 through 21, removes scores below 40, and deduplicates by the highest existing score. No upstream score has been raised or otherwise rewritten. The transformed dictionary remains under CC BY-NC-SA 4.0. It is supplied without warranties as described in the license, including warranties of accuracy, fitness, and non-infringement. The original authors do not endorse this application.

The publisher explicitly allows use in products offered free of charge with attribution and allows selling puzzles constructed using the list. The license’s NonCommercial and ShareAlike requirements still apply to redistribution and adaptation of the dictionary itself. A future paid, advertising-supported, or otherwise commercial product needs its data licensing reviewed or its dictionary replaced with appropriately permitted data.

The dictionary is separate data. It is not relicensed under the program’s AGPL license. Include this notice and its license link whenever redistributing the dictionary or the APK containing it.

## Original longer phrases

This mirror contains no answers longer than 15 letters. `long-phrase-surfaces.txt` and `long-phrases.txt` are a small original starter supplement prepared for Crossword Studio on December 7, 2026. They contain recognizable ordinary phrases and are dedicated to the public domain under **CC0 1.0**: https://creativecommons.org/publicdomain/zero/1.0/ . They are provided without warranties or endorsement.

The supplement’s score of 50 records this project’s initial editorial admission. It is not a rating assigned by Spread the Word(list). The list is limited, and it is not a comprehensive collection of 16–21-letter crossword entries. The app also permits the constructor to enter a complete custom theme answer manually.

## What the vocabulary settings mean

The default Familiar profile requires a source score of at least 50, applies the separately licensed frequency model described in `FAMILIARITY_NOTICE.md`, and respects the constructor’s bans. The source Clean profile keeps the threshold of 50 without the frequency gate. The Broader setting lowers the source threshold to 40 only when the constructor explicitly chooses it. The source’s ratings are editorial data, not universal measures of familiarity. For example, this snapshot rates both EPEE and ENO at 50. Personal bans must override automatic eligibility. A valid completion under a list profile is evidence of fillability under that profile, not a guarantee of newspaper acceptance or an editorially finished puzzle.

The official website currently describes an October 2026 snapshot and a newer 50/55 scoring distinction. This build uses the pinned July mirror and does not claim to contain that newer data or its labels.

## Editable initial exclusions

`default-exclusions.txt` contains 123 project-selected starting exclusions with reasons and original scores in `default-exclusions.json`. Forty-seven of them would otherwise pass the clean threshold in this snapshot. The group emphasizes archaic forms, crosswordese, specialized fragments, compass abbreviations, and specific outliers identified while reviewing generated fill. These are optional editorial preferences, not assertions that the words are invalid. The app seeds them as editable personal bans. The constructor can remove them or deliberately enter a custom answer. The authored exclusions and reasons are dedicated to CC0 1.0. They leave the publisher’s scores unchanged.
