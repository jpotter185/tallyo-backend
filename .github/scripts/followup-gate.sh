#!/usr/bin/env bash
# Used by claude-fix-followup.yml: reads a PR (GitHub's REST JSON) on stdin and prints branch= and issue= lines if it is
# an open auto-fix PR, meaning claude[bot] opened it from a claude/issue-N-RUN branch of this repository into main.
# Otherwise says why not on stderr and exits 1. The branch gets checked out and its code run with secrets, so a fork's
# branch must never pass, whatever it is called.
set -euo pipefail
: "${GITHUB_REPOSITORY:?}"
IFS=$'\t' read -r state author head_repo base_repo base branch < <(jq -r '
  [.state, .user.login, .head.repo.full_name, .base.repo.full_name, .base.ref, .head.ref] | map(. // "-") | @tsv')
no() { echo "not a follow-up: $1" >&2; exit 1; }
[ "$state" = open ] || no "the PR is not open"
[ "$author" = 'claude[bot]' ] || no "the auto-fix did not open the PR"
[ "$head_repo" = "$GITHUB_REPOSITORY" ] && [ "$base_repo" = "$GITHUB_REPOSITORY" ] || no "the branch is not in this repository"
[ "$base" = main ] || no "the PR is not into main"
[[ $branch =~ ^claude/issue-([0-9]+)-[0-9]+$ ]] || no "the branch is not an auto-fix branch"
echo "branch=$branch"
echo "issue=${BASH_REMATCH[1]}"
