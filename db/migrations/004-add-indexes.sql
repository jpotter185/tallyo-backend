--liquibase formatted sql

-- Issue #34: no table had an index beyond its primary key. Notes for both changesets:
-- * A plain CREATE INDEX makes writes to the table wait while it builds (reads carry on), which is well under a second
--   at these sizes. CONCURRENTLY wouldn't, but it leaves an invalid index behind when it fails, which IF NOT EXISTS
--   then takes for a finished one.
-- * On a brand-new database the tables don't exist yet. CONTINUE skips the changeset and tries again next deploy.

-- iso_date: the live-score poll (every 20 seconds) and the daily repair jobs look for games by start time in all
-- leagues. The second index is for the week lists, and its league prefix helps the other queries for one league.
--changeset tallyo:004-add-games-indexes
--preconditions onFail:CONTINUE
--precondition-sql-check expectedResult:1 SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'games'
CREATE INDEX IF NOT EXISTS idx_games_iso_date ON games (iso_date);
CREATE INDEX IF NOT EXISTS idx_games_league_season_week ON games (league, year, season_type, week);

-- Hibernate puts category first in this table's primary key, so finding one game's players read the whole table: on
-- every game details request, and for every live game the poll saves. The primary keys of game_stats, game_leaders,
-- scoring_plays and game_odds start with game_id, so they need nothing.
--changeset tallyo:004-add-game-players-index
--preconditions onFail:CONTINUE
--precondition-sql-check expectedResult:1 SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'game_players'
CREATE INDEX IF NOT EXISTS idx_game_players_game_id ON game_players (game_id);
