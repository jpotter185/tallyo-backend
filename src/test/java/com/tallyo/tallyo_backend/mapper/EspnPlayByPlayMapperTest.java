package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.dto.PlayByPlayResponse;
import com.tallyo.tallyo_backend.dto.PlayGroupResponse;
import com.tallyo.tallyo_backend.dto.PlayPeriodResponse;
import com.tallyo.tallyo_backend.dto.PlayResponse;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Maps real ESPN summaries, saved by src/test/resources/espn/fetch.py. */
class EspnPlayByPlayMapperTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final EspnPlayByPlayMapper mapper = new EspnPlayByPlayMapper();

    @Test
    void footballHasDrivesByQuarter() {
        List<PlayPeriodResponse> quarters = plays("nfl-live", League.NFL);

        assertThat(quarters).extracting(PlayPeriodResponse::getLabel).containsExactly("1st", "2nd");
        PlayGroupResponse drive = quarters.get(0).getGroups().get(0);
        assertThat(drive.getTeamName()).isEqualTo("BAL");
        assertThat(drive.getDescription()).isEqualTo("6 plays, 89 yards, 2:41");
        assertThat(drive.getResult()).isEqualTo("Touchdown");
        assertThat(drive.getScored()).isTrue();
        assertThat(drive.getStartPeriod()).isEqualTo(1);
        assertThat(drive.getStartClock()).isEqualTo("2:38");
        assertThat(drive.getStartPosition()).isEqualTo("BAL 11");
        assertThat(drive.getPlays()).filteredOn(PlayResponse::isScoringPlay).singleElement()
                .satisfies(play -> assertThat(play.getPeriod()).isEqualTo(2));
    }

    @Test
    void driveThatRunsIntoTheNextQuarterIsInBoth() {
        List<PlayPeriodResponse> quarters = plays("nfl-live", League.NFL);

        assertThat(quarters.get(1).getGroups().get(0)).isSameAs(quarters.get(0).getGroups().get(0));
    }

    @Test
    void basketballHasOneListOfPlaysPerHalfAndOvertimeWithoutSubstitutions() {
        List<PlayPeriodResponse> periods = plays("cbb", League.CBB);

        assertThat(periods).singleElement().satisfies(period -> {
            assertThat(period.getNumber()).isEqualTo(3);
            assertThat(period.getLabel()).isEqualTo("OT");
            assertThat(period.getGroups()).hasSize(1);
        });
        List<PlayResponse> plays = periods.get(0).getGroups().get(0).getPlays();
        assertThat(plays).extracting(PlayResponse::getText).noneMatch(text -> text.contains("subbing"))
                .endsWith("End of 1st OT", "End of Game");
        assertThat(plays).filteredOn(PlayResponse::isScoringPlay).isNotEmpty().allSatisfy(play -> {
            assertThat(play.getTeamId()).isIn("28", "2239");
            assertThat(play.getHomeScore()).isNotNull();
            assertThat(play.getClock()).isNotNull();
        });
    }

    // ESPN lists it as the last of the previous drives too.
    @Test
    void driveBeingPlayedIsListedOnceAndHasNoResult() {
        List<PlayGroupResponse> drives = plays("nfl-live", League.NFL).get(1).getGroups();

        assertThat(drives).extracting(PlayGroupResponse::getId).doesNotHaveDuplicates().hasSize(3);
        PlayGroupResponse current = drives.get(2);
        assertThat(current.getResult()).isNull();
        // Only the kickoff so far, and ESPN has the drive start at "CIN 0".
        assertThat(current.getPlays()).singleElement()
                .satisfies(play -> assertThat(play.getSituation()).isNull());
        assertThat(current.getStartPosition()).isNull();
    }

    @Test
    void collegePlaysLeaveOutTheSnapTimeAndTheStartComesFromTheFirstSnap() {
        List<PlayGroupResponse> drives = plays("cfb-live", League.CFB).get(0).getGroups();

        // "MIZ 0" in ESPN's drive.
        assertThat(drives.get(0).getStartPosition()).isEqualTo("MIZ 25");
        // ESPN gives this drive no clock, and its first play the time after it, 11:48.
        assertThat(drives.get(1).getStartClock()).isEqualTo("11:54");
        PlayResponse play = drives.get(1).getPlays().get(0);
        assertThat(play.getText()).startsWith("No Huddle-Shotgun #23 M.Turner rush");
        assertThat(play.getSituation()).isEqualTo("1st & 10 at MIZ 22");
    }

    @Test
    void hockeyHasOneListPerPeriodAndNamesTheShootout() {
        List<PlayPeriodResponse> periods = plays("nhl-shootout", League.NHL);

        assertThat(periods).extracting(PlayPeriodResponse::getLabel).containsExactly("OT", "SO");
        assertThat(periods.get(1).getGroups()).singleElement().satisfies(group -> {
            assertThat(group.getTeamName()).isNull();
            assertThat(group.getPlays().get(1).getText()).isEqualTo("Anton Lundell Goal Wrist Shot");
            assertThat(group.getPlays().get(1).getTeamId()).isEqualTo("26");
            assertThat(group.getPlays().get(1).isScoringPlay()).isTrue();
            // ESPN has the shootout's final 3-2 on its first goal.
            assertThat(group.getPlays()).allSatisfy(play -> assertThat(play.getHomeScore()).isNull());
        });
    }

    @Test
    void baseballHasPlayResultsByHalfInningWithoutThePitches() {
        List<PlayPeriodResponse> innings = plays("mlb", League.MLB);

        assertThat(innings).extracting(PlayPeriodResponse::getLabel).containsExactly("2", "3");
        List<PlayGroupResponse> second = innings.get(0).getGroups();
        assertThat(second).extracting(PlayGroupResponse::getTitle).containsExactly("Top", "Bottom");
        assertThat(second).extracting(PlayGroupResponse::getTeamName).containsExactly("BAL", "TB");
        assertThat(second).extracting(PlayGroupResponse::getDescription).containsExactly("1 run", "No runs");
        assertThat(second.get(0).getPlays()).hasSize(6)
                .allSatisfy(play -> assertThat(play.getText()).doesNotStartWith("Pitch"));
        assertThat(second.get(0).getPlays().get(0).getSituation()).isEqualTo("1 out");
        // The pickoff and its result are two entries for the same run.
        assertThat(innings.get(1).getGroups().get(1).getPlays())
                .filteredOn(play -> play.getText().contains("pickoff error")).singleElement()
                .satisfies(play -> assertThat(play.getSituation()).isEqualTo("1 out"));
    }

    @Test
    void soccerHasTheCommentaryOfEachHalf() {
        List<PlayPeriodResponse> halves = plays("mls", League.MLS);

        // Lines after the whistle have no half of their own.
        assertThat(halves).extracting(PlayPeriodResponse::getLabel).containsExactly("2nd");
        List<PlayResponse> plays = halves.get(0).getGroups().get(0).getPlays();
        assertThat(plays).extracting(PlayResponse::getId).doesNotHaveDuplicates();
        assertThat(plays).extracting(PlayResponse::getText)
                .contains("Fourth official has announced 9 minutes of added time.")
                .noneMatch(text -> text.contains("wins a free kick"))
                .noneMatch(text -> text.startsWith("("));
        assertThat(plays).filteredOn(PlayResponse::isScoringPlay).isNotEmpty()
                .allSatisfy(goal -> {
                    assertThat(goal.getText()).contains("Goal");
                    assertThat(goal.getTeamId()).isIn("18986", "20232");
                });
    }

    @Test
    void summaryWithoutPlaysHasNoPeriods() {
        for (League league : League.active()) {
            PlayByPlayResponse empty = mapper.toPlayByPlay(new EspnBoxscoreResponse(), league, 7);
            assertThat(empty.getGameId()).isEqualTo("7");
            assertThat(empty.getPeriods()).as(league.name()).isEmpty();
        }
    }

    private List<PlayPeriodResponse> plays(String name, League league) {
        try (InputStream file = getClass().getResourceAsStream("/espn/" + name + "-plays.json")) {
            return mapper.toPlayByPlay(json.readValue(file, EspnBoxscoreResponse.class), league, 1).getPeriods();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
