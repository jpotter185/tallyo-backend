package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.entity.ScoringPlay;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import com.tallyo.tallyo_backend.model.espn.scoreboard.EspnScoreboardResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Maps real ESPN responses, one set per sport, saved in src/test/resources/espn (fetch.py there
 * adds more). ESPN's payloads differ by sport, so a new league or stat gets its file here.
 */
class EspnResponsesTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final EspnGameMapper gameMapper = new EspnGameMapper();
    private final EspnBoxScoreMapper boxScoreMapper = new EspnBoxScoreMapper();
    private final EspnSummaryDetailsMapper detailsMapper = new EspnSummaryDetailsMapper();

    // ---- scoreboards ----

    @Test
    void liveFootballGame() {
        Game game = games("nfl-live", League.NFL).get(401873145);

        assertThat(game.getGameState()).isEqualTo(GameState.LIVE);
        assertThat(game.getGameStatus()).isEqualTo("STATUS_IN_PROGRESS");
        assertThat(game.getFinalGame()).isFalse();
        assertThat(game.getHomeScore()).isEqualTo("16");
        assertThat(game.getAwayScore()).isEqualTo("34");
        assertThat(game.getWinner()).isZero();
        assertThat(game.getPeriod()).isEqualTo("3");
        assertThat(game.getDown()).isEqualTo("1st & 10");
        assertThat(game.getCurrentDownAndDistance()).isEqualTo("1st & 10 at IND 26");
        assertThat(game.getBallLocation()).isEqualTo("IND 26");
        assertThat(game.getHomeTimeouts()).isEqualTo(3);
        assertThat(game.getLastPlay()).startsWith("E.McPherson kicks 64 yards");
        // Between a kickoff and the next snap ESPN names no team in possession.
        assertThat(game.getPossessionTeamId()).isEmpty();
    }

    @Test
    void liveCollegeGameHasTheIdThatItsLastPlayHasInTheSummary() {
        Game game = games("cfb-live", League.CFB).get(401874342);

        assertThat(game.getLastPlayId()).isEqualTo("401874342225");
        assertThat(game.getLastPlay()).startsWith("(09:56) No Huddle-Shotgun #3 N.Frazier");
        // The down of the next play.
        assertThat(game.getCurrentDownAndDistance()).isEqualTo("2nd & 7 at UGA 42");
    }

    @Test
    void scheduledFootballGame() {
        Game game = games("nfl-live", League.NFL).get(401873147);

        assertThat(game.getGameState()).isEqualTo(GameState.SCHEDULED);
        assertThat(game.getIsoDate()).isEqualTo(Instant.parse("2026-12-27T01:00:00Z"));
        assertThat(game.getYear()).isEqualTo(2026);
        assertThat(game.getSeasonType()).isEqualTo(2);
        assertThat(game.getWeek()).isEqualTo(16);
        assertThat(game.getSpreadText()).isEqualTo("MIN -7");
        assertThat(game.getStadiumName()).isEqualTo("U.S. Bank Stadium");
        assertThat(game.getHomeTeam()).satisfies(team -> {
            assertThat(team.getTeamKey().getTeamId()).isEqualTo(16);
            assertThat(team.getName()).isEqualTo("Minnesota Vikings");
            assertThat(team.getAbbreviation()).isEqualTo("MIN");
        });
        assertThat(game.getHomeRecordAtTimeOfGame()).isEqualTo("10-4");
        assertThat(game.getAwayRecordAtTimeOfGame()).isEqualTo("6-7-1");
        assertThat(game.getLastPlay()).isEmpty();
    }

    @Test
    void finishedFootballGame() {
        Game game = games("nfl-final", League.NFL).get(401873141);

        assertThat(game.getGameState()).isEqualTo(GameState.FINAL);
        assertThat(game.getFinalGame()).isTrue();
        assertThat(game.getWinner()).isEqualTo(3);
        assertThat(game.getHomeRecordAtTimeOfGame()).isEqualTo("12-3");
        assertThat(game.getShortPeriod()).isEqualTo("Final");
        assertThat(game.getSpreadText()).isNull();
        // ESPN sends a rank of 99 here too, but the NFL has no Top 25.
        assertThat(game.getHomeRank()).isNull();
    }

    @Test
    void collegeFootballGameHasBothRankings() {
        Game game = games("cfb", League.CFB).get(401874298);

        assertThat(game.getHomeRank()).isEqualTo(7);
        assertThat(game.getAwayRank()).isEqualTo(10);
        assertThat(game.getSeasonType()).isEqualTo(3);
        assertThat(game.getHeadline()).isNotBlank();
        assertThat(game.getWinner()).isEqualTo(2390);
    }

    @Test
    void collegeBasketballGames() {
        Map<Integer, Game> games = games("cbb", League.CBB);

        assertThat(games.get(401920583)).satisfies(game -> {
            assertThat(game.getGameState()).isEqualTo(GameState.FINAL);
            assertThat(game.getWinner()).isEqualTo(41);
            assertThat(game.getAwayRank()).isEqualTo(21);
            assertThat(game.getHomeRank()).isEqualTo(EspnGameMapper.UNRANKED);
            // The season is named for the year it ends, unlike football's.
            assertThat(game.getYear()).isEqualTo(2027);
            assertThat(game.getWeek()).isZero();
        });
        assertThat(games.get(401917387).getShortPeriod()).isEqualTo("Final/OT");
    }

    @Test
    void hockeyGameBetweenPeriodsIsLive() {
        Game game = games("nhl-live", League.NHL).get(401892994);

        assertThat(game.getGameStatus()).isEqualTo("STATUS_END_PERIOD");
        assertThat(game.getGameState()).isEqualTo(GameState.LIVE);
        assertThat(game.getLastPlay()).isEqualTo("End of 1st Period");
        assertThat(game.getHomeRecordAtTimeOfGame()).isEqualTo("21-11-5");
    }

    @Test
    void baseballGames() {
        Map<Integer, Game> games = games("mlb", League.MLB);

        assertThat(games.get(401814779).getGameState()).isEqualTo(GameState.FINAL);
        assertThat(games.get(401814779).getWinner()).isEqualTo(9);
        // ESPN calls a postponed game "post", like a finished one.
        assertThat(games.get(401814780).getGameState()).isEqualTo(GameState.POSTPONED);
        assertThat(games.get(401814780).getFinalGame()).isFalse();
        assertThat(games.get(401814780).getWinner()).isZero();
    }

    @Test
    void soccerGames() {
        Map<Integer, Game> games = games("mls", League.MLS);

        assertThat(games.get(401933535).getGameStatus()).isEqualTo("STATUS_FULL_TIME");
        assertThat(games.get(401933535).getGameState()).isEqualTo(GameState.FINAL);
        // Won on penalties, with the score level.
        Game shootout = games.get(401933555);
        assertThat(shootout.getGameState()).isEqualTo(GameState.FINAL);
        assertThat(shootout.getHomeScore()).isEqualTo(shootout.getAwayScore());
        assertThat(shootout.getWinner()).isEqualTo(4771);
        // ESPN sent a list with an empty entry instead of a betting line.
        assertThat(shootout.getSpreadText()).isNull();
    }

    // ---- summaries ----

    @Test
    void footballSummary() {
        EspnBoxscoreResponse summary = summary("nfl");

        assertThat(detailsMapper.toGameState(summary)).isEqualTo("post");
        assertThat(stats(summary)).containsEntry("9 firstDowns", "19").containsEntry("3 firstDowns", "21").hasSize(48);
        assertThat(leaders(summary)).containsEntry("9 passingYards", "J. Love 21/37, 270 YDS, 2 TD, 2 INT")
                .containsEntry("3 sacks", "J. Simmons 1").hasSize(10);

        List<ScoringPlay> plays = detailsMapper.toScoringPlays(summary, League.NFL, new Game());
        assertThat(plays).hasSize(7);
        assertThat(plays.get(0)).satisfies(play -> {
            assertThat(play.getTeamAbbreviation()).isEqualTo("CHI");
            assertThat(play.getScoringType()).isEqualTo("TD");
            assertThat(play.getHomeScore()).isEqualTo(7);
            assertThat(play.getPeriod()).isEqualTo(1);
            assertThat(play.getClock()).isEqualTo("3:27");
        });

        List<GamePlayer> players = detailsMapper.toPlayers(summary, 1);
        assertThat(players).filteredOn(row -> row.getKey().getCategory().equals("passing"))
                .extracting(row -> row.getKey().getTeamId(), GamePlayer::getPlayerShortName, GamePlayer::getStatTotals)
                .containsExactly(tuple(9, "J. Love", "22/38|264|7.3|2|2|2-15|--|76.5"),
                        tuple(9, "C. Watson", null),
                        tuple(3, "C. Williams", "17/28|107|4.3|1|0|3-13|--|82.4"));
        // Football sends no starter flag.
        assertThat(players).allSatisfy(row -> assertThat(row.getStarter()).isNull());
    }

    @Test
    void footballSummaryBeforeTheGameHasSeasonLeaders() {
        EspnBoxscoreResponse summary = summary("nfl-pregame");

        assertThat(detailsMapper.toGameState(summary)).isEqualTo("pre");
        assertThat(leaders(summary)).containsEntry("16 passingYards", "K. Cousins 153/222, 1,538 YDS, 8 TD, 8 INT");
        assertThat(detailsMapper.toScoringPlays(summary, League.NFL, new Game())).isEmpty();
        assertThat(detailsMapper.toPlayers(summary, 1)).isEmpty();
    }

    @Test
    void collegeFootballSummaryWithOvertime() {
        EspnBoxscoreResponse summary = summary("cfb");

        List<ScoringPlay> plays = detailsMapper.toScoringPlays(summary, League.CFB, new Game());
        assertThat(plays).hasSize(12);
        assertThat(plays.get(11).getPeriod()).isEqualTo(6);
        assertThat(plays.get(11).getAwayScore()).isEqualTo(33);
        assertThat(detailsMapper.toPlayers(summary, 1)).extracting(row -> row.getKey().getCategory())
                .contains("passing", "rushing", "receiving", "defensive", "kicking");
    }

    @Test
    void hockeySummary() {
        EspnBoxscoreResponse summary = summary("nhl");

        assertThat(stats(summary)).containsEntry("14 blockedShots", "19").hasSize(28);
        assertThat(leaders(summary)).containsEntry("14 goals", "D. Batherson 2").hasSize(6);
        // ESPN lists every play and names the team by id only.
        Game game = games("nhl-live", League.NHL).get(401892994);
        game.getHomeTeam().getTeamKey().setTeamId(14);
        game.getHomeTeam().setAbbreviation("OTT");
        List<ScoringPlay> plays = detailsMapper.toScoringPlays(summary, League.NHL, game);
        assertThat(plays).hasSize(7);
        assertThat(plays.get(0).getTeamAbbreviation()).isEqualTo("OTT");
        assertThat(plays.get(0).getScoringType()).isEqualTo("goal");
        assertThat(plays).extracting(ScoringPlay::getSequence).containsExactly(0, 1, 2, 3, 4, 5, 6);
    }

    @Test
    void baseballSummary() {
        EspnBoxscoreResponse summary = summary("mlb");

        // About 170 stats a team, of which the 20 the app shows are kept.
        assertThat(stats(summary)).containsEntry("9 batting.hits", "8").containsEntry("7 pitching.strikeouts", "12")
                .containsEntry("9 fielding.errors", "1").hasSize(40);
        assertThat(leaders(summary)).isEmpty();
        // The run in the 2nd inning is in the payload three times.
        assertThat(detailsMapper.toScoringPlays(summary, League.MLB, new Game()))
                .extracting(ScoringPlay::getAwayScore, ScoringPlay::getHomeScore, ScoringPlay::getPeriod)
                .containsExactly(tuple(1, 0, 2), tuple(2, 0, 8), tuple(2, 1, 8), tuple(3, 1, 9), tuple(4, 1, 9),
                        tuple(5, 1, 9));
        List<GamePlayer> players = detailsMapper.toPlayers(summary, 1);
        assertThat(players).extracting(row -> row.getKey().getCategory()).containsOnly("batting", "pitching");
        assertThat(players.get(0).getStarter()).isTrue();
        assertThat(players.get(0).getBatOrder()).isEqualTo(1);
    }

    @Test
    void basketballSummary() {
        EspnBoxscoreResponse summary = summary("cbb");

        assertThat(stats(summary)).containsEntry("41 pointsInPaint", "36").hasSize(50);
        assertThat(leaders(summary)).containsEntry("41 points", "N. Hines 17").hasSize(6);
        assertThat(detailsMapper.toScoringPlays(summary, League.CBB, new Game())).isEmpty();
        // ESPN gives the one table no name, and has the position on the player.
        assertThat(detailsMapper.toPlayers(summary, 1)).isNotEmpty().allSatisfy(row -> {
            assertThat(row.getKey().getCategory()).isEqualTo("players");
            assertThat(row.getPosition()).isIn("F", "G", "C");
        });
    }

    @Test
    void soccerSummary() {
        EspnBoxscoreResponse summary = summary("mls");

        assertThat(stats(summary)).containsEntry("9726 foulsCommitted", "14").hasSize(56);
        assertThat(leaders(summary)).containsEntry("4771 saves", "Rafael 5");
        assertThat(detailsMapper.toScoringPlays(summary, League.MLS, new Game())).hasSize(2)
                .first().satisfies(goal -> {
                    assertThat(goal.getScoringType()).isEqualTo("Goal");
                    assertThat(goal.getDisplayText()).startsWith("Goal! Seattle Sounders FC 1");
                    assertThat(goal.getHomeScore()).isNull();
                });
        assertThat(detailsMapper.toPlayers(summary, 1)).isEmpty();
    }

    // ---- helpers ----

    private Map<Integer, Game> games(String name, League league) {
        return read(name + "-scoreboard.json", EspnScoreboardResponse.class).getEvents().stream()
                .map(event -> gameMapper.toGame(event, league))
                .collect(Collectors.toMap(Game::getId, game -> game));
    }

    private EspnBoxscoreResponse summary(String name) {
        return read(name + "-summary.json", EspnBoxscoreResponse.class);
    }

    /** "team stat" to its value. */
    private Map<String, String> stats(EspnBoxscoreResponse summary) {
        return summary.getBoxscore().getTeams().stream()
                .flatMap(team -> boxScoreMapper.toGameStat(team, 1).stream())
                .collect(Collectors.toMap(stat -> stat.getKey().getTeamId() + " " + stat.getKey().getStatType(),
                        // Football lists interceptions twice. The later one is stored.
                        GameStat::getStatValue, (first, second) -> second));
    }

    /** "team stat" to the leader and their line. */
    private Map<String, String> leaders(EspnBoxscoreResponse summary) {
        return detailsMapper.toLeaders(summary, 1).stream()
                .collect(Collectors.toMap(leader -> leader.getKey().getTeamId() + " " + leader.getKey().getStatName(),
                        (GameLeader leader) -> leader.getPlayerShortName() + " " + leader.getDisplayValue()));
    }

    private <T> T read(String file, Class<T> type) {
        try (InputStream in = getClass().getResourceAsStream("/espn/" + file)) {
            return json.readValue(in, type);
        } catch (IOException e) {
            throw new IllegalStateException(file, e);
        }
    }
}
