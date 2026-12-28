--liquibase formatted sql

-- Issue #34: production's schema on 2026-12-27, after migration 006, so that a new database is built from these files
-- instead of by Hibernate. Only an empty database runs this. Where the tables already exist (production), Liquibase
-- records it as done and changes nothing. The older files then find everything in place and change nothing either.
--changeset tallyo:000-baseline
--preconditions onFail:MARK_RAN
--precondition-sql-check expectedResult:0 SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'games'
CREATE TABLE game_leaders (
    stat_name character varying(255) NOT NULL,
    team_id integer NOT NULL,
    display_name character varying(255),
    display_value text,
    player_name character varying(255),
    player_short_name character varying(255),
    stat_value double precision,
    game_id integer NOT NULL
);

CREATE TABLE game_odds (
    game_id integer NOT NULL,
    spread_text character varying(255)
);

CREATE TABLE game_players (
    category character varying(255) NOT NULL,
    player_id character varying(255) NOT NULL,
    team_id integer NOT NULL,
    bat_order integer,
    display_order integer,
    player_name character varying(255),
    player_short_name character varying(255),
    "position" character varying(255),
    starter boolean,
    stat_labels text,
    stat_values text,
    game_id integer NOT NULL,
    stat_totals text
);

CREATE TABLE game_stats (
    stat_type character varying(255) NOT NULL,
    team_id integer NOT NULL,
    stat_value text NOT NULL,
    game_id integer NOT NULL
);

CREATE TABLE games (
    id integer NOT NULL,
    away_record_at_time_of_game character varying(255),
    away_score character varying(255),
    away_timeouts integer,
    away_win_percentage character varying(255),
    ball_location character varying(255),
    channel text,
    current_down_and_distance text,
    down character varying(255),
    espn_link text,
    final_game boolean,
    game_status character varying(255),
    headline text,
    home_record_at_time_of_game character varying(255),
    home_score character varying(255),
    home_timeouts integer,
    home_win_percentage character varying(255),
    iso_date timestamp(6) with time zone,
    last_play text,
    league character varying(255),
    location text,
    period character varying(255),
    possession_team_id character varying(255),
    season_type integer NOT NULL,
    short_period character varying(255),
    stadium_name text,
    week integer NOT NULL,
    winner integer NOT NULL,
    year integer NOT NULL,
    away_team_league character varying(255),
    away_team_id integer,
    home_team_league character varying(255),
    home_team_id integer,
    balls integer,
    outs integer,
    strikes integer,
    final_confirmed boolean,
    final_since timestamp(6) with time zone,
    away_rank integer,
    home_rank integer,
    game_state character varying(255),
    spread_text character varying(255),
    CONSTRAINT games_league_check CHECK (((league)::text = ANY ((ARRAY['MLS'::character varying, 'NFL'::character varying, 'CFB'::character varying, 'NHL'::character varying, 'MLB'::character varying, 'WORLD_CUP'::character varying])::text[])))
);

CREATE TABLE scoring_plays (
    play_id character varying(255) NOT NULL,
    away_score integer,
    clock character varying(255),
    display_text text,
    home_score integer,
    period integer,
    scoring_type character varying(255),
    sequence integer,
    team_abbreviation character varying(255),
    team_id character varying(255),
    game_id integer NOT NULL
);

CREATE TABLE team_injuries (
    athlete_id character varying(255) NOT NULL,
    league character varying(255) NOT NULL,
    team_id integer NOT NULL,
    athlete_name character varying(255),
    "position" character varying(255),
    status character varying(255),
    status_date timestamp(6) with time zone,
    team_abbreviation character varying(255),
    updated_at timestamp(6) with time zone,
    CONSTRAINT team_injuries_league_check CHECK (((league)::text = ANY ((ARRAY['MLS'::character varying, 'NFL'::character varying, 'CFB'::character varying, 'NHL'::character varying, 'MLB'::character varying, 'WORLD_CUP'::character varying])::text[])))
);

CREATE TABLE team_qb_depth_charts (
    depth_rank integer NOT NULL,
    league character varying(255) NOT NULL,
    team_id integer NOT NULL,
    athlete_id character varying(255),
    athlete_name character varying(255),
    team_abbreviation character varying(255),
    updated_at timestamp(6) with time zone,
    CONSTRAINT team_qb_depth_charts_league_check CHECK (((league)::text = ANY ((ARRAY['MLS'::character varying, 'NFL'::character varying, 'CFB'::character varying, 'NHL'::character varying, 'MLB'::character varying, 'WORLD_CUP'::character varying])::text[])))
);

