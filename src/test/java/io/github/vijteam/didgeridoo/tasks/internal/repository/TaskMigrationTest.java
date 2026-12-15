package io.github.vijteam.didgeridoo.tasks.internal.repository;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import javax.sql.DataSource;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TaskMigrationTest {
    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;

    private final String schema = "upgrade_" + UUID.randomUUID().toString().replace("-", "");

    private Flyway latestMigration() {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .load();
    }

    @AfterEach
    void removeTestSchema() {
        jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void shouldUpgradeVersionTwoWithoutLosingUsers() {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .target("2")
                .load()
                .migrate();
        UUID user = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO "
                        + schema
                        + ".users (id, username, display_name, email, password_hash) VALUES (?, 'UpgradeUser', 'User', 'upgrade@example.com', 'hash')",
                user);
        Flyway flyway = latestMigration();
        flyway.migrate();
        assertEquals("14", flyway.info().current().getVersion().toString());
        assertEquals(
                user,
                jdbc.queryForObject(
                        "SELECT id FROM " + schema + ".users WHERE username = 'UpgradeUser'",
                        UUID.class));
        assertEquals(
                "hash",
                jdbc.queryForObject(
                        "SELECT password_hash FROM " + schema + ".users WHERE id = ?",
                        String.class,
                        user));
    }

    @Test
    void upgradePreservesOrphanedLegacyRowsAndCanBeRetriedAfterRepair() {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .target("9")
                .load()
                .migrate();
        UUID parent = UUID.randomUUID();
        UUID statusId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO "
                        + schema
                        + ".task_statuses(id,space_id,name,kind,position) VALUES (?,?,'Open','INITIAL',0)",
                statusId,
                parent);

        Flyway flyway = latestMigration();
        assertThrows(FlywayException.class, flyway::migrate);
        assertEquals("9", flyway.info().current().getVersion().toString());
        assertEquals(
                parent,
                jdbc.queryForObject(
                        "SELECT space_id FROM " + schema + ".task_statuses WHERE id=?",
                        UUID.class,
                        statusId));

        jdbc.update(
                "INSERT INTO " + schema + ".spaces(id,name) VALUES (?, 'Recovered parent')",
                parent);
        flyway.migrate();
        assertEquals("14", flyway.info().current().getVersion().toString());
        assertEquals(
                parent,
                jdbc.queryForObject(
                        "SELECT space_id FROM " + schema + ".task_statuses WHERE id=?",
                        UUID.class,
                        statusId));
    }

    @Test
    void shouldUpgradeVersionThirteenWithoutLosingAvatars() {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .target("13")
                .load()
                .migrate();
        UUID user = UUID.randomUUID();
        byte[] png = {1, 2, 3};
        jdbc.update(
                "INSERT INTO "
                        + schema
                        + ".users (id, username, display_name, email, password_hash, avatar_storage_key) VALUES (?, 'AvatarUser', 'User', 'avatar@example.com', 'hash', ?)",
                user,
                UUID.randomUUID().toString());
        jdbc.update(
                "INSERT INTO " + schema + ".user_avatars (user_id, png) VALUES (?, ?)",
                user,
                png);

        latestMigration().migrate();

        assertEquals(
                true,
                jdbc.queryForObject(
                        "SELECT has_avatar FROM " + schema + ".users WHERE id = ?",
                        Boolean.class,
                        user));
        assertArrayEquals(
                png,
                jdbc.queryForObject(
                        "SELECT png FROM " + schema + ".user_avatars WHERE user_id = ?",
                        byte[].class,
                        user));
    }

    @Test
    void shouldRollBackTaskAndHistoryOnDataTransactionFailure() {
        latestMigration().migrate();
        TransactionTemplate transaction =
                new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        assertThrows(
                IllegalStateException.class,
                () ->
                        transaction.executeWithoutResult(
                                status -> {
                                    UUID space = UUID.randomUUID();
                                    UUID statusId = UUID.randomUUID();
                                    UUID taskId = UUID.randomUUID();
                                    jdbc.update(
                                            "INSERT INTO "
                                                    + schema
                                                    + ".spaces(id, name) VALUES (?, 'Rollback')",
                                            space);
                                    jdbc.update(
                                            "INSERT INTO "
                                                    + schema
                                                    + ".task_statuses (id,space_id,name,kind,position) VALUES (?, ?, 'New', 'INITIAL', 0)",
                                            statusId,
                                            space);
                                    jdbc.update(
                                            "INSERT INTO "
                                                    + schema
                                                    + ".tasks (id,space_id,status_id,title) VALUES (?, ?, ?, 'Rollback')",
                                            taskId,
                                            space,
                                            statusId);
                                    jdbc.update(
                                            "INSERT INTO "
                                                    + schema
                                                    + ".task_changes (task_id,kind,changed_fields) VALUES (?, 'CREATED', '{}'::jsonb)",
                                            taskId);
                                    throw new IllegalStateException(
                                            "Simulated task transaction failure");
                                }));
        assertEquals(
                0, jdbc.queryForObject("SELECT count(*) FROM " + schema + ".tasks", Integer.class));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM " + schema + ".task_changes", Integer.class));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM " + schema + ".task_statuses", Integer.class));
    }
}
