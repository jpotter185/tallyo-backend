package com.tallyo.tallyo_backend.mapper;

import com.tallyo.tallyo_backend.dto.PlayByPlayResponse;
import com.tallyo.tallyo_backend.dto.PlayGroupResponse;
import com.tallyo.tallyo_backend.dto.PlayPeriodResponse;
import com.tallyo.tallyo_backend.dto.PlayResponse;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.enums.Sport;
import com.tallyo.tallyo_backend.model.espn.box_score.EspnBoxscoreResponse;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.tallyo.tallyo_backend.mapper.EspnJson.intOrNull;
import static com.tallyo.tallyo_backend.mapper.EspnJson.textOrNull;

/**
 * Turns an ESPN summary into a game's plays by period, in the order they happened. Football has
 * drives. Hockey and basketball have one list of plays, and so does baseball, with every pitch in it. Soccer has
 * a commentary.
 */
@Component
public class EspnPlayByPlayMapper {

    private static final String BASEBALL_PLAY_RESULT = "play-result";
    // College plays start with the time of the snap, like "(11:54) ". The clock field has the
    // time after the play, so together they'd read as a mistake.
    private static final Pattern SNAP_TIME = Pattern.compile("^\\((\\d{1,2}:\\d{2})\\) ");
    private static final String SHOOTOUT = "SO";
    private static final String SUBSTITUTION = "Substitution";

    /** Without periods when ESPN lists no plays for the game. */
    public PlayByPlayResponse toPlayByPlay(EspnBoxscoreResponse summary, League league, int gameId) {
        Periods periods = new Periods(league.getSport());
        switch (league.getSport()) {
            case FOOTBALL -> addDrives(summary, periods);
            case BASEBALL -> addHalfInnings(summary, periods);
            case HOCKEY -> addHockeyPlays(summary, periods);
            case BASKETBALL -> addBasketballPlays(summary, periods);
            case SOCCER -> addCommentary(summary, periods);
        }
        return PlayByPlayResponse.builder()
                .gameId(String.valueOf(gameId))
                .periods(periods.toList())
                .build();
    }

    private static void addDrives(EspnBoxscoreResponse summary, Periods periods) {
        if (summary.getDrives() == null) {
            return;
        }
        // The drive being played is in both lists, so the later copy replaces the first one.
        Map<String, JsonNode> drives = new LinkedHashMap<>();
        for (JsonNode drive : summary.getDrives().path("previous")) {
            drives.put(driveId(drive, drives), drive);
        }
        JsonNode current = summary.getDrives().path("current");
        if (current.isObject()) {
            drives.put(driveId(current, drives), current);
        }
        drives.forEach((id, drive) -> {
            PlayGroupResponse group = toDrive(id, drive);
            // A drive that runs on into the next quarter is listed in both, so each quarter
            // is complete.
            Set<Integer> played = new TreeSet<>();
            group.getPlays().stream().map(PlayResponse::getPeriod).filter(p -> p != null).forEach(played::add);
            if (played.isEmpty() && group.getStartPeriod() != null) {
                played.add(group.getStartPeriod());
            }
            played.forEach(period -> periods.add(period, group));
        });
    }

    private static String driveId(JsonNode drive, Map<String, JsonNode> drives) {
        String id = textOrNull(drive.path("id"));
        return id != null ? id : "drive-" + drives.size();
    }

    private static PlayGroupResponse toDrive(String id, JsonNode drive) {
        List<PlayResponse> plays = new ArrayList<>();
        String startPosition = null;
        String firstSnap = null;
        for (JsonNode play : drive.path("plays")) {
            String text = textOrNull(play.path("text"));
            if (text == null) {
                continue;
            }
            String situation = situationBefore(play);
            if (startPosition == null && situation != null) {
                startPosition = textOrNull(play.path("start").path("possessionText"));
            }
            Matcher snapTime = SNAP_TIME.matcher(text);
            if (plays.isEmpty() && snapTime.find()) {
                firstSnap = snapTime.group(1);
            }
            plays.add(basePlay(play, plays.size())
                    .text(snapTime.replaceFirst(""))
                    .situation(situation)
                    .build());
        }
        JsonNode start = drive.path("start");
        Integer startPeriod = intOrNull(start.path("period").path("number"));
        String startClock = textOrNull(start.path("clock").path("displayValue"));
        if (!plays.isEmpty()) {
            startPeriod = startPeriod != null ? startPeriod : plays.get(0).getPeriod();
            if (startClock == null) {
                startClock = firstSnap != null ? firstSnap : plays.get(0).getClock();
            }
        }
        return PlayGroupResponse.builder()
                .id(id)
                .teamId(textOrNull(drive.path("team").path("id")))
                .teamName(textOrNull(drive.path("team").path("abbreviation")))
                .description(textOrNull(drive.path("description")))
                .result(textOrNull(drive.path("displayResult")))
                .scored(drive.path("isScore").asBoolean(false))
                .startPeriod(startPeriod)
                .startClock(startClock)
                // ESPN's own start of the drive can be a yard line of 0, before or after a kickoff.
                .startPosition(startPosition)
                .plays(plays)
                .build();
    }

