package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnApiProperties;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnOddsMapper;
import com.tallyo.tallyo_backend.mapper.EspnOddsMapper.LiveOdds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * Reads the betting odds of games being played, in one request per league. They come from ESPN's score strip, which is
 * a few seconds old at most. The scoreboard drops a game's odds when it starts, the summary only has the ones from
 * before the game, and ESPN's core API has live ones but caches them for 15 minutes.
 */
@Service
public class LiveOddsService {

    private static final Logger logger = LoggerFactory.getLogger(LiveOddsService.class);
    // All of college football's Division I. Without it, ESPN lists only the games of ranked teams.
    private static final String DIVISION_I = "&groups=90";

    private final RestTemplate restTemplate;
    private final EspnApiProperties espnApiProperties;
    private final EspnOddsMapper espnOddsMapper;

    public LiveOddsService(@Qualifier("liveOddsRestTemplate") RestTemplate restTemplate,
                           EspnApiProperties espnApiProperties, EspnOddsMapper espnOddsMapper) {
        this.restTemplate = restTemplate;
        this.espnApiProperties = espnApiProperties;
        this.espnOddsMapper = espnOddsMapper;
    }

    /**
     * Sets the odds of the games being played. Never throws, so the scores are saved without them. A game goes without
     * odds until the next run then, rather than with old ones.
     */
    public void attachOdds(List<Game> games, League league, LocalDate start, LocalDate end) {
        List<Game> live = games.stream().filter(Game::isLive).toList();
        if (live.isEmpty()) {
            return;
        }
        try {
            JsonNode scoreStrip = restTemplate.getForObject(url(league, start, end), JsonNode.class);
            if (scoreStrip == null) {
                throw new IllegalStateException("Empty answer");
            }
            Map<Integer, LiveOdds> odds = espnOddsMapper.toLiveOdds(scoreStrip);
            live.stream().filter(game -> odds.containsKey(game.getId()))
                    .forEach(game -> setOdds(game, odds.get(game.getId())));
        } catch (Exception e) {
            logger.warn("Could not fetch live odds for {}: {}", league, e.getMessage());
        }
    }

    private String url(League league, LocalDate start, LocalDate end) {
        return String.format("%s?sport=%s&league=%s&limit=%d&dates=%s-%s%s", espnApiProperties.getScoreStripUrl(),
                league.getSport().getValue(), league.getValue(), espnApiProperties.getScoreboard().getLimit(),
                start.format(DateTimeFormatter.BASIC_ISO_DATE), end.format(DateTimeFormatter.BASIC_ISO_DATE),
                league.hasRankings() ? DIVISION_I : "");
    }

    private static void setOdds(Game game, LiveOdds odds) {
        if (odds.pregameLine() != null) {
            game.setSpreadText(odds.pregameLine());
        }
        game.setLiveHomeSpread(odds.homeSpread());
        game.setLiveAwaySpread(odds.awaySpread());
        game.setLiveHomeMoneyLine(odds.homeMoneyLine());
        game.setLiveAwayMoneyLine(odds.awayMoneyLine());
        game.setLiveDrawMoneyLine(odds.drawMoneyLine());
        game.setLiveOverUnder(odds.overUnder());
    }
}
