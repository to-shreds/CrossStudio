#!/usr/bin/env bash
# Render the app's screens on the host JVM and write PNG and text files under build/ui-shots/.
# Development tool only (see tooling/ui_host/README.md). Run after: bash tooling/cloud_session.sh setup
#
# Usage: bash tooling/ui_shots.sh [--root <checkout>] [--list] [--all-devices] [scenario[@device] ...]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOOLS="${CROSSSTUDIO_SESSION_TOOLS:-$HOME/.crossstudio-session-tools}"
NODE_VERSION=24.22.3
if [ -x "$TOOLS/node-v$NODE_VERSION-linux-x64/bin/node" ]; then
  export PATH="$TOOLS/node-v$NODE_VERSION-linux-x64/bin:$PATH"
fi
exec python3 "$ROOT/tooling/ui_host/run.py" "$@"
