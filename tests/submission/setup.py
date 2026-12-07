#!/usr/bin/env python3
"""Install only the independently pinned PUZ validation dependency into the tool cache."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import urllib.request
ROOT = Path(__file__).resolve().parents[2]
lock = json.loads((ROOT / 'tests/submission/dependencies.json').read_text())['puzpy']
cache = ROOT / '.build-tools/puz-validation-wheel'
cache.mkdir(parents=True, exist_ok=True)
wheel = cache / lock['url'].rsplit('/', 1)[-1]
if not wheel.exists() or hashlib.sha256(wheel.read_bytes()).hexdigest() != lock['sha256']:
    with urllib.request.urlopen(lock['url'], timeout=60) as response:
        data = response.read(5_000_001)
    if len(data) > 5_000_000 or hashlib.sha256(data).hexdigest() != lock['sha256']:
        raise RuntimeError('Pinned puzpy wheel checksum mismatch')
    wheel.write_bytes(data)
subprocess.run([sys.executable, '-m', 'pip', 'install', '--no-deps', '--upgrade', '--target', str(ROOT / '.build-tools/puz-validation'), str(wheel)], check=True)
