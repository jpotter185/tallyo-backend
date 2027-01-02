package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.InvalidRequestException;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Keeps the coming games stored: at startup, every night, and when asked for a whole year. */
@Service
public class ScheduleRefreshService {

    private static final Logger logger = LoggerFactory.getLogger(ScheduleRefreshService.class);
    private static final int SCHEDULE_LOOKBACK_DAYS = 7;
    // Rolling, not tied to the calendar year, so late-December refreshes still
    // seed January games (NFL weeks 17-18 and playoffs, bowls, NHL).
    private static final int SEASON_LOOKAHEAD_DAYS = 180;
    // What most refreshes cover. New games, times and dates are nearly always this close,
    // and it's as far as the season leaders need.
    private static final int NEAR_LOOKAHEAD_DAYS = SeasonLeaderService.LOOKAHEAD_DAYS;
    private static final DayOfWeek SEASON_REFRESH_DAY = DayOfWeek.WEDNESDAY;

    private final GameRepository gameRepository;
    private final EspnService espnService;
    private final SeasonLeaderService seasonLeaderService;
    private final GameRepairService gameRepairService;
    private final GameWriter gameWriter;
    private final Clock clock;
    // How far ahead the startup refresh looks (TALLYO_STARTUP_REFRESH_DAYS). verify-app.sh
    // shortens this, since it waits for the startup refresh. SEASON_LOOKAHEAD_DAYS fills a
    // new database with the whole season at once.
    @Value("${tallyo.startup-refresh-days:" + NEAR_LOOKAHEAD_DAYS + "}")
    int startupRefreshDays = NEAR_LOOKAHEAD_DAYS;

    public ScheduleRefreshService(GameRepository gameRepository, EspnService espnService,
                                  SeasonLeaderService seasonLeaderService,
                                  GameRepairService gameRepairService, GameWriter gameWriter, Clock clock) {
        this.gameRepository = gameRepository;
        this.espnService = espnService;
        this.seasonLeaderService = seasonLeaderService;
        this.gameRepairService = gameRepairService;
        this.gameWriter = gameWriter;
        this.clock = clock;
    }

    // Runs once, on the scheduler's threads, so the app is ready without waiting for it.
    @Scheduled(initialDelay = 0)
    public void refreshOnStartup() {
        refreshSchedules(startupRefreshDays);
    }

    // The coming weeks every day, the rest of the season once a week.
    @Scheduled(cron = "0 0 4 * * *", zone = "America/New_York")
    public void refreshDaily() {
        refreshSchedules(LocalDate.now(clock).getDayOfWeek() == SEASON_REFRESH_DAY
                ? SEASON_LOOKAHEAD_DAYS : NEAR_LOOKAHEAD_DAYS);
    }

    // Seeds/refreshes the next lookaheadDays of schedule for every league
    // so the 20s live-update job has upcoming games to trigger on. Schedule-only,
    // but ESPN takes one date per request, so this is one request per day per
    // league, plus one summary per game that is some team's next one within five
    // weeks, for the teams' season leaders. Past days are mostly skipped: games
    // that have started aren't saved here anyway; the short lookback only lets
    // pruning catch recently replaced placeholders.
    private void refreshSchedules(int lookaheadDays) {
        long startTime = System.currentTimeMillis();
        LocalDate today = LocalDate.now(clock);
        LocalDate start = today.minusDays(SCHEDULE_LOOKBACK_DAYS);
        LocalDate end = today.plusDays(lookaheadDays);
        logger.info("Refreshing schedules for all leagues from {} to {}", start, end);
        Map<League, List<Game>> schedules = new LinkedHashMap<>();
        for (League league : League.active()) {
            try {
                EspnService.RangeFetchResult fetched = fetchSchedule(league, start, end,
                        today.plusDays(SEASON_LOOKAHEAD_DAYS));
                List<Game> games = fetched.games();
                // Their season leaders come with the rest of the details, when a game is opened.
                if (!league.loadsDetailsOnDemand()) {
                    schedules.put(league, games);
                }
                // A game missing from a day that couldn't be read isn't stale.
                boolean canPrune = fetched.failedDays().isEmpty();
                int[] counts = gameWriter.withLock(league, () -> new int[]{
                        saveScheduleGames(games),
                        canPrune ? pruneStaleScheduledGames(league, games, start, end) : 0});
                int saved = counts[0];
                int pruned = counts[1];
                if (!canPrune) {
                    logger.warn("Skipping pruning for {}: {} days could not be read",
                            league, fetched.failedDays().size());
                }
                logger.info("Refreshed schedule for {}: saved {} of {} games, pruned {} stale",
                        league, saved, games.size(), pruned);
            } catch (Exception e) {
                logger.error("Schedule refresh failed for {}: {}", league, e.getMessage());
            }
        }
        try {
            gameRepairService.repairUnfinishedGames();
        } catch (Exception e) {
            logger.error("Unfinished game repair failed: {}", e.getMessage());
        }
        // Last, and outside the write lock: it only writes team_season_leaders.
        schedules.forEach((league, games) -> {
            try {
                seasonLeaderService.refresh(league, games, clock.instant());
            } catch (Exception e) {
                logger.error("Season leader refresh failed for {}: {}", league, e.getMessage());
            }
        });
        gameRepairService.repairFinishedGames();
        logger.info("Finished refreshing schedules in {}ms", System.currentTimeMillis() - startTime);
    }

