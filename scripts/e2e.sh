#!/usr/bin/env bash
# Runs the end-to-end tests on the connected emulator or device and collects logcat and failure screenshots
# into build/e2e/. Usage: scripts/e2e.sh [extra Gradle arguments]
set -uo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
out="$root/build/e2e"
shots=/data/local/tmp/e2e-screens
mkdir -p "$out"

adb shell "rm -rf $shots; mkdir -p $shots"
adb logcat -c
adb logcat >"$out/logcat.txt" &
logcat=$!

"$root/scripts/gw" :app:connectedDebugAndroidTest "$@"
status=$?

kill "$logcat" 2>/dev/null
adb pull "$shots" "$out/screenshots" >/dev/null 2>&1
exit "$status"
