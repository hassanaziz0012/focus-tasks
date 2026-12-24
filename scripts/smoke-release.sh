#!/usr/bin/env bash
# Installs a release APK on the connected emulator, opens it and fails if it crashes. Catches R8 mistakes,
# which the tests (all on debug builds) cannot. Usage: scripts/smoke-release.sh path/to.apk
set -euo pipefail
[[ $# -eq 1 ]] || { echo "usage: $0 <apk>" >&2; exit 2; }
package=io.github.hassanaziz0012.focustasks
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
log="$root/build/e2e/smoke-logcat.txt"
mkdir -p "$(dirname "$log")"

adb shell settings put global hide_error_dialogs 1
timeout 180 adb install -r "$1"
adb logcat -c
timeout 60 adb shell am start -W -n "$package/app.focustasks.core.MainActivity"
# Give startup work (database, settings, the update check) time to fail.
sleep 20
adb logcat -d >"$log"
crash="$(grep -A3 "FATAL EXCEPTION" "$log" || true)"
if ! adb shell pidof "$package" >/dev/null || grep -q "$package" <<<"$crash"; then
  grep -A40 "FATAL EXCEPTION" "$log" || tail -n 100 "$log"
  echo "The release build crashed." >&2
  exit 1
fi
echo "The release build starts."
