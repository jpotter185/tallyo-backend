package com.tallyo.tallyo_backend.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

import static com.tallyo.tallyo_backend.enums.League.Feature.DETAILS_ON_DEMAND;
import static com.tallyo.tallyo_backend.enums.League.Feature.INJURIES;
import static com.tallyo.tallyo_backend.enums.League.Feature.LIVE_DETAILS;
import static com.tallyo.tallyo_backend.enums.League.Feature.ODDS;
import static com.tallyo.tallyo_backend.enums.League.Feature.PLAYER_STATS;
import static com.tallyo.tallyo_backend.enums.League.Feature.RANKINGS;
import static com.tallyo.tallyo_backend.enums.League.Feature.RETIRED;
import static com.tallyo.tallyo_backend.enums.League.Feature.STANDINGS;

/** The leagues in the app. What a league has in common with others of its sport is in {@link Sport}. */
public enum League {
    // Declaration order drives /api/v1/leagues and therefore the frontend tab order.
    MLS(Sport.SOCCER, "usa.1", "MLS", STANDINGS, LIVE_DETAILS),
    NFL(Sport.FOOTBALL, "nfl", "NFL", STANDINGS, LIVE_DETAILS, ODDS, PLAYER_STATS, INJURIES),
    CFB(Sport.FOOTBALL, "college-football", "CFB", STANDINGS, LIVE_DETAILS, ODDS, PLAYER_STATS, RANKINGS),
    NHL(Sport.HOCKEY, "nhl", "NHL", STANDINGS, LIVE_DETAILS),
    MLB(Sport.BASEBALL, "mlb", "MLB", STANDINGS, LIVE_DETAILS, ODDS, PLAYER_STATS),
    /** Men's college basketball, all of Division I. */
    CBB(Sport.BASKETBALL, "mens-college-basketball", "CBB", STANDINGS, LIVE_DETAILS, ODDS, PLAYER_STATS, RANKINGS,
            DETAILS_ON_DEMAND),
    // Retired, so keep it last.
    WORLD_CUP(Sport.SOCCER, "fifa.world", "World Cup", RETIRED);

    enum Feature {
        STANDINGS,
        LIVE_DETAILS,
        ODDS,
        PLAYER_STATS,
        /** ESPN's injury reports and quarterback depth charts. */
        INJURIES,
        /** A Top 25, which ESPN's scoreboard gives as of each game's week. */
        RANKINGS,
        /**
         * Has too many games at once to read a summary of each from ESPN. The scores all come with the scoreboard,
         * in a job of their own ({@code ScoreUpdateService}), so they can't hold up another league. Stats, leaders,
         * players, plays and the chance to win are read when someone opens a game ({@code OpenedGameService}), and
         * never stored.
         */
        DETAILS_ON_DEMAND,
        /**
         * Kept only so stored rows stay valid and load through JPA. Hidden from league lists and
         * never polled, schedule-refreshed or backfilled from ESPN.
         */
        RETIRED
    }

    @Getter
    private final Sport sport;
    /** ESPN's name for the league, in its URLs. */
    @Getter
    private final String value;
    @Getter
    private final String label;
    private final Set<Feature> features;

    League(Sport sport, String value, String label, Feature... features) {
        this.sport = sport;
        this.value = value;
        this.label = label;
        this.features = EnumSet.noneOf(Feature.class);
        this.features.addAll(List.of(features));
    }

    public boolean supportsStandings() {
        return features.contains(STANDINGS);
    }

    public boolean supportsLiveDetails() {
        return features.contains(LIVE_DETAILS);
    }

    public boolean supportsOdds() {
        return features.contains(ODDS);
    }

    public boolean supportsPlayerStats() {
        return features.contains(PLAYER_STATS);
    }

    public boolean supportsInjuries() {
        return features.contains(INJURIES);
    }

    public boolean hasRankings() {
        return features.contains(RANKINGS);
    }

    public boolean loadsDetailsOnDemand() {
        return features.contains(DETAILS_ON_DEMAND);
    }

    /**
     * ESPN's number for all of a college sport's Division I. Without it, ESPN's lists leave out most games. College
     * football needs it for the odds only: its scoreboard lists the top division by itself.
     */
    public OptionalInt getDivisionOneGroup() {
        return switch (this) {
            case CFB -> OptionalInt.of(90);
            case CBB -> OptionalInt.of(50);
            default -> OptionalInt.empty();
        };
    }

    public boolean isRetired() {
        return features.contains(RETIRED);
    }

    /** Leagues that are listed and fetched from ESPN (everything except retired ones). */
    public static List<League> active() {
        return Arrays.stream(values()).filter(league -> !league.isRetired()).toList();
    }

    /** The league with this id, like "nfl", in any case. */
    public static Optional<League> fromId(String id) {
        String name = id == null ? "" : id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(league -> league.name().equals(name)).findFirst();
    }

    public String getId() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String getPath() {
        return "/" + getId();
    }
}
