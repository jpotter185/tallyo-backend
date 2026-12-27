package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.CurrentContext;
import com.tallyo.tallyo_backend.dto.CurrentWeek;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class CalendarServiceImpl implements CalendarService {

    private final GameRepository gameRepository;

    public CalendarServiceImpl(GameRepository gameRepository) {
        this.gameRepository = gameRepository;
    }

    @Override
    @Cacheable(value = "currentContext", key = "#league + ':' + #timezone")
    public CurrentContext getCurrentContext(League league, String timezone) {
        Instant now = Instant.now();
        CurrentWeek current = gameRepository.findCurrentWeek(league.name(), now, now.minus(LiveGameService.LIVE_WINDOW));
        if (current == null) {
            current = new CurrentWeek(getCurrentYear(), 2, 1);
        }
        return new CurrentContext(current.year(), current.seasonType(),
                LocalDate.now(ZoneId.of(timezone)).toString(), current.week());
    }

    // The year a season that starts in the fall began.
    private static int getCurrentYear() {
        LocalDate now = LocalDate.now();
        return now.getMonthValue() >= 9 ? now.getYear() : now.getYear() - 1;
    }

    @Override
    public List<String> getGameDates(League league, String timezone) {
        ZoneId userZone = ZoneId.of(timezone);
        List<Instant> gameTimes = gameRepository.getGameDates(league.name());

        return gameTimes.stream()
                .map(instant -> instant.atZone(userZone).toLocalDate())
                .distinct() // Remove duplicates
                .sorted()
                .map(LocalDate::toString)
                .collect(Collectors.toList());
    }
}
