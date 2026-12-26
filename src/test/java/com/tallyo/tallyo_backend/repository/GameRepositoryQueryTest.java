package com.tallyo.tallyo_backend.repository;

import com.tallyo.tallyo_backend.entity.Game;
import com.tallyo.tallyo_backend.entity.GameLeader;
import com.tallyo.tallyo_backend.entity.GameOdd;
import com.tallyo.tallyo_backend.entity.GamePlayer;
import com.tallyo.tallyo_backend.entity.GameStat;
import com.tallyo.tallyo_backend.entity.ScoringPlay;
import com.tallyo.tallyo_backend.entity.Team;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Checks GameRepository's JPQL against the entities, with no database. Spring only does this when the app
 * starts, so a mistake would otherwise pass CI and stop the deployed app from starting.
 */
class GameRepositoryQueryTest {

    @Test
    void jpqlQueriesMatchTheEntities() {
        Configuration configuration = new Configuration()
                .setProperty("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .setProperty("hibernate.boot.allow_jdbc_metadata_access", "false");
        for (Class<?> entity : List.of(Game.class, GameStat.class, GameLeader.class, ScoringPlay.class,
                GamePlayer.class, GameOdd.class, Team.class)) {
            configuration.addAnnotatedClass(entity);
        }
        List<Method> methods = Arrays.stream(GameRepository.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Query.class))
                .filter(method -> !method.getAnnotation(Query.class).nativeQuery())
                .toList();

        try (SessionFactory factory = configuration.buildSessionFactory(); Session session = factory.openSession()) {
            for (Method method : methods) {
                String jpql = method.getAnnotation(Query.class).value();
                assertThatCode(() -> {
                    if (method.isAnnotationPresent(Modifying.class)) {
                        session.createMutationQuery(jpql);
                    } else {
                        session.createSelectionQuery(jpql, Object.class);
                    }
                }).as(method.getName()).doesNotThrowAnyException();
            }
        }
    }
}
