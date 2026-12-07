#!/usr/bin/env bash
set -euo pipefail
CROSSWORD_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$CROSSWORD_ROOT"
node engine/build.mjs
python3 tooling/prepare_assets.py
exec ./android/build.sh "$@"
