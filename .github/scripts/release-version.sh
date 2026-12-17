#!/usr/bin/env bash
# Next SemVer version of the whole system, from the Conventional Commits since the last tag.
#
#   .github/scripts/release-version.sh
#
# Prints <major>.<minor>.<patch>. The released versions are the git tags v<version> on main. The
# first one is 1.0.0. After that, a breaking change ("type!:" or a "BREAKING CHANGE:" footer) raises
# the major, "feat" the minor and anything else the patch. A commit that already has a tag keeps its
# version, so running the release twice gives the same answer. Needs the full history and the tags
# (fetch-depth: 0).
set -euo pipefail

tagged=$(git tag --points-at HEAD --list 'v[0-9]*' --sort=-v:refname | sed -n 1p)
if [ -n "$tagged" ]; then
  echo "${tagged#v}"
  exit 0
fi

last=$(git tag --list 'v[0-9]*' --merged HEAD --sort=-v:refname | sed -n 1p)
if [ -z "$last" ]; then
  echo "1.0.0"
  exit 0
fi

IFS=. read -r major minor patch <<<"${last#v}"
subjects=$(git log --no-merges --format=%s "$last..HEAD")
messages=$(git log --no-merges --format=%B "$last..HEAD")

if grep -Eq '^[a-z]+(\([^)]*\))?!:' <<<"$subjects" || grep -Eq '^BREAKING[ -]CHANGE:' <<<"$messages"; then
  echo "$((major + 1)).0.0"
elif grep -Eq '^feat(\([^)]*\))?:' <<<"$subjects"; then
  echo "${major}.$((minor + 1)).0"
else
  echo "${major}.${minor}.$((patch + 1))"
fi
