package com.tallyo.tallyo_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
@AllArgsConstructor
public class GameDetailsResponse {
    private String gameId;
    private List<StatLeaderResponse> leaders;
    private List<StatLeaderResponse> seasonLeaders;
    private List<ScoringPlayResponse> scoringPlays;
    private List<PlayerStatGroupResponse> players;
    // These three are on the game itself, except in leagues whose details load on demand.
    private StatResponse stats;
    private String homeWinPercentage;
    private String awayWinPercentage;
}
