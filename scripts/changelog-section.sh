#!/usr/bin/env bash
# Print the body of one CHANGELOG.md section, without its "## [..]" heading.
# Usage: changelog-section.sh <version|Unreleased> [file]
# Exit status 1 if the heading does not exist.
set -euo pipefail

[[ $# -ge 1 ]] || { echo "usage: $0 <version|Unreleased> [file]" >&2; exit 2; }

awk -v want="## [$1]" '
  { sub(/\r$/, "") }
  inside && (/^## / || /^\[[^]]+\]:[ \t]/) { inside = 0 }
  !found && index($0, want) == 1 { inside = 1; found = 1; next }
  inside { if ($0 ~ /^[ \t]*$/) { if (started) blank++; next }
           while (blank > 0) { print ""; blank-- }
           started = 1; print }
  END { exit !found }
' "${2:-CHANGELOG.md}"
