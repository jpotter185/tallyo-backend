package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.UnconfirmedFinal;
import com.tallyo.tallyo_backend.dto.UnreadRanking;
import com.tallyo.tallyo_backend.dto.UnreadStatTotals;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnGameMapper;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Corrects and completes stored games, with each schedule refresh: games stuck mid-game, results ESPN changed after
 * the live job stopped, and details that older versions of the app didn't store.
 */
@Service
public class GameRepairService {

    private static final Logger logger = LoggerFactory.getLogger(GameRepairService.class);
    private static final Duration UNFINISHED_REPAIR_LOOKBACK = Duration.ofDays(365);
    // The daily refresh re-reads each finished game once, when it started this long ago.
    private static final Duration FINAL_CONFIRM_DELAY = Duration.ofHours(6);
    // Stop the check when ESPN refuses this many requests in a row.
    private static final int FINAL_CONFIRM_MAX_FAILURES = 10;
    // From Oct 10, 2026 until finalSince was added, a game was never refreshed after its
    // first save as final, so its winner, score, records or stats can be wrong. Games
    // before that were still refreshed for a day after they ended.
    private static final Instant FINAL_CONFIRM_START = Instant.parse("2026-10-09T00:00:00Z");
    // One request each. A college season is about 75 game days.
    private static final int RANKING_FILL_MAX_DAYS = 100;
    private static final int RANKING_FILL_MAX_FAILURES = 5;
    // One request each, about four minutes a refresh.
    private static final int TOTALS_FILL_MAX_GAMES = 500;
    private static final int TOTALS_FILL_MAX_FAILURES = 10;
    private static final ZoneId ESPN_SCOREBOARD_ZONE = ZoneId.of("America/New_York");

