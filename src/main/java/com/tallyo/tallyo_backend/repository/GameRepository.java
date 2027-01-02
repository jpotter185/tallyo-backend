package com.tallyo.tallyo_backend.repository;

import com.tallyo.tallyo_backend.dto.CurrentWeek;
import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.dto.UnconfirmedFinal;
import com.tallyo.tallyo_backend.dto.UnreadRanking;
import com.tallyo.tallyo_backend.dto.UnreadStatTotals;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

@Repository
public interface GameRepository extends JpaRepository<Game, Integer> {
    // The filters of getGames and searchGames. A 0 or null leaves that filter out.
    String MATCHES_FILTERS = "g.league = :league " +
            "AND (:year = 0 OR g.year = :year) " +
            "AND (:seasonType = 0 OR g.seasonType = :seasonType) " +
            "AND (:week = 0 OR g.week = :week) " +
            "AND (CAST(:startDate AS timestamp) IS NULL OR g.isoDate >= :startDate) " +
            "AND (CAST(:endDate AS timestamp) IS NULL OR g.isoDate < :endDate) ";

    @Query("SELECT g.id FROM Game g WHERE g.league = :league " +
            "AND g.gameState IN (SCHEDULED, POSTPONED) " +
            "AND g.isoDate BETWEEN :windowStart AND :windowEnd")
    List<Integer> findGameIdsAwaitingPlay(@Param("league") League league,
                                          @Param("windowStart") Instant windowStart,
                                          @Param("windowEnd") Instant windowEnd);

    // Stale scheduled games that ESPN no longer lists for the fetched window
    // (ESPN replaces placeholder events with new ids, leaving duplicates).
    // Restricted to scheduled games so finished games are never touched.
    @Query("SELECT g.id FROM Game g WHERE g.league = :league " +
            "AND g.gameState = SCHEDULED " +
            "AND g.isoDate BETWEEN :windowStart AND :windowEnd " +
            "AND g.id NOT IN :fetchedIds")
    List<Integer> findStaleScheduledGameIds(@Param("league") League league,
                                            @Param("windowStart") Instant windowStart,
                                            @Param("windowEnd") Instant windowEnd,
                                            @Param("fetchedIds") Collection<Integer> fetchedIds);

    // Bulk JPQL deletes bypass JPA cascades, so a game's child rows have to be
    // deleted before the game itself or the games FK constraints reject it.
    // Callers run these in one transaction (see GameWriter.deleteGames).
    @Modifying
    @Transactional
    @Query("DELETE FROM GameStat s WHERE s.key.gameId IN :ids")
    int deleteStatsByGameIds(@Param("ids") Collection<Integer> ids);

    @Modifying
    @Transactional
    @Query("DELETE FROM GameLeader l WHERE l.key.gameId IN :ids")
    int deleteLeadersByGameIds(@Param("ids") Collection<Integer> ids);

    @Modifying
    @Transactional
    @Query("DELETE FROM ScoringPlay p WHERE p.key.gameId IN :ids")
    int deleteScoringPlaysByGameIds(@Param("ids") Collection<Integer> ids);

    @Modifying
    @Transactional
    @Query("DELETE FROM GamePlayer p WHERE p.key.gameId IN :ids")
    int deletePlayersByGameIds(@Param("ids") Collection<Integer> ids);

    @Modifying
    @Transactional
    @Query("DELETE FROM Game g WHERE g.id IN :ids")
    int deleteGamesByIds(@Param("ids") Collection<Integer> ids);

    @Query("SELECT g FROM Game g WHERE " + MATCHES_FILTERS +
            // Live, then awaiting play (and called off), then final. A held-up game that
            // moved to a later day isn't live yet.
            "ORDER BY CASE " +
            "  WHEN g.gameState = FINAL THEN 3 " +
            "  WHEN g.gameState = LIVE AND g.isoDate <= CURRENT_TIMESTAMP THEN 1 " +
            "  ELSE 2 " +
            "END, g.isoDate, g.id")
    Page<Game> getGames(@Param("league") League league,
                        @Param("year") int year,
                        @Param("seasonType") int seasonType,
                        @Param("week") int week,
                        @Param("startDate") Instant startDate,
                        @Param("endDate") Instant endDate,
                        Pageable pageable);

