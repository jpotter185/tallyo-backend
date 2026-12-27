package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.dto.*;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.Team;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class GameResponseMapper {

    public GameResponse toResponse(Game game) {
        if (game == null) {
            return null;
        }
        return GameResponse.builder()
                .id(String.valueOf(game.getId()))
                .league(game.getLeague() != null ? game.getLeague().name().toLowerCase() : null)
                .homeTeam(toTeamResponse(game.getHomeTeam(), game.getHomeScore(), game.getHomeRecordAtTimeOfGame(),
                        game.getHomeRank()))
                .awayTeam(toTeamResponse(game.getAwayTeam(), game.getAwayScore(), game.getAwayRecordAtTimeOfGame(),
                        game.getAwayRank()))
                .stadiumName(game.getStadiumName())
                .location(game.getLocation())
                .isoDate(game.getIsoDate() != null ? game.getIsoDate().toString() : null)
                .date(game.getIsoDate() != null ? game.getIsoDate().toString() : null)
                .homeScore(game.getHomeScore())
                .awayScore(game.getAwayScore())
                .period(game.getPeriod())
                .shortPeriod(game.getShortPeriod())
                .channel(game.getChannel())
                .espnLink(game.getEspnLink())
                .lastPlay(game.getLastPlay())
                .currentDownAndDistance(game.getCurrentDownAndDistance())
                .down(game.getDown())
                .ballLocation(game.getBallLocation())
                .possessionTeamId(game.getPossessionTeamId())
                .homeTimeouts(game.getHomeTimeouts())
                .awayTimeouts(game.getAwayTimeouts())
                .balls(game.getBalls())
                .strikes(game.getStrikes())
                .outs(game.getOuts())
                .winner(game.getWinner() == 0 ? null : String.valueOf(game.getWinner()))
                .headline(game.getHeadline())
                .gameOdd(game.getSpreadText() == null ? null : GameOddResponse.builder()
                        .spreadText(game.getSpreadText())
                        .build())
                .gameStatus(game.getGameStatus())
                .stats(toStatResponse(game))
                .homeWinPercentage(game.getHomeWinPercentage())
                .awayWinPercentage(game.getAwayWinPercentage())
                .finalGame(game.getFinalGame())
                .finalValue(game.getFinalGame())
                .homeRecordAtTimeOfGame(game.getHomeRecordAtTimeOfGame())
                .awayRecordAtTimeOfGame(game.getAwayRecordAtTimeOfGame())
                .build();
    }

    // The Team row is shared by every game the team plays, so its score, record
    // and ranking can't be from each one. Take them from the game.
    private TeamResponse toTeamResponse(Team team, String score, String record, Integer rank) {
        if (team == null) {
            return null;
        }

        TeamKeyResponse keyResponse = team.getTeamKey() == null ? null : TeamKeyResponse.builder()
                .teamId(team.getTeamKey().getTeamId())
                .league(team.getTeamKey().getLeague() != null ? team.getTeamKey().getLeague().name().toLowerCase() : null)
                .build();

        return TeamResponse.builder()
                .teamKey(keyResponse)
                .id(keyResponse != null ? String.valueOf(keyResponse.getTeamId()) : null)
                .name(team.getName())
                .abbreviation(team.getAbbreviation())
                .logo(team.getLogo())
                .primaryColor(team.getPrimaryColor())
                .alternateColor(team.getAlternateColor())
                .location(team.getLocation())
                .record(record)
                .seed(team.getSeed())
                .ranking(isTop25(rank) ? String.valueOf(rank) : null)
                .wins(team.getWins())
                .losses(team.getLosses())
                .ties(team.getTies())
                .conference(team.getConference())
                .division(team.getDivision())
                .homeRecord(team.getHomeRecord())
                .roadRecord(team.getRoadRecord())
                .recordVsConference(team.getRecordVsConference())
                .recordVsDivision(team.getRecordVsDivision())
                .pointsFor(team.getPointsFor())
                .pointsAgainst(team.getPointsAgainst())
                .pointDifferential(team.getPointDifferential())
                .streak(team.getStreak())
                .winPercent(team.getWinPercent())
                .score(score)
                .build();
    }

    private static StatResponse toStatResponse(Game game) {
        if (game.getStats() == null) {
            return null;
        }
        Map<String, String> homeStats = new HashMap<>();
        Map<String, String> awayStats = new HashMap<>();
        game.getStats().forEach((key, stat) -> {
            boolean isHome = key.getTeamId() == game.getHomeTeam().getTeamKey().getTeamId();
            (isHome ? homeStats : awayStats).put(key.getStatType(), stat.getStatValue());
        });
        return new StatResponse(homeStats, awayStats);
    }

    private static boolean isTop25(Integer rank) {
        return rank != null && rank >= 1 && rank <= 25;
    }
}
