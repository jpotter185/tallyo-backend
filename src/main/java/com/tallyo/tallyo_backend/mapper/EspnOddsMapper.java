package com.tallyo.tallyo_backend.mapper;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.Map;

import static com.tallyo.tallyo_backend.mapper.EspnJson.intOrNull;
import static com.tallyo.tallyo_backend.mapper.EspnJson.textOrNull;

/** Reads the odds of the games being played from ESPN's score strip, the bar of scores on top of its pages. */
@Component
public class EspnOddsMapper {

    /** What ESPN sends while no bets are taken, for example after a score. */
    public static final String OFF = "OFF";
    private static final String IN_PROGRESS = "in";

    /**
     * As ESPN words them, like "-6.5" and "+273". Each is {@link #OFF} while no bets are taken on it, and null when
     * ESPN doesn't have it.
     *
     * @param pregameLine   the last line before the game, like "CIN -11.5"
     * @param drawMoneyLine in soccer, where a draw is a bet of its own
     */
    public record LiveOdds(String pregameLine, String homeSpread, String awaySpread,
                           String homeMoneyLine, String awayMoneyLine, String drawMoneyLine,
                           String overUnder) {
    }

    /** The odds of each game being played, by game id. */
    public Map<Integer, LiveOdds> toLiveOdds(JsonNode scoreStrip) {
        Map<Integer, LiveOdds> result = new HashMap<>();
        for (JsonNode event : scoreStrip.path("sports").path(0).path("leagues").path(0).path("events")) {
            Integer id = intOrNull(event.path("id"));
            JsonNode odds = event.path("odds");
            if (id != null && odds.isObject() && IN_PROGRESS.equals(textOrNull(event.path("status")))) {
                JsonNode spread = odds.path("pointSpread");
                JsonNode moneyLine = odds.path("moneyline");
                String over = current(odds.path("total").path("over"), "line");
                result.put(id, new LiveOdds(textOrNull(odds.path("details")),
                        current(spread.path("home"), "line"), current(spread.path("away"), "line"),
                        current(moneyLine.path("home"), "odds"), current(moneyLine.path("away"), "odds"),
                        current(moneyLine.path("draw"), "odds"),
                        // Like "o52.5".
                        over != null && over.startsWith("o") ? over.substring(1) : over));
            }
        }
        return result;
    }

    // "open" and "close" are from before the game. A line can stay listed after its odds are off.
    private static String current(JsonNode market, String field) {
        JsonNode current = market.path("current");
        return OFF.equals(textOrNull(current.path("odds"))) ? OFF : textOrNull(current.path(field));
    }
}
