#!/usr/bin/env bash
# Exercises release.sh and release-plan.sh on throwaway git repos with a stubbed gh.
# shellcheck disable=SC2015
set -uo pipefail

scripts=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
failures=0

export GIT_CONFIG_GLOBAL="$root/gitconfig" GIT_CONFIG_NOSYSTEM=1
git config --global user.name test
git config --global user.email test@example.invalid
git config --global init.defaultBranch master

mkdir "$root/bin"
cat >"$root/bin/gh" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$GH_LOG"
[[ -z ${GH_FAIL:-} ]] || exit 1
case "$*" in
  *"--method POST"*/pulls*) echo "https://example.invalid/pr/1" ;;
  *"/releases?"*) printf '%s' "${GH_RELEASES:-}" ;;
  *"/pulls?"*) printf '%s' "${GH_OPEN_PR:-}" ;;
esac
STUB
chmod +x "$root/bin/gh"
export PATH="$root/bin:$PATH" RELEASE_DATE=2030-01-02 GITHUB_REPOSITORY=owner/repo

pass() { echo "ok   - $1"; }
fail() { echo "FAIL - $1"; failures=$((failures + 1)); }
check() { local name=$1; shift; if "$@" >/dev/null 2>&1; then pass "$name"; else fail "$name"; fi; }
refute() { local name=$1; shift; if "$@" >/dev/null 2>&1; then fail "$name"; else pass "$name"; fi; }
has() { grep -qF -- "$2" "$1"; }

# setup <name> <version> <code> <unreleased body> [released-version]
setup() {
  local dir="$root/$1"
  git init -q --bare "$dir/origin.git"
  git clone -q "$dir/origin.git" "$dir/work" 2>/dev/null
  cd "$dir/work" || exit 1
  mkdir -p scripts
  cp "$scripts"/{release.sh,release-plan.sh,changelog-section.sh} scripts/
  printf '# version\nversionName=%s\nversionCode=%s\n' "$2" "$3" >version.properties
  {
    printf '# Changelog\n\n## [Unreleased]\n\n%s\n' "$4"
    [[ -z ${5:-} ]] || printf '\n## [%s] - 2029-01-01\n\n- old\n' "$5"
  } >CHANGELOG.md
  git add -A && git commit -qm init && git push -q origin master
  [[ -z ${5:-} ]] || { git tag "v$5" && git push -q origin "v$5"; }
  export GH_LOG="$dir/gh.log"
  : >"$GH_LOG"
}
remote_file() { git -C "$PWD/../origin.git" show "$1:$2"; }
snapshot() { git status --porcelain; git for-each-ref; git -C ../origin.git for-each-ref; cat version.properties CHANGELOG.md; }

