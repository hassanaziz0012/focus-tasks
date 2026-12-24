#!/usr/bin/env bash
# Prepare a release as a pull request. Merging that pull request publishes it
# (.github/workflows/release.yml). Nothing is pushed to master and no tag is pushed.
set -euo pipefail

BASE=master

usage() {
  cat <<'USAGE'
usage: scripts/release.sh patch|minor|major [--dry-run]
       scripts/release.sh --initial [--dry-run]

  patch|minor|major  bump version.properties, move CHANGELOG's Unreleased section
  --initial          first release only: release the current versionName as it is
  --dry-run          print the planned diff; change nothing
USAGE
}

die() { echo "release.sh: $*" >&2; exit 1; }

kind=""
dry_run=false
for arg in "$@"; do
  case "$arg" in
    patch | minor | major | --initial)
      [[ -z $kind ]] || die "give only one of patch, minor, major, --initial"
      kind=$arg
      ;;
    --dry-run) dry_run=true ;;
    -h | --help) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
  esac
done
[[ -n $kind ]] || { usage >&2; exit 2; }

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
cd "$script_dir/.."
[[ -f version.properties ]] || die "version.properties not found"
[[ -f CHANGELOG.md ]] || die "CHANGELOG.md not found"

prop() { sed -n "s/^$1=//p" version.properties | tr -d '\r' | head -n 1; }

if [[ -n $(git status --porcelain) ]]; then
  die "the working tree is not clean; commit or stash your changes first"
fi

# ls-remote is read-only, so it is safe in a dry run.
remote_master=$(git ls-remote origin "refs/heads/$BASE" | cut -f1)
[[ -n $remote_master ]] || die "cannot read origin/$BASE"
if [[ $(git rev-parse HEAD) != "$remote_master" ]]; then
  message="HEAD is not at origin/$BASE; run: git checkout $BASE && git pull --ff-only"
  if $dry_run; then
    echo "warning: $message (a real run would stop here)" >&2
  else
    die "$message"
  fi
fi
remote_tags=$(git ls-remote --tags origin)
tag_exists() { grep -qE "refs/tags/v${1//./\\.}(\^\{\})?$" <<<"$remote_tags"; }

current=$(prop versionName)
code=$(prop versionCode)
[[ $current =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]] || die "versionName must be x.y.z, got '$current'"
major=${BASH_REMATCH[1]} minor=${BASH_REMATCH[2]} patch=${BASH_REMATCH[3]}
[[ $code =~ ^[1-9][0-9]*$ ]] || die "versionCode must be a positive integer, got '$code'"

has_heading() { scripts/changelog-section.sh "$1" CHANGELOG.md >/dev/null; }

if [[ $kind == --initial ]]; then
  if grep -q 'refs/tags/v[0-9]' <<<"$remote_tags" || grep -qE '^## \[[0-9]' CHANGELOG.md; then
    die "a version has already been released; use patch, minor or major"
  fi
  version=$current
  new_code=$code
else
  if ! tag_exists "$current"; then
    if has_heading "$current"; then
      die "v$current is on $BASE but not published yet; run the Release workflow (workflow_dispatch) instead of bumping again"
    fi
    die "v$current was never released; use --initial for the first release"
  fi
  case $kind in
    major) version="$((major + 1)).0.0" ;;
    minor) version="$major.$((minor + 1)).0" ;;
    patch) version="$major.$minor.$((patch + 1))" ;;
  esac
  new_code=$((code + 1))
fi
tag="v$version"
branch="release/$tag"

! tag_exists "$version" || die "tag $tag already exists"
! has_heading "$version" || die "CHANGELOG.md already has a section for $version"

notes=$(scripts/changelog-section.sh Unreleased CHANGELOG.md) || die "CHANGELOG.md has no [Unreleased] section"
# Blank lines, sub-headings and comments do not count as content.
# shellcheck disable=SC2001
if ! sed -e 's/<!--.*-->//g' <<<"$notes" | grep -vE '^[[:space:]]*(#.*)?$' >/dev/null; then
  die "the Unreleased section of CHANGELOG.md is empty; nothing to release"
fi

tmp=$(mktemp -d)
start_ref=$(git symbolic-ref --quiet --short HEAD || git rev-parse HEAD)
switched=false
cleanup() {
  if $switched; then
    git checkout --quiet --force "$start_ref" || echo "release.sh: could not return to $start_ref" >&2
  fi
  rm -rf "$tmp"
}
trap cleanup EXIT

sed -e "s/^versionName=.*/versionName=$version/" -e "s/^versionCode=.*/versionCode=$new_code/" \
  version.properties >"$tmp/version.properties"
awk -v heading="## [$version] - ${RELEASE_DATE:-$(date -u +%F)}" '
  !done && index($0, "## [Unreleased]") == 1 { print "## [Unreleased]"; print ""; print heading; done = 1; next }
  { print }
' CHANGELOG.md >"$tmp/CHANGELOG.md"

# Repository slug from the remote URL (also works with a proxy URL in cloud sessions).
slug=${GITHUB_REPOSITORY:-$(git remote get-url origin | sed -e 's#/*$##' -e 's#\.git$##' | awk -F'[/:]' '{print $(NF-1) "/" $NF}')}
owner=${slug%%/*}

if $dry_run; then
  echo "Dry run: would release $tag (versionCode $new_code) from branch $branch with a pull request to $BASE on $slug."
  for f in version.properties CHANGELOG.md; do
    diff -u --label "a/$f" --label "b/$f" "$f" "$tmp/$f" || true
  done
  exit 0
fi

command -v gh >/dev/null || die "gh is required"

open_pr_url() { gh api "repos/$slug/pulls?head=$owner:$branch&base=$BASE&state=open" --jq '.[0].html_url // empty'; }

create_pr() {
  local url
  url=$(open_pr_url) || die "could not list pull requests; re-run this command to retry"
  if [[ -n $url ]]; then
    echo "Pull request already open: $url"
    return
  fi
  url=$(gh api --method POST "repos/$slug/pulls" \
    -f "title=Release $tag" -f "head=$branch" -f "base=$BASE" \
    -f "body=Release $tag (versionCode $new_code). Merging this publishes the release.

$notes" --jq .html_url) || die "branch $branch is pushed but the pull request failed; re-run this command to retry"
  echo "Opened $url"
}

remote_branch=$(git ls-remote origin "refs/heads/$branch" | cut -f1)
if [[ -n $remote_branch ]]; then
  git fetch --quiet origin "refs/heads/$branch"
  if [[ $(git rev-parse --quiet --verify "$remote_branch^" || true) != "$remote_master" ]]; then
    url=$(open_pr_url) || die "could not list pull requests"
    die "$branch already exists and is not based on the current $BASE${url:+ (open pull request: $url)}; merge it, or close it and delete the branch, then re-run"
  fi
  echo "Branch $branch is already pushed."
  create_pr
  exit 0
fi

# A local branch left by a failed push is rebuilt, unless it holds other work.
if git rev-parse --quiet --verify "refs/heads/$branch" >/dev/null; then
  if [[ $(git log -1 --format=%s "$branch") != "Release $tag" ]]; then
    die "local branch $branch has other commits; delete it first"
  fi
  git branch --quiet -D "$branch"
fi
git checkout --quiet -b "$branch"
switched=true
cp "$tmp/version.properties" version.properties
cp "$tmp/CHANGELOG.md" CHANGELOG.md
git add version.properties CHANGELOG.md
git commit --quiet -m "Release $tag"
git push --quiet -u origin "$branch"
create_pr
echo "Merge the pull request once CI passes; the Release workflow then publishes $tag."
