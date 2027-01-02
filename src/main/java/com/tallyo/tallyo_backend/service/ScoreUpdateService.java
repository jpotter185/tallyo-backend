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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Keeps the scores of the leagues whose details load on demand up to date, every 20 seconds. One scoreboard request and
 * one for the odds cover all of a league's games, however many there are. It runs apart from {@link LiveGameService},
 * so a slow or failed answer here never holds up the other leagues.
 */
@Service
public class ScoreUpdateService {

    private static final Logger logger = LoggerFactory.getLogger(ScoreUpdateService.class);
    private static final ZoneId ESPN_SCOREBOARD_ZONE = ZoneId.of("America/New_York");

    private final GameRepository gameRepository;
    private final EspnService espnService;
    private final LiveOddsService liveOddsService;
    private final GameWriter gameWriter;
    private final Clock clock;

    public ScoreUpdateService(GameRepository gameRepository, EspnService espnService, LiveOddsService liveOddsService,
                              GameWriter gameWriter, Clock clock) {
        this.gameRepository = gameRepository;
        this.espnService = espnService;
        this.liveOddsService = liveOddsService;
        this.gameWriter = gameWriter;
        this.clock = clock;
    }

    // Asks ESPN only when a game is on or due to start, like the live job.
    @Scheduled(fixedRate = 20000)
    public void updateScores() {
        for (League league : League.active()) {
            if (league.loadsDetailsOnDemand()) {
                try {
                    updateScores(league);
                } catch (Exception e) {
                    logger.error("Error updating scores for league {}:", league, e);
                }
            }
        }
    }

    private void updateScores(League league) {
        // Only the days with a game on, usually one. A day of college basketball is almost 3 MB.
        TreeSet<LocalDate> days = gameRepository.findStartsNeedingUpdate(league.name()).stream()
                .map(start -> start.atZone(ESPN_SCOREBOARD_ZONE).toLocalDate())
                .collect(Collectors.toCollection(TreeSet::new));
        if (days.isEmpty()) {
            return;
        }
        long startTime = System.currentTimeMillis();
        List<Game> games = espnService.fetchGames(league, days.first(), days.last());
        liveOddsService.attachOdds(games, league, days.first(), days.last());
        int saved = gameWriter.withLock(league, () -> saveScores(games));
        logger.info("Updated the scores of {} {} games in {}ms",
                saved, league, System.currentTimeMillis() - startTime);
    }

    /**
     * Saves games as the scoreboard has them. Finished ones are left alone once ESPN has had time to post the result,
     * as in the live job. No details are stored for these leagues, so none can be lost.
     */
    int saveScores(List<Game> games) {
        Map<Integer, StoredGame> stored = gameRepository.findStoredGames(
                        games.stream().map(Game::getId).toList()).stream()
                .collect(Collectors.toMap(StoredGame::id, game -> game));
        Instant now = clock.instant();
        List<Game> toSave = games.stream()
                .filter(game -> !isSettled(stored.get(game.getId()), now))
                .toList();
        LiveGameService.keepPregameLines(toSave, stored);
        LiveGameService.setFinalSince(toSave, stored, now);
        gameWriter.keepCurrentTeams(toSave);
        gameWriter.saveGames(toSave);
        return toSave.size();
    }

    private static boolean isSettled(StoredGame game, Instant now) {
        return game != null && game.gameState() == GameState.FINAL
                && (game.finalSince() == null
                || !game.finalSince().isAfter(now.minus(LiveGameService.FINAL_SETTLE_WINDOW)));
    }
}
