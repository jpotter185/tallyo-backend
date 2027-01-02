package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.dto.PlayerStatGroupResponse;
import com.tallyo.tallyo_backend.dto.PlayerStatLineResponse;
import com.tallyo.tallyo_backend.dto.ScoringPlayResponse;
import com.tallyo.tallyo_backend.dto.StatLeaderResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.ScoringPlay;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeader;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** A game's stat leaders, scoring plays and player tables, in display order. */
@Component
public class GameDetailsMapper {

    /** @param teamLeaders both teams' season leaders, shown until the game starts */
    public GameDetailsResponse toResponse(Game game, List<TeamSeasonLeader> teamLeaders) {
        // Exactly one of the two leader lists can have entries, so season stats never mix
        // with the game's own.
        boolean awaitingPlay = game.isAwaitingPlay();
        List<StatLeaderResponse> seasonLeaders = !awaitingPlay
                ? List.of()
                : teamLeaders.stream()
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
                                StatDisplayOrder.leaderOrder(game.getLeague()))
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

        // In the other leagues the game itself has these.
        boolean onDemand = game.getLeague() != null && game.getLeague().loadsDetailsOnDemand();
        return GameDetailsResponse.builder()
                .gameId(String.valueOf(game.getId()))
                .leaders(leaders)
                .seasonLeaders(seasonLeaders)
                .scoringPlays(scoringPlays)
                .players(toPlayerStatGroups(game, awaitingPlay))
                .stats(onDemand && !awaitingPlay ? GameResponseMapper.toStatResponse(game) : null)
                .homeWinPercentage(onDemand ? game.getHomeWinPercentage() : null)
                .awayWinPercentage(onDemand ? game.getAwayWinPercentage() : null)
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
}
