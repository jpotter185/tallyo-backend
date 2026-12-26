#!/usr/bin/env bash
# Fails when a branch changes a file listed in .github/auto-fix/protected-paths.txt.
#   check-protected-paths.sh BASE HEAD    compares HEAD with where it left BASE, like a PR's "Files changed"
# BASE and HEAD are full refs (refs/...) or commit ids. Short names are refused: a pushed tag called `origin/main`
# would win over the branch.
# Exit 0: nothing protected changed. 1: prints the protected changes, one per line. 2: the check could not run.
# Run it from a checkout of main, never of the branch being checked: that branch could have changed this script.
set -uo pipefail
if [ "$#" -ne 2 ]; then echo "usage: $0 BASE HEAD" >&2; exit 2; fi
for rev in "$1" "$2"; do
  [[ $rev == refs/* || $rev =~ ^[0-9a-f]{40}$ ]] || { echo "not a full ref or commit id: $rev" >&2; exit 2; }
done
list="$(dirname "${BASH_SOURCE[0]}")/../auto-fix/protected-paths.txt"
changes=$(mktemp) || exit 2
trap 'rm -f "$changes"' EXIT

rules=()
while IFS= read -r line; do
  case "$line" in ''|'#'*) ;; *) rules+=("$line") ;; esac
done <"$list"
if [ "${#rules[@]}" -eq 0 ]; then echo "no rules in $list" >&2; exit 2; fi

# After criss-cross merges there are several starting points, and comparing with one could hide a change.
bases=$(git merge-base --all "$1" "$2") || exit 2
[ "$(wc -l <<<"$bases")" -eq 1 ] || { echo "more than one merge base" >&2; exit 2; }

# --no-renames: a renamed file shows as a deletion plus an addition, so moving a protected file away counts too.
git -c core.quotePath=false diff --no-renames --no-ext-diff --name-status -z "$bases" "$2" -- >"$changes" || exit 2

shopt -s nocasematch
found=0
while IFS= read -r -d '' status && IFS= read -r -d '' path; do
  for rule in "${rules[@]}"; do
    pattern=${rule#add-only }
    # shellcheck disable=SC2053  # the pattern is meant to glob
    [[ $path == $pattern ]] || continue
    if [ "$pattern" != "$rule" ] && [ "$status" = A ]; then continue; fi
    # The name comes from the branch: keep it on one line and free of Markdown.
    printf '%s %s\n' "$status" "$(printf '%s' "$path" | LC_ALL=C tr -d '\000-\037\177`' | cut -c1-200)"
    found=1
    break
  done
done <"$changes"
exit "$found"
