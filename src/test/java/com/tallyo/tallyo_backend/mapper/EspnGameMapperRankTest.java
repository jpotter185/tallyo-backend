package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Competition;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Competitor;
import com.tallyo.tallyo_backend.model.espn.scoreboard.CuratedRank;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Event;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Team;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EspnGameMapperRankTest {

    private final EspnGameMapper mapper = new EspnGameMapper();

    @Test
    void eachTeamKeepsItsRankInTheGame() {
        Game game = game(League.CFB, new CuratedRank(14), new CuratedRank(99));

        assertThat(game.getHomeRank()).isEqualTo(14);
        assertThat(game.getAwayRank()).isEqualTo(99);
    }

    @Test
    void missingRankCountsAsUnranked() {
        Game game = game(League.CFB, null, new CuratedRank());

        assertThat(game.getHomeRank()).isEqualTo(99);
        assertThat(game.getAwayRank()).isEqualTo(99);
    }

    @Test
    void leaguesWithoutRankingsStoreNone() {
        Game game = game(League.NFL, null, null);

        assertThat(game.getHomeRank()).isNull();
        assertThat(game.getAwayRank()).isNull();
    }

    @Test
    void rankIsReadFromEspnsJson() {
        CuratedRank rank = new JsonMapper().readValue("{\"current\": 3, \"previous\": 5}", CuratedRank.class);

        assertThat(rank.getCurrent()).isEqualTo(3);
    }

    private Game game(League league, CuratedRank homeRank, CuratedRank awayRank) {
        return mapper.toGame(Event.builder().id("401866465").competitions(List.of(Competition.builder()
                .startDate("2026-11-14T17:00Z")
                .competitors(List.of(
                        competitor("home", 194, homeRank),
                        competitor("away", 130, awayRank)))
                .build())).build(), league);
    }

    private Competitor competitor(String homeAway, int teamId, CuratedRank rank) {
        return Competitor.builder().homeAway(homeAway).team(Team.builder().id(teamId).build())
                .curatedRank(rank).build();
    }
}
