#!/usr/bin/env bash
# Says so when a run ends silently: posts the run link, the outcome, any tool calls the allowlist blocked, and Claude's
# last message (from the action's execution file).
#   claude-fix.yml: a run without a PR for $BRANCH, on issue $ISSUE.
#   claude-fix-followup.yml (PR and STARTED set): a run without a comment by Claude on PR $PR since $STARTED, on the PR.
set -uo pipefail
if [ -n "${PR:-}" ]; then
  replied=$(gh api "repos/$GITHUB_REPOSITORY/issues/$PR/comments?since=$STARTED&per_page=100" \
    --jq '[.[] | select(.user.login == "claude[bot]")] | length')
  if [ "${replied:-0}" -gt 0 ]; then echo "Claude replied on #$PR; nothing to report"; exit 0; fi
  target=$PR what="Auto-fix follow-up finished without a reply" retry='Comment with `@claude` again to retry.'
else
  if [ -n "$(gh pr list --head "$BRANCH" --state all --json number --jq '.[].number')" ]; then
    echo "PR exists for $BRANCH; nothing to report"; exit 0
  fi
  target=$ISSUE what="Auto-fix run finished without opening a PR" retry='Re-add the `from-server` label to retry.'
fi
msgs=$(mktemp)
# The execution file is a JSON array of messages; accept newline-delimited JSON too.
if [ -s "${EXEC_FILE:-}" ] && jq -s 'if length == 1 and (.[0] | type) == "array" then .[0] else . end' "$EXEC_FILE" >"$msgs" 2>/dev/null; then
  result=$(jq -c '[.[] | select(.type == "result")] | last // {}' "$msgs")
else
  result='{}'
fi
{
  echo "$what ([run log]($RUN_URL))."
  echo
  if [ "$result" = '{}' ]; then
    echo "No Claude result was recorded; it may not have started. Check the run log."
  else
    jq -r '"Outcome: \(.subtype // "?"), turns: \(.num_turns // "?"), blocked tool calls: \(if .permission_denials then (.permission_denials | length) else (.permission_denials_count // "?") end)"' <<<"$result"
    denials=$(jq -r '(.permission_denials // [])[] | "- \(.tool_name): " + ((.tool_input.command // .tool_input.file_path // (.tool_input | tostring)) | gsub("[`\n]"; " ") | .[0:200] | "`\(.)`")' <<<"$result")
    if [ -n "$denials" ]; then
      echo; echo "**Blocked by the tool allowlist:**"; echo "$denials"
    fi
    echo; echo "**Claude's last message:**"; echo
    jq -r '.result // "(none)" | .[0:3000]' <<<"$result" | sed 's/^/> /'
  fi
  echo; echo "$retry"
} >"$msgs.md"
gh api "repos/$GITHUB_REPOSITORY/issues/$target/comments" -F "body=@$msgs.md" --silent
