package com.tallyo.tallyo_backend.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GameStateTest {

    // Each status is one ESPN's scoreboard returned for our leagues in 2020-2026.
    @Test
    void followsEspnsStateInEverySport() {
        assertThat(GameState.from("pre", "STATUS_SCHEDULED", false)).isEqualTo(GameState.SCHEDULED);
        assertThat(GameState.from("in", "STATUS_IN_PROGRESS", false)).isEqualTo(GameState.LIVE);
        assertThat(GameState.from("in", "STATUS_HALFTIME", false)).isEqualTo(GameState.LIVE);
        assertThat(GameState.from("post", "STATUS_FINAL", true)).isEqualTo(GameState.FINAL);
        assertThat(GameState.from("post", "STATUS_FULL_TIME", true)).isEqualTo(GameState.FINAL);
        assertThat(GameState.from("post", "STATUS_FINAL_PEN", true)).isEqualTo(GameState.FINAL);
    }

    @Test
    void postponedAndCanceledAreNotFinalThoughEspnCallsThemPost() {
        assertThat(GameState.from("post", "STATUS_POSTPONED", false)).isEqualTo(GameState.POSTPONED);
        assertThat(GameState.from("post", "STATUS_CANCELED", false)).isEqualTo(GameState.CANCELED);
    }

    @Test
    void aStatusNeverSeenBeforeFollowsItsState() {
        assertThat(GameState.from("pre", "STATUS_SOMETHING_NEW", false)).isEqualTo(GameState.SCHEDULED);
        assertThat(GameState.from("in", "STATUS_SOMETHING_NEW", false)).isEqualTo(GameState.LIVE);
        // Not completed: refreshed until it is.
        assertThat(GameState.from("post", "STATUS_SOMETHING_NEW", false)).isEqualTo(GameState.LIVE);
    }

    @Test
    void withoutAStateTheNameDecides() {
        assertThat(GameState.from(null, "STATUS_SCHEDULED", false)).isEqualTo(GameState.SCHEDULED);
        assertThat(GameState.from(null, null, null)).isEqualTo(GameState.SCHEDULED);
        assertThat(GameState.from(null, "STATUS_IN_PROGRESS", false)).isEqualTo(GameState.LIVE);
    }

    @Test
    void aDelayedGameKeepsBeingRefreshedWhateverItsState() {
        for (String state : new String[]{"pre", "in", "post", null}) {
            assertThat(GameState.from(state, "STATUS_DELAYED", false)).isEqualTo(GameState.LIVE);
            assertThat(GameState.from(state, "STATUS_RAIN_DELAY", null)).isEqualTo(GameState.LIVE);
        }
    }

    @Test
    void onlyScheduledAndPostponedGamesAwaitPlay() {
        assertThat(GameState.values()).filteredOn(GameState::isAwaitingPlay)
                .containsExactly(GameState.SCHEDULED, GameState.POSTPONED);
    }
}
