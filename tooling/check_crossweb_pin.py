#!/usr/bin/env python3
"""Check the CrossWeb files CrossStudio packages against shared/crossweb.lock.json.

The lock names the CrossWeb commit the files were built from, the SHA-256 of each packaged file
and of the vocabulary files the runtime loads from data/ (which must equal CrossWeb's core/data),
and the engine the runtime carries. With --rebuild <crossweb checkout at that commit>, the runtime
is built again there (npm ci must have run) and must be byte-identical.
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
        # Built output, and the licence of the one package the runtime bundles beyond CrossWeb itself.
        sources = {'complete-job-runtime.js': 'dist-android/complete-job-runtime.js', 'unorm-LICENSE.md': 'node_modules/unorm/LICENSE.md'}
        for name, digest in lock['files'].items():
            if sha(checkout / sources[name]) != digest:
                problems.append(name + ' from the pinned commit (' + sources[name] + ') is not byte-identical')
if problems:
    print('\n'.join(problems)); raise SystemExit(1)
print('CROSSWEB_PIN_VERIFIED', json.dumps({'commit': lock['commit'], 'files': len(lock['files']), 'data': len(lock['data']),
      'engineSha256': lock['engineSha256'], 'rebuilt': '--rebuild' in sys.argv}))
