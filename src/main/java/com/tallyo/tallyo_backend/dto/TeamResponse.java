package com.tallyo.tallyo_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class TeamResponse {
    private TeamKeyResponse teamKey;
    private String name;
    private String abbreviation;
    private String logo;
    private String primaryColor;
    private String alternateColor;
    private String location;
    private String record;
    private String ranking;
    private String score;
}