    // A stored game that ESPN no longer lists on its day was replaced, or moved. If it could
    // have moved past the end of this refresh, the rest of the season is read too (about 145
    // requests), so only replaced games are pruned and a moved one gets its new date.
    private EspnService.RangeFetchResult fetchSchedule(League league, LocalDate start, LocalDate end,
                                                       LocalDate seasonEnd) {
        EspnService.RangeFetchResult near = espnService.fetchScheduleForRange(league, start, end);
        if (!end.isBefore(seasonEnd) || !near.failedDays().isEmpty()) {
            return near;
        }
        Set<Integer> listed = near.games().stream().map(Game::getId).collect(Collectors.toSet());
        if (listed.containsAll(gameRepository.findGameIdsAwaitingPlay(league, windowStart(start), windowEnd(end)))) {
            return near;
        }
        logger.info("Reading the rest of the {} season, because stored games are missing from their days", league);
        EspnService.RangeFetchResult rest =
                espnService.fetchScheduleForRange(league, end.plusDays(1), seasonEnd);
        Map<Integer, Game> games = new LinkedHashMap<>();
        near.games().forEach(game -> games.put(game.getId(), game));
        rest.games().forEach(game -> games.put(game.getId(), game));
        return new EspnService.RangeFetchResult(new ArrayList<>(games.values()), rest.failedDays());
    }

    // A schedule-only Game carries null stats/leaders/scoringPlays collections;
    // merging one over an ingested game orphan-deletes those children. Only save
    // games that are new or still awaiting play (which have no details to lose) -
    // live games are owned by the 20s job and finished games don't change.
    private int saveScheduleGames(List<Game> games) {
        List<Integer> ids = games.stream().map(Game::getId).toList();
        // The final flag counts too, because an older app version leaves the state out of date
        // on a game it finishes. A game without a state gets one here.
        Set<Integer> started = gameRepository.findStoredGames(ids).stream()
                .filter(game -> Boolean.TRUE.equals(game.finalGame())
                        || (game.gameState() != null && !game.gameState().isAwaitingPlay()))
                .map(StoredGame::id)
                .collect(Collectors.toSet());

        List<Game> toSave = games.stream()
                .filter(game -> !started.contains(game.getId()))
                .toList();
        gameWriter.keepCurrentTeams(toSave);
        gameWriter.saveGames(toSave);
        return toSave.size();
    }

    // ESPN sometimes replaces a scheduled event with a new id (common with CFB
    // preseason placeholders), leaving the old id in our DB as a duplicate.
    // Delete scheduled games in the refreshed window that ESPN no longer lists.
    // An empty fetch skips pruning so a bad ESPN response can't wipe a schedule.
    // A stale game can still have child rows (stats from a game that went live
    // and was reset to scheduled), which are deleted along with it.
    private int pruneStaleScheduledGames(League league, List<Game> fetchedGames,
                                         LocalDate start, LocalDate end) {
        if (fetchedGames.isEmpty()) {
            return 0;
        }
        List<Integer> staleIds = gameRepository.findStaleScheduledGameIds(league, windowStart(start), windowEnd(end),
                fetchedGames.stream().map(Game::getId).toList());
        if (staleIds.isEmpty()) {
            return 0;
        }
        logger.info("Pruning {} stale scheduled {} games: {}", staleIds.size(), league, staleIds);
        return gameWriter.deleteGames(staleIds);
    }

    // The window starts a day after the first fetched date: ESPN's scoreboard
    // days aren't UTC days, so a game near that edge may not have been fetched.
    private static Instant windowStart(LocalDate start) {
        return start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static Instant windowEnd(LocalDate end) {
        return end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** Fetches a whole year of a league again and saves it, with each game's stats if asked. */
    public List<Game> updateGames(League league, int year, boolean shouldFetchStats) {
        if (league.isRetired()) {
            throw new InvalidRequestException("League " + league.getId() + " is retired and no longer updated");
        }
        List<Game> games = espnService.fetchYear(league, year, shouldFetchStats);
        gameWriter.keepCurrentTeams(games);
        gameWriter.saveGames(games);
        return games;
    }
}
