package com.tallyo.tallyo_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
@AllArgsConstructor
public class PlayPeriodResponse {
    private int number;
    /** Short, as on a scoreboard: "1st", "OT", or "7" for an inning. */
    private String label;
    private List<PlayGroupResponse> groups;
}
