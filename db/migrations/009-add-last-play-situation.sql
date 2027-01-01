--liquibase formatted sql

-- The down and where the ball was before a live football game's last play, like "4th & 1 at BYU 6". The live job fills it
-- in with games.last_play. Empty on every other game.
--changeset tallyo:009-add-last-play-situation
ALTER TABLE games ADD COLUMN IF NOT EXISTS last_play_situation varchar(255);
