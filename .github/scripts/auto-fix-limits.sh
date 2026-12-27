#!/usr/bin/env bash
# Used by claude-fix.yml and claude-fix-followup.yml: turns the files in .github/auto-fix/ into step outputs.
#   tools   allowed-tools.txt as one comma-separated value for --allowedTools
#   rules   rules.md for the prompt, with protected-paths.txt as a list in it
# Needs BRANCH, ISSUE and GITHUB_OUTPUT. With PR set, it's a follow-up on that PR.
set -euo pipefail
: "${BRANCH:?}" "${ISSUE:?}" "${GITHUB_OUTPUT:?}"
dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/../auto-fix" && pwd)"
if [ -n "${PR:-}" ]; then mine=followup-only other=fix-only; else mine=fix-only other=followup-only; fi

tools=$(grep -vE "^[[:space:]]*(#|\$)|^$other " "$dir/allowed-tools.txt" | sed -e "s/^$mine //" \
  -e "s|\\bBRANCH\\b|$BRANCH|g" -e "s|\\bISSUE\\b|$ISSUE|g" -e "s|\\bPR\\b|${PR:-}|g" | paste -sd, -)
# shellcheck disable=SC2016  # the backticks are Markdown
protected=$(grep -vE '^[[:space:]]*(#|$)' "$dir/protected-paths.txt" \
  | sed -E -e 's/^add-only +(.*)$/- `\1` (adding a new file is fine)/' -e t -e 's/^(.*)$/- `\1`/')
rules=$(sed -e "s|\\bBRANCH\\b|$BRANCH|g" "$dir/rules.md")
[ -n "$tools" ] && [ -n "$protected" ] && [[ $rules == *PROTECTED* ]]

{
  echo "tools=$tools"
  echo "rules<<END_OF_RULES"
  echo "${rules/PROTECTED/$protected}"
  echo "END_OF_RULES"
} >>"$GITHUB_OUTPUT"
