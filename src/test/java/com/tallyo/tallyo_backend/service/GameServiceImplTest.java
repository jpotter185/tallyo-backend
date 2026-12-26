package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.entity.GameStatKey;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.repository.GameRepository;
import com.tallyo.tallyo_backend.repository.TeamRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GameServiceImplTest {

    private final GameRepository gameRepository = mock(GameRepository.class);
    private final EspnService espnService = mock(EspnService.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final SeasonLeaderService seasonLeaderService = mock(SeasonLeaderService.class);
    private final GameServiceImpl service = new GameServiceImpl(gameRepository, espnService,
            new TransactionTemplate(mock(PlatformTransactionManager.class)), teamRepository, seasonLeaderService);

    @Test
    void backfillOfOlderGameKeepsStoredTeamRow() {
        Instant oldStart = Instant.parse("2023-10-01T17:00:00Z");
        // A scheduled game counts: it was fetched with the current record.
        Instant storedStart = Instant.now().plus(java.time.Duration.ofDays(7));
        Team storedHome = team(10, "12-2", "3");
        Game old = Game.builder().id(1).league(League.NFL).isoDate(oldStart)
                .homeTeam(team(10, "2-2", "17")).awayTeam(team(20, "1-3", "10")).build();
        when(gameRepository.findLatestHomeGameTimes(eq(League.NFL), any()))
                .thenReturn(List.<Object[]>of(new Object[]{10, storedStart}));
        when(teamRepository.findAllById(any())).thenReturn(List.of(storedHome));

        service.keepCurrentTeams(List.of(old));

        assertThat(old.getHomeTeam()).isSameAs(storedHome);
        assertThat(old.getHomeTeam().getRecord()).isEqualTo("12-2");
        // No newer stored game for the away team: the mapped team is written.
        assertThat(old.getAwayTeam().getRecord()).isEqualTo("1-3");
    }

    @Test
    void liveGameAlwaysUpdatesTeamRow() {
        Game live = Game.builder().id(1).league(League.NFL).isoDate(Instant.now().minusSeconds(3600))
                .homeTeam(team(10, "12-3", "28")).awayTeam(team(20, "7-8", "14")).build();
        Team mappedHome = live.getHomeTeam();

        service.keepCurrentTeams(List.of(live));

        assertThat(live.getHomeTeam()).isSameAs(mappedHome);
        verify(gameRepository, never()).findLatestHomeGameTimes(any(), any());
        verifyNoInteractions(teamRepository);
    }

    @Test
    void newestGameInBatchSetsTeamRow() {
        Game week1 = Game.builder().id(1).league(League.NFL).isoDate(Instant.parse("2026-09-07T17:00:00Z"))
                .homeTeam(team(10, "1-0", "20")).awayTeam(team(20, "0-1", "10")).build();
        Game week2 = Game.builder().id(2).league(League.NFL).isoDate(Instant.parse("2026-09-14T17:00:00Z"))
                .homeTeam(team(30, "0-2", "7")).awayTeam(team(10, "2-0", "24")).build();

        // Saved in reverse order: the last merge would otherwise win.
        service.keepCurrentTeams(List.of(week2, week1));

        assertThat(week1.getHomeTeam()).isSameAs(week2.getAwayTeam());
        assertThat(week1.getHomeTeam().getRecord()).isEqualTo("2-0");
    }

    private Team team(int id, String record, String score) {
        return Team.builder().teamKey(new TeamKey(id, League.NFL)).record(record).score(score).build();
    }

    @Test
    void noLiveGamesMakesNoEspnCalls() {
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of());

        service.updateGamesForToday();

        verifyNoInteractions(espnService);
    }

    @Test
    void onlyLeaguesWithLiveGamesAreFetched() {
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("MLB"));
        when(espnService.fetchGames(any(League.class), anyString(), anyString(), anyBoolean()))
                .thenReturn(List.of());

        service.updateGamesForToday();

        verify(espnService).fetchGames(eq(League.MLB), anyString(), anyString(), eq(false));
        verify(espnService, never()).fetchGames(eq(League.NFL), anyString(), anyString(), anyBoolean());
    }

    @Test
    void retiredLeagueIsNeverPolled() {
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("WORLD_CUP"));

        service.updateGamesForToday();

        verifyNoInteractions(espnService);
    }

    @Test
    void retiredLeagueIsHiddenButStillStorable() {
        assertThat(League.active()).doesNotContain(League.WORLD_CUP).contains(League.NFL, League.MLB);
        assertThat(League.valueOf("WORLD_CUP").isRetired()).isTrue();
        org.junit.jupiter.api.Assertions.assertThrows(
                com.tallyo.tallyo_backend.exception.InvalidRequestException.class,
                () -> service.updateGames(League.WORLD_CUP, 2026, false));
        verifyNoInteractions(espnService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void summariesOnlyFetchedForLiveOrNewlyFinalGames() {
        Game live = game(1, "STATUS_IN_PROGRESS", false);
        Game justFinished = game(2, "STATUS_FINAL", true);
        Game alreadyFinal = game(3, "STATUS_FINAL", true);
        Game scheduled = game(4, "STATUS_SCHEDULED", false);
        Game finalWithoutStats = game(5, "STATUS_FINAL", true);
        Game storedFinal = game(3, "STATUS_FINAL", true);
        storedFinal.addStats(List.of(GameStat.builder()
                .key(new GameStatKey(3, 10, "hits")).statValue("8").build()));
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("MLB"));
        when(espnService.fetchGames(eq(League.MLB), anyString(), anyString(), eq(false)))
                .thenReturn(List.of(live, justFinished, alreadyFinal, scheduled, finalWithoutStats));
        when(gameRepository.findAllById(any())).thenReturn(List.of(
                game(1, "STATUS_IN_PROGRESS", false),
                game(2, "STATUS_IN_PROGRESS", false),
                storedFinal,
                game(4, "STATUS_SCHEDULED", false),
                game(5, "STATUS_FINAL", true)));

        service.updateGamesForToday();

        verify(espnService).attachStatsToGame(live, League.MLB);
        verify(espnService).attachStatsToGame(justFinished, League.MLB);
        verify(espnService, never()).attachStatsToGame(alreadyFinal, League.MLB);
        verify(espnService, never()).attachStatsToGame(scheduled, League.MLB);
        verify(espnService).attachStatsToGame(finalWithoutStats, League.MLB);

        ArgumentCaptor<List<Game>> saved = ArgumentCaptor.forClass(List.class);
        verify(gameRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).containsExactly(live, justFinished, scheduled, finalWithoutStats);
    }

    @Test
    void staleScheduledGamesAreDeletedAfterTheirChildRows() {
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(game(1, "STATUS_SCHEDULED", false)), List.of()));
        when(gameRepository.findStaleScheduledGameIds(eq(League.MLB), any(), any(), eq(List.of(1))))
                .thenReturn(List.of(99));

        service.refreshSchedulesDaily();

        InOrder order = inOrder(gameRepository);
        order.verify(gameRepository).deleteStatsByGameIds(List.of(99));
        order.verify(gameRepository).deleteLeadersByGameIds(List.of(99));
        order.verify(gameRepository).deleteScoringPlaysByGameIds(List.of(99));
        order.verify(gameRepository).deletePlayersByGameIds(List.of(99));
        order.verify(gameRepository).deleteOddsByGameIds(List.of(99));
        order.verify(gameRepository).deleteGamesByIds(List.of(99));
    }

    @Test
    void scheduleRefreshUpdatesSeasonLeadersAndOneLeagueFailingLeavesTheRest() {
        service.clock = Clock.fixed(Instant.parse("2026-12-26T09:00:00Z"), ZoneOffset.UTC);
        List<Game> nfl = List.of(game(1, "STATUS_SCHEDULED", false));
        List<Game> nhl = List.of(game(2, "STATUS_SCHEDULED", false));
        when(espnService.fetchScheduleForRange(eq(League.NFL), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(nfl, List.of()));
        when(espnService.fetchScheduleForRange(eq(League.NHL), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(nhl, List.of()));
        org.mockito.Mockito.doThrow(new IllegalStateException("db"))
                .when(seasonLeaderService).refresh(eq(League.NFL), any(), any());

        service.refreshSchedulesDaily();

        verify(seasonLeaderService).refresh(League.NFL, nfl, service.clock.instant());
        verify(seasonLeaderService).refresh(League.NHL, nhl, service.clock.instant());
    }

    @Test
    void noStaleGamesDeletesNothing() {
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(game(1, "STATUS_SCHEDULED", false)), List.of()));
        when(gameRepository.findStaleScheduledGameIds(any(), any(), any(), any())).thenReturn(List.of());

        service.refreshSchedulesDaily();

        verify(gameRepository, never()).deleteStatsByGameIds(anyList());
        verify(gameRepository, never()).deleteGamesByIds(anyList());
    }

    @Test
    void scheduleWindowIsRollingAndCrossesTheYearBoundary() {
        service.clock = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC);

        service.refreshSchedulesDaily();

        verify(espnService).fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 14), LocalDate.of(2027, 6, 19));
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedDaySavesTheOtherDaysButSkipsPruning() {
        Game fetched = game(1, "STATUS_SCHEDULED", false);
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(fetched), List.of(LocalDate.of(2027, 1, 3))));

        service.refreshSchedulesDaily();

        ArgumentCaptor<List<Game>> saved = ArgumentCaptor.forClass(List.class);
        verify(gameRepository, org.mockito.Mockito.atLeastOnce()).saveAll(saved.capture());
        assertThat(saved.getAllValues()).contains(List.of(fetched));
        verify(gameRepository, never()).findStaleScheduledGameIds(eq(League.MLB), any(), any(), any());
        verify(gameRepository, never()).deleteGamesByIds(anyList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void stuckUnfinishedGameIsRefetchedFromItsEasternScoreboardDay() {
        // Monday night kickoff: Nov 24 01:15 UTC is Nov 23 on ESPN's scoreboard.
        Game stuck = Game.builder().id(7).league(League.NFL).gameStatus("STATUS_DELAYED")
                .finalGame(false).isoDate(Instant.parse("2026-11-24T01:15:00Z")).build();
        Game nowFinal = Game.builder().id(7).league(League.NFL).gameStatus("STATUS_FINAL")
                .finalGame(true).isoDate(stuck.getIsoDate()).build();
        Game otherGameThatDay = Game.builder().id(8).league(League.NFL).gameStatus("STATUS_FINAL")
                .finalGame(true).isoDate(stuck.getIsoDate()).build();
        when(gameRepository.findUnfinishedStartedGames(any(), any())).thenReturn(List.of(stuck));
        when(espnService.fetchGames(League.NFL, "20261123", "20261123", false))
                .thenReturn(List.of(otherGameThatDay, nowFinal));
        when(gameRepository.findAllById(List.of(7L))).thenReturn(List.of(stuck));

        service.refreshSchedulesDaily();

        verify(espnService).attachStatsToGame(nowFinal, League.NFL);
        verify(espnService, never()).attachStatsToGame(otherGameThatDay, League.NFL);
        ArgumentCaptor<List<Game>> saved = ArgumentCaptor.forClass(List.class);
        verify(gameRepository, org.mockito.Mockito.atLeastOnce()).saveAll(saved.capture());
        assertThat(saved.getAllValues()).contains(List.of(nowFinal));
    }

    @Test
    void noUnfinishedGamesMakesNoScoreboardCalls() {
        when(gameRepository.findUnfinishedStartedGames(any(), any())).thenReturn(List.of());

        service.refreshSchedulesDaily();

        verify(espnService, never()).fetchGames(any(League.class), anyString(), anyString(), anyBoolean());
    }

    // Scheduled jobs run on a pool, so the live job and the schedule refresh can overlap.
    // The schedule refresh may fetch from ESPN meanwhile, but must not save games while a
    // live update is mid-save (it could overwrite a just-started game with its bare copy).
    @Test
    @SuppressWarnings("unchecked")
    void scheduleRefreshWaitsForLiveUpdateToFinishSaving() throws Exception {
        Game live = game(1, "STATUS_IN_PROGRESS", false);
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("MLB"));
        when(espnService.fetchGames(any(League.class), anyString(), anyString(), anyBoolean()))
                .thenReturn(List.of(live));
        when(espnService.fetchScheduleForRange(any(League.class), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(), List.of()));
        java.util.concurrent.CountDownLatch liveSaving = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseLive = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger scheduleSaves = new java.util.concurrent.atomic.AtomicInteger();
        when(gameRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<Game> games = invocation.getArgument(0);
            if (games.contains(live)) {
                liveSaving.countDown();
                assertThat(releaseLive.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            } else {
                scheduleSaves.incrementAndGet();
            }
            return games;
        });

        Thread liveJob = new Thread(service::updateGamesForToday);
        liveJob.start();
        assertThat(liveSaving.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        Thread scheduleJob = new Thread(service::refreshSchedulesDaily);
        scheduleJob.start();

        verify(espnService, org.mockito.Mockito.timeout(5000))
                .fetchScheduleForRange(eq(League.active().get(0)), any(), any());
        Thread.sleep(200);
        assertThat(scheduleSaves.get()).isZero();

        releaseLive.countDown();
        liveJob.join(5000);
        scheduleJob.join(5000);
        assertThat(scheduleSaves.get()).isEqualTo(League.active().size());
    }

    private Game game(int id, String status, boolean finalGame) {
        return Game.builder().id(id).league(League.MLB).gameStatus(status).finalGame(finalGame).build();
    }
}
