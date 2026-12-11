#!/usr/bin/env python3
"""Copy pinned, offline inputs into the APK; no runtime downloads."""
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'android/app/src/main/assets'
ASSETS.mkdir(parents=True, exist_ok=True)
shutil.copytree(ROOT / "solving", ASSETS / "solving", dirs_exist_ok=True)
for source, target in [
    ('engine/dist/crossword-engine.js', 'crossword-engine.js'),
    ('data/wordlist.txt', 'wordlist.txt'),
    ('data/familiar-tokens.txt', 'familiar-tokens.txt'),
    ('data/familiar-exceptions.txt', 'familiar-exceptions.txt'),
    ('data/familiarity-metadata.json', 'familiarity-metadata.json'),
    ('fixtures/templates.json', 'templates.json'),
    ('fixtures/layout-catalog.json', 'layout-catalog.json'),
    ('fixtures/layout-audit.json', 'layout-audit.json'),
    ('data/metadata.json', 'wordlist-metadata.json'),
    ('data/NOTICE.md', 'licenses/wordlist-NOTICE.md'),
    ('data/FAMILIARITY_NOTICE.md', 'licenses/FAMILIARITY_NOTICE.md'),
    ('data/wordfreq-UPSTREAM-CREDITS.md', 'licenses/wordfreq-UPSTREAM-CREDITS.md'),
    ('data/wordfreq-CODE-LICENSE.txt', 'licenses/wordfreq-CODE-LICENSE.txt'),
    ('data/quality-tokens.txt', 'quality-tokens.txt'),
    ('data/phrase-lemmas.txt', 'phrase-lemmas.txt'),
    ('data/score-corrections.txt', 'score-corrections.txt'),
    ('data/curated-rules.txt', 'curated-rules.txt'),
    ('data/CURATED_NOTICE.md', 'licenses/CURATED_NOTICE.md'),
    ('data/quality-metadata.json', 'quality-metadata.json'),
    ('data/QUALITY_NOTICE.md', 'licenses/QUALITY_NOTICE.md'),
    ('data/WORDNET-LICENSE.txt', 'licenses/WORDNET-LICENSE.txt'),
    ('engine/NOTICE.md', 'licenses/crosshare-NOTICE.md'),
    ('engine/vendor/crosshare/LICENSE', 'licenses/AGPL-3.0.txt'),
]:
    dest = ASSETS / target
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ROOT / source, dest)
# CrossWeb's compiled Complete Puzzle runtime for the background service, pinned by shared/crossweb.lock.json.
shutil.copyfile(ROOT / 'shared/crossweb/complete-job-runtime.js', ASSETS / 'complete-job-runtime.js')
shutil.copyfile(ROOT / 'shared/crossweb/unorm-LICENSE.md', ASSETS / 'licenses/unorm-LICENSE.md')
for name in ('default-exclusions.txt', 'default-exclusions.json'):
    source = ROOT / 'data' / name
    if source.exists():
        shutil.copyfile(source, ASSETS / name)
print('Offline engine, dictionary, templates, and notices prepared.')
