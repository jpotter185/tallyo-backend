package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.PlayByPlayResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.ResourceNotFoundException;
import com.tallyo.tallyo_backend.mapper.EspnPlayByPlayMapper;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlayByPlayServiceTest {

    private final GameRepository gameRepository = mock(GameRepository.class);
    private final EspnService espnService = mock(EspnService.class);
    private final OpenedGameService openedGameService = mock(OpenedGameService.class);
    private final Clock clock = mock(Clock.class);
    private final PlayByPlayService service =
            new PlayByPlayService(gameRepository, espnService, new EspnPlayByPlayMapper(), openedGameService, clock);
    private Instant now = Instant.parse("2027-01-01T02:00:00Z");

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenAnswer(invocation -> now);
    }

    @Test
    void liveGameIsServedFromWhatTheLiveJobRead() {
        Game game = stored(1, GameState.LIVE);
        service.keep(game, League.NHL, summary("Faceoff"));
        assertThat(texts(1)).containsExactly("Faceoff");

        now = now.plusSeconds(20);
        service.keep(game, League.NHL, summary("Faceoff", "Shot", "Goal"));

        assertThat(texts(1)).containsExactly("Faceoff", "Shot", "Goal");
        verifyNoInteractions(espnService, gameRepository);
    }

    // After a restart, or when the live job's own requests fail.
    @Test
    void liveGameThatTheLiveJobIsNotReadingIsFetchedEveryMinuteAndAHalfAtMost() {
        stored(1, GameState.LIVE);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenReturn(summary("Shot"), summary("Shot", "Goal"));

        assertThat(texts(1)).containsExactly("Shot");
        now = now.plus(PlayByPlayService.LIVE_LIFETIME).minusSeconds(1);
        assertThat(texts(1)).containsExactly("Shot");
        now = now.plusSeconds(1);
        assertThat(texts(1)).containsExactly("Shot", "Goal");

        verify(espnService, times(2)).fetchSummaryForGame(1, League.NHL);
    }

    @Test
    void finishedGameIsFetchedOnceAndReusedForHours() {
        stored(1, GameState.FINAL);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenReturn(summary("Game End"));

        texts(1);
        now = now.plus(PlayByPlayService.FINAL_LIFETIME).minusSeconds(1);
        texts(1);
        verify(espnService).fetchSummaryForGame(1, League.NHL);

        now = now.plusSeconds(1);
        texts(1);
        verify(espnService, times(2)).fetchSummaryForGame(1, League.NHL);
    }

    // What was read while it was live can miss the last plays.
    @Test
    void gameThatWentFinalWithoutTheLiveJobIsFetchedAgain() {
        service.keep(stored(1, GameState.LIVE), League.NHL, summary("Shot"));
        stored(1, GameState.FINAL);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenReturn(summary("Shot", "Game End"));

        now = now.plus(PlayByPlayService.LIVE_LIFETIME);

        assertThat(texts(1)).containsExactly("Shot", "Game End");
    }

    @Test
    void requestsTogetherShareOneCall() {
        stored(1, GameState.FINAL);
        CountDownLatch answer = new CountDownLatch(1);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenAnswer(invocation -> {
            answer.await();
            return summary("Game End");
        });

        List<CompletableFuture<List<String>>> requests = IntStream.range(0, 10)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> texts(1), task -> new Thread(task).start()))
                .toList();
        answer.countDown();

        assertThat(requests).allSatisfy(request -> assertThat(request.join()).containsExactly("Game End"));
        verify(espnService).fetchSummaryForGame(1, League.NHL);
    }

    @Test
    void failureIsAnErrorAndEspnIsLeftAloneForAWhile() {
        stored(1, GameState.FINAL);

        assertThatThrownBy(() -> service.getPlays(1)).isInstanceOf(RestClientException.class);
        assertThatThrownBy(() -> service.getPlays(1)).isInstanceOf(RestClientException.class);
        verify(espnService).fetchSummaryForGame(1, League.NHL);

        now = now.plus(PlayByPlayService.RETRY_AFTER);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenReturn(summary("Game End"));
        assertThat(texts(1)).containsExactly("Game End");
    }

    @Test
    void failureKeepsTheOlderPlays() {
        service.keep(stored(1, GameState.LIVE), League.NHL, summary("Shot"));
        now = now.plus(PlayByPlayService.LIVE_LIFETIME);

        assertThat(texts(1)).containsExactly("Shot");
        verify(espnService).fetchSummaryForGame(1, League.NHL);
    }

    @Test
    void summaryThatFailedOrHasNoPlaysKeepsTheOlderOnes() {
        Game game = stored(1, GameState.LIVE);
        service.keep(game, League.NHL, summary("Shot"));

        service.keep(game, League.NHL, null);
        service.keep(game, League.NHL, new EspnBoxscoreResponse());

        assertThat(texts(1)).containsExactly("Shot");
    }

    @Test
    void answerWithoutPlaysKeepsTheOlderOnesWhenFetchedToo() {
        service.keep(stored(1, GameState.LIVE), League.NHL, summary("Shot"));
        now = now.plus(PlayByPlayService.LIVE_LIFETIME);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenReturn(new EspnBoxscoreResponse());

        assertThat(texts(1)).containsExactly("Shot");
    }

    @Test
    void liveGameWithoutAnyPlaysCostsNoCall() {
        service.keep(stored(1, GameState.LIVE), League.NHL, new EspnBoxscoreResponse());

        assertThat(texts(1)).isEmpty();
        verifyNoInteractions(espnService);
    }

    // Right after a restart, a request can ask ESPN just before the live job does.
    @Test
    void slowFetchDoesNotReplaceWhatTheLiveJobReadMeanwhile() {
        Game game = stored(1, GameState.LIVE);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenAnswer(invocation -> {
            service.keep(game, League.NHL, summary("Shot", "Goal"));
            return null;
        });

        assertThat(texts(1)).containsExactly("Shot", "Goal");
        assertThat(texts(1)).containsExactly("Shot", "Goal");
    }

    @Test
    void gameThatHasNotStartedHasNoPlaysAndNoCall() {
        stored(1, GameState.SCHEDULED);

        assertThat(service.getPlays(1).getPeriods()).isEmpty();
        verify(espnService, never()).fetchSummaryForGame(anyInt(), any());
    }

    @Test
    void playsOfALeagueWithDetailsOnDemandComeWithThem() {
        Game game = Game.builder().id(1).league(League.CBB).gameState(GameState.LIVE).build();
        when(gameRepository.findById(1)).thenReturn(Optional.of(game));
        when(openedGameService.getPlays(game)).thenReturn(new PlayByPlayResponse("1", List.of()));

        assertThat(service.getPlays(1).getPeriods()).isEmpty();
        verifyNoInteractions(espnService);
    }

    // Games 1 and 65 would share a lock.
    @Test
    void slowPlaysOfALeagueWithDetailsOnDemandHoldUpNoOtherLeague() throws Exception {
        Game basketball = Game.builder().id(1).league(League.CBB).gameState(GameState.LIVE).build();
        when(gameRepository.findById(1)).thenReturn(Optional.of(basketball));
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        when(openedGameService.getPlays(basketball)).thenAnswer(invocation -> {
            asked.countDown();
            answer.await();
            return new PlayByPlayResponse("1", List.of());
        });
        stored(65, GameState.FINAL);
        when(espnService.fetchSummaryForGame(65, League.NHL)).thenReturn(summary("Game End"));
        CompletableFuture<PlayByPlayResponse> slow = CompletableFuture.supplyAsync(() -> service.getPlays(1));
        asked.await();

        assertThat(CompletableFuture.supplyAsync(() -> texts(65)).get(5, TimeUnit.SECONDS))
                .containsExactly("Game End");

        answer.countDown();
        slow.join();
    }

    @Test
    void unknownGameIsNotFoundAndNotAskedFor() {
        assertThatThrownBy(() -> service.getPlays(404)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(espnService);
    }

    @Test
    void theGameReadLongestAgoIsDroppedWhenThereAreTooMany() {
        for (int id = 0; id < PlayByPlayService.MAX_GAMES; id++) {
            service.keep(stored(id, GameState.FINAL), League.NHL, summary("Game " + id));
        }
        texts(0);

        service.keep(stored(1000, GameState.FINAL), League.NHL, summary("One more"));

        texts(0);
        verifyNoInteractions(espnService);
        when(espnService.fetchSummaryForGame(1, League.NHL)).thenReturn(summary("Again"));
        assertThat(texts(1)).containsExactly("Again");
    }

    private Game stored(int id, GameState state) {
        Game game = Game.builder().id(id).league(League.NHL).gameState(state).build();
        when(gameRepository.findById(id)).thenReturn(Optional.of(game));
        return game;
    }

    private List<String> texts(int gameId) {
        PlayByPlayResponse plays = service.getPlays(gameId);
        return plays.getPeriods().stream()
                .flatMap(period -> period.getGroups().stream())
                .flatMap(group -> group.getPlays().stream())
                .map(play -> play.getText())
                .toList();
    }

    private static EspnBoxscoreResponse summary(String... texts) {
        var plays = JsonMapper.shared().createArrayNode();
        for (String text : texts) {
            plays.addObject().put("text", text).putObject("period").put("number", 1);
        }
        EspnBoxscoreResponse summary = new EspnBoxscoreResponse();
        summary.setPlays(plays);
        return summary;
    }
}
