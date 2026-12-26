package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.dto.PlayerStatGroupResponse;
import com.tallyo.tallyo_backend.dto.StatLeaderResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GameLeaderKey;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.GamePlayerKey;
import com.tallyo.tallyo_backend.repository.GameRepository;
import com.tallyo.tallyo_backend.repository.TeamRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameDetailsOrderTest {

    private static final int GAME_ID = 401873140;

    private final GameRepository gameRepository = mock(GameRepository.class);
    private final GameServiceImpl service = new GameServiceImpl(gameRepository, mock(EspnService.class),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), mock(TeamRepository.class));

    @Test
    void leadersComeBackInStatOrderWhateverTheStoredOrder() {
        Game game = new Game();
        game.setId(GAME_ID);
        game.addLeaders(List.of(
                leader(34, "totalTackles"), leader(21, "passingYards"), leader(21, "receivingYards"),
                leader(34, "someNewStat"), leader(34, "passingYards"), leader(34, "sacks"),
                leader(21, "rushingYards"), leader(34, "rushingYards")));
        when(gameRepository.findById((long) GAME_ID)).thenReturn(Optional.of(game));

        GameDetailsResponse details = service.getGameDetails(GAME_ID);

        assertThat(details.getLeaders()).extracting(StatLeaderResponse::getName).containsExactly(
                "passingYards", "passingYards", "rushingYards", "rushingYards", "receivingYards",
                "sacks", "totalTackles", "someNewStat");
        assertThat(details.getLeaders()).extracting(StatLeaderResponse::getTeamId)
                .startsWith(21, 34, 21, 34);
    }

    @Test
    void boxScoreListsPassingRushingAndReceivingFirst() {
        Game game = new Game();
        game.setId(GAME_ID);
        game.addPlayers(List.of(
                player(21, "defensive"), player(34, "defensive"), player(21, "kicking"),
                player(21, "receiving"), player(21, "passing"), player(34, "passing"), player(21, "rushing")));
        when(gameRepository.findById((long) GAME_ID)).thenReturn(Optional.of(game));

        GameDetailsResponse details = service.getGameDetails(GAME_ID);

        assertThat(details.getPlayers()).extracting(PlayerStatGroupResponse::getCategory).containsExactly(
                "passing", "passing", "rushing", "receiving", "defensive", "defensive", "kicking");
    }

    @Test
    void battingStillComesBeforePitching() {
        Game game = new Game();
        game.setId(GAME_ID);
        game.addPlayers(List.of(player(1, "pitching"), player(1, "batting")));
        when(gameRepository.findById((long) GAME_ID)).thenReturn(Optional.of(game));

        assertThat(service.getGameDetails(GAME_ID).getPlayers())
                .extracting(PlayerStatGroupResponse::getCategory).containsExactly("batting", "pitching");
    }

    private static GameLeader leader(int teamId, String statName) {
        return GameLeader.builder().key(new GameLeaderKey(GAME_ID, teamId, statName)).build();
    }

    private static GamePlayer player(int teamId, String category) {
        return GamePlayer.builder()
                .key(new GamePlayerKey(GAME_ID, teamId, "p-" + teamId + "-" + category, category))
                .statLabels("A")
                .statValues("1")
                .build();
    }
}