    // In kickoff order. "team" is lower case: a whole abbreviation, or part of a name.
    @Query("SELECT g FROM Game g LEFT JOIN g.homeTeam home LEFT JOIN g.awayTeam away WHERE " + MATCHES_FILTERS +
            "AND (:team = '' " +
            "  OR LOWER(home.abbreviation) = :team OR LOCATE(:team, LOWER(home.name)) > 0 " +
            "  OR LOWER(away.abbreviation) = :team OR LOCATE(:team, LOWER(away.name)) > 0) " +
            "ORDER BY g.isoDate, g.id")
    Page<Game> searchGames(@Param("league") League league,
                           @Param("year") int year,
                           @Param("seasonType") int seasonType,
                           @Param("week") int week,
                           @Param("startDate") Instant startDate,
                           @Param("endDate") Instant endDate,
                           @Param("team") String team,
                           Pageable pageable);

    @Query("SELECT new com.tallyo.tallyo_backend.dto.StoredGame(g.id, g.gameState, g.finalGame, g.finalSince, " +
            "g.spreadText, CASE WHEN EXISTS (SELECT s.statValue FROM GameStat s WHERE s.key.gameId = g.id) THEN true ELSE false END) " +
            "FROM Game g WHERE g.id IN :ids")
    List<StoredGame> findStoredGames(@Param("ids") Collection<Integer> ids);

    // The live game, else the next one, else the last one played. A game still marked live a
    // day after it started is stuck (see findUnfinishedStartedGames) and doesn't count.
    @Query(value = """
                SELECT
                    g.year,
                    g.season_type,
                    g.week
                FROM games g
                WHERE g.league = :league
                  AND (
                      (g.game_state = 'LIVE' AND g.iso_date BETWEEN :liveSince AND :now)
                      OR g.iso_date >= :now
                      OR g.game_state = 'FINAL'
                  )
                ORDER BY
                    CASE
                        WHEN g.game_state = 'LIVE' AND g.iso_date BETWEEN :liveSince AND :now THEN 0
                        WHEN g.iso_date >= :now THEN 1
                        ELSE 2
                    END,
                    CASE WHEN g.iso_date >= :now THEN g.iso_date END ASC,
                    CASE WHEN g.iso_date < :now THEN g.iso_date END DESC,
                    g.id DESC
                LIMIT 1
            """, nativeQuery = true)
    CurrentWeek findCurrentWeek(@Param("league") String league,
                                @Param("now") Instant now,
                                @Param("liveSince") Instant liveSince);

    // Games the live-update jobs should poll: a game has started
    // and isn't final yet, or its start time has passed but it's still marked
    // scheduled, or it went final in the last 15 minutes (ESPN can post the winner,
    // records and last stats after that; keep the interval equal to
    // LiveGameService.FINAL_SETTLE_WINDOW). Pauses count as live, so they keep being
    // polled until the game finishes. A game without a state was saved by an older app
    // version; being polled gives it one. The scheduled
    // window is short so a postponed/moved game ESPN never flips to live can't
    // keep polling going all night; the daily schedule refresh picks it up.
    String NEEDS_UPDATE = "((" +
            "  (game_state = 'LIVE' OR game_state IS NULL) " +
            "  AND iso_date <= NOW() AND iso_date >= NOW() - INTERVAL '24 hours'" +
            ") OR (" +
            "  game_state = 'SCHEDULED' " +
            "  AND iso_date <= NOW() AND iso_date >= NOW() - INTERVAL '4 hours'" +
            ") OR (" +
            "  game_state = 'FINAL' " +
            "  AND final_since >= NOW() - INTERVAL '15 minutes' " +
            "  AND iso_date <= NOW() AND iso_date >= NOW() - INTERVAL '24 hours'" +
            "))";

    // Enum names of the leagues with such a game.
    @Query(value = "SELECT DISTINCT league FROM games WHERE " + NEEDS_UPDATE, nativeQuery = true)
    List<String> findLeaguesNeedingUpdate();

    // When a league's games of that kind started.
    @Query(value = "SELECT DISTINCT iso_date FROM games WHERE league = :league AND " + NEEDS_UPDATE,
            nativeQuery = true)
    List<Instant> findStartsNeedingUpdate(@Param("league") String league);

    // Games that started in [after, before) but are still stored as live:
    // the live job stopped polling before ESPN marked them completed. The
    // daily refresh re-fetches these.
    @Query("SELECT g FROM Game g WHERE (g.gameState = LIVE OR g.gameState IS NULL) " +
            "AND g.isoDate >= :after AND g.isoDate < :before")
    List<Game> findUnfinishedStartedGames(@Param("after") Instant after,
                                          @Param("before") Instant before);

