#!/usr/bin/env bash
# Used by the protected-paths jobs of claude-fix.yml and claude-fix-followup.yml, on a fresh runner with main checked
# out: fails, and comments on issue or PR $COMMENT_ON, if the pushed $BRANCH changes a protected file.
# Needs BRANCH, COMMENT_ON, RUN_URL, GH_TOKEN, and GITHUB_REPOSITORY and RUNNER_TEMP from the runner.
set -euo pipefail
pushed=$(git ls-remote origin "refs/heads/$BRANCH")  # on its own line, so an error stops the script
if [ -z "$pushed" ]; then echo "$BRANCH was not pushed; nothing to check"; exit 0; fi
git fetch -q origin "+refs/heads/$BRANCH:refs/remotes/origin/$BRANCH"

status=0
found=$("$(dirname "${BASH_SOURCE[0]}")/check-protected-paths.sh" refs/remotes/origin/main "refs/remotes/origin/$BRANCH") || status=$?
if [ "$status" -eq 0 ]; then echo "no protected file changed"; exit 0; fi
echo "$found"
{
  if [ "$status" -eq 1 ]; then
    echo "Auto-fix changed files it may not touch on \`$BRANCH\` ([run log]($RUN_URL)). Don't merge its PR as it is."
    echo; echo '```'; echo "$found"; echo '```'
    echo; echo "The list is \`.github/auto-fix/protected-paths.txt\`."
  else
    echo "Could not check \`$BRANCH\` for changes to protected files ([run log]($RUN_URL)). Look at the PR's files before merging."
  fi
} >"$RUNNER_TEMP/comment.md"
gh api "repos/$GITHUB_REPOSITORY/issues/$COMMENT_ON/comments" -F "body=@$RUNNER_TEMP/comment.md" --silent
exit 1
