package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GameLeaderKey;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeader;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeaderKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.repository.TeamSeasonLeaderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class SeasonLeaderServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T09:00:00Z");
    private static final int REGULAR = 2;
    private static final int POST = 3;

    private final EspnService espnService = mock(EspnService.class);
    private final TeamSeasonLeaderRepository repository = mock(TeamSeasonLeaderRepository.class);
    private final SeasonLeaderService service = new SeasonLeaderService(espnService, repository,
            new TransactionTemplate(mock(PlatformTransactionManager.class)));

    @Test
    void fetchesOneSummaryPerTeamsNextGame() {
        Game week17 = game(1, 10, 20, 1);
        Game week18 = game(2, 20, 10, 8);
        Game otherTeams = game(3, 30, 40, 2);
        when(espnService.fetchSeasonLeaders(any(), any())).thenReturn(List.of());

        // Out of order on purpose: the earliest game counts, not the first listed.
        service.refresh(League.NFL, List.of(week18, otherTeams, week17), NOW);

        verify(espnService).fetchSeasonLeaders(week17, League.NFL);
        verify(espnService).fetchSeasonLeaders(otherTeams, League.NFL);
        verifyNoMoreInteractions(espnService);
    }

    @Test
    void skipsStartedPostponedAndFarOffGames() {
        Game live = game(1, 10, 20, 1);
        live.setGameState(GameState.LIVE);
        Game postponed = game(2, 10, 20, 1);
        postponed.setGameState(GameState.POSTPONED);
        Game dueNow = game(3, 10, 20, 0);
        Game nextSeason = game(4, 10, 20, 60);

        service.refresh(League.MLB, List.of(live, postponed, dueNow, nextSeason), NOW);

        verifyNoInteractions(espnService, repository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void replacesOnlyTheTeamsThatCameBackWithLeaders() {
        Game game = game(1, 10, 20, 1);
        when(espnService.fetchSeasonLeaders(game, League.NFL)).thenReturn(List.of(
                gameLeader(1, 10, "passingYards", "A. Passer"),
                gameLeader(1, 10, "rushingYards", null)));

        service.refresh(League.NFL, List.of(game), NOW);

        verify(repository).deleteByTeam(League.NFL, 10);
        verify(repository, never()).deleteByTeam(League.NFL, 20);
        ArgumentCaptor<List<TeamSeasonLeader>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertThat(saved.getValue()).singleElement().satisfies(leader -> {
            assertThat(leader.getKey()).isEqualTo(new TeamSeasonLeaderKey(League.NFL, 10, "passingYards"));
            assertThat(leader.getYear()).isEqualTo(2026);
            assertThat(leader.getSeasonType()).isEqualTo(REGULAR);
            assertThat(leader.getPlayerShortName()).isEqualTo("A. Passer");
        });
    }

    @Test
    void oneFailedGameDoesNotStopTheOthers() {
        Game bad = game(1, 10, 20, 1);
        Game good = game(2, 30, 40, 2);
        when(espnService.fetchSeasonLeaders(bad, League.NHL)).thenThrow(new IllegalStateException("bad payload"));
        when(espnService.fetchSeasonLeaders(good, League.NHL))
                .thenReturn(List.of(gameLeader(2, 30, "goals", "A. Scorer")));

        service.refresh(League.NHL, List.of(bad, good), NOW);

        verify(repository).deleteByTeam(League.NHL, 30);
        verify(repository).saveAll(anyList());
    }

    @Test
    void leadersComeBackInStatOrderAndOnlyFromTheSamePartOfTheSeason() {
        Game game = game(1, 10, 20, 1);
        when(repository.findByTeams(eq(League.NFL), any())).thenReturn(List.of(
                stored(20, "receivingYards", 2026, REGULAR), stored(10, "receivingYards", 2026, REGULAR),
                stored(20, "passingYards", 2026, REGULAR), stored(10, "passingYards", 2025, REGULAR),
                stored(10, "rushingYards", 2026, POST)));

        assertThat(service.findForGame(game)).extracting(leader -> leader.getKey().getStatName())
                .containsExactly("passingYards", "receivingYards", "receivingYards");
        assertThat(service.findForGame(game)).extracting(leader -> leader.getKey().getTeamId())
                .containsExactly(20, 10, 20);
    }

    @Test
    void gameWithoutTeamsHasNoSeasonLeaders() {
        assertThat(service.findForGame(Game.builder().id(1).league(League.NFL).build())).isEmpty();
        verifyNoInteractions(repository);
    }

    private static Game game(int id, int homeId, int awayId, int daysFromNow) {
        return Game.builder().id(id).league(League.NFL).gameState(GameState.SCHEDULED)
                .year(2026).seasonType(REGULAR).isoDate(NOW.plus(Duration.ofDays(daysFromNow)))
                .homeTeam(team(homeId)).awayTeam(team(awayId)).build();
    }

    private static Team team(int id) {
        return Team.builder().teamKey(new TeamKey(id, League.NFL)).build();
    }

    private static GameLeader gameLeader(int gameId, int teamId, String statName, String player) {
        return GameLeader.builder().key(new GameLeaderKey(gameId, teamId, statName)).playerShortName(player).build();
    }

    private static TeamSeasonLeader stored(int teamId, String statName, int year, int seasonType) {
        return TeamSeasonLeader.builder().key(new TeamSeasonLeaderKey(League.NFL, teamId, statName))
                .year(year).seasonType(seasonType).build();
    }
}
