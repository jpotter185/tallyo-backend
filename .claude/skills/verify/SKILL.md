---
name: verify
description: Build, launch, and drive the Tallyo backend locally to verify changes end-to-end against a throwaway Postgres.
---

# Verify Tallyo backend changes

## Database (no local Postgres service runs by default)

**In CI** (`.github/workflows/claude-fix.yml`): Postgres 15 already runs on
localhost:5432 (user `tallyo`, trust auth). Skip the setup below, and use
`./.github/scripts/verify-app.sh start|logs|stop` instead of the Launch and
Teardown steps. Drive the same endpoints with `verify-app.sh get '/path?query'`
(or `post`) instead of curl: it adds the API key and prints the body and HTTP status.

**In a Claude Code cloud session:** the SessionStart hook (`.claude/hooks/cloud-setup.sh`) already started Postgres 15 in
Docker on localhost:5432 (user `tallyo`, trust auth; its message says whether it worked). Use the CI flow:
`./.github/scripts/verify-app.sh start|get|post|logs|stop`. The cloud environment must allow ESPN
(`site.api.espn.com`, `sports.core.api.espn.com`) or the startup refresh fails. If the hook reported a failure:
`docker logs tallyo-pg`, or start it by hand with
`docker run -d --name tallyo-pg -p 5432:5432 -e POSTGRES_USER=tallyo -e POSTGRES_HOST_AUTH_METHOD=trust postgres:15-alpine`.

**On the Mac:** Homebrew Postgres 15 is installed at `/opt/homebrew/opt/postgresql@15/bin`.
Spin up a throwaway cluster in the session scratchpad (never reuse a real data dir):

```bash
export PATH=/opt/homebrew/opt/postgresql@15/bin:$PATH
initdb -D "$SCRATCH/pgdata" -U tallyo --auth=trust -E UTF8
# Unix socket paths under the scratchpad exceed the 103-byte limit — TCP only:
pg_ctl -D "$SCRATCH/pgdata" -l "$SCRATCH/pgdata/pg.log" -o "-p 5432 -c unix_socket_directories=''" start
```

Hibernate `ddl-auto: update` creates the schema on boot; `LeagueConstraintSync`
refreshes the league check constraints. Changes Hibernate won't make live in
`db/migrations/` (Liquibase, applied by `deploy.sh` in prod). To test one on the
Mac, apply it with psql once the app has booted (the files are plain SQL):

```bash
for f in db/migrations/*.sql; do psql -h localhost -U tallyo postgres -v ON_ERROR_STOP=1 -f "$f"; done
```

## Launch

```bash
API_KEY=verify-key SPRING_DATASOURCE_USERNAME=tallyo ./mvnw -q spring-boot:run
```

Run in background; ready in ~15s. On startup it fetches the next 35 days of
schedule for every league from ESPN (real network calls), so games appear
without any manual step. `TALLYO_STARTUP_REFRESH_DAYS=3` shortens that.
`verify-app.sh start` covers the next 3 days; `start 30` covers 30, for a league
with no games this week.

## Drive

Every request needs `-H 'x-api-key: verify-key'`. Useful flows:

```bash
curl -s localhost:8080/api/v1/leagues -H 'x-api-key: verify-key'
curl -s 'localhost:8080/api/v1/games/current?league=<id>' -H ...
curl -s 'localhost:8080/api/v1/games/context?league=<id>&userTimeZone=Asia/Tokyo' -H ...
curl -s 'localhost:8080/api/v1/standings?league=<id>' -H ...
curl -s 'localhost:8080/api/v1/games/<gameId>/details' -H ...
# Backfill stats/leaders/scoring plays (schedule refresh saves none):
curl -s -X POST 'localhost:8080/api/v1/games?league=<id>&shouldFetchStats=true' -H ...
```

## Test games

`verify-app.sh start` also loads `.github/seed/games.sql`: 107 real games across all
five leagues, moved to now, with ids from 1000000000 up. They cover states ESPN may not
have today: live, halftime, end of period, delayed, final (overtime, a tie, a shootout),
postponed and canceled, with stats, leaders, scoring plays and some player tables. Its
header says how the live ones differ from real ones. Use them to reproduce bugs about
ordering, finished games, stats or several games per team; change rows with psql if you
need another case. `verify-app.sh seed` resets them and moves them to now again.

It's for throwaway databases only: it refuses one that holds real games older than 30 days,
which also happens after a backfill.

Two side effects: the live job never updates them (ESPN has no such games) but keeps
polling their league, and a league's live test games set its current week or day (NFL
week 15 of 2026, CFB week 12) unless a newer real game is on. Don't take that for a bug.

## Gotchas

- The nested `team.score`/`team.record` on GameResponse come from the game
  (`homeScore`/`homeRecordAtTimeOfGame`, ...), not the shared `teams` row.
  The `teams` row holds the team's current name, logo and colors; a backfill of
  an old season must not change it (`GameWriter.keepCurrentTeams`).
- Standings group name field is `groupName`, not `name`.
- `/games/{id}/details` serves only stored data; games ingested by the
  schedule-only refresh have no leaders/scoringPlays until a stats fetch
  (20s live job or the POST backfill) touches them. Games that haven't started
  return `seasonLeaders` instead, stored per team (`team_season_leaders`) at
  the end of the schedule refresh.
- League query param is the lowercase enum name (`world_cup`, not `world-cup`);
  matching is case-insensitive and ignores spaces around it (`League.fromId`).

## Teardown

Kill the spring-boot background task, then
`pg_ctl -D "$SCRATCH/pgdata" stop`.
