package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.dto.UnconfirmedFinal;
import com.tallyo.tallyo_backend.dto.UnreadRanking;
import com.tallyo.tallyo_backend.dto.UnreadStatTotals;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.GamePlayerKey;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.entity.GameStatKey;
import com.tallyo.tallyo_backend.entity.ScoringPlay;
import com.tallyo.tallyo_backend.entity.ScoringPlayKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import com.tallyo.tallyo_backend.repository.GameRepository;
import com.tallyo.tallyo_backend.repository.TeamRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GameUpdateTest {

    private final GameRepository gameRepository = mock(GameRepository.class);
    private final EspnService espnService = mock(EspnService.class);
    private final LiveOddsService liveOddsService = mock(LiveOddsService.class);
    private final PlayByPlayService playByPlayService = mock(PlayByPlayService.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final SeasonLeaderService seasonLeaderService = mock(SeasonLeaderService.class);
    private final TransactionTemplate transactionTemplate =
            new TransactionTemplate(mock(PlatformTransactionManager.class));
    private Clock time = Clock.systemDefaultZone();
    // Follows "time", so a test can set it after the services are made.
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return time.getZone();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return time.withZone(zone);
        }

        @Override
        public Instant instant() {
            return time.instant();
        }
    };
    private final GameWriter gameWriter = new GameWriter(gameRepository, teamRepository, transactionTemplate);
    private final LiveGameService liveGames = new LiveGameService(gameRepository, espnService,
            liveOddsService, playByPlayService, gameWriter, clock);
    private final ScoreUpdateService scores =
            new ScoreUpdateService(gameRepository, espnService, liveOddsService, gameWriter, clock);
    private final ScheduleRefreshService schedules = new ScheduleRefreshService(gameRepository, espnService,
            seasonLeaderService, new GameRepairService(gameRepository, espnService, liveGames, scores, gameWriter,
            transactionTemplate, clock), gameWriter, clock);

    @Test
    void backfillOfOlderGameKeepsStoredTeamRow() {
        Instant oldStart = Instant.parse("2023-10-01T17:00:00Z");
        // A scheduled game counts: it was fetched with the current name.
        Instant storedStart = Instant.now().plus(java.time.Duration.ofDays(7));
        Team storedHome = team(10, "New name");
        Game old = Game.builder().id(1).league(League.NFL).isoDate(oldStart)
                .homeTeam(team(10, "Old name")).awayTeam(team(20, "Visitors")).build();
        when(gameRepository.findLatestHomeGameTimes(eq(League.NFL), any()))
                .thenReturn(List.<Object[]>of(new Object[]{10, storedStart}));
        when(teamRepository.findAllById(any())).thenReturn(List.of(storedHome));

        gameWriter.keepCurrentTeams(List.of(old));

        assertThat(old.getHomeTeam()).isSameAs(storedHome);
        assertThat(old.getHomeTeam().getName()).isEqualTo("New name");
        // No newer stored game for the away team: the mapped team is written.
        assertThat(old.getAwayTeam().getName()).isEqualTo("Visitors");
    }

    @Test
    void liveGameAlwaysUpdatesTeamRow() {
        Game live = Game.builder().id(1).league(League.NFL).isoDate(Instant.now().minusSeconds(3600))
                .homeTeam(team(10, "New name")).awayTeam(team(20, "Visitors")).build();
        Team mappedHome = live.getHomeTeam();

        gameWriter.keepCurrentTeams(List.of(live));

        assertThat(live.getHomeTeam()).isSameAs(mappedHome);
        verify(gameRepository, never()).findLatestHomeGameTimes(any(), any());
        verifyNoInteractions(teamRepository);
    }

    @Test
    void newestGameInBatchSetsTeamRow() {
        Game week1 = Game.builder().id(1).league(League.NFL).isoDate(Instant.parse("2026-09-07T17:00:00Z"))
                .homeTeam(team(10, "Old name")).awayTeam(team(20, "Visitors")).build();
        Game week2 = Game.builder().id(2).league(League.NFL).isoDate(Instant.parse("2026-09-14T17:00:00Z"))
                .homeTeam(team(30, "Hosts")).awayTeam(team(10, "New name")).build();

        // Saved in reverse order: the last merge would otherwise win.
        gameWriter.keepCurrentTeams(List.of(week2, week1));

        assertThat(week1.getHomeTeam()).isSameAs(week2.getAwayTeam());
        assertThat(week1.getHomeTeam().getName()).isEqualTo("New name");
    }

    private OngoingStubbing<List<Game>> whenDayIsFetched(League league, String day) {
        return when(espnService.fetchGames(league, LocalDate.parse(day), LocalDate.parse(day)));
    }

    private Team team(int id, String name) {
        return Team.builder().teamKey(new TeamKey(id, League.NFL)).name(name).build();
    }

    @Test
    void noLiveGamesMakesNoEspnCalls() {
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of());

        liveGames.updateGamesForToday();

        verifyNoInteractions(espnService);
    }

    @Test
    void onlyLeaguesWithLiveGamesAreFetched() {
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("MLB"));
        when(espnService.fetchGames(any(League.class), any(), any()))
                .thenReturn(List.of());

        liveGames.updateGamesForToday();

        verify(espnService).fetchGames(eq(League.MLB), any(), any());
        verify(espnService, never()).fetchGames(eq(League.NFL), any(), any());
    }

    @Test
    void retiredLeagueIsNeverPolled() {
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("WORLD_CUP"));

        liveGames.updateGamesForToday();

        verifyNoInteractions(espnService);
    }

    @Test
    void retiredLeagueIsHiddenButStillStorable() {
        assertThat(League.active()).doesNotContain(League.WORLD_CUP).contains(League.NFL, League.MLB);
        assertThat(League.valueOf("WORLD_CUP").isRetired()).isTrue();
        org.junit.jupiter.api.Assertions.assertThrows(
                com.tallyo.tallyo_backend.exception.InvalidRequestException.class,
                () -> schedules.updateGames(League.WORLD_CUP, 2026, false));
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
        EspnBoxscoreResponse liveSummary = new EspnBoxscoreResponse();
        when(espnService.attachStatsToGame(live, League.MLB)).thenReturn(liveSummary);
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("MLB"));
        when(espnService.fetchGames(eq(League.MLB), any(), any()))
                .thenReturn(List.of(live, justFinished, alreadyFinal, scheduled, finalWithoutStats));
        stored(
                game(1, "STATUS_IN_PROGRESS", false),
                game(2, "STATUS_IN_PROGRESS", false),
                storedFinal,
                game(4, "STATUS_SCHEDULED", false),
                game(5, "STATUS_FINAL", true));

        liveGames.updateGamesForToday();

        verify(espnService).attachStatsToGame(live, League.MLB);
        verify(playByPlayService).keep(live, League.MLB, liveSummary);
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

        schedules.refreshDaily();

        InOrder order = inOrder(gameRepository);
        order.verify(gameRepository).deleteStatsByGameIds(List.of(99));
        order.verify(gameRepository).deleteLeadersByGameIds(List.of(99));
        order.verify(gameRepository).deleteScoringPlaysByGameIds(List.of(99));
        order.verify(gameRepository).deletePlayersByGameIds(List.of(99));
        order.verify(gameRepository).deleteGamesByIds(List.of(99));
    }

    @Test
    void scheduleRefreshUpdatesSeasonLeadersAndOneLeagueFailingLeavesTheRest() {
        time = Clock.fixed(Instant.parse("2026-12-26T09:00:00Z"), ZoneOffset.UTC);
        List<Game> nfl = List.of(game(1, "STATUS_SCHEDULED", false));
        List<Game> nhl = List.of(game(2, "STATUS_SCHEDULED", false));
        when(espnService.fetchScheduleForRange(eq(League.NFL), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(nfl, List.of()));
        when(espnService.fetchScheduleForRange(eq(League.NHL), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(nhl, List.of()));
        org.mockito.Mockito.doThrow(new IllegalStateException("db"))
                .when(seasonLeaderService).refresh(eq(League.NFL), any(), any());

        schedules.refreshDaily();

        verify(seasonLeaderService).refresh(League.NFL, nfl, clock.instant());
        verify(seasonLeaderService).refresh(League.NHL, nhl, clock.instant());
    }

    // A schedule-only save carries no stats, so it must never replace a game that started.
    @Test
    void scheduleRefreshSavesOnlyGamesThatHaveNotStarted() {
        Game canceled = game(4, "STATUS_CANCELED", false);
        canceled.setGameState(GameState.CANCELED);
        Game postponed = game(5, "STATUS_POSTPONED", false);
        postponed.setGameState(GameState.POSTPONED);
        // Saved by an app version that didn't store the state.
        Game upcomingWithoutState = game(6, "STATUS_SCHEDULED", false);
        upcomingWithoutState.setGameState(null);
        Game finalWithoutState = game(7, "STATUS_FINAL", true);
        finalWithoutState.setGameState(null);
        Game finalWithOldState = game(9, "STATUS_FINAL", true);
        finalWithOldState.setGameState(GameState.SCHEDULED);
        stored(
                game(1, "STATUS_SCHEDULED", false), game(2, "STATUS_SECOND_HALF", false),
                game(3, "STATUS_FULL_TIME", true), canceled, postponed, upcomingWithoutState,
                finalWithoutState, finalWithOldState);
        when(espnService.fetchScheduleForRange(eq(League.MLS), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(java.util.stream.IntStream.rangeClosed(1, 9)
                        .mapToObj(id -> game(id, "STATUS_SCHEDULED", false)).toList(), List.of()));

        schedules.refreshDaily();

        assertThat(savedGames()).extracting(Game::getId).containsExactly(1, 5, 6, 8);
    }

    @Test
    void noStaleGamesDeletesNothing() {
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(game(1, "STATUS_SCHEDULED", false)), List.of()));
        when(gameRepository.findStaleScheduledGameIds(any(), any(), any(), any())).thenReturn(List.of());

        schedules.refreshDaily();

        verify(gameRepository, never()).deleteStatsByGameIds(anyList());
        verify(gameRepository, never()).deleteGamesByIds(anyList());
    }

    @Test
    void dailyRefreshReadsTheComingWeeksAndOnWednesdaysTheSeason() {
        // The setting is only for the startup refresh.
        schedules.startupRefreshDays = 3;

        time = Clock.fixed(Instant.parse("2026-12-22T09:00:00Z"), ZoneOffset.UTC);
        schedules.refreshDaily();
        verify(espnService).fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 15), LocalDate.of(2027, 1, 26));

        time = Clock.fixed(Instant.parse("2026-12-23T09:00:00Z"), ZoneOffset.UTC);
        schedules.refreshDaily();
        verify(espnService).fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 16), LocalDate.of(2027, 6, 21));
    }

    @Test
    void startupRefreshReadsTheComingWeeksUnlessSetOtherwise() {
        // A Wednesday, which only matters to the 4 AM refresh.
        time = Clock.fixed(Instant.parse("2026-12-23T12:00:00Z"), ZoneOffset.UTC);

        schedules.refreshOnStartup();
        verify(espnService).fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 16), LocalDate.of(2027, 1, 27));

        schedules.startupRefreshDays = 3;
        schedules.refreshOnStartup();
        verify(espnService).fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 26));
    }

    // Game 2 moved to March, past the daily refresh. Game 3 was replaced.
    @Test
    void gameMissingFromItsDayIsLookedForInTheWholeSeasonBeforeItIsPruned() {
        time = Clock.fixed(Instant.parse("2026-12-22T09:00:00Z"), ZoneOffset.UTC);
        Game moved = game(2, "STATUS_SCHEDULED", false);
        when(espnService.fetchScheduleForRange(any(League.class), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(), List.of()));
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), eq(LocalDate.of(2027, 1, 26))))
                .thenReturn(new EspnService.RangeFetchResult(
                        List.of(game(1, "STATUS_SCHEDULED", false)), List.of()));
        when(espnService.fetchScheduleForRange(League.MLB, LocalDate.of(2027, 1, 27), LocalDate.of(2027, 6, 20)))
                .thenReturn(new EspnService.RangeFetchResult(List.of(moved), List.of()));
        when(gameRepository.findGameIdsAwaitingPlay(eq(League.MLB), any(), any())).thenReturn(List.of(1, 2, 3));
        when(gameRepository.findStaleScheduledGameIds(eq(League.MLB), any(), any(), eq(List.of(1, 2))))
                .thenReturn(List.of(3));

        schedules.refreshDaily();

        assertThat(savedGames()).contains(moved);
        verify(gameRepository).deleteGamesByIds(List.of(3));
        verify(espnService, never()).fetchScheduleForRange(eq(League.NFL), eq(LocalDate.of(2027, 1, 27)), any());
    }

    @Test
    void nothingIsPrunedWhenTheRestOfTheSeasonCouldNotBeRead() {
        time = Clock.fixed(Instant.parse("2026-12-22T09:00:00Z"), ZoneOffset.UTC);
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(game(1, "STATUS_SCHEDULED", false)), List.of()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(), List.of(LocalDate.of(2027, 3, 3))));
        when(gameRepository.findGameIdsAwaitingPlay(eq(League.MLB), any(), any())).thenReturn(List.of(1, 3));

        schedules.refreshDaily();

        verify(espnService).fetchScheduleForRange(League.MLB, LocalDate.of(2027, 1, 27), LocalDate.of(2027, 6, 20));
        verify(gameRepository, never()).findStaleScheduledGameIds(eq(League.MLB), any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedDaySavesTheOtherDaysButSkipsPruning() {
        Game fetched = game(1, "STATUS_SCHEDULED", false);
        when(espnService.fetchScheduleForRange(eq(League.MLB), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(fetched), List.of(LocalDate.of(2027, 1, 3))));

        schedules.refreshDaily();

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
        Game stuck = Game.builder().id(7).league(League.NFL).gameStatus("STATUS_DELAYED").gameState(GameState.LIVE)
                .finalGame(false).isoDate(Instant.parse("2026-11-24T01:15:00Z")).build();
        Game nowFinal = Game.builder().id(7).league(League.NFL).gameStatus("STATUS_FINAL").gameState(GameState.FINAL)
                .finalGame(true).isoDate(stuck.getIsoDate()).build();
        Game otherGameThatDay = Game.builder().id(8).league(League.NFL).gameStatus("STATUS_FINAL").gameState(GameState.FINAL)
                .finalGame(true).isoDate(stuck.getIsoDate()).build();
        when(gameRepository.findUnfinishedStartedGames(any(), any())).thenReturn(List.of(stuck));
        whenDayIsFetched(League.NFL, "2026-11-23")
                .thenReturn(List.of(otherGameThatDay, nowFinal));
        stored(stuck);

        schedules.refreshDaily();

        verify(espnService).attachStatsToGame(nowFinal, League.NFL);
        verify(espnService, never()).attachStatsToGame(otherGameThatDay, League.NFL);
        ArgumentCaptor<List<Game>> saved = ArgumentCaptor.forClass(List.class);
        verify(gameRepository, org.mockito.Mockito.atLeastOnce()).saveAll(saved.capture());
        assertThat(saved.getAllValues()).contains(List.of(nowFinal));
    }

    @Test
    void noUnfinishedGamesMakesNoScoreboardCalls() {
        when(gameRepository.findUnfinishedStartedGames(any(), any())).thenReturn(List.of());

        schedules.refreshDaily();

        verify(espnService, never()).fetchGames(any(League.class), any(), any());
    }

    // Scheduled jobs run on a pool, so the live job and the schedule refresh can overlap.
    // The schedule refresh may fetch from ESPN meanwhile, but must not save games while a
    // live update is mid-save (it could overwrite a just-started game with its bare copy).
    @Test
    @SuppressWarnings("unchecked")
    void scheduleRefreshWaitsForLiveUpdateToFinishSaving() throws Exception {
        Game live = game(1, "STATUS_IN_PROGRESS", false);
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("MLB"));
        when(espnService.fetchGames(any(League.class), any(), any()))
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

        Thread liveJob = new Thread(liveGames::updateGamesForToday);
        liveJob.start();
        assertThat(liveSaving.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        Thread scheduleJob = new Thread(schedules::refreshDaily);
        scheduleJob.start();

        verify(espnService, org.mockito.Mockito.timeout(5000))
                .fetchScheduleForRange(eq(League.MLB), any(), any());
        Thread.sleep(200);
        // The leagues before it didn't have to wait, since each has a lock of its own.
        assertThat(scheduleSaves.get()).isEqualTo(League.active().indexOf(League.MLB));

        releaseLive.countDown();
        liveJob.join(5000);
        scheduleJob.join(5000);
        assertThat(scheduleSaves.get()).isEqualTo(League.active().size());
    }

    // ESPN marked GB at CHI completed before it posted the winner and the new records, and
    // the live job never looked at the game again.
    @Test
    void justFinishedGameIsRefreshedUntilItsResultSettles() {
        Game stored = finishedGame(0, "11-3");
        stored.setFinalSince(NOW.minus(Duration.ofMinutes(2)));
        Game settled = finishedGame(3, "12-3");
        liveJobSees(stored, settled);
        summariesHaveStats();

        liveGames.updateGamesForToday();

        assertThat(savedGames()).containsExactly(settled);
        // The window runs from the first time the game was seen as final.
        assertThat(settled.getFinalSince()).isEqualTo(stored.getFinalSince());
    }

    @Test
    void gameGoingFinalStartsTheSettleWindow() {
        Game nowFinal = finishedGame(0, "11-3");
        liveJobSees(game(1, "STATUS_IN_PROGRESS", false), nowFinal);
        summariesHaveStats();

        liveGames.updateGamesForToday();

        assertThat(savedGames()).containsExactly(nowFinal);
        assertThat(nowFinal.getFinalSince()).isEqualTo(NOW);
    }

    // ESPN's scoreboard drops the line when a game starts.
    @Test
    void startedGameKeepsItsLine() {
        Game stored = game(1, "STATUS_SCHEDULED", false);
        stored.setSpreadText("CIN -11.5");
        Game started = game(1, "STATUS_IN_PROGRESS", false);
        liveJobSees(stored, started);

        liveGames.updateGamesForToday();

        verify(liveOddsService).attachOdds(eq(List.of(started)), eq(League.NFL), any(), any());
        assertThat(savedGames()).singleElement().extracting(Game::getSpreadText).isEqualTo("CIN -11.5");
    }

    @Test
    void finishedGameLosesItsLine() {
        Game stored = game(1, "STATUS_IN_PROGRESS", false);
        stored.setSpreadText("CIN -11.5");
        Game nowFinal = finishedGame(3, "12-3");
        liveJobSees(stored, nowFinal);

        liveGames.updateGamesForToday();

        assertThat(savedGames()).singleElement().extracting(Game::getSpreadText).isNull();
    }

    @Test
    void settledFinalGameIsLeftAlone() {
        Game stored = finishedGame(3, "12-3");
        stored.setFinalSince(NOW.minus(Duration.ofMinutes(16)));
        liveJobSees(stored, finishedGame(3, "12-3"));

        liveGames.updateGamesForToday();

        verify(espnService, never()).attachStatsToGame(any(), any());
        assertThat(savedGames()).isEmpty();
    }

    @Test
    void failedSummaryNeverReplacesAFinishedGamesStats() {
        Game stored = finishedGame(0, "11-3");
        stored.setFinalSince(NOW.minus(Duration.ofMinutes(2)));
        // attachStatsToGame does nothing here, as when ESPN's summary request fails.
        liveJobSees(stored, bareFinishedGame(3, "12-3"));

        liveGames.updateGamesForToday();

        assertThat(savedGames()).isEmpty();
    }

    @Test
    void incompleteSummaryNeverReplacesAFinishedGamesDetails() {
        Game stored = finishedGame(0, "11-3");
        stored.setFinalSince(NOW.minus(Duration.ofMinutes(2)));
        stored.addScoringPlays(List.of(ScoringPlay.builder().key(new ScoringPlayKey(1, "p1")).build()));
        // Team stats, but no scoring plays.
        liveJobSees(stored, finishedGame(3, "12-3"));

        liveGames.updateGamesForToday();

        assertThat(savedGames()).isEmpty();
    }

    @Test
    void dailyRefreshStopsAskingWhenEspnKeepsFailing() {
        List<Game> fetched = java.util.stream.IntStream.rangeClosed(1, 30)
                .mapToObj(id -> game(id, "STATUS_FINAL", true)).toList();
        dailyRefreshSees(finishedGame(0, "11-3"), bareFinishedGame(3, "12-3"));
        when(gameRepository.findUnconfirmedFinals(any(), any(), any())).thenReturn(fetched.stream()
                .map(game -> new UnconfirmedFinal(game.getId(), League.NFL, KICKOFF)).toList());
        whenDayIsFetched(League.NFL, "2026-12-25").thenReturn(fetched);

        schedules.refreshDaily();

        verify(espnService, org.mockito.Mockito.times(10)).attachStatsToGame(any(), any());
        assertThat(savedGames()).isEmpty();
    }

    @Test
    void dailyRefreshRepairsAFinishedGameStoredWithoutItsWinner() {
        Game stored = finishedGame(0, "11-3");
        Game fetched = bareFinishedGame(3, "12-3");
        dailyRefreshSees(stored, fetched);
        summariesHaveStats();

        schedules.refreshDaily();

        assertThat(savedGames()).containsExactly(fetched);
        assertThat(fetched.getWinner()).isEqualTo(3);
        assertThat(fetched.getStats()).isNotEmpty();
        assertThat(fetched.getFinalConfirmed()).isTrue();
        // Nothing before Oct 9, 2026 needs the one-time repair.
        verify(gameRepository).findUnconfirmedFinals(Instant.parse("2026-10-09T00:00:00Z"),
                NOW.minus(Duration.ofHours(6)), NOW.minus(Duration.ofMinutes(15)));
    }

    // One scoreboard covers a day of college basketball. A summary for each game would be over 100 requests.
    @Test
    void dailyRefreshChecksBasketballResultsWithoutReadingSummaries() {
        Game stored = bareFinishedGame(0, "11-3");
        Game fetched = bareFinishedGame(3, "12-3");
        dailyRefreshSees(stored, fetched);
        when(gameRepository.findUnconfirmedFinals(any(), any(), any()))
                .thenReturn(List.of(new UnconfirmedFinal(1, League.CBB, KICKOFF)));
        whenDayIsFetched(League.CBB, "2026-12-25").thenReturn(List.of(fetched));

        schedules.refreshDaily();

        assertThat(savedGames()).containsExactly(fetched);
        assertThat(fetched.getFinalConfirmed()).isTrue();
        verify(espnService, never()).attachStatsToGame(any(), any());
    }

    @Test
    void stuckBasketballGameIsFinishedWithoutReadingItsSummary() {
        Game stuck = Game.builder().id(1).league(League.CBB).gameState(GameState.LIVE).isoDate(KICKOFF).build();
        Game fetched = bareFinishedGame(3, "12-3");
        dailyRefreshSees(stuck, fetched);
        when(gameRepository.findUnconfirmedFinals(any(), any(), any())).thenReturn(List.of());
        when(gameRepository.findUnfinishedStartedGames(any(), any())).thenReturn(List.of(stuck));
        whenDayIsFetched(League.CBB, "2026-12-25").thenReturn(List.of(fetched));

        schedules.refreshDaily();

        assertThat(savedGames()).containsExactly(fetched);
        verify(espnService, never()).attachStatsToGame(any(), any());
    }

    @Test
    void seasonLeadersOfBasketballTeamsAreNotReadAhead() {
        List<Game> games = List.of(game(1, "STATUS_SCHEDULED", false));
        when(espnService.fetchScheduleForRange(any(League.class), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(games, List.of()));

        schedules.refreshDaily();

        verify(seasonLeaderService).refresh(eq(League.NHL), any(), any());
        verify(seasonLeaderService, never()).refresh(eq(League.CBB), any(), any());
    }

    @Test
    void dailyRefreshLeavesAGameAloneWhenItsSummaryFails() {
        dailyRefreshSees(finishedGame(0, "11-3"), bareFinishedGame(3, "12-3"));

        schedules.refreshDaily();

        assertThat(savedGames()).isEmpty();
    }

    @Test
    void dailyRefreshLeavesAGameAloneWhenItsSummaryLacksStoredDetails() {
        Game stored = finishedGame(0, "11-3");
        stored.addScoringPlays(List.of(ScoringPlay.builder().key(new ScoringPlayKey(1, "p1")).build()));
        dailyRefreshSees(stored, bareFinishedGame(3, "12-3"));
        summariesHaveStats();

        schedules.refreshDaily();

        assertThat(savedGames()).isEmpty();
    }

    @Test
    void dailyRefreshFillsInRankingsWithoutSavingTheGame() {
        dailyRefreshSees(finishedGame(3, "12-3"), bareFinishedGame(3, "12-3"));
        when(gameRepository.findUnconfirmedFinals(any(), any(), any())).thenReturn(List.of());
        // 12:30 AM UTC on Nov 15 is still Nov 14 on ESPN's scoreboard.
        when(gameRepository.findGamesWithoutRankings(League.CFB, NOW)).thenReturn(List.of(
                new UnreadRanking(7, Instant.parse("2026-11-15T00:30:00Z")),
                // A placeholder that ESPN has since replaced.
                new UnreadRanking(9, Instant.parse("2026-11-14T17:00:00Z")),
                new UnreadRanking(8, Instant.parse("2026-11-07T17:00:00Z"))));
        whenDayIsFetched(League.CFB, "2026-11-14").thenReturn(List.of(
                Game.builder().id(7).homeRank(1).awayRank(99).build(),
                Game.builder().id(70).homeRank(4).awayRank(5).build()));
        whenDayIsFetched(League.CFB, "2026-11-07")
                .thenThrow(new RuntimeException("ESPN is down"));

        schedules.refreshDaily();

        verify(gameRepository).updateRankings(7, 1, 99);
        verify(gameRepository).updateRankings(9, 99, 99);
        verify(gameRepository, org.mockito.Mockito.times(2))
                .updateRankings(org.mockito.ArgumentMatchers.anyInt(), any(), any());
        assertThat(savedGames()).isEmpty();
    }

    @Test
    void fillingInRankingsStopsWhenEspnKeepsFailing() {
        dailyRefreshSees(finishedGame(3, "12-3"), bareFinishedGame(3, "12-3"));
        when(gameRepository.findGamesWithoutRankings(League.CFB, NOW)).thenReturn(
                java.util.stream.IntStream.range(0, 30)
                        .mapToObj(i -> new UnreadRanking(i, KICKOFF.minus(Duration.ofDays(i)))).toList());
        when(espnService.fetchGames(eq(League.CFB), any(), any()))
                .thenThrow(new RuntimeException("ESPN is down"));

        schedules.refreshDaily();

        verify(espnService, org.mockito.Mockito.times(5))
                .fetchGames(eq(League.CFB), any(), any());
    }

    @Test
    void dailyRefreshFillsInTeamTotalsWithoutSavingTheGame() {
        nothingToConfirm();
        when(gameRepository.findFinalsWithoutStatTotals()).thenReturn(List.of(
                new UnreadStatTotals(7, League.NFL), new UnreadStatTotals(8, League.CFB),
                new UnreadStatTotals(9, League.MLB)));
        when(espnService.fetchPlayers(7, League.NFL)).thenReturn(List.of(
                statRow(7, "p1", 0, "264|2-15"), statRow(7, "p2", 1, null)));
        // One request failed, and one summary had no tables: both stay to be tried again.
        when(espnService.fetchPlayers(8, League.CFB)).thenReturn(null);
        when(espnService.fetchPlayers(9, League.MLB)).thenReturn(List.of());

        schedules.refreshDaily();

        verify(gameRepository).updateStatTotals(7, 21, "passing", "YDS|SACKS", "264|2-15");
        verify(gameRepository).markStatTotalsRead(7);
        verify(gameRepository, never()).markStatTotalsRead(8);
        verify(gameRepository, never()).markStatTotalsRead(9);
        assertThat(savedGames()).isEmpty();
    }

    @Test
    void fillingInTeamTotalsIsLimitedPerRefresh() {
        nothingToConfirm();
        when(gameRepository.findFinalsWithoutStatTotals()).thenReturn(unreadTotals(600));
        when(espnService.fetchPlayers(org.mockito.ArgumentMatchers.anyInt(), any()))
                .thenReturn(List.of(statRow(1, "p1", 0, "264|2-15")));

        schedules.refreshDaily();

        verify(espnService, org.mockito.Mockito.times(500))
                .fetchPlayers(org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void fillingInTeamTotalsStopsWhenEspnKeepsFailing() {
        nothingToConfirm();
        when(gameRepository.findFinalsWithoutStatTotals()).thenReturn(unreadTotals(30));
        when(espnService.fetchPlayers(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(null);

        schedules.refreshDaily();

        verify(espnService, org.mockito.Mockito.times(10))
                .fetchPlayers(org.mockito.ArgumentMatchers.anyInt(), any());
    }

    private void nothingToConfirm() {
        dailyRefreshSees(finishedGame(3, "12-3"), bareFinishedGame(3, "12-3"));
        when(gameRepository.findUnconfirmedFinals(any(), any(), any())).thenReturn(List.of());
    }

    private static List<UnreadStatTotals> unreadTotals(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(id -> new UnreadStatTotals(id, League.NFL)).toList();
    }

    private static GamePlayer statRow(int gameId, String playerId, int displayOrder, String totals) {
        return GamePlayer.builder()
                .key(new GamePlayerKey(gameId, 21, playerId, "passing"))
                .displayOrder(displayOrder)
                .statLabels("YDS|SACKS")
                .statTotals(totals)
                .build();
    }

    private static final Instant NOW = Instant.parse("2026-12-26T09:00:00Z");
    private static final Instant KICKOFF = Instant.parse("2026-12-25T18:00:00Z");

    private void stored(Game... games) {
        when(gameRepository.findAllById(any())).thenReturn(List.of(games));
        when(gameRepository.findStoredGames(any())).thenReturn(java.util.Arrays.stream(games)
                .map(game -> new StoredGame(game.getId(), game.getGameState(), game.getFinalGame(),
                        game.getFinalSince(), game.getSpreadText(), game.getStats() != null && !game.getStats().isEmpty()))
                .toList());
    }

    private void liveJobSees(Game stored, Game fetched) {
        time = Clock.fixed(NOW, ZoneOffset.UTC);
        when(gameRepository.findLeaguesNeedingUpdate()).thenReturn(List.of("NFL"));
        when(espnService.fetchGames(eq(League.NFL), any(), any())).thenReturn(List.of(fetched));
        stored(stored);
    }

    private void dailyRefreshSees(Game stored, Game fetched) {
        time = Clock.fixed(NOW, ZoneOffset.UTC);
        when(espnService.fetchScheduleForRange(any(League.class), any(), any()))
                .thenReturn(new EspnService.RangeFetchResult(List.of(), List.of()));
        when(gameRepository.findUnconfirmedFinals(any(), any(), any()))
                .thenReturn(List.of(new UnconfirmedFinal(1, League.NFL, KICKOFF)));
        whenDayIsFetched(League.NFL, "2026-12-25").thenReturn(List.of(fetched));
        stored(stored);
    }

    private void summariesHaveStats() {
        doAnswer(invocation -> {
            invocation.getArgument(0, Game.class).addStats(List.of(stat()));
            return null;
        }).when(espnService).attachStatsToGame(any(), any());
    }

    // Every game passed to saveAll, over all calls.
    @SuppressWarnings("unchecked")
    private List<Game> savedGames() {
        ArgumentCaptor<List<Game>> saved = ArgumentCaptor.forClass(List.class);
        verify(gameRepository, org.mockito.Mockito.atLeast(0)).saveAll(saved.capture());
        return saved.getAllValues().stream().flatMap(List::stream).toList();
    }

    private Game finishedGame(int winner, String homeRecord) {
        Game game = bareFinishedGame(winner, homeRecord);
        game.addStats(List.of(stat()));
        return game;
    }

    private Game bareFinishedGame(int winner, String homeRecord) {
        return Game.builder().id(1).league(League.NFL).gameStatus("STATUS_FINAL")
                .gameState(GameState.FINAL).finalGame(true).isoDate(KICKOFF)
                .homeScore("21").awayScore("19").winner(winner).homeRecordAtTimeOfGame(homeRecord).build();
    }

    private GameStat stat() {
        return GameStat.builder().key(new GameStatKey(1, 3, "totalYards")).statValue("310").build();
    }

    private Game game(int id, String status, boolean finalGame) {
        return Game.builder().id(id).league(League.MLB).gameStatus(status)
                .gameState(finalGame ? GameState.FINAL
                        : "STATUS_SCHEDULED".equals(status) ? GameState.SCHEDULED : GameState.LIVE)
                .finalGame(finalGame).build();
    }
}
