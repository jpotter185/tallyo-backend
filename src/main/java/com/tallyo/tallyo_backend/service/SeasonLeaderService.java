package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeader;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeaderKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.StatDisplayOrder;
import com.tallyo.tallyo_backend.repository.TeamSeasonLeaderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Each team's season stat leaders, for games that haven't started.
 *
 * ESPN's summary of a game lists both teams' season leaders until it starts, then the
 * game's own. So one summary per team, that of its next game, covers all of the team's
 * upcoming games. Leagues whose summaries list no leaders (baseball) store nothing.
 */
@Service
public class SeasonLeaderService {

    private static final Logger logger = LoggerFactory.getLogger(SeasonLeaderService.class);
    // Far enough for the gap between the college regular season and the bowls, without
    // polling leagues between seasons.
    static final int LOOKAHEAD_DAYS = 35;

    private final EspnService espnService;
    private final TeamSeasonLeaderRepository repository;
    private final TransactionTemplate transactionTemplate;

    public SeasonLeaderService(EspnService espnService, TeamSeasonLeaderRepository repository,
                               TransactionTemplate transactionTemplate) {
        this.espnService = espnService;
        this.repository = repository;
        this.transactionTemplate = transactionTemplate;
    }

    /** Refreshes the leaders of every team with a game soon. {@code games} is the league's schedule. */
    public void refresh(League league, List<Game> games, Instant now) {
        long start = System.currentTimeMillis();
        Map<Integer, Game> nextGames = new LinkedHashMap<>();
        games.stream()
                .filter(game -> game.getGameState() == GameState.SCHEDULED
                        && game.getIsoDate() != null
                        && game.getIsoDate().isAfter(now)
                        && game.getIsoDate().isBefore(now.plus(Duration.ofDays(LOOKAHEAD_DAYS))))
                .sorted(Comparator.comparing(Game::getIsoDate))
                .forEach(game -> teamIds(game).forEach(teamId -> nextGames.putIfAbsent(teamId, game)));

        List<Game> toFetch = nextGames.values().stream().distinct().toList();
        int refreshed = 0;
        for (Game game : toFetch) {
            try {
                Map<Integer, List<GameLeader>> byTeam = espnService.fetchSeasonLeaders(game, league).stream()
                        .filter(leader -> leader.getPlayerName() != null || leader.getPlayerShortName() != null)
                        .collect(Collectors.groupingBy(leader -> leader.getKey().getTeamId()));
                for (Map.Entry<Integer, List<GameLeader>> team : byTeam.entrySet()) {
                    // A team without leaders in the response keeps the ones it has.
                    if (nextGames.get(team.getKey()) == game) {
                        replaceLeaders(league, team.getKey(), game, team.getValue());
                        refreshed++;
                    }
                }
            } catch (Exception e) {
                logger.warn("Season leader refresh failed for {} game {}: {}", league, game.getId(), e.getMessage());
            }
        }
        if (!toFetch.isEmpty()) {
            logger.info("Refreshed season leaders for {}: {} of {} teams from {} games in {}ms",
                    league, refreshed, nextGames.size(), toFetch.size(), System.currentTimeMillis() - start);
        }
    }

    /** Season leaders of both teams, from the same season and season type as the game, in display order. */
    public List<TeamSeasonLeader> findForGame(Game game) {
        List<Integer> teamIds = teamIds(game).toList();
        if (game.getLeague() == null || teamIds.isEmpty()) {
            return List.of();
        }
        return inDisplayOrder(game.getLeague(), repository.findByTeams(game.getLeague(), teamIds).stream()
                // Rows are tagged with the game they came from, so preseason rows stay off
                // regular-season games, and last season's off this season's.
                .filter(leader -> leader.getYear() == game.getYear()
                        && leader.getSeasonType() == game.getSeasonType()));
    }

    static List<TeamSeasonLeader> inDisplayOrder(League league, Stream<TeamSeasonLeader> leaders) {
        return leaders.sorted(Comparator.comparing((TeamSeasonLeader leader) -> leader.getKey().getStatName(),
                                StatDisplayOrder.leaderOrder(league))
                        .thenComparing(leader -> leader.getKey().getTeamId()))
                .toList();
    }

    /** @param source the game whose summary lists the leader */
    static TeamSeasonLeader toSeasonLeader(League league, Game source, GameLeader leader, Instant updatedAt) {
        return TeamSeasonLeader.builder()
                .key(new TeamSeasonLeaderKey(league, leader.getKey().getTeamId(),
                        leader.getKey().getStatName()))
                .year(source.getYear())
                .seasonType(source.getSeasonType())
                .displayName(leader.getDisplayName())
                .statValue(leader.getStatValue())
                .displayValue(leader.getDisplayValue())
                .playerName(leader.getPlayerName())
                .playerShortName(leader.getPlayerShortName())
                .updatedAt(updatedAt)
                .build();
    }

    private void replaceLeaders(League league, Integer teamId, Game source, List<GameLeader> leaders) {
        Instant updatedAt = Instant.now();
        List<TeamSeasonLeader> rows = leaders.stream()
                .map(leader -> toSeasonLeader(league, source, leader, updatedAt))
                .toList();
        transactionTemplate.executeWithoutResult(status -> {
            repository.deleteByTeam(league, teamId);
            repository.saveAll(rows);
        });
    }

    private static Stream<Integer> teamIds(Game game) {
        return Stream.of(game.getHomeTeam(), game.getAwayTeam())
                .filter(team -> team != null && team.getTeamKey() != null)
                .map(Team::getTeamKey)
                .map(key -> key.getTeamId());
    }
}
