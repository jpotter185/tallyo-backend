# Tallyo Backend

Spring Boot backend for the Tallyo sports dashboard. The service ingests ESPN scoreboard and summary data, stores normalized game/team/stat records in PostgreSQL, and exposes the API consumed by the Tallyo frontend hosted on Vercel.

## What It Does

- Fetches game schedules, live details, scores, odds, and stats from ESPN.
- Stores normalized games, teams, odds, and stat values in PostgreSQL.
- Serves paginated game data for league pages.
- Serves per-game details (box score stats, scoring plays, stat leaders).
- Serves league standings fetched from ESPN.
- Computes current league context, including current week/date.
- Provides league metadata so the frontend can adjust UI behavior per sport.
- Protects API routes with an `x-api-key` header.

## Tech Stack

- Java 17 (compile target; the production image runs on Java 25 LTS)
- Spring Boot 4
- Spring Web MVC
- Spring Data JPA
- Spring Security
- PostgreSQL
- Maven wrapper
- Docker Compose for server deployment

## Project Structure

```text
src/main/java/com/tallyo/tallyo_backend
├── config       # Security, CORS, cache, ESPN config, request logging
├── controller   # REST API controllers
├── dto          # API response/request DTOs
├── entity       # JPA entities
├── enums        # League and sport metadata
├── exception    # API error handling
├── mapper       # ESPN model -> entity and entity -> DTO mapping
├── model        # ESPN response models
├── repository   # JPA repositories and custom queries
└── service      # ESPN ingestion, calendar/context, game queries
```

## Requirements

- Java 17 or newer
- Docker and Docker Compose, if running with PostgreSQL locally
- PostgreSQL, if running without Docker

## Environment Variables

The app reads configuration from environment variables.

| Variable | Required | Description |
| --- | --- | --- |
| `API_KEY` | Yes | API key required in the `x-api-key` request header. |
| `SPRING_DATASOURCE_URL` | Local default available | JDBC URL. Defaults to `jdbc:postgresql://localhost:5432/postgres`. |
| `SPRING_DATASOURCE_USERNAME` | Local | PostgreSQL username. |
| `SPRING_DATASOURCE_PASSWORD` | No | PostgreSQL password. Defaults to empty. |
| `DB_NAME` | Docker | PostgreSQL database name used by `docker-compose.yml`. |
| `DB_USER` | Docker | PostgreSQL user used by `docker-compose.yml`. |
| `DB_PASSWORD` | Docker | PostgreSQL password used by `docker-compose.yml`. |
| `DDL_AUTO_OVERRIDE` | No | Docker only. Overrides Hibernate's `validate`; for emergencies, see `db/README.md`. |

## Local Development

Start PostgreSQL first. If its database is new, create the tables. Later, run only the files added since, before
starting the app:

```bash
for f in db/migrations/*.sql; do psql -h localhost -U postgres postgres -v ON_ERROR_STOP=1 -f "$f"; done
```

Then run the application:

```bash
export API_KEY=dev-secret
export SPRING_DATASOURCE_USERNAME=postgres
export SPRING_DATASOURCE_PASSWORD=
./mvnw spring-boot:run
```

The API runs on:

```text
http://localhost:8080
```

Compile without running tests:

```bash
./mvnw -q -DskipTests compile
```

Run tests:

```bash
./mvnw test
```

## Docker Deployment

The included Compose setup runs:

- Spring backend
- PostgreSQL
- Dozzle log viewer

`docker-compose.override.yml` publishes the app on `localhost:8080` for local development; it is not used in prod.

Build and start everything:

```bash
./mvnw clean package
docker compose run --rm migrate
docker compose up --build -d
```

Or use the deployment helper:

```bash
./deploy.sh
```

The deployment script builds the jar, applies `db/migrations`, replaces the app without a gap, prints container status,
and tails logs. The running app keeps serving until the new version is healthy. If the new version doesn't start, the
deploy fails and the running app stays.

## API Authentication

All API requests require:

```http
x-api-key: <API_KEY>
```

Example:

```bash
curl "http://localhost:8080/api/v1/leagues" \
  -H "x-api-key: dev-secret"
```

## API Overview

Base URL:

```text
/api/v1
```

