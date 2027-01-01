package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.dto.GameResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.entity.GameStatKey;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GameResponseMapperTest {

    private final GameResponseMapper mapper = new GameResponseMapper();

    @Test
    void onlyTop25TeamsHaveARanking() {
        Team home = Team.builder().teamKey(new TeamKey(194, League.CFB)).build();
        Team away = Team.builder().teamKey(new TeamKey(130, League.CFB)).build();

        GameResponse ranked = mapper.toResponse(Game.builder().id(1).league(League.CFB)
                .homeTeam(home).awayTeam(away).homeRank(25).awayRank(99).build());
        GameResponse unread = mapper.toResponse(Game.builder().id(2).league(League.CFB)
                .homeTeam(home).awayTeam(away).build());

        assertThat(ranked.getHomeTeam().getRanking()).isEqualTo("25");
        assertThat(ranked.getAwayTeam().getRanking()).isNull();
        assertThat(unread.getHomeTeam().getRanking()).isNull();
    }

    @Test
    void statsAreSplitByTeam() {
        Game game = Game.builder().id(1).league(League.NHL)
                .homeTeam(Team.builder().teamKey(new TeamKey(500, League.NHL)).build())
                .awayTeam(Team.builder().teamKey(new TeamKey(600, League.NHL)).build()).build();

        assertThat(mapper.toResponse(game).getStats()).isNull();

        game.addStats(List.of(stat(500, "31"), stat(600, "27")));
        assertThat(mapper.toResponse(game).getStats().getHomeStats()).isEqualTo(Map.of("shots", "31"));
        assertThat(mapper.toResponse(game).getStats().getAwayStats()).isEqualTo(Map.of("shots", "27"));
    }

    @Test
    void onlyALiveGameHasLiveOdds() {
        Game game = Game.builder().id(1).league(League.NFL).gameState(GameState.LIVE).spreadText("CIN -11.5")
                .liveHomeSpread("-6.5").liveAwaySpread("+6.5").liveHomeMoneyLine("-391").liveAwayMoneyLine("+273")
                .liveOverUnder("52.5").build();

        assertThat(mapper.toResponse(game).getGameOdd().getSpreadText()).isEqualTo("CIN -11.5");
        assertThat(mapper.toResponse(game).getGameOdd().getLive()).satisfies(live -> {
            assertThat(live.getHomeSpread()).isEqualTo("-6.5");
            assertThat(live.getAwaySpread()).isEqualTo("+6.5");
            assertThat(live.getHomeMoneyLine()).isEqualTo("-391");
            assertThat(live.getAwayMoneyLine()).isEqualTo("+273");
            assertThat(live.getOverUnder()).isEqualTo("52.5");
        });

        game.setGameState(GameState.FINAL);
        assertThat(mapper.toResponse(game).getGameOdd().getLive()).isNull();
        game.setSpreadText(null);
        assertThat(mapper.toResponse(game).getGameOdd()).isNull();
    }

    private static GameStat stat(int teamId, String shots) {
        return GameStat.builder().key(new GameStatKey(1, teamId, "shots")).statValue(shots).build();
    }

    @Test
    void teamScoreAndRecordComeFromEachGame() {
        // One team row, shared by both games.
        Team shared = Team.builder().teamKey(new TeamKey(10, League.NFL))
                .name("Home").build();
        Team opponent = Team.builder().teamKey(new TeamKey(20, League.NFL)).name("Away").build();
        Game older = Game.builder().id(1).league(League.NFL).homeTeam(shared).awayTeam(opponent)
                .homeScore("14").awayScore("21")
                .homeRecordAtTimeOfGame("1-1").awayRecordAtTimeOfGame("2-0").build();
        Game newer = Game.builder().id(2).league(League.NFL).homeTeam(opponent).awayTeam(shared)
                .homeScore("10").awayScore("31")
                .homeRecordAtTimeOfGame("5-7").awayRecordAtTimeOfGame("9-3").build();

        GameResponse olderResponse = mapper.toResponse(older);
        GameResponse newerResponse = mapper.toResponse(newer);

        assertThat(olderResponse.getHomeTeam().getScore()).isEqualTo("14");
        assertThat(olderResponse.getHomeTeam().getRecord()).isEqualTo("1-1");
        assertThat(olderResponse.getAwayTeam().getScore()).isEqualTo("21");
        assertThat(olderResponse.getAwayTeam().getRecord()).isEqualTo("2-0");
        assertThat(newerResponse.getAwayTeam().getScore()).isEqualTo("31");
        assertThat(newerResponse.getAwayTeam().getRecord()).isEqualTo("9-3");
        assertThat(newerResponse.getHomeTeam().getScore()).isEqualTo("10");
        assertThat(olderResponse.getHomeTeam().getName()).isEqualTo("Home");
    }
}
