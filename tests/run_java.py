#!/usr/bin/env python3
"""Run the model, persistence, clue/AI-contract and history suites with pinned tools."""
from pathlib import Path
import json
import os
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
subprocess.run([sys.executable, str(ROOT / 'tests/fixtures/autoclue-1.1.2/generate.py')], check=True)
CACHE = ROOT / '.build-tools'
OUT = ROOT / 'build/model-regressions'
OUT.mkdir(parents=True, exist_ok=True)
tests = ['PuzzleTest', 'ProjectFormatTest', 'Phase2RoundTripTest', 'AuthoringUndoTest', 'ClueAiTest', 'HistoryTest', 'RatingsTest', 'RepairTest', 'LockModelTest', 'FillFlowTest', 'FillSettingsTest', 'PolicyTextTest', 'PolicyReportTest', 'QualityOverviewTest', 'LiveRepeatsTest', 'ReferenceLookupTest', 'ClueAppearanceTest', 'AppearanceTest', 'LayoutAuditTest', 'MenuTest', 'ButtonLayoutsTest', 'AutoclueTest', 'ProjectBackupTest', 'RequiredWordsTest', 'OnePointZeroTest', 'StudioShellTest']
classpath = os.pathsep.join(map(str, [CACHE / 'json-20240303.jar', CACHE / 'platform/android-36/android.jar', CACHE / 'javet-android/classes.jar']))
sources = sorted((ROOT / 'android/app/src/main/java/com/jon/crosswordstudio').glob('*.java'))
sources += [ROOT / 'tests' / (name + '.java') for name in tests]
compiled = subprocess.run(['java', '-jar', str(CACHE / 'ecj-3.40.0.jar'), '-8', '-nowarn', '-encoding', 'UTF-8', '-classpath', classpath, '-d', str(OUT), *map(str, sources)], cwd=ROOT, text=True, capture_output=True)
if compiled.returncode:
    (OUT / 'compile-failure.txt').write_text(compiled.stdout + compiled.stderr)
    print((compiled.stdout + compiled.stderr)[-6000:])
    raise SystemExit(compiled.returncode)
results = []
for name in tests:
    result = subprocess.run(['java', '-cp', str(OUT) + os.pathsep + classpath, 'com.jon.crosswordstudio.' + name, str(ROOT)], cwd=ROOT, text=True, capture_output=True)
    print(result.stdout, end='')
    if result.stderr:
        print(result.stderr, end='')
    if result.returncode:
        raise SystemExit(result.returncode)
    results.append({'suite': name, 'status': 'PASS', 'output': result.stdout.strip()})
evidence = ROOT / 'build/checks/model-validation.json'
evidence.parent.mkdir(parents=True, exist_ok=True)
evidence.write_text(json.dumps({'runtime': 'Host JVM with Android API stubs; no UI or native device claim', 'suites': results}, indent=2) + '\n')
