#!/usr/bin/env bash
# Runs lint and builds the debug and release APKs. The release APK is signed only when the SIGNING_*
# variables are set (see app/build.gradle.kts). Usage: scripts/build.sh [extra Gradle arguments]
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
"$root/scripts/gw" :app:lintDebug :app:assembleDebug :app:assembleRelease "$@"
echo "APKs:"
find "$root/app/build/outputs/apk" -name '*.apk' -exec ls -lh {} + | awk '{print "  " $5 "  " $9}'
