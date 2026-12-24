#!/usr/bin/env bash
# Runs the end-to-end tests on the connected emulator or device and collects logcat and failure screenshots
# into build/e2e/. Usage: scripts/e2e.sh [extra Gradle arguments]
set -uo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
out="$root/build/e2e"
shots=/data/local/tmp/e2e-screens
mkdir -p "$out"

adb shell "rm -rf $shots; mkdir -p $shots"
# On a slow emulator the launcher or Play services can stop responding, and that dialog covers the app.
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb logcat >"$out/logcat.txt" &
logcat=$!

"$root/scripts/gw" :app:connectedDebugAndroidTest "$@"
status=$?

kill "$logcat" 2>/dev/null
# Gradle's log only links to a report, so name the failures here.
python3 -I - "$root/app/build/outputs/androidTest-results/connected" <<'EOF'
import glob, sys
import xml.etree.ElementTree as ET
for path in glob.glob(sys.argv[1] + "/**/TEST-*.xml", recursive=True):
    for case in ET.parse(path).iter("testcase"):
        failure = case.find("failure")
        name = f'{case.get("classname").split(".")[-1]}.{case.get("name")}'
        print(f'{"passed" if failure is None else "FAILED"} {name} ({case.get("time")} s)')
        if failure is not None:
            print("    " + "\n    ".join((failure.text or "").splitlines()[:12]))
EOF
adb pull "$shots" "$out/screenshots" >/dev/null 2>&1
exit "$status"
