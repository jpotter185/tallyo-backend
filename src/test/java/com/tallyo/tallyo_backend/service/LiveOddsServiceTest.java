package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnApiProperties;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnOddsMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Reads real ESPN responses, saved in src/test/resources/espn (fetch.py there adds more). */
class LiveOddsServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);

    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final LiveOddsService service;

    LiveOddsServiceTest() {
        EspnApiProperties properties = new EspnApiProperties();
        properties.setScoreStripUrl("https://espn.test/header");
        properties.getScoreboard().setLimit(500);
        service = new LiveOddsService(restTemplate, properties, new EspnOddsMapper());
    }

    @Test
    void liveGameGetsItsOddsAndTheLineFromBeforeIt() {
        espnAnswers("nfl-live-odds");
        Game game = liveGame(401873156);

        attachOdds(League.NFL, game);

        assertThat(game.getLiveHomeSpread()).isEqualTo("-4.5");
        assertThat(game.getLiveAwaySpread()).isEqualTo("+4.5");
        assertThat(game.getLiveHomeMoneyLine()).isEqualTo("-290");
        assertThat(game.getLiveAwayMoneyLine()).isEqualTo("+210");
        assertThat(game.getLiveOverUnder()).isEqualTo("54.5");
        assertThat(game.getLiveDrawMoneyLine()).isNull();
        assertThat(game.getSpreadText()).isEqualTo("CIN -11.5");
    }

    @Test
    void oddsAreOffWhileNoBetsAreTaken() {
        espnAnswers("nhl-odds");
        Game intermission = liveGame(401893040);

        attachOdds(League.NHL, intermission);

        assertThat(List.of(intermission.getLiveHomeSpread(), intermission.getLiveAwaySpread(),
                intermission.getLiveHomeMoneyLine(), intermission.getLiveAwayMoneyLine(),
                intermission.getLiveOverUnder())).containsOnly("OFF");
        assertThat(intermission.getSpreadText()).isEqualTo("WPG -142");
    }

    // ESPN's format for a draw, from the closing odds of an MLS game. None was on to save.
    @Test
    void soccerHasOddsForADraw() {
        when(restTemplate.getForObject(anyString(), any())).thenReturn(JsonMapper.builder().build().readTree("""
                {"sports": [{"leagues": [{"events": [{"id": "7", "status": "in", "odds": {"moneyline": {
                  "home": {"current": {"odds": "+130"}}, "away": {"current": {"odds": "+165"}},
                  "draw": {"current": {"odds": "+270"}}}}}]}]}]}
                """));
        Game game = liveGame(7);

        attachOdds(League.MLS, game);

        assertThat(game.getLiveHomeMoneyLine()).isEqualTo("+130");
        assertThat(game.getLiveDrawMoneyLine()).isEqualTo("+270");
        assertThat(game.getLiveHomeSpread()).isNull();
    }

    // The scoreboard and the odds can disagree for a moment on whether a game is on.
    @Test
    void gameThatEspnDoesNotHaveInProgressGetsNoOdds() {
        espnAnswers("nhl-odds");
        Game finished = liveGame(401891812);
        Game scheduled = liveGame(401893041);
        Game unlisted = liveGame(1);

        attachOdds(League.NHL, finished, scheduled, unlisted);

        assertThat(List.of(finished, scheduled, unlisted)).allSatisfy(LiveOddsServiceTest::hasNoOdds);
    }

    @Test
    void failedRequestLeavesTheGamesWithoutOdds() {
        when(restTemplate.getForObject(anyString(), eq(JsonNode.class)))
                .thenThrow(new ResourceAccessException("timeout"))
                .thenReturn(null)
                .thenReturn(JsonMapper.builder().build().readTree("{\"code\": 404}"));
        Game game = liveGame(401873156);

        for (int answer = 0; answer < 3; answer++) {
            attachOdds(League.NFL, game);
            hasNoOdds(game);
        }
    }

    @Test
    void noRequestWithoutALiveGame() {
        attachOdds(League.NFL, Game.builder().id(1).gameState(GameState.SCHEDULED).build(),
                Game.builder().id(2).gameState(GameState.FINAL).build());

        verifyNoInteractions(restTemplate);
    }

    // ESPN lists no games at all for this group in other leagues.
    @Test
    void onlyCollegeSportsAskForAWholeDivision() {
        attachOdds(League.CFB, liveGame(1));
        attachOdds(League.CBB, liveGame(1));
        attachOdds(League.NHL, liveGame(1));

        verify(restTemplate).getForObject("https://espn.test/header?sport=football&league=college-football"
                + "&limit=500&dates=20261230-20261231&groups=90", JsonNode.class);
        verify(restTemplate).getForObject("https://espn.test/header?sport=basketball&league=mens-college-basketball"
                + "&limit=500&dates=20261230-20261231&groups=50", JsonNode.class);
        verify(restTemplate).getForObject("https://espn.test/header?sport=hockey&league=nhl"
                + "&limit=500&dates=20261230-20261231", JsonNode.class);
    }

    private void attachOdds(League league, Game... games) {
        service.attachOdds(List.of(games), league, TODAY.minusDays(1), TODAY);
    }

    private static Game liveGame(int id) {
        return Game.builder().id(id).gameState(GameState.LIVE).build();
    }

    private static void hasNoOdds(Game game) {
        assertThat(game.getSpreadText()).isNull();
        assertThat(game.getLiveHomeSpread()).isNull();
        assertThat(game.getLiveHomeMoneyLine()).isNull();
        assertThat(game.getLiveOverUnder()).isNull();
    }

    private void espnAnswers(String file) {
        try (InputStream json = getClass().getResourceAsStream("/espn/" + file + ".json")) {
            when(restTemplate.getForObject(anyString(), any()))
                    .thenReturn(JsonMapper.builder().build().readTree(json));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
