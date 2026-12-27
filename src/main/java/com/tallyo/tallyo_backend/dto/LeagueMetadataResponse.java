package com.tallyo.tallyo_backend.dto;

import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.enums.Sport.ContextMode;
import com.tallyo.tallyo_backend.enums.Sport.TeamOrder;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class LeagueMetadataResponse {
    private String id;
    private String label;
    private String path;
    private boolean supportsStandings;
    private String contextMode;
    private boolean supportsYearFilter;
    private boolean supportsWeekFilter;
    private String statsProfile;
    private String teamOrder;
    private boolean supportsOdds;
    private boolean supportsLiveDetails;
    private boolean supportsPlayerStats;
    private boolean showInHeader;
    private boolean showInDashboard;

    public static LeagueMetadataResponse fromLeague(League league) {
        boolean bySeason = league.getSport().getContextMode() == ContextMode.SEASON;
        return LeagueMetadataResponse.builder()
                .id(league.getId())
                .label(league.getLabel())
                .path(league.getPath())
                .supportsStandings(league.supportsStandings())
                .contextMode(bySeason ? "season" : "date")
                .supportsYearFilter(bySeason)
                .supportsWeekFilter(bySeason)
                .statsProfile(league.getSport().getValue())
                .teamOrder(league.getSport().getTeamOrder() == TeamOrder.HOME_LEFT ? "home-left" : "away-left")
                .supportsOdds(league.supportsOdds())
                .supportsLiveDetails(league.supportsLiveDetails())
                .supportsPlayerStats(league.supportsPlayerStats())
                .showInHeader(true)
                .showInDashboard(true)
                .build();
    }
}
