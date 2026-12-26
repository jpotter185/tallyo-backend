#!/usr/bin/env bash
# Tests for check-protected-paths.sh and auto-fix-limits.sh, in a throwaway git repo. Run by openapi-check.yml.
set -euo pipefail
scripts="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@example.com GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@example.com
git init -q -b main .
mkdir -p .github/workflows db/migrations src/config sub .claude/skills/verify
for f in .github/workflows/deploy.yml deploy.sh docker-compose.yml dockerfile pom.xml mvnw db/changelog.yaml \
  db/migrations/001-a.sql src/config/SecurityConfig.java src/App.java .claude/skills/verify/SKILL.md; do
  echo "original $f, long enough for git to spot a rename" >"$f"
done
git add -A && git commit -qm base

failures=0
check() {  # check NAME EXPECTED_EXIT EXPECTED_OUTPUT COMMAND: run COMMAND on a new branch, commit, and check it
  local name=$1 want=$2 want_out=$3 got=0 out
  git checkout -q -B work main
  eval "$4"
  git add -A -f && git commit -qm "$name" --allow-empty
  out=$("$scripts/check-protected-paths.sh" refs/heads/main refs/heads/work) || got=$?
  if [ "$got" = "$want" ] && [ "$out" = "$want_out" ]; then echo "ok: $name"
  else echo "FAILED: $name (exit $got, wanted $want): $out"; failures=$((failures + 1)); fi
}

check "no change" 0 "" "true"
check "code, tests, skills and a new migration" 0 "" \
  "echo x >>src/App.java; echo x >src/AppTest.java; echo x >>.claude/skills/verify/SKILL.md; echo x >db/migrations/002-b.sql"
check "a workflow" 1 "M .github/workflows/deploy.yml" "echo x >>.github/workflows/deploy.yml"
check "a new workflow" 1 "A .github/workflows/new.yml" "echo x >.github/workflows/new.yml"
check "a deleted deploy script" 1 "D deploy.sh" "git rm -q deploy.sh"
check "a deploy script made executable" 1 "M deploy.sh" "chmod +x deploy.sh"
check "a Dockerfile that shadows dockerfile" 1 "A Dockerfile" "echo x >Dockerfile"
check "a compose override" 1 "A docker-compose.override.yml" "echo x >docker-compose.override.yml"
check "a compose.yaml that shadows docker-compose.yml" 1 "A compose.yaml" "echo x >compose.yaml"
check "Maven build config" 1 "$(printf 'A .mvn/extensions.xml\nM pom.xml')" \
  "mkdir -p .mvn; echo x >.mvn/extensions.xml; echo x >>pom.xml"
check "env files anywhere" 1 "$(printf 'A .env\nA sub/.env.local')" "echo x >.env; mkdir -p sub; echo x >sub/.env.local"
check "the log viewer's users" 1 "A data/users.yml" "mkdir -p data; echo x >data/users.yml"
check "SecurityConfig" 1 "M src/config/SecurityConfig.java" "echo x >>src/config/SecurityConfig.java"
check "a protected file moved away" 1 "D src/config/SecurityConfig.java" "git mv src/config/SecurityConfig.java src/Other.java"
check "an edited migration" 1 "M db/migrations/001-a.sql" "echo x >>db/migrations/001-a.sql"
check "a renamed migration" 1 "D db/migrations/001-a.sql" "git mv db/migrations/001-a.sql db/migrations/003-c.sql"
check "a file name with a newline and backticks" 1 "A .github/ab c" "printf x >\$'.github/a\nb\` c'"
check "a protected change that was reverted" 0 "" \
  "echo x >>deploy.sh; git commit -qam x; git checkout -q main -- deploy.sh"

git checkout -q main && echo x >>deploy.sh && git commit -qam "main moved on" && git checkout -q -B work main~1
if "$scripts/check-protected-paths.sh" refs/heads/main refs/heads/work >/dev/null; then echo "ok: main's own newer changes don't count"
else echo "FAILED: main's own newer changes don't count"; failures=$((failures + 1)); fi

refused() {  # refused NAME BASE HEAD: the check must not pass or report, but fail to run
  local got=0
  "$scripts/check-protected-paths.sh" "$2" "$3" >/dev/null 2>&1 || got=$?
  if [ "$got" = 2 ]; then echo "ok: $1"; else echo "FAILED: $1 (exit $got)"; failures=$((failures + 1)); fi
}
refused "a missing branch is an error, not a pass" refs/heads/main refs/heads/no-such-branch
refused "short names, which a tag could take over" main work

# work and main each merged the other's start, so there are two merge bases.
git checkout -q -B left main~1 && echo l >left && git add -A && git commit -qm left
git checkout -q -B right main~1 && echo r >right && git add -A && git commit -qm right
git checkout -q -B left2 left && git merge -q --no-edit right && git checkout -q right && git merge -q --no-edit left~0
refused "criss-cross merges" refs/heads/left2 refs/heads/right

out=$(mktemp -p "$tmp")
BRANCH=claude/issue-7-9 ISSUE=7 GITHUB_OUTPUT=$out "$scripts/auto-fix-limits.sh"
if grep -q '^tools=Read,Edit,.*,Bash(git push origin claude/issue-7-9),.*,Bash(gh issue view 7:\*),' "$out" \
  && ! grep -qE 'BRANCH|ISSUE|#' "$out" \
  && grep -qxF -- '- `.github/*`' "$out" \
  && grep -qxF -- '- `db/migrations/*` (adding a new file is fine)' "$out"; then echo "ok: limits for the prompt and claude_args"
else echo "FAILED: limits for the prompt and claude_args"; cat "$out"; failures=$((failures + 1)); fi

[ "$failures" -eq 0 ] || { echo "$failures failed"; exit 1; }
