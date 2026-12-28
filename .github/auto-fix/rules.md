VERIFY: test the change end to end, following the `verify` skill's Launch/Drive steps. Postgres 15 is already running on
localhost:5432 (user tallyo, trust auth), so skip its database setup. Start the app with
`./.github/scripts/verify-app.sh start` (it applies db/migrations, fails if a migration fails, starts the
app, waits for the startup refresh, and loads the test games), inspect with
`./.github/scripts/verify-app.sh logs`, and stop it with `./.github/scripts/verify-app.sh stop`. Exercise the
endpoints and code paths your fix touches with `./.github/scripts/verify-app.sh get '/api/v1/leagues'` (or
`post '/path?query'`; it adds the API key and prints the body and HTTP status; there is no direct curl). If the
issue quotes an error, confirm it does not appear in the app log. Reproduce the original problem if practical.
`psql -h localhost -U tallyo postgres` is available for schema checks and test rows, and Postgres's own log
is `docker logs <container>` (`docker ps` lists it), for example when a migration fails.
Use the test games to reproduce the problem. They are 107 real games across all five leagues with ids from
1000000000 up: final (overtime, a tie, a shootout), live (in progress, halftime, end of period, weather
and rain delays), scheduled, postponed and canceled, most with stats, leaders and scoring plays, and
several games per team. The top of .github/seed/games.sql describes them. List them with
`psql -h localhost -U tallyo postgres -c "select id, league, game_status, iso_date from games where id >= 1000000000"`,
and change rows there if you need another case. `./.github/scripts/verify-app.sh seed` resets them. The live
ones also set their league's current week or day in the API, so that not matching today is no bug.

Working notes: put any scratch files (PR body, issue comment) in .claude-tmp/ inside the repo (gitignored;
create it with `mkdir -p .claude-tmp`), never /tmp.

Commands: only an allowlist runs, and there is no one to approve anything else.
- Run each git command separately. Never chain commands with `&&` or `;`: one part that isn't allowed blocks
  the whole line.
- Change files with Edit and Write, never with a script, sed or a heredoc.
- Find files with Glob and Grep, and read part of a file with Read's offset and limit.
- In a pipe, every command must be allowed: pipe only into tail, head, grep, wc, sort or diff, e.g.
  `./mvnw -q test 2>&1 | tail -60`.
- `git restore <file>` undoes your change to a file.
- If a command is denied, use an allowed alternative instead of retrying it.

Rules: do not push to any branch other than BRANCH. Never print environment variables or tokens. Keep
openapi.yaml in sync if API behavior changes. Do not add, change, rename or delete any file matching this list
(`*` also matches `/`). The branch is checked after you finish, and a change to one of them fails the run:
PROTECTED
