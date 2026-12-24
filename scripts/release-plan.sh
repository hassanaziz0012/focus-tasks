#!/usr/bin/env bash
# Used by release.yml: decide whether the checked-out commit needs publishing.
# A version is published only if CHANGELOG.md has its "## [x.y.z]" section and no
# published release exists for it. Writes release/version/code/tag to $GITHUB_OUTPUT.
# If the tag already exists, checks it out so the APK matches the tag.
# Env: GITHUB_REPOSITORY, GITHUB_EVENT_NAME, GITHUB_REF, GH_TOKEN.
set -euo pipefail

die() { echo "::error::$*" >&2; exit 1; }
out() { echo "$1" >>"${GITHUB_OUTPUT:-/dev/stdout}"; }
skip() { echo "::notice::$*"; out "release=false"; exit 0; }
prop() { sed -n "s/^$1=//p" version.properties | tr -d '\r' | head -n 1; }

read_version() {
  [[ -f version.properties ]] || skip "no version.properties; nothing to release"
  version=$(prop versionName)
  code=$(prop versionCode)
  [[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "versionName must be x.y.z"
  [[ $code =~ ^[1-9][0-9]*$ ]] || die "versionCode must be a positive integer"
  tag="v$version"
}
read_version

case $GITHUB_REF in
  refs/heads/master) ;;
  refs/tags/v*) [[ $GITHUB_REF == "refs/tags/$tag" ]] || die "pushed tag does not match versionName $version" ;;
  *) die "releases run only from master or a v* tag" ;;
esac

# Listing includes drafts; an API failure must abort, not look like "no release".
releases=$(gh api --paginate "repos/$GITHUB_REPOSITORY/releases?per_page=100" --jq '.[] | "\(.tag_name) \(.draft)"')
if grep -qxF "$tag false" <<<"$releases"; then
  skip "$tag is already published"
fi

if git rev-parse --quiet --verify "refs/tags/$tag^{commit}" >/dev/null &&
  [[ $(git rev-parse "refs/tags/$tag^{commit}") != $(git rev-parse HEAD) ]]; then
  git checkout --quiet --detach "refs/tags/$tag"
  wanted=$version
  read_version
  [[ $version == "$wanted" ]] || die "tag v$wanted contains version $version"
fi

if ! scripts/changelog-section.sh "$version" CHANGELOG.md >/dev/null; then
  if [[ $GITHUB_EVENT_NAME == push && $GITHUB_REF == refs/heads/master ]]; then
    skip "CHANGELOG.md has no section for $version yet; not releasing"
  fi
  die "CHANGELOG.md has no section for $version"
fi

out "release=true"
out "version=$version"
out "code=$code"
out "tag=$tag"
