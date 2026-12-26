package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnApiProperties;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnGameMapper;
import com.tallyo.tallyo_backend.model.espn.scoreboard.EspnScoreboardResponse;
import com.tallyo.tallyo_backend.model.espn.scoreboard.Event;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EspnServiceTest {

    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final EspnService espnService;

    EspnServiceTest() {
        EspnApiProperties properties = new EspnApiProperties();
        properties.setBaseUrl("https://espn.test");
        properties.getScoreboard().setLimit(1000);
        espnService = new EspnService(restTemplate, properties);
        espnService.espnGameMapper = mock(EspnGameMapper.class);
    }

    @Test
    void failedDayIsSkippedAndReportedWithoutDroppingTheOtherDays() {
        Event first = mock(Event.class);
        Event third = mock(Event.class);
        Game firstGame = Game.builder().id(1).build();
        Game thirdGame = Game.builder().id(3).build();
        when(espnService.espnGameMapper.toGame(first, League.NFL)).thenReturn(firstGame);
        when(espnService.espnGameMapper.toGame(third, League.NFL)).thenReturn(thirdGame);
        when(restTemplate.getForObject(endsWith("dates=20261231"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of(first)).build());
        when(restTemplate.getForObject(endsWith("dates=20270101"), eq(EspnScoreboardResponse.class)))
                .thenThrow(new ResourceAccessException("timeout"));
        when(restTemplate.getForObject(endsWith("dates=20270102"), eq(EspnScoreboardResponse.class)))
                .thenReturn(EspnScoreboardResponse.builder().events(List.of(third)).build());

        EspnService.RangeFetchResult result = espnService.fetchScheduleForRange(League.NFL,
                LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 2));

        assertThat(result.games()).containsExactly(firstGame, thirdGame);
        assertThat(result.failedDays()).containsExactly(LocalDate.of(2027, 1, 1));
    }
}
