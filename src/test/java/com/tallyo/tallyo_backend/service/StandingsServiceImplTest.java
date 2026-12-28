package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.config.EspnStandingsProperties;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.EspnStandingsMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StandingsServiceImplTest {

    private static final String FIRST = "https://espn.test/first";
    private static final String SECOND = "https://espn.test/second";

    private final JsonMapper json = JsonMapper.builder().build();
    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final StandingsServiceImpl standingsService;

    StandingsServiceImplTest() {
        EspnStandingsProperties properties = new EspnStandingsProperties();
        properties.setUrls(Map.of("nfl", List.of(FIRST, SECOND)));
        standingsService = new StandingsServiceImpl(restTemplate, properties, new EspnStandingsMapper());
    }

    // The site asks every minute, and an empty list would replace the standings it shows.
    @Test
    void standingsMissingFromEveryUrlAreAnErrorNotAnEmptyList() {
        when(restTemplate.getForObject(FIRST, JsonNode.class)).thenReturn(json.createObjectNode());
        when(restTemplate.getForObject(SECOND, JsonNode.class)).thenReturn(json.createObjectNode());

        assertThatThrownBy(() -> standingsService.getStandings(League.NFL))
                .isInstanceOf(RestClientException.class);
    }

    @Test
    void nextUrlIsUsedWhenOneHasNoStandings() throws IOException {
        when(restTemplate.getForObject(FIRST, JsonNode.class)).thenReturn(json.createObjectNode());
        when(restTemplate.getForObject(SECOND, JsonNode.class)).thenReturn(
                json.readTree(new ClassPathResource("espn/nfl-standings.json").getInputStream()));

        assertThat(standingsService.getStandings(League.NFL)).isNotEmpty();
    }
}
