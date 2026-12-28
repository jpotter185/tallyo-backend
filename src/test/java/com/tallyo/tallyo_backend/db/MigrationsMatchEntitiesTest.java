package com.tallyo.tallyo_backend.db;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.entity.AbstractEntityPersister;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts Hibernate with ddl-auto: validate on a database that db/migrations built from nothing, so an entity change
 * without its migration fails here and not in production. Runs only where TALLYO_MIGRATED_DB is the JDBC URL of such a
 * database (CI sets it after running the migrations).
 */
@DataJpaTest(properties = {
        "spring.datasource.url=${TALLYO_MIGRATED_DB}",
        "spring.datasource.username=tallyo",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIfEnvironmentVariable(named = "TALLYO_MIGRATED_DB", matches = "jdbc:.+")
class MigrationsMatchEntitiesTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    // validate treats varchar(255) and text as the same type, which is how issues #4, #12 and #14 got through. Both ways
    // round: with text only in the database, ddl-auto: update narrows the column back to varchar(255).
    @Test
    void textColumnsAreTextInBothPlaces() {
        SessionFactoryImplementor factory = entityManager.getEntityManagerFactory()
                .unwrap(SessionFactoryImplementor.class);
        List<String> checked = new ArrayList<>();
        List<String> wrong = new ArrayList<>();
        factory.getMappingMetamodel().forEachEntityDescriptor(descriptor -> {
            AbstractEntityPersister persister = (AbstractEntityPersister) descriptor;
            List<String> properties = List.of(persister.getPropertyNames());
            for (Field field : descriptor.getMappedClass().getDeclaredFields()) {
                if (field.getType() != String.class || !properties.contains(field.getName())) {
                    continue;
                }
                Column annotation = field.getAnnotation(Column.class);
                boolean textInEntity = annotation != null && "text".equalsIgnoreCase(annotation.columnDefinition());
                String column = persister.getPropertyColumnNames(field.getName())[0];
                String type = jdbcTemplate.queryForObject("SELECT data_type FROM information_schema.columns "
                                + "WHERE table_schema = current_schema() AND table_name = ? AND column_name = ?",
                        String.class, persister.getTableName(), column);
                checked.add(column);
                if (textInEntity != "text".equals(type)) {
                    wrong.add(persister.getTableName() + "." + column + " is " + type + " in db/migrations and "
                            + (textInEntity ? "text" : "varchar(255)") + " in " + field.getDeclaringClass().getSimpleName());
                }
            }
        });
        assertThat(checked).contains("last_play", "stat_totals", "game_status");
        assertThat(wrong).isEmpty();
    }
}
