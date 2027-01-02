package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnApiProperties;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.enums.Sport;
import com.tallyo.tallyo_backend.mapper.EspnBoxScoreMapper;
import com.tallyo.tallyo_backend.mapper.EspnGameMapper;
import com.tallyo.tallyo_backend.mapper.EspnSummaryDetailsMapper;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import com.tallyo.tallyo_backend.model.espn.scoreboard.EspnScoreboardResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class EspnService {
    private static final Logger logger = LoggerFactory.getLogger(EspnService.class);
    private static final String PREGAME_STATE = "pre";

    private static final DateTimeFormatter SCOREBOARD_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RestTemplate restTemplate;
    private final EspnApiProperties espnApiProperties;
    private final EspnGameMapper espnGameMapper;
    private final EspnBoxScoreMapper espnBoxScoreMapper;
    private final EspnSummaryDetailsMapper espnSummaryDetailsMapper;

    public EspnService(RestTemplate restTemplate, EspnApiProperties espnApiProperties, EspnGameMapper espnGameMapper,
                       EspnBoxScoreMapper espnBoxScoreMapper, EspnSummaryDetailsMapper espnSummaryDetailsMapper) {
        this.restTemplate = restTemplate;
        this.espnApiProperties = espnApiProperties;
        this.espnGameMapper = espnGameMapper;
        this.espnBoxScoreMapper = espnBoxScoreMapper;
        this.espnSummaryDetailsMapper = espnSummaryDetailsMapper;
    }

    /** The games of each day, start and end included. Throws if a day can't be read. */
    public List<Game> fetchGames(League league, LocalDate start, LocalDate end) {
        Map<Integer, Game> gamesById = new LinkedHashMap<>();
        start.datesUntil(end.plusDays(1)).forEach(day ->
                fetchDay(league, day).forEach(game -> gamesById.put(game.getId(), game)));
        return new ArrayList<>(gamesById.values());
    }

    /** Games fetched for each day of a range, plus the days that couldn't be read. */
    public record RangeFetchResult(List<Game> games, List<LocalDate> failedDays) {
    }

    /**
     * Like fetchGames, but a day that can't be read (a transient ESPN error) is skipped instead
     * of throwing away every other day's games. The failed days are returned so callers can
     * avoid acting on their absence.
     */
    public RangeFetchResult fetchScheduleForRange(League league, LocalDate start, LocalDate end) {
        Map<Integer, Game> gamesById = new LinkedHashMap<>();
        List<LocalDate> failedDays = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            try {
                fetchDay(league, day).forEach(game -> gamesById.put(game.getId(), game));
            } catch (Exception e) {
                failedDays.add(day);
            }
        }
        if (!failedDays.isEmpty()) {
            logger.warn("Skipped {} of {} {} scoreboard days that could not be read: {}",
                    failedDays.size(), ChronoUnit.DAYS.between(start, end) + 1, league, failedDays);
        }
        return new RangeFetchResult(new ArrayList<>(gamesById.values()), failedDays);
    }

    /** A whole year of a league, this year for 0, without the days that can't be read. */
    public List<Game> fetchYear(League league, int year, boolean withStats) {
        int resolvedYear = year == 0 ? Year.now().getValue() : year;
        List<Game> games = fetchScheduleForRange(league,
                LocalDate.of(resolvedYear, 1, 1), LocalDate.of(resolvedYear, 12, 31)).games();
        // Details that aren't stored would be deleted again by the next save.
        if (withStats && !league.loadsDetailsOnDemand()) {
            games.forEach(game -> attachStatsToGame(game, league));
        }
        return games;
    }

    // One request a day, because ESPN's scoreboard answers 400 to a "dates=START-END" range,
    // even for one day. A game can be on more than one day's scoreboard.
    private List<Game> fetchDay(League league, LocalDate day) {
        String url = leagueUrl(league) + String.format("/scoreboard?limit=%d%s&dates=%s",
                espnApiProperties.getScoreboard().getLimit(), scoreboardGroup(league), day.format(SCOREBOARD_DATE));
        try {
            EspnScoreboardResponse scoreboard = restTemplate.getForObject(url, EspnScoreboardResponse.class);
            // ESPN lists no games as an empty list. Without one, the day isn't known to be empty.
            if (scoreboard == null || scoreboard.getEvents() == null) {
                throw new IllegalStateException("No list of games in ESPN's answer");
            }
            return scoreboard.getEvents().stream()
                    .map(event -> espnGameMapper.toGame(event, league))
                    .filter(Objects::nonNull)
                    .toList();
        } catch (Exception e) {
            logger.error("Failed to fetch/parse ESPN scoreboard from {}", url, e);
            throw e;
        }
    }

    // Fetches the game's ESPN summary (one request) and attaches its stats,
    // leaders, scoring plays and player lines. Failures are logged, not thrown.
    // Returns the summary, or null if it couldn't be read.
    public EspnBoxscoreResponse attachStatsToGame(Game game, League league) {
        try {
            EspnBoxscoreResponse summary = fetchSummaryForGame(game.getId(), league);
            if (summary == null) {
                return null;
            }
            game.addStats(toGameStats(summary, game.getId()));
            // The summary can lag the scoreboard at the start of a game (or be fetched before
            // it, by a backfill). Its leaders are season leaders then, not this game's.
            game.addLeaders(isPregame(summary) ? List.of() : espnSummaryDetailsMapper.toLeaders(summary, game.getId()));
            game.addScoringPlays(espnSummaryDetailsMapper.toScoringPlays(summary, league, game));
            if (league.supportsPlayerStats()) {
                game.addPlayers(espnSummaryDetailsMapper.toPlayers(summary, game.getId()));
            }
            // Only while it's played: a finished summary still ends on 100% or 0%, and its
            // scoreboard has no last play.
            if (game.isLive()) {
                espnSummaryDetailsMapper.setWinPercentages(summary, game);
                espnSummaryDetailsMapper.setLastPlaySituation(summary, game);
            }
            return summary;
        } catch (Exception e) {
            logger.warn("Could not fetch stats for game {}: {}",
                    game.getId(), e.getMessage());
            return null;
        }
    }

    // Both teams' season leaders, which the summary lists until the game starts (one
    // request). Empty once it has started, when the summary lists the game's own leaders.
    public List<GameLeader> fetchSeasonLeaders(Game game, League league) {
        EspnBoxscoreResponse summary = fetchSummaryForGame(game.getId(), league);
        return summary == null ? List.of() : toSeasonLeaders(summary, game.getId());
    }

    /** Both teams' season leaders. Empty once the game has started. */
    public List<GameLeader> toSeasonLeaders(EspnBoxscoreResponse summary, int gameId) {
        String state = espnSummaryDetailsMapper.toGameState(summary);
        if (state != null && !PREGAME_STATE.equals(state)) {
            return List.of();
        }
        return espnSummaryDetailsMapper.toLeaders(summary, gameId);
    }

    /** Whether the summary is from before the game, so its leaders and stats are the season's. */
    public boolean isPregame(EspnBoxscoreResponse summary) {
        return PREGAME_STATE.equals(espnSummaryDetailsMapper.toGameState(summary));
    }

    // A game's player tables (one request), each with ESPN's team total on its first row.
    // Null when the request failed, empty when the summary has no tables.
    public List<GamePlayer> fetchPlayers(int gameId, League league) {
        EspnBoxscoreResponse summary = fetchSummaryForGame(gameId, league);
        return summary != null ? espnSummaryDetailsMapper.toPlayers(summary, gameId) : null;
    }

    /** A game's ESPN summary (one request), or null if it couldn't be read. */
    public EspnBoxscoreResponse fetchSummaryForGame(int gameId, League league) {
        try {
            return restTemplate.getForObject(leagueUrl(league) + "/summary?event=" + gameId, EspnBoxscoreResponse.class);
        } catch (Exception e) {
            logger.error(e.getMessage());
            return null;
        }
    }

    private List<GameStat> toGameStats(EspnBoxscoreResponse summary, int gameId) {
        if (summary.getBoxscore() == null || summary.getBoxscore().getTeams() == null) {
            return new ArrayList<>();
        }
        return summary.getBoxscore().getTeams().stream()
                .flatMap(team -> espnBoxScoreMapper.toGameStat(team, gameId).stream())
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    // Basketball's scoreboard lists only the games of ranked teams without it. Football's is complete already.
    private static String scoreboardGroup(League league) {
        return league.getSport() == Sport.BASKETBALL && league.getDivisionOneGroup().isPresent()
                ? "&groups=" + league.getDivisionOneGroup().getAsInt() : "";
    }

    private String leagueUrl(League league) {
        return espnApiProperties.getBaseUrl() + "/" + league.getSport().getValue() + "/" + league.getValue();
    }
}
