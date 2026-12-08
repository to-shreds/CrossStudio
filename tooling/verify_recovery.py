"""Rebuild the archived 0.2.0 source in isolation and compare its published identity."""
import hashlib
import io
import json
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
REV = "89359af4a8f7152169f77af0280dc031672d2a80"
DIGEST = "988dd13044836f82dfe991332796b595cbd959ae4a0ed2d5006d84cc1d2b68d4"
with tempfile.TemporaryDirectory() as directory:
    path = Path(directory)
    source = subprocess.check_output(["git", "archive", REV], cwd=ROOT)
    with tarfile.open(fileobj=io.BytesIO(source)) as archive:
        archive.extractall(path, filter="data")
    report = json.loads(subprocess.check_output(
        [sys.executable, str(path / "tooling/package_source.py")], cwd=path))
    with zipfile.ZipFile(report["archive"]) as rebuilt:
        recorded = (path / "recovery/0.2.0/SOURCE-MANIFEST.json").read_bytes()
        if rebuilt.read("Crossword-Studio-0.2.0/SOURCE-MANIFEST.json") != recorded:
            raise ValueError("Recovered and packaged manifest differ")
    if not report["verified"] or report["sha256"] != DIGEST or report["files"] != 261:
        raise ValueError("Original source archive differs from recovery record")
    print(json.dumps({"commit": REV, "files": report["files"], "bytes": report["bytes"],
                      "sha256": report["sha256"], "manifestSha256": hashlib.sha256(recorded).hexdigest()}))
