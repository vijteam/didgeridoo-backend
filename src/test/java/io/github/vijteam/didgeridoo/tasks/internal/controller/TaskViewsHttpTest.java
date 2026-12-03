package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.vijteam.didgeridoo.tasks.api.TaskQueries;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.UUID;

class TaskViewsHttpTest extends TaskHttpFixture {
    @Autowired private TaskQueries aggregates;

    @Test
    void mixedRoleViewsFilterBeforePagingAndClassifyBySourceFinalKind() throws Exception {
        UUID guestSpace = createSpace();
        UUID ownerSpace = createSpace();
        UUID foreign = createSpace();
        UUID actor = createUser();
        UUID other = createUser();
        role(ownerSpace, actor, "OWNER");
        role(guestSpace, other, "OWNER");
        role(guestSpace, actor, "GUEST");
        role(foreign, other, "OWNER");
        UUID done = statusId(guestSpace, "FINAL");
        UUID open = statusId(ownerSpace, "INITIAL");
        jdbc.update("UPDATE task_statuses SET name='Same name' WHERE id IN (?,?)", done, open);
        UUID completed =
                createTask(
                        guestSpace,
                        other,
                        """
                {"title":"Completed","statusId":"%s","deadline":"2026-12-03T00:00:00Z"}
                """
                                .formatted(done));
        UUID inProgress =
                createTask(
                        ownerSpace,
                        actor,
                        """
                {"title":"Active","description":"December","deadline":"2026-12-02T00:00:00Z"}
                """);
        UUID undated =
                createTask(
                        ownerSpace,
                        actor,
                        """
                {"title":"Undated"}
                """);
        createTask(
                foreign,
                other,
                """
                {"title":"Foreign","deadline":"2026-12-02T00:00:00Z"}
                """);

        mvc.perform(get("/api/v1/tasks").param("size", "1").session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(3));
        mvc.perform(get("/api/v1/tasks").param("view", "kanban").session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0].key").value("OPEN"))
                .andExpect(
                        jsonPath(
                                "$.columns[0].taskIds",
                                containsInAnyOrder(inProgress.toString(), undated.toString())))
                .andExpect(jsonPath("$.columns[1].key").value("DONE"))
                .andExpect(jsonPath("$.columns[1].taskIds", contains(completed.toString())));
        mvc.perform(get("/api/v1/tasks").param("view", "calendar").session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.items[*].id",
                                contains(inProgress.toString(), completed.toString())))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(
                        get("/api/v1/tasks")
                                .param("q", "december")
                                .param("deadlineFrom", "2026-12-02T03:00:00+03:00")
                                .param("deadlineUntil", "2026-12-03T00:00:00Z")
                                .session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains(inProgress.toString())));
        mvc.perform(
                        get(spacePath(guestSpace) + "/tasks")
                                .param("view", "kanban")
                                .session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0].taskIds").isEmpty())
                .andExpect(jsonPath("$.columns[1].key").value(done.toString()))
                .andExpect(jsonPath("$.columns[1].taskIds", contains(completed.toString())));
        mvc.perform(
                        get(spacePath(foreign) + "/tasks")
                                .param("view", "calendar")
                                .session(session(actor)))
                .andExpect(status().isNotFound());

        changeTitle(guestSpace, completed, actor, "Forbidden", 403);
        changeTitle(ownerSpace, inProgress, actor, "Edited", 200);
        assertEquals(1, countForStatus(guestSpace, done));
        assertEquals(2, countForStatus(ownerSpace, open));
        assertEquals(0, countForStatus(ownerSpace, statusId(ownerSpace, "FINAL")));

        jdbc.update(
                "DELETE FROM space_memberships WHERE space_id=? AND user_id=?", guestSpace, actor);
        mvc.perform(get("/api/v1/tasks").param("view", "kanban").session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.columns[1].taskIds").isEmpty());
    }

    private long countForStatus(UUID space, UUID status) {
        return aggregates.countByStatus(space).stream()
                .filter(row -> row.statusId().equals(status))
                .findFirst()
                .orElseThrow()
                .taskCount();
    }

    private UUID createTask(UUID space, UUID user, String body) throws Exception {
        var result =
                mvc.perform(
                                post(spacePath(space) + "/tasks")
                                        .session(session(user))
                                        .with(csrf().asHeader())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isCreated())
                        .andReturn();
        String location = result.getResponse().getHeader("Location");
        return UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
    }

    private void changeTitle(UUID space, UUID task, UUID user, String title, int expected)
            throws Exception {
        mvc.perform(
                        patch(spacePath(space) + "/tasks/" + task)
                                .session(session(user))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"" + title + "\"}"))
                .andExpect(status().is(expected));
    }
}
