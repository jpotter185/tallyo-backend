package com.tallyo.tallyo_backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

// A team's leader in one stat for the season so far (top passer, scorer, ...), shown on
// its games that haven't started. Stored per team, not in game_leaders: the live job and
// the schedule refresh keep re-saving scheduled games without their details, which
// orphan-deletes a game's leaders. year and seasonType say which part of which season
// the numbers are from. A team's rows are replaced wholesale on refresh.
@Entity
@Table(name = "team_season_leaders")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TeamSeasonLeader {
    @EmbeddedId
    private TeamSeasonLeaderKey key;

    private int year;
    private int seasonType;
    private String displayName;
    private Double statValue;
    @Column(columnDefinition = "text")
    private String displayValue;
    private String playerName;
    private String playerShortName;
    private Instant updatedAt;
}
