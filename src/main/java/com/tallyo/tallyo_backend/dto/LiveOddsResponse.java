package com.tallyo.tallyo_backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class LiveOddsResponse {
    private String homeSpread;
    private String awaySpread;
    private String homeMoneyLine;
    private String awayMoneyLine;
    private String drawMoneyLine;
    private String overUnder;
}