    /** The down and where the ball is before a football play. Null for plays without a down. */
    static String situationBefore(JsonNode play) {
        JsonNode start = play.path("start");
        // Kickoffs and the like have down 0 or -1, with a text like " & Goal at CIN 35".
        Integer down = intOrNull(start.path("down"));
        return down != null && down > 0 ? textOrNull(start.path("downDistanceText")) : null;
    }

    // ESPN lists every pitch too. "Play result" entries say how each at-bat ended and what
    // happened on the bases.
    private static void addHalfInnings(EspnBoxscoreResponse summary, Periods periods) {
        Map<String, JsonNode> teams = teamsBySide(summary);
        Map<String, List<JsonNode>> halves = new LinkedHashMap<>();
        for (JsonNode play : list(summary.getPlays())) {
            String half = textOrNull(play.path("period").path("type"));
            Integer inning = intOrNull(play.path("period").path("number"));
            if (BASEBALL_PLAY_RESULT.equals(textOrNull(play.path("type").path("type")))
                    && textOrNull(play.path("text")) != null && half != null && inning != null) {
                halves.computeIfAbsent(half + "-" + inning, key -> new ArrayList<>()).add(play);
            }
        }
        int runsBefore = 0;
        for (var entry : halves.entrySet()) {
            List<JsonNode> results = entry.getValue();
            JsonNode last = results.get(results.size() - 1);
            int runsAfter = runs(last, runsBefore);
            int runs = Math.max(0, runsAfter - runsBefore);
            runsBefore = runsAfter;

            String half = textOrNull(last.path("period").path("type"));
            Integer inning = intOrNull(last.path("period").path("number"));
            JsonNode team = teams.get("Top".equals(half) ? "away" : "home");
            List<PlayResponse> plays = new ArrayList<>();
            int outs = 0;
            for (JsonNode play : results) {
                // ESPN has no outs on some plays between at-bats, like a pickoff after the first out.
                outs = Math.max(outs, intOrZero(play.path("outs")));
                plays.add(basePlay(play, plays.size())
                        .situation(outs == 0 ? "No outs" : outs == 1 ? "1 out" : outs + " outs")
                        .build());
            }
            periods.add(inning, PlayGroupResponse.builder()
                    .id(entry.getKey())
                    .teamId(team == null ? null : textOrNull(team.path("id")))
                    .teamName(team == null ? null : textOrNull(team.path("abbreviation")))
                    .title(half)
                    .description(runs == 0 ? "No runs" : runs == 1 ? "1 run" : runs + " runs")
                    .scored(runs > 0)
                    .startPeriod(inning)
                    .plays(plays)
                    .build());
        }
    }

    private static int runs(JsonNode play, int otherwise) {
        Integer home = intOrNull(play.path("homeScore"));
        Integer away = intOrNull(play.path("awayScore"));
        return home == null || away == null ? otherwise : home + away;
    }

    private static int intOrZero(JsonNode node) {
        Integer value = intOrNull(node);
        return value == null ? 0 : value;
    }

    private static void addHockeyPlays(EspnBoxscoreResponse summary, Periods periods) {
        for (JsonNode play : list(summary.getPlays())) {
            Integer period = intOrNull(play.path("period").path("number"));
            if (period == null || textOrNull(play.path("text")) == null) {
                continue;
            }
            // Tells a shootout from a second overtime, which are both period 5.
            String label = textOrNull(play.path("period").path("displayValue"));
            periods.label(period, label);
            List<PlayResponse> plays = periods.wholePeriod(period);
            var mapped = basePlay(play, plays.size()).teamId(textOrNull(play.path("team").path("id")));
            if (SHOOTOUT.equals(label)) {
                // Every play of a shootout has its final tally here, not the score.
                mapped.homeScore(null).awayScore(null);
            }
            plays.add(mapped.build());
        }
    }

    private static void addBasketballPlays(EspnBoxscoreResponse summary, Periods periods) {
        for (JsonNode play : list(summary.getPlays())) {
            Integer period = intOrNull(play.path("period").path("number"));
            // About one in five plays is a substitution, which would bury the others.
            if (period == null || textOrNull(play.path("text")) == null
                    || SUBSTITUTION.equals(textOrNull(play.path("type").path("text")))) {
                continue;
            }
            List<PlayResponse> plays = periods.wholePeriod(period);
            plays.add(basePlay(play, plays.size()).teamId(textOrNull(play.path("team").path("id"))).build());
        }
    }

