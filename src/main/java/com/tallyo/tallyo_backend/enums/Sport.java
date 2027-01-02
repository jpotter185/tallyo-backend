package com.tallyo.tallyo_backend.enums;

import lombok.Getter;

@Getter
public enum Sport {
    HOCKEY("hockey", ContextMode.DATE, TeamOrder.AWAY_LEFT),
    FOOTBALL("football", ContextMode.SEASON, TeamOrder.AWAY_LEFT),
    SOCCER("soccer", ContextMode.DATE, TeamOrder.HOME_LEFT),
    BASEBALL("baseball", ContextMode.DATE, TeamOrder.AWAY_LEFT),
    BASKETBALL("basketball", ContextMode.DATE, TeamOrder.AWAY_LEFT);

    /** ESPN's name for the sport, in its URLs. The frontend picks a game's stats by it too. */
    private final String value;
    private final ContextMode contextMode;
    private final TeamOrder teamOrder;

    Sport(String value, ContextMode contextMode, TeamOrder teamOrder) {
        this.value = value;
        this.contextMode = contextMode;
        this.teamOrder = teamOrder;
    }

    /** How a sport's games are listed: by week of a season, or by day. */
    public enum ContextMode {
        SEASON,
        DATE
    }

    /** Which team comes first. */
    public enum TeamOrder {
        HOME_LEFT,
        AWAY_LEFT
    }
}