body=$'### Fixed\n\n- a bug'
for spec in patch:1.2.4 minor:1.3.0 major:2.0.0; do
  kind=${spec%:*} want=${spec#*:}
  setup "$kind" 1.2.3 7 "$body" 1.2.3
  before=$(git rev-parse origin/master)
  check "$kind runs" scripts/release.sh "$kind"
  check "$kind versionName" grep -qx "versionName=$want" <(remote_file "release/v$want" version.properties)
  check "$kind versionCode" grep -qx "versionCode=8" <(remote_file "release/v$want" version.properties)
  check "$kind changelog heading" grep -qxF "## [$want] - 2030-01-02" <(remote_file "release/v$want" CHANGELOG.md)
  check "$kind notes moved" test "$("$scripts/changelog-section.sh" "$want" <(remote_file "release/v$want" CHANGELOG.md))" = "$body"
  check "$kind Unreleased emptied" test -z "$("$scripts/changelog-section.sh" Unreleased <(remote_file "release/v$want" CHANGELOG.md))"
  check "$kind master untouched" test "$(git -C ../origin.git rev-parse master)" = "$before"
  check "$kind no tag pushed" test -z "$(git -C ../origin.git tag -l "v$want")"
  check "$kind back on master" test "$(git branch --show-current)" = master
  check "$kind opened PR" has "$GH_LOG" "--method POST repos/owner/repo/pulls"
done

# Re-run with the PR already open, and after a failed PR creation.
export GH_OPEN_PR=https://example.invalid/pr/1
: >"$GH_LOG"
check "re-run succeeds" scripts/release.sh major
refute "re-run opens no second PR" has "$GH_LOG" "--method POST"
unset GH_OPEN_PR
setup retry 1.2.3 7 "$body" 1.2.3
GH_FAIL=1 scripts/release.sh patch >/dev/null 2>&1 && fail "PR failure is reported" || pass "PR failure is reported"
check "retry opens the PR" scripts/release.sh patch
check "retry PR logged" has "$GH_LOG" "--method POST"

setup dry 1.2.3 7 "$body" 1.2.3
before=$(snapshot)
out=$(scripts/release.sh minor --dry-run 2>&1)
check "dry-run exit status" test $? -eq 0
check "dry-run prints diff" grep -qF "+versionName=1.3.0" <<<"$out"
check "dry-run changes nothing" test "$(snapshot)" = "$before"
check "dry-run never calls gh" test ! -s "$GH_LOG"

setup empty 1.2.3 7 $'### Added\n\n<!-- nothing yet -->' 1.2.3
refute "empty changelog refused" scripts/release.sh patch
refute "empty changelog refused in dry-run" scripts/release.sh patch --dry-run
check "empty changelog leaves no branch" test -z "$(git -C ../origin.git branch --list 'release/*')"

setup dirty 1.2.3 7 "$body" 1.2.3
echo x >untracked
refute "dirty tree refused" scripts/release.sh patch

setup behind 1.2.3 7 "$body" 1.2.3
git commit -qm local --allow-empty
refute "HEAD not at origin/master refused" scripts/release.sh patch

setup initial 0.1.0 1 "$body"
refute "patch before the first release refused" scripts/release.sh patch
check "initial runs" scripts/release.sh --initial
check "initial keeps version" grep -qx "versionName=0.1.0" <(remote_file release/v0.1.0 version.properties)
check "initial keeps code" grep -qx "versionCode=1" <(remote_file release/v0.1.0 version.properties)
check "initial changelog heading" grep -qxF "## [0.1.0] - 2030-01-02" <(remote_file release/v0.1.0 CHANGELOG.md)
git merge -q --ff-only release/v0.1.0 && git push -q origin master
refute "second initial refused" scripts/release.sh --initial
refute "bump refused while unpublished" scripts/release.sh patch

# release-plan.sh
plan() { # plan <event> <ref>
  : >"$root/out"
  GITHUB_EVENT_NAME=$1 GITHUB_REF=$2 GITHUB_OUTPUT="$root/out" scripts/release-plan.sh
}
check "plan: merged release" plan push refs/heads/master
check "plan: releases" has "$root/out" "release=true"
export GH_RELEASES="v0.1.0 true"
check "plan: draft is retried" plan push refs/heads/master
check "plan: draft releases" has "$root/out" "release=true"
export GH_RELEASES="v0.1.0 false"
check "plan: published" plan push refs/tags/v0.1.0
check "plan: no double publish" has "$root/out" "release=false"
unset GH_RELEASES
GH_FAIL=1 plan push refs/heads/master >/dev/null 2>&1 && fail "plan: API error aborts" || pass "plan: API error aborts"
refute "plan: wrong tag" plan push refs/tags/v9.9.9
refute "plan: other branch" plan workflow_dispatch refs/heads/feature
git tag v0.1.0
tagged=$(git rev-parse HEAD)
git commit -qm later --allow-empty
check "plan: existing tag" plan workflow_dispatch refs/heads/master
check "plan: builds the tagged commit" test "$(git rev-parse HEAD)" = "$tagged"

setup unprepared 0.1.0 1 "$body"
check "plan: unprepared push" plan push refs/heads/master
check "plan: unprepared skips" has "$root/out" "release=false"
refute "plan: unprepared dispatch fails" plan workflow_dispatch refs/heads/master

echo
((failures == 0)) && echo "All tests passed." || { echo "$failures test(s) failed."; exit 1; }
