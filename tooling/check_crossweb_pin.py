#!/usr/bin/env python3
"""Check the CrossWeb files CrossStudio packages against shared/crossweb.lock.json.

The lock names the CrossWeb commit the files were built from, the SHA-256 of each packaged file
(the background job runtime, and the 2.0 interface's page and bundle in shared/crossweb/web), of
the vocabulary files the runtime loads from data/ (which must equal CrossWeb's core/data), and of
the offline files the interface reads from its root (served from data/), and the engine the
runtime carries. With --rebuild <crossweb checkout at that commit>, the interface and the runtime
are built again there (npm ci must have run) and must be byte-identical.
"""
from pathlib import Path
import hashlib
import json
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
lock = json.loads((ROOT / 'shared/crossweb.lock.json').read_text())
sha = lambda path: hashlib.sha256(Path(path).read_bytes()).hexdigest()
problems = []
for name, digest in lock['files'].items():
    if sha(ROOT / 'shared/crossweb' / name) != digest:
        problems.append('shared/crossweb/' + name + ' does not match the lock')
for name, digest in lock['data'].items():
    if sha(ROOT / 'data' / name) != digest:
        problems.append('data/' + name + ' differs from CrossWeb core/data at the pinned commit')
web_dir = ROOT / 'shared/crossweb/web'
present = {str(p.relative_to(web_dir)) for p in web_dir.rglob('*') if p.is_file()} if web_dir.is_dir() else set()
if present != set(lock['web']):
    problems.append('shared/crossweb/web holds ' + str(sorted(present ^ set(lock['web']))) + ' unlike the lock')
for name, digest in lock['web'].items():
    if name in present and sha(web_dir / name) != digest:
        problems.append('shared/crossweb/web/' + name + ' does not match the lock')
for name, digest in lock['webData'].items():
    if not (ROOT / 'data' / name).is_file() or sha(ROOT / 'data' / name) != digest:
        problems.append('data/' + name + ' differs from the interface build at the pinned commit')
page = (web_dir / 'index.html').read_text() if 'index.html' in present else ''
for name in lock['web']:
    if name.startswith('assets/index-') and name.endswith('.js') and '/' + name not in page:
        problems.append('index.html does not load ' + name)
fixture = json.loads((ROOT / 'tests/fixtures/complete-job/original-15-1.json').read_text())
if fixture['engineSha256'] != lock['engineSha256']:
    problems.append('the Complete Puzzle fixture was made with another engine')
runtime = (ROOT / 'shared/crossweb/complete-job-runtime.js').read_text()
if lock['engineSha256'] not in runtime:
    problems.append('the runtime does not carry the pinned engine')
if '--rebuild' in sys.argv:
    checkout = Path(sys.argv[sys.argv.index('--rebuild') + 1]).resolve()
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=checkout, text=True).strip()
    if head != lock['commit']:
        problems.append('the CrossWeb checkout is at ' + head + ', not the pinned ' + lock['commit'])
    else:
        subprocess.run(['npm', 'run', 'build:android-jobs'], cwd=checkout, check=True, stdout=subprocess.DEVNULL)
        subprocess.run(['npm', 'run', 'build'], cwd=checkout, check=True, stdout=subprocess.DEVNULL)
        # Built output, and the licence of the one package the runtime bundles beyond CrossWeb itself.
        sources = {'complete-job-runtime.js': 'dist-android/complete-job-runtime.js', 'unorm-LICENSE.md': 'node_modules/unorm/LICENSE.md'}
        for name, digest in lock['files'].items():
            if sha(checkout / sources[name]) != digest:
                problems.append(name + ' from the pinned commit (' + sources[name] + ') is not byte-identical')
        dist = checkout / 'dist'
        built = {'index.html'} | {'assets/' + p.name for p in (dist / 'assets').iterdir()}
        if built != set(lock['web']):
            problems.append('the rebuilt interface has files ' + str(sorted(built ^ set(lock['web']))) + ' unlike the lock')
        for name in built & set(lock['web']):
            if sha(dist / name) != lock['web'][name]:
                problems.append('dist/' + name + ' from the pinned commit is not byte-identical')
        root = {p.name for p in dist.iterdir() if p.is_file() and p.name != 'index.html'}
        if root != set(lock['webData']) or any(sha(dist / n) != lock['webData'][n] for n in root & set(lock['webData'])):
            problems.append('the rebuilt interface reads other offline files than the lock names')
if problems:
    print('\n'.join(problems)); raise SystemExit(1)
print('CROSSWEB_PIN_VERIFIED', json.dumps({'commit': lock['commit'], 'files': len(lock['files']), 'data': len(lock['data']),
      'web': len(lock['web']), 'webData': len(lock['webData']),
      'engineSha256': lock['engineSha256'], 'rebuilt': '--rebuild' in sys.argv}))
