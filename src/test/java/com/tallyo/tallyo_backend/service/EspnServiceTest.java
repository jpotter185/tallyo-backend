package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnApiProperties;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GamePlayerKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnBoxScoreMapper;
import com.tallyo.tallyo_backend.mapper.EspnGameMapper;
import com.tallyo.tallyo_backend.mapper.EspnSummaryDetailsMapper;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import com.tallyo.tallyo_backend.model.espn.scoreboard.EspnScoreboardResponse;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Event;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EspnServiceTest {

    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final EspnGameMapper espnGameMapper = mock(EspnGameMapper.class);
    private final EspnService espnService;

    EspnServiceTest() {
        EspnApiProperties properties = new EspnApiProperties();
        properties.setBaseUrl("https://espn.test");
        properties.getScoreboard().setLimit(1000);
        espnService = new EspnService(restTemplate, properties, espnGameMapper, new EspnBoxScoreMapper(),
                new EspnSummaryDetailsMapper());
    }

    @Test
    void failedDayIsSkippedAndReportedWithoutDroppingTheOtherDays() {
        Event first = mock(Event.class);
        Event third = mock(Event.class);
        Game firstGame = Game.builder().id(1).build();
        Game thirdGame = Game.builder().id(3).build();
        when(espnGameMapper.toGame(first, League.NFL)).thenReturn(firstGame);
        when(espnGameMapper.toGame(third, League.NFL)).thenReturn(thirdGame);
        when(restTemplate.getForObject(endsWith("dates=20261231"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of(first)).build());
        when(restTemplate.getForObject(endsWith("dates=20270101"), eq(EspnScoreboardResponse.class)))
                .thenThrow(new ResourceAccessException("timeout"));
        when(restTemplate.getForObject(endsWith("dates=20270102"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of(third)).build());

        EspnService.RangeFetchResult result = espnService.fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 2));

        assertThat(result.games()).containsExactly(firstGame, thirdGame);
        assertThat(result.failedDays()).containsExactly(LocalDate.of(2027, 1, 1));
    }

    @Test
    void dayWithAGameThatCannotBeMappedCountsAsFailed() {
        Event event = mock(Event.class);
        when(espnGameMapper.toGame(event, League.NFL)).thenThrow(new NumberFormatException("id"));
        when(restTemplate.getForObject(endsWith("dates=20261231"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of(event)).build());
        LocalDate day = LocalDate.of(2026, 12, 31);

        assertThat(espnService.fetchScheduleForRange(League.NFL, day, day).failedDays()).containsExactly(day);
    }

    // Taking it for a day without games would delete the stored games of that day.
    @Test
    void answerWithoutAListOfGamesCountsAsFailed() {
        when(restTemplate.getForObject(endsWith("dates=20261231"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().build());
        LocalDate day = LocalDate.of(2026, 12, 31);

        assertThat(espnService.fetchScheduleForRange(League.NFL, day, day).failedDays()).containsExactly(day);
        assertThatThrownBy(() -> espnService.fetchGames(League.NFL, day, day))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void gamesAreReadDayByDayAndOneFailedDayFailsThemAll() {
        Event event = mock(Event.class);
        Game game = Game.builder().id(1).build();
        when(espnGameMapper.toGame(event, League.NHL)).thenReturn(game);
        // The same game on two days, and a day without games.
        for (String day : List.of("20261231", "20270101")) {
            when(restTemplate.getForObject("https://espn.test/hockey/nhl/scoreboard?limit=1000&dates=" + day,
                    EspnScoreboardResponse.class))
                    .thenReturn(EspnScoreboardResponse.builder().events(List.of(event)).build());
        }
        when(restTemplate.getForObject(endsWith("dates=20270102"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of()).build());
        when(restTemplate.getForObject(endsWith("dates=20270103"), eq(EspnScoreboardResponse.class)))
                .thenThrow(new ResourceAccessException("timeout"));
        LocalDate start = LocalDate.of(2026, 12, 31);

        assertThat(espnService.fetchGames(League.NHL, start, start.plusDays(2))).containsExactly(game);
        assertThatThrownBy(() -> espnService.fetchGames(League.NHL, start, start.plusDays(3)))
                .isInstanceOf(ResourceAccessException.class);
    }

    // ESPN lists only the games of ranked teams otherwise. College football's list is complete without it.
    @Test
    void basketballScoreboardIsAskedForAllOfDivisionOne() {
        when(restTemplate.getForObject(anyString(), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of()).build());
        LocalDate day = LocalDate.of(2027, 1, 2);

        espnService.fetchGames(League.CBB, day, day);
        espnService.fetchGames(League.CFB, day, day);

        verify(restTemplate).getForObject("https://espn.test/basketball/mens-college-basketball/scoreboard"
                + "?limit=1000&groups=50&dates=20270102", EspnScoreboardResponse.class);
        verify(restTemplate).getForObject("https://espn.test/football/college-football/scoreboard"
                + "?limit=1000&dates=20270102", EspnScoreboardResponse.class);
    }

    // About 6,000 requests a season, for details that aren't stored.
    @Test
    void backfillNeverReadsTheDetailsOfALeagueThatLoadsThemOnDemand() {
        Event event = mock(Event.class);
        when(espnGameMapper.toGame(event, League.CBB)).thenReturn(Game.builder().id(1).build());
        when(restTemplate.getForObject(anyString(), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of(event)).build());

        assertThat(espnService.fetchYear(League.CBB, 2026, true)).hasSize(1);

        verify(restTemplate, never()).getForObject(anyString(), eq(EspnBoxscoreResponse.class));
    }

    @Test
    void pregameSummaryGivesSeasonLeadersButNoGameLeaders() {
        summary("pre");
        Game game = Game.builder().id(7).build();

        assertThat(espnService.fetchSeasonLeaders(game, League.NFL)).singleElement().satisfies(leader -> {
            assertThat(leader.getKey().getTeamId()).isEqualTo(21);
            assertThat(leader.getKey().getStatName()).isEqualTo("passingYards");
            assertThat(leader.getDisplayValue()).isEqualTo("3512 YDS, 28 TD");
            assertThat(leader.getPlayerShortName()).isEqualTo("T. Passer");
        });
        // The scoreboard said the game had started, but the summary hadn't caught up.
        espnService.attachStatsToGame(game, League.NFL);
        assertThat(game.getLeaders()).isEmpty();
    }

    @Test
    void startedSummaryGivesGameLeadersButNoSeasonLeaders() {
        for (String state : List.of("in", "post")) {
            summary(state);
            Game game = Game.builder().id(7).build();

            assertThat(espnService.fetchSeasonLeaders(game, League.NFL)).isEmpty();
            espnService.attachStatsToGame(game, League.NFL);
            assertThat(game.getLeaders()).hasSize(1);
        }
    }

    @Test
    void collegeFootballSummaryGivesBoxScoreTables() {
        when(restTemplate.getForObject(endsWith("/football/college-football/summary?event=7"),
                eq(EspnBoxscoreResponse.class))).thenReturn(boxScoreSummary());
        Game game = Game.builder().id(7).build();

        espnService.attachStatsToGame(game, League.CFB);

        // The interceptions table has no players, so it leaves no rows.
        assertThat(game.getPlayers()).containsOnlyKeys(
                new GamePlayerKey(7, 194, "101", "passing"),
                new GamePlayerKey(7, 194, "-194", "passing"),
                new GamePlayerKey(7, 130, "202", "rushing"));
        assertThat(game.getPlayers().get(new GamePlayerKey(7, 194, "101", "passing"))).satisfies(player -> {
            assertThat(player.getPlayerShortName()).isEqualTo("T. Passer");
            assertThat(player.getStatLabels()).isEqualTo("C/ATT|YDS|AVG|TD|INT|QBR");
            assertThat(player.getStatValues()).isEqualTo("18/22|249|11.3|1|1|71.4");
            assertThat(player.getStatTotals()).isEqualTo("18/23|249|10.8|1|1|--");
            assertThat(player.getDisplayOrder()).isZero();
            assertThat(player.getStarter()).isNull();
        });
        // The totals are on a table's first row only.
        assertThat(game.getPlayers().get(new GamePlayerKey(7, 194, "-194", "passing")).getStatTotals()).isNull();
        // ESPN sent this table without totals.
        assertThat(game.getPlayers().get(new GamePlayerKey(7, 130, "202", "rushing")).getStatTotals()).isEmpty();
        // ESPN's college tables put plays with no player on a "Team" line with a negative id.
        assertThat(game.getPlayers().get(new GamePlayerKey(7, 194, "-194", "passing")).getPlayerShortName())
                .isEqualToIgnoringWhitespace("Team");
    }

    @Test
    void totalsThatDoNotLineUpWithTheLabelsAreLeftOut() {
        for (String totals : List.of("[]", "[\"17\"]", "[\"\", \"\"]")) {
            when(restTemplate.getForObject(endsWith("/football/nfl/summary?event=7"), eq(EspnBoxscoreResponse.class)))
                    .thenReturn(new JsonMapper().readValue("""
                            {"boxscore": {"players": [{"team": {"id": "21"}, "statistics": [
                              {"name": "rushing", "labels": ["CAR", "YDS"], "totals": %s, "athletes": [
                                {"athlete": {"id": "202", "displayName": "Test Rusher"}, "stats": ["17", "120"]}]}]}]}}
                            """.formatted(totals), EspnBoxscoreResponse.class));

            assertThat(espnService.fetchPlayers(7, League.NFL)).singleElement()
                    .satisfies(player -> assertThat(player.getStatTotals()).as(totals).isEmpty());
        }
    }

    @Test
    void failedSummaryIsToldApartFromOneWithoutTables() {
        when(restTemplate.getForObject(endsWith("/football/nfl/summary?event=7"), eq(EspnBoxscoreResponse.class)))
                .thenThrow(new ResourceAccessException("timeout"));

        assertThat(espnService.fetchPlayers(7, League.NFL)).isNull();

        when(restTemplate.getForObject(endsWith("/football/college-football/summary?event=7"),
                eq(EspnBoxscoreResponse.class))).thenReturn(new EspnBoxscoreResponse());
        assertThat(espnService.fetchPlayers(7, League.CFB)).isEmpty();
    }

    @Test
    void collegeFootballSummaryWithoutBoxScoreGivesNoTables() {
        when(restTemplate.getForObject(endsWith("/football/college-football/summary?event=7"),
                eq(EspnBoxscoreResponse.class))).thenReturn(new EspnBoxscoreResponse());
        Game game = Game.builder().id(7).build();

        espnService.attachStatsToGame(game, League.CFB);

        assertThat(game.getPlayers()).isEmpty();
    }

    @Test
    void leagueWithoutPlayerStatsIgnoresBoxScoreTables() {
        when(restTemplate.getForObject(endsWith("/hockey/nhl/summary?event=7"),
                eq(EspnBoxscoreResponse.class))).thenReturn(boxScoreSummary());
        Game game = Game.builder().id(7).build();

        espnService.attachStatsToGame(game, League.NHL);

        assertThat(game.getPlayers()).isNull();
    }

    @Test
    void liveGameGetsTheChanceToWinAfterTheLatestPlay() {
        Game game = gameWithChances(GameState.LIVE, """
                [{"homeWinPercentage": 0.7133, "tiePercentage": 0.0, "playId": "7"},
                 {"homeWinPercentage": 0.4, "tiePercentage": 0.0123, "playId": "71"}]""");

        assertThat(game.getHomeWinPercentage()).isEqualTo("0.4000");
        // ESPN sends the home team's chance and the tie's; the away team has the rest.
        assertThat(game.getAwayWinPercentage()).isEqualTo("0.5877");
    }

    @Test
    void verySmallChanceToWinIsStillAPlainNumber() {
        Game game = gameWithChances(GameState.LIVE, "[{\"homeWinPercentage\": 5.0E-4}]");

        assertThat(game.getHomeWinPercentage()).isEqualTo("0.0005");
        assertThat(game.getAwayWinPercentage()).isEqualTo("0.9995");
    }

    @Test
    void gameThatIsNotBeingPlayedHasNoChanceToWin() {
        // A finished game's list ends on a sure win.
        Game game = gameWithChances(GameState.FINAL, "[{\"homeWinPercentage\": 1.0, \"tiePercentage\": 0.0}]");

        assertThat(game.getHomeWinPercentage()).isNull();
        assertThat(game.getAwayWinPercentage()).isNull();
    }

    @Test
    void liveGameWithoutChancesFromEspnHasNone() {
        // Hockey and soccer summaries have no list, and football's is empty before kickoff.
        for (String chances : List.of("null", "[]", "[{\"playId\": \"71\"}]")) {
            Game game = gameWithChances(GameState.LIVE, chances);

            assertThat(game.getHomeWinPercentage()).as(chances).isNull();
            assertThat(game.getAwayWinPercentage()).as(chances).isNull();
        }
    }

    private Game gameWithChances(GameState state, String chances) {
        when(restTemplate.getForObject(endsWith("/football/nfl/summary?event=7"), eq(EspnBoxscoreResponse.class)))
                .thenReturn(new JsonMapper().readValue("{\"winprobability\": %s}".formatted(chances),
                        EspnBoxscoreResponse.class));
        Game game = Game.builder().id(7).gameState(state).build();
        espnService.attachStatsToGame(game, League.NFL);
        return game;
    }

    @Test
    void liveGameGetsTheDownOfItsLastPlay() {
        // Between drives, the last play is in the one before.
        String drives = """
                {"previous": [{"plays": [
                   {"id": "70", "text": "Pass incomplete",
                    "start": {"down": 3, "downDistanceText": "3rd & 1 at BYU 6"}},
                   {"id": "71", "text": "Pass incomplete",
                    "start": {"down": 4, "downDistanceText": "4th & 1 at BYU 6"}}]}],
                 "current": {"plays": [
                   {"id": "72", "text": "Kneel",
                    "start": {"down": 1, "downDistanceText": "1st & 10 at BYU 6"}}]}}""";

        assertThat(gameWithLastPlay("71", drives).getLastPlaySituation()).isEqualTo("4th & 1 at BYU 6");
        assertThat(gameWithLastPlay("72", drives).getLastPlaySituation()).isEqualTo("1st & 10 at BYU 6");
    }

    @Test
    void lastPlayWithoutItsOwnDownHasNone() {
        String kickoff = """
                {"current": {"plays": [
                   {"id": "71", "text": "Kickoff", "start": {"down": 0, "downDistanceText": " & Goal at UGA 35"}}]}}""";

        assertThat(gameWithLastPlay("71", kickoff).getLastPlaySituation()).isNull();
        // The summary can be a play behind the scoreboard.
        assertThat(gameWithLastPlay("72", kickoff).getLastPlaySituation()).isNull();
        assertThat(gameWithLastPlay(null, kickoff).getLastPlaySituation()).isNull();
        // Hockey, soccer and baseball summaries have no drives.
        assertThat(gameWithLastPlay("71", "null").getLastPlaySituation()).isNull();
    }

    private Game gameWithLastPlay(String lastPlayId, String drives) {
        when(restTemplate.getForObject(endsWith("/football/nfl/summary?event=7"), eq(EspnBoxscoreResponse.class)))
                .thenReturn(new JsonMapper().readValue("{\"drives\": %s}".formatted(drives),
                        EspnBoxscoreResponse.class));
        Game game = Game.builder().id(7).gameState(GameState.LIVE).lastPlayId(lastPlayId).build();
        espnService.attachStatsToGame(game, League.NFL);
        return game;
    }

    // Two teams' tables, nested and labelled the way ESPN sends them for college football.
    private static EspnBoxscoreResponse boxScoreSummary() {
        return new JsonMapper().readValue("""
                {
                  "boxscore": {"players": [
                    {"team": {"id": "194"}, "statistics": [
                      {"name": "passing", "labels": ["C/ATT", "YDS", "AVG", "TD", "INT", "QBR"], "athletes": [
                        {"athlete": {"id": "101", "firstName": "Test", "lastName": "Passer",
                                     "displayName": "Test Passer"},
                         "stats": ["18/22", "249", "11.3", "1", "1", "71.4"]},
                        {"athlete": {"id": "-194", "firstName": "", "lastName": "Team", "displayName": " Team"},
                         "stats": ["0/1", "0", "0.0", "0", "0", "--"]}],
                       "totals": ["18/23", "249", "10.8", "1", "1", "--"]},
                      {"name": "interceptions", "labels": ["INT", "YDS", "TD"], "athletes": [], "totals": []}]},
                    {"team": {"id": "130"}, "statistics": [
                      {"name": "rushing", "labels": ["CAR", "YDS", "AVG", "TD", "LONG"], "athletes": [
                        {"athlete": {"id": "202", "firstName": "Test", "lastName": "Rusher",
                                     "displayName": "Test Rusher"},
                         "stats": ["17", "120", "7.1", "0", "41"]}]}]}
                  ]}
                }
                """, EspnBoxscoreResponse.class);
    }

    // A summary with one leader, for a game in this ESPN state. Only the fields the
    // mapper reads, nested the way ESPN nests them.
    private void summary(String state) {
        EspnBoxscoreResponse summary = new JsonMapper().readValue("""
                {
                  "header": {"competitions": [{"status": {"type": {"state": "%s"}}}]},
                  "leaders": [
                    {"team": {"id": "21"}, "leaders": [
                      {"name": "passingYards", "displayName": "Passing Yards", "leaders": [
                        {"value": 3512, "displayValue": "3512 YDS, 28 TD",
                         "athlete": {"fullName": "Test Passer", "shortName": "T. Passer"}}]},
                      {"name": "rushingYards", "displayName": "Rushing Yards", "leaders": []}]},
                    {"team": {"id": "34"}}
                  ]
                }
                """.formatted(state), EspnBoxscoreResponse.class);
        when(restTemplate.getForObject(endsWith("/football/nfl/summary?event=7"), eq(EspnBoxscoreResponse.class)))
                .thenReturn(summary);
    }
}