Main endpoints:

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/leagues` | Returns supported leagues and frontend capability metadata. |
| `GET` | `/games` | Returns paginated games for a league, optionally filtered by year, season type, week, or date. |
| `GET` | `/games/current` | Returns games for the current league context. |
| `GET` | `/games/context` | Returns current year, season type, week, and date for a league. |
| `GET` | `/games/dates` | Returns known game dates for a league in the requested timezone. |
| `GET` | `/games/{gameId}/details` | Returns box score stats, scoring plays, and stat leaders for a game (season leaders until it starts). |
| `GET` | `/standings` | Returns standings groups for a league. |
| `POST` | `/games` | Manually fetches and stores games from ESPN. |

Supported leagues are defined in `League.java`.

Current supported league IDs:

- `mls`
- `nfl`
- `cfb`
- `nhl`
- `mlb`
- `cbb` (men's Division I basketball)

To add a league:

1. Add it to `League.java` with its sport, ESPN name and features, and to the league lists in `openapi.yaml`, `TallyoMcpTools` and the MCP instructions in `application.yml`.
2. Check that its scoreboard and summary map correctly. Save a real response of each in `src/test/resources/espn` for `EspnResponsesTest`.
3. Set its standings source in `application.yml`, if it has standings.
4. Run the app and check `/games/context`, `/games/dates` and `/games/current` for it.
5. Regenerate the frontend's types and add its settings there.

## Common Requests

Get league metadata:

```bash
curl "http://localhost:8080/api/v1/leagues" \
  -H "x-api-key: dev-secret"
```

Get current NFL games:

```bash
curl "http://localhost:8080/api/v1/games/current?league=nfl" \
  -H "x-api-key: dev-secret"
```

Get games for a specific date:

```bash
curl "http://localhost:8080/api/v1/games?league=nhl&date=2026-02-16&userTimeZone=America/New_York" \
  -H "x-api-key: dev-secret"
```

Get details for a single game:

```bash
curl "http://localhost:8080/api/v1/games/401671789/details" \
  -H "x-api-key: dev-secret"
```

Get standings for a league:

```bash
curl "http://localhost:8080/api/v1/standings?league=nhl" \
  -H "x-api-key: dev-secret"
```

Fetch and store games for a league/year:

```bash
curl -X POST "http://localhost:8080/api/v1/games?league=nfl&year=2026&shouldFetchStats=false" \
  -H "x-api-key: dev-secret"
```

Fetch games and attach box score stats:

```bash
curl -X POST "http://localhost:8080/api/v1/games?league=nfl&year=2026&shouldFetchStats=true" \
  -H "x-api-key: dev-secret"
```

## Data Refresh Behavior

The backend has a scheduled refresh job that checks whether any stored games need updates. When active games or due scheduled games exist, it fetches recent ESPN data and saves updated records.

College basketball has too many games at once to fetch each one's stats that way. Its scores are refreshed by a job of their own, from one scoreboard request. A game's stats, leaders, players and plays are fetched from ESPN when someone opens it, shared with everyone else who has it open, and not stored.

The schedule is refreshed at startup and at 4 AM Eastern: the next 35 days every time, and the next 180 at 4 AM on Wednesdays. So a change more than five weeks away can take until Wednesday to show, unless a stored game goes missing from its day, which makes that league read the full 180 days at once. To fill a new database with the whole season, start with `TALLYO_STARTUP_REFRESH_DAYS=180`.

For new seasons, backfills, or stale production data, use the manual update endpoint:

```bash
curl -X POST "https://api.tallyo.us/api/v1/games?league=nfl&year=2026" \
  -H "x-api-key: <API_KEY>"
```

Current-context responses are cached briefly and evicted every five minutes. Standings are kept for up to a minute, so a finished game's result shows up soon after ESPN posts it.

## API Contract

The OpenAPI contract lives in:

```text
openapi.yaml
```

When API behavior changes:

1. Update backend code.
2. Update `openapi.yaml`.
3. For a removal, first merge a frontend change that stops using the field or endpoint.
4. Deploy the backend.
5. Regenerate the frontend's API types right after. Its contract check fails until then.

## CORS

CORS is configured for:

```text
https://tallyo.us
```

If the frontend deployment URL changes, update `SecurityConfig`.

## Notes

- The database schema comes from the Liquibase files in `db/migrations/`. Hibernate only checks it at startup (`ddl-auto: validate`).
- ESPN response models are local Java models under `model/espn`.
- OpenAPI is maintained manually. `OpenApiContractTest` checks its fields, endpoints and params against the code.
