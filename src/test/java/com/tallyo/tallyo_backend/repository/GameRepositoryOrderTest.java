package com.tallyo.tallyo_backend.repository;

import com.tallyo.tallyo_backend.dto.UnconfirmedFinal;
import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.enums.League;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.PageRequest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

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

    private static Game game(int id, String status, Boolean finalGame, Instant start) {
        Game g = new Game();
        g.setId(id);
        g.setLeague(League.MLS);
        g.setGameStatus(status);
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
                game(4, "STATUS_FINAL", null, now.minus(Duration.ofHours(6))),
                game(5, "STATUS_FIRST_HALF", false, now.minus(Duration.ofMinutes(20))),
                game(6, "STATUS_POSTPONED", false, now.minus(Duration.ofHours(3)))
        ));

        List<Integer> ids = gameRepository.getGames(League.MLS, 0, 0, 0, null, null, PageRequest.of(0, 10))
                .map(Game::getId).getContent();

        assertThat(ids).containsExactly(3, 5, 6, 2, 4, 1);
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
