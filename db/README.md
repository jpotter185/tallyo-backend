# Database migrations

Every schema change goes here, as a Liquibase formatted-SQL file in `migrations/`: tables, columns, indexes, and fixes to
stored data. `000-baseline.sql` is production's schema on 2026-12-27. An empty database gets its tables from it.
Production already had them, so there it only counts as done.

Hibernate still runs with `ddl-auto: update` and would add a missing column itself, which is how schemas drift apart. So
CI builds an empty database from these files and checks the entities against it (`MigrationsMatchEntitiesTest`). To run
that check by hand, with an empty Postgres on localhost:5432 (user `tallyo`):

```bash
./.github/scripts/verify-app.sh migrate
TALLYO_MIGRATED_DB=jdbc:postgresql://localhost:5432/postgres ./mvnw test -Dtest=MigrationsMatchEntitiesTest
```

`deploy.sh` runs `docker compose run --rm migrate` on every deploy, after the build and before the app is restarted.
Liquibase records each applied changeset in the `databasechangelog` table, so a file runs once per database. If a
migration fails, the deploy stops and the currently running app is left up.

## Adding a migration

Create `migrations/NNN-short-description.sql` with the next number (files run in name order):

```sql
--liquibase formatted sql

--changeset tallyo:NNN-short-description
ALTER TABLE games ADD COLUMN IF NOT EXISTS some_column text;
```

- The tables always exist by the time a new file runs, because the baseline runs first. The guards for missing tables in
  001 to 006 are from before the baseline.
- The previous app version is still running while the migration applies, so keep changes compatible with it
  (widening a column is; renaming or dropping one it still uses is not).
- Never edit a file after it has been deployed. Liquibase checksums applied changesets and fails the deploy if one
  changes. Add a new file instead.
- In CI, `.github/scripts/verify-app.sh start` applies the migrations before it starts the app, as a deploy does.
