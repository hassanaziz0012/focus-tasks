#!/usr/bin/env bash
# Installs the Android SDK packages this project needs. Safe to run again; skips what is there.
# Usage: scripts/setup-sdk.sh   (installs to $ANDROID_HOME, or /opt/android-sdk for root, or ~/Android/Sdk)
set -euo pipefail

packages=("platform-tools" "platforms;android-37.1" "build-tools;37.0.0")
tools_url="https://dl.google.com/android/repository/commandlinetools-linux-14742923_latest.zip"

if [[ -z "${ANDROID_HOME:-}" ]]; then
  if [[ $EUID -eq 0 ]]; then ANDROID_HOME=/opt/android-sdk; else ANDROID_HOME="$HOME/Android/Sdk"; fi
fi
export ANDROID_HOME
mkdir -p "$ANDROID_HOME"

sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$sdkmanager" ]]; then
  echo "Downloading Android command-line tools..."
  tmp="$(mktemp -d "${HOME}/.sdk-setup.XXXX")"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL --retry 5 --retry-all-errors -o "$tmp/tools.zip" "$tools_url"
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  mv "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi

missing=()
for package in "${packages[@]}"; do
  [[ -d "$ANDROID_HOME/${package//;//}" ]] || missing+=("$package")
done

if [[ ${#missing[@]} -gt 0 ]]; then
  echo "Installing: ${missing[*]}"
  (yes || true) | "$sdkmanager" --licenses >/dev/null
  "$sdkmanager" --install "${missing[@]}"
fi

for package in "${packages[@]}"; do
  [[ -d "$ANDROID_HOME/${package//;//}" ]] || { echo "Not installed: $package" >&2; exit 1; }
done
echo "Android SDK ready in $ANDROID_HOME"
