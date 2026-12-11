#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/checks/classes
python3 tooling/bootstrap.py
python3 tooling/setup_host.py
node engine/build.mjs
node --test --test-isolation=none --test-reporter=tap engine/tests/*.test.mjs | tee build/checks/engine.tap
python3 tests/run_java.py | tee build/checks/models.txt
bash tooling/check_local_construction.sh | tee build/checks/local-construction.txt
python3 tests/submission/run.py | tee build/checks/exports.txt
javet=.build-tools/javet-6.0.4.jar
java -jar .build-tools/ecj-3.40.0.jar -8 -nowarn -encoding UTF-8 -cp "$javet" -d build/checks/classes tooling/V8{Smoke,EngineSmoke,ProductionCancellationTest,ThemeCancellationTest,AdvancedSmoke,RepairSmoke}.java
for harness in V8Smoke V8EngineSmoke V8ProductionCancellationTest V8ThemeCancellationTest V8AdvancedSmoke V8RepairSmoke; do
  java -cp "build/checks/classes:$javet:.build-tools/javet-v8-linux-x86_64-6.0.4.jar" "$harness" | tee "build/checks/$harness.txt"
done
# Complete Puzzle background runner and checkpoint store (the classes the Android service uses) in real
# Javet V8 with CrossWeb's pinned runtime (shared/crossweb) and a local stand-in clue source.
python3 tooling/check_crossweb_pin.py | tee build/checks/crossweb-pin.txt
mkdir -p build/checks/complete-job
stubs=.build-tools/json-20240303.jar:.build-tools/platform/android-36/android.jar
java -jar .build-tools/ecj-3.40.0.jar -8 -nowarn -encoding UTF-8 -cp "$javet:$stubs" -d build/checks/complete-job \
  android/app/src/main/java/com/jon/crosswordstudio/*.java tests/CompleteJobHostTest.java
java -cp "build/checks/complete-job:$javet:.build-tools/javet-v8-linux-x86_64-6.0.4.jar:$stubs" \
  com.jon.crosswordstudio.CompleteJobHostTest . | tee build/checks/complete-job.txt
CROSSWORD_BENCHMARK_DIR="$PWD/build/checks" node engine/phase2-benchmark.mjs
CROSSWORD_BENCHMARK_DIR="$PWD/build/checks" node engine/tools/standard-benchmark.mjs
CROSSWORD_BENCHMARK_DIR="$PWD/build/checks" node engine/tools/verify-phase2.mjs
# Standard fill must reproduce the frozen 0.3.0 traces exactly (deterministic virtual clock).
python3 tooling/fill_baseline.py traces tests/evidence/0.4.0/baseline/standard-0.3.0-summary.json --out build/checks/standard-traces.json
