package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnApiProperties;
import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.dto.StatLeaderResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnBoxScoreMapper;
import com.tallyo.tallyo_backend.mapper.EspnGameMapper;
import com.tallyo.tallyo_backend.mapper.EspnPlayByPlayMapper;
import com.tallyo.tallyo_backend.mapper.EspnSummaryDetailsMapper;
import com.tallyo.tallyo_backend.mapper.GameDetailsMapper;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** With real ESPN answers and mappers, so this covers what an opened basketball game shows. */
class OpenedGameServiceTest {

    private static final int BUTLER = 2086;
    private static final int UCONN = 41;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final Clock clock = mock(Clock.class);
    private Instant now = Instant.parse("2027-01-02T20:00:00Z");
    private final OpenedGameService service = service(new GameDetailsMapper());

    private OpenedGameService service(GameDetailsMapper detailsMapper) {
        return new OpenedGameService(
                new EspnService(restTemplate, new EspnApiProperties(), new EspnGameMapper(), new EspnBoxScoreMapper(),
                        new EspnSummaryDetailsMapper()),
                new EspnPlayByPlayMapper(), detailsMapper, clock);
    }

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenAnswer(invocation -> now);
    }

    @Test
    void finishedGameHasItsStatsLeadersPlayersAndPlays() {
        espnAnswers(summary("cbb"));

        GameDetailsResponse details = service.getDetails(game(GameState.FINAL));

        assertThat(details.getStats().getHomeStats()).containsEntry("totalRebounds", "30");
        assertThat(details.getStats().getAwayStats())
                .containsEntry("fieldGoalsMade-fieldGoalsAttempted", "24-48");
        assertThat(details.getLeaders()).extracting(StatLeaderResponse::getName)
                .containsExactly("points", "points", "rebounds", "rebounds", "assists", "assists");
        assertThat(details.getSeasonLeaders()).isEmpty();
        assertThat(details.getPlayers()).hasSize(2).first().satisfies(table -> {
            assertThat(table.getTeamId()).isEqualTo(UCONN);
            assertThat(table.getLabels()).startsWith("MIN", "PTS", "FG");
            assertThat(table.getTotals()).startsWith("", "72", "24-48");
            assertThat(table.getPlayers().get(0).getPosition()).isEqualTo("F");
            assertThat(table.getPlayers().get(0).getStarter()).isTrue();
        });
        // ESPN's list ends on a sure win.
        assertThat(details.getHomeWinPercentage()).isNull();
        // They'd repeat the play by play.
        assertThat(details.getScoringPlays()).isEmpty();
        assertThat(service.getPlays(game(GameState.FINAL)).getPeriods()).extracting(period -> period.getLabel())
                .containsExactly("1st", "2nd");
        verifyRequests(1);
    }

    @Test
    void liveGameHasTheChanceToWin() {
        ObjectNode summary = summary("cbb");
        summary.putArray("winprobability").addObject().put("homeWinPercentage", 0.41);
        espnAnswers(summary);

        GameDetailsResponse details = service.getDetails(game(GameState.LIVE));

        assertThat(details.getHomeWinPercentage()).isEqualTo("0.4100");
        assertThat(details.getAwayWinPercentage()).isEqualTo("0.5900");
    }

    // ESPN's summary has season averages in the same places until the game starts.
    @Test
    void gameThatHasNotStartedHasSeasonLeadersOnly() {
        espnAnswers(summary("cbb-pregame"));

        GameDetailsResponse details = service.getDetails(game(GameState.SCHEDULED));

        assertThat(details.getSeasonLeaders()).extracting(StatLeaderResponse::getName).containsExactly(
                "pointsPerGame", "pointsPerGame", "reboundsPerGame", "reboundsPerGame",
                "assistsPerGame", "assistsPerGame");
        assertThat(details.getLeaders()).isEmpty();
        assertThat(details.getStats()).isNull();
        assertThat(service.getPlays(game(GameState.SCHEDULED)).getPeriods()).isEmpty();
    }

    @Test
    void liveGameWhoseSummaryHasNotCaughtUpHasNoStats() {
        espnAnswers(summary("cbb-pregame"));

        GameDetailsResponse details = service.getDetails(game(GameState.LIVE));

        assertThat(details.getStats()).isNull();
        assertThat(details.getLeaders()).isEmpty();
        assertThat(details.getSeasonLeaders()).isEmpty();
    }

    @Test
    void everyoneWithTheGameOpenSharesOneRequest() {
        CountDownLatch answer = new CountDownLatch(1);
        when(restTemplate.getForObject(anyString(), any())).thenAnswer(invocation -> {
            answer.await();
            return JSON.treeToValue(summary("cbb"), EspnBoxscoreResponse.class);
        });

        List<CompletableFuture<?>> requests = IntStream.range(0, 10)
                .<CompletableFuture<?>>mapToObj(i -> CompletableFuture.supplyAsync(
                        () -> i % 2 == 0 ? service.getDetails(game(GameState.LIVE)) : service.getPlays(game(GameState.LIVE)),
                        task -> new Thread(task).start()))
                .toList();
        answer.countDown();
        requests.forEach(CompletableFuture::join);

        verifyRequests(1);
    }

    @Test
    void detailsAreReadAgainAsOftenAsTheGameNeeds() {
        espnAnswers(summary("cbb"));
        readAgainAfter(game(GameState.LIVE), OpenedGameService.LIVE_LIFETIME);

        // ESPN can still be adding the last plays.
        Game justFinal = game(GameState.FINAL);
        justFinal.setFinalSince(now);
        readAgainAfter(justFinal, OpenedGameService.UNSETTLED_LIFETIME);

        now = now.plus(LiveGameService.FINAL_SETTLE_WINDOW).plusSeconds(1);
        readAgainAfter(justFinal, OpenedGameService.FINAL_LIFETIME);

        readAgainAfter(game(GameState.CANCELED), OpenedGameService.SCHEDULED_LIFETIME);
    }

    private void readAgainAfter(Game game, Duration lifetime) {
        org.mockito.Mockito.clearInvocations(restTemplate);
        service.getDetails(game);
        now = now.plus(lifetime).minusSeconds(1);
        service.getDetails(game);
        verifyRequests(1);
        now = now.plusSeconds(1);
        service.getDetails(game);
        verifyRequests(2);
        now = now.plus(Duration.ofDays(1));
    }

    // The page stops asking once the game is final, so what it gets then has to have the last plays.
    @Test
    void gameThatStartsOrEndsIsReadAgainAtOnce() {
        espnAnswers(summary("cbb"));

        service.getDetails(game(GameState.SCHEDULED));
        service.getDetails(game(GameState.LIVE));
        service.getPlays(game(GameState.FINAL));

        verifyRequests(3);
    }

    @Test
    void failureKeepsTheOlderDetailsAndLeavesEspnAloneForAWhile() {
        espnAnswers(summary("cbb"));
        service.getDetails(game(GameState.LIVE));
        now = now.plus(OpenedGameService.LIVE_LIFETIME);
        when(restTemplate.getForObject(anyString(), any())).thenThrow(new ResourceAccessException("timeout"));

        assertThat(service.getDetails(game(GameState.LIVE)).getPlayers()).isNotEmpty();
        assertThat(service.getPlays(game(GameState.LIVE)).getPeriods()).isNotEmpty();

        verifyRequests(2);
    }

    @Test
    void failureWithNothingOlderIsAnError() {
        when(restTemplate.getForObject(anyString(), any())).thenThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.getDetails(game(GameState.LIVE))).isInstanceOf(RestClientException.class);
        assertThatThrownBy(() -> service.getPlays(game(GameState.LIVE))).isInstanceOf(RestClientException.class);

        verifyRequests(1);
    }

    // Otherwise a slow ESPN holds up a request for everyone with a game open, and football is served by the same threads.
    @Test
    void whileOneRequestReadsNewDetailsTheOthersGetTheOlderOnes() throws Exception {
        espnAnswers(summary("cbb"));
        GameDetailsResponse older = service.getDetails(game(GameState.LIVE));
        now = now.plus(OpenedGameService.LIVE_LIFETIME);
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            asked.countDown();
            answer.await();
            return JSON.treeToValue(summary("cbb"), EspnBoxscoreResponse.class);
        }).when(restTemplate).getForObject(anyString(), any());
        CompletableFuture<GameDetailsResponse> first =
                CompletableFuture.supplyAsync(() -> service.getDetails(game(GameState.LIVE)));
        asked.await();

        assertThat(CompletableFuture.supplyAsync(() -> service.getDetails(game(GameState.LIVE)))
                .get(5, TimeUnit.SECONDS)).isSameAs(older);

        answer.countDown();
        assertThat(first.join()).isNotSameAs(older);
        verifyRequests(2);
    }

    @Test
    void answerThatCannotBeUsedLeavesEspnAloneForAWhileToo() {
        espnAnswers(summary("cbb"));
        GameDetailsMapper failing = mock(GameDetailsMapper.class);
        when(failing.toResponse(any(), any())).thenThrow(new IllegalStateException("unexpected"));
        OpenedGameService service = service(failing);

        assertThatThrownBy(() -> service.getDetails(game(GameState.LIVE))).isInstanceOf(RestClientException.class);
        assertThatThrownBy(() -> service.getDetails(game(GameState.LIVE))).isInstanceOf(RestClientException.class);

        verifyRequests(1);
    }

    @Test
    void answerWithoutABoxScoreKeepsTheOlderOne() {
        espnAnswers(summary("cbb"));
        service.getDetails(game(GameState.LIVE));
        now = now.plus(OpenedGameService.LIVE_LIFETIME);
        espnAnswers(JSON.createObjectNode());

        assertThat(service.getDetails(game(GameState.LIVE)).getPlayers()).isNotEmpty();
        assertThat(service.getPlays(game(GameState.LIVE)).getPeriods()).isNotEmpty();
    }

    // A save of the stored game would store whatever is attached to it.
    @Test
    void storedGameIsLeftAsItIs() {
        espnAnswers(summary("cbb"));
        Game game = game(GameState.LIVE);

        service.getDetails(game);

        assertThat(game.getStats()).isNull();
        assertThat(game.getPlayers()).isNull();
        assertThat(game.getLeaders()).isNull();
    }

    @Test
    void playsOfAGameThatHasNotStartedCostNoRequest() {
        service.getPlays(game(GameState.SCHEDULED));

        verifyNoInteractions(restTemplate);
    }

    private static Game game(GameState state) {
        return Game.builder().id(401920583).league(League.CBB).gameState(state)
                .homeTeam(team(BUTLER)).awayTeam(team(UCONN)).build();
    }

    private static Team team(int id) {
        return Team.builder().teamKey(new TeamKey(id, League.CBB)).build();
    }

    private void espnAnswers(ObjectNode summary) {
        org.mockito.Mockito.doReturn(JSON.treeToValue(summary, EspnBoxscoreResponse.class))
                .when(restTemplate).getForObject(anyString(), any());
    }

    private void verifyRequests(int count) {
        verify(restTemplate, times(count)).getForObject(anyString(), any());
    }

    private static ObjectNode summary(String name) {
        try (InputStream in = OpenedGameServiceTest.class.getResourceAsStream("/espn/" + name + "-summary.json")) {
            return (ObjectNode) JSON.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(name, e);
        }
    }
}
