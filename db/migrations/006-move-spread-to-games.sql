--liquibase formatted sql

-- Issue #35: game_odds held one text per game and cost a query for every game read. The app now keeps it in
-- games.spread_text. Hibernate would add the column too, but only after this runs. Three changesets, so no table stays
-- locked while the rows are copied.
--changeset tallyo:006-add-spread-text
ALTER TABLE IF EXISTS games ADD COLUMN IF NOT EXISTS spread_text varchar(255);

-- A fresh database never has game_odds.
--changeset tallyo:006-copy-spread-text splitStatements:false
DO $$
BEGIN
  IF to_regclass('games') IS NOT NULL AND to_regclass('game_odds') IS NOT NULL THEN
    UPDATE games g SET spread_text = o.spread_text
      FROM game_odds o
      WHERE o.game_id = g.id AND g.spread_text IS NULL AND o.spread_text IS NOT NULL;
  END IF;
END
$$;

-- game_odds itself stays for now, because the previous version still uses it while this runs. Its foreign key goes,
-- because the new version deletes games without looking at game_odds. On every deploy, because Hibernate puts the key
-- back if the previous version ever runs again.
--changeset tallyo:006-unlink-game-odds splitStatements:false runAlways:true
DO $$
DECLARE
  link record;
BEGIN
  FOR link IN SELECT conname FROM pg_constraint
              WHERE conrelid = to_regclass('game_odds') AND contype = 'f' LOOP
    EXECUTE format('ALTER TABLE game_odds DROP CONSTRAINT %I', link.conname);
  END LOOP;
END
$$;
