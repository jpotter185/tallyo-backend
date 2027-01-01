--liquibase formatted sql

-- The betting odds of a game being played, as ESPN words them, which the live job reads with the scores. Empty on every
-- other game. The line from before the game stays in games.spread_text.
--changeset tallyo:008-add-live-odds
ALTER TABLE games
    ADD COLUMN IF NOT EXISTS live_home_spread varchar(255),
    ADD COLUMN IF NOT EXISTS live_away_spread varchar(255),
    ADD COLUMN IF NOT EXISTS live_home_money_line varchar(255),
    ADD COLUMN IF NOT EXISTS live_away_money_line varchar(255),
    ADD COLUMN IF NOT EXISTS live_draw_money_line varchar(255),
    ADD COLUMN IF NOT EXISTS live_over_under varchar(255);
