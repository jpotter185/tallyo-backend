--liquibase formatted sql

-- Issue #33: one game state for every sport, instead of lists of ESPN status names. The app stores it from ESPN's
-- own state on every save; this fills in the games already stored. Hibernate would add the column too, but only
-- after this runs. Its own changeset, so the table isn't locked while the rows are filled in.
--changeset tallyo:005-add-game-state
ALTER TABLE IF EXISTS games ADD COLUMN IF NOT EXISTS game_state varchar(255);

-- The table doesn't exist yet on a fresh database. Same rules as GameState.from, going by the status name.
--changeset tallyo:005-fill-in-game-state splitStatements:false
DO $$
BEGIN
  IF to_regclass('games') IS NOT NULL THEN
    UPDATE games SET game_state = CASE
        WHEN game_status = 'STATUS_POSTPONED' THEN 'POSTPONED'
        WHEN game_status = 'STATUS_CANCELED' THEN 'CANCELED'
        WHEN final_game OR game_status = 'STATUS_FINAL' THEN 'FINAL'
        WHEN game_status IS NULL OR game_status = 'STATUS_SCHEDULED' THEN 'SCHEDULED'
        ELSE 'LIVE'
      END
    WHERE game_state IS NULL;
  END IF;
END
$$;
