#!/usr/bin/env python3
"""Run host exporter tests. Install pinned puzpy in the ignored tool cache first."""
from pathlib import Path
import subprocess
import sys
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/export-host-tests'
OUT.mkdir(parents=True, exist_ok=True)
production = ROOT / 'android/app/src/main/java/com/jon/crosswordstudio'
json_jar = ROOT / '.build-tools/json-20240303.jar'
sources = [production / name for name in ('SubmissionData.java', 'PuzFormat.java', 'SubmissionProfiles.java', 'NytSubmission.java', 'PublisherRules.java')]
subprocess.run(['java', '-jar', str(ROOT / '.build-tools/ecj-3.40.0.jar'), '-17', '-nowarn', '-encoding', 'UTF-8', '-classpath', str(json_jar), '-d', str(OUT), *map(str,sources), str(ROOT / 'tests/SubmissionExportTest.java')], cwd=ROOT, check=True)
command = ['java', '-cp', str(OUT) + ':' + str(json_jar), 'com.jon.crosswordstudio.SubmissionExportTest', str(ROOT)]
subprocess.run(command, cwd=ROOT, check=True)
subprocess.run([sys.executable, str(ROOT / 'tests/submission/verify_puz.py')], cwd=ROOT, check=True)
subprocess.run(command + ['independent'], cwd=ROOT, check=True)
