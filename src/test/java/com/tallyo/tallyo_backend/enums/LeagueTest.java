package com.tallyo.tallyo_backend.enums;

import com.tallyo.tallyo_backend.dto.LeagueMetadataResponse;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class LeagueTest {

    // The frontend goes by these strings, so a new league or sport has to use one of them.
    @Test
    void metadataSaysHowTheFrontendShowsEachLeague() {
        assertThat(League.active()).map(LeagueMetadataResponse::fromLeague)
                .extracting(LeagueMetadataResponse::getId, LeagueMetadataResponse::getContextMode,
                        LeagueMetadataResponse::isSupportsWeekFilter, LeagueMetadataResponse::getStatsProfile,
                        LeagueMetadataResponse::getTeamOrder, LeagueMetadataResponse::isSupportsOdds,
                        LeagueMetadataResponse::isSupportsPlayerStats)
                .containsExactly(
                        tuple("mls", "date", false, "soccer", "home-left", false, false),
                        tuple("nfl", "season", true, "football", "away-left", true, true),
                        tuple("cfb", "season", true, "football", "away-left", true, true),
                        tuple("nhl", "date", false, "hockey", "away-left", false, false),
                        tuple("mlb", "date", false, "baseball", "away-left", true, true),
                        tuple("cbb", "date", false, "basketball", "away-left", true, true));
        assertThat(League.active()).allSatisfy(league -> {
            assertThat(league.supportsStandings()).isTrue();
            assertThat(league.supportsLiveDetails()).isTrue();
        });
    }

    @Test
    void onlyTheseLeaguesHaveTheseFeatures() {
        assertThat(Arrays.stream(League.values()).filter(League::supportsInjuries)).containsExactly(League.NFL);
        assertThat(Arrays.stream(League.values()).filter(League::hasRankings))
                .containsExactly(League.CFB, League.CBB);
        assertThat(Arrays.stream(League.values()).filter(League::loadsDetailsOnDemand)).containsExactly(League.CBB);
        assertThat(Arrays.stream(League.values()).filter(League::isRetired)).containsExactly(League.WORLD_CUP);
    }

    @Test
    void idIsReadInAnyCaseAndWithSpaces() {
        assertThat(League.fromId(" Nfl ")).contains(League.NFL);
        assertThat(League.fromId("world_cup")).contains(League.WORLD_CUP);
        assertThat(League.fromId("xfl")).isEmpty();
        assertThat(League.fromId("")).isEmpty();
        assertThat(League.fromId(null)).isEmpty();
    }
}
