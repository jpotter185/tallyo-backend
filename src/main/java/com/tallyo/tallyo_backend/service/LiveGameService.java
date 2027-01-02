package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keeps the games being played up to date, every 20 seconds, with their stats. Leagues whose details load on demand
 * have a job of their own, {@link ScoreUpdateService}.
 */
@Service
public class LiveGameService {

    // How long after its start a game can be live.
    static final Duration LIVE_WINDOW = Duration.ofHours(24);
    // How long the live job keeps refreshing a game after it goes final. ESPN can mark a
    // game completed before it posts the winner, the last score and the new records.
    // GameRepository.findLeaguesNeedingUpdate keeps the league polled for as long.
    static final Duration FINAL_SETTLE_WINDOW = Duration.ofMinutes(15);

    private static final Logger logger = LoggerFactory.getLogger(LiveGameService.class);

    private final GameRepository gameRepository;
    private final EspnService espnService;
    private final LiveOddsService liveOddsService;
    private final PlayByPlayService playByPlayService;
    private final GameWriter gameWriter;
    private final Clock clock;

    public LiveGameService(GameRepository gameRepository, EspnService espnService,
                           LiveOddsService liveOddsService, PlayByPlayService playByPlayService,
                           GameWriter gameWriter, Clock clock) {
        this.gameRepository = gameRepository;
        this.espnService = espnService;
        this.liveOddsService = liveOddsService;
        this.playByPlayService = playByPlayService;
        this.gameWriter = gameWriter;
        this.clock = clock;
    }

    // Polls ESPN only for leagues with a live (or due-to-start) game; when
    // nothing is live this is a single DB query and no ESPN calls.
    @Scheduled(fixedRate = 20000)
    public void updateGamesForToday() {
        List<League> leagues;
        try {
            leagues = gameRepository.findLeaguesNeedingUpdate().stream()
                    .map(League::valueOf)
                    .filter(league -> !league.isRetired() && !league.loadsDetailsOnDemand())
                    .toList();
        } catch (Exception e) {
            logger.error("Could not check for live games: {}", e.getMessage());
            return;
        }
        if (leagues.isEmpty()) {
            return;
        }
        long startTime = System.currentTimeMillis();
        LocalDate today = LocalDate.now(clock);
        int updatedGameCount = 0;
        // Each league is isolated so one league's ESPN failure (rate limiting,
        // upstream errors, etc.) can't starve the rest of the leagues of updates.
        for (League league : leagues) {
            try {
                List<Game> games = espnService.fetchGames(league, today.minusDays(1), today);
                liveOddsService.attachOdds(games, league, today.minusDays(1), today);
                updatedGameCount += gameWriter.withLock(league, () -> updateLiveGames(league, games));
            } catch (Exception e) {
                logger.error("Error updating games for league {}:", league, e);
            }
        }
        logger.info("Updated {} games for {} in {}ms",
                updatedGameCount, leagues, System.currentTimeMillis() - startTime);
    }

    // The scoreboard is one request per day; the per-game summary is the
    // expensive part, so only fetch it for games that are playing or just
    // finished. A finished game is refreshed for FINAL_SETTLE_WINDOW, since ESPN
    // can still be posting its result. After that, games stored as final with
    // stats are skipped entirely: saving them without their summary would
    // orphan-delete their stats. A final game without stats (finished while the
    // app was down, so the schedule refresh stored it bare) still gets its
    // summary fetched.
    int updateLiveGames(League league, List<Game> games) {
        Map<Integer, StoredGame> stored = gameRepository.findStoredGames(
                        games.stream().map(Game::getId).toList()).stream()
                .collect(Collectors.toMap(StoredGame::id, game -> game));

        Instant now = clock.instant();
        List<Game> toUpdate = games.stream()
                .filter(game -> {
                    StoredGame existing = stored.get(game.getId());
                    return !isFinalWithStats(existing)
                            || (existing.finalSince() != null
                            && existing.finalSince().isAfter(now.minus(FINAL_SETTLE_WINDOW)));
                })
                .toList();
        toUpdate.stream()
                .filter(game -> !game.isAwaitingPlay())
                .forEach(game -> playByPlayService.keep(game, league, espnService.attachStatsToGame(game, league)));
        keepPregameLines(toUpdate, stored);
        // A finished game whose summary failed or came back incomplete keeps what's
        // stored; the next run tries again.
        Set<Integer> incomplete = gameWriter.findIncomplete(toUpdate.stream()
                .filter(game -> isFinalWithStats(stored.get(game.getId())))
                .toList());
        List<Game> toSave = toUpdate.stream()
                .filter(game -> !incomplete.contains(game.getId()))
                .toList();
        setFinalSince(toSave, stored, now);
        gameWriter.keepCurrentTeams(toSave);
        gameWriter.saveGames(toSave);
        return toSave.size();
    }

    static void setFinalSince(List<Game> games, Map<Integer, StoredGame> stored, Instant now) {
        games.stream()
                .filter(Game::isFinal)
                .forEach(game -> {
                    StoredGame existing = stored.get(game.getId());
                    boolean wasFinal = existing != null && existing.gameState() == GameState.FINAL;
                    game.setFinalSince(wasFinal && existing.finalSince() != null
                            ? existing.finalSince() : now);
                });
    }

    // The scoreboard has no line once a game starts. The live odds come with it, but a game
    // without them keeps the stored one while it's played.
    static void keepPregameLines(List<Game> games, Map<Integer, StoredGame> stored) {
        games.stream()
                .filter(game -> game.isLive() && game.getSpreadText() == null && stored.containsKey(game.getId()))
                .forEach(game -> game.setSpreadText(stored.get(game.getId()).spreadText()));
    }

    private static boolean isFinalWithStats(StoredGame game) {
        return game != null && game.gameState() == GameState.FINAL && game.hasStats();
    }
}
