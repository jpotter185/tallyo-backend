package com.tallyo.tallyo_backend.service;

import com.tallyo.tallyo_backend.dto.CurrentContext;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.repository.GameRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class CalendarServiceImpl implements CalendarService {

    private final GameRepository gameRepository;
    private static final Logger logger = LoggerFactory.getLogger(CalendarServiceImpl.class);
    // How long after its start a game can still be live, as in GameServiceImpl.
    private static final Duration LIVE_WINDOW = Duration.ofHours(24);

    public CalendarServiceImpl(GameRepository gameRepository) {
        this.gameRepository = gameRepository;
    }


    @Override
    public int getCurrentYear() {
        LocalDate now = LocalDate.now();
        return now.getMonthValue() >= 9 ? now.getYear() : now.getYear() - 1;
    }

    @Override
    @Cacheable(value = "currentContext", key = "#league + ':' + #timezone")
    public CurrentContext getCurrentContext(League league, String timezone) {


        Instant now = Instant.now();
        CurrentContext context = gameRepository.findCurrentContext(league.name(), now, now.minus(LIVE_WINDOW));
        LocalDate today = LocalDate.now(ZoneId.of(timezone));
        String formatted = today.toString();

        CurrentContext retContext = context != null ?
                context :
                new CurrentContext(getCurrentYear(), 2, formatted, 1);
        retContext.setDate(formatted);
        return retContext;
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