    private static void addCommentary(EspnBoxscoreResponse summary, Periods periods) {
        Map<String, String> teamIdsByName = new HashMap<>();
        teamsBySide(summary).values().forEach(team ->
                teamIdsByName.put(textOrNull(team.path("displayName")), textOrNull(team.path("id"))));
        // Only the key events say which plays scored.
        Set<String> goals = new HashSet<>();
        for (JsonNode event : list(summary.getKeyEvents())) {
            if (event.path("scoringPlay").asBoolean(false)) {
                goals.add(textOrNull(event.path("id")));
            }
        }
        int period = 1;
        for (JsonNode entry : list(summary.getCommentary())) {
            String text = textOrNull(entry.path("text"));
            // Each foul comes twice, once as a free kick for the other team. When ESPN is
            // missing the player's name, what's left starts with the team's, in brackets.
            if (text == null || text.startsWith("(") || text.contains("wins a free kick")) {
                continue;
            }
            JsonNode play = entry.path("play");
            // Lines like "9 minutes of added time" have no play, so they go by the one before.
            Integer ownPeriod = intOrNull(play.path("period").path("number"));
            period = ownPeriod != null ? ownPeriod : period;
            List<PlayResponse> plays = periods.wholePeriod(period);
            String id = textOrNull(play.path("id"));
            String sequence = textOrNull(entry.path("sequence"));
            plays.add(PlayResponse.builder()
                    // Not the play's id, which two lines can share.
                    .id(sequence != null ? sequence : "play-" + plays.size())
                    .teamId(teamIdsByName.get(textOrNull(play.path("team").path("displayName"))))
                    .text(text)
                    .period(period)
                    .clock(textOrNull(entry.path("time").path("displayValue")))
                    .scoringPlay(id != null && goals.contains(id))
                    .build());
        }
    }

    private static PlayResponse.PlayResponseBuilder basePlay(JsonNode play, int index) {
        String id = textOrNull(play.path("id"));
        return PlayResponse.builder()
                .id(id != null ? id : "play-" + index)
                .text(textOrNull(play.path("text")))
                .period(intOrNull(play.path("period").path("number")))
                .clock(textOrNull(play.path("clock").path("displayValue")))
                .scoringPlay(play.path("scoringPlay").asBoolean(false))
                .homeScore(intOrNull(play.path("homeScore")))
                .awayScore(intOrNull(play.path("awayScore")));
    }

    /** The teams in the summary's header, as "home" and "away". */
    private static Map<String, JsonNode> teamsBySide(EspnBoxscoreResponse summary) {
        Map<String, JsonNode> teams = new HashMap<>();
        if (summary.getHeader() != null) {
            for (JsonNode side : summary.getHeader().path("competitions").path(0).path("competitors")) {
                teams.put(textOrNull(side.path("homeAway")), side.path("team"));
            }
        }
        return teams;
    }

    private static Iterable<JsonNode> list(JsonNode node) {
        return node != null && node.isArray() ? node : List.of();
    }

    /** Gathers the groups of each period, first period first. */
    private static class Periods {
        private final Sport sport;
        private final Map<Integer, List<PlayGroupResponse>> groups = new TreeMap<>();
        private final Map<Integer, String> labels = new HashMap<>();

        Periods(Sport sport) {
            this.sport = sport;
        }

        void add(int period, PlayGroupResponse group) {
            groups.computeIfAbsent(period, number -> new ArrayList<>()).add(group);
        }

        /** The plays of the period's only group, to add to. */
        List<PlayResponse> wholePeriod(int period) {
            if (!groups.containsKey(period)) {
                add(period, PlayGroupResponse.builder().id("period-" + period).plays(new ArrayList<>()).build());
            }
            return groups.get(period).get(0).getPlays();
        }

        void label(int period, String label) {
            if (label != null) {
                labels.put(period, label);
            }
        }

        List<PlayPeriodResponse> toList() {
            return groups.entrySet().stream()
                    .map(period -> PlayPeriodResponse.builder()
                            .number(period.getKey())
                            .label(labels.getOrDefault(period.getKey(), defaultLabel(period.getKey())))
                            .groups(period.getValue())
                            .build())
                    .toList();
        }

        private String defaultLabel(int period) {
            return switch (sport) {
                case BASEBALL -> String.valueOf(period);
                case FOOTBALL -> withOvertime(period, 4);
                case HOCKEY -> withOvertime(period, 3);
                // College basketball's halves.
                case BASKETBALL -> withOvertime(period, 2);
                case SOCCER -> period <= 2 ? ordinal(period) : period <= 4 ? "ET " + (period - 2) : "Pens";
            };
        }

        private static String withOvertime(int period, int regulation) {
            int overtime = period - regulation;
            return overtime <= 0 ? ordinal(period) : overtime == 1 ? "OT" : overtime + "OT";
        }

        private static String ordinal(int period) {
            return switch (period) {
                case 1 -> "1st";
                case 2 -> "2nd";
                case 3 -> "3rd";
                default -> period + "th";
            };
        }
    }
}
