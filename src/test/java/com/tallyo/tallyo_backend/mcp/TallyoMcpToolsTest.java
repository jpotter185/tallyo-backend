package com.tallyo.tallyo_backend.mcp;

import com.tallyo.tallyo_backend.dto.InjuryReportResponse;
import com.tallyo.tallyo_backend.dto.TeamInjuryReportResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.InvalidRequestException;
import com.tallyo.tallyo_backend.service.CalendarService;
import com.tallyo.tallyo_backend.service.GameService;
import com.tallyo.tallyo_backend.service.InjuryService;
import com.tallyo.tallyo_backend.service.StandingsService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TallyoMcpToolsTest {

    private final GameService gameService = mock(GameService.class);
    private final InjuryService injuryService = mock(InjuryService.class);
    private final TallyoMcpTools tools = new TallyoMcpTools(gameService, mock(CalendarService.class),
            mock(StandingsService.class), injuryService);

    private static final Team BUF = team(1, "BUF");
    private static final Team HOU = team(2, "HOU");
    private static final Team DET = team(3, "DET");

    @Test
    void findGamesSaysHowManyMatchedWhenThereAreMoreThanReturned() {
        found(30, game(1, "2026-09-13T17:00:00Z", BUF, HOU, 1), game(2, "2026-09-18T00:15:00Z", DET, BUF, 1));

        GameSearchResult result = tools.findGames("nfl", 2026, 2, null, null, " Bills ", 2, null);

        verify(gameService).searchGames(League.NFL, 2026, 2, 0, "", "America/New_York", "Bills", 2);
        assertThat(result.games()).extracting(GameSummary::id).containsExactly("1", "2");
        assertThat(result.matched()).isEqualTo(30);
        assertThat(result.returned()).isEqualTo(2);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void limitIsClamped() {
        found(1, game(1, "2026-09-13T17:00:00Z", BUF, HOU, 1));

        for (Integer limit : new Integer[]{null, 0, 10_000}) {
            assertThat(tools.findGames("nfl", null, null, null, null, null, limit, null).truncated()).isFalse();
        }

        InOrder order = inOrder(gameService);
        for (int cap : new int[]{50, 1, 300}) {
            order.verify(gameService).searchGames(League.NFL, 0, 0, 0, "", "America/New_York", "", cap);
        }
    }

    @Test
    void summaryReportsWinnerAndSpreadByAbbreviation() {
        found(3, game(1, "2026-09-13T17:00:00Z", BUF, HOU, 1), game(2, "2026-09-13T17:00:00Z", BUF, HOU, 0),
                game(3, "2026-09-13T17:00:00Z", BUF, HOU, 99));

        List<GameSummary> games = tools.findGames("nfl", 2026, 2, null, null, null, null, null).games();

        GameSummary g = games.get(0);
        assertThat(g.league()).isEqualTo("nfl");
        assertThat(g.start()).isEqualTo("2026-09-13T17:00:00Z");
        assertThat(g.winner()).isEqualTo("BUF");
        assertThat(g.spread()).isEqualTo("HOU -1.5");
        assertThat(g.away()).isEqualTo(new GameSummary.Team("BUF", "BUF Team", "24", "3-0"));
        assertThat(g.home()).isEqualTo(new GameSummary.Team("HOU", "HOU Team", "17", "1-2"));
        assertThat(games.get(1).winner()).isNull();
        assertThat(games.get(2).winner()).isEqualTo("99");
    }

    @Test
    void leagueCodesAreCaseInsensitiveAndUnknownOnesExplainTheChoices() {
        assertThat(TallyoMcpTools.league("NFL")).isEqualTo(League.NFL);
        assertThat(TallyoMcpTools.league(" mlb ")).isEqualTo(League.MLB);
        assertThatThrownBy(() -> TallyoMcpTools.league("xfl"))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("nfl, cfb, nhl, mls, mlb, or cbb");
    }

    @Test
    void gameDetailsRejectsNonNumericIds() {
        assertThatThrownBy(() -> tools.getGameDetails("abc"))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("numeric");
    }

    @Test
    void injuriesFilterByTeamAndExplainMissingData() {
        TeamInjuryReportResponse kc = TeamInjuryReportResponse.builder().abbreviation("KC").build();
        TeamInjuryReportResponse buf = TeamInjuryReportResponse.builder().abbreviation("BUF").build();
        when(injuryService.getInjuries(League.NFL))
                .thenReturn(new InjuryReportResponse("nfl", "2026-09-30T12:00:00Z", List.of(kc, buf)));

        assertThat(tools.getInjuries("nfl", "kc").getTeams()).containsExactly(kc);
        assertThat(tools.getInjuries("nfl", null).getTeams()).hasSize(2);
        assertThatThrownBy(() -> tools.getInjuries("nfl", "XYZ"))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("[BUF, KC]");

        when(injuryService.getInjuries(League.NFL)).thenReturn(new InjuryReportResponse("nfl", null, List.of()));
        assertThatThrownBy(() -> tools.getInjuries("nfl", "KC"))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("No injury data");
    }

    // ---- helpers ----

    /** The search returns these games out of {@code total} matches. */
    private void found(long total, Game... games) {
        when(gameService.searchGames(eq(League.NFL), anyInt(), anyInt(), anyInt(), anyString(), anyString(),
                anyString(), anyInt()))
                .thenReturn(new PageImpl<>(List.of(games), PageRequest.of(0, games.length), total));
    }

    private static Game game(int id, String start, Team away, Team home, int winner) {
        return Game.builder().id(id).league(League.NFL).isoDate(Instant.parse(start)).gameStatus("STATUS_FINAL")
                .awayTeam(away).awayScore("24").awayRecordAtTimeOfGame("3-0")
                .homeTeam(home).homeScore("17").homeRecordAtTimeOfGame("1-2")
                .winner(winner).spreadText(home.getAbbreviation() + " -1.5").build();
    }

    private static Team team(int id, String abbreviation) {
        return Team.builder().teamKey(new TeamKey(id, League.NFL)).abbreviation(abbreviation)
                .name(abbreviation + " Team").build();
    }
}
