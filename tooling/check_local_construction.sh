#!/usr/bin/env bash
# Real V8 run with the application requests, UI model and independent known completions.
set -euo pipefail
cd "$(dirname "$0")/.."
cp="build/model-regressions:.build-tools/json-20240303.jar:.build-tools/javet-6.0.4.jar"
java -jar .build-tools/ecj-3.40.0.jar -8 -nowarn -encoding UTF-8 -cp "$cp" -d build/model-regressions tests/LocalConstructionCheck.java
java -cp "$cp:.build-tools/javet-v8-linux-x86_64-6.0.4.jar" com.jon.crosswordstudio.LocalConstructionCheck
