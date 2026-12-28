--liquibase formatted sql

-- Issue #34: these allow only the League enum's names. Hibernate made them, and LeagueConstraintSync rebuilt them at
-- every startup so a new league could be saved. Only this app writes these tables, and it can only write enum names, so
-- a new league shouldn't need a migration. One changeset per table, so that no two tables are locked at once while the
-- running app saves games. On every deploy, because the previous version puts them back if it ever starts again.
--changeset tallyo:007-drop-teams-league-check runAlways:true
ALTER TABLE teams DROP CONSTRAINT IF EXISTS teams_league_check;

--changeset tallyo:007-drop-games-league-check runAlways:true
ALTER TABLE games DROP CONSTRAINT IF EXISTS games_league_check;

--changeset tallyo:007-drop-team-injuries-league-check runAlways:true
ALTER TABLE team_injuries DROP CONSTRAINT IF EXISTS team_injuries_league_check;

--changeset tallyo:007-drop-team-qb-depth-charts-league-check runAlways:true
ALTER TABLE team_qb_depth_charts DROP CONSTRAINT IF EXISTS team_qb_depth_charts_league_check;

--changeset tallyo:007-drop-team-season-leaders-league-check runAlways:true
ALTER TABLE team_season_leaders DROP CONSTRAINT IF EXISTS team_season_leaders_league_check;
