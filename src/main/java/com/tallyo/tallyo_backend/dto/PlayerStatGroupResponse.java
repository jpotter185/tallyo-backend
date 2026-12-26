package com.tallyo.tallyo_backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
@AllArgsConstructor
public class PlayerStatGroupResponse {
    private Integer teamId;
    private String category;
    private List<String> labels;
    private List<PlayerStatLineResponse> players;
    // ESPN's own total for the team, one value per label. Left out when there is none.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<String> totals;
}
