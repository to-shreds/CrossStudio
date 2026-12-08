# Attribution and scope of licenses

Crossword Studio application code and modifications are distributed under GNU Affero General Public License version 3. The full license is in `LICENSE`. Crosshare contributors retain the copyright to their code. Original vendored files and the reproducible adaptation script are included in this source package.

The bundled dictionary is separate licensed data, not AGPL code. Spread the Word(list) is by Brooke Husic and Enrique Henestroza Anguiano and is used under CC BY-NC-SA 4.0. Its authors do not endorse Crossword Studio. The normalized dictionary retains that license. The original long-phrase supplement and initial word exclusions are separately identified CC0 data. See `data/NOTICE.md` for the full attribution and permitted-use context.

Javet and V8 retain their own licenses. Their notices are included under `tooling/licenses/` and packaged in APK assets. Dependency versions, source locations, binary hashes, and build instructions are supplied with the project.

The independent familiarity token model is derived from wordfreq data and is distributed separately under CC BY-SA 4.0. The program computes the intersection with the crossword wordlist in memory. Original phrase rules and explicit exceptions are identified separately. No combined database is relicensed as either source’s original work.

The initial sample grids and validation fixtures are newly generated for this project. A cached suggested fill is a complete, checked example, not a substitute for running the filling engine on the constructor’s edits.

Optional Advanced fill adds three separately licensed data files, combined only in memory on the device: a second wordfreq-derived frequency model under CC BY-SA 4.0, multiword phrase breaks from Princeton WordNet 3.0 under the WordNet 3.0 license (`data/WORDNET-LICENSE.txt`), and score corrections that restate selected Spread the Word(list) entries under CC BY-NC-SA 4.0, selected by original CC0 project work. See `data/QUALITY_NOTICE.md`. Standard fill does not read them.
