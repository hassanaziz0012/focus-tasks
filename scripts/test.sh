#!/usr/bin/env bash
# Runs the unit and Robolectric tests. Usage: scripts/test.sh [--tests '*TaskRepositoryTest']
set -euo pipefail
exec "$(dirname "${BASH_SOURCE[0]}")/gw" :app:testDebugUnitTest "$@"
