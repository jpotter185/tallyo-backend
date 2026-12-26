package com.tallyo.tallyo_backend.mapper;

import java.util.Comparator;
import java.util.List;

/**
 * The order game details list stat leaders and box score tables in. Leaders and
 * players are stored in maps keyed by game, team and stat, so without a defined
 * order they come back in hash order, which differs from game to game. Names
 * listed here come first, in this order; any other name follows, alphabetically.
 */
public final class StatDisplayOrder {

    // ESPN summary leader categories: football, then hockey, then soccer.
    private static final List<String> LEADERS = List.of(
            "passingYards", "rushingYards", "receivingYards", "sacks", "totalTackles", "interceptions",
            "goals", "assists", "points",
            "totalShots", "accuratePasses", "defensiveInterventions", "saves");

    // ESPN box score stat groups (football, then baseball).
    private static final List<String> PLAYER_CATEGORIES = List.of(
            "passing", "rushing", "receiving", "fumbles", "defensive", "interceptions",
            "kickReturns", "puntReturns", "kicking", "punting",
            "batting", "pitching");

    public static final Comparator<String> LEADER_ORDER = byRankThenName(LEADERS);
    public static final Comparator<String> PLAYER_CATEGORY_ORDER = byRankThenName(PLAYER_CATEGORIES);

    private StatDisplayOrder() {
    }

    private static Comparator<String> byRankThenName(List<String> ranked) {
        return Comparator.<String>comparingInt(name -> {
                    // List.of(...).indexOf(null) throws, so check for null first.
                    int rank = name == null ? -1 : ranked.indexOf(name);
                    return rank < 0 ? ranked.size() : rank;
                })
                .thenComparing(Comparator.nullsLast(Comparator.<String>naturalOrder()));
    }
}
