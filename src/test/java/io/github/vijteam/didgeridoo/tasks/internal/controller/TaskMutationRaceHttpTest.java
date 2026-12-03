package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

class TaskMutationRaceHttpTest extends TaskHttpFixture {
    @Autowired private TransactionTemplate transaction;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void concurrentEditAndDeleteRecheckRoleAfterDemotion(boolean editsOwnTask) throws Exception {
        UUID space = createSpace();
        UUID owner = createUser();
        UUID actor = createUser();
        role(space, owner, "OWNER");
        role(space, actor, editsOwnTask ? "MEMBER" : "OWNER");
        UUID creator = editsOwnTask ? actor : owner;
        String taskCollection = spacePath(space) + "/tasks";
        String taskPath =
                mvc.perform(
                                post(taskCollection)
                                        .session(session(creator))
                                        .with(csrf().asHeader())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                {"title":"Original"}
                                """))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getHeader("Location");
        UUID task = UUID.fromString(taskPath.substring(taskPath.lastIndexOf('/') + 1));
        String targetRole =
                editsOwnTask
                        ? """
                  {"role":"GUEST","affectedCount":0}
                  """
                        : """
                  {"role":"MEMBER"}
                  """;
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending =
                    transaction.execute(
                            tx -> {
                                assertDoesNotThrow(
                                        () ->
                                                mvc.perform(
                                                                patch(
                                                                                spacePath(space)
                                                                                        + "/memberships/"
                                                                                        + actor)
                                                                        .session(session(owner))
                                                                        .with(csrf().asHeader())
                                                                        .contentType(
                                                                                MediaType
                                                                                        .APPLICATION_JSON)
                                                                        .content(targetRole))
                                                        .andExpect(status().isOk()));
                                int blocker =
                                        jdbc.queryForObject(
                                                "SELECT pg_backend_pid()", Integer.class);
                                var write =
                                        executor.submit(
                                                () -> {
                                                    var request =
                                                            editsOwnTask
                                                                    ? patch(taskPath)
                                                                            .contentType(
                                                                                    MediaType
                                                                                            .APPLICATION_JSON)
                                                                            .content(
                                                                                    """
                                            {"title":"Forbidden"}
                                            """)
                                                                    : delete(taskPath)
                                                                            .param(
                                                                                    "confirm",
                                                                                    "true");
                                                    return mvc.perform(
                                                            request.session(session(actor))
                                                                    .with(csrf().asHeader()));
                                                });
                                await().pollInSameThread()
                                        .atMost(Duration.ofSeconds(10))
                                        .until(
                                                () ->
                                                        jdbc.queryForObject(
                                                                """
                                SELECT EXISTS (
                                    SELECT 1 FROM pg_stat_activity
                                    WHERE ? = ANY(pg_blocking_pids(pid))
                                )
                                """,
                                                                Boolean.class,
                                                                blocker));
                                return write;
                            });
            pending.get(15, TimeUnit.SECONDS).andExpect(status().isForbidden());
        }
        assertEquals(
                "Original",
                jdbc.queryForObject("SELECT title FROM tasks WHERE id=?", String.class, task));
        assertEquals(
                1L,
                jdbc.queryForObject(
                        "SELECT count(*) FROM task_changes WHERE task_id=?", Long.class, task));
    }
}
