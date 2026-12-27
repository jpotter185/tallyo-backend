package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.CurrentContext;
import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.dto.PlayerStatGroupResponse;
import com.tallyo.tallyo_backend.dto.PlayerStatLineResponse;
import com.tallyo.tallyo_backend.dto.ScoringPlayResponse;
import com.tallyo.tallyo_backend.dto.StatLeaderResponse;
import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.dto.UnconfirmedFinal;
import com.tallyo.tallyo_backend.dto.UnreadRanking;
import com.tallyo.tallyo_backend.dto.UnreadStatTotals;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.ScoringPlay;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.InvalidRequestException;
import com.tallyo.tallyo_backend.exception.ResourceNotFoundException;
import com.tallyo.tallyo_backend.mapper.EspnGameMapper;
import com.tallyo.tallyo_backend.repository.GameRepository;
import com.tallyo.tallyo_backend.repository.TeamRepository;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
public class GameServiceImpl implements GameService {

    private static final Logger logger = LoggerFactory.getLogger(GameServiceImpl.class);
    private static final int SCHEDULE_LOOKBACK_DAYS = 7;
    // Rolling, not tied to the calendar year, so late-December refreshes still
    // seed January games (NFL weeks 17-18 and playoffs, bowls, NHL).
    private static final int SEASON_LOOKAHEAD_DAYS = 180;
    // What most refreshes cover. New games, times and dates are nearly always this close,
    // and it's as far as the season leaders need.
    private static final int NEAR_LOOKAHEAD_DAYS = SeasonLeaderService.LOOKAHEAD_DAYS;
    private static final DayOfWeek SEASON_REFRESH_DAY = DayOfWeek.WEDNESDAY;
    private static final Duration LIVE_JOB_WINDOW = Duration.ofHours(24);
    private static final Duration UNFINISHED_REPAIR_LOOKBACK = Duration.ofDays(365);
    // How long the live job keeps refreshing a game after it goes final. ESPN can mark a
    // game completed before it posts the winner, the last score and the new records.
    // GameRepository.findLeaguesNeedingUpdate keeps the league polled for as long.
    private static final Duration FINAL_SETTLE_WINDOW = Duration.ofMinutes(15);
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
    private final TransactionTemplate transactionTemplate;
    private final TeamRepository teamRepository;
    private final SeasonLeaderService seasonLeaderService;
    // Replaced in tests to pin "today" for the schedule window.
    Clock clock = Clock.systemDefaultZone();
    // How far ahead the startup refresh looks (TALLYO_STARTUP_REFRESH_DAYS). verify-app.sh
    // shortens this, since it waits for the startup refresh. SEASON_LOOKAHEAD_DAYS fills a
    // new database with the whole season at once.
    @Value("${tallyo.startup-refresh-days:" + NEAR_LOOKAHEAD_DAYS + "}")
    int startupRefreshDays = NEAR_LOOKAHEAD_DAYS;
    // Scheduled jobs, the startup refresh included, run on a thread pool
    // (spring.task.scheduling.pool.size), so the live job and the schedule refresh can overlap.
    // Both save games: a schedule-only save racing a live save could
    // overwrite a just-started game with its bare scheduled copy (orphan-deleting its
    // stats). Only the read-check-save steps are locked, not the ESPN schedule fetches,
    // so a long schedule refresh doesn't stall live updates.
    private final ReentrantLock gameWriteLock = new ReentrantLock();

