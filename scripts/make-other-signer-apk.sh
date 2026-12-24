#!/usr/bin/env bash
# Rebuilds app/src/androidTest/assets/other-signer-apk.bin: an empty APK with the debug package name and a huge
# version code, signed with a key that is thrown away. The updater test expects it to be refused.
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
sdk="${ANDROID_HOME:-/opt/android-sdk}"
tools="$sdk/build-tools/37.0.0"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

cat >"$tmp/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="io.github.hassanaziz0012.focustasks.debug" android:versionCode="1000000" android:versionName="99.0.0">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36" />
    <application android:hasCode="false" />
</manifest>
XML
"$tools/aapt2" link -o "$tmp/unsigned.apk" --manifest "$tmp/AndroidManifest.xml" -I "$sdk/platforms/android-36/android.jar"
keytool -genkeypair -keystore "$tmp/key.p12" -storetype PKCS12 -storepass throwaway -alias key \
  -keyalg RSA -keysize 2048 -validity 36500 -dname "CN=Not the app signer" >/dev/null 2>&1
"$tools/apksigner" sign --ks "$tmp/key.p12" --ks-pass pass:throwaway --v4-signing-enabled false \
  --out "$root/app/src/androidTest/assets/other-signer-apk.bin" "$tmp/unsigned.apk"