    private final GameRepository gameRepository;
    private final EspnService espnService;
    private final LiveGameService liveGameService;
    private final ScoreUpdateService scoreUpdateService;
    private final GameWriter gameWriter;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public GameRepairService(GameRepository gameRepository, EspnService espnService,
                             LiveGameService liveGameService, ScoreUpdateService scoreUpdateService,
                             GameWriter gameWriter,
                             TransactionTemplate transactionTemplate, Clock clock) {
        this.gameRepository = gameRepository;
        this.espnService = espnService;
        this.liveGameService = liveGameService;
        this.scoreUpdateService = scoreUpdateService;
        this.gameWriter = gameWriter;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Each step on its own, so one that fails leaves the rest. */
    void repairFinishedGames() {
        attempt("Filling in rankings", () -> League.active().stream().filter(League::hasRankings)
                .forEach(this::fillMissingRankings));
        attempt("Checking finished games", this::confirmFinalGames);
        // After the check above, which saves the totals of the games it re-reads.
        attempt("Filling in team totals", this::fillMissingStatTotals);
    }

    private void attempt(String step, Runnable work) {
        try {
            work.run();
        } catch (Exception e) {
            logger.error("{} failed: {}", step, e.getMessage());
        }
    }

    // A game the live job stopped polling before ESPN marked it completed
    // (e.g. a status it didn't treat as live) would otherwise stay stuck
    // mid-game forever: the schedule refresh never overwrites started games.
    // Re-fetch each one from its scoreboard day (ESPN keys those by Eastern
    // date) and save it with its summary. Games from the last 24h are left to
    // the live job; older than a year are left alone.
    void repairUnfinishedGames() {
        Instant now = Instant.now();
        List<Game> stuck = gameRepository.findUnfinishedStartedGames(
                now.minus(UNFINISHED_REPAIR_LOOKBACK), now.minus(LiveGameService.LIVE_WINDOW));
        if (stuck.isEmpty()) {
            return;
        }
        logger.info("Re-fetching {} started but unfinished games: {}",
                stuck.size(), stuck.stream().map(Game::getId).toList());
        Map<League, Map<LocalDate, Set<Integer>>> byLeagueAndDay = stuck.stream()
                .filter(game -> game.getLeague() != null && !game.getLeague().isRetired())
                .collect(Collectors.groupingBy(Game::getLeague,
                        Collectors.groupingBy(game -> game.getIsoDate().atZone(ESPN_SCOREBOARD_ZONE).toLocalDate(),
                                Collectors.mapping(Game::getId, Collectors.toSet()))));
        int repaired = 0;
        for (Map.Entry<League, Map<LocalDate, Set<Integer>>> leagueEntry : byLeagueAndDay.entrySet()) {
            League league = leagueEntry.getKey();
            for (Map.Entry<LocalDate, Set<Integer>> dayEntry : leagueEntry.getValue().entrySet()) {
                LocalDate day = dayEntry.getKey();
                try {
                    List<Game> refetched = espnService.fetchGames(league, day, day).stream()
                            .filter(game -> dayEntry.getValue().contains(game.getId()))
                            .toList();
                    gameWriter.withLock(league, () -> league.loadsDetailsOnDemand()
                            ? scoreUpdateService.saveScores(refetched)
                            : liveGameService.updateLiveGames(league, refetched));
                    repaired += (int) refetched.stream().filter(Game::isFinal).count();
                } catch (Exception e) {
                    logger.error("Could not re-fetch unfinished {} games for {}: {}",
                            league, day, e.getMessage());
                }
            }
        }
        logger.info("Re-fetched unfinished games: {} of {} now final", repaired, stuck.size());
    }

    // Reads the rankings of games that were saved before rankings were, newest first and at
    // most RANKING_FILL_MAX_DAYS days per refresh, so older seasons fill in over several days.
    // ESPN's scoreboard keeps the ranking each team had that week. Only the two rank columns
    // are written: saving the game itself without its summary would delete its stats.
    private void fillMissingRankings(League league) {
        Map<LocalDate, Set<Integer>> idsByDay = gameRepository.findGamesWithoutRankings(league, clock.instant())
                .stream()
                .collect(Collectors.groupingBy(
                        game -> game.isoDate().atZone(ESPN_SCOREBOARD_ZONE).toLocalDate(),
                        LinkedHashMap::new, Collectors.mapping(UnreadRanking::id, Collectors.toCollection(HashSet::new))));
        if (idsByDay.isEmpty()) {
            return;
        }
        int filled = 0;
        int failuresInARow = 0;
        for (LocalDate day : idsByDay.keySet().stream().limit(RANKING_FILL_MAX_DAYS).toList()) {
            if (failuresInARow >= RANKING_FILL_MAX_FAILURES) {
                logger.warn("Stopped filling in rankings after {} failed days in a row", failuresInARow);
                break;
            }
            try {
                Set<Integer> missing = idsByDay.get(day);
                List<Game> fetched = espnService.fetchGames(league, day, day);
                for (Game game : fetched) {
                    if (missing.remove(game.getId())) {
                        filled += gameRepository.updateRankings(game.getId(), game.getHomeRank(), game.getAwayRank());
                    }
                }
                // ESPN no longer lists these, so don't ask for their day again every time.
                if (!fetched.isEmpty()) {
                    missing.forEach(id -> gameRepository.updateRankings(
                            id, EspnGameMapper.UNRANKED, EspnGameMapper.UNRANKED));
                }
                failuresInARow = 0;
            } catch (Exception e) {
                failuresInARow++;
                logger.error("Could not fill in {} rankings for {}: {}", league, day, e.getMessage());
            }
        }
        logger.info("Filled in rankings for {} {} games; {} days had games without them",
                filled, league, idsByDay.size());
    }

    // Reads ESPN's team totals for the games that were saved before totals were, newest first
    // and at most TOTALS_FILL_MAX_GAMES per refresh, so older seasons fill in over several
    // days. Only the totals column is written, so nothing stored can be lost. A game whose
    // summary fails or has no player tables is tried again on the next refresh.
    private void fillMissingStatTotals() {
        List<UnreadStatTotals> unread = gameRepository.findFinalsWithoutStatTotals().stream()
                .filter(game -> game.league() != null && !game.league().isRetired())
                .toList();
        if (unread.isEmpty()) {
            return;
        }
        int filled = 0;
        int failuresInARow = 0;
        for (UnreadStatTotals game : unread.stream().limit(TOTALS_FILL_MAX_GAMES).toList()) {
            if (failuresInARow >= TOTALS_FILL_MAX_FAILURES) {
                logger.warn("Stopped filling in team totals after {} failed games in a row", failuresInARow);
                break;
            }
            try {
                List<GamePlayer> players = espnService.fetchPlayers(game.id(), game.league());
                if (players == null) {
                    failuresInARow++;
                    continue;
                }
                failuresInARow = 0;
                if (players.isEmpty()) {
                    continue;
                }
                players.stream()
                        .filter(player -> player.getDisplayOrder() == 0)
                        .forEach(row -> gameRepository.updateStatTotals(game.id(), row.getKey().getTeamId(),
                                row.getKey().getCategory(), row.getStatLabels(), row.getStatTotals()));
                gameRepository.markStatTotalsRead(game.id());
                filled++;
            } catch (Exception e) {
                failuresInARow++;
                logger.error("Could not fill in the team totals of game {}: {}", game.id(), e.getMessage());
            }
        }
        logger.info("Filled in team totals for {} of {} games without them", filled, unread.size());
    }

    // Re-reads each finished game from ESPN once, some hours after it ended, so a result
    // ESPN posted or corrected after the live job stopped still gets stored. The first run
    // also repairs the games saved since FINAL_CONFIRM_START. A game that can't be read in
    // full stays as it is and is tried again on the next refresh. ESPN is read outside the
    // write lock, so a long first run doesn't hold up live scores.
    private void confirmFinalGames() {
        Instant now = clock.instant();
        Instant oldest = now.minus(UNFINISHED_REPAIR_LOOKBACK);
        List<UnconfirmedFinal> unconfirmed = gameRepository.findUnconfirmedFinals(
                        oldest.isAfter(FINAL_CONFIRM_START) ? oldest : FINAL_CONFIRM_START,
                        now.minus(FINAL_CONFIRM_DELAY), now.minus(LiveGameService.FINAL_SETTLE_WINDOW)).stream()
                .filter(game -> game.league() != null && !game.league().isRetired())
                .toList();
        if (unconfirmed.isEmpty()) {
            return;
        }
        logger.info("Checking the results of {} finished games", unconfirmed.size());
        Map<League, Map<LocalDate, Set<Integer>>> byLeagueAndDay = unconfirmed.stream()
                .collect(Collectors.groupingBy(UnconfirmedFinal::league,
                        Collectors.groupingBy(game -> game.isoDate().atZone(ESPN_SCOREBOARD_ZONE).toLocalDate(),
                                Collectors.mapping(UnconfirmedFinal::id, Collectors.toSet()))));
        int confirmed = 0;
        int failuresInARow = 0;
        List<Integer> corrected = new ArrayList<>();
        for (Map.Entry<League, Map<LocalDate, Set<Integer>>> leagueEntry : byLeagueAndDay.entrySet()) {
            League league = leagueEntry.getKey();
            for (Map.Entry<LocalDate, Set<Integer>> dayEntry : leagueEntry.getValue().entrySet()) {
                if (failuresInARow >= FINAL_CONFIRM_MAX_FAILURES) {
                    break;
                }
                LocalDate day = dayEntry.getKey();
                try {
                    List<Game> refetched = espnService.fetchGames(league, day, day).stream()
                            .filter(game -> dayEntry.getValue().contains(game.getId()))
                            .filter(Game::isFinal)
                            .toList();
                    // With details on demand there's nothing more to read than the scoreboard.
                    List<Game> complete = new ArrayList<>(league.loadsDetailsOnDemand() ? refetched : List.of());
                    for (Game game : league.loadsDetailsOnDemand() ? List.<Game>of() : refetched) {
                        if (failuresInARow >= FINAL_CONFIRM_MAX_FAILURES) {
                            break;
                        }
                        espnService.attachStatsToGame(game, league);
                        // Null stats mean the summary request failed.
                        if (game.getStats() == null) {
                            failuresInARow++;
                        } else {
                            failuresInARow = 0;
                            complete.add(game);
                        }
                    }
                    if (!complete.isEmpty()) {
                        confirmed += gameWriter.withLock(league, () -> saveConfirmedGames(complete, corrected));
                    }
                } catch (Exception e) {
                    failuresInARow++;
                    logger.error("Could not check finished {} games for {}: {}", league, day, e.getMessage());
                }
            }
        }
        if (failuresInARow >= FINAL_CONFIRM_MAX_FAILURES) {
            logger.warn("Stopped checking finished games after {} failed requests in a row", failuresInARow);
        }
        logger.info("Checked finished games: {} of {} confirmed, {} had a wrong winner, score or record: {}",
                confirmed, unconfirmed.size(), corrected.size(), corrected);
    }

    // In one transaction, because the stored details load lazily.
    private int saveConfirmedGames(List<Game> games, List<Integer> corrected) {
        List<Integer> changed = new ArrayList<>();
        Integer saved = transactionTemplate.execute(status -> {
            Map<Integer, Game> stored = gameRepository.findAllById(
                            games.stream().map(Game::getId).toList()).stream()
                    .collect(Collectors.toMap(Game::getId, game -> game));
            GameWriter.loadDetails(List.copyOf(stored.values()));
            List<Game> toSave = games.stream()
                    .filter(game -> stored.containsKey(game.getId())
                            && !GameWriter.losesDetails(stored.get(game.getId()), game))
                    .toList();
            for (Game game : toSave) {
                Game existing = stored.get(game.getId());
                if (hasDifferentResult(existing, game)) {
                    changed.add(game.getId());
                }
                game.setFinalSince(existing.getFinalSince());
                game.setFinalConfirmed(true);
            }
            // These games are over, so a team with any later stored game keeps its row.
            gameWriter.keepCurrentTeams(toSave, clock.instant());
            gameRepository.saveAll(toSave);
            return toSave.size();
        });
        corrected.addAll(changed);
        return saved == null ? 0 : saved;
    }

    private static boolean hasDifferentResult(Game existing, Game fetched) {
        return existing.getWinner() != fetched.getWinner()
                || !Objects.equals(existing.getHomeScore(), fetched.getHomeScore())
                || !Objects.equals(existing.getAwayScore(), fetched.getAwayScore())
                || !Objects.equals(existing.getHomeRecordAtTimeOfGame(), fetched.getHomeRecordAtTimeOfGame())
                || !Objects.equals(existing.getAwayRecordAtTimeOfGame(), fetched.getAwayRecordAtTimeOfGame());
    }
}
