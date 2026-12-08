"""Install the checksum-pinned host-only JSON dependency and independent PUZ parser."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
record = json.loads((ROOT / "tests/dependencies.json").read_text())["json-java"]
jar = ROOT / ".build-tools" / ("json-" + record["version"] + ".jar")
jar.parent.mkdir(exist_ok=True)
if not jar.exists() or hashlib.sha256(jar.read_bytes()).hexdigest() != record["sha256"]:
    with urllib.request.urlopen(record["url"], timeout=60) as response:
        data = response.read()
    if hashlib.sha256(data).hexdigest() != record["sha256"]:
        raise ValueError("Host JSON checksum mismatch")
    jar.write_bytes(data)
subprocess.run([sys.executable, ROOT / "tests/submission/setup.py"], check=True)
