#!/usr/bin/env python3
"""Run the dedicated PDF smoke APK through the shared emulator command service.

Only run while this task has exclusive ownership of the command queue. The service
must already be booted by tooling/emulator_service.py. Does not touch the real app.
"""
import json
import os
import subprocess
from pathlib import Path
import tarfile
import sys
import time
ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / '.build-tools'
OUTPUT = ROOT / 'build/submission-pdfs'
OUTPUT.mkdir(parents=True, exist_ok=True)
APP = 'com.jon.crosswordstudio.pdfsmoke'
serial = 0

def command(args, timeout=60, output=None, allow_failure=False):
    global serial
    if os.environ.get('CROSSWORD_ADB'):
        p = subprocess.run([os.environ['CROSSWORD_ADB'], '-s', 'emulator-5554', *args], capture_output=True, timeout=timeout)
        if p.returncode and not allow_failure:
            raise RuntimeError(p.stderr.decode(errors='replace'))
        if output:
            (ROOT / output).write_bytes(p.stdout)
        return {'returncode':p.returncode, 'stdout':'' if output else p.stdout.decode(errors='replace')}
    serial += 1
    ident = f'pdf_smoke_{int(time.time())}_{serial}'
    queue = CACHE / 'emulator-command.json'
    if queue.exists():
        raise RuntimeError('Another task has a pending emulator command')
    result = CACHE / ('emulator-result-' + ident + '.json')
    content = {'id': ident, 'args': args, 'timeout': timeout}
    if output:
        content['output'] = output
    staging = queue.with_suffix('.pdf-writing')
    staging.write_text(json.dumps(content))
    staging.replace(queue)
    deadline = time.monotonic() + timeout + 30
    while not result.exists():
        if time.monotonic() > deadline:
            raise TimeoutError(ident)
        time.sleep(2)
    response = json.loads(result.read_text())
    if not allow_failure and response.get('returncode') != 0:
        raise RuntimeError(response)
    return response

if not os.environ.get('CROSSWORD_ADB') and not json.loads((CACHE / 'emulator-service.json').read_text()).get('ready'):
    raise RuntimeError('Emulator service is not ready')
if '--collect' not in sys.argv:
    print('Installing separate PDF harness', flush=True)
    command(['install', '-r', '--no-streaming', str(CACHE / 'pdf-smoke.apk')], timeout=180)
    command(['shell', 'am', 'force-stop', APP], timeout=30)
    command(['exec-out', 'run-as', APP, 'rm', '-f', 'files/result.json'], timeout=30)
    print('Launching exact production PDF exporters', flush=True)
    command(['shell', 'am', 'start', '-n', APP + '/.MainActivity'], timeout=60)
deadline = time.monotonic() + 300
while time.monotonic() < deadline:
    result = command(['exec-out', 'run-as', APP, 'cat', 'files/result.json'], timeout=30, allow_failure=True)
    content = result.get('stdout', '').strip()
    if result.get('returncode') == 0 and (content.startswith('{') or content.startswith('FAIL')):
        if content.startswith('FAIL'):
            raise RuntimeError(content)
        manifest = json.loads(content)
        if manifest.get('status') != 'PASS':
            raise RuntimeError(content)
        break
    time.sleep(4)
else:
    raise TimeoutError('PDF smoke did not finish')
print('Native PDFs generated; retrieving artifacts', flush=True)
command(['exec-out', 'run-as', APP, 'tar', '-cf', '-', '-C', 'files', '.'], timeout=60, output='build/submission-pdfs/android-results.tar')
with tarfile.open(OUTPUT / 'android-results.tar') as archive:
    archive.extractall(OUTPUT, filter='data')
print(json.dumps(manifest, indent=2), flush=True)
