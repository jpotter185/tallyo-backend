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
                .homeScore(game.getHomeScore())
                .awayScore(game.getAwayScore())
                .period(game.getPeriod())
                .shortPeriod(game.getShortPeriod())
                .channel(game.getChannel())
                .espnLink(game.getEspnLink())
                .lastPlay(game.getLastPlay())
                .lastPlaySituation(game.getLastPlaySituation())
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
                .gameOdd(toGameOddResponse(game))
                .gameStatus(game.getGameStatus())
                .stats(toStatResponse(game))
                .homeWinPercentage(game.getHomeWinPercentage())
                .awayWinPercentage(game.getAwayWinPercentage())
                .finalGame(game.getFinalGame())
                .homeRecordAtTimeOfGame(game.getHomeRecordAtTimeOfGame())
                .awayRecordAtTimeOfGame(game.getAwayRecordAtTimeOfGame())
                .build();
    }

    private static GameOddResponse toGameOddResponse(Game game) {
        LiveOddsResponse live = toLiveOddsResponse(game);
        return game.getSpreadText() == null && live == null ? null : GameOddResponse.builder()
                .spreadText(game.getSpreadText())
                .live(live)
                .build();
    }

    private static LiveOddsResponse toLiveOddsResponse(Game game) {
        boolean hasOdds = game.getLiveHomeSpread() != null || game.getLiveHomeMoneyLine() != null
                || game.getLiveOverUnder() != null;
        return !game.isLive() || !hasOdds ? null : LiveOddsResponse.builder()
                .homeSpread(game.getLiveHomeSpread())
                .awaySpread(game.getLiveAwaySpread())
                .homeMoneyLine(game.getLiveHomeMoneyLine())
                .awayMoneyLine(game.getLiveAwayMoneyLine())
                .drawMoneyLine(game.getLiveDrawMoneyLine())
                .overUnder(game.getLiveOverUnder())
                .build();
    }

    // The Team row is shared by every game the team plays, so score, record and
    // ranking are kept on the game.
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
                .name(team.getName())
                .abbreviation(team.getAbbreviation())
                .logo(team.getLogo())
                .primaryColor(team.getPrimaryColor())
                .alternateColor(team.getAlternateColor())
                .location(team.getLocation())
                .record(record)
                .ranking(isTop25(rank) ? String.valueOf(rank) : null)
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
