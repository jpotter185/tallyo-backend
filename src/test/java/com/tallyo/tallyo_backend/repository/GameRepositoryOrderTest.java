package com.tallyo.tallyo_backend.repository;

import com.tallyo.tallyo_backend.dto.UnconfirmedFinal;
import com.tallyo.tallyo_backend.dto.StoredGame;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.entity.GameStatKey;
import com.tallyo.tallyo_backend.entity.Team;
import com.tallyo.tallyo_backend.entity.TeamKey;
import com.tallyo.tallyo_backend.enums.GameState;
import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.service.EspnService;
import com.tallyo.tallyo_backend.service.GameWriter;
import com.tallyo.tallyo_backend.service.LiveGameService;
import com.tallyo.tallyo_backend.service.LiveOddsService;
import com.tallyo.tallyo_backend.service.PlayByPlayService;
import jakarta.persistence.EntityManager;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Runs getGames' ORDER BY and the scheduled jobs' queries against a real Postgres, in its own schema (tables dropped afterwards; each test
 * rolls back). Skipped when no Postgres at localhost:5432 accepts user "tallyo" (CI verify runs and
 * cloud sessions have one), so `./mvnw test` still needs no database.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=" + GameRepositoryOrderTest.URL,
        "spring.datasource.username=" + GameRepositoryOrderTest.USER,
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "spring.jpa.properties.hibernate.default_schema=game_order_test",
        "spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIf("postgresAvailable")
class GameRepositoryOrderTest {

    static final String URL = "jdbc:postgresql://localhost:5432/postgres?currentSchema=game_order_test&connectTimeout=2";
    static final String USER = "tallyo";

