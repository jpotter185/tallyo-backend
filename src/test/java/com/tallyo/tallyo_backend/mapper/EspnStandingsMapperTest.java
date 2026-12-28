package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.dto.StandingsTeamResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.tallyo.tallyo_backend.enums.PlayoffStatus.CLINCHED;
import static com.tallyo.tallyo_backend.enums.PlayoffStatus.ELIMINATED;
import static org.assertj.core.api.Assertions.assertThat;

/** Maps real ESPN standings, cut down to a few teams and saved in src/test/resources/espn. */
class EspnStandingsMapperTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final EspnStandingsMapper mapper = new EspnStandingsMapper();

    @Test
    void footballPlayoffStatusComesFromTheLetterOnTheTeam() {
        Map<String, StandingsTeamResponse> teams = teams("nfl");

        assertClinched(teams.get("BUF"), "Clinched Division");
        assertClinched(teams.get("DEN"), "Clinched Playoff Berth");
        assertEliminated(teams.get("NYJ"));
        assertUndecided(teams.get("CIN"));
        assertThat(teams.get("BUF").getSeed()).isEqualTo("1");
        assertThat(teams.get("BUF").getDivision()).isEqualTo("AFC East");
    }

    @Test
    void baseballPlayoffStatusComesFromTheClincherStat() {
        Map<String, StandingsTeamResponse> teams = teams("mlb");

        assertClinched(teams.get("TB"), "Clinched Best League Record");
        // The same letter is a playoff spot, not a division title, in football.
        assertThat(teams.get("LAD").getStats()).containsEntry("clincher", "x");
        assertClinched(teams.get("LAD"), "Clinched Division");
        assertClinched(teams.get("NYY"), "Clinched Wild Card");
        assertEliminated(teams.get("COL"));
    }

    @Test
    void hockeyPlayoffStatus() {
        Map<String, StandingsTeamResponse> teams = teams("nhl");

        assertClinched(teams.get("COL"), "Clinched Presidents' Trophy (Best Regular-Season Record)");
        assertClinched(teams.get("CAR"), "Clinched Best Record in Conference");
        assertClinched(teams.get("BUF"), "Clinched Division Title");
        assertClinched(teams.get("BOS"), "Clinched Playoff Berth");
        assertEliminated(teams.get("NYR"));
    }

    // ESPN's notes there ("Qualifies for MLS Cup Playoffs") go with a place in the table, and are
    // there before the season starts too.
    @Test
    void aSoccerPlayoffPlaceIsNotAPlayoffStatus() {
        assertThat(teams("mls").values()).isNotEmpty().allSatisfy(EspnStandingsMapperTest::assertUndecided);
    }

    @Test
    void unknownClincherIsLeftOut() {
        JsonNode payload = json.readTree("""
                {"children": [{"name": "East", "standings": {"entries": [
                  {"team": {"id": "1", "abbreviation": "NEW"},
                   "stats": [{"type": "clincher", "displayValue": "q", "description": "Play-In"}]},
                  {"team": {"id": "2", "abbreviation": "OLD", "clincher": "z"}, "stats": []}]}}]}""");

        assertThat(mapper.map(payload).get(0).getTeams()).hasSize(2)
                .allSatisfy(EspnStandingsMapperTest::assertUndecided);
    }

    private static void assertClinched(StandingsTeamResponse team, String text) {
        assertThat(team.getPlayoffStatus()).isEqualTo(CLINCHED);
        assertThat(team.getPlayoffStatusText()).isEqualTo(text);
    }

    private static void assertEliminated(StandingsTeamResponse team) {
        assertThat(team.getPlayoffStatus()).isEqualTo(ELIMINATED);
        assertThat(team.getPlayoffStatusText()).isEqualTo("Eliminated from Playoff Contention");
    }

    private static void assertUndecided(StandingsTeamResponse team) {
        assertThat(team.getPlayoffStatus()).isNull();
        assertThat(team.getPlayoffStatusText()).isNull();
    }

    private Map<String, StandingsTeamResponse> teams(String league) {
        Map<String, StandingsTeamResponse> teams = new LinkedHashMap<>();
        mapper.map(read(league + "-standings.json")).forEach(group ->
                group.getTeams().forEach(team -> teams.put(team.getAbbreviation(), team)));
        return teams;
    }

    private JsonNode read(String file) {
        try (InputStream in = getClass().getResourceAsStream("/espn/" + file)) {
            return json.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
