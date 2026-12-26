package com.tallyo.tallyo_backend.repository;

import com.tallyo.tallyo_backend.entity.TeamSeasonLeader;
import com.tallyo.tallyo_backend.entity.TeamSeasonLeaderKey;
import com.tallyo.tallyo_backend.enums.League;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface TeamSeasonLeaderRepository extends JpaRepository<TeamSeasonLeader, TeamSeasonLeaderKey> {

    @Query("SELECT l FROM TeamSeasonLeader l WHERE l.key.league = :league AND l.key.teamId IN :teamIds")
    List<TeamSeasonLeader> findByTeams(@Param("league") League league, @Param("teamIds") Collection<Integer> teamIds);

    @Modifying
    @Query("DELETE FROM TeamSeasonLeader l WHERE l.key.league = :league AND l.key.teamId = :teamId")
    int deleteByTeam(@Param("league") League league, @Param("teamId") Integer teamId);
}
