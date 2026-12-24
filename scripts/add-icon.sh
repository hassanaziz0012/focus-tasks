#!/usr/bin/env bash
# Adds Material Symbols (Rounded, Apache-2.0) as vector drawables: res/drawable/ic_<name>.xml
# Usage: scripts/add-icon.sh home edit check_circle:fill
#   name        outlined icon -> ic_name
#   name:fill   filled icon   -> ic_name_fill
set -euo pipefail
out="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/app/src/main/res/drawable"
mkdir -p "$out"
for arg in "$@"; do
  name="${arg%%:*}"; style=default; suffix=""
  [[ "$arg" == *:fill ]] && { style=fill1; suffix=_fill; }
  file="$out/ic_$name$suffix.xml"
  [[ -f "$file" ]] && continue
  curl -fsS --retry 4 -o "$file.tmp" \
    "https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsrounded/$name/$style/24px.xml" \
    || { rm -f "$file.tmp"; echo "No such icon: $arg" >&2; exit 1; }
  # The tint attribute needs AppCompat; Compose and RemoteViews tint icons themselves.
  auto=""
  grep -q autoMirrored "$file.tmp" || case "$name" in *arrow_back*|*arrow_forward*|chevron_left|chevron_right|format_list*|send|undo|redo) auto=$'\n    android:autoMirrored="true"';; esac
  perl -0pe 's/\s*android:tint="[^"]*"/'"$auto"'/' "$file.tmp" > "$file"
  rm "$file.tmp"
done