    public GameServiceImpl(GameRepository gameRepository, EspnService espnService,
                           TransactionTemplate transactionTemplate, TeamRepository teamRepository,
                           SeasonLeaderService seasonLeaderService) {
        this.gameRepository = gameRepository;
        this.teamRepository = teamRepository;
        this.seasonLeaderService = seasonLeaderService;
        this.espnService = espnService;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Game> getGames(League league, int year, int seasonType, int week, String date, String timezone, Pageable pageable) {
        Page<Game> games = gameRepository.getGames(league, year, seasonType, week,
                startOfDay(date, timezone, 0), startOfDay(date, timezone, 1), pageable);
        // The response carries the stats, and is made after the transaction. Loading one
        // game's loads a batch (hibernate.default_batch_fetch_size).
        games.forEach(game -> Hibernate.initialize(game.getStats()));
        return games;
    }

    @Override
    public Page<Game> searchGames(League league, int year, int seasonType, int week, String date, String timezone,
                                  String team, int limit) {
        return gameRepository.searchGames(league, year, seasonType, week,
                startOfDay(date, timezone, 0), startOfDay(date, timezone, 1),
                team.toLowerCase(Locale.ROOT), PageRequest.of(0, limit));
    }

    // Null when no date was asked for.
    private static Instant startOfDay(String date, String timezone, int daysLater) {
        return date.isEmpty() || timezone.isEmpty() ? null
                : LocalDate.parse(date).plusDays(daysLater).atStartOfDay(ZoneId.of(timezone)).toInstant();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Game> getCurrentGames(League league, CurrentContext context, String timezone, Pageable pageable) {
        String dateFilter = "date".equals(league.getContextMode()) ? context.getDate() : "";
        return getGames(
                league,
                league.isSupportsYearFilter() ? context.getYear() : 0,
                context.getSeasonType(),
                league.isSupportsWeekFilter() ? context.getWeek() : 0,
                dateFilter,
                timezone,
                pageable
        );
    }

    @Override
    public List<Game> updateGames(League league, int year, boolean shouldFetchStats) {
        if (league.isRetired()) {
            throw new InvalidRequestException("League " + league.getId() + " is retired and no longer updated");
        }
        List<Game> games = espnService.fetchGames(league, year, shouldFetchStats);
        keepCurrentTeams(games);
        saveGames(games);
        return games;
    }

    @Override
    @Transactional(readOnly = true)
    public GameDetailsResponse getGameDetails(int gameId) {
        Game game = gameRepository.findById((long) gameId)
                .orElseThrow(() -> new ResourceNotFoundException("Game not found: " + gameId));

        // Exactly one of the two leader lists can have entries, so season stats never mix
        // with the game's own.
        boolean awaitingPlay = isAwaitingPlay(game);
        List<StatLeaderResponse> seasonLeaders = !awaitingPlay
                ? List.of()
                : seasonLeaderService.findForGame(game).stream()
                .map(leader -> StatLeaderResponse.builder()
                        .name(leader.getKey().getStatName())
                        .displayName(leader.getDisplayName())
                        .value(leader.getStatValue())
                        .displayValue(leader.getDisplayValue())
                        .playerName(leader.getPlayerName())
                        .playerShortName(leader.getPlayerShortName())
                        .teamId(leader.getKey().getTeamId())
                        .build())
                .toList();

        List<StatLeaderResponse> leaders = awaitingPlay || game.getLeaders() == null
                ? List.of()
                : game.getLeaders().values().stream()
                .sorted(Comparator.comparing((GameLeader leader) -> leader.getKey().getStatName(),
                                StatDisplayOrder.LEADER_ORDER)
                        .thenComparing(leader -> leader.getKey().getTeamId(),
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .map(leader -> StatLeaderResponse.builder()
                        .name(leader.getKey().getStatName())
                        .displayName(leader.getDisplayName())
                        .value(leader.getStatValue())
                        .displayValue(leader.getDisplayValue())
                        .playerName(leader.getPlayerName())
                        .playerShortName(leader.getPlayerShortName())
                        .teamId(leader.getKey().getTeamId())
                        .build())
                .toList();

        List<ScoringPlayResponse> scoringPlays = game.getScoringPlays() == null
                ? List.of()
                : game.getScoringPlays().values().stream()
                .sorted(Comparator.comparing(ScoringPlay::getSequence,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(play -> ScoringPlayResponse.builder()
                        .id(play.getKey().getPlayId())
                        .teamId(play.getTeamId())
                        .teamName(play.getTeamAbbreviation())
                        .displayText(play.getDisplayText())
                        .homeScore(play.getHomeScore())
                        .awayScore(play.getAwayScore())
                        .scoringType(play.getScoringType())
                        .period(play.getPeriod())
                        .clock(play.getClock())
                        .build())
                .toList();

        return GameDetailsResponse.builder()
                .gameId(String.valueOf(gameId))
                .leaders(leaders)
                .seasonLeaders(seasonLeaders)
                .scoringPlays(scoringPlays)
                .players(toPlayerStatGroups(game, awaitingPlay))
                .build();
    }

    // Regroups flat GamePlayer rows into one table per team+category, restoring
    // ESPN's lineup order and hoisting the (per-group identical) labels. Before a game starts
    // a table holds the lineup's season stats, which have no team total.
    private List<PlayerStatGroupResponse> toPlayerStatGroups(Game game, boolean awaitingPlay) {
        if (game.getPlayers() == null || game.getPlayers().isEmpty()) {
            return List.of();
        }
        Map<Integer, Map<String, List<GamePlayer>>> grouped = game.getPlayers().values().stream()
                .collect(Collectors.groupingBy(player -> player.getKey().getTeamId(),
                        Collectors.groupingBy(player -> player.getKey().getCategory())));

        List<PlayerStatGroupResponse> result = new ArrayList<>();
        grouped.forEach((teamId, byCategory) -> byCategory.forEach((category, players) -> {
            List<GamePlayer> ordered = players.stream()
                    .sorted(Comparator.comparing(GamePlayer::getDisplayOrder,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
            String totals = awaitingPlay ? null : ordered.get(0).getStatTotals();
            result.add(PlayerStatGroupResponse.builder()
                    .teamId(teamId)
                    .category(category)
                    .labels(splitPipes(ordered.get(0).getStatLabels()))
                    .players(ordered.stream()
                            .map(player -> PlayerStatLineResponse.builder()
                                    .playerId(player.getKey().getPlayerId())
                                    .playerName(player.getPlayerName())
                                    .playerShortName(player.getPlayerShortName())
                                    .position(player.getPosition())
                                    .batOrder(player.getBatOrder())
                                    .starter(player.getStarter())
                                    .stats(splitPipes(player.getStatValues()))
                                    .build())
                            .toList())
                    .totals(totals == null || totals.isEmpty() ? null : splitPipes(totals))
                    .build());
        }));
        // Passing, rushing and receiving first (batting before pitching), then by team id.
        result.sort(Comparator.comparing(PlayerStatGroupResponse::getCategory, StatDisplayOrder.PLAYER_CATEGORY_ORDER)
                .thenComparing(PlayerStatGroupResponse::getTeamId));
        return result;
    }

    private List<String> splitPipes(String joined) {
        return joined == null ? List.of() : List.of(joined.split("\\|", -1));
    }

    // Polls ESPN only for leagues with a live (or due-to-start) game; when
    // nothing is live this is a single DB query and no ESPN calls.
    @Scheduled(fixedRate = 20000)
    public void updateGamesForToday() {
        List<League> leagues;
        try {
            leagues = gameRepository.findLeaguesNeedingUpdate().stream()
                    .map(League::valueOf)
                    .filter(league -> !league.isRetired())
                    .toList();
        } catch (Exception e) {
            logger.error("Could not check for live games: {}", e.getMessage());
            return;
        }
        if (leagues.isEmpty()) {
            return;
        }
        long startTime = System.currentTimeMillis();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd");
        String yesterday = LocalDate.now().minusDays(1).format(formatter);
        String today = LocalDate.now().format(formatter);
        int updatedGameCount = 0;
        // Each league is isolated so one league's ESPN failure (rate limiting,
        // upstream errors, etc.) can't starve the rest of the leagues of updates.
        for (League league : leagues) {
            try {
                List<Game> games = espnService.fetchGames(league, yesterday, today, false);
                updatedGameCount += withGameWriteLock(() -> updateLiveGames(league, games));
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
    private int updateLiveGames(League league, List<Game> games) {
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
                .filter(game -> !isAwaitingPlay(game))
                .forEach(game -> espnService.attachStatsToGame(game, league));
        // A finished game whose summary failed or came back incomplete keeps what's
        // stored; the next run tries again.
        Set<Integer> incomplete = findIncomplete(toUpdate.stream()
                .filter(game -> isFinalWithStats(stored.get(game.getId())))
                .toList());
        List<Game> toSave = toUpdate.stream()
                .filter(game -> !incomplete.contains(game.getId()))
                .toList();
        toSave.stream()
                .filter(GameServiceImpl::isFinal)
                .forEach(game -> {
                    StoredGame existing = stored.get(game.getId());
                    boolean wasFinal = existing != null && existing.gameState() == GameState.FINAL;
                    game.setFinalSince(wasFinal && existing.finalSince() != null
                            ? existing.finalSince() : now);
                });
        keepCurrentTeams(toSave);
        saveGames(toSave);
        return toSave.size();
    }

    // Saving compares each game and its details with the stored ones. Loading those first, in
    // the same transaction, takes a few queries for up to 100 games. Without it, each game
    // takes several and each detail of the first game one.
    private void saveGames(List<Game> games) {
        transactionTemplate.executeWithoutResult(status -> {
            loadDetails(gameRepository.findAllById(games.stream().map(game -> (long) game.getId()).toList()));
            gameRepository.saveAll(games);
        });
    }

    private static void loadDetails(List<Game> stored) {
        stored.forEach(game -> {
            Hibernate.initialize(game.getStats());
            Hibernate.initialize(game.getLeaders());
            Hibernate.initialize(game.getScoringPlays());
            Hibernate.initialize(game.getPlayers());
        });
    }

    private static boolean isFinal(Game game) {
        return game.getGameState() == GameState.FINAL;
    }

    private static boolean isAwaitingPlay(Game game) {
        return game.getGameState() != null && game.getGameState().isAwaitingPlay();
    }

    private static boolean isFinalWithStats(StoredGame game) {
        return game != null && game.gameState() == GameState.FINAL && game.hasStats();
    }

    // Ids of the fetched games that would delete stored details if they were saved. In a
    // transaction, because the stored details load lazily.
    private Set<Integer> findIncomplete(List<Game> fetched) {
        if (fetched.isEmpty()) {
            return Set.of();
        }
        Set<Integer> incomplete = transactionTemplate.execute(status -> {
            Map<Integer, Game> stored = gameRepository.findAllById(
                            fetched.stream().map(game -> (long) game.getId()).toList()).stream()
                    .collect(Collectors.toMap(Game::getId, game -> game));
            return fetched.stream()
                    .filter(game -> stored.containsKey(game.getId())
                            && losesDetails(stored.get(game.getId()), game))
                    .map(Game::getId)
                    .collect(Collectors.toSet());
        });
        return incomplete == null ? Set.of() : incomplete;
    }

    private static boolean isEmpty(Map<?, ?> children) {
        return children == null || children.isEmpty();
    }

    private <T> T withGameWriteLock(Supplier<T> work) {
        gameWriteLock.lock();
        try {
            return work.get();
        } finally {
            gameWriteLock.unlock();
        }
    }

    // Runs once, on the scheduler's threads, so the app is ready without waiting for it.
    @Scheduled(initialDelay = 0)
    public void refreshSchedulesOnStartup() {
        refreshSchedules(startupRefreshDays);
    }

    // The coming weeks every day, the rest of the season once a week.
    @Scheduled(cron = "0 0 4 * * *", zone = "America/New_York")
    public void refreshSchedulesDaily() {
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
                schedules.put(league, games);
                // A game missing from a day that failed to fetch isn't stale.
                boolean canPrune = fetched.failedDays().isEmpty();
                int[] counts = withGameWriteLock(() -> new int[]{
                        saveScheduleGames(games),
                        canPrune ? pruneStaleScheduledGames(league, games, start, end) : 0});
                int saved = counts[0];
                int pruned = counts[1];
                if (!canPrune) {
                    logger.warn("Skipping pruning for {}: {} days failed to fetch",
                            league, fetched.failedDays().size());
                }
                logger.info("Refreshed schedule for {}: saved {} of {} games, pruned {} stale",
                        league, saved, games.size(), pruned);
            } catch (Exception e) {
                logger.error("Schedule refresh failed for {}: {}", league, e.getMessage());
            }
        }
        try {
            repairUnfinishedGames();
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
        try {
            League.active().stream().filter(League::hasRankings).forEach(this::fillMissingRankings);
        } catch (Exception e) {
            logger.error("Filling in rankings failed: {}", e.getMessage());
        }
        try {
            confirmFinalGames();
        } catch (Exception e) {
            logger.error("Checking finished games failed: {}", e.getMessage());
        }
        // After the check above, which saves the totals of the games it re-reads.
        try {
            fillMissingStatTotals();
        } catch (Exception e) {
            logger.error("Filling in team totals failed: {}", e.getMessage());
        }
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

    // A game the live job stopped polling before ESPN marked it completed
    // (e.g. a status it didn't treat as live) would otherwise stay stuck
    // mid-game forever: the schedule refresh never overwrites started games.
    // Re-fetch each one from its scoreboard day (ESPN keys those by Eastern
    // date) and save it with its summary. Games from the last 24h are left to
    // the live job; older than a year are left alone.
    private void repairUnfinishedGames() {
        Instant now = Instant.now();
        List<Game> stuck = gameRepository.findUnfinishedStartedGames(
                now.minus(UNFINISHED_REPAIR_LOOKBACK), now.minus(LIVE_JOB_WINDOW));
        if (stuck.isEmpty()) {
            return;
        }
        logger.info("Re-fetching {} started but unfinished games: {}",
                stuck.size(), stuck.stream().map(Game::getId).toList());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd");
        Map<League, Map<LocalDate, Set<Integer>>> byLeagueAndDay = stuck.stream()
                .filter(game -> game.getLeague() != null && !game.getLeague().isRetired())
                .collect(Collectors.groupingBy(Game::getLeague,
                        Collectors.groupingBy(game -> game.getIsoDate().atZone(ESPN_SCOREBOARD_ZONE).toLocalDate(),
                                Collectors.mapping(Game::getId, Collectors.toSet()))));
        int repaired = 0;
        for (Map.Entry<League, Map<LocalDate, Set<Integer>>> leagueEntry : byLeagueAndDay.entrySet()) {
            League league = leagueEntry.getKey();
            for (Map.Entry<LocalDate, Set<Integer>> dayEntry : leagueEntry.getValue().entrySet()) {
                String day = dayEntry.getKey().format(formatter);
                try {
                    List<Game> refetched = espnService.fetchGames(league, day, day, false).stream()
                            .filter(game -> dayEntry.getValue().contains(game.getId()))
                            .toList();
                    withGameWriteLock(() -> updateLiveGames(league, refetched));
                    repaired += (int) refetched.stream().filter(GameServiceImpl::isFinal).count();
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
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd");
        int filled = 0;
        int failuresInARow = 0;
        for (LocalDate date : idsByDay.keySet().stream().limit(RANKING_FILL_MAX_DAYS).toList()) {
            if (failuresInARow >= RANKING_FILL_MAX_FAILURES) {
                logger.warn("Stopped filling in rankings after {} failed days in a row", failuresInARow);
                break;
            }
            String day = date.format(formatter);
            try {
                Set<Integer> missing = idsByDay.get(date);
                List<Game> fetched = espnService.fetchGames(league, day, day, false);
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
                        now.minus(FINAL_CONFIRM_DELAY), now.minus(FINAL_SETTLE_WINDOW)).stream()
                .filter(game -> game.league() != null && !game.league().isRetired())
                .toList();
        if (unconfirmed.isEmpty()) {
            return;
        }
        logger.info("Checking the results of {} finished games", unconfirmed.size());
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd");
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
                String day = dayEntry.getKey().format(formatter);
                try {
                    List<Game> refetched = espnService.fetchGames(league, day, day, false).stream()
                            .filter(game -> dayEntry.getValue().contains(game.getId()))
                            .filter(GameServiceImpl::isFinal)
                            .toList();
                    List<Game> complete = new ArrayList<>();
                    for (Game game : refetched) {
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
                        confirmed += withGameWriteLock(() -> saveConfirmedGames(complete, corrected));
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
                            games.stream().map(game -> (long) game.getId()).toList()).stream()
                    .collect(Collectors.toMap(Game::getId, game -> game));
            loadDetails(List.copyOf(stored.values()));
            List<Game> toSave = games.stream()
                    .filter(game -> stored.containsKey(game.getId())
                            && !losesDetails(stored.get(game.getId()), game))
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
            keepCurrentTeams(toSave, clock.instant());
            gameRepository.saveAll(toSave);
            return toSave.size();
        });
        corrected.addAll(changed);
        return saved == null ? 0 : saved;
    }

    // Saving a game deletes any stored child row it doesn't carry, so a summary that lacks a
    // whole kind of detail the stored game has must not replace it.
    private static boolean losesDetails(Game existing, Game fetched) {
        return (isEmpty(fetched.getStats()) && !isEmpty(existing.getStats()))
                || (isEmpty(fetched.getLeaders()) && !isEmpty(existing.getLeaders()))
                || (isEmpty(fetched.getScoringPlays()) && !isEmpty(existing.getScoringPlays()))
                || (isEmpty(fetched.getPlayers()) && !isEmpty(existing.getPlayers()));
    }

    private static boolean hasDifferentResult(Game existing, Game fetched) {
        return existing.getWinner() != fetched.getWinner()
                || !Objects.equals(existing.getHomeScore(), fetched.getHomeScore())
                || !Objects.equals(existing.getAwayScore(), fetched.getAwayScore())
                || !Objects.equals(existing.getHomeRecordAtTimeOfGame(), fetched.getHomeRecordAtTimeOfGame())
                || !Objects.equals(existing.getAwayRecordAtTimeOfGame(), fetched.getAwayRecordAtTimeOfGame());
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
        keepCurrentTeams(toSave);
        saveGames(toSave);
        return toSave.size();
    }

    // A team has one shared teams row, and saving a game cascades the Team the
    // mapper built from that game over it (record, home/road record, score,
    // name, logo). So that row keeps the team's current values, every game in
    // the batch is pointed at one Team per team: the one from the batch's newest
    // game. If that game started over a day ago (a backfill of an old season or
    // a repair of an old game) and the team has a newer stored game, scheduled
    // ones included, the stored row is kept as is. Live and upcoming games carry
    // the current record, so they always write. Per-game score and record live
    // on Game.
    void keepCurrentTeams(List<Game> games) {
        keepCurrentTeams(games, Instant.now().minus(LIVE_JOB_WINDOW));
    }

    // Games that started at or after "recent" always write their teams' rows.
    private void keepCurrentTeams(List<Game> games, Instant recent) {
        Map<TeamKey, Game> newestGame = new HashMap<>();
        Comparator<Game> byStart = Comparator.comparing(Game::getIsoDate,
                Comparator.nullsFirst(Comparator.naturalOrder()));
        for (Game game : games) {
            for (Team team : new Team[]{game.getHomeTeam(), game.getAwayTeam()}) {
                if (team != null && team.getTeamKey() != null) {
                    newestGame.merge(team.getTeamKey(), game,
                            (current, candidate) -> byStart.compare(candidate, current) >= 0 ? candidate : current);
                }
            }
        }
        if (newestGame.isEmpty()) {
            return;
        }

        Set<TeamKey> older = newestGame.entrySet().stream()
                .filter(entry -> entry.getValue().getIsoDate() == null
                        || entry.getValue().getIsoDate().isBefore(recent))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
        Map<TeamKey, Instant> latestStoredStart = older.isEmpty() ? Map.of() : latestGameTimes(older);
        Set<TeamKey> keepStored = new HashSet<>();
        older.forEach(key -> {
            Instant stored = latestStoredStart.get(key);
            Instant start = newestGame.get(key).getIsoDate();
            if (stored != null && (start == null || start.isBefore(stored))) {
                keepStored.add(key);
            }
        });
        Map<TeamKey, Team> storedTeams = keepStored.isEmpty() ? Map.of()
                : teamRepository.findAllById(keepStored).stream()
                .collect(Collectors.toMap(Team::getTeamKey, team -> team));

        Map<TeamKey, Team> current = new HashMap<>();
        newestGame.forEach((key, game) -> current.put(key,
                storedTeams.getOrDefault(key, teamOf(game, key))));
        for (Game game : games) {
            if (game.getHomeTeam() != null && game.getHomeTeam().getTeamKey() != null) {
                game.setHomeTeam(current.get(game.getHomeTeam().getTeamKey()));
            }
            if (game.getAwayTeam() != null && game.getAwayTeam().getTeamKey() != null) {
                game.setAwayTeam(current.get(game.getAwayTeam().getTeamKey()));
            }
        }
    }

    private static Team teamOf(Game game, TeamKey key) {
        return game.getHomeTeam() != null && key.equals(game.getHomeTeam().getTeamKey())
                ? game.getHomeTeam() : game.getAwayTeam();
    }

    private Map<TeamKey, Instant> latestGameTimes(Set<TeamKey> keys) {
        Map<TeamKey, Instant> latest = new HashMap<>();
        Map<League, List<Integer>> idsByLeague = keys.stream()
                .filter(key -> key.getLeague() != null)
                .collect(Collectors.groupingBy(TeamKey::getLeague,
                        Collectors.mapping(TeamKey::getTeamId, Collectors.toList())));
        idsByLeague.forEach((league, ids) -> {
            List<Object[]> rows = new ArrayList<>(gameRepository.findLatestHomeGameTimes(league, ids));
            rows.addAll(gameRepository.findLatestAwayGameTimes(league, ids));
            for (Object[] row : rows) {
                if (row[0] instanceof Number teamId && row[1] instanceof Instant start) {
                    latest.merge(new TeamKey(teamId.intValue(), league), start,
                            (a, b) -> a.isAfter(b) ? a : b);
                }
            }
        });
        return latest;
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
        return deleteGames(staleIds);
    }

    // The window starts a day after the first fetched date: ESPN's scoreboard
    // days aren't UTC days, so a game near that edge may not have been fetched.
    private static Instant windowStart(LocalDate start) {
        return start.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private static Instant windowEnd(LocalDate end) {
        return end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    // Children first, all in one transaction, so a failure leaves nothing half-deleted.
    private int deleteGames(List<Integer> ids) {
        Integer deleted = transactionTemplate.execute(status -> {
            gameRepository.deleteStatsByGameIds(ids);
            gameRepository.deleteLeadersByGameIds(ids);
            gameRepository.deleteScoringPlaysByGameIds(ids);
            gameRepository.deletePlayersByGameIds(ids);
            return gameRepository.deleteGamesByIds(ids);
        });
        return deleted == null ? 0 : deleted;
    }
}
