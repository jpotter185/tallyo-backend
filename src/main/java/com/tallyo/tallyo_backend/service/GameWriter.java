package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.repository.GameRepository;
import com.tallyo.tallyo_backend.repository.TeamRepository;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Saves and deletes games without losing what is stored with them: stats, plays, players and teams. */
@Component
public class GameWriter {

    private final GameRepository gameRepository;
    private final TeamRepository teamRepository;
    private final TransactionTemplate transactionTemplate;
    // The live jobs and the schedule refresh run on different threads and both save games: a
    // schedule-only save racing a live save could overwrite a just-started game with its bare
    // scheduled copy (orphan-deleting its stats). Only the read-check-save steps are locked,
    // not the ESPN schedule fetches, so a long schedule refresh doesn't stall live updates.
    // One lock per league, since leagues share no rows: a big save of one never holds up another.
    private final Map<League, ReentrantLock> locks = Arrays.stream(League.values())
            .collect(Collectors.toUnmodifiableMap(league -> league, league -> new ReentrantLock()));

    public GameWriter(GameRepository gameRepository, TeamRepository teamRepository,
                      TransactionTemplate transactionTemplate) {
        this.gameRepository = gameRepository;
        this.teamRepository = teamRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /** @param league the league of every game that the work saves */
    <T> T withLock(League league, Supplier<T> work) {
        ReentrantLock lock = locks.get(league);
        lock.lock();
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    // Saving compares each game and its details with the stored ones. Loading those first, in
    // the same transaction, takes a few queries for up to 100 games. Without it, each game
    // takes several and each detail of the first game one.
    void saveGames(List<Game> games) {
        transactionTemplate.executeWithoutResult(status -> {
            loadDetails(gameRepository.findAllById(games.stream().map(Game::getId).toList()));
            gameRepository.saveAll(games);
        });
    }

    static void loadDetails(List<Game> stored) {
        stored.forEach(game -> {
            Hibernate.initialize(game.getStats());
            Hibernate.initialize(game.getLeaders());
            Hibernate.initialize(game.getScoringPlays());
            Hibernate.initialize(game.getPlayers());
        });
    }

    // Ids of the fetched games that would delete stored details if they were saved. In a
    // transaction, because the stored details load lazily.
    Set<Integer> findIncomplete(List<Game> fetched) {
        if (fetched.isEmpty()) {
            return Set.of();
        }
        Set<Integer> incomplete = transactionTemplate.execute(status -> {
            Map<Integer, Game> stored = gameRepository.findAllById(
                            fetched.stream().map(Game::getId).toList()).stream()
                    .collect(Collectors.toMap(Game::getId, game -> game));
            return fetched.stream()
                    .filter(game -> stored.containsKey(game.getId())
                            && losesDetails(stored.get(game.getId()), game))
                    .map(Game::getId)
                    .collect(Collectors.toSet());
        });
        return incomplete == null ? Set.of() : incomplete;
    }

    // Saving a game deletes any stored child row it doesn't carry, so a summary that lacks a
    // whole kind of detail the stored game has must not replace it.
    static boolean losesDetails(Game existing, Game fetched) {
        return (isEmpty(fetched.getStats()) && !isEmpty(existing.getStats()))
                || (isEmpty(fetched.getLeaders()) && !isEmpty(existing.getLeaders()))
                || (isEmpty(fetched.getScoringPlays()) && !isEmpty(existing.getScoringPlays()))
                || (isEmpty(fetched.getPlayers()) && !isEmpty(existing.getPlayers()));
    }

    private static boolean isEmpty(Map<?, ?> children) {
        return children == null || children.isEmpty();
    }

    // A team has one shared teams row, and saving a game cascades the Team the
    // mapper built from that game over it (name, logo, colors). So that row
    // keeps the team's current values, every game in the batch is pointed at one
    // Team per team: the one from the batch's newest game. If that game started
    // over a day ago (a backfill of an old season or a repair of an old game)
    // and the team has a newer stored game, scheduled ones included, the stored
    // row is kept as is. Live and upcoming games carry the current values, so
    // they always write. Per-game score, record and ranking live on Game.
    void keepCurrentTeams(List<Game> games) {
        keepCurrentTeams(games, Instant.now().minus(LiveGameService.LIVE_WINDOW));
    }

    // Games that started at or after "recent" always write their teams' rows.
    void keepCurrentTeams(List<Game> games, Instant recent) {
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

    // Children first, all in one transaction, so a failure leaves nothing half-deleted.
    int deleteGames(List<Integer> ids) {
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
