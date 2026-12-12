#!/usr/bin/env python3
"""Bring CrossWeb's built output into CrossStudio and pin it in shared/crossweb.lock.json.

Usage: python3 tooling/sync_crossweb.py <CrossWeb checkout>

The checkout must be clean, at the commit to pin, with `npm ci` already run. This builds the
interface (`npm run build`) and the background job runtime (`npm run build:android-jobs`) there,
copies the interface page and its bundle into shared/crossweb/web/, copies the runtime, and writes
the lock: the commit, the SHA-256 of every copied file, and of every offline file the interface
reads from its root, which must be byte-identical to CrossStudio's data/ (the APK serves them from
there). tooling/check_crossweb_pin.py checks the result, and with --rebuild repeats the build.
"""
from pathlib import Path
import hashlib
import json
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
LOCK = ROOT / 'shared/crossweb.lock.json'
WEB = ROOT / 'shared/crossweb/web'
sha = lambda path: hashlib.sha256(Path(path).read_bytes()).hexdigest()


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    checkout = Path(sys.argv[1]).resolve()
    if subprocess.check_output(['git', 'status', '--porcelain'], cwd=checkout, text=True).strip():
        raise SystemExit('The CrossWeb checkout has uncommitted changes; pin a commit, not a working tree.')
    commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=checkout, text=True).strip()
    for script in ('build', 'build:android-jobs'):
        subprocess.run(['npm', 'run', script], cwd=checkout, check=True, stdout=subprocess.DEVNULL)
    dist = checkout / 'dist'
    shutil.rmtree(WEB, ignore_errors=True)
    (WEB / 'assets').mkdir(parents=True)
    web = {}
    shutil.copyfile(dist / 'index.html', WEB / 'index.html')
    web['index.html'] = sha(WEB / 'index.html')
    for source in sorted((dist / 'assets').iterdir()):
        shutil.copyfile(source, WEB / 'assets' / source.name)
        web['assets/' + source.name] = sha(source)
    # Everything else at the root of the build is offline data and notices, served from data/.
    web_data, problems = {}, []
    for source in sorted(dist.iterdir()):
        if source.is_dir() or source.name == 'index.html':
            continue
        local = ROOT / 'data' / source.name
        if not local.is_file() or sha(local) != sha(source):
            problems.append('data/' + source.name + ' differs from CrossWeb dist/' + source.name)
        web_data[source.name] = sha(source)
    for name in sorted(p.name for p in (dist / 'solving').iterdir()):
        if sha(dist / 'solving' / name) != sha(ROOT / 'solving' / name):
            problems.append('solving/' + name + ' differs from CrossWeb dist/solving/' + name)
    if problems:
        raise SystemExit('\n'.join(problems))
    shutil.copyfile(checkout / 'dist-android/complete-job-runtime.js', ROOT / 'shared/crossweb/complete-job-runtime.js')
    shutil.copyfile(checkout / 'node_modules/unorm/LICENSE.md', ROOT / 'shared/crossweb/unorm-LICENSE.md')
    lock = json.loads(LOCK.read_text())
    lock['commit'] = commit
    lock['build'] = 'npm ci && npm run build (dist/index.html, dist/assets) && npm run build:android-jobs (dist-android/complete-job-runtime.js)'
    lock['files'] = {name: sha(ROOT / 'shared/crossweb' / name) for name in ('complete-job-runtime.js', 'unorm-LICENSE.md')}
    lock['web'] = web
    lock['webData'] = web_data
    lock['note'] = ('CrossStudio packages these files; tooling/check_crossweb_pin.py checks them, and with --rebuild '
                    'rebuilds the interface and the runtime at the pinned commit. Update with tooling/sync_crossweb.py.')
    LOCK.write_text(json.dumps(lock, indent=2) + '\n')
    print('CROSSWEB_SYNCED', json.dumps({'commit': commit, 'web': len(web), 'webData': len(web_data)}))


if __name__ == '__main__':
    main()
