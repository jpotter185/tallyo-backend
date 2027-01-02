package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.dto.PlayByPlayResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeader;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.mapper.EspnPlayByPlayMapper;
import com.tallyo.tallyo_backend.mapper.GameDetailsMapper;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The details and plays of games in the leagues that load them on demand. Opening a game costs one ESPN request, which
 * gives both, and everyone who has it open shares it. They're kept in memory only, since ESPN still has old games.
 */
@Service
public class OpenedGameService {

    /** As often as the scores are updated. */
    static final Duration LIVE_LIFETIME = Duration.ofSeconds(20);
    /** While ESPN can still be adding the last plays and stats. */
    static final Duration UNSETTLED_LIFETIME = Duration.ofMinutes(1);
    /** Before a game there are only the season leaders. */
    static final Duration SCHEDULED_LIFETIME = Duration.ofHours(1);
    static final Duration FINAL_LIFETIME = Duration.ofHours(6);
    /** How long to leave ESPN alone after it failed. */
    static final Duration RETRY_AFTER = Duration.ofSeconds(20);
    static final int MAX_GAMES = 100;

    private final EspnService espnService;
    private final EspnPlayByPlayMapper playByPlayMapper;
    private final GameDetailsMapper detailsMapper;
    private final Clock clock;

    // The games read longest ago are dropped first. Guarded by itself.
    private final Map<Integer, Opened> entries = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Opened> eldest) {
            return size() > MAX_GAMES;
        }
    };
    // One of these is held while asking ESPN, so requests for the same game share one call.
    private final List<Object> fetchLocks = IntStream.range(0, 64).mapToObj(i -> new Object()).toList();

    /**
     * @param state   the game's state when it was read, because what there is to show changes with it
     * @param details null, like plays, if ESPN has failed and there's nothing older to show
     */
    private record Opened(GameState state, GameDetailsResponse details, PlayByPlayResponse plays, Instant freshUntil) {
    }

    public OpenedGameService(EspnService espnService, EspnPlayByPlayMapper playByPlayMapper,
                             GameDetailsMapper detailsMapper, Clock clock) {
        this.espnService = espnService;
        this.playByPlayMapper = playByPlayMapper;
        this.detailsMapper = detailsMapper;
        this.clock = clock;
    }

    /** Waits for ESPN at times, so don't call this in a transaction: it would hold a database connection meanwhile. */
    public GameDetailsResponse getDetails(Game game) {
        return open(game).details();
    }

    /** Without periods if the game hasn't started or ESPN has no plays for it. */
    public PlayByPlayResponse getPlays(Game game) {
        return game.isAwaitingPlay() ? noPlays(game) : open(game).plays();
    }

    private Opened open(Game game) {
        Opened entry = find(game);
        if (!isFresh(entry, game)) {
            synchronized (fetchLocks.get(Math.floorMod(game.getId(), fetchLocks.size()))) {
                entry = find(game);
                if (!isFresh(entry, game)) {
                    entry = load(game, entry);
                    synchronized (entries) {
                        entries.put(game.getId(), entry);
                    }
                }
            }
        }
        if (entry.details() == null) {
            throw new RestClientException("ESPN's details couldn't be read for game " + game.getId());
        }
        return entry;
    }

    private Opened load(Game game, Opened old) {
        // A copy, because the details must not get near the stored game: a save would store them.
        Game read = Game.builder().id(game.getId()).league(game.getLeague()).gameState(game.getGameState())
                .year(game.getYear()).seasonType(game.getSeasonType())
                .homeTeam(game.getHomeTeam()).awayTeam(game.getAwayTeam()).build();
        EspnBoxscoreResponse summary = espnService.attachStatsToGame(read, game.getLeague());
        if (summary == null) {
            // Late details are better than none, as with the scores while ESPN is down.
            return new Opened(game.getGameState(), old == null ? null : old.details(), old == null ? null : old.plays(),
                    clock.instant().plus(RETRY_AFTER));
        }
        if (espnService.isPregame(summary)) {
            // Season averages until the game starts, which can be a little later here than on the scoreboard.
            read.setStats(null);
            read.setPlayers(null);
        }
        List<TeamSeasonLeader> seasonLeaders = !game.isAwaitingPlay() ? List.of()
                : SeasonLeaderService.inDisplayOrder(game.getLeague(),
                espnService.toSeasonLeaders(summary, game.getId()).stream()
                        .map(leader -> SeasonLeaderService.toSeasonLeader(
                                game.getLeague(), game, leader, clock.instant())));
        GameDetailsResponse details = detailsMapper.toResponse(read, seasonLeaders);
        PlayByPlayResponse plays = playByPlayMapper.toPlayByPlay(summary, game.getLeague(), game.getId());
        // ESPN can answer without the plays or the box score for a moment.
        return new Opened(game.getGameState(),
                old != null && hasBoxScore(old.details()) && !hasBoxScore(details) ? old.details() : details,
                old != null && hasPlays(old.plays()) && !hasPlays(plays) ? old.plays() : plays,
                clock.instant().plus(lifetime(game, hasBoxScore(details))));
    }

    private Duration lifetime(Game game, boolean hasBoxScore) {
        if (game.isAwaitingPlay()) {
            return SCHEDULED_LIFETIME;
        }
        if (!game.isFinal()) {
            return LIVE_LIFETIME;
        }
        boolean isSettled = game.getFinalSince() == null
                || game.getFinalSince().isBefore(clock.instant().minus(LiveGameService.FINAL_SETTLE_WINDOW));
        return isSettled && hasBoxScore ? FINAL_LIFETIME : UNSETTLED_LIFETIME;
    }

    private static boolean hasBoxScore(GameDetailsResponse details) {
        return details != null && !details.getPlayers().isEmpty();
    }

    private static boolean hasPlays(PlayByPlayResponse plays) {
        return plays != null && !plays.getPeriods().isEmpty();
    }

    private static PlayByPlayResponse noPlays(Game game) {
        return new PlayByPlayResponse(String.valueOf(game.getId()), List.of());
    }

    private Opened find(Game game) {
        synchronized (entries) {
            return entries.get(game.getId());
        }
    }

    private boolean isFresh(Opened entry, Game game) {
        return entry != null && entry.state() == game.getGameState() && clock.instant().isBefore(entry.freshUntil());
    }
}
