package com.tallyo.tallyo_backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.tallyo.tallyo_backend.dto.StatResponse;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "games")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Game {
    @Id
    private int id;
    @Enumerated(EnumType.STRING)
    private League league;
    @ManyToOne(cascade = CascadeType.ALL)
    @JoinColumns({
            @JoinColumn(name = "home_team_id", referencedColumnName = "teamId"),
            @JoinColumn(name = "home_team_league", referencedColumnName = "league")
    })
    private Team homeTeam;
    private String homeRecordAtTimeOfGame;

    @ManyToOne(cascade = CascadeType.ALL)
    @JoinColumns({
            @JoinColumn(name = "away_team_id", referencedColumnName = "teamId"),
            @JoinColumn(name = "away_team_league", referencedColumnName = "league")
    })
    private Team awayTeam;
    // The betting line as ESPN words it, like "BUF -6.5". Null once ESPN drops it.
    private String spreadText;
    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @MapKey(name = "key")
    @JsonIgnore
    private Map<GameStatKey, GameStat> stats;
    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @MapKey(name = "key")
    @JsonIgnore
    private Map<GameLeaderKey, GameLeader> leaders;
    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @MapKey(name = "key")
    @JsonIgnore
    private Map<ScoringPlayKey, ScoringPlay> scoringPlays;
    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @MapKey(name = "key")
    @JsonIgnore
    private Map<GamePlayerKey, GamePlayer> players;
    private String awayRecordAtTimeOfGame;
    private int week;
    private int seasonType;
    private int year;
    @Column(columnDefinition = "text")
    private String stadiumName;
    @Column(columnDefinition = "text")
    private String location;
    private Instant isoDate;
    private String homeScore;
    private String awayScore;
    private String period;
    private String shortPeriod;
    @Column(columnDefinition = "text")
    private String channel;
    @Column(columnDefinition = "text")
    private String espnLink;
    @Column(columnDefinition = "text")
    private String lastPlay;
    @Column(columnDefinition = "text")
    private String currentDownAndDistance;
    private String down;
    private String ballLocation;
    private String possessionTeamId;
    private Integer homeTimeouts;
    private Integer awayTimeouts;
    private Integer balls;
    private Integer strikes;
    private Integer outs;
    private int winner;
    @Column(columnDefinition = "text")
    private String headline;
    // ESPN's status name, for display. Its names differ by sport, so checks go by gameState.
    private String gameStatus;
    // An app version without this column leaves it null on games it adds and out of date on
    // games it updates.
    @Enumerated(EnumType.STRING)
    private GameState gameState;
    private String homeWinPercentage;
    private String awayWinPercentage;
    private Boolean finalGame;
    // When the live job first saw the game as final. ESPN can mark a game completed before
    // it posts the winner, the last score and the new records, so the live job keeps
    // refreshing the game for a while after this.
    private Instant finalSince;
    // True once the daily refresh has re-read the finished game from ESPN. Null on rows
    // saved before this column existed.
    private Boolean finalConfirmed;
    // Each team's ranking in the week of the game, as ESPN numbers it (99 is unranked). Kept
    // here because the teams row is shared by all of a team's games. Null in leagues without
    // rankings, and on games saved before these columns existed until the daily refresh
    // fills them in.
    private Integer homeRank;
    private Integer awayRank;

    public boolean isFinal() {
        return gameState == GameState.FINAL;
    }

    public boolean isAwaitingPlay() {
        return gameState != null && gameState.isAwaitingPlay();
    }

    public void addStats(List<GameStat> newStats) {
        if (this.stats == null) {
            this.stats = new HashMap<>();
        }
        if (newStats != null) {
            newStats.forEach(stat -> {
                this.stats.put(stat.getKey(), stat);
                stat.setGame(this);
            });
        }
    }

    public void addLeaders(List<GameLeader> newLeaders) {
        if (this.leaders == null) {
            this.leaders = new HashMap<>();
        }
        if (newLeaders != null) {
            newLeaders.forEach(leader -> {
                this.leaders.put(leader.getKey(), leader);
                leader.setGame(this);
            });
        }
    }

    public void addPlayers(List<GamePlayer> newPlayers) {
        if (this.players == null) {
            this.players = new HashMap<>();
        }
        if (newPlayers != null) {
            newPlayers.forEach(player -> {
                this.players.put(player.getKey(), player);
                player.setGame(this);
            });
        }
    }

    public void addScoringPlays(List<ScoringPlay> newPlays) {
        if (this.scoringPlays == null) {
            this.scoringPlays = new HashMap<>();
        }
        if (newPlays != null) {
            newPlays.forEach(play -> {
                this.scoringPlays.put(play.getKey(), play);
                play.setGame(this);
            });
        }
    }

    @JsonProperty("stats")
    public StatResponse getStatsForJson() {
        if (stats == null) return null;
        Map<String, String> homeStats = new HashMap<>();
        Map<String, String> awayStats = new HashMap<>();
        for (Map.Entry<GameStatKey, GameStat> entry : this.getStats().entrySet()) {
            String statName = entry.getKey().getStatType();
            String statValue = entry.getValue().getStatValue();
            if (entry.getKey().getTeamId() == this.getHomeTeam().getTeamKey().getTeamId()) {
                homeStats.put(statName, statValue);
            } else {
                awayStats.put(statName, statValue);
            }
        }
        return new StatResponse(homeStats, awayStats);
    }
}
