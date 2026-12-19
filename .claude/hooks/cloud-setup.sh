#!/usr/bin/env bash
# SessionStart hook. In Claude Code cloud sessions (CLAUDE_CODE_REMOTE=true) it starts a throwaway Postgres 15 (prod's
# major version) on localhost:5432, user tallyo, trust auth: the same database the verify flow and verify-app.sh expect.
# Elsewhere (the Mac, CI) it does nothing. Its stdout is shown to Claude as session context.
[ "${CLAUDE_CODE_REMOTE:-}" = "true" ] || exit 0
cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0

if ! docker info >/dev/null 2>&1; then
  (dockerd >/tmp/dockerd.log 2>&1 &)
  for _ in $(seq 1 30); do docker info >/dev/null 2>&1 && break; sleep 1; done
fi
if ! docker info >/dev/null 2>&1; then
  echo "cloud-setup: Docker is not available, so no Postgres was started (see /tmp/dockerd.log). ./mvnw test still works."
  exit 0
fi

if ! docker ps --format '{{.Names}}' | grep -qx tallyo-pg; then
  docker rm -f tallyo-pg >/dev/null 2>&1
  docker run -d --name tallyo-pg -p 5432:5432 -e POSTGRES_USER=tallyo -e POSTGRES_HOST_AUTH_METHOD=trust \
    postgres:15-alpine >/tmp/tallyo-pg.log 2>&1
fi
for _ in $(seq 1 60); do docker exec tallyo-pg pg_isready -U tallyo >/dev/null 2>&1 && break; sleep 1; done
if docker exec tallyo-pg pg_isready -U tallyo >/dev/null 2>&1; then
  echo "cloud-setup: Postgres 15 runs on localhost:5432 (user tallyo, trust auth; container tallyo-pg). Verify changes with ./.github/scripts/verify-app.sh start|get|logs|stop (see the verify skill)."
else
  echo "cloud-setup: Postgres did not start (see /tmp/tallyo-pg.log and 'docker logs tallyo-pg')."
fi

# Warm the Maven cache in the background so the first build is quicker.
(nohup ./mvnw -q -DskipTests dependency:go-offline >/tmp/mvn-warm.log 2>&1 &)
exit 0