    static boolean postgresAvailable() {
        try (Connection ignored = DriverManager.getConnection(URL, USER, "")) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Autowired
    private GameRepository gameRepository;
    @Autowired
    private EntityManager entityManager;

    private static Game game(int id, String status, boolean finalGame, Instant start) {
        Game g = new Game();
        g.setId(id);
        g.setLeague(League.MLS);
        g.setGameStatus(status);
        g.setGameState(GameState.from(finalGame ? "post" : "STATUS_SCHEDULED".equals(status) ? "pre" : "in",
                status, finalGame));
        g.setFinalGame(finalGame);
        g.setIsoDate(start);
        return g;
    }

    @Test
    void soccerGamesSortLiveThenScheduledThenFinal() {
        Instant now = Instant.now();
        gameRepository.saveAll(List.of(
                game(1, "STATUS_FULL_TIME", true, now.minus(Duration.ofHours(5))),
                game(2, "STATUS_SCHEDULED", false, now.plus(Duration.ofHours(2))),
                game(3, "STATUS_SECOND_HALF", false, now.minus(Duration.ofHours(1))),
                game(4, "STATUS_FINAL_PEN", true, now.minus(Duration.ofHours(6))),
                game(5, "STATUS_FIRST_HALF", false, now.minus(Duration.ofMinutes(20))),
                game(6, "STATUS_POSTPONED", false, now.minus(Duration.ofHours(3))),
                game(7, "STATUS_DELAYED", false, now.plus(Duration.ofHours(3)))
        ));

        List<Integer> ids = gameRepository.getGames(League.MLS, 0, 0, 0, null, null, PageRequest.of(0, 10))
                .map(Game::getId).getContent();

        assertThat(ids).containsExactly(3, 5, 6, 2, 7, 4, 1);
    }

    // Listing 40 games used to take two queries per game and one per team.
    @Test
    void listingGamesTakesTheSameFewQueriesHoweverManyThereAre() {
        Instant now = Instant.now();
        for (int id = 1; id <= 40; id++) {
            Game game = between(game(id, "STATUS_FULL_TIME", true, now.minus(Duration.ofDays(id))),
                    team(100 + id, "H" + id, "Home " + id), team(200 + id, "A" + id, "Away " + id));
            game.addStats(List.of(GameStat.builder().key(new GameStatKey(id, 100 + id, "shots")).statValue("7").build()));
            gameRepository.save(game);
        }
        entityManager.flush();
        entityManager.clear();
        var statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        List<Game> games = gameRepository
                .getGames(League.MLS, 0, 0, 0, null, null, PageRequest.of(0, 40)).getContent();
        games.forEach(game -> Hibernate.initialize(game.getStats()));

        assertThat(games).hasSize(40).allSatisfy(game -> {
            assertThat(game.getStats()).hasSize(1);
            assertThat(game.getHomeTeam().getName()).startsWith("Home");
        });
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
    }

    // The live job saves every live game again every 20 seconds, mostly unchanged.
    @Test
    void savingAGameAgainReadsItsDetailsInOneQueryPerKind() {
        Instant start = Instant.now().minus(Duration.ofHours(1));
        gameRepository.saveAndFlush(withStats(1, start, 30));
        entityManager.clear();
        PlatformTransactionManager joinsTestTransaction = mock(PlatformTransactionManager.class);
        EspnService espn = mock(EspnService.class);
        when(espn.fetchGames(eq(League.MLS), any(), any()))
                .thenReturn(List.of(withStats(1, start, 30)));
        var statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        GameWriter writer = new GameWriter(gameRepository, mock(TeamRepository.class),
                new TransactionTemplate(joinsTestTransaction));
        new LiveGameService(gameRepository, espn, mock(LiveOddsService.class), mock(PlayByPlayService.class), writer,
                Clock.systemDefaultZone()).updateGamesForToday();
        entityManager.flush();

        // The leagues to poll, the stored state, the game and its four kinds of details.
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(8);
        assertThat(gameRepository.findById(1).orElseThrow().getStats()).hasSize(30);
    }

    private static Game withStats(int id, Instant start, int count) {
        Game game = game(id, "STATUS_SECOND_HALF", false, start);
        game.addStats(IntStream.range(0, count).mapToObj(i -> GameStat.builder()
                .key(new GameStatKey(id, 1, "stat" + i)).statValue("7").build()).toList());
        return game;
    }

    @Test
    void searchFindsATeamByAbbreviationOrPartOfItsNameInKickoffOrder() {
        Instant now = Instant.now();
        Team columbus = team(1, "CLB", "Columbus Crew");
        Team dallas = team(2, "DAL", "FC Dallas");
        Team hundred = team(3, "HUN", "100% United");
        gameRepository.saveAllAndFlush(List.of(
                between(game(1, "STATUS_SCHEDULED", false, now.plus(Duration.ofDays(1))), columbus, dallas),
                between(game(2, "STATUS_FULL_TIME", true, now.minus(Duration.ofDays(1))), dallas, columbus),
                between(game(3, "STATUS_FULL_TIME", true, now.minus(Duration.ofDays(2))), dallas, hundred)));

        assertThat(search("clb")).containsExactly(2, 1);
        assertThat(search("crew")).containsExactly(2, 1);
        assertThat(search("")).containsExactly(3, 2, 1);
        // Part of an abbreviation isn't enough, and % isn't a wildcard.
        assertThat(search("hu")).isEmpty();
        assertThat(search("%")).containsExactly(3);
        assertThat(gameRepository.searchGames(League.MLS, 0, 0, 0, now, null, "crew", PageRequest.of(0, 5)))
                .extracting(Game::getId).containsExactly(1);
        assertThat(gameRepository.searchGames(League.MLS, 0, 0, 0, null, null, "", PageRequest.of(0, 2))
                .getTotalElements()).isEqualTo(3);
    }

    @Test
    void storedGamesSayWhetherTheyHaveStats() {
        Instant now = Instant.now();
        Game withStats = game(1, "STATUS_FULL_TIME", true, now);
        withStats.setFinalSince(Instant.parse("2026-12-26T20:00:00Z"));
        withStats.addStats(List.of(GameStat.builder().key(new GameStatKey(1, 1, "shots")).statValue("7").build()));
        Game scheduled = game(2, "STATUS_SCHEDULED", false, now);
        scheduled.setSpreadText("CLB -0.5");
        gameRepository.saveAllAndFlush(List.of(withStats, scheduled));

        assertThat(gameRepository.findStoredGames(List.of(1, 2, 3))).containsExactlyInAnyOrder(
                new StoredGame(1, GameState.FINAL, true, Instant.parse("2026-12-26T20:00:00Z"), null, true),
                new StoredGame(2, GameState.SCHEDULED, false, null, "CLB -0.5", false));
    }

    private List<Integer> search(String team) {
        return gameRepository.searchGames(League.MLS, 0, 0, 0, null, null, team, PageRequest.of(0, 10))
                .map(Game::getId).getContent();
    }

    private static Game between(Game game, Team home, Team away) {
        game.setHomeTeam(home);
        game.setAwayTeam(away);
        return game;
    }

    private static Team team(int id, String abbreviation, String name) {
        return Team.builder().teamKey(new TeamKey(id, League.MLS)).abbreviation(abbreviation).name(name).build();
    }

    @Test
    void leagueIsPolledWhileAGameIsLiveOrDueToStart() {
        Instant now = Instant.now();
        Game postponed = game(1, "STATUS_POSTPONED", false, now.minus(Duration.ofHours(1)));
        Game lateStart = game(2, "STATUS_SCHEDULED", false, now.minus(Duration.ofHours(5)));
        Game stuck = game(3, "STATUS_SECOND_HALF", false, now.minus(Duration.ofHours(25)));
        gameRepository.saveAllAndFlush(List.of(postponed, lateStart, stuck));
        assertThat(gameRepository.findLeaguesNeedingUpdate()).isEmpty();

        for (Game polled : List.of(
                game(4, "STATUS_SCHEDULED", false, now.minus(Duration.ofHours(3))),
                game(4, "STATUS_DELAYED", false, now.minus(Duration.ofHours(5))),
                game(4, "STATUS_SECOND_HALF", false, now.minus(Duration.ofHours(1))))) {
            gameRepository.saveAndFlush(polled);
            assertThat(gameRepository.findLeaguesNeedingUpdate()).as(polled.getGameStatus()).containsExactly("MLS");
        }

        Game withoutState = game(4, "STATUS_SECOND_HALF", false, now.minus(Duration.ofHours(1)));
        withoutState.setGameState(null);
        gameRepository.saveAndFlush(withoutState);
        assertThat(gameRepository.findLeaguesNeedingUpdate()).containsExactly("MLS");
    }

    @Test
    void unfinishedGamesAreTheOnesStillLiveADayLater() {
        Instant now = Instant.now();
        Instant start = now.minus(Duration.ofHours(30));
        gameRepository.saveAllAndFlush(List.of(
                game(1, "STATUS_SECOND_HALF", false, start),
                game(2, "STATUS_FULL_TIME", true, start),
                game(3, "STATUS_POSTPONED", false, start),
                game(4, "STATUS_CANCELED", false, start),
                game(5, "STATUS_SECOND_HALF", false, now.minus(Duration.ofHours(1)))));

        assertThat(gameRepository.findUnfinishedStartedGames(now.minus(Duration.ofDays(2)),
                now.minus(Duration.ofHours(24)))).extracting(Game::getId).containsExactly(1);
    }

    @Test
    void gamesAwaitingPlayAreTheScheduledAndPostponedOnes() {
        Instant now = Instant.now();
        Instant soon = now.plus(Duration.ofDays(3));
        gameRepository.saveAllAndFlush(List.of(
                game(1, "STATUS_SCHEDULED", false, soon),
                game(2, "STATUS_POSTPONED", false, soon),
                game(3, "STATUS_CANCELED", false, soon),
                game(4, "STATUS_FULL_TIME", true, soon),
                game(5, "STATUS_SCHEDULED", false, now.plus(Duration.ofDays(9)))));

        assertThat(gameRepository.findGameIdsAwaitingPlay(League.MLS, now, now.plus(Duration.ofDays(5))))
                .containsExactlyInAnyOrder(1, 2);
    }

    // Weeks tell which game the context came from. A soccer half was never "in progress" here
    // before, and a game stuck as live must not hold the context on an old week.
    @Test
    void contextIsTheLiveGameThenTheNextOne() {
        Instant now = Instant.now();
        gameRepository.saveAllAndFlush(List.of(
                inWeek(1, game(1, "STATUS_SECOND_HALF", false, now.minus(Duration.ofDays(30)))),
                inWeek(2, game(2, "STATUS_FULL_TIME", true, now.minus(Duration.ofDays(2)))),
                inWeek(4, game(4, "STATUS_SCHEDULED", false, now.plus(Duration.ofDays(5)))),
                inWeek(5, game(5, "STATUS_DELAYED", false, now.plus(Duration.ofDays(9))))));
        assertThat(contextWeek(now)).isEqualTo(4);

        gameRepository.saveAndFlush(inWeek(3, game(3, "STATUS_SECOND_HALF", false, now.minus(Duration.ofHours(1)))));
        assertThat(contextWeek(now)).isEqualTo(3);

        gameRepository.deleteAllById(List.of(3, 4, 5));
        gameRepository.flush();
        assertThat(contextWeek(now)).isEqualTo(2);
    }

    private int contextWeek(Instant now) {
        return gameRepository.findCurrentWeek("MLS", now, now.minus(Duration.ofHours(24))).week();
    }

    private static Game inWeek(int week, Game game) {
        game.setWeek(week);
        return game;
    }

    @Test
    void leagueIsPolledUntilItsLastFinalHasSettled() {
        Instant now = Instant.now();
        Game settled = game(1, "STATUS_FULL_TIME", true, now.minus(Duration.ofHours(3)));
        settled.setFinalSince(now.minus(Duration.ofMinutes(20)));
        gameRepository.saveAndFlush(settled);
        assertThat(gameRepository.findLeaguesNeedingUpdate()).isEmpty();

        Game justFinal = game(2, "STATUS_FULL_TIME", true, now.minus(Duration.ofHours(2)));
        justFinal.setFinalSince(now.minus(Duration.ofMinutes(5)));
        gameRepository.saveAndFlush(justFinal);
        assertThat(gameRepository.findLeaguesNeedingUpdate()).containsExactly("MLS");
    }

    @Test
    void unconfirmedFinalsLeaveOutConfirmedCanceledAndUnsettledGames() {
        Instant now = Instant.now();
        Instant start = now.minus(Duration.ofHours(8));
        Game confirmed = game(2, "STATUS_FULL_TIME", true, start);
        confirmed.setFinalConfirmed(true);
        Game justFinal = game(4, "STATUS_FULL_TIME", true, start);
        justFinal.setFinalSince(now.minus(Duration.ofMinutes(5)));
        gameRepository.saveAllAndFlush(List.of(
                game(1, "STATUS_FULL_TIME", true, start),
                confirmed,
                game(3, "STATUS_CANCELED", true, start),
                justFinal,
                game(5, "STATUS_SECOND_HALF", false, start),
                game(6, "STATUS_FULL_TIME", true, now.minus(Duration.ofDays(3)))));

        assertThat(gameRepository.findUnconfirmedFinals(now.minus(Duration.ofDays(1)),
                now.minus(Duration.ofHours(6)), now.minus(Duration.ofMinutes(15))))
                .extracting(UnconfirmedFinal::id).containsExactly(1);
    }
}
