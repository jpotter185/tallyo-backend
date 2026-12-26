package com.tallyo.tallyo_backend.controller;

import com.tallyo.tallyo_backend.dto.CurrentContext;
import com.tallyo.tallyo_backend.dto.GameDetailsResponse;
import com.tallyo.tallyo_backend.dto.GameResponse;
import com.tallyo.tallyo_backend.dto.PageResponse;
import com.tallyo.tallyo_backend.dto.UpdateResponse;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.InvalidRequestException;
import com.tallyo.tallyo_backend.mapper.GameResponseMapper;
import com.tallyo.tallyo_backend.service.CalendarService;
import com.tallyo.tallyo_backend.service.GameService;
import com.tallyo.tallyo_backend.service.ScheduleRefreshService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/games")
public class GameController {

    // What the frontend asks for: room for a whole college week.
    static final int MAX_PAGE_SIZE = 300;

    private final GameService gameService;
    private final ScheduleRefreshService scheduleRefreshService;
    private final CalendarService calendarService;
    private final GameResponseMapper gameResponseMapper;

    public GameController(GameService gameService,
                          ScheduleRefreshService scheduleRefreshService,
                          CalendarService calendarService,
                          GameResponseMapper gameResponseMapper) {
        this.gameService = gameService;
        this.scheduleRefreshService = scheduleRefreshService;
        this.calendarService = calendarService;
        this.gameResponseMapper = gameResponseMapper;
    }

    private League getLeagueEnumFromString(String league) {
        try {
            return League.valueOf(league.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Invalid league");
        }
    }

    // A larger size gets the largest page there is, so an unbounded one can't load a whole league.
    private static Pageable pageable(int page, int size) {
        if (page < 0 || size < 1) {
            throw new InvalidRequestException("page must be 0 or more and size 1 or more");
        }
        return PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE));
    }

    @GetMapping("/nhl-dates")
    public List<String> getNhlDate(
            @RequestParam(defaultValue = "America/New_York") String userTimeZone) {
        return calendarService.getGameDates(League.NHL, userTimeZone);
    }

    @GetMapping("/dates")
    public List<String> getLeagueDates(
            @RequestParam String league,
            @RequestParam(defaultValue = "America/New_York") String userTimeZone) {
        League leagueEnum = getLeagueEnumFromString(league);
        return calendarService.getGameDates(leagueEnum, userTimeZone);
    }

    @GetMapping("/context")
    public CurrentContext getCurrentContext(
            @RequestParam String league,
            @RequestParam(defaultValue = "America/New_York") String userTimeZone) {
        League leagueEnum = getLeagueEnumFromString(league);

        return calendarService.getCurrentContext(leagueEnum, userTimeZone);
    }

    @GetMapping
    public PageResponse<GameResponse> getGames(
            @RequestParam String league,
            @RequestParam(defaultValue = "0") Integer year,
            @RequestParam(defaultValue = "0") Integer seasonType,
            @RequestParam(defaultValue = "0") Integer week,
            @RequestParam(defaultValue = "100") Integer size,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "") String date,
            @RequestParam(defaultValue = "America/New_York") String userTimeZone
    ) {
        League leagueEnum = getLeagueEnumFromString(league);
        Pageable pageable = pageable(page, size);
        Page<Game> pages = gameService.getGames(leagueEnum, year, seasonType, week, date, userTimeZone, pageable);
        return new PageResponse<>(pages.map(gameResponseMapper::toResponse));

    }

    @GetMapping("/current")
    public PageResponse<GameResponse> getCurrentWeekGames(
            @RequestParam String league,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer seasonType,
            @RequestParam(required = false) Integer week,
            @RequestParam(defaultValue = "America/New_York") String userTimeZone,
            @RequestParam(defaultValue = "100") Integer size,
            @RequestParam(defaultValue = "0") Integer page
    ) {

        League leagueEnum = getLeagueEnumFromString(league);
        Pageable pageable = pageable(page, size);

        CurrentContext context = calendarService.getCurrentContext(leagueEnum, userTimeZone);
        Page<Game> pages = gameService.getCurrentGames(leagueEnum, context, userTimeZone, pageable);
        return new PageResponse<>(pages.map(gameResponseMapper::toResponse));
    }

    @GetMapping("/{gameId}/details")
    public GameDetailsResponse getGameDetails(@PathVariable int gameId) {
        return gameService.getGameDetails(gameId);
    }

    @PostMapping
    public UpdateResponse updateGames(@RequestParam String league,
                                      @RequestParam(defaultValue = "0") int year,
                                      @RequestParam(defaultValue = "false") boolean shouldFetchStats) {

        long startTime = System.currentTimeMillis();
        League leagueEnum = getLeagueEnumFromString(league);
        List<Game> games = scheduleRefreshService.updateGames(leagueEnum, year, shouldFetchStats);

        long endTime = System.currentTimeMillis();
        long duration = endTime - startTime;
        return new UpdateResponse(games.size(), duration);
    }

}
