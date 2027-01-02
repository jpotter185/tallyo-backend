package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.repository.GameRepository;
import com.tallyo.tallyo_backend.repository.TeamRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ScoreUpdateServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-02T20:00:00Z");
    private static final Instant TIPOFF = Instant.parse("2027-01-02T19:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 2);

    private final GameRepository gameRepository = mock(GameRepository.class);
    private final EspnService espnService = mock(EspnService.class);
    private final LiveOddsService liveOddsService = mock(LiveOddsService.class);
    private final PlayByPlayService playByPlayService = mock(PlayByPlayService.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final GameWriter gameWriter = new GameWriter(gameRepository, mock(TeamRepository.class),
            new TransactionTemplate(mock(PlatformTransactionManager.class)));
    private final ScoreUpdateService scores =
            new ScoreUpdateService(gameRepository, espnService, liveOddsService, gameWriter, clock);
    private final LiveGameService liveGames = new LiveGameService(gameRepository, espnService, liveOddsService,
            playByPlayService, gameWriter, clock);

    @BeforeEach
    void gamesAreOn() {
        when(gameRepository.findStartsNeedingUpdate("CBB")).thenReturn(List.of(TIPOFF));
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("NFL", "CBB"));
        when(espnService.fetchGames(eq(League.NFL), any(), any())).thenReturn(List.of(game(1000, League.NFL)));
    }

    // The reason basketball has a job of its own: a Saturday has about 60 games on at once.
    @Test
    void oneScoreboardAndOneOddsRequestCoverEveryGame() {
        List<Game> games = IntStream.range(0, 60).mapToObj(id -> game(id, League.CBB)).toList();
        when(espnService.fetchGames(League.CBB, TODAY, TODAY)).thenReturn(games);

        scores.updateScores();

        assertThat(saved()).hasSize(60);
        verify(espnService).fetchGames(League.CBB, TODAY, TODAY);
        verify(liveOddsService).attachOdds(games, League.CBB, TODAY, TODAY);
        verifyNoMoreInteractions(espnService, liveOddsService);
    }

    @Test
    void espnIsNotAskedWhenNoGameIsOn() {
        when(gameRepository.findStartsNeedingUpdate("CBB")).thenReturn(List.of());

        scores.updateScores();

        verifyNoInteractions(espnService, liveOddsService);
    }

    // ESPN lists a game on its Eastern day. Both days have a game on shortly after midnight.
    @Test
    void onlyTheDaysWithAGameOnAreRead() {
        when(gameRepository.findStartsNeedingUpdate("CBB")).thenReturn(List.of(
                Instant.parse("2027-01-03T05:30:00Z"), Instant.parse("2027-01-03T04:00:00Z")));

        scores.updateScores();

        verify(espnService).fetchGames(League.CBB, TODAY, TODAY.plusDays(1));
    }

    @Test
    void finishedGameIsSavedUntilItsResultSettles() {
        Game justFinal = finalGame(1);
        Game settling = finalGame(2);
        Game settled = finalGame(3);
        Game confirmed = finalGame(4);
        when(espnService.fetchGames(League.CBB, TODAY, TODAY))
                .thenReturn(List.of(justFinal, settling, settled, confirmed));
        Instant recent = NOW.minusSeconds(60);
        when(gameRepository.findStoredGames(any())).thenReturn(List.of(
                new StoredGame(1, GameState.LIVE, false, null, "DUKE -3.5", false),
                new StoredGame(2, GameState.FINAL, true, recent, null, false),
                new StoredGame(3, GameState.FINAL, true, NOW.minus(LiveGameService.FINAL_SETTLE_WINDOW), null, false),
                // Saved by the schedule refresh, which the daily check reads again.
                new StoredGame(4, GameState.FINAL, true, null, null, false)));

        scores.updateScores();

        assertThat(saved()).containsExactly(justFinal, settling);
        assertThat(justFinal.getFinalSince()).isEqualTo(NOW);
        assertThat(settling.getFinalSince()).isEqualTo(recent);
    }

    @Test
    void liveGameKeepsItsLineFromBeforeTheGame() {
        Game live = game(1, League.CBB);
        when(espnService.fetchGames(League.CBB, TODAY, TODAY)).thenReturn(List.of(live));
        when(gameRepository.findStoredGames(any())).thenReturn(List.of(
                new StoredGame(1, GameState.SCHEDULED, false, null, "DUKE -3.5", false)));

        scores.updateScores();

        assertThat(live.getSpreadText()).isEqualTo("DUKE -3.5");
    }

    @Test
    void theLiveJobLeavesBasketballAlone() {
        liveGames.updateGamesForToday();

        verify(espnService).fetchGames(eq(League.NFL), any(), any());
        verify(espnService, never()).fetchGames(eq(League.CBB), any(), any());
    }

    @Test
    @Timeout(10)
    void footballDoesNotWaitWhileEspnIsSlowToAnswerForBasketball() throws Exception {
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        when(espnService.fetchGames(League.CBB, TODAY, TODAY)).thenAnswer(invocation -> {
            asked.countDown();
            answer.await();
            return List.of(game(1, League.CBB));
        });

        CompletableFuture<Void> basketball = CompletableFuture.runAsync(scores::updateScores);
        asked.await();
        liveGames.updateGamesForToday();

        assertThat(saved()).extracting(Game::getLeague).containsExactly(League.NFL);
        assertThat(basketball).isNotDone();
        answer.countDown();
        basketball.join();
        assertThat(saved()).extracting(Game::getLeague).containsExactly(League.NFL, League.CBB);
    }

    @Test
    @Timeout(10)
    void footballDoesNotWaitWhileBasketballIsSaved() throws Exception {
        when(espnService.fetchGames(League.CBB, TODAY, TODAY)).thenReturn(List.of(game(1, League.CBB)));
        CountDownLatch saving = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        when(gameRepository.saveAll(argThat((List<Game> games) -> games != null
                && games.stream().anyMatch(game -> game.getLeague() == League.CBB)))).thenAnswer(invocation -> {
            saving.countDown();
            finish.await();
            return List.of();
        });

        CompletableFuture<Void> basketball = CompletableFuture.runAsync(scores::updateScores);
        saving.await();
        liveGames.updateGamesForToday();

        assertThat(saved()).extracting(Game::getLeague).contains(League.NFL);
        assertThat(basketball).isNotDone();
        finish.countDown();
        basketball.join();
    }

    @Test
    void basketballFailingLeavesFootballAlone() {
        when(espnService.fetchGames(League.CBB, TODAY, TODAY)).thenThrow(new ResourceAccessException("timeout"));

        scores.updateScores();
        liveGames.updateGamesForToday();

        assertThat(saved()).extracting(Game::getLeague).containsExactly(League.NFL);
    }

    @SuppressWarnings("unchecked")
    private List<Game> saved() {
        ArgumentCaptor<List<Game>> saved = ArgumentCaptor.forClass(List.class);
        verify(gameRepository, atLeast(0)).saveAll(saved.capture());
        return saved.getAllValues().stream().flatMap(List::stream).toList();
    }

    private static Game game(int id, League league) {
        return Game.builder().id(id).league(league).gameState(GameState.LIVE).isoDate(TIPOFF).build();
    }

    private static Game finalGame(int id) {
        return Game.builder().id(id).league(League.CBB).gameState(GameState.FINAL).finalGame(true).isoDate(TIPOFF)
                .build();
    }
}
