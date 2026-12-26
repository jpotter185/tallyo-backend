package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Competition;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Competitor;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Event;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Status;
import com.tallyo.tallyo_backend.model.espn.scoreboard.StatusType;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Team;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Statuses, scores and winner flags as ESPN's scoreboards send them. Home is team 3, away is team 9. */
class EspnGameMapperWinnerTest {

    private static final int HOME = 3;
    private static final int AWAY = 9;
    private static final int NONE = 0;

    private final EspnGameMapper mapper = new EspnGameMapper();

    @Test
    void espnsFlagDecides() {
        assertThat(winner(League.NFL, "STATUS_FINAL", true, "21", "19", true, false)).isEqualTo(HOME);
        assertThat(winner(League.NHL, "STATUS_FINAL", true, "2", "3", false, true)).isEqualTo(AWAY);
        // Even against the score, which can still be an old one.
        assertThat(winner(League.NHL, "STATUS_FINAL", true, "2", "3", true, false)).isEqualTo(HOME);
    }

    @Test
    void finishedGameWithoutAFlagGoesToTheHigherScore() {
        assertThat(winner(League.NFL, "STATUS_FINAL", true, "21", "19", null, null)).isEqualTo(HOME);
        assertThat(winner(League.NFL, "STATUS_FINAL", true, "9", "10", false, false)).isEqualTo(AWAY);
        // Overtime and NHL shootout wins are STATUS_FINAL, with the deciding goal in the score.
        assertThat(winner(League.NHL, "STATUS_FINAL", true, "2", "3", null, null)).isEqualTo(AWAY);
        assertThat(winner(League.MLS, "STATUS_FULL_TIME", true, "0", "2", null, null)).isEqualTo(AWAY);
        assertThat(winner(League.MLS, "STATUS_FINAL_AET", true, "2", "1", null, null)).isEqualTo(HOME);
    }

    @Test
    void tiesAndDrawsHaveNoWinner() {
        assertThat(winner(League.NFL, "STATUS_FINAL", true, "13", "13", false, false)).isEqualTo(NONE);
        assertThat(winner(League.MLS, "STATUS_FULL_TIME", true, "2", "2", false, false)).isEqualTo(NONE);
    }

    @Test
    void soccerShootoutWaitsForEspnsFlag() {
        assertThat(winner(League.MLS, "STATUS_FINAL_PEN", true, "1", "1", false, true)).isEqualTo(AWAY);
        assertThat(winner(League.MLS, "STATUS_FINAL_PEN", true, "1", "1", null, null)).isEqualTo(NONE);
    }

    @Test
    void unfinishedPostponedAndCanceledGamesHaveNoWinner() {
        assertThat(winner(League.NFL, "STATUS_IN_PROGRESS", false, "21", "19", null, null)).isEqualTo(NONE);
        assertThat(winner(League.MLB, "STATUS_POSTPONED", false, "0", "0", null, null)).isEqualTo(NONE);
        assertThat(winner(League.CFB, "STATUS_CANCELED", true, "7", "0", null, null)).isEqualTo(NONE);
    }

    @Test
    void missingOrUnreadableScoreHasNoWinner() {
        assertThat(winner(League.NFL, "STATUS_FINAL", true, null, "19", null, null)).isEqualTo(NONE);
        assertThat(winner(League.NFL, "STATUS_FINAL", true, "", "19", null, null)).isEqualTo(NONE);
    }

    private int winner(League league, String status, boolean completed, String homeScore, String awayScore,
                       Boolean homeWinner, Boolean awayWinner) {
        Event event = Event.builder().id("401873141").competitions(List.of(Competition.builder()
                .startDate("2026-12-25T18:00Z")
                .status(Status.builder()
                        .type(StatusType.builder().name(status).completed(completed).build())
                        .build())
                .competitors(List.of(
                        competitor("home", HOME, homeScore, homeWinner),
                        competitor("away", AWAY, awayScore, awayWinner)))
                .build())).build();
        return mapper.toGame(event, league).getWinner();
    }

    private Competitor competitor(String homeAway, int teamId, String score, Boolean winner) {
        return Competitor.builder().homeAway(homeAway).team(Team.builder().id(teamId).build())
                .score(score).winner(winner).build();
    }
}
