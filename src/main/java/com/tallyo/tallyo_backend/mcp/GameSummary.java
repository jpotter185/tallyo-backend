package com.tallyo.tallyo_backend.mcp;

import com.tallyo.tallyo_backend.entity.Game;

/**
 * A game trimmed to what's useful in a chat: the full {@link com.tallyo.tallyo_backend.dto.GameResponse}
 * carries logos, colors and live play-by-play fields that would flood a model's context.
 *
 * @param id     ESPN game id; pass to get_game_details
 * @param status ESPN status, e.g. STATUS_SCHEDULED, STATUS_IN_PROGRESS, STATUS_FINAL
 * @param clock  short period/clock text, e.g. "Final", "Q3 4:12"
 * @param spread betting line from before the game, e.g. "BUF -6.5" (absent once the game is over)
 * @param winner winning team's abbreviation when final
 */
public record GameSummary(
        String id,
        String league,
        String start,
        String status,
        String clock,
        String venue,
        Team away,
        Team home,
        String winner,
        String spread
) {
    /** @param record the team's record going into this game */
    public record Team(String abbreviation, String name, String score, String record) {
    }

    static GameSummary from(Game g) {
        return new GameSummary(
                String.valueOf(g.getId()),
                g.getLeague() == null ? null : g.getLeague().getId(),
                g.getIsoDate() == null ? null : g.getIsoDate().toString(),
                g.getGameStatus(),
                g.getShortPeriod(),
                g.getStadiumName(),
                team(g.getAwayTeam(), g.getAwayScore(), g.getAwayRecordAtTimeOfGame()),
                team(g.getHomeTeam(), g.getHomeScore(), g.getHomeRecordAtTimeOfGame()),
                winnerAbbreviation(g),
                g.getSpreadText()
        );
    }

    private static Team team(com.tallyo.tallyo_backend.entity.Team t, String score, String record) {
        return t == null ? null : new Team(t.getAbbreviation(), t.getName(), score, record);
    }

    /** Game.winner holds the winning team's id, or 0; report its abbreviation instead. */
    private static String winnerAbbreviation(Game g) {
        if (g.getWinner() == 0) {
            return null;
        }
        for (var t : new com.tallyo.tallyo_backend.entity.Team[]{g.getHomeTeam(), g.getAwayTeam()}) {
            if (t != null && t.getTeamKey() != null && t.getTeamKey().getTeamId() == g.getWinner()) {
                return t.getAbbreviation();
            }
        }
        return String.valueOf(g.getWinner());
    }
}
