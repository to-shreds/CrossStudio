#!/usr/bin/env python3
"""Copy pinned, offline inputs into the APK; no runtime downloads."""
from pathlib import Path
import hashlib
import json
import shutil

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'android/app/src/main/assets'
ASSETS.mkdir(parents=True, exist_ok=True)
sha = lambda path: hashlib.sha256(Path(path).read_bytes()).hexdigest()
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
pin = json.loads((ROOT / 'shared/crossweb.lock.json').read_text())
for name, target in (('complete-job-runtime.js', 'complete-job-runtime.js'), ('unorm-LICENSE.md', 'licenses/unorm-LICENSE.md')):
    if sha(ROOT / 'shared/crossweb' / name) != pin['files'][name]:
        raise SystemExit('shared/crossweb/' + name + ' does not match shared/crossweb.lock.json')
    shutil.copyfile(ROOT / 'shared/crossweb' / name, ASSETS / target)
for name in ('default-exclusions.txt', 'default-exclusions.json'):
    source = ROOT / 'data' / name
    if source.exists():
        shutil.copyfile(source, ASSETS / name)
# The 2.0 interface (StudioActivity): CrossWeb's page and bundle, pinned by shared/crossweb.lock.json.
# The offline files it reads from its root come from data/; one already packaged above is shared.
lock = json.loads((ROOT / 'shared/crossweb.lock.json').read_text())
shutil.rmtree(ASSETS / 'web', ignore_errors=True)
for name, digest in lock['web'].items():
    dest = ASSETS / 'web' / name
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ROOT / 'shared/crossweb/web' / name, dest)
    if sha(dest) != digest:
        raise SystemExit('shared/crossweb/web/' + name + ' does not match shared/crossweb.lock.json')
served = {}
for name, digest in sorted(lock['webData'].items()):
    if sha(ROOT / 'data' / name) != digest:
        raise SystemExit('data/' + name + ' does not match the interface build in shared/crossweb.lock.json')
    packaged = ASSETS / name
    if packaged.is_file() and sha(packaged) == digest:
        served[name] = {'asset': name, 'sha256': digest}
    else:
        shutil.copyfile(ROOT / 'data' / name, ASSETS / 'web' / name)
        served[name] = {'asset': 'web/' + name, 'sha256': digest}
(ASSETS / 'web/manifest.json').write_text(json.dumps({'crossweb': lock['commit'], 'data': served}, indent=1, sort_keys=True) + '\n')
print('Offline engine, dictionary, templates, notices and the 2.0 interface prepared.')
