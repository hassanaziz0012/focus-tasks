#!/usr/bin/env bash
# Renders the screenshot tests to build/screenshots/<name>_<variant>.png (no emulator needed).
# Usage: scripts/screenshot.sh                       all screenshots
#        scripts/screenshot.sh '*TasksScreenTest'    only matching tests
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
args=()
[[ $# -gt 0 ]] && args=(--tests "$1")
"$root/scripts/gw" :app:recordRoborazziDebug "${args[@]}"
echo "Screenshots in $root/build/screenshots:"
ls "$root/build/screenshots"
