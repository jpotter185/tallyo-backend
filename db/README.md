# Database migrations

Every schema change goes here, as a Liquibase formatted-SQL file in `migrations/`: tables, columns, indexes, and fixes to
stored data. `000-baseline.sql` is production's schema on 2026-12-27. An empty database gets its tables from it.
Production already had them, so there it only counts as done.

Hibernate doesn't change the schema. It checks it at startup (`ddl-auto: validate`), and a missing table or column stops
the app from starting. So CI builds an empty database from these files and checks the entities against it
(`MigrationsMatchEntitiesTest`, which also compares `text` with `varchar`, since `validate` doesn't). To run that check
by hand, with an empty Postgres on localhost:5432 (user `tallyo`):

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

## If the app refuses to start

The log says `Schema validation: missing column [x] in table [y]`, and the API is down, because the previous app has
already stopped. Either of these fixes it, through a normal deploy:

- add the missing migration, or
- revert the PR that changed the entity.

If a deploy would take too long and the missing column can be null, there is a quicker way on the server: add
`DDL_AUTO_OVERRIDE=update` to `.env` and run `docker compose up -d app`, and Hibernate adds the column. It can't do that
for a primitive field (`int`, `boolean`) on a table with rows. Afterwards add the migration, with `IF NOT EXISTS`, and
take the line out again.
