package com.tallyo.tallyo_backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

/** A drive in football, half an inning in baseball, and the whole period in hockey and soccer. */
@Getter
@Builder
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PlayGroupResponse {
    private String id;
    /** The team with the ball or at bat. Null for a whole period, as are the fields up to startPosition. */
    private String teamId;
    private String teamName;
    /** Baseball only: "Top" or "Bottom". */
    private String title;
    /** Like "6 plays, 74 yards, 2:55" or "2 runs". */
    private String description;
    /** Football only: how the drive ended, like "Touchdown". Null while it goes on. */
    private String result;
    private Boolean scored;
    private Integer startPeriod;
    private String startClock;
    /** Football only: where the first play from scrimmage started, like "BAL 26". */
    private String startPosition;
    private List<PlayResponse> plays;
}