    // Finished games that started in [after, before) and haven't been re-read from
    // ESPN since they ended. Ones the live job is still refreshing are left out.
    @Query("SELECT new com.tallyo.tallyo_backend.dto.UnconfirmedFinal(g.id, g.league, g.isoDate) " +
            "FROM Game g WHERE g.gameState = FINAL " +
            "AND (g.finalConfirmed IS NULL OR g.finalConfirmed = false) " +
            "AND (g.finalSince IS NULL OR g.finalSince < :settledBefore) " +
            "AND g.isoDate >= :after AND g.isoDate < :before")
    List<UnconfirmedFinal> findUnconfirmedFinals(@Param("after") Instant after,
                                                 @Param("before") Instant before,
                                                 @Param("settledBefore") Instant settledBefore);

    // Games that started before "before" and were saved before rankings were read,
    // newest first.
    @Query("SELECT new com.tallyo.tallyo_backend.dto.UnreadRanking(g.id, g.isoDate) " +
            "FROM Game g WHERE g.league = :league " +
            "AND (g.homeRank IS NULL OR g.awayRank IS NULL) " +
            "AND g.isoDate < :before " +
            "ORDER BY g.isoDate DESC")
    List<UnreadRanking> findGamesWithoutRankings(@Param("league") League league,
                                                 @Param("before") Instant before);

    @Modifying
    @Transactional
    @Query("UPDATE Game g SET g.homeRank = :homeRank, g.awayRank = :awayRank WHERE g.id = :id")
    int updateRankings(@Param("id") int id,
                       @Param("homeRank") Integer homeRank,
                       @Param("awayRank") Integer awayRank);

    // Finished games with a player table whose team total was never read, newest first.
    @Query("SELECT new com.tallyo.tallyo_backend.dto.UnreadStatTotals(g.id, g.league) " +
            "FROM Game g WHERE g.gameState = FINAL " +
            "AND EXISTS (SELECT p.key.playerId FROM GamePlayer p WHERE p.key.gameId = g.id " +
            "AND p.displayOrder = 0 AND p.statTotals IS NULL) " +
            "ORDER BY g.isoDate DESC")
    List<UnreadStatTotals> findFinalsWithoutStatTotals();

    // Only where the stored columns are the ones the totals were read with, so a total
    // never lands under the wrong label, and never over one the live job saved meanwhile.
    @Modifying
    @Transactional
    @Query("UPDATE GamePlayer p SET p.statTotals = :totals " +
            "WHERE p.key.gameId = :gameId AND p.key.teamId = :teamId AND p.key.category = :category " +
            "AND p.displayOrder = 0 AND p.statLabels = :labels AND p.statTotals IS NULL")
    int updateStatTotals(@Param("gameId") int gameId,
                         @Param("teamId") Integer teamId,
                         @Param("category") String category,
                         @Param("labels") String labels,
                         @Param("totals") String totals);

    // Marks the tables of a game that ESPN gave no usable total for, so they aren't asked
    // for again.
    @Modifying
    @Transactional
    @Query("UPDATE GamePlayer p SET p.statTotals = '' " +
            "WHERE p.key.gameId = :gameId AND p.displayOrder = 0 AND p.statTotals IS NULL")
    int markStatTotalsRead(@Param("gameId") int gameId);

    @Query(value = "SELECT DISTINCT iso_date " +
            "FROM games " +
            "WHERE league = :league",
            nativeQuery = true)
    List<Instant> getGameDates(@Param("league") String league);

    // Start time of each team's newest stored game (scheduled ones included), as
    // [teamId, Instant] rows, one query per side. Used to keep an older game
    // (a backfill or repair) from overwriting a team's current name and logo.
    @Query("SELECT g.homeTeam.teamKey.teamId, MAX(g.isoDate) FROM Game g " +
            "WHERE g.league = :league " +
            "AND g.homeTeam.teamKey.teamId IN :teamIds " +
            "GROUP BY g.homeTeam.teamKey.teamId")
    List<Object[]> findLatestHomeGameTimes(@Param("league") League league,
                                           @Param("teamIds") Collection<Integer> teamIds);

    @Query("SELECT g.awayTeam.teamKey.teamId, MAX(g.isoDate) FROM Game g " +
            "WHERE g.league = :league " +
            "AND g.awayTeam.teamKey.teamId IN :teamIds " +
            "GROUP BY g.awayTeam.teamKey.teamId")
    List<Object[]> findLatestAwayGameTimes(@Param("league") League league,
                                           @Param("teamIds") Collection<Integer> teamIds);
}
