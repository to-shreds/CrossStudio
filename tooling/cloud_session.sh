#!/usr/bin/env bash
# Host checks for a Claude cloud session, where dl.google.com (the Android SDK) is blocked.
#
# tooling/check_host.sh is the controlling check and runs unchanged in GitHub Actions. A cloud
# session cannot run tooling/bootstrap.py, because it downloads the SDK. This script prepares the
# same pinned host inputs from hosts a session can reach, then runs the same host steps:
#   - Node 24.22.3 from nodejs.org (the version the workflows pin; the session image has Node 22,
#     which rejects --test-isolation).
#   - ecj, Javet and the Javet Linux runtime from Maven Central, checked against
#     tooling/dependency-lock.json.
#   - Android API 36 framework classes from Maven Central (Robolectric's android-all jar) as the
#     compile classpath for the model tests, in place of the SDK's android.jar. This is a host
#     compile and model-test aid only. It never builds an APK; APK builds, emulator tests and
#     signing stay in GitHub Actions.
#
# Usage: bash tooling/cloud_session.sh setup   (once per session)
#        bash tooling/cloud_session.sh check   (the host suite; about four minutes)
#        bash tooling/cloud_session.sh compile (compile the app and tests only; a few seconds)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
TOOLS="${CROSSSTUDIO_SESSION_TOOLS:-$HOME/.crossstudio-session-tools}"
NODE_VERSION=24.22.3
NODE_SHA256=4f2b175a6d53a5c617a80dba2676238a0688cef28c6da4eba35c7d844e66fcfb
ANDROID_ALL=16-robolectric-13921718-2
ANDROID_ALL_SHA256=ead18e465e8a4c2b93a59d7d7a68c1830f3cd8f1b6bcdfd96f45d658ba979ce3
export PATH="$TOOLS/node-v$NODE_VERSION-linux-x64/bin:$PATH"

setup() {
  mkdir -p "$TOOLS" .build-tools/platform/android-36 .build-tools/javet-android .build-tools/javet-host
  if [ ! -x "$TOOLS/node-v$NODE_VERSION-linux-x64/bin/node" ]; then
    curl -fsS -o "$TOOLS/node.tar.xz" "https://nodejs.org/dist/v$NODE_VERSION/node-v$NODE_VERSION-linux-x64.tar.xz"
    echo "$NODE_SHA256  $TOOLS/node.tar.xz" | sha256sum -c -
    tar -xf "$TOOLS/node.tar.xz" -C "$TOOLS"
  fi
  python3 - <<'PY'
import hashlib, json, urllib.request, zipfile
from pathlib import Path
lock = json.loads(Path('tooling/dependency-lock.json').read_text())
cache = Path('.build-tools')
for name in ['ecj-3.40.0.jar', 'javet-6.0.4.jar', 'javet-v8-linux-x86_64-6.0.4.jar', 'javet-v8-android-6.0.4.aar']:
    dest = cache / name
    if not dest.exists() or hashlib.sha256(dest.read_bytes()).hexdigest() != lock[name]['sha256']:
        print('Downloading ' + name, flush=True)
        dest.write_bytes(urllib.request.urlopen(lock[name]['url'], timeout=300).read())
    if hashlib.sha256(dest.read_bytes()).hexdigest() != lock[name]['sha256']:
        raise SystemExit('Pinned SHA-256 mismatch: ' + name)
with zipfile.ZipFile(cache / 'javet-v8-linux-x86_64-6.0.4.jar') as z:
    z.extractall(cache / 'javet-host')
(cache / 'javet-host/.extracted').touch()
with zipfile.ZipFile(cache / 'javet-v8-android-6.0.4.aar') as z:
    z.extract('classes.jar', cache / 'javet-android')
PY
  if [ ! -s "$TOOLS/android-all-$ANDROID_ALL.jar" ]; then
    curl -fsS -o "$TOOLS/android-all-$ANDROID_ALL.jar" "https://repo.maven.apache.org/maven2/org/robolectric/android-all/$ANDROID_ALL/android-all-$ANDROID_ALL.jar"
  fi
  echo "$ANDROID_ALL_SHA256  $TOOLS/android-all-$ANDROID_ALL.jar" | sha256sum -c -
  ln -sf "$TOOLS/android-all-$ANDROID_ALL.jar" .build-tools/platform/android-36/android.jar
  python3 tooling/setup_host.py
  echo "Session host tools ready."
}

compile() {
  python3 - <<'PY'
import os, subprocess, sys
from pathlib import Path
root = Path('.').resolve(); cache = root / '.build-tools'; out = root / 'build/model-regressions'
out.mkdir(parents=True, exist_ok=True)
cp = os.pathsep.join(map(str, [cache / 'json-20240303.jar', cache / 'platform/android-36/android.jar', cache / 'javet-android/classes.jar']))
sources = sorted((root / 'android/app/src/main/java/com/jon/crosswordstudio').glob('*.java')) + sorted((root / 'tests').glob('*.java'))
r = subprocess.run(['java', '-jar', str(cache / 'ecj-3.40.0.jar'), '-8', '-nowarn', '-encoding', 'UTF-8', '-classpath', cp, '-d', str(out), *map(str, sources)], text=True, capture_output=True)
text = '\n'.join(l for l in (r.stdout + r.stderr).splitlines() if not l.startswith('Picked up '))
print(text[-8000:] if r.returncode else 'Compiled %d sources.' % len(sources))
sys.exit(r.returncode)
PY
}

check() {
  mkdir -p build/checks/classes
  node engine/build.mjs
  node --test --test-isolation=none --test-reporter=tap engine/tests/*.test.mjs | tee build/checks/engine.tap
  python3 tests/run_java.py | tee build/checks/models.txt
  bash tooling/check_local_construction.sh | tee build/checks/local-construction.txt
  python3 tests/submission/run.py | tee build/checks/exports.txt
  local javet=.build-tools/javet-6.0.4.jar
  java -jar .build-tools/ecj-3.40.0.jar -8 -nowarn -encoding UTF-8 -cp "$javet" -d build/checks/classes tooling/V8{Smoke,EngineSmoke,ProductionCancellationTest,ThemeCancellationTest,AdvancedSmoke,RepairSmoke}.java
  for harness in V8Smoke V8EngineSmoke V8ProductionCancellationTest V8ThemeCancellationTest V8AdvancedSmoke V8RepairSmoke; do
    java -cp "build/checks/classes:$javet:.build-tools/javet-v8-linux-x86_64-6.0.4.jar" "$harness" | tee "build/checks/$harness.txt"
  done
  CROSSWORD_BENCHMARK_DIR="$PWD/build/checks" node engine/phase2-benchmark.mjs
  CROSSWORD_BENCHMARK_DIR="$PWD/build/checks" node engine/tools/standard-benchmark.mjs
  CROSSWORD_BENCHMARK_DIR="$PWD/build/checks" node engine/tools/verify-phase2.mjs
  python3 tooling/fill_baseline.py traces tests/evidence/0.4.0/baseline/standard-0.3.0-summary.json --out build/checks/standard-traces.json
  echo "Session host checks passed."
}

case "${1:-check}" in
  setup) setup ;;
  compile) compile ;;
  check) check ;;
  *) echo "Usage: $0 setup|compile|check" >&2; exit 2 ;;
esac
