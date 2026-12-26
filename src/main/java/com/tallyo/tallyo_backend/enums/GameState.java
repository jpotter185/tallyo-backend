package com.tallyo.tallyo_backend.enums;

import java.util.Set;

/**
 * Where a game stands, the same for every sport. ESPN's status names differ by sport (a soccer
 * final is STATUS_FULL_TIME), so queries and checks go by this and the name is only shown.
 */
public enum GameState {
    SCHEDULED,
    /**
     * Being played, paused or held up. Anything unfinished that ESPN doesn't call scheduled,
     * postponed or canceled counts, so it keeps being refreshed until ESPN marks it completed.
     */
    LIVE,
    FINAL,
    POSTPONED,
    CANCELED;

    // ESPN uses the same names for a delay before the start and one during the game, so these
    // are never taken for scheduled games, whose saves carry no stats.
    private static final Set<String> HELD_UP_STATUSES =
            Set.of("STATUS_DELAYED", "STATUS_RAIN_DELAY", "STATUS_SUSPENDED");

    /**
     * From the type of an ESPN status.
     *
     * @param espnState pre, in or post. Postponed and canceled games are post too, with
     *                  completed false, so those two are told apart by name.
     */
    public static GameState from(String espnState, String statusName, Boolean completed) {
        if ("STATUS_POSTPONED".equals(statusName)) {
            return POSTPONED;
        }
        if ("STATUS_CANCELED".equals(statusName)) {
            return CANCELED;
        }
        if (Boolean.TRUE.equals(completed)) {
            return FINAL;
        }
        if (statusName != null && HELD_UP_STATUSES.contains(statusName)) {
            return LIVE;
        }
        if (espnState == null) {
            return statusName == null || "STATUS_SCHEDULED".equals(statusName) ? SCHEDULED : LIVE;
        }
        return "pre".equals(espnState) ? SCHEDULED : LIVE;
    }

    /** Not started, so it has no stats of its own yet. */
    public boolean isAwaitingPlay() {
        return this == SCHEDULED || this == POSTPONED;
    }
}
