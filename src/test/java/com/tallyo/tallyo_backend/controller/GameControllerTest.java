package com.tallyo.tallyo_backend.controller;

import com.tallyo.tallyo_backend.config.LeagueConverter;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.GlobalExceptionHandler;
import com.tallyo.tallyo_backend.mapper.GameResponseMapper;
import com.tallyo.tallyo_backend.service.CalendarService;
import com.tallyo.tallyo_backend.service.GameService;
import com.tallyo.tallyo_backend.service.PlayByPlayService;
import com.tallyo.tallyo_backend.service.ScheduleRefreshService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.format.support.FormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClientException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GameControllerTest {

    private final GameService gameService = mock(GameService.class);
    private final PlayByPlayService playByPlayService = mock(PlayByPlayService.class);
    private final FormattingConversionService conversion = new DefaultFormattingConversionService();
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new GameController(gameService, mock(ScheduleRefreshService.class),
                    mock(CalendarService.class), playByPlayService, new GameResponseMapper()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setConversionService(conversion)
            .build();

    @BeforeEach
    void addLeagueConverter() {
        conversion.addConverter(new LeagueConverter());
    }

    @Test
    void leagueIsReadInAnyCase() throws Exception {
        when(gameService.getGames(any(), anyInt(), anyInt(), anyInt(), anyString(), anyString(), any()))
                .thenReturn(Page.empty());

        for (String league : new String[]{"cfb", "CFB", " Cfb "}) {
            mvc.perform(get("/api/v1/games").param("league", league)).andExpect(status().isOk());
        }

        verify(gameService, times(3)).getGames(eq(League.CFB), anyInt(), anyInt(), anyInt(), anyString(),
                anyString(), any());
    }

    @Test
    void unknownLeagueIsABadRequest() throws Exception {
        for (String league : new String[]{"xfl", "nfl,nhl"}) {
            mvc.perform(get("/api/v1/games").param("league", league))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                    .andExpect(jsonPath("$.message").value("Invalid league"));
        }
        for (String query : new String[]{"", "?league=", "?league= "}) {
            mvc.perform(get("/api/v1/games" + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("league is required"));
        }
        verifyNoInteractions(gameService);
    }

    @Test
    void playsThatCannotBeReadAreAnUpstreamError() throws Exception {
        when(playByPlayService.getPlays(7)).thenThrow(new RestClientException("timeout"));

        mvc.perform(get("/api/v1/games/7/plays"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("UPSTREAM_SERVICE_UNAVAILABLE"));
    }

    @Test
    void pageSizeIsCappedAndAnOldSortByIsIgnored() throws Exception {
        when(gameService.getGames(any(), anyInt(), anyInt(), anyInt(), anyString(), anyString(), any()))
                .thenReturn(Page.empty());

        mvc.perform(get("/api/v1/games?league=nfl&size=100000&page=2&sortBy=nope")).andExpect(status().isOk());

        verify(gameService).getGames(League.NFL, 0, 0, 0, "", "America/New_York", PageRequest.of(2, 300));
    }

    @Test
    void impossiblePagesAreBadRequests() throws Exception {
        for (String query : new String[]{"size=0", "size=-5", "page=-1"}) {
            for (String path : new String[]{"/api/v1/games", "/api/v1/games/current"}) {
                mvc.perform(get(path + "?league=nfl&" + query))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
            }
        }
        verifyNoInteractions(gameService);
    }
}
