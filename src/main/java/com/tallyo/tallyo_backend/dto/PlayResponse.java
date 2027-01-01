package com.tallyo.tallyo_backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** One play. A hockey game has over 300, so fields without a value are left out. */
@Getter
@Builder
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PlayResponse {
    private String id;
    /** The team ESPN gives the play to. Not in football and baseball, where the group has it. */
    private String teamId;
    private String text;
    private Integer period;
    private String clock;
    /** Football: the down and where the ball is before the play. Baseball: the outs after it. */
    private String situation;
    private boolean scoringPlay;
    private Integer homeScore;
    private Integer awayScore;
}
