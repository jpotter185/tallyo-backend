#!/usr/bin/env bash
# Used by claude-fix.yml: turns the lists in .github/auto-fix/ into step outputs.
#   tools      allowed-tools.txt as one comma-separated value for --allowedTools, with BRANCH and ISSUE filled in
#   protected  protected-paths.txt as a Markdown list for the prompt
# Needs BRANCH, ISSUE and GITHUB_OUTPUT.
set -euo pipefail
: "${BRANCH:?}" "${ISSUE:?}" "${GITHUB_OUTPUT:?}"
dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/../auto-fix" && pwd)"

tools=$(grep -vE '^[[:space:]]*(#|$)' "$dir/allowed-tools.txt" \
  | sed -e "s|\\bBRANCH\\b|$BRANCH|g" -e "s|\\bISSUE\\b|$ISSUE|g" | paste -sd, -)
protected=$(grep -vE '^[[:space:]]*(#|$)' "$dir/protected-paths.txt" \
  | sed -E -e 's/^add-only +(.*)$/- `\1` (adding a new file is fine)/' -e t -e 's/^(.*)$/- `\1`/')
[ -n "$tools" ] && [ -n "$protected" ]

{
  echo "tools=$tools"
  echo "protected<<END_OF_LIST"
  echo "$protected"
  echo "END_OF_LIST"
} >>"$GITHUB_OUTPUT"