CREATE TABLE team_season_leaders (
    league character varying(255) NOT NULL,
    stat_name character varying(255) NOT NULL,
    team_id integer NOT NULL,
    display_name character varying(255),
    display_value text,
    player_name character varying(255),
    player_short_name character varying(255),
    season_type integer NOT NULL,
    stat_value double precision,
    updated_at timestamp(6) with time zone,
    year integer NOT NULL,
    CONSTRAINT team_season_leaders_league_check CHECK (((league)::text = ANY ((ARRAY['MLS'::character varying, 'NFL'::character varying, 'CFB'::character varying, 'NHL'::character varying, 'MLB'::character varying, 'WORLD_CUP'::character varying])::text[])))
);

CREATE TABLE teams (
    league character varying(255) NOT NULL,
    team_id integer NOT NULL,
    abbreviation character varying(255),
    additional_json_fields character varying(255),
    alternate_color character varying(255),
    conference character varying(255),
    division character varying(255),
    home_record character varying(255),
    location character varying(255),
    logo character varying(255),
    losses character varying(255),
    name character varying(255),
    point_differential character varying(255),
    points_against character varying(255),
    points_for character varying(255),
    primary_color character varying(255),
    ranking character varying(255),
    record character varying(255),
    record_vs_conference character varying(255),
    record_vs_division character varying(255),
    road_record character varying(255),
    score character varying(255),
    seed character varying(255),
    streak character varying(255),
    ties character varying(255),
    win_percent character varying(255),
    wins character varying(255),
    CONSTRAINT teams_league_check CHECK (((league)::text = ANY ((ARRAY['MLS'::character varying, 'NFL'::character varying, 'CFB'::character varying, 'NHL'::character varying, 'MLB'::character varying, 'WORLD_CUP'::character varying])::text[])))
);

ALTER TABLE ONLY game_leaders
    ADD CONSTRAINT game_leaders_pkey PRIMARY KEY (game_id, stat_name, team_id);

ALTER TABLE ONLY game_odds
    ADD CONSTRAINT game_odds_pkey PRIMARY KEY (game_id);

ALTER TABLE ONLY game_players
    ADD CONSTRAINT game_players_pkey PRIMARY KEY (category, game_id, player_id, team_id);

ALTER TABLE ONLY game_stats
    ADD CONSTRAINT game_stats_pkey PRIMARY KEY (game_id, stat_type, team_id);

ALTER TABLE ONLY games
    ADD CONSTRAINT games_pkey PRIMARY KEY (id);

ALTER TABLE ONLY scoring_plays
    ADD CONSTRAINT scoring_plays_pkey PRIMARY KEY (game_id, play_id);

ALTER TABLE ONLY team_injuries
    ADD CONSTRAINT team_injuries_pkey PRIMARY KEY (athlete_id, league, team_id);

ALTER TABLE ONLY team_qb_depth_charts
    ADD CONSTRAINT team_qb_depth_charts_pkey PRIMARY KEY (depth_rank, league, team_id);

ALTER TABLE ONLY team_season_leaders
    ADD CONSTRAINT team_season_leaders_pkey PRIMARY KEY (league, stat_name, team_id);

ALTER TABLE ONLY teams
    ADD CONSTRAINT teams_pkey PRIMARY KEY (league, team_id);

CREATE INDEX idx_game_players_game_id ON game_players USING btree (game_id);

CREATE INDEX idx_games_iso_date ON games USING btree (iso_date);

CREATE INDEX idx_games_league_season_week ON games USING btree (league, year, season_type, week);

ALTER TABLE ONLY games
    ADD CONSTRAINT fk6nlecs83vy8e4dnk6xdbiav1c FOREIGN KEY (home_team_league, home_team_id) REFERENCES teams(league, team_id);

ALTER TABLE ONLY game_stats
    ADD CONSTRAINT fk8ab09205ybw62srttehw4q0bg FOREIGN KEY (game_id) REFERENCES games(id);

ALTER TABLE ONLY games
    ADD CONSTRAINT fkibk8u9uak1hklp0rffgylrqp8 FOREIGN KEY (away_team_league, away_team_id) REFERENCES teams(league, team_id);

ALTER TABLE ONLY scoring_plays
    ADD CONSTRAINT fkjukx656a2y25lcg4meauhj46q FOREIGN KEY (game_id) REFERENCES games(id);

ALTER TABLE ONLY game_leaders
    ADD CONSTRAINT fklkn9nccmygknesftsd40f8a45 FOREIGN KEY (game_id) REFERENCES games(id);

ALTER TABLE ONLY game_players
    ADD CONSTRAINT fkrbr2flqdav5ovyjas7q92u64r FOREIGN KEY (game_id) REFERENCES games(id);
