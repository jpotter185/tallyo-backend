package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.mapper.GameDetailsMapper;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GameServiceImplTest {

    private final GameRepository gameRepository = mock(GameRepository.class);
    private final GameServiceImpl service = new GameServiceImpl(gameRepository, mock(SeasonLeaderService.class),
            new GameDetailsMapper(), mock(OpenedGameService.class), mock(TransactionTemplate.class));

    @Test
    void searchPassesTheDayInTheCallersZoneAndTheTeamInLowerCase() {
        service.searchGames(League.NHL, 0, 0, 0, "2026-12-26", "America/New_York", "RedWings", 50);

        verify(gameRepository).searchGames(League.NHL, 0, 0, 0, Instant.parse("2026-12-26T05:00:00Z"),
                Instant.parse("2026-12-27T05:00:00Z"), "redwings", PageRequest.of(0, 50));
    }
}
