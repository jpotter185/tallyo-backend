package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.CurrentContext;
import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.enums.Sport.ContextMode;
import com.tallyo.tallyo_backend.exception.ResourceNotFoundException;
import com.tallyo.tallyo_backend.mapper.GameDetailsMapper;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

@Service
public class GameServiceImpl implements GameService {

    private final GameRepository gameRepository;
    private final SeasonLeaderService seasonLeaderService;
    private final GameDetailsMapper gameDetailsMapper;

    public GameServiceImpl(GameRepository gameRepository, SeasonLeaderService seasonLeaderService,
                           GameDetailsMapper gameDetailsMapper) {
        this.gameRepository = gameRepository;
        this.seasonLeaderService = seasonLeaderService;
        this.gameDetailsMapper = gameDetailsMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Game> getGames(League league, int year, int seasonType, int week, String date, String timezone, Pageable pageable) {
        Page<Game> games = gameRepository.getGames(league, year, seasonType, week,
                startOfDay(date, timezone, 0), startOfDay(date, timezone, 1), pageable);
        // The response carries the stats, and is made after the transaction. Loading one
        // game's loads a batch (hibernate.default_batch_fetch_size).
        games.forEach(game -> Hibernate.initialize(game.getStats()));
        return games;
    }

    @Override
    public Page<Game> searchGames(League league, int year, int seasonType, int week, String date, String timezone,
                                  String team, int limit) {
        return gameRepository.searchGames(league, year, seasonType, week,
                startOfDay(date, timezone, 0), startOfDay(date, timezone, 1),
                team.toLowerCase(Locale.ROOT), PageRequest.of(0, limit));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Game> getCurrentGames(League league, CurrentContext context, String timezone, Pageable pageable) {
        boolean bySeason = league.getSport().getContextMode() == ContextMode.SEASON;
        return getGames(
                league,
                bySeason ? context.getYear() : 0,
                context.getSeasonType(),
                bySeason ? context.getWeek() : 0,
                bySeason ? "" : context.getDate(),
                timezone,
                pageable
        );
    }

    @Override
    @Transactional(readOnly = true)
    public GameDetailsResponse getGameDetails(int gameId) {
        Game game = gameRepository.findById((long) gameId)
                .orElseThrow(() -> new ResourceNotFoundException("Game not found: " + gameId));
        return gameDetailsMapper.toResponse(game,
                game.isAwaitingPlay() ? seasonLeaderService.findForGame(game) : List.of());
    }

    // Null when no date was asked for.
    private static Instant startOfDay(String date, String timezone, int daysLater) {
        return date.isEmpty() || timezone.isEmpty() ? null
                : LocalDate.parse(date).plusDays(daysLater).atStartOfDay(ZoneId.of(timezone)).toInstant();
    }
}
