package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.PlayByPlayResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.ResourceNotFoundException;
import com.tallyo.tallyo_backend.mapper.EspnPlayByPlayMapper;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * Each game's play by play. It's kept in memory only, since ESPN still has the plays of old
 * games. Live games cost no request of their own: the live job hands over the summary it reads
 * every 20 seconds. ESPN is only asked for a game that nobody has opened for a while, or that
 * the live job isn't reading. In leagues whose details load on demand, the plays come with them
 * from {@link OpenedGameService}.
 */
@Service
public class PlayByPlayService {

    // The live job replaces a live game's plays every 20 seconds, or less often with many games
    // on. Plays older than this mean it isn't reading the game.
    static final Duration LIVE_LIFETIME = Duration.ofSeconds(90);
    static final Duration FINAL_LIFETIME = Duration.ofHours(6);
    // How long to leave ESPN alone after it failed.
    static final Duration RETRY_AFTER = Duration.ofSeconds(20);
    // More than are live at once on a college football Saturday. A game takes 50 to 150 KB.
    static final int MAX_GAMES = 200;

    private static final Logger logger = LoggerFactory.getLogger(PlayByPlayService.class);

    private final GameRepository gameRepository;
    private final EspnService espnService;
    private final EspnPlayByPlayMapper mapper;
    private final OpenedGameService openedGameService;
    private final Clock clock;

    // The games read longest ago are dropped first. Guarded by itself.
    private final Map<Integer, Kept> entries = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Kept> eldest) {
            return size() > MAX_GAMES;
        }
    };
    // One of these is held while asking ESPN, so requests for the same game share one call.
    private final List<Object> fetchLocks = IntStream.range(0, 64).mapToObj(i -> new Object()).toList();

    /** @param plays null if ESPN has failed and there's nothing older to show. */
    private record Kept(PlayByPlayResponse plays, Instant freshUntil) {
    }

    public PlayByPlayService(GameRepository gameRepository, EspnService espnService,
                             EspnPlayByPlayMapper mapper, OpenedGameService openedGameService, Clock clock) {
        this.gameRepository = gameRepository;
        this.espnService = espnService;
        this.mapper = mapper;
        this.openedGameService = openedGameService;
        this.clock = clock;
    }

    /** Without periods if the game hasn't started or ESPN has no plays for it. */
    public PlayByPlayResponse getPlays(int gameId) {
        Kept entry = find(gameId);
        if (!isFresh(entry)) {
            Game game = gameRepository.findById(gameId)
                    .orElseThrow(() -> new ResourceNotFoundException("Game not found: " + gameId));
            if (game.getLeague() != null && game.getLeague().loadsDetailsOnDemand()) {
                // Before the lock, which games of other leagues share.
                return openedGameService.getPlays(game);
            }
            synchronized (fetchLocks.get(Math.floorMod(gameId, fetchLocks.size()))) {
                entry = find(gameId);
                if (!isFresh(entry)) {
                    entry = load(game, entry);
                }
            }
        }
        if (entry.plays() == null) {
            throw new RestClientException("ESPN's play by play couldn't be read for game " + gameId);
        }
        return entry.plays();
    }

    /**
     * Keeps the plays of a game whose summary was just read.
     *
     * @param summary null if it couldn't be read, which leaves what's kept as it is
     */
    public void keep(Game game, League league, EspnBoxscoreResponse summary) {
        if (summary == null) {
            return;
        }
        try {
            PlayByPlayResponse plays = mapper.toPlayByPlay(summary, league, game.getId());
            store(game, plays);
        } catch (Exception e) {
            // The scores of the other games come after this.
            logger.warn("Could not read the plays of game {}: {}", game.getId(), e.getMessage());
        }
    }

    private Kept load(Game game, Kept old) {
        int gameId = game.getId();
        if (game.isAwaitingPlay()) {
            return new Kept(new PlayByPlayResponse(String.valueOf(gameId), List.of()), clock.instant());
        }
        EspnBoxscoreResponse summary = espnService.fetchSummaryForGame(gameId, game.getLeague());
        synchronized (entries) {
            // The live job can have read the game while this waited for ESPN.
            Kept newer = entries.get(gameId);
            if (newer != old && isFresh(newer)) {
                return newer;
            }
            if (summary == null) {
                // Late plays are better than none, as with the scores while ESPN is down.
                Kept entry = new Kept(old == null ? null : old.plays(), clock.instant().plus(RETRY_AFTER));
                entries.put(gameId, entry);
                return entry;
            }
            return store(game, mapper.toPlayByPlay(summary, game.getLeague(), gameId));
        }
    }

    private Kept store(Game game, PlayByPlayResponse plays) {
        synchronized (entries) {
            Kept old = entries.get(game.getId());
            // ESPN can answer without the plays for a moment.
            boolean hasLostPlays = plays.getPeriods().isEmpty()
                    && old != null && old.plays() != null && !old.plays().getPeriods().isEmpty();
            boolean isComplete = game.isFinal() && !plays.getPeriods().isEmpty();
            Kept entry = new Kept(hasLostPlays ? old.plays() : plays,
                    clock.instant().plus(isComplete ? FINAL_LIFETIME : LIVE_LIFETIME));
            entries.put(game.getId(), entry);
            return entry;
        }
    }

    private Kept find(int gameId) {
        synchronized (entries) {
            return entries.get(gameId);
        }
    }

    private boolean isFresh(Kept entry) {
        return entry != null && clock.instant().isBefore(entry.freshUntil());
    }
}
