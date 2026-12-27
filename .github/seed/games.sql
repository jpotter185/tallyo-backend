-- Test games for a throwaway database, so that bugs about finished, live and delayed games, stats and ordering can be
-- reproduced at any time of year. Loaded by `.github/scripts/verify-app.sh start` (or `seed`, to load it again).
--
-- 107 real games in the five leagues, as ESPN returned them on 2026-12-26 and the app's own mappers read them. Each
-- league is set to one busy moment of its 2026 season, and that moment is moved to now(): games before it are final,
-- games after it are scheduled. A few teams per league play most of the games.
--   Ids are ESPN's plus 1,000,000,000, so nothing here collides with a game the app fetches and the live job never
--   updates these rows. The schedule refresh prunes some of the scheduled ones, since ESPN doesn't list them; loading
--   again brings them back.
--   A league's live test games also set its current week or day in the API, unless a newer real game is on.
--   The live games (in progress, halftime, end of period, delayed) are finished games wound back: status, clock, score
--   and scoring plays fit that point, but their team stats, leaders and player tables are the full game's.
--   Seven football and baseball games have player tables. The Ravens-Steelers tie went final five minutes ago.
--
-- Never for production. It isn't in db/ (Liquibase) or src/main/resources (Spring), nothing that deploys reads it, and
-- it stops before writing anything unless the session sets tallyo.load_seed (verify-app.sh does) and the database holds
-- no real game older than 30 days.

BEGIN;

DO $$
BEGIN
    IF current_setting('tallyo.load_seed', true) IS DISTINCT FROM 'yes' THEN
        RAISE EXCEPTION 'test data only: load it with .github/scripts/verify-app.sh seed';
    END IF;
    IF EXISTS (SELECT 1 FROM games WHERE id < 1000000000 AND iso_date < now() - interval '30 days') THEN
        RAISE EXCEPTION 'this database holds real older games, so it does not look like a throwaway one';
    END IF;
END $$;

-- Staging tables: the columns below, checked against the real tables by the INSERTs at the end.
CREATE TEMP TABLE seed_teams (LIKE teams) ON COMMIT DROP;
CREATE TEMP TABLE seed_games (LIKE games) ON COMMIT DROP;
ALTER TABLE seed_games ADD starts interval NOT NULL, ADD ended interval;
CREATE TEMP TABLE seed_spreads (game_id integer, spread_text text) ON COMMIT DROP;
CREATE TEMP TABLE seed_game_stats (LIKE game_stats) ON COMMIT DROP;
CREATE TEMP TABLE seed_game_leaders (LIKE game_leaders) ON COMMIT DROP;
CREATE TEMP TABLE seed_scoring_plays (LIKE scoring_plays) ON COMMIT DROP;
CREATE TEMP TABLE seed_game_players (LIKE game_players) ON COMMIT DROP;

-- starts: from now to the start of the game. ended: how long ago it went final, when that was just now.
COPY seed_teams (league, team_id, name, abbreviation, location, logo, primary_color, alternate_color, record, home_record, road_record, score) FROM stdin;
NFL	2	Buffalo Bills	BUF	Buffalo	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/buf.png	00338d	d50a0a	13-2	6-1	7-1	24
NFL	4	Cincinnati Bengals	CIN	Cincinnati	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/cin.png	fb4f14	000000	9-5	5-1	4-4	0
NFL	5	Cleveland Browns	CLE	Cleveland	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/cle.png	472a08	ff3c00	8-6	6-1	2-5	0
NFL	6	Dallas Cowboys	DAL	Dallas	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/dal.png	002a5c	b0b7bc	5-9	2-5	3-4	23
NFL	7	Denver Broncos	DEN	Denver	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/den.png	0a2343	fc4c02	11-4	6-1	5-3	0
NFL	13	Las Vegas Raiders	LV	Las Vegas	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/lv.png	000000	a5acaf	5-9	1-6	4-3	30
NFL	14	Los Angeles Rams	LAR	Los Angeles	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/lar.png	003594	ffd100	8-6	4-4	4-2	30
NFL	15	Miami Dolphins	MIA	Miami	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/mia.png	008e97	fc4c02	1-11	0-5	1-6	10
NFL	17	New England Patriots	NE	New England	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/ne.png	002a5c	c60c30	8-6	4-2	4-4	0
NFL	19	New York Giants	NYG	New York	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/nyg.png	003c7f	c9243f	8-5-1	5-3	3-2-1	0
NFL	20	New York Jets	NYJ	New York	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/nyj.png	115740	ffffff	5-9	1-5	4-4	35
NFL	21	Philadelphia Eagles	PHI	Philadelphia	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/phi.png	06424d	000000	4-11	2-7	2-4	13
NFL	22	Arizona Cardinals	ARI	Arizona	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/ari.png	a40227	ffffff	4-10	1-6	3-4	14
NFL	23	Pittsburgh Steelers	PIT	Pittsburgh	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/pit.png	000000	ffb612	8-4	6-0	2-4	13
NFL	26	Seattle Seahawks	SEA	Seattle	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/sea.png	002a5c	69be28	7-5	5-2	2-3	36
NFL	27	Tampa Bay Buccaneers	TB	Tampa Bay	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/tb.png	bd1c36	3e3a35	5-8	2-5	3-3	33
NFL	28	Washington Commanders	WSH	Washington	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/wsh.png	5a1414	ffb612	6-6-1	4-2-1	2-4	22
NFL	30	Jacksonville Jaguars	JAX	Jacksonville	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/jax.png	007487	d7a22a	10-4	6-1	4-3	0
NFL	33	Baltimore Ravens	BAL	Baltimore	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/bal.png	29126f	000000	4-9	1-5	3-4	32
NFL	34	Houston Texans	HOU	Houston	https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/hou.png	021018	eb0028	5-8	2-4	3-4	19
CFB	8	Arkansas Razorbacks	ARK	Arkansas	https://a.espncdn.com/i/teamlogos/ncaa/500/8.png	a32136	ffffff	4-7	3-3	1-4	3
CFB	12	Arizona Wildcats	ARIZ	Arizona	https://a.espncdn.com/i/teamlogos/ncaa/500/12.png	cc0033	003366	7-3	5-1	2-2	39
CFB	26	UCLA Bruins	UCLA	UCLA	https://a.espncdn.com/i/teamlogos/ncaa/500/26.png	2774ae	f2a900	10-1	6-0	4-1	16
CFB	61	Georgia Bulldogs	UGA	Georgia	https://a.espncdn.com/i/teamlogos/ncaa/500/61.png	ba0c2f	2c2a29	12-1	6-1	4-0	34
CFB	68	Boise State Broncos	BOIS	Boise State	https://a.espncdn.com/i/teamlogos/ncaa/500/68.png	0033a0	d64309	11-3	6-1	5-2	18
CFB	84	Indiana Hoosiers	IU	Indiana	https://a.espncdn.com/i/teamlogos/ncaa/500/84.png	970310	ffffff	11-3	7-1	3-2	21
CFB	99	LSU Tigers	LSU	LSU	https://a.espncdn.com/i/teamlogos/ncaa/500/99.png	461d76	fdd023	6-4	5-2	1-2	21
CFB	127	Michigan State Spartans	MSU	Michigan State	https://a.espncdn.com/i/teamlogos/ncaa/500/127.png	173f35	ffffff	3-6	2-3	1-3	15
CFB	130	Michigan Wolverines	MICH	Michigan	https://a.espncdn.com/i/teamlogos/ncaa/500/130.png	00274c	ffcb05	6-5	5-3	1-2	18
CFB	142	Missouri Tigers	MIZ	Missouri	https://a.espncdn.com/i/teamlogos/ncaa/500/142.png	f1b82d	000000	6-3	4-1	2-2	20
CFB	194	Ohio State Buckeyes	OSU	Ohio State	https://a.espncdn.com/i/teamlogos/ncaa/500/194.png	ba0c2f	a8adb4	8-4	6-1	2-3	45
CFB	239	Baylor Bears	BAY	Baylor	https://a.espncdn.com/i/teamlogos/ncaa/500/239.png	154734	ffb81c	6-4	4-1	2-2	7
CFB	245	Texas A&M Aggies	TA&M	Texas A&M	https://a.espncdn.com/i/teamlogos/ncaa/500/245.png	500000	ffffff	4-8	4-3	0-5	6
CFB	251	Texas Longhorns	TEX	Texas	https://a.espncdn.com/i/teamlogos/ncaa/500/251.png	af5c37	ffffff	9-2	6-1	3-0	45
CFB	252	BYU Cougars	BYU	BYU	https://a.espncdn.com/i/teamlogos/ncaa/500/252.png	0047ba	002e5d	9-2	6-0	3-2	31
CFB	254	Utah Utes	UTAH	Utah	https://a.espncdn.com/i/teamlogos/ncaa/500/254.png	be0000	ffffff	13-0	\N	\N	0
CFB	277	West Virginia Mountaineers	WVU	West Virginia	https://a.espncdn.com/i/teamlogos/ncaa/500/277.png	eaaa00	002855	5-7	3-4	1-3	28
CFB	2132	Cincinnati Bearcats	CIN	Cincinnati	https://a.espncdn.com/i/teamlogos/ncaa/500/2132.png	000000	e00122	6-6	6-1	0-5	10
CFB	2305	Kansas Jayhawks	KU	Kansas	https://a.espncdn.com/i/teamlogos/ncaa/500/2305.png	0051ba	e8000d	4-7	3-3	1-3	29
CFB	2390	Miami Hurricanes	MIA	Miami	https://a.espncdn.com/i/teamlogos/ncaa/500/2390.png	f47423	035131	12-2	\N	\N	0
CFB	2483	Oregon Ducks	ORE	Oregon	https://a.espncdn.com/i/teamlogos/ncaa/500/2483.png	00934b	fff41b	7-3	5-1	2-2	31
CFB	2628	TCU Horned Frogs	TCU	TCU	https://a.espncdn.com/i/teamlogos/ncaa/500/2628.png	4d1979	ffffff	5-6	4-3	1-2	17
CFB	2641	Texas Tech Red Raiders	TTU	Texas Tech	https://a.espncdn.com/i/teamlogos/ncaa/500/2641.png	da291c	000000	11-2	7-0	4-1	33
NHL	3	Calgary Flames	CGY	Calgary	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/cgy.png	dd1a32	000000	14-18-4	7-8-1	7-10-3	3
NHL	5	Detroit Red Wings	DET	Detroit	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/det.png	e30526	ffffff	14-18-5	8-10-3	6-8-2	0
NHL	6	Edmonton Oilers	EDM	Edmonton	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/edm.png	00205b	ff4c00	27-8-4	12-5-2	15-3-2	0
NHL	7	Carolina Hurricanes	CAR	Carolina	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/car.png	e30426	000000	27-6-3	13-2-2	14-4-1	0
NHL	8	Los Angeles Kings	LA	Los Angeles	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/la.png	121212	a2aaad	14-16-3	6-10-0	8-6-3	5
NHL	10	Montreal Canadiens	MTL	Montreal	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/mtl.png	c41230	013a81	18-12-8	7-8-4	11-4-4	0
NHL	11	New Jersey Devils	NJ	New Jersey	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/nj.png	e30b2b	000000	27-10-0	16-5-0	11-5-0	2
NHL	13	New York Rangers	NYR	New York	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/nyr.png	0056ae	e51937	18-16-2	12-6-1	6-10-1	1
NHL	15	Philadelphia Flyers	PHI	Philadelphia	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/phi.png	fe5823	000000	15-17-7	9-7-4	6-10-3	3
NHL	16	Pittsburgh Penguins	PIT	Pittsburgh	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/pit.png	000000	fdb71a	14-18-2	8-8-1	6-10-1	6
NHL	19	St. Louis Blues	STL	St. Louis	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/stl.png	0070b9	fdb71a	21-14-4	12-6-2	9-8-2	2
NHL	20	Tampa Bay Lightning	TB	Tampa Bay	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/tb.png	003e7e	ffffff	20-12-5	11-5-3	9-7-2	0
NHL	21	Toronto Maple Leafs	TOR	Toronto	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/tor.png	003e7e	ffffff	12-19-6	6-13-2	6-6-4	1
NHL	23	Washington Capitals	WSH	Washington	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/wsh.png	d71830	0b1f41	19-15-0	9-9-0	10-6-0	0
NHL	26	Florida Panthers	FLA	Florida	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/fla.png	e51937	002d62	21-11-5	10-5-0	11-6-5	0
NHL	27	Nashville Predators	NSH	Nashville	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/nsh.png	fdba31	002d62	19-10-8	8-6-4	11-4-4	0
NHL	28	Winnipeg Jets	WPG	Winnipeg	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/wpg.png	002d62	c41230	19-15-5	10-7-2	9-8-3	3
NHL	29	Columbus Blue Jackets	CBJ	Columbus	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/cbj.png	002d62	e31937	18-17-1	10-9-1	8-8-0	0
NHL	124292	Seattle Kraken	SEA	Seattle	https://a.espncdn.com/i/teamlogos/nhl/500/scoreboard/sea.png	000d33	a3dce4	15-13-4	9-7-2	6-6-2	8
MLS	184	Colorado Rapids	COL	Colorado Rapids	https://a.espncdn.com/i/teamlogos/soccer/500/184.png	8a2432	8ab7e9	12-7-15	\N	\N	1
MLS	185	FC Dallas	DAL	FC Dallas	https://a.espncdn.com/i/teamlogos/soccer/500/185.png	c6093b	001f5b	16-10-8	\N	\N	3
MLS	186	Sporting Kansas City	SKC	Sporting Kansas City	https://a.espncdn.com/i/teamlogos/soccer/500/186.png	a7c6ed	0a2240	6-5-22	\N	\N	1
MLS	189	New England Revolution	NE	New England Revolution	https://a.espncdn.com/i/teamlogos/soccer/500/189.png	022166	ce0e2d	\N	\N	\N	2
MLS	190	Red Bull New York	RBNY	Red Bull New York	https://a.espncdn.com/i/teamlogos/soccer/500/190.png	ba0c2f	ffc72c	11-6-16	\N	\N	2
MLS	191	San Jose Earthquakes	SJ	San Jose Earthquakes	https://a.espncdn.com/i/teamlogos/soccer/500/191.png	003da6	ffffff	14-10-10	\N	\N	1
MLS	4771	Real Salt Lake	RSL	Real Salt Lake	https://a.espncdn.com/i/teamlogos/soccer/500/4771.png	a32035	daa900	\N	\N	\N	0
MLS	6077	Houston Dynamo FC	HOU	Houston Dynamo FC	https://a.espncdn.com/i/teamlogos/soccer/500/6077.png	ff6b00	101820	14-9-11	\N	\N	0
MLS	7318	Toronto FC	TOR	Toronto FC	https://a.espncdn.com/i/teamlogos/soccer/500/7318.png	aa182c	a2a9ad	9-12-13	\N	\N	1
MLS	9723	Portland Timbers	POR	Portland Timbers	https://a.espncdn.com/i/teamlogos/soccer/500/9723.png	2c5234	c99700	\N	\N	\N	0
MLS	9726	Seattle Sounders FC	SEA	Seattle Sounders FC	https://a.espncdn.com/i/teamlogos/soccer/500/9726.png	2dc84d	0033a0	\N	\N	\N	1
MLS	9727	Vancouver Whitecaps	VAN	Vancouver Whitecaps	https://a.espncdn.com/i/teamlogos/soccer/500/9727.png	ffffff	12284c	\N	\N	\N	2
MLS	10739	Philadelphia Union	PHI	Philadelphia Union	https://a.espncdn.com/i/teamlogos/soccer/500/10739.png	051f31	e0d0a6	14-8-12	\N	\N	4
MLS	12011	Orlando City SC	ORL	Orlando City SC	https://a.espncdn.com/i/teamlogos/soccer/500/12011.png	60269e	f0d283	\N	\N	\N	1
MLS	17362	Minnesota United FC	MIN	Minnesota United FC	https://a.espncdn.com/i/teamlogos/soccer/500/17362.png	000000	9bcde4	11-11-12	\N	\N	3
MLS	18267	FC Cincinnati	CIN	FC Cincinnati	https://a.espncdn.com/i/teamlogos/soccer/500/18267.png	003087	fe5000	\N	\N	\N	1
MLS	18966	LAFC	LAFC	LAFC	https://a.espncdn.com/i/teamlogos/soccer/500/18966.png	000000	c7a36f	\N	\N	\N	2
MLS	18986	Nashville SC	NSH	Nashville SC	https://a.espncdn.com/i/teamlogos/soccer/500/18986.png	ece83a	1f1646	\N	\N	\N	0
MLS	21812	St. Louis CITY SC	STL	St. Louis CITY SC	https://a.espncdn.com/i/teamlogos/soccer/500/21812.png	ec1458	001544	15-9-10	\N	\N	1
MLS	22529	San Diego FC	SD	San Diego FC	https://a.espncdn.com/i/teamlogos/soccer/500/22529.png	697a7C	F89E1A	9-11-13	\N	\N	1
MLB	1	Baltimore Orioles	BAL	Baltimore	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/bal.png	df4601	000000	79-82	39-42	40-40	3
MLB	2	Boston Red Sox	BOS	Boston	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/bos.png	0d2b56	bd3039	87-75	41-40	46-35	2
MLB	8	Milwaukee Brewers	MIL	Milwaukee	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/mil.png	13294b	ffc72c	99-59	52-26	47-33	4
MLB	10	New York Yankees	NYY	New York	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/nyy.png	132448	c4ced4	93-68	46-34	47-34	3
MLB	14	Toronto Blue Jays	TOR	Toronto	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/tor.png	134a8e	6cace5	79-83	42-39	37-44	5
MLB	15	Atlanta Braves	ATL	Atlanta	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/atl.png	0c2340	ba0c2f	94-68	52-29	42-39	6
MLB	17	Cincinnati Reds	CIN	Cincinnati	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/cin.png	c6011f	ffffff	75-87	38-43	37-44	1
MLB	22	Philadelphia Phillies	PHI	Philadelphia	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/phi.png	e81828	003278	87-74	42-38	45-36	1
MLB	30	Tampa Bay Rays	TB	Tampa Bay	https://a.espncdn.com/i/teamlogos/mlb/500/scoreboard/tb.png	092c5c	8fbce6	98-64	55-26	43-38	4
\.
COPY seed_games (id, league, starts, ended, game_state, game_status, final_game, final_confirmed, home_team_id, away_team_id, home_score, away_score, winner, period, short_period, year, season_type, week, home_record_at_time_of_game, away_record_at_time_of_game, home_rank, away_rank, home_timeouts, away_timeouts, possession_team_id, down, current_down_and_distance, ball_location, balls, strikes, outs, last_play, headline, channel, stadium_name, location, espn_link) FROM stdin;
1401873085	NFL	-30510 minutes	\N	FINAL	STATUS_FINAL	t	t	34	33	26	23	34	5	Final/OT	2026	2	12	5-6	4-8	\N	\N	0	0					\N	\N	\N		\N	CBS	Reliant Stadium	Houston, TX	https://www.espn.com/nfl/game/_/gameId/401873085/ravens-texans
1401873103	NFL	-20245 minutes	\N	FINAL	STATUS_FINAL	t	t	7	15	41	10	7	4	Final	2026	2	13	9-3	1-11	\N	\N	0	0					\N	\N	\N		\N	Fox	Empower Field at Mile High	Denver, CO	https://www.espn.com/nfl/game/_/gameId/401873103/dolphins-broncos
1401873107	NFL	-19990 minutes	\N	FINAL	STATUS_FINAL	t	t	23	34	13	10	23	4	Final	2026	2	13	8-4	5-7	\N	\N	0	0					\N	\N	\N		\N	NBC	Acrisure Stadium	Pittsburgh, PA	https://www.espn.com/nfl/game/_/gameId/401873107/texans-steelers
1401873108	NFL	-18555 minutes	\N	FINAL	STATUS_FINAL	t	t	26	6	36	10	26	4	Final	2026	2	13	7-5	5-8	\N	\N	0	0					\N	\N	\N		\N	ESPN/ABC	Lumen Field	Seattle, WA	https://www.espn.com/nfl/game/_/gameId/401873108/cowboys-seahawks
1401873112	NFL	-10350 minutes	\N	FINAL	STATUS_FINAL	t	t	20	7	22	24	7	4	Final	2026	2	14	4-9	10-3	\N	\N	0	0					\N	\N	\N		\N	CBS	MetLife Stadium	East Rutherford, NJ	https://www.espn.com/nfl/game/_/gameId/401873112/broncos-jets
1401873113	NFL	-10350 minutes	\N	FINAL	STATUS_FINAL	t	t	28	34	22	19	28	5	Final/OT	2026	2	14	6-6-1	5-8	\N	\N	0	0					\N	\N	\N		\N	CBS	Northwest Stadium	Landover, MD	https://www.espn.com/nfl/game/_/gameId/401873113/texans-commanders
1401873116	NFL	-10350 minutes	\N	FINAL	STATUS_FINAL	t	t	33	27	32	33	27	4	Final	2026	2	14	4-9	5-8	\N	\N	0	0					\N	\N	\N		\N	Fox	M&T Bank Stadium	Baltimore, MD	https://www.espn.com/nfl/game/_/gameId/401873116/buccaneers-ravens
1401873128	NFL	-270 minutes	5 minutes	FINAL	STATUS_FINAL	t	\N	23	33	13	13	0	5	Final/OT	2026	2	15	8-5-1	4-9-1	\N	\N	0	0					\N	\N	\N		\N	CBS	Acrisure Stadium	Pittsburgh, PA	https://www.espn.com/nfl/game/_/gameId/401873128/ravens-steelers
1401873132	NFL	-270 minutes	\N	FINAL	STATUS_FINAL	t	t	34	30	10	16	30	4	Final	2026	2	15	5-9	10-4	\N	\N	0	0					\N	\N	\N		\N	CBS	Reliant Stadium	Houston, TX	https://www.espn.com/nfl/game/_/gameId/401873132/jaguars-texans
1401873137	NFL	-160 minutes	\N	LIVE	STATUS_IN_PROGRESS	f	\N	13	7	27	24	0	4	6:12 - 4th	2026	2	15	5-9	11-3	\N	\N	2	3	7	2nd & 7	2nd & 7 at DEN 44	DEN 44	\N	\N	\N	Fernando Mendoza 56 Yd Rush (Matt Gay Kick)	\N	CBS	Allegiant Stadium	Las Vegas, NV	https://www.espn.com/nfl/game/_/gameId/401873137/broncos-raiders
1401873136	NFL	-95 minutes	\N	LIVE	STATUS_HALFTIME	f	\N	14	6	7	13	0	2	Halftime	2026	2	15	8-6	5-9	\N	\N	3	3					\N	\N	\N	Dak Prescott 1 Yd Rush (Brandon Aubrey Kick)	\N	CBS	SoFi Stadium	Inglewood, CA	https://www.espn.com/nfl/game/_/gameId/401873136/cowboys-rams
1401873135	NFL	-50 minutes	\N	LIVE	STATUS_END_PERIOD	f	\N	22	20	0	7	0	1	End of 1st	2026	2	15	4-10	5-9	\N	\N	3	2					\N	\N	\N	Mason Taylor 4 Yd pass from Geno Smith (Jason Sanders Kick)	\N	Fox	State Farm Stadium	Glendale, AZ	https://www.espn.com/nfl/game/_/gameId/401873135/jets-cardinals
1401873140	NFL	5925 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	21	34	0	0	0	0	\N	2026	2	16	4-11	6-9	\N	\N	0	0					\N	\N	\N		\N	Prime Video	Lincoln Financial Field	Philadelphia, PA	https://www.espn.com/nfl/game/_/gameId/401873140/texans-eagles
1401873142	NFL	7140 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	7	2	0	0	0	0	\N	2026	2	16	11-4	13-2	\N	\N	0	0					\N	\N	\N		\N	Netflix	Empower Field at Mile High	Denver, CO	https://www.espn.com/nfl/game/_/gameId/401873142/bills-broncos
1401873149	NFL	9810 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	33	5	0	0	0	0	\N	2026	2	16	4-9-1	8-6	\N	\N	0	0					\N	\N	\N		\N	CBS	M&T Bank Stadium	Baltimore, MD	https://www.espn.com/nfl/game/_/gameId/401873149/browns-ravens
1401873154	NFL	10250 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	6	30	0	0	0	0	\N	2026	2	16	5-9	10-4	\N	\N	0	0					\N	\N	\N		\N	NBC	AT&T Stadium	Arlington, TX	https://www.espn.com/nfl/game/_/gameId/401873154/jaguars-cowboys
1401873156	NFL	16005 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	4	33	0	0	0	0	\N	2026	2	17	9-5	4-9-1	\N	\N	0	0					\N	\N	\N		\N	Prime Video	Paycor Stadium	Cincinnati, OH	https://www.espn.com/nfl/game/_/gameId/401873156/ravens-bengals
1401873165	NFL	19890 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	6	19	0	0	0	0	\N	2026	2	17	5-9	8-5-1	\N	\N	0	0					\N	\N	\N		\N	Fox	AT&T Stadium	Arlington, TX	https://www.espn.com/nfl/game/_/gameId/401873165/giants-cowboys
1401873157	NFL	20330 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	17	7	0	0	0	0	\N	2026	2	17	8-6	11-4	\N	\N	0	0					\N	\N	\N		\N	NBC	Gillette Stadium	Foxborough, MA	https://www.espn.com/nfl/game/_/gameId/401873157/broncos-patriots
1401856743	CFB	-20445 minutes	\N	FINAL	STATUS_FINAL	t	t	142	251	20	34	251	4	Final	2026	2	10	6-3	7-2	18	7	0	0					\N	\N	\N		\N	ESPN/Disney+	Memorial Stadium	Columbia, MO	https://www.espn.com/college-football/game/_/gameId/401856743/texas-missouri
1401856849	CFB	-20445 minutes	\N	FINAL	STATUS_FINAL	t	t	254	252	28	20	254	4	Final	2026	2	10	9-0	7-2	3	9	0	0					\N	\N	\N		\N	ABC	Rice-Eccles Stadium	Salt Lake City, UT	https://www.espn.com/college-football/game/_/gameId/401856849/byu-utah
1401858511	CFB	-19995 minutes	\N	FINAL	STATUS_FINAL	t	t	130	127	6	15	127	4	Final	2026	2	10	5-4	3-6	99	99	0	0					\N	\N	\N		\N	Peacock	Michigan Stadium	Ann Arbor, MI	https://www.espn.com/college-football/game/_/gameId/401858511/michigan-st-michigan
1401858523	CFB	-10155 minutes	\N	FINAL	STATUS_FINAL	t	t	2483	130	31	7	2483	4	Final	2026	2	11	7-3	5-5	16	99	0	0					\N	\N	\N		\N	FS1	Autzen Stadium	Eugene, OR	https://www.espn.com/college-football/game/_/gameId/401858523/michigan-oregon
1401856858	CFB	-9945 minutes	\N	FINAL	STATUS_FINAL	t	t	252	239	28	7	252	4	Final	2026	2	11	8-2	6-4	10	99	0	0					\N	\N	\N		\N	Fox	LaVell Edwards Stadium	Provo, UT	https://www.espn.com/college-football/game/_/gameId/401856858/baylor-byu
1401856885	CFB	-9915 minutes	\N	FINAL	STATUS_FINAL	t	t	99	251	21	22	251	4	Final	2026	2	11	6-4	8-2	21	6	0	0					\N	\N	\N		\N	ABC	Tiger Stadium (LA)	Baton Rouge, LA	https://www.espn.com/college-football/game/_/gameId/401856885/texas-lsu
1401856864	CFB	-9735 minutes	\N	FINAL	STATUS_FINAL	t	t	12	254	39	40	254	4	Final	2026	2	11	7-3	10-0	23	2	0	0					\N	\N	\N		\N	Fox	Casino Del Sol Stadium	Tucson, AZ	https://www.espn.com/college-football/game/_/gameId/401856864/utah-arizona
1401856866	CFB	-285 minutes	\N	FINAL	STATUS_FINAL	t	t	2305	252	29	31	252	7	Final/3OT	2026	2	12	4-7	9-2	99	10	0	0					\N	\N	\N		\N	ABC	David Booth Kansas Memorial Stadium	Lawrence, KS	https://www.espn.com/college-football/game/_/gameId/401856866/byu-kansas
1401858528	CFB	-125 minutes	\N	LIVE	STATUS_IN_PROGRESS	f	\N	130	26	3	3	0	3	4:41 - 3rd	2026	2	12	6-5	10-1	99	4	3	1					\N	\N	\N	Mateen Bhaghani 44 Yd Field Goal  	\N	CBS	Michigan Stadium	Ann Arbor, MI	https://www.espn.com/college-football/game/_/gameId/401858528/ucla-michigan
1401856755	CFB	-75 minutes	\N	LIVE	STATUS_DELAYED	f	\N	251	8	31	3	0	2	Delayed	2026	2	12	9-2	4-7	5	99	2	3					\N	\N	\N	Emmett Mosley V 17 Yd pass from Arch Manning (Gianni Spetic Kick)	\N	ESPN/Disney+	DKR-Texas Memorial Stadium	Austin, TX	https://www.espn.com/college-football/game/_/gameId/401856755/arkansas-texas
1401856872	CFB	255 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	2628	254	0	0	0	0	\N	2026	2	12	5-6	11-0	99	2	0	0					\N	\N	\N		\N	Fox	Amon G. Carter Stadium	Fort Worth, TX	https://www.espn.com/college-football/game/_/gameId/401856872/utah-tcu
1401856756	CFB	8805 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	245	251	0	0	0	0	\N	2026	2	13	4-8	10-2	99	3	0	0					\N	\N	\N		\N	ABC	Kyle Field	College Station, TX	https://www.espn.com/college-football/game/_/gameId/401856756/texas-texas-am
1401856880	CFB	8895 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	254	277	0	0	0	0	\N	2026	2	13	12-0	5-7	2	99	0	0					\N	\N	\N		\N	Fox	Rice-Eccles Stadium	Salt Lake City, UT	https://www.espn.com/college-football/game/_/gameId/401856880/west-virginia-utah
1401858540	CFB	9795 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	194	130	0	0	0	0	\N	2026	2	13	8-4	6-6	21	99	0	0					\N	\N	\N		\N	Fox	Ohio Stadium	Columbus, OH	https://www.espn.com/college-football/game/_/gameId/401858540/michigan-ohio-state
1401856876	CFB	10005 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	252	2132	0	0	0	0	\N	2026	2	13	10-2	6-6	10	99	0	0					\N	\N	\N		\N	Fox	LaVell Edwards Stadium	Provo, UT	https://www.espn.com/college-football/game/_/gameId/401856876/cincinnati-byu
1401869533	CFB	18915 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	254	2641	0	0	0	0	\N	2026	2	14	13-0	11-2	2	9	0	0					\N	\N	\N		Edward Jones Big 12 Championship	ABC	AT&T Stadium	Arlington, TX	https://www.espn.com/college-football/game/_/gameId/401869533/texas-tech-utah
1401869545	CFB	20115 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	61	251	0	0	0	0	\N	2026	2	14	12-1	10-3	1	3	0	0					\N	\N	\N		SEC Championship	ABC	Mercedes-Benz Stadium	Atlanta, GA	https://www.espn.com/college-football/game/_/gameId/401869545/texas-georgia
1401874295	CFB	39075 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	252	84	0	0	0	0	\N	2026	3	1	11-2	11-3	8	9	0	0					\N	\N	\N		College Football Playoff First Round Game	ESPN	LaVell Edwards Stadium	Provo, UT	https://www.espn.com/college-football/game/_/gameId/401874295/indiana-byu
1401874297	CFB	40245 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	251	68	0	0	0	0	\N	2026	3	1	11-3	11-3	5	12	0	0					\N	\N	\N		College Football Playoff First Round Game	TNT	DKR-Texas Memorial Stadium	Austin, TX	https://www.espn.com/college-football/game/_/gameId/401874297/boise-st-texas
1401874299	CFB	56325 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	254	2390	0	0	0	0	\N	2026	3	1	13-0	12-2	2	7	0	0					\N	\N	\N		College Football Playoff Quarterfinal at the Vrbo Fiesta Bowl	TNT	State Farm Stadium	Glendale, AZ	https://www.espn.com/college-football/game/_/gameId/401874299/miami-utah
1401892935	NHL	-10215 minutes	\N	FINAL	STATUS_FINAL	t	t	16	20	6	2	16	3	Final	2027	2	0	14-18-2	18-11-4	\N	\N	0	0					\N	\N	\N		\N	ESPN+	PPG Paints Arena	Pittsburgh, PA	https://www.espn.com/nhl/game/_/gameId/401892935/lightning-penguins
1401892936	NHL	-10215 minutes	\N	FINAL	STATUS_FINAL	t	t	29	7	2	8	7	3	Final	2027	2	0	14-17-1	26-4-3	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Nationwide Arena	Columbus, OH	https://www.espn.com/nhl/game/_/gameId/401892936/hurricanes-blue-jackets
1401892938	NHL	-10155 minutes	\N	FINAL	STATUS_FINAL	t	t	27	124292	2	8	124292	3	Final	2027	2	0	17-10-7	15-13-4	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Bridgestone Arena	Nashville, TN	https://www.espn.com/nhl/game/_/gameId/401892938/kraken-predators
1401892947	NHL	-7335 minutes	\N	FINAL	STATUS_FINAL	t	t	20	3	4	3	20	4	Final/OT	2027	2	0	19-11-4	14-18-4	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Benchmark International Arena	Tampa, FL	https://www.espn.com/nhl/game/_/gameId/401892947/flames-lightning
1401892951	NHL	-7335 minutes	\N	FINAL	STATUS_FINAL	t	t	29	124292	4	3	29	4	Final/OT	2027	2	0	15-17-1	15-13-5	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Nationwide Arena	Columbus, OH	https://www.espn.com/nhl/game/_/gameId/401892951/kraken-blue-jackets
1401892955	NHL	-5895 minutes	\N	FINAL	STATUS_FINAL	t	t	13	27	1	5	27	3	Final	2027	2	0	18-16-2	18-10-7	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Madison Square Garden	New York, NY	https://www.espn.com/nhl/game/_/gameId/401892955/predators-rangers
1401892964	NHL	-4455 minutes	\N	FINAL	STATUS_FINAL	t	t	21	20	1	5	20	3	Final	2027	2	0	12-19-6	20-11-4	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Scotiabank Arena	Toronto, ON, Canada	https://www.espn.com/nhl/game/_/gameId/401892964/lightning-maple-leafs
1401892966	NHL	-4455 minutes	\N	FINAL	STATUS_FINAL	t	t	29	8	6	5	29	5	Final/SO	2027	2	0	16-17-1	14-16-3	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Nationwide Arena	Columbus, OH	https://www.espn.com/nhl/game/_/gameId/401892966/kings-blue-jackets
1401892971	NHL	-3135 minutes	\N	FINAL	STATUS_FINAL	t	t	5	20	4	1	5	3	Final	2027	2	0	13-18-5	20-12-4	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Little Caesars Arena	Detroit, MI	https://www.espn.com/nhl/game/_/gameId/401892971/lightning-red-wings
1401892974	NHL	-3015 minutes	\N	FINAL	STATUS_FINAL	t	t	11	27	2	3	27	3	Final	2027	2	0	27-10-0	19-10-7	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Prudential Center	Newark, NJ	https://www.espn.com/nhl/game/_/gameId/401892974/predators-devils
1401892980	NHL	-1575 minutes	\N	FINAL	STATUS_FINAL	t	t	15	29	3	4	29	4	Final/OT	2027	2	0	15-17-7	17-17-1	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Xfinity Mobile Arena	Philadelphia, PA	https://www.espn.com/nhl/game/_/gameId/401892980/blue-jackets-flyers
1401892989	NHL	-105 minutes	\N	LIVE	STATUS_IN_PROGRESS	f	\N	27	28	1	2	0	3	12:20 - 3rd	2027	2	0	19-10-8	19-15-5	\N	\N	0	0					\N	\N	\N	Ryan O'Reilly Goal (13) Snap Shot, assists: none	\N	ESPN+	Bridgestone Arena	Nashville, TN	https://www.espn.com/nhl/game/_/gameId/401892989/jets-predators
1401892983	NHL	-70 minutes	\N	LIVE	STATUS_IN_PROGRESS	f	\N	20	19	0	1	0	2	7:35 - 2nd	2027	2	0	20-12-5	21-14-4	\N	\N	0	0					\N	\N	\N	Pius Suter Goal (8) Batted, assists: Alexey Toropchenko (5), Aleksanteri Kaskimaki (7)	\N	TNT/truTV	Benchmark International Arena	Tampa, FL	https://www.espn.com/nhl/game/_/gameId/401892983/blues-lightning
1401892987	NHL	-45 minutes	\N	LIVE	STATUS_END_PERIOD	f	\N	29	10	0	1	0	1	End of 1st	2027	2	0	18-17-1	18-12-8	\N	\N	0	0					\N	\N	\N	Dylan Larkin Goal (8) Snap Shot, assists: Lane Hutson (29), Oliver Kapanen (6)	\N	ESPN+	Nationwide Arena	Columbus, OH	https://www.espn.com/nhl/game/_/gameId/401892987/canadiens-blue-jackets
1401892994	NHL	5565 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	26	20	0	0	0	0	\N	2027	2	0	21-11-5	20-12-5	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Amerant Bank Arena	Sunrise, FL	https://www.espn.com/nhl/game/_/gameId/401892994
1401893000	NHL	5625 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	27	5	0	0	0	0	\N	2027	2	0	19-10-8	14-18-5	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Bridgestone Arena	Nashville, TN	https://www.espn.com/nhl/game/_/gameId/401893000/red-wings-predators
1401892998	NHL	5685 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	23	29	0	0	0	0	\N	2027	2	0	19-15-0	18-17-1	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Capital One Arena	Washington, DC	https://www.espn.com/nhl/game/_/gameId/401892998/blue-jackets-capitals
1401893006	NHL	7005 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	29	6	0	0	0	0	\N	2027	2	0	18-17-1	27-8-4	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Nationwide Arena	Columbus, OH	https://www.espn.com/nhl/game/_/gameId/401893006/oilers-blue-jackets
1401893014	NHL	8505 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	26	27	0	0	0	0	\N	2027	2	0	21-11-5	19-10-8	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Amerant Bank Arena	Sunrise, FL	https://www.espn.com/nhl/game/_/gameId/401893014/predators-panthers
1401893016	NHL	8505 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	7	20	0	0	0	0	\N	2027	2	0	27-6-3	20-12-5	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Lenovo Center	Raleigh, NC	https://www.espn.com/nhl/game/_/gameId/401893016/lightning-hurricanes
1401893019	NHL	9945 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	10	29	0	0	0	0	\N	2027	2	0	18-12-8	18-17-1	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Bell Centre	Montreal, QC, Canada	https://www.espn.com/nhl/game/_/gameId/401893019/blue-jackets-canadiens
1401893021	NHL	9945 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	20	27	0	0	0	0	\N	2027	2	0	20-12-5	19-10-8	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Benchmark International Arena	Tampa, FL	https://www.espn.com/nhl/game/_/gameId/401893021/predators-lightning
1401893037	NHL	12525 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	20	10	0	0	0	0	\N	2027	2	0	20-12-5	18-12-8	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Benchmark International Arena	Tampa, FL	https://www.espn.com/nhl/game/_/gameId/401893037/canadiens-lightning
1401893038	NHL	12525 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	29	23	0	0	0	0	\N	2027	2	0	18-17-1	19-15-0	\N	\N	0	0					\N	\N	\N		\N	ESPN+	Nationwide Arena	Columbus, OH	https://www.espn.com/nhl/game/_/gameId/401893038/capitals-blue-jackets
1000761919	MLS	-10460 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	18267	10739	1	0	18267	2	FT	2026	13846	0	12-10-11	13-8-12	\N	\N	0	0					\N	\N	\N		\N		TQL Stadium	Cincinnati, Ohio, USA	https://www.espn.com/soccer/match/_/gameId/761919/philadelphia-union-fc-cincinnati
1000761926	MLS	-10400 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	21812	22529	0	1	22529	2	FT	2026	13846	0	14-9-10	9-11-13	\N	\N	0	0					\N	\N	\N		\N		Energizer Park	St. Louis, Missouri, USA	https://www.espn.com/soccer/match/_/gameId/761926/san-diego-fc-st-louis-city-sc
1000761928	MLS	-10400 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	186	185	1	1	0	2	FT	2026	13846	0	6-5-22	15-10-8	\N	\N	0	0					\N	\N	\N		\N		Sporting Park	Kansas City, Kansas, USA	https://www.espn.com/soccer/match/_/gameId/761928/fc-dallas-sporting-kansas-city
1000761929	MLS	-10280 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	191	4771	2	1	191	2	FT	2026	13846	0	14-10-9	12-6-15	\N	\N	0	0					\N	\N	\N		\N		PayPal Park	San Jose, California, USA	https://www.espn.com/soccer/match/_/gameId/761929/real-salt-lake-san-jose-earthquakes
1000761920	MLS	-8810 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	18986	190	3	2	18986	2	FT	2026	13846	0	22-8-3	11-6-16	\N	\N	0	0					\N	\N	\N		\N		GEODIS Park	Nashville, Tennessee, USA	https://www.espn.com/soccer/match/_/gameId/761920/red-bull-new-york-nashville-sc
1401933555	MLS	-5960 minutes	\N	FINAL	STATUS_FINAL_PEN	t	t	9726	4771	1	1	4771	5	FT-Pens	2026	13843	0	\N	\N	\N	\N	0	0					\N	\N	\N		Real Salt Lake win 4-2 on penalties		Lumen Field	Seattle, Washington, USA	https://www.espn.com/soccer/match/_/gameId/401933555/real-salt-lake-seattle-sounders-fc
1000761937	MLS	-200 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	18267	18986	0	2	18986	2	FT	2026	13846	0	12-10-12	23-8-3	\N	\N	0	0					\N	\N	\N		\N		TQL Stadium	Cincinnati, Ohio, USA	https://www.espn.com/soccer/match/_/gameId/761937/nashville-sc-fc-cincinnati
1000761941	MLS	-200 minutes	\N	FINAL	STATUS_FULL_TIME	t	t	10739	7318	4	1	10739	2	FT	2026	13846	0	14-8-12	9-12-13	\N	\N	0	0					\N	\N	\N		\N		Subaru Park	Chester, Pennsylvania, USA	https://www.espn.com/soccer/match/_/gameId/761941/toronto-fc-philadelphia-union
1000761945	MLS	-92 minutes	\N	LIVE	STATUS_SECOND_HALF	f	\N	17362	191	1	1	0	2	75'	2026	13846	0	11-11-12	14-10-10	\N	\N	0	0					\N	\N	\N	Goal! Minnesota United FC 1, San Jose Earthquakes 1. Tomás Chancalay (Minnesota United FC) right footed shot from the centre of the box to the bottom right corner. Assisted by Joaquín Pereyra following a fast break.	\N		Allianz Field	Saint Paul, Minnesota, USA	https://www.espn.com/soccer/match/_/gameId/761945/san-jose-earthquakes-minnesota-united-fc
1000761944	MLS	-50 minutes	\N	LIVE	STATUS_HALFTIME	f	\N	6077	21812	0	0	0	1	HT	2026	13846	0	14-9-11	15-9-10	\N	\N	0	0					\N	\N	\N		\N		Shell Energy Stadium	Houston, Texas, USA	https://www.espn.com/soccer/match/_/gameId/761944/st-louis-city-sc-houston-dynamo-fc
1000761943	MLS	-35 minutes	\N	LIVE	STATUS_FIRST_HALF	f	\N	185	184	0	0	0	1	35'	2026	13846	0	16-10-8	12-7-15	\N	\N	0	0					\N	\N	\N		\N		Toyota Stadium	Toyota Stadium, USA	https://www.espn.com/soccer/match/_/gameId/761943/colorado-rapids-fc-dallas
1401933535	MLS	17290 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	12011	18267	0	0	0	0	\N	2026	13844	0	\N	\N	\N	\N	0	0					\N	\N	\N		\N		Inter&Co Stadium	Orlando, Florida, USA	https://www.espn.com/soccer/match/_/gameId/401933535/fc-cincinnati-orlando-city-sc
1401933733	MLS	19840 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	189	10739	0	0	0	0	\N	2026	13842	0	\N	\N	\N	\N	0	0					\N	\N	\N		NE leads series 1-0		Gillette Stadium	Foxborough, Massachusetts, USA	https://www.espn.com/soccer/match/_/gameId/401933733/philadelphia-union-new-england-revolution
1401933732	MLS	19960 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	185	9723	0	0	0	0	\N	2026	13838	0	\N	\N	\N	\N	0	0					\N	\N	\N		DAL leads series 1-0		Toyota Stadium	Toyota Stadium, USA	https://www.espn.com/soccer/match/_/gameId/401933732/portland-timbers-fc-dallas
1401933731	MLS	21400 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	18986	18267	0	0	0	0	\N	2026	13839	0	\N	\N	\N	\N	0	0					\N	\N	\N		CIN leads series 1-0		GEODIS Park	Nashville, Tennessee, USA	https://www.espn.com/soccer/match/_/gameId/401933731/fc-cincinnati-nashville-sc
1401933729	MLS	21670 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	9727	4771	0	0	0	0	\N	2026	13836	0	\N	\N	\N	\N	0	0					\N	\N	\N		VAN leads series 1-0		BC Place	Vancouver, Canada	https://www.espn.com/soccer/match/_/gameId/401933729/real-salt-lake-vancouver-whitecaps
1401933728	MLS	23095 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	21812	18966	0	0	0	0	\N	2026	13837	0	\N	\N	\N	\N	0	0					\N	\N	\N		STL leads series 1-0		Energizer Park	St. Louis, Missouri, USA	https://www.espn.com/soccer/match/_/gameId/401933728/lafc-st-louis-city-sc
1401933738	MLS	24640 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	191	6077	0	0	0	0	\N	2026	13835	0	\N	\N	\N	\N	0	0					\N	\N	\N		SJ leads series 1-0		PayPal Park	San Jose, California, USA	https://www.espn.com/soccer/match/_/gameId/401933738/houston-dynamo-fc-san-jose-earthquakes
1401817035	MLB	-7060 minutes	\N	POSTPONED	STATUS_POSTPONED	f	\N	1	14	0	0	0	1	Postponed	2026	2	0	79-82	79-83	\N	\N	0	0					\N	\N	\N		Rain - Makeup date Sep 23	MLB.TV	Oriole Park at Camden Yards	Baltimore, Maryland	https://www.espn.com/mlb/game/_/gameId/401817035/blue-jays-orioles
1401817032	MLB	-7055 minutes	\N	FINAL	STATUS_FINAL	t	t	22	8	6	4	22	9	Final	2026	2	0	87-70	98-59	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Citizens Bank Park	Philadelphia, Pennsylvania	https://www.espn.com/mlb/game/_/gameId/401817032/brewers-phillies
1401817034	MLB	-7030 minutes	\N	FINAL	STATUS_FINAL	t	t	10	30	1	6	30	9	Final	2026	2	0	90-67	96-61	\N	\N	0	0					\N	\N	\N		Doubleheader - Game 2	MLB.TV/TBS	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401817034/rays-yankees
1401923610	MLB	-5920 minutes	\N	FINAL	STATUS_FINAL	t	t	1	14	4	2	1	9	Final	2026	2	0	77-81	77-81	\N	\N	0	0					\N	\N	\N		Doubleheader - Game 1 - Makeup from Sep 22	MLB.TV	Oriole Park at Camden Yards	Baltimore, Maryland	https://www.espn.com/mlb/game/_/gameId/401923610/blue-jays-orioles
1401817050	MLB	-5620 minutes	\N	FINAL	STATUS_FINAL	t	t	1	14	4	2	1	9	Final	2026	2	0	78-81	77-82	\N	\N	0	0					\N	\N	\N		Doubleheader - Game 2	MLB.TV	Oriole Park at Camden Yards	Baltimore, Maryland	https://www.espn.com/mlb/game/_/gameId/401817050/blue-jays-orioles
1401817047	MLB	-5615 minutes	\N	FINAL	STATUS_FINAL	t	t	22	8	1	4	8	9	Final	2026	2	0	87-71	99-59	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Citizens Bank Park	Philadelphia, Pennsylvania	https://www.espn.com/mlb/game/_/gameId/401817047/brewers-phillies
1401817049	MLB	-5590 minutes	\N	FINAL	STATUS_FINAL	t	t	10	30	9	2	10	9	Final	2026	2	0	91-67	96-62	\N	\N	0	0					\N	\N	\N		\N	MLB.TV/Prime Video	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401817049/rays-yankees
1401817062	MLB	-4210 minutes	\N	FINAL	STATUS_FINAL	t	t	22	8	1	5	8	9	Final	2026	2	0	87-72	100-59	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Citizens Bank Park	Philadelphia, Pennsylvania	https://www.espn.com/mlb/game/_/gameId/401817062/brewers-phillies
1401817064	MLB	-4150 minutes	\N	FINAL	STATUS_FINAL	t	t	10	30	6	4	10	9	Final	2026	2	0	92-67	96-63	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401817064/rays-yankees
1401817088	MLB	-2890 minutes	\N	FINAL	STATUS_FINAL	t	t	10	1	2	10	1	9	Final	2026	2	0	92-68	79-81	\N	\N	0	0					\N	\N	\N		Doubleheader - Game 1 - Rescheduled from Sep. 26	MLB.TV	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401817088/orioles-yankees
1401817078	MLB	-2735 minutes	\N	FINAL	STATUS_FINAL	t	t	22	30	0	2	30	9	Final	2026	2	0	87-73	97-63	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Citizens Bank Park	Philadelphia, Pennsylvania	https://www.espn.com/mlb/game/_/gameId/401817078/rays-phillies
1401817075	MLB	-2708 minutes	\N	FINAL	STATUS_FINAL	t	t	14	17	6	5	14	9	Final	2026	2	0	78-82	74-86	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Rogers Centre	Toronto, Ontario	https://www.espn.com/mlb/game/_/gameId/401817075/reds-blue-jays
1401817073	MLB	-2685 minutes	\N	FINAL	STATUS_FINAL	t	t	10	1	6	3	10	9	Final	2026	2	0	93-68	79-82	\N	\N	0	0					\N	\N	\N		Doubleheader - Game 2	MLB.TV	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401817073/orioles-yankees
1401817090	MLB	-1508 minutes	\N	FINAL	STATUS_FINAL	t	t	14	17	1	5	17	9	Final	2026	2	0	78-83	75-86	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Rogers Centre	Toronto, Ontario	https://www.espn.com/mlb/game/_/gameId/401817090/reds-blue-jays
1401817093	MLB	-1260 minutes	\N	FINAL	STATUS_FINAL	t	t	22	30	1	12	30	9	Final	2026	2	0	87-74	98-63	\N	\N	0	0					\N	\N	\N		\N	MLB.TV/Fox	Citizens Bank Park	Philadelphia, Pennsylvania	https://www.espn.com/mlb/game/_/gameId/401817093/rays-phillies
1401817103	MLB	-190 minutes	\N	CANCELED	STATUS_CANCELED	f	\N	10	1	0	0	0	1	Canceled	2026	2	0	93-68	79-82	\N	\N	0	0					\N	\N	\N		\N	MLB.TV	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401817103/orioles-yankees
1401817108	MLB	-100 minutes	\N	LIVE	STATUS_IN_PROGRESS	f	\N	22	30	7	1	0	6	Top 6th	2026	2	0	88-74	98-64	\N	\N	0	0					2	1	1	Sosa homered to right (351 feet).	\N	MLB.TV	Citizens Bank Park	Philadelphia, Pennsylvania	https://www.espn.com/mlb/game/_/gameId/401817108/rays-phillies
1401817105	MLB	-70 minutes	\N	LIVE	STATUS_RAIN_DELAY	f	\N	14	17	4	1	0	3	Rain Delay, Bot 3rd	2026	2	0	79-83	75-87	\N	\N	0	0					0	0	2	Schneider grounded out to third, Bateman scored, Okamoto to third.	\N	MLB.TV	Rogers Centre	Toronto, Ontario	https://www.espn.com/mlb/game/_/gameId/401817105/reds-blue-jays
1401907965	MLB	2745 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	15	22	0	0	0	0	\N	2026	3	0	94-68	88-74	\N	\N	0	0					\N	\N	\N		NLWC - Game 1	NBC	Truist Park	Atlanta, Georgia	https://www.espn.com/mlb/game/_/gameId/401907965/phillies-braves
1401907924	MLB	3105 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	10	2	0	0	0	0	\N	2026	3	0	93-68	87-75	\N	\N	0	0					\N	\N	\N		ALWC - Game 1	NBC	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401907924/red-sox-yankees
1401907972	MLB	4185 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	15	22	0	0	0	0	\N	2026	3	0	94-68	88-74	\N	\N	0	0					\N	\N	\N		NLWC - Game 2	NBC	Truist Park	Atlanta, Georgia	https://www.espn.com/mlb/game/_/gameId/401907972/phillies-braves
1401907963	MLB	4545 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	10	2	0	0	0	0	\N	2026	3	0	93-68	87-75	\N	\N	0	0					\N	\N	\N		ALWC - Game 2	NBC	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401907963/red-sox-yankees
1401907973	MLB	5985 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	15	22	0	0	0	0	\N	2026	3	0	94-68	88-74	\N	\N	0	0					\N	\N	\N		NLWC - Game 3	NBC/Peacock	Truist Park	Atlanta, Georgia	https://www.espn.com/mlb/game/_/gameId/401907973/phillies-braves
1401907985	MLB	8775 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	30	10	0	0	0	0	\N	2026	3	0	98-64	93-68	\N	\N	0	0					\N	\N	\N		ALDS - Game 1	TBS/truTV	Tropicana Field	St. Petersburg, Florida	https://www.espn.com/mlb/game/_/gameId/401907985/yankees-rays
1401907986	MLB	11745 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	30	10	0	0	0	0	\N	2026	3	0	98-64	93-68	\N	\N	0	0					\N	\N	\N		ALDS - Game 2	TBS/truTV	Tropicana Field	St. Petersburg, Florida	https://www.espn.com/mlb/game/_/gameId/401907986/yankees-rays
1401907987	MLB	14625 minutes	\N	SCHEDULED	STATUS_SCHEDULED	f	\N	10	30	0	0	0	0	\N	2026	3	0	93-68	98-64	\N	\N	0	0					\N	\N	\N		ALDS - Game 3	TBS/truTV	Yankee Stadium	Bronx, New York	https://www.espn.com/mlb/game/_/gameId/401907987/rays-yankees
\.
COPY seed_spreads (game_id, spread_text) FROM stdin;
1401873149	BAL -3
1401873154	JAX -3.5
1401873156	CIN -7
1401873165	DAL -2.5
1401873157	DEN -3
1401874299	MIA -1.5
1401893000	NSH -135
1401892998	WSH -185
1401893006	EDM -162
\.
COPY seed_game_stats (game_id, team_id, stat_type, stat_value) FROM stdin;
1401873085	33	completionAttempts	13/27
1401873085	33	defensiveTouchdowns	0
1401873085	33	firstDowns	18
1401873085	33	firstDownsPassing	8
1401873085	33	firstDownsPenalty	1
1401873085	33	firstDownsRushing	9
1401873085	33	fourthDownEff	1-1
1401873085	33	fumblesLost	0
1401873085	33	interceptions	0
1401873085	33	netPassingYards	251
1401873085	33	possessionTime	28:33
1401873085	33	redZoneAttempts	1-4
1401873085	33	rushingAttempts	34
1401873085	33	rushingYards	128
1401873085	33	sacksYardsLost	0-0
1401873085	33	thirdDownEff	2-12
1401873085	33	totalDrives	12
1401873085	33	totalOffensivePlays	61
1401873085	33	totalPenaltiesYards	4-35
1401873085	33	totalYards	379
1401873085	33	turnovers	0
1401873085	33	yardsPerPass	9.3
1401873085	33	yardsPerPlay	6.2
1401873085	33	yardsPerRushAttempt	3.8
1401873085	34	completionAttempts	26/42
1401873085	34	defensiveTouchdowns	0
1401873085	34	firstDowns	23
1401873085	34	firstDownsPassing	17
1401873085	34	firstDownsPenalty	2
1401873085	34	firstDownsRushing	4
1401873085	34	fourthDownEff	0-1
1401873085	34	fumblesLost	0
1401873085	34	interceptions	0
1401873085	34	netPassingYards	310
1401873085	34	possessionTime	36:57
1401873085	34	redZoneAttempts	1-3
1401873085	34	rushingAttempts	26
1401873085	34	rushingYards	75
1401873085	34	sacksYardsLost	8-36
1401873085	34	thirdDownEff	8-18
1401873085	34	totalDrives	12
1401873085	34	totalOffensivePlays	76
1401873085	34	totalPenaltiesYards	2-10
1401873085	34	totalYards	385
1401873085	34	turnovers	0
1401873085	34	yardsPerPass	6.2
1401873085	34	yardsPerPlay	5.1
1401873085	34	yardsPerRushAttempt	2.9
1401873103	7	completionAttempts	24/29
1401873103	7	defensiveTouchdowns	0
1401873103	7	firstDowns	28
1401873103	7	firstDownsPassing	14
1401873103	7	firstDownsPenalty	3
1401873103	7	firstDownsRushing	11
1401873103	7	fourthDownEff	1-2
1401873103	7	fumblesLost	0
1401873103	7	interceptions	0
1401873103	7	netPassingYards	264
1401873103	7	possessionTime	37:23
1401873103	7	redZoneAttempts	5-5
1401873103	7	rushingAttempts	40
1401873103	7	rushingYards	133
1401873103	7	sacksYardsLost	1-8
1401873103	7	thirdDownEff	9-13
1401873103	7	totalDrives	10
1401873103	7	totalOffensivePlays	70
1401873103	7	totalPenaltiesYards	6-41
1401873103	7	totalYards	397
1401873103	7	turnovers	0
1401873103	7	yardsPerPass	8.8
1401873103	7	yardsPerPlay	5.7
1401873103	7	yardsPerRushAttempt	3.3
1401873103	15	completionAttempts	15/25
1401873103	15	defensiveTouchdowns	0
1401873103	15	firstDowns	13
1401873103	15	firstDownsPassing	8
1401873103	15	firstDownsPenalty	2
1401873103	15	firstDownsRushing	3
1401873103	15	fourthDownEff	1-2
1401873103	15	fumblesLost	0
1401873103	15	interceptions	0
1401873103	15	netPassingYards	125
1401873103	15	possessionTime	22:37
1401873103	15	redZoneAttempts	0-0
1401873103	15	rushingAttempts	18
1401873103	15	rushingYards	52
1401873103	15	sacksYardsLost	4-37
1401873103	15	thirdDownEff	1-10
1401873103	15	totalDrives	9
1401873103	15	totalOffensivePlays	47
1401873103	15	totalPenaltiesYards	7-85
1401873103	15	totalYards	177
1401873103	15	turnovers	0
1401873103	15	yardsPerPass	4.3
1401873103	15	yardsPerPlay	3.8
1401873103	15	yardsPerRushAttempt	2.9
1401873107	23	completionAttempts	20/29
1401873107	23	defensiveTouchdowns	0
1401873107	23	firstDowns	16
1401873107	23	firstDownsPassing	12
1401873107	23	firstDownsPenalty	0
1401873107	23	firstDownsRushing	4
1401873107	23	fourthDownEff	0-1
1401873107	23	fumblesLost	0
1401873107	23	interceptions	1
1401873107	23	netPassingYards	286
1401873107	23	possessionTime	28:48
1401873107	23	redZoneAttempts	1-5
1401873107	23	rushingAttempts	28
1401873107	23	rushingYards	64
1401873107	23	sacksYardsLost	0-0
1401873107	23	thirdDownEff	8-15
1401873107	23	totalDrives	8
1401873107	23	totalOffensivePlays	57
1401873107	23	totalPenaltiesYards	10-68
1401873107	23	totalYards	350
1401873107	23	turnovers	1
1401873107	23	yardsPerPass	9.9
1401873107	23	yardsPerPlay	6.1
1401873107	23	yardsPerRushAttempt	2.3
1401873107	34	completionAttempts	25/39
1401873107	34	defensiveTouchdowns	0
1401873107	34	firstDowns	21
1401873107	34	firstDownsPassing	13
1401873107	34	firstDownsPenalty	3
1401873107	34	firstDownsRushing	5
1401873107	34	fourthDownEff	0-0
1401873107	34	fumblesLost	0
1401873107	34	interceptions	1
1401873107	34	netPassingYards	229
1401873107	34	possessionTime	31:12
1401873107	34	redZoneAttempts	1-3
1401873107	34	rushingAttempts	19
1401873107	34	rushingYards	58
1401873107	34	sacksYardsLost	1-9
1401873107	34	thirdDownEff	4-9
1401873107	34	totalDrives	8
1401873107	34	totalOffensivePlays	59
1401873107	34	totalPenaltiesYards	4-25
1401873107	34	totalYards	287
1401873107	34	turnovers	1
1401873107	34	yardsPerPass	5.7
1401873107	34	yardsPerPlay	4.9
1401873107	34	yardsPerRushAttempt	3.1
1401873108	6	completionAttempts	18/27
1401873108	6	defensiveTouchdowns	0
1401873108	6	firstDowns	15
1401873108	6	firstDownsPassing	12
1401873108	6	firstDownsPenalty	0
1401873108	6	firstDownsRushing	3
1401873108	6	fourthDownEff	2-2
1401873108	6	fumblesLost	1
1401873108	6	interceptions	2
1401873108	6	netPassingYards	200
1401873108	6	possessionTime	28:36
1401873108	6	redZoneAttempts	0-2
1401873108	6	rushingAttempts	27
1401873108	6	rushingYards	76
1401873108	6	sacksYardsLost	2-13
1401873108	6	thirdDownEff	6-13
1401873108	6	totalDrives	8
1401873108	6	totalOffensivePlays	56
1401873108	6	totalPenaltiesYards	8-30
1401873108	6	totalYards	276
1401873108	6	turnovers	3
1401873108	6	yardsPerPass	6.9
1401873108	6	yardsPerPlay	4.9
1401873108	6	yardsPerRushAttempt	2.8
1401873108	26	completionAttempts	10/14
1401873108	26	defensiveTouchdowns	0
1401873108	26	firstDowns	22
1401873108	26	firstDownsPassing	7
1401873108	26	firstDownsPenalty	3
1401873108	26	firstDownsRushing	12
1401873108	26	fourthDownEff	1-1
1401873108	26	fumblesLost	0
1401873108	26	interceptions	0
1401873108	26	netPassingYards	128
1401873108	26	possessionTime	31:24
1401873108	26	redZoneAttempts	4-6
1401873108	26	rushingAttempts	41
1401873108	26	rushingYards	208
1401873108	26	sacksYardsLost	1-9
1401873108	26	thirdDownEff	4-9
1401873108	26	totalDrives	8
1401873108	26	totalOffensivePlays	56
1401873108	26	totalPenaltiesYards	3-14
1401873108	26	totalYards	336
1401873108	26	turnovers	0
1401873108	26	yardsPerPass	8.5
1401873108	26	yardsPerPlay	6.0
1401873108	26	yardsPerRushAttempt	5.1
1401873112	7	completionAttempts	24/37
1401873112	7	defensiveTouchdowns	0
1401873112	7	firstDowns	22
1401873112	7	firstDownsPassing	16
1401873112	7	firstDownsPenalty	2
1401873112	7	firstDownsRushing	4
1401873112	7	fourthDownEff	0-1
1401873112	7	fumblesLost	0
1401873112	7	interceptions	1
1401873112	7	netPassingYards	295
1401873112	7	possessionTime	28:29
1401873112	7	redZoneAttempts	1-2
1401873112	7	rushingAttempts	21
1401873112	7	rushingYards	60
1401873112	7	sacksYardsLost	3-19
1401873112	7	thirdDownEff	2-11
1401873112	7	totalDrives	13
1401873112	7	totalOffensivePlays	61
1401873112	7	totalPenaltiesYards	5-91
1401873112	7	totalYards	355
1401873112	7	turnovers	1
1401873112	7	yardsPerPass	7.4
1401873112	7	yardsPerPlay	5.8
1401873112	7	yardsPerRushAttempt	2.9
1401873112	20	completionAttempts	20/39
1401873112	20	defensiveTouchdowns	0
1401873112	20	firstDowns	18
1401873112	20	firstDownsPassing	7
1401873112	20	firstDownsPenalty	2
1401873112	20	firstDownsRushing	9
1401873112	20	fourthDownEff	1-1
1401873112	20	fumblesLost	0
1401873112	20	interceptions	0
1401873112	20	netPassingYards	170
1401873112	20	possessionTime	31:31
1401873112	20	redZoneAttempts	1-4
1401873112	20	rushingAttempts	30
1401873112	20	rushingYards	129
1401873112	20	sacksYardsLost	1-1
1401873112	20	thirdDownEff	3-15
1401873112	20	totalDrives	13
1401873112	20	totalOffensivePlays	70
1401873112	20	totalPenaltiesYards	5-56
1401873112	20	totalYards	299
1401873112	20	turnovers	0
1401873112	20	yardsPerPass	4.3
1401873112	20	yardsPerPlay	4.3
1401873112	20	yardsPerRushAttempt	4.3
1401873113	28	completionAttempts	12/17
1401873113	28	defensiveTouchdowns	0
1401873113	28	firstDowns	17
1401873113	28	firstDownsPassing	3
1401873113	28	firstDownsPenalty	0
1401873113	28	firstDownsRushing	14
1401873113	28	fourthDownEff	1-1
1401873113	28	fumblesLost	0
1401873113	28	interceptions	0
1401873113	28	netPassingYards	65
1401873113	28	possessionTime	30:22
1401873113	28	redZoneAttempts	2-5
1401873113	28	rushingAttempts	36
1401873113	28	rushingYards	252
1401873113	28	sacksYardsLost	3-14
1401873113	28	thirdDownEff	6-13
1401873113	28	totalDrives	9
1401873113	28	totalOffensivePlays	56
1401873113	28	totalPenaltiesYards	6-48
1401873113	28	totalYards	317
1401873113	28	turnovers	0
1401873113	28	yardsPerPass	3.3
1401873113	28	yardsPerPlay	5.7
1401873113	28	yardsPerRushAttempt	7.0
1401873113	34	completionAttempts	33/51
1401873113	34	defensiveTouchdowns	0
1401873113	34	firstDowns	21
1401873113	34	firstDownsPassing	14
1401873113	34	firstDownsPenalty	2
1401873113	34	firstDownsRushing	5
1401873113	34	fourthDownEff	2-2
1401873113	34	fumblesLost	0
1401873113	34	interceptions	1
1401873113	34	netPassingYards	253
1401873113	34	possessionTime	37:06
1401873113	34	redZoneAttempts	1-4
1401873113	34	rushingAttempts	27
1401873113	34	rushingYards	80
1401873113	34	sacksYardsLost	1-11
1401873113	34	thirdDownEff	12-21
1401873113	34	totalDrives	10
1401873113	34	totalOffensivePlays	79
1401873113	34	totalPenaltiesYards	7-35
1401873113	34	totalYards	333
1401873113	34	turnovers	1
1401873113	34	yardsPerPass	4.9
1401873113	34	yardsPerPlay	4.2
1401873113	34	yardsPerRushAttempt	3.0
1401873116	27	completionAttempts	35/47
1401873116	27	defensiveTouchdowns	1
1401873116	27	firstDowns	23
1401873116	27	firstDownsPassing	15
1401873116	27	firstDownsPenalty	1
1401873116	27	firstDownsRushing	7
1401873116	27	fourthDownEff	3-4
1401873116	27	fumblesLost	1
1401873116	27	interceptions	0
1401873116	27	netPassingYards	268
1401873116	27	possessionTime	35:07
1401873116	27	redZoneAttempts	4-4
1401873116	27	rushingAttempts	21
1401873116	27	rushingYards	72
1401873116	27	sacksYardsLost	6-38
1401873116	27	thirdDownEff	5-14
1401873116	27	totalDrives	10
1401873116	27	totalOffensivePlays	74
1401873116	27	totalPenaltiesYards	7-50
1401873116	27	totalYards	340
1401873116	27	turnovers	1
1401873116	27	yardsPerPass	5.1
1401873116	27	yardsPerPlay	4.6
1401873116	27	yardsPerRushAttempt	3.4
1401873116	33	completionAttempts	19/29
1401873116	33	defensiveTouchdowns	0
1401873116	33	firstDowns	19
1401873116	33	firstDownsPassing	13
1401873116	33	firstDownsPenalty	3
1401873116	33	firstDownsRushing	3
1401873116	33	fourthDownEff	0-0
1401873116	33	fumblesLost	2
1401873116	33	interceptions	1
1401873116	33	netPassingYards	298
1401873116	33	possessionTime	24:53
1401873116	33	redZoneAttempts	3-4
1401873116	33	rushingAttempts	23
1401873116	33	rushingYards	109
1401873116	33	sacksYardsLost	1-5
1401873116	33	thirdDownEff	3-8
1401873116	33	totalDrives	12
1401873116	33	totalOffensivePlays	53
1401873116	33	totalPenaltiesYards	5-46
1401873116	33	totalYards	407
1401873116	33	turnovers	3
1401873116	33	yardsPerPass	9.9
1401873116	33	yardsPerPlay	7.7
1401873116	33	yardsPerRushAttempt	4.7
1401873128	23	completionAttempts	26/43
1401873128	23	defensiveTouchdowns	0
1401873128	23	firstDowns	18
1401873128	23	firstDownsPassing	10
1401873128	23	firstDownsPenalty	1
1401873128	23	firstDownsRushing	7
1401873128	23	fourthDownEff	3-4
1401873128	23	fumblesLost	2
1401873128	23	interceptions	0
1401873128	23	netPassingYards	200
1401873128	23	possessionTime	38:51
1401873128	23	redZoneAttempts	1-3
1401873128	23	rushingAttempts	34
1401873128	23	rushingYards	78
1401873128	23	sacksYardsLost	1-9
1401873128	23	thirdDownEff	4-18
1401873128	23	totalDrives	14
1401873128	23	totalOffensivePlays	78
1401873128	23	totalPenaltiesYards	5-50
1401873128	23	totalYards	278
1401873128	23	turnovers	2
1401873128	23	yardsPerPass	4.5
1401873128	23	yardsPerPlay	3.6
1401873128	23	yardsPerRushAttempt	2.3
1401873128	33	completionAttempts	23/37
1401873128	33	defensiveTouchdowns	0
1401873128	33	firstDowns	13
1401873128	33	firstDownsPassing	10
1401873128	33	firstDownsPenalty	0
1401873128	33	firstDownsRushing	3
1401873128	33	fourthDownEff	1-1
1401873128	33	fumblesLost	0
1401873128	33	interceptions	1
1401873128	33	netPassingYards	163
1401873128	33	possessionTime	31:09
1401873128	33	redZoneAttempts	1-1
1401873128	33	rushingAttempts	22
1401873128	33	rushingYards	72
1401873128	33	sacksYardsLost	3-18
1401873128	33	thirdDownEff	0-13
1401873128	33	totalDrives	15
1401873128	33	totalOffensivePlays	62
1401873128	33	totalPenaltiesYards	10-75
1401873128	33	totalYards	235
1401873128	33	turnovers	1
1401873128	33	yardsPerPass	4.1
1401873128	33	yardsPerPlay	3.8
1401873128	33	yardsPerRushAttempt	3.3
1401873132	30	completionAttempts	11/23
1401873132	30	defensiveTouchdowns	0
1401873132	30	firstDowns	14
1401873132	30	firstDownsPassing	3
1401873132	30	firstDownsPenalty	1
1401873132	30	firstDownsRushing	10
1401873132	30	fourthDownEff	0-0
1401873132	30	fumblesLost	0
1401873132	30	interceptions	1
1401873132	30	netPassingYards	72
1401873132	30	possessionTime	34:29
1401873132	30	redZoneAttempts	1-2
1401873132	30	rushingAttempts	44
1401873132	30	rushingYards	161
1401873132	30	sacksYardsLost	1-8
1401873132	30	thirdDownEff	7-18
1401873132	30	totalDrives	13
1401873132	30	totalOffensivePlays	68
1401873132	30	totalPenaltiesYards	4-40
1401873132	30	totalYards	233
1401873132	30	turnovers	1
1401873132	30	yardsPerPass	3.0
1401873132	30	yardsPerPlay	3.4
1401873132	30	yardsPerRushAttempt	3.7
1401873132	34	completionAttempts	27/45
1401873132	34	defensiveTouchdowns	0
1401873132	34	firstDowns	12
1401873132	34	firstDownsPassing	11
1401873132	34	firstDownsPenalty	0
1401873132	34	firstDownsRushing	1
1401873132	34	fourthDownEff	1-3
1401873132	34	fumblesLost	1
1401873132	34	interceptions	2
1401873132	34	netPassingYards	219
1401873132	34	possessionTime	25:31
1401873132	34	redZoneAttempts	0-0
1401873132	34	rushingAttempts	12
1401873132	34	rushingYards	29
1401873132	34	sacksYardsLost	2-16
1401873132	34	thirdDownEff	1-13
1401873132	34	totalDrives	13
1401873132	34	totalOffensivePlays	59
1401873132	34	totalPenaltiesYards	3-35
1401873132	34	totalYards	248
1401873132	34	turnovers	3
1401873132	34	yardsPerPass	4.7
1401873132	34	yardsPerPlay	4.2
1401873132	34	yardsPerRushAttempt	2.4
1401873137	7	completionAttempts	30/42
1401873137	7	defensiveTouchdowns	0
1401873137	7	firstDowns	24
1401873137	7	firstDownsPassing	17
1401873137	7	firstDownsPenalty	1
1401873137	7	firstDownsRushing	6
1401873137	7	fourthDownEff	1-2
1401873137	7	fumblesLost	0
1401873137	7	interceptions	2
1401873137	7	netPassingYards	326
1401873137	7	possessionTime	28:27
1401873137	7	redZoneAttempts	3-3
1401873137	7	rushingAttempts	21
1401873137	7	rushingYards	72
1401873137	7	sacksYardsLost	0-0
1401873137	7	thirdDownEff	6-12
1401873137	7	totalDrives	12
1401873137	7	totalOffensivePlays	63
1401873137	7	totalPenaltiesYards	6-46
1401873137	7	totalYards	398
1401873137	7	turnovers	2
1401873137	7	yardsPerPass	7.8
1401873137	7	yardsPerPlay	6.3
1401873137	7	yardsPerRushAttempt	3.4
1401873137	13	completionAttempts	17/24
1401873137	13	defensiveTouchdowns	0
1401873137	13	firstDowns	19
1401873137	13	firstDownsPassing	9
1401873137	13	firstDownsPenalty	4
1401873137	13	firstDownsRushing	6
1401873137	13	fourthDownEff	0-0
1401873137	13	fumblesLost	0
1401873137	13	interceptions	1
1401873137	13	netPassingYards	204
1401873137	13	possessionTime	31:33
1401873137	13	redZoneAttempts	1-3
1401873137	13	rushingAttempts	31
1401873137	13	rushingYards	178
1401873137	13	sacksYardsLost	5-20
1401873137	13	thirdDownEff	6-15
1401873137	13	totalDrives	11
1401873137	13	totalOffensivePlays	60
1401873137	13	totalPenaltiesYards	5-38
1401873137	13	totalYards	382
1401873137	13	turnovers	1
1401873137	13	yardsPerPass	7.0
1401873137	13	yardsPerPlay	6.4
1401873137	13	yardsPerRushAttempt	5.7
1401873136	6	completionAttempts	15/25
1401873136	6	defensiveTouchdowns	0
1401873136	6	firstDowns	18
1401873136	6	firstDownsPassing	7
1401873136	6	firstDownsPenalty	2
1401873136	6	firstDownsRushing	9
1401873136	6	fourthDownEff	1-1
1401873136	6	fumblesLost	1
1401873136	6	interceptions	0
1401873136	6	netPassingYards	161
1401873136	6	possessionTime	23:05
1401873136	6	redZoneAttempts	3-3
1401873136	6	rushingAttempts	24
1401873136	6	rushingYards	115
1401873136	6	sacksYardsLost	3-20
1401873136	6	thirdDownEff	6-12
1401873136	6	totalDrives	7
1401873136	6	totalOffensivePlays	52
1401873136	6	totalPenaltiesYards	7-83
1401873136	6	totalYards	276
1401873136	6	turnovers	1
1401873136	6	yardsPerPass	5.8
1401873136	6	yardsPerPlay	5.3
1401873136	6	yardsPerRushAttempt	4.8
1401873136	14	completionAttempts	24/28
1401873136	14	defensiveTouchdowns	0
1401873136	14	firstDowns	32
1401873136	14	firstDownsPassing	12
1401873136	14	firstDownsPenalty	4
1401873136	14	firstDownsRushing	16
1401873136	14	fourthDownEff	0-1
1401873136	14	fumblesLost	0
1401873136	14	interceptions	0
1401873136	14	netPassingYards	180
1401873136	14	possessionTime	36:55
1401873136	14	redZoneAttempts	4-6
1401873136	14	rushingAttempts	37
1401873136	14	rushingYards	190
1401873136	14	sacksYardsLost	0-0
1401873136	14	thirdDownEff	5-8
1401873136	14	totalDrives	8
1401873136	14	totalOffensivePlays	65
1401873136	14	totalPenaltiesYards	4-36
1401873136	14	totalYards	370
1401873136	14	turnovers	0
1401873136	14	yardsPerPass	6.4
1401873136	14	yardsPerPlay	5.7
1401873136	14	yardsPerRushAttempt	5.1
1401873135	20	completionAttempts	20/25
1401873135	20	defensiveTouchdowns	0
1401873135	20	firstDowns	25
1401873135	20	firstDownsPassing	14
1401873135	20	firstDownsPenalty	3
1401873135	20	firstDownsRushing	8
1401873135	20	fourthDownEff	2-2
1401873135	20	fumblesLost	2
1401873135	20	interceptions	1
1401873135	20	netPassingYards	288
1401873135	20	possessionTime	35:51
1401873135	20	redZoneAttempts	4-7
1401873135	20	rushingAttempts	40
1401873135	20	rushingYards	127
1401873135	20	sacksYardsLost	2-15
1401873135	20	thirdDownEff	4-11
1401873135	20	totalDrives	13
1401873135	20	totalOffensivePlays	67
1401873135	20	totalPenaltiesYards	5-39
1401873135	20	totalYards	415
1401873135	20	turnovers	3
1401873135	20	yardsPerPass	10.7
1401873135	20	yardsPerPlay	6.2
1401873135	20	yardsPerRushAttempt	3.2
1401873135	22	completionAttempts	21/40
1401873135	22	defensiveTouchdowns	0
1401873135	22	firstDowns	16
1401873135	22	firstDownsPassing	11
1401873135	22	firstDownsPenalty	1
1401873135	22	firstDownsRushing	4
1401873135	22	fourthDownEff	2-4
1401873135	22	fumblesLost	1
1401873135	22	interceptions	2
1401873135	22	netPassingYards	286
1401873135	22	possessionTime	24:09
1401873135	22	redZoneAttempts	1-2
1401873135	22	rushingAttempts	24
1401873135	22	rushingYards	75
1401873135	22	sacksYardsLost	2-5
1401873135	22	thirdDownEff	4-14
1401873135	22	totalDrives	13
1401873135	22	totalOffensivePlays	66
1401873135	22	totalPenaltiesYards	8-80
1401873135	22	totalYards	361
1401873135	22	turnovers	3
1401873135	22	yardsPerPass	6.8
1401873135	22	yardsPerPlay	5.5
1401873135	22	yardsPerRushAttempt	3.1
1401856743	142	completionAttempts	23/44
1401856743	142	firstDowns	17
1401856743	142	fourthDownEff	1-2
1401856743	142	fumblesLost	1
1401856743	142	interceptions	0
1401856743	142	netPassingYards	252
1401856743	142	possessionTime	27:34
1401856743	142	rushingAttempts	24
1401856743	142	rushingYards	84
1401856743	142	thirdDownEff	3-16
1401856743	142	totalPenaltiesYards	5-45
1401856743	142	totalYards	336
1401856743	142	turnovers	1
1401856743	142	yardsPerPass	5.7
1401856743	142	yardsPerRushAttempt	3.5
1401856743	251	completionAttempts	28/38
1401856743	251	firstDowns	21
1401856743	251	fourthDownEff	0-0
1401856743	251	fumblesLost	2
1401856743	251	interceptions	0
1401856743	251	netPassingYards	297
1401856743	251	possessionTime	32:26
1401856743	251	rushingAttempts	31
1401856743	251	rushingYards	104
1401856743	251	thirdDownEff	6-13
1401856743	251	totalPenaltiesYards	7-65
1401856743	251	totalYards	401
1401856743	251	turnovers	2
1401856743	251	yardsPerPass	7.8
1401856743	251	yardsPerRushAttempt	3.4
1401856849	252	completionAttempts	21/36
1401856849	252	firstDowns	15
1401856849	252	fourthDownEff	0-0
1401856849	252	fumblesLost	0
1401856849	252	interceptions	4
1401856849	252	netPassingYards	272
1401856849	252	possessionTime	31:52
1401856849	252	rushingAttempts	28
1401856849	252	rushingYards	119
1401856849	252	thirdDownEff	8-15
1401856849	252	totalPenaltiesYards	11-80
1401856849	252	totalYards	391
1401856849	252	turnovers	4
1401856849	252	yardsPerPass	7.6
1401856849	252	yardsPerRushAttempt	4.3
1401856849	254	completionAttempts	15/27
1401856849	254	firstDowns	16
1401856849	254	fourthDownEff	1-1
1401856849	254	fumblesLost	2
1401856849	254	interceptions	0
1401856849	254	netPassingYards	206
1401856849	254	possessionTime	28:08
1401856849	254	rushingAttempts	35
1401856849	254	rushingYards	124
1401856849	254	thirdDownEff	7-15
1401856849	254	totalPenaltiesYards	4-19
1401856849	254	totalYards	330
1401856849	254	turnovers	2
1401856849	254	yardsPerPass	7.6
1401856849	254	yardsPerRushAttempt	3.5
1401858511	127	completionAttempts	21/32
1401858511	127	firstDowns	17
1401858511	127	fourthDownEff	0-1
1401858511	127	fumblesLost	0
1401858511	127	interceptions	0
1401858511	127	netPassingYards	188
1401858511	127	possessionTime	38:07
1401858511	127	rushingAttempts	43
1401858511	127	rushingYards	110
1401858511	127	thirdDownEff	9-20
1401858511	127	totalPenaltiesYards	7-70
1401858511	127	totalYards	298
1401858511	127	turnovers	0
1401858511	127	yardsPerPass	5.9
1401858511	127	yardsPerRushAttempt	2.6
1401858511	130	completionAttempts	14/26
1401858511	130	firstDowns	13
1401858511	130	fourthDownEff	1-1
1401858511	130	fumblesLost	2
1401858511	130	interceptions	2
1401858511	130	netPassingYards	138
1401858511	130	possessionTime	21:53
1401858511	130	rushingAttempts	26
1401858511	130	rushingYards	54
1401858511	130	thirdDownEff	2-10
1401858511	130	totalPenaltiesYards	2-20
1401858511	130	totalYards	192
1401858511	130	turnovers	4
1401858511	130	yardsPerPass	5.3
1401858511	130	yardsPerRushAttempt	2.1
1401858523	130	completionAttempts	6/20
1401858523	130	firstDowns	13
1401858523	130	fourthDownEff	0-3
1401858523	130	fumblesLost	2
1401858523	130	interceptions	0
1401858523	130	netPassingYards	71
1401858523	130	possessionTime	29:39
1401858523	130	rushingAttempts	40
1401858523	130	rushingYards	215
1401858523	130	thirdDownEff	4-13
1401858523	130	totalPenaltiesYards	6-46
1401858523	130	totalYards	286
1401858523	130	turnovers	2
1401858523	130	yardsPerPass	3.6
1401858523	130	yardsPerRushAttempt	5.4
1401858523	2483	completionAttempts	20/28
1401858523	2483	firstDowns	18
1401858523	2483	fourthDownEff	1-2
1401858523	2483	fumblesLost	0
1401858523	2483	interceptions	0
1401858523	2483	netPassingYards	341
1401858523	2483	possessionTime	30:21
1401858523	2483	rushingAttempts	36
1401858523	2483	rushingYards	126
1401858523	2483	thirdDownEff	6-15
1401858523	2483	totalPenaltiesYards	7-69
1401858523	2483	totalYards	467
1401858523	2483	turnovers	0
1401858523	2483	yardsPerPass	12.2
1401858523	2483	yardsPerRushAttempt	3.5
1401856858	239	completionAttempts	21/37
1401856858	239	firstDowns	16
1401856858	239	fourthDownEff	0-1
1401856858	239	fumblesLost	0
1401856858	239	interceptions	1
1401856858	239	netPassingYards	159
1401856858	239	possessionTime	22:59
1401856858	239	rushingAttempts	23
1401856858	239	rushingYards	79
1401856858	239	thirdDownEff	9-16
1401856858	239	totalPenaltiesYards	9-80
1401856858	239	totalYards	238
1401856858	239	turnovers	1
1401856858	239	yardsPerPass	4.3
1401856858	239	yardsPerRushAttempt	3.4
1401856858	252	completionAttempts	15/25
1401856858	252	firstDowns	23
1401856858	252	fourthDownEff	2-2
1401856858	252	fumblesLost	0
1401856858	252	interceptions	0
1401856858	252	netPassingYards	123
1401856858	252	possessionTime	37:01
1401856858	252	rushingAttempts	47
1401856858	252	rushingYards	189
1401856858	252	thirdDownEff	7-15
1401856858	252	totalPenaltiesYards	7-60
1401856858	252	totalYards	312
1401856858	252	turnovers	0
1401856858	252	yardsPerPass	4.9
1401856858	252	yardsPerRushAttempt	4.0
1401856885	99	completionAttempts	27/37
1401856885	99	firstDowns	19
1401856885	99	fourthDownEff	2-2
1401856885	99	fumblesLost	0
1401856885	99	interceptions	3
1401856885	99	netPassingYards	244
1401856885	99	possessionTime	30:22
1401856885	99	rushingAttempts	30
1401856885	99	rushingYards	122
1401856885	99	thirdDownEff	7-14
1401856885	99	totalPenaltiesYards	11-93
1401856885	99	totalYards	366
1401856885	99	turnovers	3
1401856885	99	yardsPerPass	6.6
1401856885	99	yardsPerRushAttempt	4.1
1401856885	251	completionAttempts	19/35
1401856885	251	firstDowns	20
1401856885	251	fourthDownEff	1-1
1401856885	251	fumblesLost	0
1401856885	251	interceptions	3
1401856885	251	netPassingYards	174
1401856885	251	possessionTime	29:38
1401856885	251	rushingAttempts	32
1401856885	251	rushingYards	99
1401856885	251	thirdDownEff	7-17
1401856885	251	totalPenaltiesYards	5-50
1401856885	251	totalYards	273
1401856885	251	turnovers	3
1401856885	251	yardsPerPass	5.0
1401856885	251	yardsPerRushAttempt	3.1
1401856864	12	completionAttempts	27/43
1401856864	12	firstDowns	21
1401856864	12	fourthDownEff	0-2
1401856864	12	fumblesLost	0
1401856864	12	interceptions	1
1401856864	12	netPassingYards	356
1401856864	12	possessionTime	33:54
1401856864	12	rushingAttempts	31
1401856864	12	rushingYards	59
1401856864	12	thirdDownEff	7-16
1401856864	12	totalPenaltiesYards	5-50
1401856864	12	totalYards	415
1401856864	12	turnovers	1
1401856864	12	yardsPerPass	8.3
1401856864	12	yardsPerRushAttempt	1.9
1401856864	254	completionAttempts	13/25
1401856864	254	firstDowns	20
1401856864	254	fourthDownEff	0-0
1401856864	254	fumblesLost	2
1401856864	254	interceptions	1
1401856864	254	netPassingYards	204
1401856864	254	possessionTime	26:06
1401856864	254	rushingAttempts	35
1401856864	254	rushingYards	296
1401856864	254	thirdDownEff	6-11
1401856864	254	totalPenaltiesYards	6-45
1401856864	254	totalYards	500
1401856864	254	turnovers	3
1401856864	254	yardsPerPass	8.2
1401856864	254	yardsPerRushAttempt	8.5
1401856866	252	completionAttempts	15/26
1401856866	252	firstDowns	21
1401856866	252	fourthDownEff	2-2
1401856866	252	fumblesLost	2
1401856866	252	interceptions	0
1401856866	252	netPassingYards	173
1401856866	252	possessionTime	32:45
1401856866	252	rushingAttempts	47
1401856866	252	rushingYards	208
1401856866	252	thirdDownEff	8-15
1401856866	252	totalPenaltiesYards	0-0
1401856866	252	totalYards	381
1401856866	252	turnovers	2
1401856866	252	yardsPerPass	6.7
1401856866	252	yardsPerRushAttempt	4.4
1401856866	2305	completionAttempts	21/29
1401856866	2305	firstDowns	19
1401856866	2305	fourthDownEff	3-3
1401856866	2305	fumblesLost	0
1401856866	2305	interceptions	2
1401856866	2305	netPassingYards	205
1401856866	2305	possessionTime	27:15
1401856866	2305	rushingAttempts	38
1401856866	2305	rushingYards	154
1401856866	2305	thirdDownEff	5-15
1401856866	2305	totalPenaltiesYards	0-0
1401856866	2305	totalYards	359
1401856866	2305	turnovers	2
1401856866	2305	yardsPerPass	7.1
1401856866	2305	yardsPerRushAttempt	4.1
1401858528	26	completionAttempts	20/32
1401858528	26	firstDowns	17
1401858528	26	fourthDownEff	2-3
1401858528	26	fumblesLost	2
1401858528	26	interceptions	1
1401858528	26	netPassingYards	189
1401858528	26	possessionTime	30:04
1401858528	26	rushingAttempts	42
1401858528	26	rushingYards	107
1401858528	26	thirdDownEff	7-18
1401858528	26	totalPenaltiesYards	4-35
1401858528	26	totalYards	296
1401858528	26	turnovers	3
1401858528	26	yardsPerPass	5.9
1401858528	26	yardsPerRushAttempt	2.5
1401858528	130	completionAttempts	11/24
1401858528	130	firstDowns	14
1401858528	130	fourthDownEff	0-2
1401858528	130	fumblesLost	1
1401858528	130	interceptions	0
1401858528	130	netPassingYards	127
1401858528	130	possessionTime	29:56
1401858528	130	rushingAttempts	43
1401858528	130	rushingYards	120
1401858528	130	thirdDownEff	5-15
1401858528	130	totalPenaltiesYards	3-15
1401858528	130	totalYards	247
1401858528	130	turnovers	1
1401858528	130	yardsPerPass	5.3
1401858528	130	yardsPerRushAttempt	2.8
1401856755	8	completionAttempts	21/38
1401856755	8	firstDowns	20
1401856755	8	fourthDownEff	2-6
1401856755	8	fumblesLost	0
1401856755	8	interceptions	2
1401856755	8	netPassingYards	253
1401856755	8	possessionTime	31:21
1401856755	8	rushingAttempts	33
1401856755	8	rushingYards	110
1401856755	8	thirdDownEff	3-14
1401856755	8	totalPenaltiesYards	4-49
1401856755	8	totalYards	363
1401856755	8	turnovers	2
1401856755	8	yardsPerPass	6.7
1401856755	8	yardsPerRushAttempt	3.3
1401856755	251	completionAttempts	24/28
1401856755	251	firstDowns	21
1401856755	251	fourthDownEff	1-1
1401856755	251	fumblesLost	0
1401856755	251	interceptions	0
1401856755	251	netPassingYards	332
1401856755	251	possessionTime	28:39
1401856755	251	rushingAttempts	30
1401856755	251	rushingYards	116
1401856755	251	thirdDownEff	6-11
1401856755	251	totalPenaltiesYards	4-26
1401856755	251	totalYards	448
1401856755	251	turnovers	0
1401856755	251	yardsPerPass	11.9
1401856755	251	yardsPerRushAttempt	3.9
1401892935	16	blockedShots	20
1401892935	16	faceoffPercent	45.0
1401892935	16	faceoffsWon	27
1401892935	16	giveaways	17
1401892935	16	hits	16
1401892935	16	penalties	7
1401892935	16	penaltyMinutes	17
1401892935	16	powerPlayGoals	1
1401892935	16	powerPlayOpportunities	5
1401892935	16	powerPlayPct	20.0
1401892935	16	shootoutGoals	0
1401892935	16	shortHandedGoals	0
1401892935	16	shotsTotal	24
1401892935	16	takeaways	4
1401892935	20	blockedShots	11
1401892935	20	faceoffPercent	55.0
1401892935	20	faceoffsWon	33
1401892935	20	giveaways	13
1401892935	20	hits	31
1401892935	20	penalties	11
1401892935	20	penaltyMinutes	25
1401892935	20	powerPlayGoals	0
1401892935	20	powerPlayOpportunities	1
1401892935	20	powerPlayPct	0.0
1401892935	20	shootoutGoals	0
1401892935	20	shortHandedGoals	0
1401892935	20	shotsTotal	23
1401892935	20	takeaways	4
1401892936	7	blockedShots	13
1401892936	7	faceoffPercent	54.2
1401892936	7	faceoffsWon	32
1401892936	7	giveaways	14
1401892936	7	hits	11
1401892936	7	penalties	3
1401892936	7	penaltyMinutes	6
1401892936	7	powerPlayGoals	0
1401892936	7	powerPlayOpportunities	1
1401892936	7	powerPlayPct	0.0
1401892936	7	shootoutGoals	0
1401892936	7	shortHandedGoals	0
1401892936	7	shotsTotal	29
1401892936	7	takeaways	5
1401892936	29	blockedShots	14
1401892936	29	faceoffPercent	45.8
1401892936	29	faceoffsWon	27
1401892936	29	giveaways	20
1401892936	29	hits	22
1401892936	29	penalties	1
1401892936	29	penaltyMinutes	2
1401892936	29	powerPlayGoals	0
1401892936	29	powerPlayOpportunities	3
1401892936	29	powerPlayPct	0.0
1401892936	29	shootoutGoals	0
1401892936	29	shortHandedGoals	0
1401892936	29	shotsTotal	17
1401892936	29	takeaways	2
1401892938	27	blockedShots	15
1401892938	27	faceoffPercent	50.8
1401892938	27	faceoffsWon	32
1401892938	27	giveaways	21
1401892938	27	hits	22
1401892938	27	penalties	1
1401892938	27	penaltyMinutes	2
1401892938	27	powerPlayGoals	1
1401892938	27	powerPlayOpportunities	3
1401892938	27	powerPlayPct	33.3
1401892938	27	shootoutGoals	0
1401892938	27	shortHandedGoals	0
1401892938	27	shotsTotal	34
1401892938	27	takeaways	6
1401892938	124292	blockedShots	17
1401892938	124292	faceoffPercent	49.2
1401892938	124292	faceoffsWon	31
1401892938	124292	giveaways	14
1401892938	124292	hits	21
1401892938	124292	penalties	3
1401892938	124292	penaltyMinutes	6
1401892938	124292	powerPlayGoals	0
1401892938	124292	powerPlayOpportunities	1
1401892938	124292	powerPlayPct	0.0
1401892938	124292	shootoutGoals	0
1401892938	124292	shortHandedGoals	0
1401892938	124292	shotsTotal	31
1401892938	124292	takeaways	4
1401892947	3	blockedShots	22
1401892947	3	faceoffPercent	48.4
1401892947	3	faceoffsWon	30
1401892947	3	giveaways	20
1401892947	3	hits	21
1401892947	3	penalties	3
1401892947	3	penaltyMinutes	9
1401892947	3	powerPlayGoals	0
1401892947	3	powerPlayOpportunities	2
1401892947	3	powerPlayPct	0.0
1401892947	3	shootoutGoals	0
1401892947	3	shortHandedGoals	0
1401892947	3	shotsTotal	28
1401892947	3	takeaways	7
1401892947	20	blockedShots	13
1401892947	20	faceoffPercent	51.6
1401892947	20	faceoffsWon	32
1401892947	20	giveaways	18
1401892947	20	hits	29
1401892947	20	penalties	3
1401892947	20	penaltyMinutes	9
1401892947	20	powerPlayGoals	0
1401892947	20	powerPlayOpportunities	2
1401892947	20	powerPlayPct	0.0
1401892947	20	shootoutGoals	0
1401892947	20	shortHandedGoals	0
1401892947	20	shotsTotal	41
1401892947	20	takeaways	4
1401892951	29	blockedShots	7
1401892951	29	faceoffPercent	46.0
1401892951	29	faceoffsWon	23
1401892951	29	giveaways	11
1401892951	29	hits	17
1401892951	29	penalties	1
1401892951	29	penaltyMinutes	2
1401892951	29	powerPlayGoals	0
1401892951	29	powerPlayOpportunities	2
1401892951	29	powerPlayPct	0.0
1401892951	29	shootoutGoals	0
1401892951	29	shortHandedGoals	0
1401892951	29	shotsTotal	37
1401892951	29	takeaways	3
1401892951	124292	blockedShots	13
1401892951	124292	faceoffPercent	54.0
1401892951	124292	faceoffsWon	27
1401892951	124292	giveaways	16
1401892951	124292	hits	16
1401892951	124292	penalties	2
1401892951	124292	penaltyMinutes	4
1401892951	124292	powerPlayGoals	0
1401892951	124292	powerPlayOpportunities	1
1401892951	124292	powerPlayPct	0.0
1401892951	124292	shootoutGoals	0
1401892951	124292	shortHandedGoals	0
1401892951	124292	shotsTotal	26
1401892951	124292	takeaways	4
1401892955	13	blockedShots	14
1401892955	13	faceoffPercent	46.4
1401892955	13	faceoffsWon	26
1401892955	13	giveaways	11
1401892955	13	hits	21
1401892955	13	penalties	2
1401892955	13	penaltyMinutes	6
1401892955	13	powerPlayGoals	0
1401892955	13	powerPlayOpportunities	4
1401892955	13	powerPlayPct	0.0
1401892955	13	shootoutGoals	0
1401892955	13	shortHandedGoals	0
1401892955	13	shotsTotal	19
1401892955	13	takeaways	3
1401892955	27	blockedShots	8
1401892955	27	faceoffPercent	53.6
1401892955	27	faceoffsWon	30
1401892955	27	giveaways	9
1401892955	27	hits	20
1401892955	27	penalties	5
1401892955	27	penaltyMinutes	10
1401892955	27	powerPlayGoals	1
1401892955	27	powerPlayOpportunities	3
1401892955	27	powerPlayPct	33.3
1401892955	27	shootoutGoals	0
1401892955	27	shortHandedGoals	1
1401892955	27	shotsTotal	23
1401892955	27	takeaways	5
1401892964	20	blockedShots	16
1401892964	20	faceoffPercent	48.3
1401892964	20	faceoffsWon	28
1401892964	20	giveaways	11
1401892964	20	hits	32
1401892964	20	penalties	3
1401892964	20	penaltyMinutes	9
1401892964	20	powerPlayGoals	2
1401892964	20	powerPlayOpportunities	5
1401892964	20	powerPlayPct	40.0
1401892964	20	shootoutGoals	0
1401892964	20	shortHandedGoals	0
1401892964	20	shotsTotal	32
1401892964	20	takeaways	2
1401892964	21	blockedShots	12
1401892964	21	faceoffPercent	51.7
1401892964	21	faceoffsWon	30
1401892964	21	giveaways	9
1401892964	21	hits	18
1401892964	21	penalties	6
1401892964	21	penaltyMinutes	15
1401892964	21	powerPlayGoals	0
1401892964	21	powerPlayOpportunities	2
1401892964	21	powerPlayPct	0.0
1401892964	21	shootoutGoals	0
1401892964	21	shortHandedGoals	0
1401892964	21	shotsTotal	34
1401892964	21	takeaways	4
1401892966	8	blockedShots	9
1401892966	8	faceoffPercent	49.3
1401892966	8	faceoffsWon	37
1401892966	8	giveaways	11
1401892966	8	hits	20
1401892966	8	penalties	3
1401892966	8	penaltyMinutes	6
1401892966	8	powerPlayGoals	1
1401892966	8	powerPlayOpportunities	2
1401892966	8	powerPlayPct	50.0
1401892966	8	shootoutGoals	0
1401892966	8	shortHandedGoals	0
1401892966	8	shotsTotal	37
1401892966	8	takeaways	5
1401892966	29	blockedShots	14
1401892966	29	faceoffPercent	50.7
1401892966	29	faceoffsWon	38
1401892966	29	giveaways	14
1401892966	29	hits	23
1401892966	29	penalties	6
1401892966	29	penaltyMinutes	28
1401892966	29	powerPlayGoals	0
1401892966	29	powerPlayOpportunities	1
1401892966	29	powerPlayPct	0.0
1401892966	29	shootoutGoals	0
1401892966	29	shortHandedGoals	0
1401892966	29	shotsTotal	31
1401892966	29	takeaways	5
1401892971	5	blockedShots	13
1401892971	5	faceoffPercent	50.8
1401892971	5	faceoffsWon	30
1401892971	5	giveaways	16
1401892971	5	hits	18
1401892971	5	penalties	4
1401892971	5	penaltyMinutes	8
1401892971	5	powerPlayGoals	2
1401892971	5	powerPlayOpportunities	3
1401892971	5	powerPlayPct	66.7
1401892971	5	shootoutGoals	0
1401892971	5	shortHandedGoals	0
1401892971	5	shotsTotal	28
1401892971	5	takeaways	7
1401892971	20	blockedShots	11
1401892971	20	faceoffPercent	49.2
1401892971	20	faceoffsWon	29
1401892971	20	giveaways	18
1401892971	20	hits	29
1401892971	20	penalties	5
1401892971	20	penaltyMinutes	10
1401892971	20	powerPlayGoals	0
1401892971	20	powerPlayOpportunities	2
1401892971	20	powerPlayPct	0.0
1401892971	20	shootoutGoals	0
1401892971	20	shortHandedGoals	0
1401892971	20	shotsTotal	23
1401892971	20	takeaways	3
1401892974	11	blockedShots	14
1401892974	11	faceoffPercent	46.4
1401892974	11	faceoffsWon	26
1401892974	11	giveaways	23
1401892974	11	hits	16
1401892974	11	penalties	5
1401892974	11	penaltyMinutes	12
1401892974	11	powerPlayGoals	0
1401892974	11	powerPlayOpportunities	2
1401892974	11	powerPlayPct	0.0
1401892974	11	shootoutGoals	0
1401892974	11	shortHandedGoals	0
1401892974	11	shotsTotal	21
1401892974	11	takeaways	2
1401892974	27	blockedShots	15
1401892974	27	faceoffPercent	53.6
1401892974	27	faceoffsWon	30
1401892974	27	giveaways	15
1401892974	27	hits	21
1401892974	27	penalties	2
1401892974	27	penaltyMinutes	4
1401892974	27	powerPlayGoals	0
1401892974	27	powerPlayOpportunities	6
1401892974	27	powerPlayPct	0.0
1401892974	27	shootoutGoals	0
1401892974	27	shortHandedGoals	0
1401892974	27	shotsTotal	29
1401892974	27	takeaways	3
1401892980	15	blockedShots	9
1401892980	15	faceoffPercent	51.9
1401892980	15	faceoffsWon	27
1401892980	15	giveaways	13
1401892980	15	hits	24
1401892980	15	penalties	2
1401892980	15	penaltyMinutes	7
1401892980	15	powerPlayGoals	1
1401892980	15	powerPlayOpportunities	1
1401892980	15	powerPlayPct	100.0
1401892980	15	shootoutGoals	0
1401892980	15	shortHandedGoals	0
1401892980	15	shotsTotal	20
1401892980	15	takeaways	4
1401892980	29	blockedShots	10
1401892980	29	faceoffPercent	48.1
1401892980	29	faceoffsWon	25
1401892980	29	giveaways	13
1401892980	29	hits	20
1401892980	29	penalties	2
1401892980	29	penaltyMinutes	7
1401892980	29	powerPlayGoals	0
1401892980	29	powerPlayOpportunities	1
1401892980	29	powerPlayPct	0.0
1401892980	29	shootoutGoals	0
1401892980	29	shortHandedGoals	0
1401892980	29	shotsTotal	29
1401892980	29	takeaways	1
1401892989	27	blockedShots	13
1401892989	27	faceoffPercent	47.7
1401892989	27	faceoffsWon	31
1401892989	27	giveaways	17
1401892989	27	hits	30
1401892989	27	penalties	1
1401892989	27	penaltyMinutes	2
1401892989	27	powerPlayGoals	0
1401892989	27	powerPlayOpportunities	2
1401892989	27	powerPlayPct	0.0
1401892989	27	shootoutGoals	0
1401892989	27	shortHandedGoals	0
1401892989	27	shotsTotal	31
1401892989	27	takeaways	3
1401892989	28	blockedShots	18
1401892989	28	faceoffPercent	52.3
1401892989	28	faceoffsWon	34
1401892989	28	giveaways	18
1401892989	28	hits	16
1401892989	28	penalties	2
1401892989	28	penaltyMinutes	4
1401892989	28	powerPlayGoals	1
1401892989	28	powerPlayOpportunities	1
1401892989	28	powerPlayPct	100.0
1401892989	28	shootoutGoals	0
1401892989	28	shortHandedGoals	0
1401892989	28	shotsTotal	39
1401892989	28	takeaways	6
1401892983	19	blockedShots	23
1401892983	19	faceoffPercent	37.1
1401892983	19	faceoffsWon	23
1401892983	19	giveaways	16
1401892983	19	hits	16
1401892983	19	penalties	5
1401892983	19	penaltyMinutes	13
1401892983	19	powerPlayGoals	0
1401892983	19	powerPlayOpportunities	1
1401892983	19	powerPlayPct	0.0
1401892983	19	shootoutGoals	0
1401892983	19	shortHandedGoals	0
1401892983	19	shotsTotal	32
1401892983	19	takeaways	3
1401892983	20	blockedShots	8
1401892983	20	faceoffPercent	62.9
1401892983	20	faceoffsWon	39
1401892983	20	giveaways	15
1401892983	20	hits	19
1401892983	20	penalties	4
1401892983	20	penaltyMinutes	11
1401892983	20	powerPlayGoals	0
1401892983	20	powerPlayOpportunities	2
1401892983	20	powerPlayPct	0.0
1401892983	20	shootoutGoals	0
1401892983	20	shortHandedGoals	0
1401892983	20	shotsTotal	30
1401892983	20	takeaways	4
1401892987	10	blockedShots	13
1401892987	10	faceoffPercent	56.5
1401892987	10	faceoffsWon	26
1401892987	10	giveaways	15
1401892987	10	hits	16
1401892987	10	penalties	1
1401892987	10	penaltyMinutes	2
1401892987	10	powerPlayGoals	0
1401892987	10	powerPlayOpportunities	2
1401892987	10	powerPlayPct	0.0
1401892987	10	shootoutGoals	0
1401892987	10	shortHandedGoals	0
1401892987	10	shotsTotal	20
1401892987	10	takeaways	7
1401892987	29	blockedShots	14
1401892987	29	faceoffPercent	43.5
1401892987	29	faceoffsWon	20
1401892987	29	giveaways	18
1401892987	29	hits	13
1401892987	29	penalties	2
1401892987	29	penaltyMinutes	4
1401892987	29	powerPlayGoals	1
1401892987	29	powerPlayOpportunities	1
1401892987	29	powerPlayPct	100.0
1401892987	29	shootoutGoals	0
1401892987	29	shortHandedGoals	0
1401892987	29	shotsTotal	28
1401892987	29	takeaways	5
1000761919	10739	accurateCrosses	6
1000761919	10739	accurateLongBalls	33
1000761919	10739	accuratePasses	307
1000761919	10739	blockedShots	4
1000761919	10739	crossPct	0.2
1000761919	10739	effectiveClearance	25
1000761919	10739	effectiveTackles	12
1000761919	10739	foulsCommitted	4
1000761919	10739	interceptions	7
1000761919	10739	longballPct	0.5
1000761919	10739	offsides	2
1000761919	10739	passPct	0.8
1000761919	10739	penaltyKickGoals	0
1000761919	10739	penaltyKickShots	0
1000761919	10739	possessionPct	49.1
1000761919	10739	redCards	0
1000761919	10739	saves	1
1000761919	10739	shotPct	0.4
1000761919	10739	shotsOnTarget	6
1000761919	10739	tacklePct	0.6
1000761919	10739	totalClearance	25
1000761919	10739	totalCrosses	29
1000761919	10739	totalLongBalls	61
1000761919	10739	totalPasses	403
1000761919	10739	totalShots	15
1000761919	10739	totalTackles	19
1000761919	10739	wonCorners	12
1000761919	10739	yellowCards	0
1000761919	18267	accurateCrosses	2
1000761919	18267	accurateLongBalls	16
1000761919	18267	accuratePasses	339
1000761919	18267	blockedShots	0
1000761919	18267	crossPct	0.2
1000761919	18267	effectiveClearance	46
1000761919	18267	effectiveTackles	9
1000761919	18267	foulsCommitted	11
1000761919	18267	interceptions	5
1000761919	18267	longballPct	0.3
1000761919	18267	offsides	0
1000761919	18267	passPct	0.8
1000761919	18267	penaltyKickGoals	0
1000761919	18267	penaltyKickShots	0
1000761919	18267	possessionPct	50.9
1000761919	18267	redCards	0
1000761919	18267	saves	6
1000761919	18267	shotPct	0.3
1000761919	18267	shotsOnTarget	2
1000761919	18267	tacklePct	0.8
1000761919	18267	totalClearance	46
1000761919	18267	totalCrosses	13
1000761919	18267	totalLongBalls	63
1000761919	18267	totalPasses	429
1000761919	18267	totalShots	7
1000761919	18267	totalTackles	11
1000761919	18267	wonCorners	3
1000761919	18267	yellowCards	0
1000761926	21812	accurateCrosses	5
1000761926	21812	accurateLongBalls	43
1000761926	21812	accuratePasses	358
1000761926	21812	blockedShots	4
1000761926	21812	crossPct	0.3
1000761926	21812	effectiveClearance	9
1000761926	21812	effectiveTackles	7
1000761926	21812	foulsCommitted	17
1000761926	21812	interceptions	12
1000761926	21812	longballPct	0.6
1000761926	21812	offsides	4
1000761926	21812	passPct	0.8
1000761926	21812	penaltyKickGoals	0
1000761926	21812	penaltyKickShots	0
1000761926	21812	possessionPct	49.7
1000761926	21812	redCards	0
1000761926	21812	saves	1
1000761926	21812	shotPct	0.4
1000761926	21812	shotsOnTarget	7
1000761926	21812	tacklePct	0.4
1000761926	21812	totalClearance	9
1000761926	21812	totalCrosses	19
1000761926	21812	totalLongBalls	69
1000761926	21812	totalPasses	441
1000761926	21812	totalShots	16
1000761926	21812	totalTackles	16
1000761926	21812	wonCorners	3
1000761926	21812	yellowCards	2
1000761926	22529	accurateCrosses	2
1000761926	22529	accurateLongBalls	29
1000761926	22529	accuratePasses	367
1000761926	22529	blockedShots	6
1000761926	22529	crossPct	0.3
1000761926	22529	effectiveClearance	18
1000761926	22529	effectiveTackles	9
1000761926	22529	foulsCommitted	14
1000761926	22529	interceptions	14
1000761926	22529	longballPct	0.5
1000761926	22529	offsides	2
1000761926	22529	passPct	0.8
1000761926	22529	penaltyKickGoals	0
1000761926	22529	penaltyKickShots	0
1000761926	22529	possessionPct	50.3
1000761926	22529	redCards	0
1000761926	22529	saves	6
1000761926	22529	shotPct	0.2
1000761926	22529	shotsOnTarget	2
1000761926	22529	tacklePct	0.6
1000761926	22529	totalClearance	18
1000761926	22529	totalCrosses	7
1000761926	22529	totalLongBalls	64
1000761926	22529	totalPasses	453
1000761926	22529	totalShots	13
1000761926	22529	totalTackles	15
1000761926	22529	wonCorners	4
1000761926	22529	yellowCards	1
1000761928	185	accurateCrosses	6
1000761928	185	accurateLongBalls	31
1000761928	185	accuratePasses	347
1000761928	185	blockedShots	2
1000761928	185	crossPct	0.4
1000761928	185	effectiveClearance	16
1000761928	185	effectiveTackles	7
1000761928	185	foulsCommitted	17
1000761928	185	interceptions	6
1000761928	185	longballPct	0.6
1000761928	185	offsides	1
1000761928	185	passPct	0.8
1000761928	185	penaltyKickGoals	0
1000761928	185	penaltyKickShots	1
1000761928	185	possessionPct	45.4
1000761928	185	redCards	0
1000761928	185	saves	3
1000761928	185	shotPct	0.2
1000761928	185	shotsOnTarget	2
1000761928	185	tacklePct	0.5
1000761928	185	totalClearance	16
1000761928	185	totalCrosses	16
1000761928	185	totalLongBalls	51
1000761928	185	totalPasses	416
1000761928	185	totalShots	10
1000761928	185	totalTackles	14
1000761928	185	wonCorners	7
1000761928	185	yellowCards	4
1000761928	186	accurateCrosses	5
1000761928	186	accurateLongBalls	19
1000761928	186	accuratePasses	450
1000761928	186	blockedShots	2
1000761928	186	crossPct	0.4
1000761928	186	effectiveClearance	20
1000761928	186	effectiveTackles	8
1000761928	186	foulsCommitted	17
1000761928	186	interceptions	10
1000761928	186	longballPct	0.5
1000761928	186	offsides	0
1000761928	186	passPct	0.9
1000761928	186	penaltyKickGoals	0
1000761928	186	penaltyKickShots	0
1000761928	186	possessionPct	54.6
1000761928	186	redCards	0
1000761928	186	saves	1
1000761928	186	shotPct	0.5
1000761928	186	shotsOnTarget	4
1000761928	186	tacklePct	0.5
1000761928	186	totalClearance	20
1000761928	186	totalCrosses	14
1000761928	186	totalLongBalls	41
1000761928	186	totalPasses	509
1000761928	186	totalShots	8
1000761928	186	totalTackles	16
1000761928	186	wonCorners	3
1000761928	186	yellowCards	3
1000761929	191	accurateCrosses	1
1000761929	191	accurateLongBalls	17
1000761929	191	accuratePasses	316
1000761929	191	blockedShots	7
1000761929	191	crossPct	0.1
1000761929	191	effectiveClearance	32
1000761929	191	effectiveTackles	8
1000761929	191	foulsCommitted	13
1000761929	191	interceptions	12
1000761929	191	longballPct	0.3
1000761929	191	offsides	5
1000761929	191	passPct	0.8
1000761929	191	penaltyKickGoals	0
1000761929	191	penaltyKickShots	0
1000761929	191	possessionPct	43.4
1000761929	191	redCards	0
1000761929	191	saves	4
1000761929	191	shotPct	0.3
1000761929	191	shotsOnTarget	5
1000761929	191	tacklePct	0.7
1000761929	191	totalClearance	32
1000761929	191	totalCrosses	13
1000761929	191	totalLongBalls	55
1000761929	191	totalPasses	390
1000761929	191	totalShots	15
1000761929	191	totalTackles	12
1000761929	191	wonCorners	5
1000761929	191	yellowCards	2
1000761929	4771	accurateCrosses	6
1000761929	4771	accurateLongBalls	24
1000761929	4771	accuratePasses	414
1000761929	4771	blockedShots	6
1000761929	4771	crossPct	0.3
1000761929	4771	effectiveClearance	16
1000761929	4771	effectiveTackles	8
1000761929	4771	foulsCommitted	13
1000761929	4771	interceptions	4
1000761929	4771	longballPct	0.4
1000761929	4771	offsides	3
1000761929	4771	passPct	0.8
1000761929	4771	penaltyKickGoals	0
1000761929	4771	penaltyKickShots	0
1000761929	4771	possessionPct	56.6
1000761929	4771	redCards	0
1000761929	4771	saves	3
1000761929	4771	shotPct	0.3
1000761929	4771	shotsOnTarget	5
1000761929	4771	tacklePct	0.6
1000761929	4771	totalClearance	16
1000761929	4771	totalCrosses	21
1000761929	4771	totalLongBalls	57
1000761929	4771	totalPasses	506
1000761929	4771	totalShots	16
1000761929	4771	totalTackles	13
1000761929	4771	wonCorners	5
1000761929	4771	yellowCards	2
1000761920	190	accurateCrosses	3
1000761920	190	accurateLongBalls	16
1000761920	190	accuratePasses	243
1000761920	190	blockedShots	6
1000761920	190	crossPct	0.3
1000761920	190	effectiveClearance	41
1000761920	190	effectiveTackles	16
1000761920	190	foulsCommitted	13
1000761920	190	interceptions	3
1000761920	190	longballPct	0.3
1000761920	190	offsides	0
1000761920	190	passPct	0.8
1000761920	190	penaltyKickGoals	0
1000761920	190	penaltyKickShots	1
1000761920	190	possessionPct	38.7
1000761920	190	redCards	0
1000761920	190	saves	6
1000761920	190	shotPct	0.3
1000761920	190	shotsOnTarget	4
1000761920	190	tacklePct	0.7
1000761920	190	totalClearance	41
1000761920	190	totalCrosses	10
1000761920	190	totalLongBalls	49
1000761920	190	totalPasses	323
1000761920	190	totalShots	14
1000761920	190	totalTackles	22
1000761920	190	wonCorners	3
1000761920	190	yellowCards	2
1000761920	18986	accurateCrosses	9
1000761920	18986	accurateLongBalls	40
1000761920	18986	accuratePasses	430
1000761920	18986	blockedShots	4
1000761920	18986	crossPct	0.3
1000761920	18986	effectiveClearance	21
1000761920	18986	effectiveTackles	5
1000761920	18986	foulsCommitted	5
1000761920	18986	interceptions	6
1000761920	18986	longballPct	0.6
1000761920	18986	offsides	3
1000761920	18986	passPct	0.9
1000761920	18986	penaltyKickGoals	0
1000761920	18986	penaltyKickShots	0
1000761920	18986	possessionPct	61.3
1000761920	18986	redCards	0
1000761920	18986	saves	2
1000761920	18986	shotPct	0.3
1000761920	18986	shotsOnTarget	7
1000761920	18986	tacklePct	0.6
1000761920	18986	totalClearance	21
1000761920	18986	totalCrosses	27
1000761920	18986	totalLongBalls	66
1000761920	18986	totalPasses	504
1000761920	18986	totalShots	21
1000761920	18986	totalTackles	9
1000761920	18986	wonCorners	12
1000761920	18986	yellowCards	0
1401933555	4771	accurateCrosses	1
1401933555	4771	accurateLongBalls	19
1401933555	4771	accuratePasses	355
1401933555	4771	blockedShots	5
1401933555	4771	crossPct	0.1
1401933555	4771	effectiveClearance	34
1401933555	4771	effectiveTackles	9
1401933555	4771	foulsCommitted	13
1401933555	4771	interceptions	12
1401933555	4771	longballPct	0.4
1401933555	4771	offsides	0
1401933555	4771	passPct	0.8
1401933555	4771	penaltyKickGoals	0
1401933555	4771	penaltyKickShots	0
1401933555	4771	possessionPct	43.7
1401933555	4771	redCards	0
1401933555	4771	saves	5
1401933555	4771	shotPct	0.2
1401933555	4771	shotsOnTarget	2
1401933555	4771	tacklePct	0.7
1401933555	4771	totalClearance	34
1401933555	4771	totalCrosses	11
1401933555	4771	totalLongBalls	54
1401933555	4771	totalPasses	449
1401933555	4771	totalShots	11
1401933555	4771	totalTackles	13
1401933555	4771	wonCorners	1
1401933555	4771	yellowCards	2
1401933555	9726	accurateCrosses	11
1401933555	9726	accurateLongBalls	28
1401933555	9726	accuratePasses	477
1401933555	9726	blockedShots	5
1401933555	9726	crossPct	0.4
1401933555	9726	effectiveClearance	21
1401933555	9726	effectiveTackles	6
1401933555	9726	foulsCommitted	14
1401933555	9726	interceptions	10
1401933555	9726	longballPct	0.6
1401933555	9726	offsides	1
1401933555	9726	passPct	0.8
1401933555	9726	penaltyKickGoals	0
1401933555	9726	penaltyKickShots	1
1401933555	9726	possessionPct	56.3
1401933555	9726	redCards	0
1401933555	9726	saves	1
1401933555	9726	shotPct	0.3
1401933555	9726	shotsOnTarget	6
1401933555	9726	tacklePct	0.4
1401933555	9726	totalClearance	21
1401933555	9726	totalCrosses	30
1401933555	9726	totalLongBalls	50
1401933555	9726	totalPasses	566
1401933555	9726	totalShots	19
1401933555	9726	totalTackles	14
1401933555	9726	wonCorners	7
1401933555	9726	yellowCards	2
1000761937	18267	accurateCrosses	4
1000761937	18267	accurateLongBalls	24
1000761937	18267	accuratePasses	365
1000761937	18267	blockedShots	6
1000761937	18267	crossPct	0.2
1000761937	18267	effectiveClearance	11
1000761937	18267	effectiveTackles	11
1000761937	18267	foulsCommitted	13
1000761937	18267	interceptions	6
1000761937	18267	longballPct	0.5
1000761937	18267	offsides	2
1000761937	18267	passPct	0.8
1000761937	18267	penaltyKickGoals	0
1000761937	18267	penaltyKickShots	0
1000761937	18267	possessionPct	49
1000761937	18267	redCards	0
1000761937	18267	saves	3
1000761937	18267	shotPct	0.4
1000761937	18267	shotsOnTarget	5
1000761937	18267	tacklePct	0.7
1000761937	18267	totalClearance	11
1000761937	18267	totalCrosses	19
1000761937	18267	totalLongBalls	53
1000761937	18267	totalPasses	448
1000761937	18267	totalShots	14
1000761937	18267	totalTackles	16
1000761937	18267	wonCorners	6
1000761937	18267	yellowCards	5
1000761937	18986	accurateCrosses	4
1000761937	18986	accurateLongBalls	34
1000761937	18986	accuratePasses	408
1000761937	18986	blockedShots	6
1000761937	18986	crossPct	0.4
1000761937	18986	effectiveClearance	27
1000761937	18986	effectiveTackles	12
1000761937	18986	foulsCommitted	6
1000761937	18986	interceptions	6
1000761937	18986	longballPct	0.5
1000761937	18986	offsides	2
1000761937	18986	passPct	0.9
1000761937	18986	penaltyKickGoals	0
1000761937	18986	penaltyKickShots	0
1000761937	18986	possessionPct	51
1000761937	18986	redCards	0
1000761937	18986	saves	5
1000761937	18986	shotPct	0.4
1000761937	18986	shotsOnTarget	5
1000761937	18986	tacklePct	0.5
1000761937	18986	totalClearance	27
1000761937	18986	totalCrosses	9
1000761937	18986	totalLongBalls	69
1000761937	18986	totalPasses	478
1000761937	18986	totalShots	14
1000761937	18986	totalTackles	24
1000761937	18986	wonCorners	2
1000761937	18986	yellowCards	2
1000761941	7318	accurateCrosses	2
1000761941	7318	accurateLongBalls	23
1000761941	7318	accuratePasses	280
1000761941	7318	blockedShots	2
1000761941	7318	crossPct	0.2
1000761941	7318	effectiveClearance	22
1000761941	7318	effectiveTackles	8
1000761941	7318	foulsCommitted	11
1000761941	7318	interceptions	8
1000761941	7318	longballPct	0.4
1000761941	7318	offsides	2
1000761941	7318	passPct	0.8
1000761941	7318	penaltyKickGoals	0
1000761941	7318	penaltyKickShots	0
1000761941	7318	possessionPct	56.9
1000761941	7318	redCards	0
1000761941	7318	saves	4
1000761941	7318	shotPct	0.2
1000761941	7318	shotsOnTarget	1
1000761941	7318	tacklePct	0.9
1000761941	7318	totalClearance	22
1000761941	7318	totalCrosses	9
1000761941	7318	totalLongBalls	61
1000761941	7318	totalPasses	358
1000761941	7318	totalShots	6
1000761941	7318	totalTackles	9
1000761941	7318	wonCorners	1
1000761941	7318	yellowCards	2
1000761941	10739	accurateCrosses	2
1000761941	10739	accurateLongBalls	15
1000761941	10739	accuratePasses	197
1000761941	10739	blockedShots	3
1000761941	10739	crossPct	0.2
1000761941	10739	effectiveClearance	20
1000761941	10739	effectiveTackles	11
1000761941	10739	foulsCommitted	15
1000761941	10739	interceptions	10
1000761941	10739	longballPct	0.4
1000761941	10739	offsides	4
1000761941	10739	passPct	0.7
1000761941	10739	penaltyKickGoals	0
1000761941	10739	penaltyKickShots	2
1000761941	10739	possessionPct	43.1
1000761941	10739	redCards	0
1000761941	10739	saves	0
1000761941	10739	shotPct	0.5
1000761941	10739	shotsOnTarget	9
1000761941	10739	tacklePct	0.6
1000761941	10739	totalClearance	20
1000761941	10739	totalCrosses	13
1000761941	10739	totalLongBalls	41
1000761941	10739	totalPasses	267
1000761941	10739	totalShots	19
1000761941	10739	totalTackles	19
1000761941	10739	wonCorners	6
1000761941	10739	yellowCards	2
1000761945	191	accurateCrosses	5
1000761945	191	accurateLongBalls	23
1000761945	191	accuratePasses	329
1000761945	191	blockedShots	1
1000761945	191	crossPct	0.4
1000761945	191	effectiveClearance	31
1000761945	191	effectiveTackles	5
1000761945	191	foulsCommitted	14
1000761945	191	interceptions	17
1000761945	191	longballPct	0.5
1000761945	191	offsides	0
1000761945	191	passPct	0.8
1000761945	191	penaltyKickGoals	0
1000761945	191	penaltyKickShots	0
1000761945	191	possessionPct	49.4
1000761945	191	redCards	0
1000761945	191	saves	4
1000761945	191	shotPct	0.4
1000761945	191	shotsOnTarget	3
1000761945	191	tacklePct	0.5
1000761945	191	totalClearance	31
1000761945	191	totalCrosses	14
1000761945	191	totalLongBalls	45
1000761945	191	totalPasses	412
1000761945	191	totalShots	8
1000761945	191	totalTackles	11
1000761945	191	wonCorners	2
1000761945	191	yellowCards	3
1000761945	17362	accurateCrosses	7
1000761945	17362	accurateLongBalls	32
1000761945	17362	accuratePasses	320
1000761945	17362	blockedShots	4
1000761945	17362	crossPct	0.3
1000761945	17362	effectiveClearance	17
1000761945	17362	effectiveTackles	11
1000761945	17362	foulsCommitted	16
1000761945	17362	interceptions	14
1000761945	17362	longballPct	0.6
1000761945	17362	offsides	2
1000761945	17362	passPct	0.8
1000761945	17362	penaltyKickGoals	0
1000761945	17362	penaltyKickShots	0
1000761945	17362	possessionPct	50.6
1000761945	17362	redCards	0
1000761945	17362	saves	2
1000761945	17362	shotPct	0.4
1000761945	17362	shotsOnTarget	6
1000761945	17362	tacklePct	0.6
1000761945	17362	totalClearance	17
1000761945	17362	totalCrosses	26
1000761945	17362	totalLongBalls	56
1000761945	17362	totalPasses	415
1000761945	17362	totalShots	14
1000761945	17362	totalTackles	17
1000761945	17362	wonCorners	8
1000761945	17362	yellowCards	3
1000761944	6077	accurateCrosses	6
1000761944	6077	accurateLongBalls	20
1000761944	6077	accuratePasses	270
1000761944	6077	blockedShots	8
1000761944	6077	crossPct	0.3
1000761944	6077	effectiveClearance	18
1000761944	6077	effectiveTackles	7
1000761944	6077	foulsCommitted	6
1000761944	6077	interceptions	5
1000761944	6077	longballPct	0.5
1000761944	6077	offsides	0
1000761944	6077	passPct	0.8
1000761944	6077	penaltyKickGoals	0
1000761944	6077	penaltyKickShots	0
1000761944	6077	possessionPct	41.2
1000761944	6077	redCards	0
1000761944	6077	saves	0
1000761944	6077	shotPct	0.3
1000761944	6077	shotsOnTarget	6
1000761944	6077	tacklePct	0.5
1000761944	6077	totalClearance	18
1000761944	6077	totalCrosses	23
1000761944	6077	totalLongBalls	37
1000761944	6077	totalPasses	322
1000761944	6077	totalShots	23
1000761944	6077	totalTackles	13
1000761944	6077	wonCorners	9
1000761944	6077	yellowCards	1
1000761944	21812	accurateCrosses	4
1000761944	21812	accurateLongBalls	18
1000761944	21812	accuratePasses	424
1000761944	21812	blockedShots	6
1000761944	21812	crossPct	0.2
1000761944	21812	effectiveClearance	30
1000761944	21812	effectiveTackles	8
1000761944	21812	foulsCommitted	13
1000761944	21812	interceptions	8
1000761944	21812	longballPct	0.5
1000761944	21812	offsides	1
1000761944	21812	passPct	0.9
1000761944	21812	penaltyKickGoals	0
1000761944	21812	penaltyKickShots	0
1000761944	21812	possessionPct	58.8
1000761944	21812	redCards	0
1000761944	21812	saves	6
1000761944	21812	shotPct	0.1
1000761944	21812	shotsOnTarget	1
1000761944	21812	tacklePct	0.5
1000761944	21812	totalClearance	30
1000761944	21812	totalCrosses	17
1000761944	21812	totalLongBalls	38
1000761944	21812	totalPasses	479
1000761944	21812	totalShots	13
1000761944	21812	totalTackles	15
1000761944	21812	wonCorners	3
1000761944	21812	yellowCards	0
1000761943	184	accurateCrosses	5
1000761943	184	accurateLongBalls	15
1000761943	184	accuratePasses	356
1000761943	184	blockedShots	2
1000761943	184	crossPct	0.4
1000761943	184	effectiveClearance	38
1000761943	184	effectiveTackles	10
1000761943	184	foulsCommitted	13
1000761943	184	interceptions	11
1000761943	184	longballPct	0.4
1000761943	184	offsides	4
1000761943	184	passPct	0.8
1000761943	184	penaltyKickGoals	0
1000761943	184	penaltyKickShots	0
1000761943	184	possessionPct	49.2
1000761943	184	redCards	0
1000761943	184	saves	7
1000761943	184	shotPct	0.2
1000761943	184	shotsOnTarget	1
1000761943	184	tacklePct	0.7
1000761943	184	totalClearance	38
1000761943	184	totalCrosses	14
1000761943	184	totalLongBalls	37
1000761943	184	totalPasses	438
1000761943	184	totalShots	6
1000761943	184	totalTackles	14
1000761943	184	wonCorners	4
1000761943	184	yellowCards	2
1000761943	185	accurateCrosses	7
1000761943	185	accurateLongBalls	22
1000761943	185	accuratePasses	359
1000761943	185	blockedShots	11
1000761943	185	crossPct	0.3
1000761943	185	effectiveClearance	11
1000761943	185	effectiveTackles	7
1000761943	185	foulsCommitted	11
1000761943	185	interceptions	12
1000761943	185	longballPct	0.4
1000761943	185	offsides	4
1000761943	185	passPct	0.8
1000761943	185	penaltyKickGoals	0
1000761943	185	penaltyKickShots	0
1000761943	185	possessionPct	50.8
1000761943	185	redCards	0
1000761943	185	saves	0
1000761943	185	shotPct	0.4
1000761943	185	shotsOnTarget	10
1000761943	185	tacklePct	0.6
1000761943	185	totalClearance	11
1000761943	185	totalCrosses	22
1000761943	185	totalLongBalls	60
1000761943	185	totalPasses	444
1000761943	185	totalShots	27
1000761943	185	totalTackles	11
1000761943	185	wonCorners	6
1000761943	185	yellowCards	0
1401817032	8	batting.RBIs	4
1401817032	8	batting.atBats	32
1401817032	8	batting.avg	.188
1401817032	8	batting.doubles	0
1401817032	8	batting.hits	6
1401817032	8	batting.homeRuns	0
1401817032	8	batting.runnersLeftOnBase	8
1401817032	8	batting.runs	4
1401817032	8	batting.stolenBases	3
1401817032	8	batting.strikeouts	15
1401817032	8	batting.triples	0
1401817032	8	batting.walks	2
1401817032	8	fielding.errors	2
1401817032	8	pitching.ERA	5.63
1401817032	8	pitching.earnedRuns	5
1401817032	8	pitching.hits	8
1401817032	8	pitching.homeRuns	1
1401817032	8	pitching.pitches	120
1401817032	8	pitching.strikeouts	4
1401817032	8	pitching.walks	3
1401817032	22	batting.RBIs	5
1401817032	22	batting.atBats	32
1401817032	22	batting.avg	.250
1401817032	22	batting.doubles	2
1401817032	22	batting.hits	8
1401817032	22	batting.homeRuns	1
1401817032	22	batting.runnersLeftOnBase	8
1401817032	22	batting.runs	6
1401817032	22	batting.stolenBases	1
1401817032	22	batting.strikeouts	4
1401817032	22	batting.triples	0
1401817032	22	batting.walks	3
1401817032	22	fielding.errors	0
1401817032	22	pitching.ERA	4.00
1401817032	22	pitching.earnedRuns	4
1401817032	22	pitching.hits	6
1401817032	22	pitching.homeRuns	0
1401817032	22	pitching.pitches	148
1401817032	22	pitching.strikeouts	15
1401817032	22	pitching.walks	2
1401817034	10	batting.RBIs	1
1401817034	10	batting.atBats	30
1401817034	10	batting.avg	.100
1401817034	10	batting.doubles	1
1401817034	10	batting.hits	3
1401817034	10	batting.homeRuns	0
1401817034	10	batting.runnersLeftOnBase	11
1401817034	10	batting.runs	1
1401817034	10	batting.stolenBases	0
1401817034	10	batting.strikeouts	13
1401817034	10	batting.triples	0
1401817034	10	batting.walks	4
1401817034	10	fielding.errors	0
1401817034	10	pitching.ERA	6.00
1401817034	10	pitching.earnedRuns	6
1401817034	10	pitching.hits	11
1401817034	10	pitching.homeRuns	0
1401817034	10	pitching.pitches	152
1401817034	10	pitching.strikeouts	6
1401817034	10	pitching.walks	2
1401817034	30	batting.RBIs	6
1401817034	30	batting.atBats	37
1401817034	30	batting.avg	.297
1401817034	30	batting.doubles	2
1401817034	30	batting.hits	11
1401817034	30	batting.homeRuns	0
1401817034	30	batting.runnersLeftOnBase	18
1401817034	30	batting.runs	6
1401817034	30	batting.stolenBases	1
1401817034	30	batting.strikeouts	6
1401817034	30	batting.triples	0
1401817034	30	batting.walks	2
1401817034	30	fielding.errors	0
1401817034	30	pitching.ERA	1.00
1401817034	30	pitching.earnedRuns	1
1401817034	30	pitching.hits	3
1401817034	30	pitching.homeRuns	0
1401817034	30	pitching.pitches	144
1401817034	30	pitching.strikeouts	13
1401817034	30	pitching.walks	4
1401923610	1	batting.RBIs	3
1401923610	1	batting.atBats	29
1401923610	1	batting.avg	.172
1401923610	1	batting.doubles	0
1401923610	1	batting.hits	5
1401923610	1	batting.homeRuns	1
1401923610	1	batting.runnersLeftOnBase	15
1401923610	1	batting.runs	4
1401923610	1	batting.stolenBases	0
1401923610	1	batting.strikeouts	10
1401923610	1	batting.triples	0
1401923610	1	batting.walks	4
1401923610	1	fielding.errors	1
1401923610	1	pitching.ERA	0.00
1401923610	1	pitching.earnedRuns	0
1401923610	1	pitching.hits	9
1401923610	1	pitching.homeRuns	0
1401923610	1	pitching.pitches	136
1401923610	1	pitching.strikeouts	4
1401923610	1	pitching.walks	1
1401923610	14	batting.RBIs	0
1401923610	14	batting.atBats	36
1401923610	14	batting.avg	.250
1401923610	14	batting.doubles	4
1401923610	14	batting.hits	9
1401923610	14	batting.homeRuns	0
1401923610	14	batting.runnersLeftOnBase	19
1401923610	14	batting.runs	2
1401923610	14	batting.stolenBases	0
1401923610	14	batting.strikeouts	4
1401923610	14	batting.triples	0
1401923610	14	batting.walks	1
1401923610	14	fielding.errors	1
1401923610	14	pitching.ERA	4.50
1401923610	14	pitching.earnedRuns	4
1401923610	14	pitching.hits	5
1401923610	14	pitching.homeRuns	1
1401923610	14	pitching.pitches	138
1401923610	14	pitching.strikeouts	10
1401923610	14	pitching.walks	4
1401817050	1	batting.RBIs	4
1401817050	1	batting.atBats	27
1401817050	1	batting.avg	.148
1401817050	1	batting.doubles	2
1401817050	1	batting.hits	4
1401817050	1	batting.homeRuns	1
1401817050	1	batting.runnersLeftOnBase	4
1401817050	1	batting.runs	4
1401817050	1	batting.stolenBases	0
1401817050	1	batting.strikeouts	5
1401817050	1	batting.triples	0
1401817050	1	batting.walks	1
1401817050	1	fielding.errors	1
1401817050	1	pitching.ERA	2.00
1401817050	1	pitching.earnedRuns	2
1401817050	1	pitching.hits	6
1401817050	1	pitching.homeRuns	1
1401817050	1	pitching.pitches	137
1401817050	1	pitching.strikeouts	9
1401817050	1	pitching.walks	3
1401817050	14	batting.RBIs	2
1401817050	14	batting.atBats	31
1401817050	14	batting.avg	.194
1401817050	14	batting.doubles	0
1401817050	14	batting.hits	6
1401817050	14	batting.homeRuns	1
1401817050	14	batting.runnersLeftOnBase	9
1401817050	14	batting.runs	2
1401817050	14	batting.stolenBases	0
1401817050	14	batting.strikeouts	9
1401817050	14	batting.triples	0
1401817050	14	batting.walks	3
1401817050	14	fielding.errors	0
1401817050	14	pitching.ERA	4.50
1401817050	14	pitching.earnedRuns	4
1401817050	14	pitching.hits	4
1401817050	14	pitching.homeRuns	1
1401817050	14	pitching.pitches	122
1401817050	14	pitching.strikeouts	5
1401817050	14	pitching.walks	1
1401817047	8	batting.RBIs	4
1401817047	8	batting.atBats	32
1401817047	8	batting.avg	.188
1401817047	8	batting.doubles	1
1401817047	8	batting.hits	6
1401817047	8	batting.homeRuns	2
1401817047	8	batting.runnersLeftOnBase	8
1401817047	8	batting.runs	4
1401817047	8	batting.stolenBases	0
1401817047	8	batting.strikeouts	11
1401817047	8	batting.triples	0
1401817047	8	batting.walks	1
1401817047	8	fielding.errors	0
1401817047	8	pitching.ERA	1.00
1401817047	8	pitching.earnedRuns	1
1401817047	8	pitching.hits	6
1401817047	8	pitching.homeRuns	0
1401817047	8	pitching.pitches	148
1401817047	8	pitching.strikeouts	7
1401817047	8	pitching.walks	4
1401817047	22	batting.RBIs	1
1401817047	22	batting.atBats	33
1401817047	22	batting.avg	.182
1401817047	22	batting.doubles	3
1401817047	22	batting.hits	6
1401817047	22	batting.homeRuns	0
1401817047	22	batting.runnersLeftOnBase	22
1401817047	22	batting.runs	1
1401817047	22	batting.stolenBases	0
1401817047	22	batting.strikeouts	7
1401817047	22	batting.triples	0
1401817047	22	batting.walks	4
1401817047	22	fielding.errors	1
1401817047	22	pitching.ERA	4.00
1401817047	22	pitching.earnedRuns	4
1401817047	22	pitching.hits	6
1401817047	22	pitching.homeRuns	2
1401817047	22	pitching.pitches	123
1401817047	22	pitching.strikeouts	11
1401817047	22	pitching.walks	1
1401817049	10	batting.RBIs	9
1401817049	10	batting.atBats	36
1401817049	10	batting.avg	.333
1401817049	10	batting.doubles	1
1401817049	10	batting.hits	12
1401817049	10	batting.homeRuns	4
1401817049	10	batting.runnersLeftOnBase	19
1401817049	10	batting.runs	9
1401817049	10	batting.stolenBases	1
1401817049	10	batting.strikeouts	11
1401817049	10	batting.triples	0
1401817049	10	batting.walks	4
1401817049	10	fielding.errors	1
1401817049	10	pitching.ERA	2.00
1401817049	10	pitching.earnedRuns	2
1401817049	10	pitching.hits	6
1401817049	10	pitching.homeRuns	1
1401817049	10	pitching.pitches	152
1401817049	10	pitching.strikeouts	9
1401817049	10	pitching.walks	3
1401817049	30	batting.RBIs	2
1401817049	30	batting.atBats	33
1401817049	30	batting.avg	.182
1401817049	30	batting.doubles	1
1401817049	30	batting.hits	6
1401817049	30	batting.homeRuns	1
1401817049	30	batting.runnersLeftOnBase	13
1401817049	30	batting.runs	2
1401817049	30	batting.stolenBases	2
1401817049	30	batting.strikeouts	9
1401817049	30	batting.triples	0
1401817049	30	batting.walks	3
1401817049	30	fielding.errors	1
1401817049	30	pitching.ERA	10.13
1401817049	30	pitching.earnedRuns	9
1401817049	30	pitching.hits	12
1401817049	30	pitching.homeRuns	4
1401817049	30	pitching.pitches	173
1401817049	30	pitching.strikeouts	11
1401817049	30	pitching.walks	4
1401817062	8	batting.RBIs	5
1401817062	8	batting.atBats	36
1401817062	8	batting.avg	.306
1401817062	8	batting.doubles	2
1401817062	8	batting.hits	11
1401817062	8	batting.homeRuns	1
1401817062	8	batting.runnersLeftOnBase	26
1401817062	8	batting.runs	5
1401817062	8	batting.stolenBases	2
1401817062	8	batting.strikeouts	12
1401817062	8	batting.triples	0
1401817062	8	batting.walks	6
1401817062	8	fielding.errors	1
1401817062	8	pitching.ERA	1.00
1401817062	8	pitching.earnedRuns	1
1401817062	8	pitching.hits	4
1401817062	8	pitching.homeRuns	0
1401817062	8	pitching.pitches	132
1401817062	8	pitching.strikeouts	6
1401817062	8	pitching.walks	4
1401817062	22	batting.RBIs	1
1401817062	22	batting.atBats	32
1401817062	22	batting.avg	.125
1401817062	22	batting.doubles	1
1401817062	22	batting.hits	4
1401817062	22	batting.homeRuns	0
1401817062	22	batting.runnersLeftOnBase	13
1401817062	22	batting.runs	1
1401817062	22	batting.stolenBases	0
1401817062	22	batting.strikeouts	6
1401817062	22	batting.triples	0
1401817062	22	batting.walks	4
1401817062	22	fielding.errors	0
1401817062	22	pitching.ERA	5.00
1401817062	22	pitching.earnedRuns	5
1401817062	22	pitching.hits	11
1401817062	22	pitching.homeRuns	1
1401817062	22	pitching.pitches	167
1401817062	22	pitching.strikeouts	12
1401817062	22	pitching.walks	6
1401817064	10	batting.RBIs	5
1401817064	10	batting.atBats	31
1401817064	10	batting.avg	.226
1401817064	10	batting.doubles	2
1401817064	10	batting.hits	7
1401817064	10	batting.homeRuns	2
1401817064	10	batting.runnersLeftOnBase	8
1401817064	10	batting.runs	6
1401817064	10	batting.stolenBases	3
1401817064	10	batting.strikeouts	7
1401817064	10	batting.triples	0
1401817064	10	batting.walks	3
1401817064	10	fielding.errors	2
1401817064	10	pitching.ERA	2.00
1401817064	10	pitching.earnedRuns	2
1401817064	10	pitching.hits	9
1401817064	10	pitching.homeRuns	0
1401817064	10	pitching.pitches	181
1401817064	10	pitching.strikeouts	8
1401817064	10	pitching.walks	7
1401817064	30	batting.RBIs	3
1401817064	30	batting.atBats	36
1401817064	30	batting.avg	.250
1401817064	30	batting.doubles	1
1401817064	30	batting.hits	9
1401817064	30	batting.homeRuns	0
1401817064	30	batting.runnersLeftOnBase	23
1401817064	30	batting.runs	4
1401817064	30	batting.stolenBases	2
1401817064	30	batting.strikeouts	8
1401817064	30	batting.triples	0
1401817064	30	batting.walks	7
1401817064	30	fielding.errors	1
1401817064	30	pitching.ERA	6.75
1401817064	30	pitching.earnedRuns	6
1401817064	30	pitching.hits	7
1401817064	30	pitching.homeRuns	2
1401817064	30	pitching.pitches	127
1401817064	30	pitching.strikeouts	7
1401817064	30	pitching.walks	3
1401817088	1	batting.RBIs	9
1401817088	1	batting.atBats	40
1401817088	1	batting.avg	.300
1401817088	1	batting.doubles	2
1401817088	1	batting.hits	12
1401817088	1	batting.homeRuns	4
1401817088	1	batting.runnersLeftOnBase	24
1401817088	1	batting.runs	10
1401817088	1	batting.stolenBases	0
1401817088	1	batting.strikeouts	12
1401817088	1	batting.triples	0
1401817088	1	batting.walks	6
1401817088	1	fielding.errors	1
1401817088	1	pitching.ERA	2.00
1401817088	1	pitching.earnedRuns	2
1401817088	1	pitching.hits	9
1401817088	1	pitching.homeRuns	0
1401817088	1	pitching.pitches	135
1401817088	1	pitching.strikeouts	11
1401817088	1	pitching.walks	1
1401817088	10	batting.RBIs	2
1401817088	10	batting.atBats	35
1401817088	10	batting.avg	.257
1401817088	10	batting.doubles	0
1401817088	10	batting.hits	9
1401817088	10	batting.homeRuns	0
1401817088	10	batting.runnersLeftOnBase	16
1401817088	10	batting.runs	2
1401817088	10	batting.stolenBases	0
1401817088	10	batting.strikeouts	11
1401817088	10	batting.triples	1
1401817088	10	batting.walks	1
1401817088	10	fielding.errors	2
1401817088	10	pitching.ERA	9.00
1401817088	10	pitching.earnedRuns	9
1401817088	10	pitching.hits	12
1401817088	10	pitching.homeRuns	4
1401817088	10	pitching.pitches	188
1401817088	10	pitching.strikeouts	12
1401817088	10	pitching.walks	6
1401817078	22	batting.RBIs	0
1401817078	22	batting.atBats	30
1401817078	22	batting.avg	.133
1401817078	22	batting.doubles	0
1401817078	22	batting.hits	4
1401817078	22	batting.homeRuns	0
1401817078	22	batting.runnersLeftOnBase	14
1401817078	22	batting.runs	0
1401817078	22	batting.stolenBases	0
1401817078	22	batting.strikeouts	6
1401817078	22	batting.triples	0
1401817078	22	batting.walks	3
1401817078	22	fielding.errors	1
1401817078	22	pitching.ERA	2.00
1401817078	22	pitching.earnedRuns	2
1401817078	22	pitching.hits	6
1401817078	22	pitching.homeRuns	1
1401817078	22	pitching.pitches	138
1401817078	22	pitching.strikeouts	12
1401817078	22	pitching.walks	2
1401817078	30	batting.RBIs	2
1401817078	30	batting.atBats	33
1401817078	30	batting.avg	.182
1401817078	30	batting.doubles	0
1401817078	30	batting.hits	6
1401817078	30	batting.homeRuns	1
1401817078	30	batting.runnersLeftOnBase	8
1401817078	30	batting.runs	2
1401817078	30	batting.stolenBases	0
1401817078	30	batting.strikeouts	12
1401817078	30	batting.triples	0
1401817078	30	batting.walks	2
1401817078	30	fielding.errors	0
1401817078	30	pitching.ERA	0.00
1401817078	30	pitching.earnedRuns	0
1401817078	30	pitching.hits	4
1401817078	30	pitching.homeRuns	0
1401817078	30	pitching.pitches	135
1401817078	30	pitching.strikeouts	6
1401817078	30	pitching.walks	3
1401817075	14	batting.RBIs	6
1401817075	14	batting.atBats	33
1401817075	14	batting.avg	.303
1401817075	14	batting.doubles	5
1401817075	14	batting.hits	10
1401817075	14	batting.homeRuns	0
1401817075	14	batting.runnersLeftOnBase	25
1401817075	14	batting.runs	6
1401817075	14	batting.stolenBases	0
1401817075	14	batting.strikeouts	6
1401817075	14	batting.triples	0
1401817075	14	batting.walks	5
1401817075	14	fielding.errors	0
1401817075	14	pitching.ERA	5.00
1401817075	14	pitching.earnedRuns	5
1401817075	14	pitching.hits	12
1401817075	14	pitching.homeRuns	1
1401817075	14	pitching.pitches	141
1401817075	14	pitching.strikeouts	11
1401817075	14	pitching.walks	1
1401817075	17	batting.RBIs	5
1401817075	17	batting.atBats	38
1401817075	17	batting.avg	.316
1401817075	17	batting.doubles	1
1401817075	17	batting.hits	12
1401817075	17	batting.homeRuns	1
1401817075	17	batting.runnersLeftOnBase	16
1401817075	17	batting.runs	5
1401817075	17	batting.stolenBases	1
1401817075	17	batting.strikeouts	11
1401817075	17	batting.triples	0
1401817075	17	batting.walks	1
1401817075	17	fielding.errors	1
1401817075	17	pitching.ERA	5.63
1401817075	17	pitching.earnedRuns	5
1401817075	17	pitching.hits	10
1401817075	17	pitching.homeRuns	0
1401817075	17	pitching.pitches	154
1401817075	17	pitching.strikeouts	6
1401817075	17	pitching.walks	5
1401817073	1	batting.RBIs	3
1401817073	1	batting.atBats	38
1401817073	1	batting.avg	.289
1401817073	1	batting.doubles	2
1401817073	1	batting.hits	11
1401817073	1	batting.homeRuns	1
1401817073	1	batting.runnersLeftOnBase	25
1401817073	1	batting.runs	3
1401817073	1	batting.stolenBases	2
1401817073	1	batting.strikeouts	17
1401817073	1	batting.triples	0
1401817073	1	batting.walks	4
1401817073	1	fielding.errors	1
1401817073	1	pitching.ERA	5.63
1401817073	1	pitching.earnedRuns	5
1401817073	1	pitching.hits	8
1401817073	1	pitching.homeRuns	0
1401817073	1	pitching.pitches	150
1401817073	1	pitching.strikeouts	12
1401817073	1	pitching.walks	5
1401817073	10	batting.RBIs	6
1401817073	10	batting.atBats	31
1401817073	10	batting.avg	.258
1401817073	10	batting.doubles	3
1401817073	10	batting.hits	8
1401817073	10	batting.homeRuns	0
1401817073	10	batting.runnersLeftOnBase	14
1401817073	10	batting.runs	6
1401817073	10	batting.stolenBases	0
1401817073	10	batting.strikeouts	12
1401817073	10	batting.triples	0
1401817073	10	batting.walks	5
1401817073	10	fielding.errors	0
1401817073	10	pitching.ERA	3.00
1401817073	10	pitching.earnedRuns	3
1401817073	10	pitching.hits	11
1401817073	10	pitching.homeRuns	1
1401817073	10	pitching.pitches	173
1401817073	10	pitching.strikeouts	17
1401817073	10	pitching.walks	4
1401817090	14	batting.RBIs	1
1401817090	14	batting.atBats	31
1401817090	14	batting.avg	.161
1401817090	14	batting.doubles	2
1401817090	14	batting.hits	5
1401817090	14	batting.homeRuns	0
1401817090	14	batting.runnersLeftOnBase	16
1401817090	14	batting.runs	1
1401817090	14	batting.stolenBases	0
1401817090	14	batting.strikeouts	5
1401817090	14	batting.triples	0
1401817090	14	batting.walks	3
1401817090	14	fielding.errors	1
1401817090	14	pitching.ERA	3.00
1401817090	14	pitching.earnedRuns	3
1401817090	14	pitching.hits	6
1401817090	14	pitching.homeRuns	1
1401817090	14	pitching.pitches	150
1401817090	14	pitching.strikeouts	12
1401817090	14	pitching.walks	6
1401817090	17	batting.RBIs	5
1401817090	17	batting.atBats	33
1401817090	17	batting.avg	.182
1401817090	17	batting.doubles	1
1401817090	17	batting.hits	6
1401817090	17	batting.homeRuns	1
1401817090	17	batting.runnersLeftOnBase	17
1401817090	17	batting.runs	5
1401817090	17	batting.stolenBases	2
1401817090	17	batting.strikeouts	12
1401817090	17	batting.triples	1
1401817090	17	batting.walks	6
1401817090	17	fielding.errors	0
1401817090	17	pitching.ERA	1.00
1401817090	17	pitching.earnedRuns	1
1401817090	17	pitching.hits	5
1401817090	17	pitching.homeRuns	0
1401817090	17	pitching.pitches	121
1401817090	17	pitching.strikeouts	5
1401817090	17	pitching.walks	3
1401817093	22	batting.RBIs	0
1401817093	22	batting.atBats	34
1401817093	22	batting.avg	.206
1401817093	22	batting.doubles	3
1401817093	22	batting.hits	7
1401817093	22	batting.homeRuns	0
1401817093	22	batting.runnersLeftOnBase	18
1401817093	22	batting.runs	1
1401817093	22	batting.stolenBases	1
1401817093	22	batting.strikeouts	8
1401817093	22	batting.triples	0
1401817093	22	batting.walks	5
1401817093	22	fielding.errors	1
1401817093	22	pitching.ERA	12.00
1401817093	22	pitching.earnedRuns	12
1401817093	22	pitching.hits	17
1401817093	22	pitching.homeRuns	1
1401817093	22	pitching.pitches	167
1401817093	22	pitching.strikeouts	9
1401817093	22	pitching.walks	5
1401817093	30	batting.RBIs	12
1401817093	30	batting.atBats	44
1401817093	30	batting.avg	.386
1401817093	30	batting.doubles	5
1401817093	30	batting.hits	17
1401817093	30	batting.homeRuns	1
1401817093	30	batting.runnersLeftOnBase	26
1401817093	30	batting.runs	12
1401817093	30	batting.stolenBases	0
1401817093	30	batting.strikeouts	9
1401817093	30	batting.triples	0
1401817093	30	batting.walks	5
1401817093	30	fielding.errors	1
1401817093	30	pitching.ERA	0.00
1401817093	30	pitching.earnedRuns	0
1401817093	30	pitching.hits	7
1401817093	30	pitching.homeRuns	0
1401817093	30	pitching.pitches	188
1401817093	30	pitching.strikeouts	8
1401817093	30	pitching.walks	5
1401817108	22	batting.RBIs	7
1401817108	22	batting.atBats	33
1401817108	22	batting.avg	.364
1401817108	22	batting.doubles	5
1401817108	22	batting.hits	12
1401817108	22	batting.homeRuns	2
1401817108	22	batting.runnersLeftOnBase	18
1401817108	22	batting.runs	7
1401817108	22	batting.stolenBases	1
1401817108	22	batting.strikeouts	5
1401817108	22	batting.triples	0
1401817108	22	batting.walks	4
1401817108	22	fielding.errors	0
1401817108	22	pitching.ERA	3.00
1401817108	22	pitching.earnedRuns	3
1401817108	22	pitching.hits	8
1401817108	22	pitching.homeRuns	2
1401817108	22	pitching.pitches	136
1401817108	22	pitching.strikeouts	8
1401817108	22	pitching.walks	0
1401817108	30	batting.RBIs	3
1401817108	30	batting.atBats	35
1401817108	30	batting.avg	.229
1401817108	30	batting.doubles	4
1401817108	30	batting.hits	8
1401817108	30	batting.homeRuns	2
1401817108	30	batting.runnersLeftOnBase	11
1401817108	30	batting.runs	3
1401817108	30	batting.stolenBases	0
1401817108	30	batting.strikeouts	8
1401817108	30	batting.triples	0
1401817108	30	batting.walks	0
1401817108	30	fielding.errors	0
1401817108	30	pitching.ERA	7.88
1401817108	30	pitching.earnedRuns	7
1401817108	30	pitching.hits	12
1401817108	30	pitching.homeRuns	2
1401817108	30	pitching.pitches	134
1401817108	30	pitching.strikeouts	5
1401817108	30	pitching.walks	4
1401817105	14	batting.RBIs	5
1401817105	14	batting.atBats	27
1401817105	14	batting.avg	.185
1401817105	14	batting.doubles	1
1401817105	14	batting.hits	5
1401817105	14	batting.homeRuns	2
1401817105	14	batting.runnersLeftOnBase	6
1401817105	14	batting.runs	5
1401817105	14	batting.stolenBases	0
1401817105	14	batting.strikeouts	9
1401817105	14	batting.triples	0
1401817105	14	batting.walks	3
1401817105	14	fielding.errors	0
1401817105	14	pitching.ERA	1.00
1401817105	14	pitching.earnedRuns	1
1401817105	14	pitching.hits	7
1401817105	14	pitching.homeRuns	0
1401817105	14	pitching.pitches	141
1401817105	14	pitching.strikeouts	7
1401817105	14	pitching.walks	1
1401817105	17	batting.RBIs	1
1401817105	17	batting.atBats	32
1401817105	17	batting.avg	.219
1401817105	17	batting.doubles	2
1401817105	17	batting.hits	7
1401817105	17	batting.homeRuns	0
1401817105	17	batting.runnersLeftOnBase	9
1401817105	17	batting.runs	1
1401817105	17	batting.stolenBases	0
1401817105	17	batting.strikeouts	7
1401817105	17	batting.triples	0
1401817105	17	batting.walks	1
1401817105	17	fielding.errors	0
1401817105	17	pitching.ERA	5.63
1401817105	17	pitching.earnedRuns	5
1401817105	17	pitching.hits	5
1401817105	17	pitching.homeRuns	2
1401817105	17	pitching.pitches	136
1401817105	17	pitching.strikeouts	9
1401817105	17	pitching.walks	3
\.
COPY seed_game_leaders (game_id, team_id, stat_name, display_name, stat_value, display_value, player_name, player_short_name) FROM stdin;
1401873085	33	passingYards	Passing Yards	251	13/27, 251 YDS, 1 TD	Jacoby Brissett	J. Brissett
1401873085	33	receivingYards	Receiving Yards	110	5 REC, 110 YDS, 1 TD	Zay Flowers	Z. Flowers
1401873085	33	rushingYards	Rushing Yards	83	20 CAR, 83 YDS	Derrick Henry	D. Henry
1401873085	33	sacks	Sacks	2.5	2.5	Mike Green	M. Green
1401873085	33	totalTackles	Tackles	11	11	T.J. Tampa	T.J. Tampa
1401873085	34	passingYards	Passing Yards	346	26/42, 346 YDS, 2 TD	C.J. Stroud	C.J. Stroud
1401873085	34	receivingYards	Receiving Yards	102	6 REC, 102 YDS	Nico Collins	N. Collins
1401873085	34	rushingYards	Rushing Yards	35	13 CAR, 35 YDS	David Montgomery	D. Montgomery
1401873085	34	totalTackles	Tackles	11	11	Reed Blankenship	R. Blankenship
1401873103	7	passingYards	Passing Yards	258	23/27, 258 YDS, 3 TD	Bo Nix	B. Nix
1401873103	7	receivingYards	Receiving Yards	115	8 REC, 115 YDS, 2 TD	Pat Bryant	P. Bryant
1401873103	7	rushingYards	Rushing Yards	90	18 CAR, 90 YDS, 1 TD	Jonah Coleman	J. Coleman
1401873103	7	sacks	Sacks	1	1	Alex Singleton	A. Singleton
1401873103	7	totalTackles	Tackles	6	6	Alex Singleton	A. Singleton
1401873103	15	passingYards	Passing Yards	162	15/25, 162 YDS, 1 TD	Kyle McCord	K. McCord
1401873103	15	receivingYards	Receiving Yards	70	4 REC, 70 YDS	Caleb Douglas	C. Douglas
1401873103	15	rushingYards	Rushing Yards	32	7 CAR, 32 YDS	Ollie Gordon II	O. Gordon II
1401873103	15	sacks	Sacks	1	1	Chop Robinson	C. Robinson
1401873103	15	totalTackles	Tackles	11	11	Jacob Rodriguez	J. Rodriguez
1401873107	23	passingYards	Passing Yards	286	20/29, 286 YDS, 1 TD, 1 INT	Mason Rudolph	M. Rudolph
1401873107	23	receivingYards	Receiving Yards	59	4 REC, 59 YDS	DK Metcalf	D. Metcalf
1401873107	23	rushingYards	Rushing Yards	63	18 CAR, 63 YDS	Jaylen Warren	J. Warren
1401873107	23	sacks	Sacks	1	1	T.J. Watt	T.J. Watt
1401873107	23	totalTackles	Tackles	12	12	Payton Wilson	P. Wilson
1401873107	34	passingYards	Passing Yards	238	25/39, 238 YDS, 1 TD, 1 INT	C.J. Stroud	C.J. Stroud
1401873107	34	receivingYards	Receiving Yards	83	4 REC, 83 YDS	Xavier Hutchinson	X. Hutchinson
1401873107	34	rushingYards	Rushing Yards	45	10 CAR, 45 YDS	Woody Marks	W. Marks
1401873107	34	totalTackles	Tackles	9	9	Tommy Togiai	T. Togiai
1401873108	6	passingYards	Passing Yards	193	16/24, 193 YDS, 1 TD, 2 INT	Dak Prescott	D. Prescott
1401873108	6	receivingYards	Receiving Yards	99	5 REC, 99 YDS, 1 TD	CeeDee Lamb	C. Lamb
1401873108	6	rushingYards	Rushing Yards	32	14 CAR, 32 YDS	Javonte Williams	J. Williams
1401873108	6	sacks	Sacks	1	1	Elijah Garcia	E. Garcia
1401873108	6	totalTackles	Tackles	9	9	Quinnen Williams	Q. Williams
1401873108	26	passingYards	Passing Yards	137	10/14, 137 YDS	Sam Darnold	S. Darnold
1401873108	26	receivingYards	Receiving Yards	34	1 REC, 34 YDS	AJ Barner	A. Barner
1401873108	26	rushingYards	Rushing Yards	111	23 CAR, 111 YDS, 2 TD	Zach Charbonnet	Z. Charbonnet
1401873108	26	sacks	Sacks	1	1	Dante Fowler Jr.	D. Fowler Jr.
1401873108	26	totalTackles	Tackles	7	7	Ernest Jones IV	E. Jones IV
1401873112	7	passingYards	Passing Yards	314	24/37, 314 YDS, 1 TD, 1 INT	Bo Nix	B. Nix
1401873112	7	receivingYards	Receiving Yards	79	4 REC, 79 YDS, 1 TD	Pat Bryant	P. Bryant
1401873112	7	rushingYards	Rushing Yards	39	14 CAR, 39 YDS, 1 TD	Jonah Coleman	J. Coleman
1401873112	7	sacks	Sacks	0.5	0.5	Zach Allen	Z. Allen
1401873112	7	totalTackles	Tackles	13	13	Alex Singleton	A. Singleton
1401873112	20	passingYards	Passing Yards	171	20/39, 171 YDS, 1 TD	Geno Smith	G. Smith
1401873112	20	receivingYards	Receiving Yards	54	4 REC, 54 YDS	Mason Taylor	M. Taylor
1401873112	20	rushingYards	Rushing Yards	62	16 CAR, 62 YDS	Braelon Allen	B. Allen
1401873112	20	sacks	Sacks	1	1	Kingsley Enagbare	K. Enagbare
1401873112	20	totalTackles	Tackles	7	7	Demario Davis	D. Davis
1401873113	28	passingYards	Passing Yards	79	12/17, 79 YDS, 1 TD	Jayden Daniels	J. Daniels
1401873113	28	receivingYards	Receiving Yards	48	4 REC, 48 YDS	Stefon Diggs	S. Diggs
1401873113	28	rushingYards	Rushing Yards	130	17 CAR, 130 YDS	Jacory Croskey-Merritt	J. Croskey-Merritt
1401873113	28	sacks	Sacks	1	1	Jer'Zhan Newton	J. Newton
1401873113	28	totalTackles	Tackles	13	13	Jeremy Reaves	J. Reaves
1401873113	34	passingYards	Passing Yards	254	32/50, 254 YDS, 1 TD, 1 INT	C.J. Stroud	C.J. Stroud
1401873113	34	receivingYards	Receiving Yards	83	7 REC, 83 YDS	Nico Collins	N. Collins
1401873113	34	rushingYards	Rushing Yards	40	13 CAR, 40 YDS	Woody Marks	W. Marks
1401873113	34	sacks	Sacks	1	1	Danielle Hunter	D. Hunter
1401873113	34	totalTackles	Tackles	10	10	Reed Blankenship	R. Blankenship
1401873116	27	passingYards	Passing Yards	306	35/47, 306 YDS, 4 TD	Baker Mayfield	B. Mayfield
1401873116	27	receivingYards	Receiving Yards	75	6 REC, 75 YDS, 2 TD	Ted Hurst III	T. Hurst III
1401873116	27	rushingYards	Rushing Yards	48	17 CAR, 48 YDS	Bucky Irving	B. Irving
1401873116	27	sacks	Sacks	0.5	0.5	A'Shawn Robinson	A. Robinson
1401873116	27	totalTackles	Tackles	11	11	Tykee Smith	T. Smith
1401873116	33	passingYards	Passing Yards	303	19/28, 303 YDS, 3 TD, 1 INT	Jacoby Brissett	J. Brissett
1401873116	33	receivingYards	Receiving Yards	104	4 REC, 104 YDS, 1 TD	Zay Flowers	Z. Flowers
1401873116	33	rushingYards	Rushing Yards	84	4 CAR, 84 YDS	Justice Hill	J. Hill
1401873116	33	sacks	Sacks	2	2	Nnamdi Madubuike	N. Madubuike
1401873116	33	totalTackles	Tackles	10	10	Kyle Hamilton	K. Hamilton
1401873128	23	passingYards	Passing Yards	209	26/43, 209 YDS	Mason Rudolph	M. Rudolph
1401873128	23	receivingYards	Receiving Yards	67	6 REC, 67 YDS	DK Metcalf	D. Metcalf
1401873128	23	rushingYards	Rushing Yards	38	12 CAR, 38 YDS	Rico Dowdle	R. Dowdle
1401873128	23	sacks	Sacks	3	3	T.J. Watt	T.J. Watt
1401873128	23	totalTackles	Tackles	11	11	Payton Wilson	P. Wilson
1401873128	33	passingYards	Passing Yards	181	23/37, 181 YDS, 1 INT	Jacoby Brissett	J. Brissett
1401873128	33	receivingYards	Receiving Yards	63	4 REC, 63 YDS	Ja'Kobi Lane	J. Lane
1401873128	33	rushingYards	Rushing Yards	40	10 CAR, 40 YDS, 1 TD	Derrick Henry	D. Henry
1401873128	33	sacks	Sacks	0.5	0.5	Zion Young	Z. Young
1401873128	33	totalTackles	Tackles	9	9	Marlon Humphrey	M. Humphrey
1401873132	30	passingYards	Passing Yards	80	11/23, 80 YDS, 1 INT	Quinn Ewers	Q. Ewers
1401873132	30	receivingYards	Receiving Yards	33	5 REC, 33 YDS	Parker Washington	P. Washington
1401873132	30	rushingYards	Rushing Yards	70	21 CAR, 70 YDS, 1 TD	Bhayshul Tuten	B. Tuten
1401873132	30	sacks	Sacks	1	1	Josh Hines-Allen	J. Hines-Allen
1401873132	30	totalTackles	Tackles	9	9	Ventrell Miller	V. Miller
1401873132	34	passingYards	Passing Yards	235	27/45, 235 YDS, 1 TD, 2 INT	C.J. Stroud	C.J. Stroud
1401873132	34	receivingYards	Receiving Yards	68	5 REC, 68 YDS	Tank Dell	T. Dell
1401873132	34	rushingYards	Rushing Yards	15	3 CAR, 15 YDS	C.J. Stroud	C.J. Stroud
1401873132	34	sacks	Sacks	1	1	Henry To'oTo'o	H. To'oTo'o
1401873132	34	totalTackles	Tackles	9	9	Wade Woodaz	W. Woodaz
1401873137	7	passingYards	Passing Yards	326	30/42, 326 YDS, 3 TD, 2 INT	Bo Nix	B. Nix
1401873137	7	receivingYards	Receiving Yards	84	7 REC, 84 YDS, 1 TD	Pat Bryant	P. Bryant
1401873137	7	rushingYards	Rushing Yards	48	10 CAR, 48 YDS, 1 TD	Jonah Coleman	J. Coleman
1401873137	7	sacks	Sacks	2	2	Dondrea Tillman	D. Tillman
1401873137	7	totalTackles	Tackles	7	7	Justin Strnad	J. Strnad
1401873137	13	passingYards	Passing Yards	224	17/24, 224 YDS, 2 TD, 1 INT	Fernando Mendoza	F. Mendoza
1401873137	13	receivingYards	Receiving Yards	110	9 REC, 110 YDS	Brock Bowers	B. Bowers
1401873137	13	rushingYards	Rushing Yards	70	4 CAR, 70 YDS, 1 TD	Fernando Mendoza	F. Mendoza
1401873137	13	totalTackles	Tackles	9	9	Nakobe Dean	N. Dean
1401873136	6	passingYards	Passing Yards	181	15/25, 181 YDS	Dak Prescott	D. Prescott
1401873136	6	receivingYards	Receiving Yards	90	5 REC, 90 YDS	George Pickens	G. Pickens
1401873136	6	rushingYards	Rushing Yards	65	15 CAR, 65 YDS	Javonte Williams	J. Williams
1401873136	6	totalTackles	Tackles	12	12	Caleb Downs	C. Downs
1401873136	14	passingYards	Passing Yards	180	24/28, 180 YDS, 2 TD	Matthew Stafford	M. Stafford
1401873136	14	receivingYards	Receiving Yards	71	8 REC, 71 YDS	Colby Parkinson	C. Parkinson
1401873136	14	rushingYards	Rushing Yards	149	27 CAR, 149 YDS, 1 TD	Blake Corum	B. Corum
1401873136	14	sacks	Sacks	2	2	Myles Garrett	M. Garrett
1401873136	14	totalTackles	Tackles	7	7	Kam Curl	K. Curl
1401873135	20	passingYards	Passing Yards	261	18/23, 261 YDS, 2 TD, 1 INT	Geno Smith	G. Smith
1401873135	20	receivingYards	Receiving Yards	77	4 REC, 77 YDS, 1 TD	Garrett Wilson	G. Wilson
1401873135	20	rushingYards	Rushing Yards	86	24 CAR, 86 YDS, 1 TD	Braelon Allen	B. Allen
1401873135	20	sacks	Sacks	1	1	Darrell Jackson Jr.	D. Jackson Jr.
1401873135	20	totalTackles	Tackles	11	11	Jamien Sherwood	J. Sherwood
1401873135	22	passingYards	Passing Yards	151	13/22, 151 YDS, 2 TD, 1 INT	Carson Beck	C. Beck
1401873135	22	receivingYards	Receiving Yards	84	5 REC, 84 YDS, 1 TD	Harrison Wallace III	H. Wallace III
1401873135	22	rushingYards	Rushing Yards	48	14 CAR, 48 YDS	Tyler Allgeier	T. Allgeier
1401873135	22	sacks	Sacks	1	1	Zaven Collins	Z. Collins
1401873135	22	totalTackles	Tackles	14	14	Jack Gibbens	J. Gibbens
1401856743	142	passingYards	Passing Yards	252	23/43, 252 YDS, 2 TD	Austin Simmons	A. Simmons
1401856743	142	receivingYards	Receiving Yards	81	2 REC, 81 YDS, 1 TD	Naeshaun Montgomery	N. Montgomery
1401856743	142	rushingYards	Rushing Yards	66	19 CAR, 66 YDS	Jamal Roberts	J. Roberts
1401856743	142	sacks	Sacks	1	1	Darris Smith	D. Smith
1401856743	142	totalTackles	Tackles	12	12	Nicholas Rodriguez	N. Rodriguez
1401856743	251	passingYards	Passing Yards	297	28/38, 297 YDS, 3 TD	Arch Manning	A. Manning
1401856743	251	receivingYards	Receiving Yards	85	5 REC, 85 YDS	Emmett Mosley V	E. Mosley V
1401856743	251	rushingYards	Rushing Yards	85	17 CAR, 85 YDS, 1 TD	Raleek Brown	R. Brown
1401856743	251	sacks	Sacks	1	1	Colton Vasek	C. Vasek
1401856743	251	totalTackles	Tackles	6	6	Derek Williams Jr.	D. Williams Jr.
1401856849	252	passingYards	Passing Yards	272	21/35, 272 YDS, 1 TD, 4 INT	Bear Bachmeier	B. Bachmeier
1401856849	252	receivingYards	Receiving Yards	118	7 REC, 118 YDS, 1 TD	Legend Glasker	L. Glasker
1401856849	252	rushingYards	Rushing Yards	59	8 CAR, 59 YDS	Bear Bachmeier	B. Bachmeier
1401856849	252	sacks	Sacks	1	1	Cade Uluave	C. Uluave
1401856849	252	totalTackles	Tackles	7	7	Cade Uluave	C. Uluave
1401856849	254	passingYards	Passing Yards	177	14/26, 177 YDS, 2 TD	Devon Dampier	D. Dampier
1401856849	254	receivingYards	Receiving Yards	86	5 REC, 86 YDS, 2 TD	Braden Pegan	B. Pegan
1401856849	254	rushingYards	Rushing Yards	89	20 CAR, 89 YDS, 2 TD	Devon Dampier	D. Dampier
1401856849	254	totalTackles	Tackles	9	9	Johnathan Hall	J. Hall
1401858511	127	passingYards	Passing Yards	188	21/32, 188 YDS	Alessio Milivojevic	A. Milivojevic
1401858511	127	receivingYards	Receiving Yards	92	6 REC, 92 YDS	Chrishon McCray	C. McCray
1401858511	127	rushingYards	Rushing Yards	86	25 CAR, 86 YDS	Brandon Tullis	B. Tullis
1401858511	127	sacks	Sacks	1	1	Anelu Lafaele	A. Lafaele
1401858511	127	totalTackles	Tackles	7	7	Nikai Martinez	N. Martinez
1401858511	130	passingYards	Passing Yards	138	14/26, 138 YDS, 2 INT	Tommy Carr	T. Carr
1401858511	130	receivingYards	Receiving Yards	38	4 REC, 38 YDS	Andrew Marsh	A. Marsh
1401858511	130	rushingYards	Rushing Yards	49	9 CAR, 49 YDS	Bryson Kuzdzal	B. Kuzdzal
1401858511	130	sacks	Sacks	2	2	John Henry Daley	J. Daley
1401858511	130	totalTackles	Tackles	15	15	Troy Bowles	T. Bowles
1401858523	130	passingYards	Passing Yards	45	4/12, 45 YDS	Tommy Carr	T. Carr
1401858523	130	receivingYards	Receiving Yards	46	4 REC, 46 YDS	Andrew Marsh	A. Marsh
1401858523	130	rushingYards	Rushing Yards	107	13 CAR, 107 YDS, 1 TD	Savion Hiter	S. Hiter
1401858523	130	sacks	Sacks	1	1	Chris Bracy	C. Bracy
1401858523	130	totalTackles	Tackles	8	8	Zeke Berry	Z. Berry
1401858523	2483	passingYards	Passing Yards	341	20/28, 341 YDS, 4 TD	Dylan Raiola	D. Raiola
1401858523	2483	receivingYards	Receiving Yards	105	4 REC, 105 YDS, 1 TD	Jeremiah McClellan	J. McClellan
1401858523	2483	rushingYards	Rushing Yards	98	21 CAR, 98 YDS	Dierre Hill Jr.	D. Hill Jr.
1401858523	2483	sacks	Sacks	2	2	Matayo Uiagalelei	M. Uiagalelei
1401858523	2483	totalTackles	Tackles	11	11	Dylan Williams	D. Williams
1401856858	239	passingYards	Passing Yards	159	21/37, 159 YDS, 1 TD, 1 INT	DJ Lagway	D. Lagway
1401856858	239	receivingYards	Receiving Yards	50	5 REC, 50 YDS	Jadon Porter	J. Porter
1401856858	239	rushingYards	Rushing Yards	42	11 CAR, 42 YDS	DJ Lagway	D. Lagway
1401856858	239	sacks	Sacks	1	1	Traevon Mitchell	T. Mitchell
1401856858	239	totalTackles	Tackles	10	10	Travion Barnes	T. Barnes
1401856858	252	passingYards	Passing Yards	104	14/24, 104 YDS, 1 TD	Bear Bachmeier	B. Bachmeier
1401856858	252	receivingYards	Receiving Yards	49	3 REC, 49 YDS	Walker Lyons	W. Lyons
1401856858	252	rushingYards	Rushing Yards	54	15 CAR, 54 YDS, 3 TD	Bear Bachmeier	B. Bachmeier
1401856858	252	sacks	Sacks	2	2	Bodie Schoonover	B. Schoonover
1401856858	252	totalTackles	Tackles	5	5	Faletau Satuala	F. Satuala
1401856885	99	passingYards	Passing Yards	244	27/37, 244 YDS, 2 TD, 3 INT	Sam Leavitt	S. Leavitt
1401856885	99	receivingYards	Receiving Yards	96	7 REC, 96 YDS	Eugene Wilson III	E. Wilson III
1401856885	99	rushingYards	Rushing Yards	125	19 CAR, 125 YDS, 1 TD	Dilin Jones	D. Jones
1401856885	99	sacks	Sacks	1	1	Princewill Umanmielen	P. Umanmielen
1401856885	99	totalTackles	Tackles	9	9	Davhon Keys	D. Keys
1401856885	251	passingYards	Passing Yards	174	19/35, 174 YDS, 1 TD, 3 INT	Arch Manning	A. Manning
1401856885	251	receivingYards	Receiving Yards	68	6 REC, 68 YDS	Ryan Wingo	R. Wingo
1401856885	251	rushingYards	Rushing Yards	35	12 CAR, 35 YDS, 1 TD	Arch Manning	A. Manning
1401856885	251	sacks	Sacks	1	1	Justin Cryer	J. Cryer
1401856885	251	totalTackles	Tackles	11	11	Rasheem Biles	R. Biles
1401856864	12	passingYards	Passing Yards	356	27/43, 356 YDS, 3 TD, 1 INT	Noah Fifita	N. Fifita
1401856864	12	receivingYards	Receiving Yards	119	6 REC, 119 YDS	Chris Hunter III	C. Hunter III
1401856864	12	rushingYards	Rushing Yards	41	9 CAR, 41 YDS, 1 TD	Kedrick Reescano	K. Reescano
1401856864	12	sacks	Sacks	1	1	Everett Roussaw Jr.	E. Roussaw Jr.
1401856864	12	totalTackles	Tackles	9	9	Chase Kennedy	C. Kennedy
1401856864	254	passingYards	Passing Yards	204	13/25, 204 YDS, 2 TD, 1 INT	Devon Dampier	D. Dampier
1401856864	254	receivingYards	Receiving Yards	92	5 REC, 92 YDS, 1 TD	Creed Whittemore	C. Whittemore
1401856864	254	rushingYards	Rushing Yards	197	18 CAR, 197 YDS, 1 TD	Daniel Bray	D. Bray
1401856864	254	sacks	Sacks	2	2	Cyrus Polu	C. Polu
1401856864	254	totalTackles	Tackles	7	7	Rabbit Evans	R. Evans
1401856866	252	passingYards	Passing Yards	173	15/26, 173 YDS	Bear Bachmeier	B. Bachmeier
1401856866	252	receivingYards	Receiving Yards	59	3 REC, 59 YDS	Walker Lyons	W. Lyons
1401856866	252	rushingYards	Rushing Yards	127	25 CAR, 127 YDS, 1 TD	LJ Martin	L. Martin
1401856866	252	sacks	Sacks	1	1	Viliami Po'uha	V. Po'uha
1401856866	252	totalTackles	Tackles	10	10	Cade Uluave	C. Uluave
1401856866	2305	passingYards	Passing Yards	186	20/28, 186 YDS, 2 TD, 2 INT	Isaiah Marshall	I. Marshall
1401856866	2305	receivingYards	Receiving Yards	73	6 REC, 73 YDS	Keaton Kubecka	K. Kubecka
1401856866	2305	rushingYards	Rushing Yards	90	18 CAR, 90 YDS, 1 TD	Isaiah Marshall	I. Marshall
1401856866	2305	sacks	Sacks	1	1	Elijah Cannon	E. Cannon
1401856866	2305	totalTackles	Tackles	9	9	Corey Gordon	C. Gordon
1401858528	26	passingYards	Passing Yards	188	19/30, 188 YDS, 1 INT	Ty Dieffenbach	T. Dieffenbach
1401858528	26	receivingYards	Receiving Yards	38	6 REC, 38 YDS	Wayne Knight	W. Knight
1401858528	26	rushingYards	Rushing Yards	30	11 CAR, 30 YDS	Wayne Knight	W. Knight
1401858528	26	sacks	Sacks	1.5	1.5	Scott Taylor	S. Taylor
1401858528	26	totalTackles	Tackles	9	9	Malik Hartford	M. Hartford
1401858528	130	passingYards	Passing Yards	127	11/24, 127 YDS, 1 TD	Bryce Underwood	B. Underwood
1401858528	130	receivingYards	Receiving Yards	47	3 REC, 47 YDS, 1 TD	Mason Bonner	M. Bonner
1401858528	130	rushingYards	Rushing Yards	104	26 CAR, 104 YDS	Savion Hiter	S. Hiter
1401858528	130	sacks	Sacks	2	2	John Henry Daley	J. Daley
1401858528	130	totalTackles	Tackles	13	13	Chris Bracy	C. Bracy
1401856755	8	passingYards	Passing Yards	190	15/28, 190 YDS, 1 INT	KJ Jackson	K. Jackson
1401856755	8	receivingYards	Receiving Yards	106	9 REC, 106 YDS	Chris Marshall	C. Marshall
1401856755	8	rushingYards	Rushing Yards	63	14 CAR, 63 YDS	Cam Settles	C. Settles
1401856755	8	sacks	Sacks	1	1	Hunter Osborne	H. Osborne
1401856755	8	totalTackles	Tackles	9	9	Khmori House	K. House
1401856755	251	passingYards	Passing Yards	287	21/25, 287 YDS, 2 TD	Arch Manning	A. Manning
1401856755	251	receivingYards	Receiving Yards	106	8 REC, 106 YDS, 1 TD	Emmett Mosley V	E. Mosley V
1401856755	251	rushingYards	Rushing Yards	32	7 CAR, 32 YDS, 1 TD	Michael Terry III	M. Terry III
1401856755	251	sacks	Sacks	1	1	Jamarion Carlton	J. Carlton
1401856755	251	totalTackles	Tackles	6	6	Rasheem Biles	R. Biles
1401892935	16	assists	Assists	2	2	Sidney Crosby	S. Crosby
1401892935	16	goals	Goals	1	1	Erik Karlsson	E. Karlsson
1401892935	16	points	Points	2	2	Erik Karlsson	E. Karlsson
1401892935	20	assists	Assists	1	1	Anthony Cirelli	A. Cirelli
1401892935	20	goals	Goals	1	1	Charle-Edouard D'Astous	C. D'Astous
1401892935	20	points	Points	1	1	Charle-Edouard D'Astous	C. D'Astous
1401892936	7	assists	Assists	3	3	Logan Stankoven	L. Stankoven
1401892936	7	goals	Goals	2	2	Jackson Blake	J. Blake
1401892936	7	points	Points	4	4	Jackson Blake	J. Blake
1401892936	29	assists	Assists	1	1	Valeri Nichushkin	V. Nichushkin
1401892936	29	goals	Goals	1	1	Damon Severson	D. Severson
1401892936	29	points	Points	1	1	Damon Severson	D. Severson
1401892938	27	assists	Assists	1	1	Ryan O'Reilly	R. O'Reilly
1401892938	27	goals	Goals	1	1	Ryan O'Reilly	R. O'Reilly
1401892938	27	points	Points	2	2	Ryan O'Reilly	R. O'Reilly
1401892938	124292	assists	Assists	2	2	Jordan Eberle	J. Eberle
1401892938	124292	goals	Goals	2	2	Jordan Eberle	J. Eberle
1401892938	124292	points	Points	4	4	Jordan Eberle	J. Eberle
1401892947	3	assists	Assists	1	1	Adam Klapka	A. Klapka
1401892947	3	goals	Goals	1	1	Martin Pospisil	M. Pospisil
1401892947	3	points	Points	1	1	Mikael Backlund	M. Backlund
1401892947	20	assists	Assists	2	2	Max Crozier	M. Crozier
1401892947	20	goals	Goals	1	1	Anthony Cirelli	A. Cirelli
1401892947	20	points	Points	2	2	Anthony Cirelli	A. Cirelli
1401892951	29	assists	Assists	2	2	Kent Johnson	K. Johnson
1401892951	29	goals	Goals	1	1	Zach Werenski	Z. Werenski
1401892951	29	points	Points	2	2	Zach Werenski	Z. Werenski
1401892951	124292	assists	Assists	2	2	Jagger Firkus	J. Firkus
1401892951	124292	goals	Goals	2	2	Ryan Winterton	R. Winterton
1401892951	124292	points	Points	2	2	Ryan Winterton	R. Winterton
1401892955	13	assists	Assists	1	1	Vladislav Gavrikov	V. Gavrikov
1401892955	13	goals	Goals	1	1	Mika Zibanejad	M. Zibanejad
1401892955	13	points	Points	1	1	Mika Zibanejad	M. Zibanejad
1401892955	27	assists	Assists	2	2	Alexander Kerfoot	A. Kerfoot
1401892955	27	goals	Goals	1	1	Filip Forsberg	F. Forsberg
1401892955	27	points	Points	2	2	Filip Forsberg	F. Forsberg
1401892964	20	assists	Assists	2	2	John Carlson	J. Carlson
1401892964	20	goals	Goals	2	2	Nikita Kucherov	N. Kucherov
1401892964	20	points	Points	3	3	Nikita Kucherov	N. Kucherov
1401892964	21	assists	Assists	1	1	John Tavares	J. Tavares
1401892964	21	goals	Goals	1	1	Darren Raddysh	D. Raddysh
1401892964	21	points	Points	1	1	Darren Raddysh	D. Raddysh
1401892966	8	assists	Assists	4	4	Artemi Panarin	A. Panarin
1401892966	8	goals	Goals	3	3	Alex Laferriere	A. Laferriere
1401892966	8	points	Points	4	4	Artemi Panarin	A. Panarin
1401892966	29	assists	Assists	4	4	Valeri Nichushkin	V. Nichushkin
1401892966	29	goals	Goals	1	1	Denton Mateychuk	D. Mateychuk
1401892966	29	points	Points	4	4	Valeri Nichushkin	V. Nichushkin
1401892971	5	assists	Assists	2	2	Andrew Copp	A. Copp
1401892971	5	goals	Goals	1	1	Justin Faulk	J. Faulk
1401892971	5	points	Points	2	2	Justin Faulk	J. Faulk
1401892971	20	goals	Goals	1	1	Nikita Kucherov	N. Kucherov
1401892971	20	points	Points	1	1	Nikita Kucherov	N. Kucherov
1401892974	11	assists	Assists	1	1	Jack Hughes	J. Hughes
1401892974	11	goals	Goals	2	2	Timo Meier	T. Meier
1401892974	11	points	Points	2	2	Timo Meier	T. Meier
1401892974	27	assists	Assists	2	2	Roman Josi	R. Josi
1401892974	27	goals	Goals	1	1	Nils Hoglander	N. Hoglander
1401892974	27	points	Points	2	2	Roman Josi	R. Josi
1401892980	15	assists	Assists	1	1	Christian Dvorak	C. Dvorak
1401892980	15	goals	Goals	1	1	Christian Dvorak	C. Dvorak
1401892980	15	points	Points	2	2	Christian Dvorak	C. Dvorak
1401892980	29	assists	Assists	2	2	Denton Mateychuk	D. Mateychuk
1401892980	29	goals	Goals	2	2	Adam Fantilli	A. Fantilli
1401892980	29	points	Points	2	2	Adam Fantilli	A. Fantilli
1401892989	27	assists	Assists	1	1	Alexander Kerfoot	A. Kerfoot
1401892989	27	goals	Goals	1	1	Nino Niederreiter	N. Niederreiter
1401892989	27	points	Points	1	1	Ryan O'Reilly	R. O'Reilly
1401892989	28	assists	Assists	1	1	Mark Scheifele	M. Scheifele
1401892989	28	goals	Goals	1	1	Kyle Connor	K. Connor
1401892989	28	points	Points	1	1	Kyle Connor	K. Connor
1401892983	19	assists	Assists	1	1	Aleksanteri Kaskimaki	A. Kaskimaki
1401892983	19	goals	Goals	1	1	Pius Suter	P. Suter
1401892983	19	points	Points	1	1	Pius Suter	P. Suter
1401892983	20	assists	Assists	1	1	John Carlson	J. Carlson
1401892983	20	goals	Goals	1	1	Jake Guentzel	J. Guentzel
1401892983	20	points	Points	1	1	Jake Guentzel	J. Guentzel
1401892987	10	assists	Assists	2	2	Lane Hutson	L. Hutson
1401892987	10	goals	Goals	1	1	Dylan Larkin	D. Larkin
1401892987	10	points	Points	2	2	Dylan Larkin	D. Larkin
1401892987	29	assists	Assists	1	1	Charlie Coyle	C. Coyle
1401892987	29	goals	Goals	1	1	Charlie Coyle	C. Coyle
1401892987	29	points	Points	2	2	Charlie Coyle	C. Coyle
1000761919	10739	accuratePasses	Accurate Passes	\N	43	Kai Wagner	K. Wagner
1000761919	10739	defensiveInterventions	Defensive Interventions	\N	12	Jovan Lukic	J. Lukic
1000761919	10739	saves	Saves	\N	1	Andre Blake	A. Blake
1000761919	10739	totalShots	Total Shots	\N	3	Bruno Damiani	B. Damiani
1000761919	18267	accuratePasses	Accurate Passes	\N	52	Teenage Hadebe	T. Hadebe
1000761919	18267	defensiveInterventions	Defensive Interventions	\N	18	Nick Hagglund	N. Hagglund
1000761919	18267	saves	Saves	\N	6	Roman Celentano	R. Celentano
1000761919	18267	totalShots	Total Shots	\N	2	Evander	Evander
1000761926	21812	accuratePasses	Accurate Passes	\N	59	Timo Baumgartl	T. Baumgartl
1000761926	21812	defensiveInterventions	Defensive Interventions	\N	7	Carlo Holse	C. Holse
1000761926	21812	saves	Saves	\N	1	Benjamin Lundt	B. Lundt
1000761926	21812	totalShots	Total Shots	\N	3	Tomas Totland	T. Totland
1000761926	22529	accuratePasses	Accurate Passes	\N	47	Alejandro Alvarado Jr.	A. Alvarado Jr.
1000761926	22529	defensiveInterventions	Defensive Interventions	\N	11	Ian Murphy	I. Murphy
1000761926	22529	saves	Saves	\N	6	Pablo Sisniega	P. Sisniega
1000761926	22529	totalShots	Total Shots	\N	4	Anders Dreyer	A. Dreyer
1000761928	185	accuratePasses	Accurate Passes	\N	44	Osaze Urhoghide	O. Urhoghide
1000761928	185	defensiveInterventions	Defensive Interventions	\N	10	Ran Binyamin	R. Binyamin
1000761928	185	saves	Saves	\N	3	Jonathan Sirois	J. Sirois
1000761928	185	totalShots	Total Shots	\N	3	Lalas Abubakar	L. Abubakar
1000761928	186	accuratePasses	Accurate Passes	\N	68	Wyatt Meyer	W. Meyer
1000761928	186	defensiveInterventions	Defensive Interventions	\N	11	Wyatt Meyer	W. Meyer
1000761928	186	saves	Saves	\N	1	Stefan Cleveland	S. Cleveland
1000761928	186	totalShots	Total Shots	\N	4	André Luiz	André Luiz
1000761929	191	accuratePasses	Accurate Passes	\N	39	Reid Roberts	R. Roberts
1000761929	191	defensiveInterventions	Defensive Interventions	\N	16	Reid Roberts	R. Roberts
1000761929	191	saves	Saves	\N	4	Earl Edwards	E. Edwards
1000761929	191	totalShots	Total Shots	\N	5	Ousseni Bouda	O. Bouda
1000761929	4771	accuratePasses	Accurate Passes	\N	56	Noel Caliskan	N. Caliskan
1000761929	4771	defensiveInterventions	Defensive Interventions	\N	20	Philip Quinton	P. Quinton
1000761929	4771	saves	Saves	\N	3	Rafael	Rafael
1000761929	4771	totalShots	Total Shots	\N	3	Juan Manuel Sanabria	J. Sanabria
1000761920	190	accuratePasses	Accurate Passes	\N	41	Sekou Kone	S. Kone
1000761920	190	defensiveInterventions	Defensive Interventions	\N	14	Devin Padelford	D. Padelford
1000761920	190	saves	Saves	\N	6	Ethan Horvath	E. Horvath
1000761920	190	totalShots	Total Shots	\N	3	Julian Hall	J. Hall
1000761920	18986	accuratePasses	Accurate Passes	\N	67	Maxwell Woledzi	M. Woledzi
1000761920	18986	defensiveInterventions	Defensive Interventions	\N	17	Jeisson Palacios	J. Palacios
1000761920	18986	saves	Saves	\N	2	Brian Schwake	B. Schwake
1000761920	18986	totalShots	Total Shots	\N	7	Sam Surridge	S. Surridge
1401933555	4771	accuratePasses	Accurate Passes	\N	51	Noel Caliskan	N. Caliskan
1401933555	4771	defensiveInterventions	Defensive Interventions	\N	16	Philip Quinton	P. Quinton
1401933555	4771	saves	Saves	\N	5	Rafael	Rafael
1401933555	4771	totalShots	Total Shots	\N	5	Saba Lobjanidze	S. Lobjanidze
1401933555	9726	accuratePasses	Accurate Passes	\N	65	Albert Rusnák	A. Rusnák
1401933555	9726	defensiveInterventions	Defensive Interventions	\N	14	Cristian Roldan	C. Roldan
1401933555	9726	saves	Saves	\N	1	Andy Thomas	A. Thomas
1401933555	9726	totalShots	Total Shots	\N	6	Albert Rusnák	A. Rusnák
1000761937	18267	accuratePasses	Accurate Passes	\N	61	Samuel Gidi	S. Gidi
1000761937	18267	defensiveInterventions	Defensive Interventions	\N	9	Miles Robinson	M. Robinson
1000761937	18267	saves	Saves	\N	3	Roman Celentano	R. Celentano
1000761937	18267	totalShots	Total Shots	\N	4	Evander	Evander
1000761937	18986	accuratePasses	Accurate Passes	\N	64	Jack Maher	J. Maher
1000761937	18986	defensiveInterventions	Defensive Interventions	\N	14	Maxwell Woledzi	M. Woledzi
1000761937	18986	saves	Saves	\N	5	Brian Schwake	B. Schwake
1000761937	18986	totalShots	Total Shots	\N	5	Sam Surridge	S. Surridge
1000761941	7318	accuratePasses	Accurate Passes	\N	47	Jackson Gilman	J. Gilman
1000761941	7318	defensiveInterventions	Defensive Interventions	\N	12	Richie Laryea	R. Laryea
1000761941	7318	saves	Saves	\N	4	William Yarbrough	W. Yarbrough
1000761941	7318	totalShots	Total Shots	\N	2	Djordje Mihailovic	D. Mihailovic
1000761941	10739	accuratePasses	Accurate Passes	\N	33	Nathan Harriel	N. Harriel
1000761941	10739	defensiveInterventions	Defensive Interventions	\N	11	Nathan Harriel	N. Harriel
1000761941	10739	totalShots	Total Shots	\N	5	Cavan Sullivan	C. Sullivan
1000761945	191	accuratePasses	Accurate Passes	\N	50	Daniel Munie	D. Munie
1000761945	191	defensiveInterventions	Defensive Interventions	\N	18	Daniel Munie	D. Munie
1000761945	191	saves	Saves	\N	4	Angus Gunn	A. Gunn
1000761945	191	totalShots	Total Shots	\N	2	Niko Tsakiris	N. Tsakiris
1000761945	17362	accuratePasses	Accurate Passes	\N	44	Nectarios Triantis	N. Triantis
1000761945	17362	defensiveInterventions	Defensive Interventions	\N	10	Cherrion Valerius	C. Valerius
1000761945	17362	saves	Saves	\N	2	Drake Callender	D. Callender
1000761945	17362	totalShots	Total Shots	\N	3	Jefferson Díaz	J. Díaz
1000761944	6077	accuratePasses	Accurate Passes	\N	30	Guilherme Augusto	Guilherme Augusto
1000761944	6077	defensiveInterventions	Defensive Interventions	\N	13	Agustín Resch	A. Resch
1000761944	6077	totalShots	Total Shots	\N	6	Guilherme Augusto	Guilherme Augusto
1000761944	21812	accuratePasses	Accurate Passes	\N	72	Fallou Fall	F. Fall
1000761944	21812	defensiveInterventions	Defensive Interventions	\N	11	Lukas MacNaughton	L. MacNaughton
1000761944	21812	saves	Saves	\N	6	Benjamin Lundt	B. Lundt
1000761944	21812	totalShots	Total Shots	\N	3	Rafael Navarro	R. Navarro
1000761943	184	accuratePasses	Accurate Passes	\N	47	Loic Williams	L. Williams
1000761943	184	defensiveInterventions	Defensive Interventions	\N	15	Loic Williams	L. Williams
1000761943	184	saves	Saves	\N	7	Nico Hansen	N. Hansen
1000761943	184	totalShots	Total Shots	\N	3	Morgan Whittaker	M. Whittaker
1000761943	185	accuratePasses	Accurate Passes	\N	57	Ramiro	Ramiro
1000761943	185	defensiveInterventions	Defensive Interventions	\N	11	Osaze Urhoghide	O. Urhoghide
1000761943	185	totalShots	Total Shots	\N	9	Petar Musa	P. Musa
\.
COPY seed_scoring_plays (game_id, play_id, sequence, period, clock, team_id, team_abbreviation, scoring_type, home_score, away_score, display_text) FROM stdin;
1401873085	401873085233	0	1	11:30	34	HOU	FG	3	0	Ka'imi Fairbairn 41 Yd Field Goal
1401873085	401873085592	1	1	6:58	33	BAL	TD	3	7	Justice Hill 3 Yd Rush (Riley Patterson Kick)
1401873085	4018730851400	2	2	10:49	33	BAL	FG	3	10	Riley Patterson 22 Yd Field Goal
1401873085	4018730851715	3	2	4:39	34	HOU	FG	6	10	Ka'imi Fairbairn 41 Yd Field Goal
1401873085	4018730851955	4	2	1:39	33	BAL	FG	6	13	Riley Patterson 27 Yd Field Goal
1401873085	4018730852337	5	3	14:44	33	BAL	TD	6	20	Zay Flowers 75 Yd pass from Jacoby Brissett (Riley Patterson Kick)
1401873085	4018730852860	6	3	3:32	34	HOU	TD	13	20	Dalton Schultz 4 Yd pass from C.J. Stroud (Ka'imi Fairbairn Kick)
1401873085	4018730853178	7	4	13:31	33	BAL	FG	13	23	Riley Patterson 31 Yd Field Goal
1401873085	4018730853434	8	4	9:13	34	HOU	FG	16	23	Ka'imi Fairbairn 32 Yd Field Goal
1401873085	4018730853831	9	4	3:00	34	HOU	TD	23	23	Marvin Harrison Jr. 32 Yd pass from C.J. Stroud (Ka'imi Fairbairn Kick)
1401873085	4018730854642	10	5	4:30	34	HOU	FG	26	23	Ka'imi Fairbairn 57 Yd Field Goal 
1401873103	401873103329	0	1	9:44	7	DEN	FG	3	0	Wil Lutz 47 Yd Field Goal
1401873103	401873103607	1	1	4:12	15	MIA	FG	3	3	Daniel Carlson 41 Yd Field Goal 
1401873103	401873103856	2	1	0:15	7	DEN	FG	6	3	Wil Lutz 52 Yd Field Goal 
1401873103	4018731031261	3	2	11:14	7	DEN	TD	13	3	Evan Engram 1 Yd Rush (Wil Lutz Kick)
1401873103	4018731031869	4	2	0:47	7	DEN	TD	20	3	Pat Bryant 3 Yd pass from Bo Nix (Wil Lutz Kick)
1401873103	4018731032366	5	3	12:17	7	DEN	TD	27	3	Pat Bryant 1 Yd pass from Bo Nix (Wil Lutz Kick)
1401873103	4018731032718	6	3	5:32	7	DEN	TD	34	3	RJ Harvey 27 Yd pass from Bo Nix (Wil Lutz Kick)
1401873103	4018731033197	7	4	12:02	7	DEN	TD	41	3	Jonah Coleman 3 Yd Rush (Wil Lutz Kick)
1401873103	4018731033509	8	4	7:50	15	MIA	TD	41	10	Chris Bell 33 Yd pass from Kyle McCord (Daniel Carlson Kick)
1401873107	4018731071898	0	2	0:54	34	HOU	FG	0	3	Ka'imi Fairbairn 37 Yd Field Goal
1401873107	4018731072103	1	2	0:05	23	PIT	TD	7	3	Pat Freiermuth 5 Yd pass from Mason Rudolph (Chris Boswell Kick)
1401873107	4018731072513	2	3	8:46	34	HOU	TD	7	10	Marlin Klein 2 Yd pass from C.J. Stroud (Ka'imi Fairbairn Kick)
1401873107	4018731072854	3	3	2:11	23	PIT	FG	10	10	Chris Boswell 29 Yd Field Goal 
1401873107	4018731073917	4	4	0:00	23	PIT	FG	13	10	Chris Boswell 32 Yd Field Goal 
1401873108	401873108116	0	1	13:32	6	DAL	TD	0	7	CeeDee Lamb 67 Yd pass from Dak Prescott (Brandon Aubrey Kick)
1401873108	401873108375	1	1	10:28	26	SEA	TD	7	7	Zach Charbonnet 2 Yd Rush (Jason Myers Kick)
1401873108	401873108712	2	1	4:55	6	DAL	FG	7	10	Brandon Aubrey 29 Yd Field Goal 
1401873108	401873108999	3	1	0:06	26	SEA	TD	14	10	AJ Barner 1 Yd Rush (Jason Myers Kick)
1401873108	4018731081321	4	2	10:12	26	SEA	TD	21	10	Zach Charbonnet 2 Yd Rush (Jason Myers Kick)
1401873108	4018731081744	5	2	4:09	26	SEA	TD	27	10	AJ Barner 1 Yd Rush (Jason Myers PAT Failed)
1401873108	4018731082298	6	2	0:00	26	SEA	FG	30	10	Jason Myers 19 Yd Field Goal
1401873108	4018731083249	7	4	8:24	26	SEA	FG	33	10	Jason Myers 36 Yd Field Goal 
1401873108	4018731083581	8	4	4:15	26	SEA	FG	36	10	Jason Myers 42 Yd Field Goal
1401873112	401873112631	0	1	5:23	20	NYJ	FG	3	0	Jason Sanders 46 Yd Field Goal
1401873112	401873112791	1	1	2:13	7	DEN	TD	3	7	Pat Bryant 20 Yd pass from Bo Nix (Wil Lutz Kick)
1401873112	4018731121041	2	2	14:50	20	NYJ	FG	6	7	Jason Sanders 36 Yd Field Goal
1401873112	4018731121437	3	2	8:30	20	NYJ	FG	9	7	Jason Sanders 55 Yd Field Goal
1401873112	4018731121670	4	2	4:32	7	DEN	FG	9	10	Wil Lutz 36 Yd Field Goal
1401873112	4018731122655	5	3	8:48	20	NYJ	FG	12	10	Jason Sanders 34 Yd Field Goal
1401873112	4018731123056	6	3	2:48	20	NYJ	FG	15	10	Jason Sanders 25 Yd Field Goal
1401873112	4018731123306	7	4	14:14	7	DEN	FG	15	13	Wil Lutz 38 Yd Field Goal
1401873112	4018731124118	8	4	1:55	7	DEN	TD	15	21	Jonah Coleman 4 Yd Rush (Bo Nix Pass to Courtland Sutton for Two-Point Conversion)
1401873112	4018731124393	9	4	0:37	20	NYJ	TD	22	21	Adonai Mitchell 1 Yd pass from Geno Smith (Jason Sanders Kick)
1401873112	4018731124593	10	4	0:00	7	DEN	FG	22	24	Wil Lutz 39 Yd Field Goal
1401873113	401873113298	0	1	8:40	34	HOU	TD	0	7	Xavier Hutchinson 6 Yd pass from C.J. Stroud (Ka'imi Fairbairn Kick)
1401873113	401873113764	1	1	1:07	28	WSH	FG	3	7	Drew Stevens 28 Yd Field Goal
1401873113	4018731131024	2	2	12:50	34	HOU	FG	3	10	Ka'imi Fairbairn 55 Yd Field Goal
1401873113	4018731131377	3	2	5:02	28	WSH	FG	6	10	Drew Stevens 24 Yd Field Goal
1401873113	4018731131872	4	2	0:00	34	HOU	FG	6	13	Ka'imi Fairbairn 37 Yd Field Goal
1401873113	4018731132013	5	3	13:22	28	WSH	TD	13	13	Austin Ekeler 4 Yd Rush (Drew Stevens Kick)
1401873113	4018731132551	6	3	3:43	34	HOU	FG	13	16	Ka'imi Fairbairn 21 Yd Field Goal
1401873113	4018731133193	7	4	9:38	34	HOU	FG	13	19	Ka'imi Fairbairn 27 Yd Field Goal
1401873113	4018731133663	8	4	3:31	28	WSH	TD	19	19	John Bates 5 Yd pass from Jayden Daniels (Drew Stevens PAT blocked)
1401873113	4018731134555	9	5	2:32	28	WSH	FG	22	19	Drew Stevens 35 Yd Field Goal
1401873116	401873116497	0	1	8:38	33	BAL	TD	6	0	Josh Cuevas 4 Yd pass from Jacoby Brissett (Riley Patterson PAT Failed)
1401873116	401873116862	1	1	4:00	33	BAL	FG	9	0	Riley Patterson 23 Yd Field Goal
1401873116	4018731161177	2	2	12:05	27	TB	TD	9	7	Ted Hurst III 7 Yd pass from Baker Mayfield (Chase McLaughlin Kick)
1401873116	4018731161784	3	2	1:55	33	BAL	TD	16	7	Derrick Henry 4 Yd Rush (Riley Patterson Kick)
1401873116	4018731161982	4	2	0:13	27	TB	TD	16	14	Jalen McMillan 13 Yd pass from Baker Mayfield (Chase McLaughlin Kick)
1401873116	4018731162931	5	3	1:46	27	TB	TD	16	21	Zyon McCollum 67 Yd Fumble Return (Chase McLaughlin Kick)
1401873116	4018731163156	6	4	14:07	33	BAL	TD	23	21	Zay Flowers 47 Yd pass from Jacoby Brissett (Riley Patterson Kick)
1401873116	4018731163430	7	4	10:00	33	BAL	TD	30	21	Josh Cuevas 6 Yd pass from Jacoby Brissett (Riley Patterson Kick)
1401873116	4018731163863	8	4	4:31	27	TB	TD	32	27	Ted Hurst III 5 Yd pass from Baker Mayfield PAT Attempt Blocked. Recovered by C. Awuzie. Lateral to E.Burke for Defensive Two Point conversion.
1401873116	4018731164456	9	4	0:00	27	TB	TD	32	33	Cade Otton 10 Yd pass from Baker Mayfield
1401873128	4018731281449	0	2	8:57	23	PIT	FG	3	0	Michael Badgley 29 Yd Field Goal
1401873128	4018731281700	1	2	3:34	33	BAL	TD	3	7	Derrick Henry 12 Yd Rush (Tyler Loop Kick)
1401873128	4018731282032	2	2	0:05	23	PIT	TD	10	7	Mason Rudolph 6 Yd Rush (Michael Badgley Kick)
1401873128	4018731283453	3	4	10:31	33	BAL	FG	10	10	Tyler Loop 49 Yd Field Goal
1401873128	4018731283831	4	4	2:44	23	PIT	FG	13	10	Michael Badgley 37 Yd Field Goal 
1401873128	4018731284122	5	4	0:15	33	BAL	FG	13	13	Tyler Loop 43 Yd Field Goal 
1401873132	401873132500	0	1	6:10	30	JAX	FG	0	3	Cam Little 47 Yd Field Goal
1401873132	4018731321541	1	2	9:40	30	JAX	FG	0	6	Cam Little 23 Yd Field Goal
1401873132	4018731322015	2	2	1:55	30	JAX	TD	0	13	Bhayshul Tuten 4 Yd Rush (Cam Little Kick)
1401873132	4018731322321	3	2	0:11	34	HOU	FG	3	13	Ka'imi Fairbairn 59 Yd Field Goal
1401873132	4018731323043	4	3	3:28	30	JAX	FG	3	16	Cam Little 42 Yd Field Goal
1401873132	4018731323244	5	3	1:13	34	HOU	TD	10	16	Marvin Harrison Jr. 27 Yd pass from C.J. Stroud (Ka'imi Fairbairn Kick)
1401873137	401873137213	0	1	11:21	7	DEN	FG	0	3	Wil Lutz 55 Yd Field Goal
1401873137	401873137637	1	1	3:01	13	LV	FG	3	3	Matt Gay 23 Yd Field Goal
1401873137	401873137874	2	2	14:56	7	DEN	TD	3	10	Jonah Coleman 2 Yd Rush (Wil Lutz Kick)
1401873137	4018731371087	3	2	12:12	13	LV	TD	10	10	Tre Tucker 2 Yd pass from Fernando Mendoza (Matt Gay Kick)
1401873137	4018731371575	4	2	5:43	13	LV	FG	13	10	Matt Gay 30 Yd Field Goal
1401873137	4018731371719	5	2	3:46	7	DEN	TD	13	17	Pat Bryant 24 Yd pass from Bo Nix (Wil Lutz Kick)
1401873137	4018731372012	6	2	0:29	13	LV	TD	20	17	Ashton Jeanty 20 Yd pass from Fernando Mendoza (Matt Gay Kick)
1401873137	4018731372473	7	3	9:43	7	DEN	TD	20	24	Jaylen Waddle 1 Yd pass from Bo Nix (Wil Lutz Kick)
1401873137	4018731372625	8	3	8:42	13	LV	TD	27	24	Fernando Mendoza 56 Yd Rush (Matt Gay Kick)
1401873136	4018731361025	0	2	10:36	6	DAL	TD	0	6	Dak Prescott 1 Yd Rush (Brandon Aubrey PAT Failed)
1401873136	4018731361305	1	2	5:02	14	LAR	TD	7	6	Blake Corum 1 Yd Rush (Brandon McManus Kick)
1401873136	4018731361700	2	2	0:23	6	DAL	TD	7	13	Dak Prescott 1 Yd Rush (Brandon Aubrey Kick)
1401873135	401873135596	0	1	4:58	20	NYJ	TD	0	7	Mason Taylor 4 Yd pass from Geno Smith (Jason Sanders Kick)
1401856743	40185674375	0	1	8:40	142	MIZ	TD	7	0	Brett Norfleet 2 Yd pass from Austin Simmons (Blake Craig Kick)
1401856743	401856743112	1	1	6:10	251	TEX	TD	7	7	Derrek Cooper 24 Yd pass from Arch Manning (Gianni Spetic Kick)
1401856743	401856743208	2	1	1:06	142	MIZ	FG	10	7	Blake Craig 22 Yd Field Goal  
1401856743	401856743375	3	2	1:57	251	TEX	FG	10	10	Gianni Spetic 27 Yd Field Goal  
1401856743	401856743452	4	3	11:51	142	MIZ	FG	13	10	Blake Craig 48 Yd Field Goal  
1401856743	401856743516	5	3	5:41	251	TEX	FG	13	13	Gianni Spetic 34 Yd Field Goal  
1401856743	401856743526	6	3	4:52	142	MIZ	TD	20	13	Naeshaun Montgomery 72 Yd pass from Austin Simmons (Blake Craig Kick)
1401856743	401856743579	7	3	1:52	251	TEX	TD	20	20	Jermaine Bishop Jr. 25 Yd pass from Arch Manning (Gianni Spetic Kick)
1401856743	401856743712	8	4	5:03	251	TEX	TD	20	27	Raleek Brown 23 Yd pass from Arch Manning (Gianni Spetic Kick)
1401856743	401856743796	9	4	1:25	251	TEX	TD	20	34	Raleek Brown 8 Yd Run (Gianni Spetic Kick)
1401856849	40185684921	0	1	13:45	254	UTAH	TD	7	0	Devon Dampier 22 Yd Run (Dillon Curtis Kick)
1401856849	40185684967	1	1	10:31	254	UTAH	TD	14	0	Braden Pegan 46 Yd pass from Devon Dampier (Dillon Curtis Kick)
1401856849	401856849113	2	1	6:04	252	BYU	FG	14	3	Matthias Dunn 31 Yd Field Goal  
1401856849	401856849188	3	2	14:51	252	BYU	FG	14	6	Matthias Dunn 38 Yd Field Goal  
1401856849	401856849216	4	2	13:17	252	BYU	TD	14	13	Legend Glasker 75 Yd pass from Bear Bachmeier (Matthias Dunn Kick)
1401856849	401856849282	5	2	7:35	252	BYU	TD	14	20	LJ Martin 4 Yd Run (Matthias Dunn Kick)
1401856849	401856849534	6	3	1:50	254	UTAH	TD	21	20	Braden Pegan 14 Yd pass from Devon Dampier (Dillon Curtis Kick)
1401856849	401856849610	7	4	12:03	254	UTAH	TD	28	20	Devon Dampier 3 Yd Run (Dillon Curtis Kick)
1401858511	401858511293	0	2	1:33	127	MSU	FG	0	3	Liam Boyd 21 Yd Field Goal  
1401858511	401858511357	1	2	0:05	127	MSU	FG	0	6	Liam Boyd 37 Yd Field Goal  
1401858511	401858511463	2	3	2:12	127	MSU	FG	0	9	Liam Boyd 38 Yd Field Goal  
1401858511	401858511606	3	4	5:04	127	MSU	FG	0	12	Liam Boyd 24 Yd Field Goal  
1401858511	401858511639	4	4	4:09	127	MSU	FG	0	15	Liam Boyd 49 Yd Field Goal  
1401858511	401858511699	5	4	1:35	130	MICH	TD	6	15	Savion Hiter 1 Yd Run (Two-Point Pass Conversion Failed)
1401858523	40185852325	0	1	13:00	2483	ORE	TD	7	0	Jeremiah McClellan 60 Yd pass from Dylan Raiola (Gage Hurych Kick)
1401858523	401858523155	1	1	0:13	2483	ORE	TD	14	0	Da'Jaun Riggs 2 Yd pass from Dylan Raiola (Gage Hurych Kick)
1401858523	401858523176	2	2	14:49	130	MICH	TD	14	7	Savion Hiter 70 Yd Run (Jacob Baggett Kick)
1401858523	401858523351	3	2	0:06	2483	ORE	TD	21	7	Dakorien Moore 59 Yd pass from Dylan Raiola (Gage Hurych Kick)
1401858523	401858523630	4	4	4:03	2483	ORE	TD	28	7	Dierre Hill Jr. 49 Yd pass from Dylan Raiola (Gage Hurych Kick)
1401858523	401858523688	5	4	0:40	2483	ORE	FG	31	7	Gage Hurych 21 Yd Field Goal  
1401856858	40185685871	0	1	9:14	252	BYU	TD	7	0	Bear Bachmeier 8 Yd Run (Matthias Dunn Kick)
1401856858	401856858156	1	1	0:10	252	BYU	TD	14	0	Bear Bachmeier 5 Yd Run (Matthias Dunn Kick)
1401856858	401856858310	2	2	1:40	252	BYU	TD	21	0	Bear Bachmeier 1 Yd Run (Matthias Dunn Kick)
1401856858	401856858605	3	4	11:18	239	BAY	TD	21	7	Matthew Klopfenstein 3 Yd pass from DJ Lagway (Rhett Armstrong Kick)
1401856858	401856858659	4	4	6:43	252	BYU	TD	28	7	Jojo Phillips 23 Yd pass from Bear Bachmeier (Matthias Dunn Kick)
1401856885	40185688564	0	1	10:31	251	TEX	TD	0	7	Arch Manning 1 Yd Run (Gianni Spetic Kick)
1401856885	401856885124	1	1	5:16	99	LSU	TD	7	7	Jackson Harris 10 Yd pass from Sam Leavitt (Scott Starzyk Kick)
1401856885	401856885274	2	2	9:17	99	LSU	TD	14	7	Jackson Harris 9 Yd pass from Sam Leavitt (Scott Starzyk Kick)
1401856885	401856885341	3	2	3:22	251	TEX	FG	14	10	Gianni Spetic 42 Yd Field Goal  
1401856885	401856885522	4	3	5:52	99	LSU	TD	21	10	Dilin Jones 44 Yd Run (Scott Starzyk Kick)
1401856885	401856885571	5	3	1:35	251	TEX	FG	21	13	Gianni Spetic 41 Yd Field Goal  
1401856885	401856885629	6	4	11:37	251	TEX	FG	21	16	Gianni Spetic 50 Yd Field Goal  
1401856885	401856885813	7	4	0:03	251	TEX	TD	21	22	Raleek Brown 4 Yd pass from Arch Manning (Two-Point Run Conversion Failed)
1401856864	40185686459	0	1	9:45	12	ARIZ	TD	7	0	Quincy Craig 1 Yd Run (Michael Salgado-Medina Kick)
1401856864	401856864191	1	2	14:55	254	UTAH	FG	7	3	Dillon Curtis 53 Yd Field Goal  
1401856864	401856864245	2	2	9:48	12	ARIZ	TD	14	3	Kedrick Reescano 5 Yd Run (Michael Salgado-Medina Kick)
1401856864	401856864288	3	2	6:27	254	UTAH	TD	14	10	Devon Dampier 14 Yd Run (Dillon Curtis Kick)
1401856864	401856864353	4	2	1:34	254	UTAH	TD	14	17	Devon Dampier 18 Yd Run (Dillon Curtis Kick)
1401856864	401856864453	5	3	11:53	12	ARIZ	TD	21	17	Isaiah Mizell 6 Yd pass from Noah Fifita (Michael Salgado-Medina Kick)
1401856864	401856864476	6	3	10:07	254	UTAH	TD	21	24	Byrd Ficklin 4 Yd pass from Devon Dampier (Dillon Curtis Kick)
1401856864	401856864563	7	3	3:22	12	ARIZ	TD	28	24	Giovanni Richardson 19 Yd pass from Noah Fifita (Michael Salgado-Medina Kick)
1401856864	401856864625	8	4	14:10	254	UTAH	FG	28	27	Dillon Curtis 39 Yd Field Goal  
1401856864	401856864657	9	4	11:46	254	UTAH	TD	28	33	Daniel Bray 8 Yd Run (Two-Point Pass Conversion Failed)
1401856864	401856864706	10	4	8:09	12	ARIZ	FG	31	33	Michael Salgado-Medina 47 Yd Field Goal  
1401856864	401856864762	11	4	3:13	12	ARIZ	TD	39	33	Isaiah Mizell 10 Yd pass from Noah Fifita (Noah Fifita Run for Two-Point Conversion)
1401856864	401856864783	12	4	2:35	254	UTAH	TD	39	40	Creed Whittemore 70 Yd pass from Devon Dampier (Dillon Curtis Kick)
1401856866	401856866110	0	1	2:50	2305	KU	FG	3	0	Martin Connington 28 Yd Field Goal  
1401856866	401856866228	1	2	5:45	252	BYU	FG	3	3	Matthias Dunn 52 Yd Field Goal  
1401856866	401856866303	2	2	0:01	2305	KU	FG	6	3	Martin Connington 24 Yd Field Goal  
1401856866	401856866344	3	3	12:19	252	BYU	FG	6	6	Matthias Dunn 36 Yd Field Goal  
1401856866	401856866386	4	3	8:32	252	BYU	FG	6	9	Matthias Dunn 26 Yd Field Goal  
1401856866	401856866441	5	3	3:12	252	BYU	TD	6	16	Bear Bachmeier 7 Yd Run (Matthias Dunn Kick)
1401856866	401856866513	6	4	12:10	2305	KU	FG	9	16	Martin Connington 26 Yd Field Goal  
1401856866	401856866608	7	4	4:03	2305	KU	TD	16	16	Cam Pickett 24 Yd pass from Isaiah Marshall (Martin Connington Kick)
1401856866	401856866698	8	5	0:00	2305	KU	TD	23	16	Isaiah Marshall 10 Yd Run (Martin Connington Kick)
1401856866	401856866726	9	5	0:00	252	BYU	TD	23	23	Bear Bachmeier 2 Yd Run (Matthias Dunn Kick)
1401856866	401856866757	10	6	0:00	252	BYU	TD	23	29	LJ Martin 11 Yd Run (Two-Point Pass Conversion Failed)
1401856866	401856866779	11	6	0:00	2305	KU	TD	29	29	Nahzae Cox 20 Yd pass from Isaiah Marshall (Two-Point Pass Conversion Failed)
1401856866	401856866805	12	7	0:00	252	BYU	Two Point Pass	29	31	Bear Bachmeier Pass to Jojo Phillips for Two-Point Conversion
1401858528	401858528291	0	2	3:08	130	MICH	FG	3	0	Jacob Baggett 46 Yd Field Goal  
1401858528	401858528373	1	2	0:05	26	UCLA	FG	3	3	Mateen Bhaghani 44 Yd Field Goal  
1401856755	40185675572	0	1	10:24	251	TEX	TD	7	0	Arch Manning 3 Yd Run (Gianni Spetic Kick)
1401856755	40185675592	1	1	9:01	251	TEX	TD	14	0	Jelani McDonald 31 Yd Interception Return (Gianni Spetic Kick)
1401856755	401856755143	2	1	3:32	8	ARK	FG	14	3	Max Gilbert 30 Yd Field Goal  
1401856755	401856755243	3	2	9:13	251	TEX	FG	17	3	Gianni Spetic 36 Yd Field Goal  
1401856755	401856755306	4	2	2:20	251	TEX	TD	24	3	Emaree Winston 21 Yd pass from Arch Manning (Gianni Spetic Kick)
1401856755	401856755369	5	2	0:23	251	TEX	TD	31	3	Emmett Mosley V 17 Yd pass from Arch Manning (Gianni Spetic Kick)
1401892935	401892935000001900	0	1	9:41	16	PIT	goal	1	0	Samuel Girard Goal (5) Wrist Shot, assists: Blake Lizotte (8), Connor Dewar (8)
1401892935	401892935000004370	1	1	17:02	16	PIT	goal	2	0	Bryan Rust Goal (4) Wrist Shot, assists: Sidney Crosby (13)
1401892935	401892935000006450	2	2	8:42	20	TB	goal	2	1	Charle-Edouard D'Astous Goal (5) Wrist Shot, assists: Ilya Mikheyev (7), Zemgus Girgensons (5)
1401892935	401892935000006830	3	2	11:28	16	PIT	goal	3	1	Rickard Rakell Goal (11) Tip-In, assists: Erik Karlsson (25), Evgeni Malkin (19)
1401892935	401892935000007810	4	2	17:26	16	PIT	goal	4	1	Ben Kindel Goal (7) Slap Shot, assists: Connor Dewar (9), Nick Robertson (1)
1401892935	401892935000008320	5	3	0:52	16	PIT	goal	5	1	Erik Karlsson Goal (4) Wrist Shot, assists: Sidney Crosby (14), Spencer Stastney (4)
1401892935	401892935000008440	6	3	1:30	20	TB	goal	5	2	Gage Goncalves Goal (4) Tip-In, assists: Anthony Cirelli (10), J.J. Moser (2)
1401892935	401892935000010720	7	3	16:31	16	PIT	goal	6	2	Tommy Novak Goal (12) Wrist Shot, assists: Evgeni Malkin (20), Ben Kindel (13)
1401892936	401892936000000870	0	1	3:11	7	CAR	goal	0	1	Jackson Blake Goal (13) Deflected, assists: Logan Stankoven (15), Jalen Chatfield (6)
1401892936	401892936000001340	1	1	7:02	7	CAR	goal	0	2	Nikolaj Ehlers Goal (7) Backhand, assists: none
1401892936	401892936000002030	2	1	8:31	29	CBJ	goal	1	2	Damon Severson Goal (4) Wrist Shot, assists: Valeri Nichushkin (12), Dmitri Voronkov (5)
1401892936	401892936000002100	3	1	8:53	7	CAR	goal	1	3	Jaccob Slavin Goal (3) Snap Shot, assists: Eric Robinson (9), Jordan Martinook (9)
1401892936	401892936000003640	4	1	16:04	7	CAR	goal	1	4	Logan Stankoven Goal (13) Snap Shot, assists: Jackson Blake (21)
1401892936	401892936000003780	5	1	17:57	29	CBJ	goal	2	4	Luca Del Bel Belluz Goal (5) Wrist Shot, assists: Isac Lundeström (1), Denton Mateychuk (4)
1401892936	401892936000004460	6	2	2:53	7	CAR	goal	2	5	K'Andre Miller Goal (2) Backhand, assists: Logan Stankoven (16), Jackson Blake (22)
1401892936	401892936000006480	7	2	11:53	7	CAR	goal	2	6	Seth Jarvis Goal (5) Wrist Shot, assists: Taylor Hall (13), Alexander Nikishin (4)
1401892936	401892936000007830	8	3	0:58	7	CAR	goal	2	7	Sebastian Aho Goal (18) Wrist Shot, assists: none
1401892936	401892936000010050	9	3	19:03	7	CAR	goal	2	8	Jackson Blake Goal (14) Snap Shot, assists: Taylor Hall (14), Logan Stankoven (17)
1401892938	401892938000000670	0	1	1:08	27	NSH	goal	1	0	Ryan O'Reilly Goal (12) Wrist Shot, assists: Mavrik Bourque (13), Nicolas Hague (7)
1401892938	401892938000000810	1	1	2:30	124292	SEA	goal	1	1	Adam Larsson Goal (1) Wrist Shot, assists: Oscar Fisker Molgaard (1)
1401892938	401892938000002880	2	1	14:51	124292	SEA	goal	1	2	Vince Dunn Goal (8) Wrist Shot, assists: Bobby McMann (7), Freddy Gaudreau (8)
1401892938	401892938000003750	3	2	1:20	124292	SEA	goal	1	3	Jordan Eberle Goal (11) Wrist Shot, assists: Matty Beniers (12), Kaapo Kakko (14)
1401892938	401892938000006220	4	2	13:48	124292	SEA	goal	1	4	Jordan Eberle Goal (12) Wrist Shot, assists: Matty Beniers (13), Kaapo Kakko (15)
1401892938	401892938000007090	5	2	16:21	27	NSH	goal	2	4	Jonathan Marchessault Goal (10) Snap Shot, assists: Ryan O'Reilly (23), Filip Forsberg (26)
1401892938	401892938000008430	6	3	6:35	124292	SEA	goal	2	5	Bobby McMann Goal (5) Wrist Shot, assists: Freddy Gaudreau (9)
1401892938	401892938000008540	7	3	7:16	124292	SEA	goal	2	6	Matthew Wood Goal (6) Wrist Shot, assists: Ryan Winterton (7)
1401892938	401892938000008940	8	3	9:50	124292	SEA	goal	2	7	Matty Beniers Goal (10) Wrist Shot, assists: Jordan Eberle (12), Ryker Evans (7)
1401892938	401892938000009560	9	3	14:24	124292	SEA	goal	2	8	Matty Beniers Goal (11) Wrist Shot, assists: Jordan Eberle (13), Brandon Montour (18)
1401892947	401892947000002960	0	1	17:52	20	TB	goal	1	0	Jake Guentzel Goal (17) Slap Shot, assists: Max Crozier (5), Anthony Cirelli (11)
1401892947	401892947000004800	1	2	3:29	3	CGY	goal	1	1	Mikael Backlund Goal (5) Wrist Shot, assists: Adam Klapka (8), Aydar Suniev (5)
1401892947	401892947000005500	2	2	8:17	3	CGY	goal	1	2	Martin Pospisil Goal (7) Tip-In, assists: Jonathan Huberdeau (1), Matvei Gridin (13)
1401892947	401892947000006970	3	2	18:46	3	CGY	goal	1	3	Joel Farabee Goal (13) Snap Shot, assists: Matt Coronato (14)
1401892947	401892947000009330	4	3	11:53	20	TB	goal	2	3	Sam O'Reilly Goal (4) Tip-In, assists: Charle-Edouard D'Astous (13), Max Crozier (6)
1401892947	401892947000004070	5	3	19:04	20	TB	goal	3	3	Anthony Cirelli Goal (8) Wrist Shot, assists: Brayden Point (18), Nikita Kucherov (24)
1401892947	401892947000011320	6	4	3:38	20	TB	goal	4	3	Zemgus Girgensons Goal (2) Wrist Shot, assists: J.J. Moser (3)
1401892951	401892951000001280	0	1	5:29	29	CBJ	goal	1	0	Luca Del Bel Belluz Goal (6) Snap Shot, assists: Kent Johnson (18)
1401892951	401892951000003560	1	1	15:11	124292	SEA	goal	1	1	Ryan Winterton Goal (7) Snap Shot, assists: Jagger Firkus (4)
1401892951	401892951000004850	2	2	5:54	124292	SEA	goal	1	2	Ryan Winterton Goal (8) Snap Shot, assists: Jagger Firkus (5), Brandon Montour (19)
1401892951	401892951000006260	3	2	9:07	29	CBJ	goal	2	2	Cole Sillinger Goal (6) Wrist Shot, assists: Dante Fabbro (1), Jake Christiansen (6)
1401892951	401892951000006480	4	2	11:04	29	CBJ	goal	3	2	Zach Werenski Goal (9) Snap Shot, assists: none
1401892951	401892951000009760	5	3	18:12	124292	SEA	goal	3	3	Kaapo Kakko Goal (7) Wrist Shot, assists: Chandler Stephenson (14), Matty Beniers (14)
1401892951	401892951000010390	6	4	3:55	29	CBJ	goal	4	3	Matthew Knies Goal (10) Backhand, assists: Kent Johnson (19), Zach Werenski (21)
1401892955	401892955000007510	0	2	6:02	27	NSH	goal	0	1	Adam Wilsby Goal (2) Backhand, assists: Filip Forsberg (27), Brady Skjei (13)
1401892955	401892955000007300	1	2	11:16	13	NYR	goal	1	1	Mika Zibanejad Goal (12) Wrist Shot, assists: Vladislav Gavrikov (11), Alexis Lafrenière (21)
1401892955	401892955000008730	2	2	18:10	27	NSH	goal	1	2	Filip Forsberg Goal (13) Wrist Shot, assists: Roman Josi (28), Ryan O'Reilly (24)
1401892955	401892955000009020	3	3	0:27	27	NSH	goal	1	3	Jack Drury Goal (4) Snap Shot, assists: Adam Edstrom (3), Ross Colton (4)
1401892955	401892955000007520	4	3	10:05	27	NSH	goal	1	4	Mavrik Bourque Goal (4) Snap Shot, assists: Alexander Kerfoot (8)
1401892955	401892955000011650	5	3	17:10	27	NSH	goal	1	5	Steven Stamkos Goal (19) Wrist Shot, assists: Alexander Kerfoot (9), Mavrik Bourque (14)
1401892964	401892964000003100	0	1	14:07	20	TB	goal	0	1	Victor Hedman Goal (5) Slap Shot, assists: Ilya Mikheyev (8), Erik Cernak (12)
1401892964	401892964000004230	1	1	18:53	20	TB	goal	0	2	Jake Guentzel Goal (18) Tip-In, assists: Nikita Kucherov (25), John Carlson (18)
1401892964	401892964000006090	2	2	8:10	21	TOR	goal	1	2	Darren Raddysh Goal (3) Slap Shot, assists: John Tavares (11)
1401892964	401892964000007880	3	2	18:32	20	TB	goal	1	3	Nikita Kucherov Goal (11) Snap Shot, assists: Brayden Point (19), John Carlson (19)
1401892964	401892964000010520	4	3	17:12	20	TB	goal	1	4	Victor Hedman Goal (6) Wrist Shot, assists: Ryan McDonagh (5), Zemgus Girgensons (6)
1401892964	401892964000010650	5	3	17:57	20	TB	goal	1	5	Nikita Kucherov Goal (12) Wrist Shot, assists: none
1401892966	401892966000001040	0	1	3:28	8	LA	goal	0	1	Alex Laferriere Goal (12) Snap Shot, assists: Artemi Panarin (22), Adrian Kempe (16)
1401892966	401892966000002400	1	1	10:03	8	LA	goal	0	2	Alex Laferriere Goal (13) Snap Shot, assists: Artemi Panarin (23), Brandt Clarke (16)
1401892966	401892966000003030	2	1	19:57	29	CBJ	goal	1	2	Denton Mateychuk Goal (5), assists: none
1401892966	401892966000007490	3	2	16:14	8	LA	goal	1	3	Alex Laferriere Goal (14) Snap Shot, assists: Artemi Panarin (24), Erik Gustafsson (9)
1401892966	401892966000008320	4	3	1:46	29	CBJ	goal	2	3	Adam Fantilli Goal (10) Wrist Shot, assists: Sean Monahan (9), Valeri Nichushkin (13)
1401892966	401892966000008480	5	3	3:05	8	LA	goal	2	4	Alex Turcotte Goal (3) Backhand, assists: none
1401892966	401892966000008580	6	3	3:46	29	CBJ	goal	3	4	Damon Severson Goal (5) Wrist Shot, assists: Valeri Nichushkin (14), Zach Werenski (22)
1401892966	401892966000009180	7	3	9:08	29	CBJ	goal	4	4	Charlie Coyle Goal (10) Tip-In, assists: Valeri Nichushkin (15), Zach Werenski (23)
1401892966	401892966000009610	8	3	13:01	8	LA	goal	4	5	Mikey Anderson Goal (3) Wrist Shot, assists: Adrian Kempe (17), Artemi Panarin (25)
1401892966	401892966000009950	9	3	15:01	29	CBJ	goal	5	5	Cole Sillinger Goal (7) Tip-In, assists: Denton Mateychuk (5), Valeri Nichushkin (16)
1401892966	401892966000010030	10	5	0:00	29	CBJ	goal	1	0	Kent Johnson Goal Backhand
1401892971	401892971000006840	0	2	9:41	20	TB	goal	0	1	Nikita Kucherov Goal (13) Snap Shot, assists: none
1401892971	401892971000007120	1	2	11:42	5	DET	goal	1	1	Justin Faulk Goal (6) Slap Shot, assists: Andrew Copp (11), Kirby Dach (9)
1401892971	401892971000007760	2	2	16:37	5	DET	goal	2	1	Simon Edvinsson Goal (1) Snap Shot, assists: Moritz Seider (20), Lucas Raymond (22)
1401892971	401892971000010140	3	3	13:46	5	DET	goal	3	1	J.T. Compher Goal (8) Snap Shot, assists: Kirby Dach (10), Justin Faulk (9)
1401892971	401892971000002030	4	3	18:13	5	DET	goal	4	1	Alex DeBrincat Goal (13) Tip-In, assists: Emmitt Finnie (8), Andrew Copp (12)
1401892974	401892974000002080	0	1	4:10	11	NJ	goal	1	0	Timo Meier Goal (15) Wrist Shot, assists: Jack Hughes (33), Declan Chisholm (4)
1401892974	401892974000005890	1	2	7:23	27	NSH	goal	1	1	Adam Wilsby Goal (3) Wrist Shot, assists: Roman Josi (29), Steven Stamkos (21)
1401892974	401892974000006360	2	2	11:06	11	NJ	goal	2	1	Timo Meier Goal (16) Wrist Shot, assists: Anton Silaev (2)
1401892974	401892974000008800	3	3	9:17	27	NSH	goal	2	2	Nils Hoglander Goal (7) Batted, assists: Filip Forsberg (28)
1401892974	401892974000009210	4	3	12:09	27	NSH	goal	2	3	Shane Wright Goal (6) Wrist Shot, assists: Roman Josi (30)
1401892980	401892980000001010	0	1	3:53	15	PHI	goal	1	0	Christian Dvorak Goal (9) Snap Shot, assists: Trevor Zegras (13), Travis Konecny (11)
1401892980	401892980000004410	1	2	6:09	15	PHI	goal	2	0	Cole Knuble Goal (7) Wrist Shot, assists: Porter Martone (10), Christian Dvorak (15)
1401892980	401892980000004790	2	2	8:33	29	CBJ	goal	2	1	Adam Fantilli Goal (11) Wrist Shot, assists: Denton Mateychuk (6), Matthew Knies (12)
1401892980	401892980000007110	3	2	18:12	15	PHI	goal	3	1	Travis Konecny Goal (8) Snap Shot, assists: Noah Cates (9)
1401892980	401892980000005070	4	3	8:38	29	CBJ	goal	3	2	Kent Johnson Goal (11) Backhand, assists: Damon Severson (11), Luca Del Bel Belluz (6)
1401892980	401892980000009810	5	3	19:23	29	CBJ	goal	3	3	Sean Monahan Goal (2) Snap Shot, assists: Conor Garland (3), Zach Werenski (24)
1401892980	401892980000010030	6	4	2:18	29	CBJ	goal	3	4	Adam Fantilli Goal (12) Wrist Shot, assists: Valeri Nichushkin (17), Denton Mateychuk (7)
1401892989	401892989000001080	0	1	3:55	28	WPG	goal	0	1	Kyle Connor Goal (27) Slap Shot, assists: Josh Morrissey (13), Mark Scheifele (30)
1401892989	401892989000007420	1	2	18:32	28	WPG	goal	0	2	Morgan Barron Goal (11) Wrist Shot, assists: Gabriel Vilardi (19), Cole Perfetti (17)
1401892989	401892989000007570	2	2	19:31	27	NSH	goal	1	2	Ryan O'Reilly Goal (13) Snap Shot, assists: none
1401892983	401892983000001520	0	1	7:04	19	STL	goal	0	1	Pius Suter Goal (8) Batted, assists: Alexey Toropchenko (5), Aleksanteri Kaskimaki (7)
1401892987	401892987000003950	0	1	19:35	10	MTL	goal	0	1	Dylan Larkin Goal (8) Snap Shot, assists: Lane Hutson (29), Oliver Kapanen (6)
1000761919	54587277	0	2	70'	18267	CIN	Goal	\N	\N	Goal! FC Cincinnati 1, Philadelphia Union 0. Ayoub Jabbari (FC Cincinnati) right footed shot from very close range to the bottom right corner.
1000761926	54588376	0	1	39'	22529	SD	Goal	\N	\N	Goal! St. Louis City SC 0, San Diego 1. Anders Dreyer (San Diego) left footed shot from outside the box to the bottom right corner. Assisted by Alejandro Alvarado with a through ball following a fast break.
1000761928	54586046	0	1	19'	185	DAL	Goal	\N	\N	Goal! Sporting Kansas City 0, FC Dallas 1. Herman Johansson (FC Dallas) right footed shot from the right side of the box to the bottom left corner. Assisted by Ran Binyamin following a fast break.
1000761928	54589059	1	1	45'+2'	186	SKC	Goal - Header	\N	\N	Goal! Sporting Kansas City 1, FC Dallas 1. Jansen Miller (Sporting Kansas City) header from the left side of the six yard box to the top left corner. Assisted by Owen Wolff with a cross following a set piece situation.
1000761929	54600265	0	1	2'	191	SJ	Goal - Free-kick	\N	\N	Goal! San Jose Earthquakes 1, Real Salt Lake 0. Ousseni Bouda (San Jose Earthquakes) from a free kick with a right footed shot to the bottom left corner.
1000761929	54602886	1	1	17'	191	SJ	Goal	\N	\N	Goal! San Jose Earthquakes 2, Real Salt Lake 0. Benji Kikanovic (San Jose Earthquakes) right footed shot from very close range to the bottom left corner. Assisted by Jamar Ricketts following a fast break.
1000761929	54603684	2	1	23'	4771	RSL	Goal - Header	\N	\N	Goal! San Jose Earthquakes 2, Real Salt Lake 1. Juan Manuel Sanabria (Real Salt Lake) header from the centre of the box to the bottom right corner. Assisted by Samuel Junqua with a cross.
1000761920	54688139	0	1	34'	190	RBNY	Goal	\N	\N	Goal! Nashville SC 0, New York Red Bulls 1. Julian Hall (New York Red Bulls) right footed shot from the centre of the box to the bottom right corner. Assisted by Adri Mehmeti with a through ball.
1000761920	54689432	1	1	40'	190	RBNY	Goal	\N	\N	Goal! Nashville SC 0, New York Red Bulls 2. Rafael Mosquera (New York Red Bulls) left footed shot from the left side of the six yard box to the bottom left corner. Assisted by Cade Cowell following a fast break.
1000761920	54690446	2	1	45'	18986	NSH	Own Goal	\N	\N	Own Goal by Tim Parker, New York Red Bulls. Nashville SC 1, New York Red Bulls 2.
1000761920	54700783	3	2	78'	18986	NSH	Own Goal	\N	\N	Own Goal by Julián Bazán, New York Red Bulls. Nashville SC 2, New York Red Bulls 2.
1000761920	54702518	4	2	90'+1'	18986	NSH	Goal - Header	\N	\N	Goal! Nashville SC 3, New York Red Bulls 2. Sam Surridge (Nashville SC) header from very close range to the bottom left corner. Assisted by Cristian Espinoza with a cross following a corner.
1401933555	55403720	0	1	36'	9726	SEA	Goal	\N	\N	Goal! Seattle Sounders FC 1, Real Salt Lake 0. Albert Rusnák (Seattle Sounders FC) right footed shot from the centre of the box to the bottom left corner. Assisted by Sebastian Gomez.
1401933555	55404301	1	2	63'	4771	RSL	Goal	\N	\N	Goal! Seattle Sounders FC 1, Real Salt Lake 1. Morgan Guilavogui (Real Salt Lake) right footed shot from the centre of the box to the top right corner. Assisted by Sergi Solans.
1000761937	55014896	0	2	61'	18986	NSH	Goal	\N	\N	Goal! FC Cincinnati 0, Nashville SC 1. Sam Surridge (Nashville SC) right footed shot from the centre of the box to the bottom left corner. Assisted by Andy Nájar with a through ball.
1000761937	55018086	1	2	86'	18986	NSH	Goal	\N	\N	Goal! FC Cincinnati 0, Nashville SC 2. Sam Surridge (Nashville SC) right footed shot from the centre of the box to the bottom left corner. Assisted by Patrick Yazbek with a through ball following a fast break.
1000761941	55005726	0	1	28'	10739	PHI	Goal	\N	\N	Goal! Philadelphia Union 1, Toronto FC 0. Cavan Sullivan (Philadelphia Union) left footed shot from very close range to the bottom right corner. Assisted by Indiana Vassilev.
1000761941	55008794	1	1	41'	10739	PHI	Penalty - Scored	\N	\N	Goal! Philadelphia Union 2, Toronto FC 0. Quinn Sullivan (Philadelphia Union) converts the penalty with a right footed shot to the top left corner.
1000761941	55010945	2	1	45'+7'	7318	TOR	Goal - Header	\N	\N	Goal! Philadelphia Union 2, Toronto FC 1. Josh Sargent (Toronto FC) header from very close range to the bottom left corner. Assisted by Djordje Mihailovic with a cross following a corner.
1000761941	55014894	3	2	58'	10739	PHI	Goal	\N	\N	Goal! Philadelphia Union 3, Toronto FC 1. Cavan Sullivan (Philadelphia Union) left footed shot from the centre of the box to the bottom left corner. Assisted by Quinn Sullivan following a fast break.
1000761941	55016749	4	2	73'	10739	PHI	Penalty - Scored	\N	\N	Goal! Philadelphia Union 4, Toronto FC 1. Bruno Damiani (Philadelphia Union) converts the penalty with a left footed shot to the bottom right corner.
1000761945	55029157	0	1	45'	191	SJ	Goal	\N	\N	Goal! Minnesota United FC 0, San Jose Earthquakes 1. Preston Judd (San Jose Earthquakes) right footed shot from the centre of the box to the bottom right corner. Assisted by Niko Tsakiris with a through ball.
1000761945	55032238	1	2	57'	17362	MIN	Goal	\N	\N	Goal! Minnesota United FC 1, San Jose Earthquakes 1. Tomás Chancalay (Minnesota United FC) right footed shot from the centre of the box to the bottom right corner. Assisted by Joaquín Pereyra following a fast break.
1401817032	4018170320303990057	0	2	\N	22	PHI	Play Result	2	0	Marsh homered to right (390 feet), Stott scored.
1401817032	4018170320505990057	1	3	\N	22	PHI	Play Result	3	0	Bohm doubled to left, Turner scored, Arraez to third.
1401817032	4018170320604990057	2	4	\N	8	MIL	Play Result	3	1	Contreras hit sacrifice fly to left, Mitchell scored.
1401817032	4018170321005990057	3	6	\N	8	MIL	Play Result	3	3	Contreras singled to left, Hamilton scored and Chourio scored.
1401817032	4018170321505990057	4	8	\N	22	PHI	Play Result	5	3	Stott singled to center, Arraez scored on error and Bohm scored on throwing error by center fielder Mitchell, Stott to second.
1401817032	4018170321506990057	5	8	\N	22	PHI	Play Result	6	3	Marsh doubled to center, Stott scored.
1401817032	4018170321604990057	6	9	\N	8	MIL	Play Result	6	4	Lara singled to center, Yelich scored.
1401817034	4018170340404990057	0	3	\N	30	TB	Play Result	0	1	Vilade grounded out to second, Walls scored, Mullins to third.
1401817034	4018170341204990057	1	7	\N	30	TB	Play Result	0	2	Walls reached on bunt single to pitcher, Simpson scored, Williamson to second.
1401817034	4018170341206990057	2	7	\N	30	TB	Play Result	0	4	Díaz singled to center, Williamson scored and Walls scored, Díaz to second. New York Yankees challenged: call on the field was upheld.
1401817034	4018170341305990057	3	7	\N	10	NYY	Play Result	1	4	Lombard Jr. singled to right, Ramos scored, Chisholm Jr. to second.
1401817034	4018170341604990057	4	9	\N	30	TB	Play Result	1	6	Díaz singled to left, Walls scored and Mullins scored, Díaz to second.
1401923610	4019236100303990057	0	2	\N	1	BAL	Play Result	1	0	Jackson singled to center, Encarnacion-Strand scored, Cowser to third.
1401923610	4019236100306040242	1	2	\N	1	BAL	CS	2	0	Cowser scored, Jackson caught stealing second, catcher to shortstop to first to second.
1401923610	4019236100903990057	2	5	\N	1	BAL	Play Result	4	0	Alonso homered to left center (412 feet), Beavers scored.
1401923610	4019236101005990057	3	6	\N	14	TOR	Play Result	4	2	Okamoto scored on error and Springer scored on error, Valenzuela safe at first on throwing error by second baseman Jackson.
1401817050	4018170500105990057	0	1	\N	1	BAL	Play Result	2	0	Encarnacion-Strand singled to left, Alonso scored and Mayo scored.
1401817050	4018170500106990057	1	1	\N	1	BAL	Play Result	3	0	Cowser doubled to shortstop, Encarnacion-Strand scored.
1401817050	4018170500701990057	2	4	\N	1	BAL	Play Result	4	0	Encarnacion-Strand homered to left (383 feet).
1401817050	4018170501603990057	3	9	\N	14	TOR	Play Result	4	2	Schneider homered to left (351 feet), Keys scored.
1401817047	4018170470003990057	0	1	\N	8	MIL	Play Result	0	1	Turang homered to right center (406 feet).
1401817047	4018170470203990057	1	2	\N	8	MIL	Play Result	0	2	Yelich homered to right center (378 feet).
1401817047	4018170470304990057	2	2	\N	22	PHI	Play Result	1	2	Realmuto grounded out to second, Bohm scored, Marsh to second, Stott to third.
1401817047	4018170470405990057	3	3	\N	8	MIL	Play Result	1	4	Contreras singled to left, Mitchell scored and Turang scored.
1401817049	4018170490101990057	0	1	\N	10	NYY	Play Result	1	0	Rice homered to right (379 feet).
1401817049	4018170490304990057	1	2	\N	10	NYY	Play Result	2	0	McMahon singled to center, Jones scored.
1401817049	4018170490501990057	2	3	\N	10	NYY	Play Result	3	0	Lombard Jr. homered to right center (384 feet).
1401817049	4018170490507990057	3	3	\N	10	NYY	Play Result	7	0	McMahon homered to right (332 feet), García Jr. scored, Chisholm Jr. scored and Caballero scored.
1401817049	4018170490604990057	4	4	\N	30	TB	Play Result	7	1	DeLuca doubled to right, Hicks scored.
1401817049	4018170490701990057	5	4	\N	10	NYY	Play Result	8	1	Rice homered to right center (383 feet).
1401817049	4018170490802990057	6	5	\N	30	TB	Play Result	8	2	Mullins homered to right (375 feet).
1401817049	4018170491505990057	7	8	\N	10	NYY	Play Result	9	2	Ramos hit sacrifice fly to right, Sánchez scored, Rice to third.
1401817062	4018170620204990057	0	2	\N	8	MIL	Play Result	0	1	Frelick doubled to left, Sánchez scored, Pratt to third.
1401817062	4018170620503990057	1	3	\N	22	PHI	Play Result	1	1	Harper singled to left, Schwarber scored.
1401817062	4018170621402990057	2	8	\N	8	MIL	Play Result	1	2	Bauers singled to center, Chourio scored.
1401817062	4018170621405990057	3	8	\N	8	MIL	Play Result	1	3	Pratt singled to center, Bauers scored, Sánchez to second.
1401817062	4018170621407990057	4	8	\N	8	MIL	Play Result	1	4	Ortiz singled to center, Sánchez scored, Pratt to second.
1401817062	4018170621602990057	5	9	\N	8	MIL	Play Result	1	5	Chourio homered to left center (375 feet).
1401817064	4018170640402990057	0	3	\N	30	TB	Play Result	0	1	Díaz singled to right, Walls scored on throwing error by right fielder Ramos, Díaz to second.
1401817064	4018170640404990057	1	3	\N	30	TB	Play Result	0	2	Caminero singled to center, Díaz scored.
1401817064	4018170640803990057	2	5	\N	30	TB	Play Result	0	3	Caminero singled to left, Díaz scored.
1401817064	4018170641004990057	3	6	\N	30	TB	Play Result	0	4	Hicks grounded into fielder's choice to first, Vilade scored, Hicks to first on error by pitcher Gil, Díaz out at second.
1401817064	4018170641101990057	4	6	\N	10	NYY	Play Result	1	4	Wells homered to center (403 feet).
1401817064	4018170641303990057	5	7	\N	10	NYY	Play Result	2	4	Lombard Jr. doubled to left, Rice scored.
1401817064	4018170641304990057	6	7	\N	10	NYY	Play Result	3	4	Volpe walked, Lombard Jr. scored on Hopkins wild pitch.
1401817064	4018170641307990057	7	7	\N	10	NYY	Play Result	4	4	Goldschmidt singled to center, Wells scored, Caballero to third.
1401817064	4018170641504990057	8	8	\N	10	NYY	Play Result	6	4	Lombard Jr. homered to left (400 feet), Rosario scored.
1401817088	4018170880404990057	0	3	\N	1	BAL	Play Result	0	2	Alonso homered to left (407 feet), Beavers scored.
1401817088	4018170880605990057	1	4	\N	1	BAL	Play Result	0	3	Franklin singled to right, Mayo scored, Cowser to second, Encarnacion-Strand to third.
1401817088	4018170880607990057	2	4	\N	1	BAL	Play Result	0	7	Beavers homered to right center (379 feet), Cowser scored, Franklin scored and Narváez scored.
1401817088	4018170880702990057	3	4	\N	10	NYY	Play Result	1	7	Rosario singled to right, Ramos scored.
1401817088	4018170881001990057	4	6	\N	1	BAL	Play Result	1	8	Jackson homered to right (369 feet).
1401817088	4018170881201990057	5	7	\N	1	BAL	Play Result	1	9	Alonso homered to left center (471 feet).
1401817088	4018170881405990057	6	8	\N	1	BAL	Play Result	1	10	Franklin scored on error, Henderson safe at first on fielding error by second baseman Caballero, Beavers to second.
1401817088	4018170881705990057	7	9	\N	10	NYY	Play Result	2	10	Goldschmidt hit sacrifice fly to left, Jones scored.
1401817078	4018170780005990057	0	1	\N	30	TB	Play Result	0	1	DeLuca singled to right, Caminero scored, Vilade to third.
1401817078	4018170780202990057	1	2	\N	30	TB	Play Result	0	2	Fortes homered to left (367 feet).
1401817075	4018170750102990057	0	1	\N	14	TOR	Play Result	1	0	Kirk doubled to center, McAdoo scored.
1401817075	4018170750105990057	1	1	\N	14	TOR	Play Result	2	0	Okamoto doubled to left, Kirk scored.
1401817075	4018170750202990057	2	2	\N	17	CIN	Play Result	2	1	Suárez homered to left (380 feet).
1401817075	4018170750403990057	3	3	\N	17	CIN	Play Result	2	3	De La Cruz doubled to left, Jorge scored and Cabrera scored.
1401817075	4018170750404990057	4	3	\N	17	CIN	Play Result	2	4	Stewart singled to right, De La Cruz scored.
1401817075	4018170750407990057	5	3	\N	17	CIN	Play Result	2	5	Rodríguez grounded into fielder's choice to pitcher, Stewart scored, Suárez out at second.
1401817075	4018170751303990057	6	7	\N	14	TOR	Play Result	3	5	Guerrero Jr. singled to right, Giménez scored, Kirk to second.
1401817075	4018170751305990057	7	7	\N	14	TOR	Play Result	5	5	Okamoto doubled to center, Kirk scored and Guerrero Jr. scored, Springer to third.
1401817075	4018170751306990057	8	7	\N	14	TOR	Play Result	6	5	Lukes singled to left, Springer scored, Okamoto to third.
1401817073	4018170730904990057	0	5	\N	10	NYY	Play Result	1	0	McMahon doubled to center, Wells scored.
1401817073	4018170731104990057	1	6	\N	10	NYY	Play Result	2	0	Jones singled to right, Ramos scored, García Jr. to second, Jones to second, García Jr. safe at third on fielding error by right fielder Hinds.
1401817073	4018170731106990057	2	6	\N	10	NYY	Play Result	4	0	Volpe hit a ground rule double, García Jr. scored and Jones scored.
1401817073	4018170731205990057	3	7	\N	1	BAL	Play Result	4	1	Taveras hit sacrifice fly to left, Alonso scored.
1401817073	4018170731304990057	4	7	\N	10	NYY	Play Result	5	1	Ramos singled to center, McMahon scored, Rice to third.
1401817073	4018170731305990057	5	7	\N	10	NYY	Play Result	6	1	García Jr. singled to center, Rice scored, Ramos to third.
1401817073	4018170731601990057	6	9	\N	1	BAL	Play Result	6	2	Beavers homered to right (368 feet).
1401817073	4018170731605990057	7	9	\N	1	BAL	Play Result	6	3	Taveras doubled to right, Alonso scored, Mayo to third.
1401817090	4018170900201990057	0	2	\N	17	CIN	Play Result	0	1	Bleday homered to center (413 feet).
1401817090	4018170900404990057	1	3	\N	17	CIN	Play Result	0	2	Stewart grounded into fielder's choice to shortstop, McLain scored, Jorge third.
1401817090	4018170900405990057	2	3	\N	17	CIN	Play Result	0	3	Suárez doubled to left, Jorge scored, Stewart to third.
1401817090	4018170900805990057	3	5	\N	17	CIN	Play Result	0	5	Rodríguez tripled to center, Bleday scored and Stephenson scored.
1401817090	4018170901304990057	4	7	\N	14	TOR	Play Result	1	5	Giménez grounded out to second, Okamoto scored, Smith to third.
1401817093	4018170930004990057	0	1	\N	30	TB	Play Result	0	2	Caminero homered to left center (399 feet), Díaz scored.
1401817093	4018170930006990057	1	1	\N	30	TB	Play Result	0	3	Palacios doubled to right, Mesa Jr. scored.
1401817093	4018170930805990057	2	5	\N	30	TB	Play Result	0	4	Mesa Jr. singled to center, Díaz scored, Caminero to second, Hicks to third.
1401817093	4018170930806990057	3	5	\N	30	TB	Play Result	0	5	Palacios walked, Hicks scored, Mesa Jr. to second, Caminero to third.
1401817093	4018170930808990057	4	5	\N	30	TB	Play Result	0	7	Mullins singled to center, Caminero scored and Mesa Jr. scored, Palacios to second.
1401817093	4018170931005990057	5	6	\N	30	TB	Play Result	0	8	Mesa Jr. doubled to right, Díaz scored, Caminero to third.
1401817093	4018170931006990057	6	6	\N	30	TB	Play Result	0	10	Palacios singled to right, Caminero scored and Mesa Jr. scored.
1401817093	4018170931306990057	7	7	\N	22	PHI	Play Result	1	10	Stott scored, Crawford safe at first on fielding error by second baseman Palacios, Stubbs to second, De La Cruz to third.
1401817093	4018170931604990057	8	9	\N	30	TB	Play Result	1	12	Vilade singled to center, DeLuca scored and Walls scored.
1401817108	4018171080104990057	0	1	\N	22	PHI	Play Result	1	0	Stott doubled to right, Schwarber scored.
1401817108	4018171080304990057	1	2	\N	22	PHI	Play Result	2	0	Realmuto doubled to left, Sosa scored.
1401817108	4018171080306990057	2	2	\N	22	PHI	Play Result	4	0	Schwarber doubled to right, Realmuto scored and Turner scored.
1401817108	4018171080801990057	3	5	\N	30	TB	Play Result	4	1	DeLuca homered to left center (382 feet).
1401817108	4018171080901990057	4	5	\N	22	PHI	Play Result	5	1	Harper homered to right (366 feet).
1401817108	4018171080904990057	5	5	\N	22	PHI	Play Result	6	1	Marsh hit sacrifice fly to center, Stott scored.
1401817108	4018171080905990057	6	5	\N	22	PHI	Play Result	7	1	Sosa homered to right (351 feet).
1401817105	4018171050302990057	0	2	\N	14	TOR	Play Result	2	0	Valenzuela homered to center (409 feet), Schneider scored.
1401817105	4018171050404990057	1	3	\N	17	CIN	Play Result	2	1	Jorge singled to center, Cabrera scored.
1401817105	4018171050504990057	2	3	\N	14	TOR	Play Result	3	1	McAdoo hit sacrifice fly to right, Keys scored.
1401817105	4018171050505990057	3	3	\N	14	TOR	Play Result	4	1	Schneider grounded out to third, Bateman scored, Okamoto to third.
\.
COPY seed_game_players (game_id, team_id, category, display_order, player_id, player_name, player_short_name, position, bat_order, starter, stat_labels, stat_values, stat_totals) FROM stdin;
1401873113	28	defensive	0	3125248	Jeremy Reaves	J. Reaves	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	13|4|0|0|0|0|0	92|44|1|6|5|6|0
1401873113	28	defensive	1	4239694	Amik Robertson	A. Robertson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	9|7|0|1|0|0|0	\N
1401873113	28	defensive	2	4574689	Trey Amos	T. Amos	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	8|4|0|0|1|0|0	\N
1401873113	28	defensive	3	5081807	Sonny Styles	S. Styles	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	8|2|0|1|2|0|0	\N
1401873113	28	defensive	4	3127273	Frankie Luvu	F. Luvu	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|1|0|0|0|1|0	\N
1401873113	28	defensive	5	4361422	Odafe Oweh	O. Oweh	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|5|0|0|0|1|0	\N
1401873113	28	defensive	6	4426403	Nick Cross	N. Cross	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|4|0|2|0|1|0	\N
1401873113	28	defensive	7	4360378	Quan Martin	Q. Martin	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|0|0|0	\N
1401873113	28	defensive	8	3886601	Shy Tuttle	S. Tuttle	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|0|0|0|1|0|0	\N
1401873113	28	defensive	9	3929956	Tim Settle	T. Settle	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|3|0|0|1|0|0	\N
1401873113	28	defensive	10	4242205	K'Lavon Chaisson	K. Chaisson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|2|0|0|0|1|0	\N
1401873113	28	defensive	11	4363097	Percy Butler	P. Butler	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|2|0|0|0|0|0	\N
1401873113	28	defensive	12	2980080	Deatrich Wise Jr.	D. Wise Jr.	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873113	28	defensive	13	3930066	Van Jefferson	V. Jefferson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873113	28	defensive	14	4568617	Jordan Magee	J. Magee	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|0|0|0|0	\N
1401873113	28	defensive	15	4430560	Jer'Zhan Newton	J. Newton	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|1|1|0|2|0	\N
1401873113	28	defensive	16	4361088	Colson Yankoff	C. Yankoff	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|0|0|0|0|0	\N
1401873113	28	defensive	17	5081392	Joshua Josephs	J. Josephs	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|0|1|0|0|0	\N
1401873113	28	defensive	18	5081335	Drew Stevens	D. Stevens	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873113	28	defensive	19	3916922	Byron Cowart	B. Cowart	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|0|0	\N
1401873113	28	defensive	20	3928979	Dorance Armstrong	D. Armstrong	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|0|0	\N
1401873113	28	defensive	21	4429185	Austin Keys	A. Keys	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|0|0	\N
1401873113	28	fumbles	0	2576736	Lucas Patrick	L. Patrick	\N	\N	\N	FUM|LOST|REC	1|0|0	1|0|1
1401873113	28	fumbles	1	4426348	Jayden Daniels	J. Daniels	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401873113	28	interceptions	0	5081807	Sonny Styles	S. Styles	\N	\N	\N	INT|YDS|TD	1|33|0	1|33|0
1401873113	28	kickReturns	0	4697815	Rachaad White	R. White	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|71|23.7|33|0	4|95|23.8|33|0
1401873113	28	kickReturns	1	3068267	Austin Ekeler	A. Ekeler	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|24|24.0|24|0	\N
1401873113	28	kicking	0	5081335	Drew Stevens	D. Stevens	\N	\N	\N	FG|PCT|LONG|XP|PTS	3/3|100.0|35|1/2|10	3/3|100.0|35|1/2|10
1401873113	28	passing	0	4426348	Jayden Daniels	J. Daniels	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	12/17|79|4.6|1|0|3-14|78.7|99.9	12/17|65|4.6|1|0|3-14|--|99.9
1401873113	28	punting	0	16166	Tress Way	T. Way	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	4|197|49.3|0|0|55	4|197|49.3|0|0|55
1401873113	28	receiving	0	2976212	Stefon Diggs	S. Diggs	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	4|48|12.0|0|24|5	12|79|6.6|1|24|17
1401873113	28	receiving	1	4360635	Chig Okonkwo	C. Okonkwo	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|12|4.0|0|6|6	\N
1401873113	28	receiving	2	4048228	John Bates	J. Bates	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|5|5.0|1|5|1	\N
1401873113	28	receiving	3	3930066	Van Jefferson	V. Jefferson	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|4|4.0|0|4|1	\N
1401873113	28	receiving	4	4575131	Jacory Croskey-Merritt	J. Croskey-Merritt	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|4|4.0|0|4|1	\N
1401873113	28	receiving	5	4697815	Rachaad White	R. White	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|4|4.0|0|4|1	\N
1401873113	28	receiving	6	3068267	Austin Ekeler	A. Ekeler	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|2|2.0|0|2|1	\N
1401873113	28	receiving	7	4567156	Treylon Burks	T. Burks	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	0|0|0.0|0|0|1	\N
1401873113	28	rushing	0	4575131	Jacory Croskey-Merritt	J. Croskey-Merritt	\N	\N	\N	CAR|YDS|AVG|TD|LONG	17|130|7.6|0|56	36|252|7.0|1|56
1401873113	28	rushing	1	4426348	Jayden Daniels	J. Daniels	\N	\N	\N	CAR|YDS|AVG|TD|LONG	9|75|8.3|0|29	\N
1401873113	28	rushing	2	3068267	Austin Ekeler	A. Ekeler	\N	\N	\N	CAR|YDS|AVG|TD|LONG	5|26|5.2|1|12	\N
1401873113	28	rushing	3	4697815	Rachaad White	R. White	\N	\N	\N	CAR|YDS|AVG|TD|LONG	5|21|4.2|0|9	\N
1401873113	34	defensive	0	4243956	Reed Blankenship	R. Blankenship	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	10|7|0|1|0|0|0	69|36|3|3|4|4|0
1401873113	34	defensive	1	4426350	Henry To'oTo'o	H. To'oTo'o	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	10|6|0.5|0|0|1|0	\N
1401873113	34	defensive	2	4426434	Derek Stingley Jr.	D. Stingley Jr.	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|5|0|0|1|0|0	\N
1401873113	34	defensive	3	4602699	Kamari Lassiter	K. Lassiter	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|5|0|0|1|0|0	\N
1401873113	34	defensive	4	4837286	Wade Woodaz	W. Woodaz	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|4|0|0|0|0|0	\N
1401873113	34	defensive	5	4431517	Calen Bullock	C. Bullock	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|2|0|0|0|0|0	\N
1401873113	34	defensive	6	4241223	Jalen Pitre	J. Pitre	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|1|0.5|0|1|1|0	\N
1401873113	34	defensive	7	4685724	Will Anderson Jr.	W. Anderson Jr.	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873113	34	defensive	8	4870893	Kayden McDonald	K. McDonald	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873113	34	defensive	9	4361366	Tommy Togiai	T. Togiai	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|0|0|0|0|0|0	\N
1401873113	34	defensive	10	2976560	Danielle Hunter	D. Hunter	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|1|1|1|1|0	\N
1401873113	34	defensive	11	4046716	Naquan Jones	N. Jones	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|1|1|0|1|0	\N
1401873113	34	defensive	12	4244300	Dominique Robinson	D. Robinson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|0|0|0|0|0|0	\N
1401873113	34	defensive	13	4426496	Cade Stover	C. Stover	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|0|0|0|0|0|0	\N
1401873113	34	defensive	14	4685518	Kamari Ramsey	K. Ramsey	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|0|0|0|0|0|0	\N
1401873113	34	defensive	15	4432577	C.J. Stroud	C. Stroud	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873113	34	defensive	16	4594277	Jaylin Smith	J. Smith	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873113	34	kickReturns	0	4372716	Nikko Remigio	N. Remigio	\N	\N	\N	NO|YDS|AVG|LONG|TD	5|149|29.8|48|0	6|168|28.0|48|0
1401873113	34	kickReturns	1	3134448	Tremon Smith	T. Smith	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|19|19.0|19|0	\N
1401873113	34	kicking	0	2971573	Ka'imi Fairbairn	K. Fairbairn	\N	\N	\N	FG|PCT|LONG|XP|PTS	4/4|100.0|55|1/1|13	4/4|100.0|55|1/1|13
1401873113	34	passing	0	4432577	C.J. Stroud	C. Stroud	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	32/50|254|5.1|1|1|1-11|70.6|74.9	33/51|253|5.2|1|1|1-11|--|75.9
1401873113	34	passing	1	4570033	Kai Kroeger	K. Kroeger	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	1/1|10|10.0|0|0|0-0|--|108.3	\N
1401873113	34	puntReturns	0	4372716	Nikko Remigio	N. Remigio	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|35|11.7|15|0	3|35|11.7|15|0
1401873113	34	punting	0	4570033	Kai Kroeger	K. Kroeger	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	3|130|43.3|0|3|51	3|130|43.3|0|3|51
1401873113	34	receiving	0	4258173	Nico Collins	N. Collins	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	7|83|11.9|0|38|9	33|264|8.0|1|38|49
1401873113	34	receiving	1	4686422	Xavier Hutchinson	X. Hutchinson	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	6|47|7.8|1|27|10	\N
1401873113	34	receiving	2	4432708	Marvin Harrison Jr.	M. Harrison Jr.	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	5|38|7.6|0|13|8	\N
1401873113	34	receiving	3	3117256	Dalton Schultz	D. Schultz	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|31|10.3|0|15|7	\N
1401873113	34	receiving	4	4366031	Tank Dell	T. Dell	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|30|10.0|0|24|3	\N
1401873113	34	receiving	5	4429059	Woody Marks	W. Marks	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|15|5.0|0|10|5	\N
1401873113	34	receiving	6	3134448	Tremon Smith	T. Smith	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|10|10.0|0|10|1	\N
1401873113	34	receiving	7	4429939	Jawhar Jordan	J. Jordan	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|7|2.3|0|7|3	\N
1401873113	34	receiving	8	4695705	Marlin Klein	M. Klein	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	2|3|1.5|0|2|3	\N
1401873113	34	rushing	0	4429059	Woody Marks	W. Marks	\N	\N	\N	CAR|YDS|AVG|TD|LONG	13|40|3.1|0|9	27|80|3.0|0|9
1401873113	34	rushing	1	4429939	Jawhar Jordan	J. Jordan	\N	\N	\N	CAR|YDS|AVG|TD|LONG	12|29|2.4|0|5	\N
1401873113	34	rushing	2	4432577	C.J. Stroud	C. Stroud	\N	\N	\N	CAR|YDS|AVG|TD|LONG	2|11|5.5|0|8	\N
1401873128	23	defensive	0	4361652	Payton Wilson	P. Wilson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	11|5|0|0|0|0|0	60|39|3|7|8|5|0
1401873128	23	defensive	1	4242207	Patrick Queen	P. Queen	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	9|5|0|0|1|0|0	\N
1401873128	23	defensive	2	4570044	Jaquan Brisker	J. Brisker	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|4|0|1|1|0|0	\N
1401873128	23	defensive	3	3045373	Jalen Ramsey	J. Ramsey	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|5|0|1|0|0|0	\N
1401873128	23	defensive	4	3873935	Jamel Dean	J. Dean	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|4|0|0|2|0|0	\N
1401873128	23	defensive	5	3045282	T.J. Watt	T. Watt	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|4|3|3|1|4|0	\N
1401873128	23	defensive	6	4820584	Robert Spears-Jennings	R. Spears-Jennings	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|0|0|0	\N
1401873128	23	defensive	7	13977	Cameron Heyward	C. Heyward	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|1|1|0|0	\N
1401873128	23	defensive	8	4037333	Alex Highsmith	A. Highsmith	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|1|0|0|0	\N
1401873128	23	defensive	9	4431533	Gabriel Rubio	G. Rubio	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|0|0|0|0|0|0	\N
1401873128	23	defensive	10	4363034	Asante Samuel Jr.	A. Samuel Jr.	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|1|0|0	\N
1401873128	23	defensive	11	4428119	Lew Nichols	L. Nichols	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	23	defensive	12	4428909	Jacoby Windmon	J. Windmon	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	23	defensive	13	4567979	Brandin Echols	B. Echols	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	23	defensive	14	4685327	Daylen Everette	D. Everette	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	23	defensive	15	4692628	Doneiko Slaughter	D. Slaughter	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	23	defensive	16	4426694	Keeanu Benton	K. Benton	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|1|0	\N
1401873128	23	defensive	17	4430947	Yahya Black	Y. Black	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|1|0|0	\N
1401873128	23	fumbles	0	4038815	Rico Dowdle	R. Dowdle	\N	\N	\N	FUM|LOST|REC	1|1|0	3|2|1
1401873128	23	fumbles	1	4694237	Max Hurleman	M. Hurleman	\N	\N	\N	FUM|LOST|REC	1|1|0	\N
1401873128	23	fumbles	2	3116407	Mason Rudolph	M. Rudolph	\N	\N	\N	FUM|LOST|REC	1|0|0	\N
1401873128	23	fumbles	3	4569987	Jaylen Warren	J. Warren	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401873128	23	interceptions	0	4570044	Jaquan Brisker	J. Brisker	\N	\N	\N	INT|YDS|TD	1|8|0	1|8|0
1401873128	23	kickReturns	0	4694237	Max Hurleman	M. Hurleman	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|79|26.3|30|0	4|104|26.0|30|0
1401873128	23	kickReturns	1	4428119	Lew Nichols	L. Nichols	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|25|25.0|25|0	\N
1401873128	23	kicking	0	3123052	Michael Badgley	M. Badgley	\N	\N	\N	FG|PCT|LONG|XP|PTS	2/2|100.0|37|1/1|7	2/2|100.0|37|1/1|7
1401873128	23	passing	0	3116407	Mason Rudolph	M. Rudolph	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	26/43|209|4.9|0|0|1-9|37.0|72.7	26/43|200|4.9|0|0|1-9|--|72.7
1401873128	23	puntReturns	0	4694237	Max Hurleman	M. Hurleman	\N	\N	\N	NO|YDS|AVG|LONG|TD	5|49|9.8|27|0	5|49|9.8|27|0
1401873128	23	punting	0	3051397	Cameron Johnston	C. Johnston	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	8|374|46.8|1|3|57	8|374|46.8|1|3|57
1401873128	23	receiving	0	4047650	DK Metcalf	D. Metcalf	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	6|67|11.2|0|18|7	26|209|8.0|0|18|37
1401873128	23	receiving	1	4685261	Germie Bernard	G. Bernard	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	6|46|7.7|0|13|9	\N
1401873128	23	receiving	2	4361411	Pat Freiermuth	P. Freiermuth	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	5|42|8.4|0|16|5	\N
1401873128	23	receiving	3	4038815	Rico Dowdle	R. Dowdle	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|20|6.7|0|11|4	\N
1401873128	23	receiving	4	4694237	Max Hurleman	M. Hurleman	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|11|11.0|0|11|2	\N
1401873128	23	receiving	5	4430802	Darnell Washington	D. Washington	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|10|10.0|0|10|2	\N
1401873128	23	receiving	6	4569987	Jaylen Warren	J. Warren	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	2|10|5.0|0|13|2	\N
1401873128	23	receiving	7	2975674	Robert Tonyan	R. Tonyan	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|4|4.0|0|4|1	\N
1401873128	23	receiving	8	4431492	Roman Wilson	R. Wilson	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	0|0|0.0|0|0|2	\N
1401873128	23	receiving	9	4035687	Michael Pittman Jr.	M. Pittman Jr.	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|-1|-1.0|0|-1|3	\N
1401873128	23	rushing	0	4038815	Rico Dowdle	R. Dowdle	\N	\N	\N	CAR|YDS|AVG|TD|LONG	12|38|3.2|0|8	34|78|2.3|1|9
1401873128	23	rushing	1	3116407	Mason Rudolph	M. Rudolph	\N	\N	\N	CAR|YDS|AVG|TD|LONG	6|19|3.2|1|9	\N
1401873128	23	rushing	2	4569987	Jaylen Warren	J. Warren	\N	\N	\N	CAR|YDS|AVG|TD|LONG	13|19|1.5|0|8	\N
1401873128	23	rushing	3	4361411	Pat Freiermuth	P. Freiermuth	\N	\N	\N	CAR|YDS|AVG|TD|LONG	3|2|0.7|0|1	\N
1401873128	33	defensive	0	3126356	Marlon Humphrey	M. Humphrey	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	9|5|0|0|1|0|0	95|46|1|8|3|9|0
1401873128	33	defensive	1	3915189	Roquan Smith	R. Smith	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	9|2|0|0|0|0|0	\N
1401873128	33	defensive	2	4575517	Kyle Hamilton	K. Hamilton	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|4|0|1|0|0|0	\N
1401873128	33	defensive	3	4430831	Trenton Simpson	T. Simpson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|3|0|0|0|2|0	\N
1401873128	33	defensive	4	4685530	Malaki Starks	M. Starks	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|3|0|1|0|0|0	\N
1401873128	33	defensive	5	4908867	Ethan Burke	E. Burke	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|3|0.5|0|0|2|0	\N
1401873128	33	defensive	6	3858276	Jaylinn Hawkins	J. Hawkins	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|2|0|0|0|0|0	\N
1401873128	33	defensive	7	4575483	T.J. Tampa	T. Tampa	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|3|0|1|2|0|0	\N
1401873128	33	defensive	8	4035245	Nnamdi Madubuike	N. Madubuike	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|2|0|1|0|1|0	\N
1401873128	33	defensive	9	4878287	Keondre Jackson	K. Jackson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|3|0|0|0|0|0	\N
1401873128	33	defensive	10	4702918	Chandler Rivers	C. Rivers	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|1|0|1|0|0|0	\N
1401873128	33	defensive	11	4839501	Zion Young	Z. Young	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|1|0.5|1|0|2|0	\N
1401873128	33	defensive	12	11284	Calais Campbell	C. Campbell	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|2|0|0|0|1|0	\N
1401873128	33	defensive	13	3915837	Broderick Washington Jr.	B. Washington Jr.	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|2|0|0|0|0|0	\N
1401873128	33	defensive	14	4362139	Travis Jones	T. Jones	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873128	33	defensive	15	4565350	Jay Higgins IV	J. Higgins IV	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873128	33	defensive	16	3052101	Chidobe Awuzie	C. Awuzie	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|0|0|0|0	\N
1401873128	33	defensive	17	4698244	Teddye Buchanan	T. Buchanan	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|1|0|0|0	\N
1401873128	33	defensive	18	4426372	Adisa Isaac	A. Isaac	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	33	defensive	19	4432260	Matt Hibner	M. Hibner	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	33	defensive	20	4683188	Mike Green	M. Green	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|1|0|1|0	\N
1401873128	33	defensive	21	5211114	David Olajiga	D. Olajiga	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873128	33	defensive	22	4433904	Kaimon Rucker	K. Rucker	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|0|0	\N
1401873128	33	fumbles	0	2578570	Jacoby Brissett	J. Brissett	\N	\N	\N	FUM|LOST|REC	1|0|0	1|0|3
1401873128	33	fumbles	1	4038441	Justice Hill	J. Hill	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401873128	33	fumbles	2	4876132	Josh Cuevas	J. Cuevas	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401873128	33	fumbles	3	4685530	Malaki Starks	M. Starks	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401873128	33	kickReturns	0	4039050	Devin Duvernay	D. Duvernay	\N	\N	\N	NO|YDS|AVG|LONG|TD	2|48|24.0|26|0	2|48|24.0|26|0
1401873128	33	kicking	0	4697745	Tyler Loop	T. Loop	\N	\N	\N	FG|PCT|LONG|XP|PTS	2/2|100.0|49|1/1|7	2/2|100.0|49|1/1|7
1401873128	33	passing	0	2578570	Jacoby Brissett	J. Brissett	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	23/37|181|4.9|0|1|3-18|13.3|63.0	23/37|163|4.9|0|1|3-18|--|63.0
1401873128	33	puntReturns	0	4039050	Devin Duvernay	D. Duvernay	\N	\N	\N	NO|YDS|AVG|LONG|TD	2|25|12.5|13|0	2|25|12.5|13|0
1401873128	33	punting	0	5084956	Ryan Eckley	R. Eckley	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	10|465|46.5|1|1|62	10|465|46.5|1|1|62
1401873128	33	receiving	0	4870847	Ja'Kobi Lane	J. Lane	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	4|63|15.8|0|23|7	23|181|7.9|0|23|36
1401873128	33	receiving	1	4429615	Zay Flowers	Z. Flowers	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	6|44|7.3|0|15|10	\N
1401873128	33	receiving	2	4038441	Justice Hill	J. Hill	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	6|39|6.5|0|12|7	\N
1401873128	33	receiving	3	3116365	Mark Andrews	M. Andrews	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|23|7.7|0|12|4	\N
1401873128	33	receiving	4	4432260	Matt Hibner	M. Hibner	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|8|8.0|0|8|2	\N
1401873128	33	receiving	5	3043078	Derrick Henry	D. Henry	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|4|1.3|0|3|4	\N
1401873128	33	receiving	6	4360939	Rashod Bateman	R. Bateman	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	0|0|0.0|0|0|2	\N
1401873128	33	rushing	0	3043078	Derrick Henry	D. Henry	\N	\N	\N	CAR|YDS|AVG|TD|LONG	10|40|4.0|1|12	22|72|3.3|1|21
1401873128	33	rushing	1	4038441	Justice Hill	J. Hill	\N	\N	\N	CAR|YDS|AVG|TD|LONG	7|31|4.4|0|21	\N
1401873128	33	rushing	2	2578570	Jacoby Brissett	J. Brissett	\N	\N	\N	CAR|YDS|AVG|TD|LONG	5|1|0.2|0|2	\N
1401873137	7	defensive	0	4039064	Malcolm Roach	M. Roach	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|4|1|1|0|1|0	74|44|5|6|3|7|0
1401873137	7	defensive	1	3919548	Justin Strnad	J. Strnad	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|3|0|1|0|0|0	\N
1401873137	7	defensive	2	5216101	Dondrea Tillman	D. Tillman	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|5|2|1|0|3|0	\N
1401873137	7	defensive	3	4692048	Que Robinson	Q. Robinson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|5|0|0|0|0|0	\N
1401873137	7	defensive	4	4372012	Pat Surtain II	P. Surtain II	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|4|0|0|1|0|0	\N
1401873137	7	defensive	5	2612151	Alex Singleton	A. Singleton	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|2|0|1|0|0|0	\N
1401873137	7	defensive	6	4360853	Talanoa Hufanga	T. Hufanga	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|3|0|0|1|0|0	\N
1401873137	7	defensive	7	4039059	Brandon Jones	B. Jones	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|0|0|0	\N
1401873137	7	defensive	8	4382401	Riley Moss	R. Moss	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|1|0|0	\N
1401873137	7	defensive	9	4693373	Jordan Turner	J. Turner	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|0|0|0	\N
1401873137	7	defensive	10	4037559	Devon Key	D. Key	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|1|0|0|0|0|0	\N
1401873137	7	defensive	11	4360259	Nik Bonitto	N. Bonitto	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|1|1|0|1|0	\N
1401873137	7	defensive	12	4567462	Ja'Quan McMillian	J. McMillian	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|1|0|0|0|0|0	\N
1401873137	7	defensive	13	3915282	Zach Allen	Z. Allen	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|0|0|0|0|0|0	\N
1401873137	7	defensive	14	4428503	JL Skinner	J. Skinner	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|0|0|0|0	\N
1401873137	7	defensive	15	3894915	D.J. Jones	D. Jones	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|1|1|0|1|0	\N
1401873137	7	defensive	16	4066109	Eyioma Uwazurike	E. Uwazurike	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	7	defensive	17	4257240	Tycen Anderson	T. Anderson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	7	defensive	18	4261090	Jordan Jackson	J. Jackson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|1|0	\N
1401873137	7	defensive	19	4372016	Jaylen Waddle	J. Waddle	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	7	defensive	20	4430925	Jahdae Barron	J. Barron	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	7	defensive	21	4568490	RJ Harvey	R. Harvey	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	7	interceptions	0	4382401	Riley Moss	R. Moss	\N	\N	\N	INT|YDS|TD	1|7|0	1|7|0
1401873137	7	kickReturns	0	4686472	Marvin Mims Jr.	M. Mims Jr.	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|73|24.3|32|0	6|139|23.2|32|0
1401873137	7	kickReturns	1	4362748	Tyler Badie	T. Badie	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|66|22.0|24|0	\N
1401873137	7	kicking	0	2985659	Wil Lutz	W. Lutz	\N	\N	\N	FG|PCT|LONG|XP|PTS	1/1|100.0|55|4/4|7	1/1|100.0|55|4/4|7
1401873137	7	passing	0	4426338	Bo Nix	B. Nix	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	30/42|326|7.8|3|2|0-0|71.1|97.9	30/42|326|7.8|3|2|0-0|--|97.9
1401873137	7	puntReturns	0	4686472	Marvin Mims Jr.	M. Mims Jr.	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|21|7.0|11|0	3|21|7.0|11|0
1401873137	7	punting	0	4589212	Jeremy Crawshaw	J. Crawshaw	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	2|115|57.5|0|0|60	2|115|57.5|0|0|60
1401873137	7	receiving	0	4600981	Pat Bryant	P. Bryant	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	7|84|12.0|1|24|9	30|326|10.9|3|32|39
1401873137	7	receiving	1	3911853	Adam Trautman	A. Trautman	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|53|17.7|0|32|3	\N
1401873137	7	receiving	2	4431280	Troy Franklin	T. Franklin	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	4|46|11.5|1|17|5	\N
1401873137	7	receiving	3	4568490	RJ Harvey	R. Harvey	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	6|39|6.5|0|15|6	\N
1401873137	7	receiving	4	4702555	Jonah Coleman	J. Coleman	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	4|34|8.5|0|13|4	\N
1401873137	7	receiving	5	3051876	Evan Engram	E. Engram	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	2|30|15.0|0|20|3	\N
1401873137	7	receiving	6	3128429	Courtland Sutton	C. Sutton	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	1|26|26.0|0|26|1	\N
1401873137	7	receiving	7	4372016	Jaylen Waddle	J. Waddle	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	3|14|4.7|1|7|8	\N
1401873137	7	rushing	0	4702555	Jonah Coleman	J. Coleman	\N	\N	\N	CAR|YDS|AVG|TD|LONG	10|48|4.8|1|23	21|72|3.4|1|23
1401873137	7	rushing	1	4568490	RJ Harvey	R. Harvey	\N	\N	\N	CAR|YDS|AVG|TD|LONG	6|18|3.0|0|9	\N
1401873137	7	rushing	2	3929914	Adam Prentice	A. Prentice	\N	\N	\N	CAR|YDS|AVG|TD|LONG	1|6|6.0|0|6	\N
1401873137	7	rushing	3	4426338	Bo Nix	B. Nix	\N	\N	\N	CAR|YDS|AVG|TD|LONG	4|0|0.0|0|2	\N
1401873137	13	defensive	0	4426340	Nakobe Dean	N. Dean	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	9|5|0|1|0|0|0	66|42|0|3|3|2|0
1401873137	13	defensive	1	4379416	Quay Walker	Q. Walker	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	7|4|0|1|0|0|0	\N
1401873137	13	defensive	2	3121003	Taron Johnson	T. Johnson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	6|4|0|0|0|0|0	\N
1401873137	13	defensive	3	5157289	Jermod McCoy	J. McCoy	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|4|0|0|2|0|0	\N
1401873137	13	defensive	4	3916655	Maxx Crosby	M. Crosby	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	5|3|0|0|0|2|0	\N
1401873137	13	defensive	5	4250393	Tristin McCollum	T. McCollum	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|3|0|0|1|0|0	\N
1401873137	13	defensive	6	4429109	Tonka Hemingway	T. Hemingway	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|0|0|0	\N
1401873137	13	defensive	7	4429560	Tommy Eichenberg	T. Eichenberg	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	4|2|0|0|0|0|0	\N
1401873137	13	defensive	8	4697757	Treydan Stukes	T. Stukes	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	3|2|0|0|0|0|0	\N
1401873137	13	defensive	9	2972342	Adam Butler	A. Butler	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|0|0|0|0	\N
1401873137	13	defensive	10	4239719	Malcolm Koonce	M. Koonce	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|1|0|0|0	\N
1401873137	13	defensive	11	4685126	Cody Lindenberg	C. Lindenberg	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|0|0|0|0	\N
1401873137	13	defensive	12	4917354	Hezekiah Masses	H. Masses	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|2|0|0|0|0|0	\N
1401873137	13	defensive	13	4259561	Eric Stokes	E. Stokes	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|0|0|0|0|0	\N
1401873137	13	defensive	14	4401805	Dareke Young	D. Young	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|1|0|0|0|0|0	\N
1401873137	13	defensive	15	4258194	Kwity Paye	K. Paye	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	2|0|0|0|0|0|0	\N
1401873137	13	defensive	16	3045172	Folorunso Fatukasi	F. Fatukasi	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	13	defensive	17	4043169	Jeremy Chinn	J. Chinn	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	13	defensive	18	4260703	Segun Olubi	S. Olubi	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|1|0|0|0|0|0	\N
1401873137	13	defensive	19	4034530	Chris Williams	C. Williams	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|0|0	\N
1401873137	13	defensive	20	4241961	Connor Heyward	C. Heyward	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HTS|TD	1|0|0|0|0|0|0	\N
1401873137	13	fumbles	0	4890973	Ashton Jeanty	A. Jeanty	\N	\N	\N	FUM|LOST|REC	1|0|1	1|0|1
1401873137	13	interceptions	0	5157289	Jermod McCoy	J. McCoy	\N	\N	\N	INT|YDS|TD	2|21|0	2|21|0
1401873137	13	kickReturns	0	4366963	Dylan Laube	D. Laube	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|73|24.3|24|0	6|123|20.5|24|0
1401873137	13	kickReturns	1	4374187	Deven Thompkins	D. Thompkins	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|50|16.7|23|0	\N
1401873137	13	kicking	0	4249087	Matt Gay	M. Gay	\N	\N	\N	FG|PCT|LONG|XP|PTS	3/3|100.0|53|3/3|12	3/3|100.0|53|3/3|12
1401873137	13	passing	0	4837248	Fernando Mendoza	F. Mendoza	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|SACKS|QBR|RTG	17/24|224|9.3|2|1|5-20|77.0|110.4	17/24|204|9.3|2|1|5-20|--|110.4
1401873137	13	puntReturns	0	4374187	Deven Thompkins	D. Thompkins	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|11|11.0|11|0	1|11|11.0|11|0
1401873137	13	punting	0	3686689	AJ Cole	A. Cole	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	4|217|54.3|1|1|70	4|217|54.3|1|1|70
1401873137	13	receiving	0	4432665	Brock Bowers	B. Bowers	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	9|110|12.2|0|51|10	17|224|13.2|2|51|22
1401873137	13	receiving	1	4890973	Ashton Jeanty	A. Jeanty	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	4|86|21.5|1|31|5	\N
1401873137	13	receiving	2	4429086	Michael Mayer	M. Mayer	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	2|18|9.0|0|10|5	\N
1401873137	13	receiving	3	4428718	Tre Tucker	T. Tucker	\N	\N	\N	REC|YDS|AVG|TD|LONG|TGTS	2|10|5.0|1|8|2	\N
1401873137	13	rushing	0	4837248	Fernando Mendoza	F. Mendoza	\N	\N	\N	CAR|YDS|AVG|TD|LONG	4|70|17.5|1|56	31|178|5.7|1|56
1401873137	13	rushing	1	4686658	Mike Washington Jr.	M. Washington Jr.	\N	\N	\N	CAR|YDS|AVG|TD|LONG	12|64|5.3|0|28	\N
1401873137	13	rushing	2	4890973	Ashton Jeanty	A. Jeanty	\N	\N	\N	CAR|YDS|AVG|TD|LONG	14|39|2.8|0|10	\N
1401873137	13	rushing	3	4428718	Tre Tucker	T. Tucker	\N	\N	\N	CAR|YDS|AVG|TD|LONG	1|5|5.0|0|5	\N
1401856866	252	defensive	0	4954453	Cade Uluave	C. Uluave	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	10|8|0|1|0|1|0	61|47|1|5|0|6|0
1401856866	252	defensive	1	4870235	Jake Clifton	J. Clifton	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	5|5|0|2|0|2|0	\N
1401856866	252	defensive	2	5296270	Cannon DeVries	C. DeVries	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	5|5|0|0|0|0|0	\N
1401856866	252	defensive	3	5147386	Tommy Prassas	T. Prassas	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	5|3|0|0|0|0|0	\N
1401856866	252	defensive	4	5093757	Anisi Purcell	A. Purcell	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	4|4|0|0|0|0|0	\N
1401856866	252	defensive	5	5083105	Jayven Williams	J. Williams	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	4|2|0|0|0|1|0	\N
1401856866	252	defensive	6	5219651	Viliami Po'uha	V. Po'uha	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|3|1|2|0|0|0	\N
1401856866	252	defensive	7	5092203	Bodie Schoonover	B. Schoonover	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|3|0|0|0|0|0	\N
1401856866	252	defensive	8	5078822	Miles Hall	M. Hall	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|2|0|0|0|0|0	\N
1401856866	252	defensive	9	5150613	Ace Kaufusi	A. Kaufusi	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|0|0	\N
1401856866	252	defensive	10	5186445	Matthias Leach	M. Leach	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|0|0	\N
1401856866	252	defensive	11	5147239	Faletau Satuala	F. Satuala	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|0|0|0|0	\N
1401856866	252	defensive	12	5167712	Nusi Taumoepeau	N. Taumoepeau	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|0|0|1|0	\N
1401856866	252	defensive	13	4870593	Tausili Akana	T. Akana	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|0|0|0|0|1|0	\N
1401856866	252	defensive	14	5150619	Raider Damuni	R. Damuni	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|0|0|0|0|0|0	\N
1401856866	252	defensive	15	5147161	Therrian Alexander III	T. Alexander III	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	252	defensive	16	5150620	Maika Kaufusi	M. Kaufusi	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	252	defensive	17	5261392	Hunter Clegg	H. Clegg	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	252	defensive	18	5271214	Braxton Lindsey	B. Lindsey	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	252	defensive	19	5296274	Joseph Douglas	J. Douglas	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	252	defensive	20	5296275	Logan Payne	L. Payne	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	252	defensive	21	5215372	Kendal Wall	K. Wall	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0|0|0|0	\N
1401856866	252	fumbles	0	5141367	Bear Bachmeier	B. Bachmeier	\N	\N	\N	FUM|LOST|REC	1|1|0	2|2|0
1401856866	252	fumbles	1	5279329	Legend Glasker	L. Glasker	\N	\N	\N	FUM|LOST|REC	1|1|0	\N
1401856866	252	interceptions	0	4870593	Tausili Akana	T. Akana	\N	\N	\N	INT|YDS|TD	1|3|0	2|3|0
1401856866	252	interceptions	1	5150619	Raider Damuni	R. Damuni	\N	\N	\N	INT|YDS|TD	1|0|0	\N
1401856866	252	kickReturns	0	5219659	Noah Moeaki	N. Moeaki	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|18|18.0|18|0	2|28|14.0|18|0
1401856866	252	kickReturns	1	5296270	Cannon DeVries	C. DeVries	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|10|10.0|10|0	\N
1401856866	252	kicking	0	5150638	Matthias Dunn	M. Dunn	\N	\N	\N	FG|PCT|LONG|XP|PTS	3/4|75.0|52|2/2|11	3/4|75.0|52|2/2|11
1401856866	252	passing	0	5141367	Bear Bachmeier	B. Bachmeier	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	15/26|173|6.7|0|0|56.1	15/26|173|6.7|0|0|--
1401856866	252	punting	0	5296273	Fuller Shurtz	F. Shurtz	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	2|87|43.5|0|0|49	2|87|43.5|0|0|49
1401856866	252	receiving	0	5221043	Walker Lyons	W. Lyons	\N	\N	\N	REC|YDS|AVG|TD|LONG	3|59|19.7|0|41	15|173|11.5|0|41
1401856866	252	receiving	1	4870876	Kyler Kasper	K. Kasper	\N	\N	\N	REC|YDS|AVG|TD|LONG	3|41|13.7|0|23	\N
1401856866	252	receiving	2	5160955	Jojo Phillips	J. Phillips	\N	\N	\N	REC|YDS|AVG|TD|LONG	2|36|18.0|0|19	\N
1401856866	252	receiving	3	5279329	Legend Glasker	L. Glasker	\N	\N	\N	REC|YDS|AVG|TD|LONG	5|29|5.8|0|11	\N
1401856866	252	receiving	4	5092200	Preston Rex	P. Rex	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|6|6.0|0|6	\N
1401856866	252	receiving	5	4918126	LJ Martin	L. Martin	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|2|2.0|0|2	\N
1401856866	252	rushing	0	4918126	LJ Martin	L. Martin	\N	\N	\N	CAR|YDS|AVG|TD|LONG	25|127|5.1|1|23	47|208|4.4|3|23
1401856866	252	rushing	1	5141367	Bear Bachmeier	B. Bachmeier	\N	\N	\N	CAR|YDS|AVG|TD|LONG	18|59|3.3|2|21	\N
1401856866	252	rushing	2	5092200	Preston Rex	P. Rex	\N	\N	\N	CAR|YDS|AVG|TD|LONG	4|22|5.5|0|12	\N
1401856866	2305	defensive	0	5223986	Leroy Harris III	L. Harris III	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	9|7|1|2|1|0|0	70|48|3|6|2|2|0
1401856866	2305	defensive	1	4870279	Corey Gordon	C. Gordon	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	9|5|0|0|0|0|0	\N
1401856866	2305	defensive	2	5084890	Blake Herold	B. Herold	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	7|6|0|0|0|1|0	\N
1401856866	2305	defensive	3	5223133	David Santiago	D. Santiago	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	7|4|1|2|0|0|0	\N
1401856866	2305	defensive	4	5082001	Trey Lathan	T. Lathan	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	7|4|0|0.5|0|0|0	\N
1401856866	2305	defensive	5	5110531	Austin Alexander	A. Alexander	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|2|0|0|0|0|0	\N
1401856866	2305	defensive	6	5083396	Syeed Gibbs	S. Gibbs	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|1|0|0|1|0|0	\N
1401856866	2305	defensive	7	5148413	Elijah Cannon	E. Cannon	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|1|1|0|0|0	\N
1401856866	2305	defensive	8	5075623	Taylor Davis	T. Davis	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|1|0	\N
1401856866	2305	defensive	9	5085746	Marcus Calvin	M. Calvin	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|0|0	\N
1401856866	2305	defensive	10	5147201	Jalen Todd	J. Todd	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|0|0	\N
1401856866	2305	defensive	11	5384621	Trey Brown	T. Brown	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|0|0	\N
1401856866	2305	defensive	12	4837267	Bam Crouch	B. Crouch	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|0|0|0|0	\N
1401856866	2305	defensive	13	4916954	Jibreel Al-Amin	J. Al-Amin	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|0|0|0|0	\N
1401856866	2305	defensive	14	5120485	Quincy Davis	Q. Davis	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|0|0|0|0	\N
1401856866	2305	defensive	15	5152261	Clifton Thompson	C. Thompson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|0|0|0|0|0|0	\N
1401856866	2305	defensive	16	4921452	Eamon Smalls	E. Smalls	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	2305	defensive	17	5109813	Alex Bray	A. Bray	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	2305	defensive	18	5141579	Kevin Oatis	K. Oatis	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	2305	defensive	19	5150133	Christian Pritchett	C. Pritchett	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	2305	defensive	20	5151071	Isreal Moses V	I. Moses V	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	2305	defensive	21	5219497	Leyton Cure	L. Cure	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401856866	2305	defensive	22	5079346	Dakyus Brinkley	D. Brinkley	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0.5|0|0|0	\N
1401856866	2305	fumbles	0	5082001	Trey Lathan	T. Lathan	\N	\N	\N	FUM|LOST|REC	0|0|1	0|0|2
1401856866	2305	fumbles	1	5384621	Trey Brown	T. Brown	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401856866	2305	kickReturns	0	5151868	Bryson Hayes	B. Hayes	\N	\N	\N	NO|YDS|AVG|LONG|TD	3|59|19.7|22|0	3|59|19.7|22|0
1401856866	2305	kicking	0	5157627	Martin Connington	M. Connington	\N	\N	\N	FG|PCT|LONG|XP|PTS	3/3|100.0|28|2/2|11	3/3|100.0|28|2/2|11
1401856866	2305	passing	0	5079604	Isaiah Marshall	I. Marshall	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	20/28|186|6.6|2|2|78.9	21/29|205|7.1|2|2|--
1401856866	2305	passing	1	5216559	Tate Nagy	T. Nagy	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	1/1|19|19.0|0|0|--	\N
1401856866	2305	puntReturns	0	4924150	Keaton Kubecka	K. Kubecka	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|7|7.0|7|0	1|7|7.0|7|0
1401856866	2305	punting	0	5331884	Matthew Gill	M. Gill	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	3|136|45.3|1|2|55	3|136|45.3|1|2|55
1401856866	2305	receiving	0	4924150	Keaton Kubecka	K. Kubecka	\N	\N	\N	REC|YDS|AVG|TD|LONG	6|73|12.2|0|34	21|205|9.8|2|34
1401856866	2305	receiving	1	4869603	Cam Pickett	C. Pickett	\N	\N	\N	REC|YDS|AVG|TD|LONG	7|67|9.6|1|24	\N
1401856866	2305	receiving	2	5296407	Nahzae Cox	N. Cox	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|20|20.0|1|20	\N
1401856866	2305	receiving	3	5151966	Jailen Butler	J. Butler	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|19|19.0|0|19	\N
1401856866	2305	receiving	4	4869730	Nik McMillan	N. McMillan	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|12|12.0|0|12	\N
1401856866	2305	receiving	5	4840113	Chase Belcher	C. Belcher	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|6|6.0|0|6	\N
1401856866	2305	receiving	6	5219497	Leyton Cure	L. Cure	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|4|4.0|0|4	\N
1401856866	2305	receiving	7	5079749	Yasin Willis	Y. Willis	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|3|3.0|0|3	\N
1401856866	2305	receiving	8	5146742	Khijohnn Cummings-Coleman	K. Cummings-Coleman	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|2|2.0|0|2	\N
1401856866	2305	receiving	9	5216559	Tate Nagy	T. Nagy	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|-1|-1.0|0|0	\N
1401856866	2305	rushing	0	5079604	Isaiah Marshall	I. Marshall	\N	\N	\N	CAR|YDS|AVG|TD|LONG	18|90|5.0|1|25	38|154|4.1|1|25
1401856866	2305	rushing	1	5079749	Yasin Willis	Y. Willis	\N	\N	\N	CAR|YDS|AVG|TD|LONG	18|63|3.5|0|10	\N
1401856866	2305	rushing	2	5151060	Cole Ballard	C. Ballard	\N	\N	\N	CAR|YDS|AVG|TD|LONG	1|2|2.0|0|2	\N
1401856866	2305	rushing	3	4986096	Chase Jenkins	C. Jenkins	\N	\N	\N	CAR|YDS|AVG|TD|LONG	1|-1|-1.0|0|0	\N
1401858528	26	defensive	0	4917948	Malik Hartford	M. Hartford	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	9|5|0|1.5|0|0|0	76|30|4|12|1|2|0
1401858528	26	defensive	1	5102800	Donavyn Pellot	D. Pellot	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	9|2|0|1.5|0|0|0	\N
1401858528	26	defensive	2	5077815	Ta'Shawn James	T. James	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	8|1|0|0|0|0|0	\N
1401858528	26	defensive	3	4703026	Aiden Gobaira	A. Gobaira	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	7|4|1|2.5|0|0|0	\N
1401858528	26	defensive	4	4899483	Sammy Omosigho	S. Omosigho	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	7|2|0|0.5|0|0|0	\N
1401858528	26	defensive	5	4911930	Trent Hendrick	T. Hendrick	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	6|4|0|1.5|0|0|0	\N
1401858528	26	defensive	6	5079055	Derrick Barksdale	D. Barksdale	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	4|4|1|1|0|0|0	\N
1401858528	26	defensive	7	4870973	Rodrick Pleasant	R. Pleasant	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	4|1|0|0|0|0|0	\N
1401858528	26	defensive	8	5209129	Scott Taylor	S. Taylor	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|1|1.5|1.5|0|0|0	\N
1401858528	26	defensive	9	4685341	Tyson Ford	T. Ford	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|1|0|0.5|0|0|0	\N
1401858528	26	defensive	10	5197086	Sahir West	S. West	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|1|0|0.5|0|0|0	\N
1401858528	26	defensive	11	5015143	Amier Washington	A. Washington	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|0|0|0.5|0|0|0	\N
1401858528	26	defensive	12	4901131	Tao Johnson	T. Johnson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|0|0|0|0	\N
1401858528	26	defensive	13	4923224	Darold DeNgohe	D. DeNgohe	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|0|0.5|0.5|0|0|0	\N
1401858528	26	defensive	14	5152410	Scooter Jackson	S. Jackson	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|0|0|0|1|0|0	\N
1401858528	26	defensive	15	4921504	Dante Lovett	D. Lovett	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401858528	26	defensive	16	5141658	Anthony Sacca	A. Sacca	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|1|0	\N
1401858528	26	defensive	17	5296826	Curtis Gerrand	C. Gerrand	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401858528	26	defensive	18	5157400	Drew Spinogatti	D. Spinogatti	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0|0|0|0	\N
1401858528	26	defensive	19	5216642	Cole Cogshell	C. Cogshell	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	0|0|0|0|0|1|0	\N
1401858528	26	fumbles	0	5092275	Ty Dieffenbach	T. Dieffenbach	\N	\N	\N	FUM|LOST|REC	4|2|0	4|2|1
1401858528	26	fumbles	1	4703026	Aiden Gobaira	A. Gobaira	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401858528	26	kickReturns	0	4899366	Semaj Morgan	S. Morgan	\N	\N	\N	NO|YDS|AVG|LONG|TD	2|51|25.5|26|0	2|51|25.5|26|0
1401858528	26	kicking	0	5161141	Mateen Bhaghani	M. Bhaghani	\N	\N	\N	FG|PCT|LONG|XP|PTS	3/3|100.0|44|1/1|10	3/3|100.0|44|1/1|10
1401858528	26	passing	0	5092275	Ty Dieffenbach	T. Dieffenbach	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	19/30|188|6.3|0|1|8.4	20/32|189|5.9|1|1|--
1401858528	26	passing	1	5083175	Anthony Woods	A. Woods	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	1/1|1|1.0|1|0|--	\N
1401858528	26	passing	2	5142594	Madden Iamaleava	M. Iamaleava	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	0/1|0|0.0|0|0|--	\N
1401858528	26	puntReturns	0	4899366	Semaj Morgan	S. Morgan	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|2|2.0|2|0	1|2|2.0|2|0
1401858528	26	punting	0	5296826	Curtis Gerrand	C. Gerrand	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	5|210|42.0|0|3|45	5|210|42.0|0|3|45
1401858528	26	receiving	0	4912342	Wayne Knight	W. Knight	\N	\N	\N	REC|YDS|AVG|TD|LONG	6|38|6.3|0|15	20|189|9.5|1|22
1401858528	26	receiving	1	4899366	Semaj Morgan	S. Morgan	\N	\N	\N	REC|YDS|AVG|TD|LONG	4|37|9.3|0|14	\N
1401858528	26	receiving	2	4917945	Aidan Mizell	A. Mizell	\N	\N	\N	REC|YDS|AVG|TD|LONG	3|36|12.0|0|15	\N
1401858528	26	receiving	3	5209464	Brian Rowe Jr.	B. Rowe Jr.	\N	\N	\N	REC|YDS|AVG|TD|LONG	2|27|13.5|0|19	\N
1401858528	26	receiving	4	5219086	Leland Smith	L. Smith	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|22|22.0|0|22	\N
1401858528	26	receiving	5	5084910	Josh Phifer	J. Phifer	\N	\N	\N	REC|YDS|AVG|TD|LONG	2|16|8.0|0|9	\N
1401858528	26	receiving	6	5153994	Landon Ellis	L. Ellis	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|12|12.0|0|12	\N
1401858528	26	receiving	7	4869442	Brayden Loftin	B. Loftin	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|1|1.0|1|1	\N
1401858528	26	rushing	0	5114332	Jaivian Thomas	J. Thomas	\N	\N	\N	CAR|YDS|AVG|TD|LONG	5|30|6.0|0|12	42|107|2.5|0|27
1401858528	26	rushing	1	4912342	Wayne Knight	W. Knight	\N	\N	\N	CAR|YDS|AVG|TD|LONG	11|30|2.7|0|9	\N
1401858528	26	rushing	2	5141658	Anthony Sacca	A. Sacca	\N	\N	\N	CAR|YDS|AVG|TD|LONG	1|27|27.0|0|27	\N
1401858528	26	rushing	3	5209464	Brian Rowe Jr.	B. Rowe Jr.	\N	\N	\N	CAR|YDS|AVG|TD|LONG	2|18|9.0|0|10	\N
1401858528	26	rushing	4	5083175	Anthony Woods	A. Woods	\N	\N	\N	CAR|YDS|AVG|TD|LONG	4|14|3.5|0|6	\N
1401858528	26	rushing	5	5142594	Madden Iamaleava	M. Iamaleava	\N	\N	\N	CAR|YDS|AVG|TD|LONG	2|-1|-0.5|0|1	\N
1401858528	26	rushing	6	5092275	Ty Dieffenbach	T. Dieffenbach	\N	\N	\N	CAR|YDS|AVG|TD|LONG	17|-11|-0.6|0|7	\N
1401858528	130	defensive	0	5078910	Chris Bracy	C. Bracy	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	13|10|1|1|0|0|0	70|50|5|10|2|1|0
1401858528	130	defensive	1	4870632	Troy Bowles	T. Bowles	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	10|6|0|0|0|0|0	\N
1401858528	130	defensive	2	4918449	Jyaire Hill	J. Hill	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	6|6|0|1|1|0|0	\N
1401858528	130	defensive	3	5087172	Nathaniel Staehling	N. Staehling	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	6|4|0|0|0|0|0	\N
1401858528	130	defensive	4	5160962	John Henry Daley	J. Daley	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	5|4|2|3|0|0|0	\N
1401858528	130	defensive	5	5167194	Chase Taylor	C. Taylor	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	4|4|1|1|1|0|0	\N
1401858528	130	defensive	6	4918445	Smith Snowden	S. Snowden	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	4|3|0|0.5|0|0|0	\N
1401858528	130	defensive	7	4794102	Zeke Berry	Z. Berry	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|2|0|0|0|0|0	\N
1401858528	130	defensive	8	5079636	Dom Nichols	D. Nichols	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|2|0|0|0|0|0	\N
1401858528	130	defensive	9	5156353	Trey Pierce	T. Pierce	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	3|2|0|0.5|0|0|0	\N
1401858528	130	defensive	10	4870704	Enow Etta	E. Etta	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|1|1|0|0|0	\N
1401858528	130	defensive	11	5141620	Nathaniel Owusu-Boateng	N. Owusu-Boateng	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|2|0|0|0|0|0	\N
1401858528	130	defensive	12	4896290	Aisea Moa	A. Moa	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	2|1|0|1|0|0|0	\N
1401858528	130	defensive	13	4603101	Rod Moore Jr.	R. Moore Jr.	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401858528	130	defensive	14	4833015	Jeremiah Earby	J. Earby	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|1|0|0|0|0|0	\N
1401858528	130	defensive	15	4878106	Max Alford	M. Alford	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0|0|0|0	\N
1401858528	130	defensive	16	4891197	Jonah Lea'ea	J. Lea'ea	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0.5|0|0|0	\N
1401858528	130	defensive	17	5086016	Nico Andrighetto	N. Andrighetto	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0|0|0|0	\N
1401858528	130	defensive	18	5086017	Logan Forbes	L. Forbes	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0|0|0|0	\N
1401858528	130	defensive	19	5162850	Tariq Boney	T. Boney	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	1|0|0|0.5|0|0|0	\N
1401858528	130	defensive	20	5141554	Bobby Kanka	B. Kanka	\N	\N	\N	TOT|SOLO|SACKS|TFL|PD|QB HUR|TD	0|0|0|0|0|1|0	\N
1401858528	130	fumbles	0	5141741	Bryce Underwood	B. Underwood	\N	\N	\N	FUM|LOST|REC	1|1|0	2|1|2
1401858528	130	fumbles	1	5159013	Salesi Moa	S. Moa	\N	\N	\N	FUM|LOST|REC	1|0|0	\N
1401858528	130	fumbles	2	5079636	Dom Nichols	D. Nichols	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401858528	130	fumbles	3	5156353	Trey Pierce	T. Pierce	\N	\N	\N	FUM|LOST|REC	0|0|1	\N
1401858528	130	interceptions	0	5078910	Chris Bracy	C. Bracy	\N	\N	\N	INT|YDS|TD	1|0|0	1|0|0
1401858528	130	kickReturns	0	5156348	Bryson Kuzdzal	B. Kuzdzal	\N	\N	\N	NO|YDS|AVG|LONG|TD	1|21|21.0|21|0	1|21|21.0|21|0
1401858528	130	kicking	0	5391394	Jacob Baggett	J. Baggett	\N	\N	\N	FG|PCT|LONG|XP|PTS	3/3|100.0|52|1/1|10	3/3|100.0|52|1/1|10
1401858528	130	passing	0	5141741	Bryce Underwood	B. Underwood	\N	\N	\N	C/ATT|YDS|AVG|TD|INT|QBR	11/24|127|5.3|1|0|35.2	11/24|127|5.3|1|0|--
1401858528	130	puntReturns	0	5159013	Salesi Moa	S. Moa	\N	\N	\N	NO|YDS|AVG|LONG|TD	2|23|11.5|23|0	2|23|11.5|23|0
1401858528	130	punting	0	5265648	Cam Brown	C. Brown	\N	\N	\N	NO|YDS|AVG|TB|In 20|LONG	5|195|39.0|0|4|41	5|195|39.0|0|4|41
1401858528	130	receiving	0	5276673	Mason Bonner	M. Bonner	\N	\N	\N	REC|YDS|AVG|TD|LONG	3|47|15.7|1|26	11|127|11.5|1|26
1401858528	130	receiving	1	5209314	Travis Johnson	T. Johnson	\N	\N	\N	REC|YDS|AVG|TD|LONG	3|32|10.7|0|19	\N
1401858528	130	receiving	2	5159013	Salesi Moa	S. Moa	\N	\N	\N	REC|YDS|AVG|TD|LONG	2|18|9.0|0|13	\N
1401858528	130	receiving	3	4899352	Deakon Tonielli	D. Tonielli	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|17|17.0|0|17	\N
1401858528	130	receiving	4	5079417	Channing Goodwin	C. Goodwin	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|9|9.0|0|9	\N
1401858528	130	receiving	5	5159046	Savion Hiter	S. Hiter	\N	\N	\N	REC|YDS|AVG|TD|LONG	1|4|4.0|0|4	\N
1401858528	130	rushing	0	5159046	Savion Hiter	S. Hiter	\N	\N	\N	CAR|YDS|AVG|TD|LONG	26|104|4.0|0|24	43|120|2.8|0|24
1401858528	130	rushing	1	5156348	Bryson Kuzdzal	B. Kuzdzal	\N	\N	\N	CAR|YDS|AVG|TD|LONG	4|11|2.8|0|6	\N
1401858528	130	rushing	2	5141741	Bryce Underwood	B. Underwood	\N	\N	\N	CAR|YDS|AVG|TD|LONG	13|5|0.4|0|15	\N
1401817034	10	batting	0	5016968	Ben Rice	B. Rice	DH	1	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-4|4|0|0|0|0|0|3|17|.260|.359|.525	3-30|30|1|3|1|0|4|13|144|||
1401817034	10	batting	1	33912	Cody Bellinger	C. Bellinger	LF	2	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-3|3|0|0|0|0|1|1|18|.268|.343|.436	\N
1401817034	10	batting	2	39642	Heliot Ramos	H. Ramos	RF	3	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|1|1|0|0|0|2|21|.239|.301|.406	\N
1401817034	10	batting	3	40459	Luis Garcia Jr.	L. Garcia Jr.	1B	4	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-4|4|0|0|0|0|0|1|15|.277|.307|.525	\N
1401817034	10	batting	4	4867424	Spencer Jones	S. Jones	CF	5	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-3|3|0|0|0|0|1|2|20|.246|.316|.435	\N
1401817034	10	batting	5	41433	Jazz Chisholm Jr.	J. Chisholm Jr.	2B	6	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-3|3|0|1|0|0|1|1|15|.233|.313|.403	\N
1401817034	10	batting	6	5149070	George Lombard Jr.	G. Lombard Jr.	SS	7	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|0|1|1|0|0|1|15|.237|.289|.381	\N
1401817034	10	batting	7	4683349	Austin Wells	A. Wells	C	8	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|0|0|1|1|14|.185|.287|.324	\N
1401817034	10	batting	8	33247	Ryan McMahon	R. McMahon	3B	9	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|0|0|0|1|8|.206|.274|.341	\N
1401817034	10	batting	9	31027	Paul Goldschmidt	P. Goldschmidt	PH	9	f	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-1|1|0|0|0|0|0|0|1|.252|.315|.454	\N
1401817034	10	batting	10	42135	Jose Caballero	J. Caballero	3B	9	f	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-0|0|0|0|0|0|0|0|0|.236|.293|.373	\N
1401817034	10	pitching	0	32685	Max Fried	M. Fried	P	0	t	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	6.2|6|4|4|2|4|0|97-64|2.80|97	9.0|11|6|6|2|6|0|152-100||152
1401817034	10	pitching	1	39949	John Schreiber	J. Schreiber	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	0.2|2|0|0|0|0|0|15-11|3.36|15	\N
1401817034	10	pitching	2	33735	Ryan Yarbrough	R. Yarbrough	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|2|2|2|0|1|0|23-16|3.84|23	\N
1401817034	10	pitching	3	34842	Michael Fulmer	M. Fulmer	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	0.2|1|0|0|0|1|0|17-9|2.92|17	\N
1401817034	30	batting	0	33481	Yandy Diaz	Y. Diaz	DH	1	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	2-5|5|0|2|4|0|0|0|19|.291|.357|.445	11-37|37|6|11|6|0|2|6|152|||
1401817034	30	batting	1	40960	Ryan Vilade	R. Vilade	1B	2	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-3|3|0|0|1|0|1|0|10|.252|.330|.448	\N
1401817034	30	batting	2	40810	Jonathan Aranda	J. Aranda	1B	2	f	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-1|1|0|0|0|0|0|1|7|.277|.359|.439	\N
1401817034	30	batting	3	4905921	Junior Caminero	J. Caminero	3B	3	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-5|5|0|1|0|0|0|0|22|.275|.361|.525	\N
1401817034	30	batting	4	5005912	Jonny DeLuca	J. DeLuca	RF	4	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|0|1|0|0|0|3|14|.257|.287|.408	\N
1401817034	30	batting	5	4679983	Chandler Simpson	C. Simpson	LF	5	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|1|1|0|0|0|1|15|.309|.336|.359	\N
1401817034	30	batting	6	4626239	Ben Williamson	B. Williamson	2B	6	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|1|1|0|0|0|0|19|.244|.304|.327	\N
1401817034	30	batting	7	41674	Nick Fortes	N. Fortes	C	7	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|0|1|0|0|0|0|12|.264|.311|.375	\N
1401817034	30	batting	8	40576	Taylor Walls	T. Walls	SS	8	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	3-4|4|3|3|1|0|0|0|13|.222|.308|.294	\N
1401817034	30	batting	9	35578	Cedric Mullins	C. Mullins	CF	9	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-3|3|1|1|0|0|1|1|21|.202|.284|.339	\N
1401817034	30	pitching	0	42584	Drew Rasmussen	D. Rasmussen	P	0	t	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	6.2|1|1|1|3|11|0|114-72|2.67|114	9.0|3|1|1|4|13|0|144-92||144
1401817034	30	pitching	1	5001153	Kevin Kelly	K. Kelly	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	0.1|1|0|0|0|0|0|3-2|2.48|3	\N
1401817034	30	pitching	2	2560565	Cam Booser	C. Booser	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|0|0|0|0|1|0|7-6|2.06|7	\N
1401817034	30	pitching	3	40884	Bryan Baker	B. Baker	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|1|0|0|1|1|0|20-12|1.47|20	\N
1401817108	22	batting	0	33710	Trea Turner	T. Turner	SS	1	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	2-5|5|1|2|0|0|0|1|15|.242|.297|.378	12-33|33|7|12|7|2|4|5|134|||
1401817108	22	batting	1	33712	Kyle Schwarber	K. Schwarber	DH	2	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	2-4|4|1|2|2|0|1|1|22|.232|.354|.503	\N
1401817108	22	batting	2	30951	Bryce Harper	B. Harper	RF	3	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-5|5|1|1|1|1|0|1|23|.269|.380|.485	\N
1401817108	22	batting	3	33721	Derek Hill	D. Hill	RF	3	f	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-0|0|0|0|0|0|0|0|0|.241|.291|.442	\N
1401817108	22	batting	4	42417	Bryson Stott	B. Stott	2B	4	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	3-3|3|1|3|1|0|1|0|12|.256|.334|.401	\N
1401817108	22	batting	5	41169	Alec Bohm	A. Bohm	1B	5	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|0|0|2|0|12|.249|.315|.383	\N
1401817108	22	batting	6	40803	Brandon Marsh	B. Marsh	LF	6	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|1|0|0|0|16|.260|.304|.408	\N
1401817108	22	batting	7	33809	Edmundo Sosa	E. Sosa	3B	7	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	2-4|4|2|2|1|1|0|1|6|.247|.283|.429	\N
1401817108	22	batting	8	5080642	Justin Crawford	J. Crawford	CF	8	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|0|1|0|0|0|0|12|.264|.309|.353	\N
1401817108	22	batting	9	32177	J.T. Realmuto	J.T. Realmuto	C	9	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|1|1|1|0|0|1|16|.205|.283|.331	\N
1401817108	22	pitching	0	31267	Zack Wheeler	Z. Wheeler	P	0	t	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	6.0|5|1|1|0|5|1|97-68|3.00|97	9.0|8|3|3|0|8|2|136-96||136
1401817108	22	pitching	1	4621422	Alex McFarlane	A. McFarlane	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|3|2|2|0|1|1|22-16|2.84|22	\N
1401817108	22	pitching	2	39667	Jesus Luzardo	J. Luzardo	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|0|0|0|0|0|0|4-3|2.86|4	\N
1401817108	22	pitching	3	41109	Jhoan Duran	J. Duran	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|0|0|0|0|2|0|13-9|1.82|13	\N
1401817108	30	batting	0	4917849	Victor Mesa Jr.	V. Mesa Jr.	LF	1	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|0|1|1|0|0|2|23|.260|.327|.498	8-35|35|3|8|3|2|0|8|136|||
1401817108	30	batting	1	40810	Jonathan Aranda	J. Aranda	1B	2	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-2|2|0|1|0|0|0|1|11|.274|.358|.434	\N
1401817108	30	batting	2	40960	Ryan Vilade	R. Vilade	1B	2	f	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|0|0|0|0|4|.245|.321|.429	\N
1401817108	30	batting	3	4905921	Junior Caminero	J. Caminero	3B	3	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|0|0|0|1|7|.276|.360|.524	\N
1401817108	30	batting	4	4626239	Ben Williamson	B. Williamson	3B	3	f	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-2|2|0|0|0|0|0|0|4|.238|.302|.318	\N
1401817108	30	batting	5	4725251	Liam Hicks	L. Hicks	DH	4	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	2-4|4|0|2|0|0|0|0|11|.284|.367|.434	\N
1401817108	30	batting	6	41359	Richie Palacios	R. Palacios	2B	5	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-4|4|0|0|0|0|0|0|15|.235|.330|.374	\N
1401817108	30	batting	7	5005912	Jonny DeLuca	J. DeLuca	RF	6	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	2-4|4|2|2|2|2|0|0|21|.266|.300|.429	\N
1401817108	30	batting	8	35578	Cedric Mullins	C. Mullins	CF	7	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-4|4|0|1|0|0|0|2|14|.205|.284|.344	\N
1401817108	30	batting	9	41674	Nick Fortes	N. Fortes	C	8	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	0-4|4|0|0|0|0|0|2|15|.258|.304|.376	\N
1401817108	30	batting	10	33832	Jorge Mateo	J. Mateo	SS	9	t	H-AB|AB|R|H|RBI|HR|BB|K|#P|AVG|OBP|SLG	1-3|3|1|1|0|0|0|0|11|.203|.245|.314	\N
1401817108	30	pitching	0	33372	Nick Martinez	N. Martinez	P	0	t	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	2.2|7|4|4|1|1|0|50-35|3.10|50	8.0|12|7|7|4|5|2|134-86||134
1401817108	30	pitching	1	4669425	Ian Seymour	I. Seymour	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	0.1|0|0|0|0|0|0|2-1|4.21|2	\N
1401817108	30	pitching	2	41452	Jesse Scholtens	J. Scholtens	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	3.0|3|3|3|1|3|2|50-33|4.34|50	\N
1401817108	30	pitching	3	42363	Manuel Rodriguez	M. Rodriguez	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|0|0|0|2|1|0|16-7|2.70|16	\N
1401817108	30	pitching	4	4346117	Casey Legumina	C. Legumina	P	0	f	IP|H|R|ER|BB|K|HR|PC-ST|ERA|PC	1.0|2|0|0|0|0|0|16-10|3.77|16	\N
\.

SET LOCAL TimeZone = 'America/New_York';  -- for short_period
UPDATE seed_games SET
    iso_date = date_trunc('minute', now()) + starts,
    final_since = CASE WHEN final_game THEN coalesce(now() - ended, now() + starts + interval '3 hours') END,
    home_team_league = league,
    away_team_league = league,
    short_period = CASE WHEN game_status = 'STATUS_SCHEDULED'
        THEN to_char(now() + starts, 'FMMM/FMDD - FMHH12:MI AM TZ')  -- as ESPN writes it
        ELSE short_period END;
UPDATE seed_games SET spread_text = seed_spreads.spread_text FROM seed_spreads WHERE game_id = id;

-- Loading again replaces the rows and moves the dates.
DELETE FROM game_players WHERE game_id >= 1000000000;
DELETE FROM scoring_plays WHERE game_id >= 1000000000;
DELETE FROM game_leaders WHERE game_id >= 1000000000;
DELETE FROM game_stats WHERE game_id >= 1000000000;
DELETE FROM games WHERE id >= 1000000000;

-- Copies the columns the staging table shares with the real one, so column order doesn't matter.
DO $$
DECLARE
    t text;
    cols text;
BEGIN
    FOREACH t IN ARRAY ARRAY['teams', 'games', 'game_stats', 'game_leaders', 'scoring_plays', 'game_players'] LOOP
        SELECT string_agg(quote_ident(column_name), ', ') INTO cols
            FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = t;
        EXECUTE format('INSERT INTO %I (%s) SELECT %s FROM %I%s', t, cols, cols, 'seed_' || t,
            -- A team the startup refresh already saved keeps its current record.
            CASE WHEN t = 'teams' THEN ' ON CONFLICT DO NOTHING' ELSE '' END);
    END LOOP;
END $$;

COMMIT;

SELECT league, game_status, count(*) AS games
FROM games WHERE id >= 1000000000 GROUP BY league, game_status ORDER BY league, game_status;
