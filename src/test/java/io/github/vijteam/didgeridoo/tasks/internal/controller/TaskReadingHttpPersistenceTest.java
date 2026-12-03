package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.vijteam.didgeridoo.tasks.internal.service.CreateTask;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskCreationService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

class TaskReadingHttpPersistenceTest extends TaskHttpFixture {
    @Autowired private TaskCreationService creation;

    @Test
    void guestReadsPersistedTaskAndHistoryButLosesAccessAfterLeaving() throws Exception {
        UUID space = createSpace();
        UUID owner = createUser();
        UUID actor = createUser();
        role(space, owner, "OWNER");
        role(space, actor, "GUEST");
        UUID task =
                creation.create(
                        space,
                        owner,
                        new CreateTask("Persisted", null, null, null, null, null, false));
        String base = "/api/v1/spaces/" + space + "/tasks";
        mvc.perform(get(base + "/" + task).session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Persisted"));
        mvc.perform(get(base).session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(task.toString()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(base + "/" + task + "/changes").session(session(actor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].kind").value("CREATED"))
                .andExpect(jsonPath("$.items[0].changedFields.title.new").value("Persisted"));
        jdbc.update("DELETE FROM space_memberships WHERE space_id=? AND user_id=?", space, actor);
        mvc.perform(get(base + "/" + task + "/changes").session(session(actor)))
                .andExpect(status().isNotFound());
        mvc.perform(get(base).session(session(actor))).andExpect(status().isNotFound());
    }
}
