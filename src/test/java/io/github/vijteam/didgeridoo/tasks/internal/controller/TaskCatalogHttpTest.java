package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

class TaskCatalogHttpTest extends TaskHttpFixture {
    private UUID space;
    private UUID owner;
    private UUID member;
    private UUID guest;
    private String base;

    @BeforeEach
    void configureSpace() {
        space = createSpace();
        base = spacePath(space);
        owner = createUser();
        member = createUser();
        guest = createUser();
        role(space, owner, "OWNER");
        role(space, member, "MEMBER");
        role(space, guest, "GUEST");
    }

    @Test
    void statusOrderAndDeletionRecheckAuthorityAndAffectedCount() throws Exception {
        UUID initial = statusId(space, "INITIAL");
        UUID last = statusId(space, "FINAL");
        String doingPath = create(base + "/statuses", "{\"name\":\"Doing\"}");
        var doing = id(doingPath);
        var review = id(create(base + "/statuses", "{\"name\":\"Review\"}"));

        send(patch(base + "/statuses/" + last), "{\"name\":\"Shipped\"}", owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("FINAL"));
        send(put(base + "/status-order"), ordered(initial, review, doing, last), owner)
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$[*].id",
                                contains(
                                        initial.toString(),
                                        review.toString(),
                                        doing.toString(),
                                        last.toString())));
        send(put(base + "/status-order"), ordered(last, review, doing, initial), owner)
                .andExpect(status().isBadRequest());
        send(put(base + "/status-order"), ordered(initial, review, doing, last), member)
                .andExpect(status().isForbidden());

        mvc.perform(get(base + "/statuses").session(session(guest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[3].name").value("Shipped"));
        send(delete(base + "/statuses/" + last).param("affectedCount", "0"), null, owner)
                .andExpect(status().isConflict());

        String task =
                create(
                        base + "/tasks",
                        """
                {"title":"To move","statusId":"%s"}
                """
                                .formatted(doing));
        mvc.perform(get(doingPath + "/deletion-impact").session(session(member)))
                .andExpect(status().isForbidden());
        mvc.perform(get(doingPath + "/deletion-impact").session(session(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(1));
        send(delete(doingPath).param("affectedCount", "0"), null, owner)
                .andExpect(status().isConflict());
        send(delete(doingPath).param("affectedCount", "1"), null, owner)
                .andExpect(status().isNoContent());
        mvc.perform(get(task).session(session(guest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusId").value(initial.toString()));
        mvc.perform(get(task + "/changes").session(session(guest)))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.items[1].changedFields.statusId.old").value(doing.toString()))
                .andExpect(
                        jsonPath("$.items[1].changedFields.statusId.new")
                                .value(initial.toString()));
    }

    @Test
    void tagPatchAndDeletionAreAtomicAndRespectTaskAndCatalogPermissions() throws Exception {
        String tagPath = create(base + "/tags", "{\"name\":\"Plan\"}");
        UUID tag = id(tagPath);
        UUID second = id(create(base + "/tags", "{\"name\":\"Review\"}"));
        send(post(base + "/tags"), "{\"name\":\"Plan\"}", owner).andExpect(status().isConflict());
        send(post(base + "/tags"), "{\"name\":\"Member\"}", member)
                .andExpect(status().isForbidden());
        send(patch(tagPath), "{\"name\":\"Planning\"}", owner).andExpect(status().isOk());

        String task =
                create(
                        base + "/tasks",
                        """
                {"title":"Tagged","assigneeId":"%s","assigneeCanEdit":true,"tagIds":["%s"]}
                """
                                .formatted(member, tag));
        send(
                        patch(task),
                        """
                {"title":"Edited","tagIds":["%s","%s"]}
                """
                                .formatted(tag, second),
                        member)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Edited"))
                .andExpect(jsonPath("$.tagIds", contains(tag.toString(), second.toString())));
        send(patch(task), "{\"assigneeCanEdit\":true}", member).andExpect(status().isForbidden());
        send(
                        patch(task),
                        """
                {"title":"Must roll back","tagIds":["%s"]}
                """
                                .formatted(UUID.randomUUID()),
                        member)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_REFERENCE"));
        assertEquals(
                2L,
                jdbc.queryForObject(
                        "SELECT count(*) FROM task_changes WHERE task_id=?", Long.class, id(task)));

        mvc.perform(
                        get(base + "/tasks")
                                .session(session(guest))
                                .param("assigneeId", member.toString())
                                .param("tagIds", tag + "," + second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains(id(task).toString())));
        mvc.perform(get(task + "/tags").session(session(guest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", contains("Planning", "Review")));
        mvc.perform(get(tagPath + "/deletion-impact").session(session(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(1));
        send(delete(tagPath), null, owner).andExpect(status().isBadRequest());
        send(delete(tagPath).param("affectedCount", "0"), null, owner)
                .andExpect(status().isConflict());
        send(delete(tagPath).param("affectedCount", "1"), null, owner)
                .andExpect(status().isNoContent());
        mvc.perform(get(task).session(session(guest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Edited"))
                .andExpect(jsonPath("$.tagIds", contains(second.toString())));
    }

    private String create(String collection, String body) throws Exception {
        return send(post(collection), body, owner)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader("Location");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body, UUID actor)
            throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request.session(session(actor)).with(csrf().asHeader()));
    }

    private String ordered(UUID initial, UUID first, UUID second, UUID last) {
        return """
                {"orderedIds":["%s","%s","%s","%s"]}
                """
                .formatted(initial, first, second, last);
    }

    private UUID id(String resource) {
        return UUID.fromString(resource.substring(resource.lastIndexOf('/') + 1));
    }
}
