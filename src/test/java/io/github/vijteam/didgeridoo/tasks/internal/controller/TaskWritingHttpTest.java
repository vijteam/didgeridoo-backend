package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

class TaskWritingHttpTest extends TaskHttpFixture {
    private UUID space;
    private UUID actor;

    private String base() {
        return "/api/v1/spaces/" + space + "/tasks";
    }

    @BeforeEach
    void setup() {
        space = createSpace();
        actor = createUser();
        role(space, actor, "OWNER");
    }

    private UUID create() throws Exception {
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"HTTP task\",\"description\":\"Keep\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.title").value("HTTP task"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"));
        return jdbc.queryForObject("SELECT id FROM tasks WHERE space_id=?", UUID.class, space);
    }

    @Test
    void createPatchChangeStatusAndDeleteThroughRealServices() throws Exception {
        UUID task = create();
        mvc.perform(
                        patch(base() + "/" + task)
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"Changed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Changed"))
                .andExpect(jsonPath("$.description").value("Keep"));
        UUID finalStatus =
                jdbc.queryForObject(
                        "SELECT id FROM task_statuses WHERE space_id=? AND kind='FINAL'",
                        UUID.class,
                        space);
        mvc.perform(
                        put(base() + "/" + task + "/status")
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"statusId\":\"" + finalStatus + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusId").value(finalStatus.toString()));
        assertEquals(
                3,
                jdbc.queryForObject(
                        "SELECT count(*) FROM task_changes WHERE task_id=?", Integer.class, task));
        mvc.perform(
                        delete(base() + "/" + task)
                                .param("confirm", "true")
                                .session(session(actor))
                                .with(csrf().asHeader()))
                .andExpect(status().isNoContent());
        assertEquals(
                0,
                jdbc.queryForObject("SELECT count(*) FROM tasks WHERE id=?", Integer.class, task));
    }

    @Test
    void rejectsUnauthenticatedGuestAndCsrfFailureBeforeWriting() throws Exception {
        mvc.perform(
                        post(base())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"Task\"}"))
                .andExpect(status().isUnauthorized());
        role(space, actor, "GUEST");
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"Task\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"Task\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_CSRF_TOKEN"));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM tasks WHERE space_id=?", Integer.class, space));
    }

    @Test
    void realCsrfTokenIsBoundToTheAuthenticatedSession() throws Exception {
        var session = session(actor);
        var read = mvc.perform(get(base()).session(session)).andExpect(status().isOk()).andReturn();
        var token = (CsrfToken) read.getRequest().getAttribute(CsrfToken.class.getName());
        String header = token.getHeaderName();
        String value = token.getToken();
        String body =
                """
                {"title":"Protected write"}
                """;
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .header(header, value)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_CSRF_TOKEN"));
        mvc.perform(
                        post(base())
                                .session(session)
                                .header(header, value)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void everyWriteMappingChecksSessionAndCsrfBeforeDispatch() throws Exception {
        UUID id = create();
        String scope = spacePath(space);
        String task = base() + "/" + id;
        UUID statusId = statusId(space, "INITIAL");
        String statusPath = scope + "/statuses/" + statusId;
        String tagPath = scope + "/tags/" + UUID.randomUUID();
        List<Supplier<MockHttpServletRequestBuilder>> writes =
                List.of(
                        () -> post(base()),
                        () -> patch(task),
                        () -> delete(task),
                        () -> put(task + "/status"),
                        () -> put(task + "/assignment"),
                        () -> delete(task + "/assignment"),
                        () -> post(task + "/claims"),
                        () -> post(task + "/claim"),
                        () -> delete(task + "/claim"),
                        () -> post(scope + "/statuses"),
                        () -> patch(statusPath),
                        () -> delete(statusPath),
                        () -> put(scope + "/status-order"),
                        () -> post(scope + "/tags"),
                        () -> patch(tagPath),
                        () -> delete(tagPath));
        for (var write : writes) {
            mvc.perform(write.get().header("X-User-Id", actor))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mvc.perform(write.get().session(session(actor)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("INVALID_CSRF_TOKEN"));
        }
        assertEquals(
                1L,
                jdbc.queryForObject(
                        "SELECT count(*) FROM task_changes WHERE task_id=?", Long.class, id));
        mvc.perform(get(task).session(session(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/tasks").header("X-User-Id", actor))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void claimDirectReleaseAndStatusPreserveAssignmentRules() throws Exception {
        UUID id = create();
        String task = base() + "/" + id;
        UUID member = createUser();
        UUID guest = createUser();
        role(space, member, "MEMBER");
        role(space, guest, "GUEST");
        mvc.perform(post(task + "/claims").session(session(guest)).with(csrf().asHeader()))
                .andExpect(status().isForbidden());
        mvc.perform(post(task + "/claims").session(session(member)).with(csrf().asHeader()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", task + "/assignment"))
                .andExpect(jsonPath("$.assignmentSource").value("SELF_CLAIM"));
        mvc.perform(post(task + "/claims").session(session(member)).with(csrf().asHeader()))
                .andExpect(status().isConflict());
        mvc.perform(delete(task + "/assignment").session(session(member)).with(csrf().asHeader()))
                .andExpect(status().isNoContent());
        String assign =
                """
                {"assigneeId":"%s"}
                """
                        .formatted(member);
        mvc.perform(
                        put(task + "/assignment")
                                .session(session(member))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(assign))
                .andExpect(status().isForbidden());
        for (int i = 0; i < 2; i++) {
            mvc.perform(
                            put(task + "/assignment")
                                    .session(session(actor))
                                    .with(csrf().asHeader())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(assign))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.assignmentSource").value("DIRECT"));
        }
        mvc.perform(delete(task + "/assignment").session(session(member)).with(csrf().asHeader()))
                .andExpect(status().isForbidden());
        UUID finalStatus = statusId(space, "FINAL");
        mvc.perform(
                        put(task + "/status")
                                .session(session(member))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"statusId":"%s"}
                                """
                                                .formatted(finalStatus)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusId").value(finalStatus.toString()))
                .andExpect(jsonPath("$.assigneeId").value(member.toString()));
        mvc.perform(delete(task + "/assignment").session(session(actor)).with(csrf().asHeader()))
                .andExpect(status().isNoContent());
        mvc.perform(get(task).session(session(guest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignmentSource").isEmpty());
        assertEquals(
                6L,
                jdbc.queryForObject(
                        "SELECT count(*) FROM task_changes WHERE task_id=?", Long.class, id));
    }

    @Test
    void rejectsMalformedUnknownFieldsAndDeletesWithoutConfirmation() throws Exception {
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"A\",\"title\":\"B\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"title\":\"A\",\"actorId\":\"fake\"}"))
                .andExpect(status().isBadRequest());
        UUID task = create();
        mvc.perform(delete(base() + "/" + task).session(session(actor)).with(csrf().asHeader()))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        delete(base() + "/" + task)
                                .param("confirm", "true")
                                .session(session(actor))
                                .with(csrf().asHeader()))
                .andExpect(status().isNoContent());
        assertEquals(
                0,
                jdbc.queryForObject("SELECT count(*) FROM tasks WHERE id=?", Integer.class, task));
    }

    @Test
    void invalidStatusReferenceHasSharedFieldError() throws Exception {
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"title\":\"Task\",\"statusId\":\""
                                                + UUID.randomUUID()
                                                + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("statusId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_REFERENCE"));
    }

    @Test
    void defaultStatusUsesFirstPositionEvenWithoutInitialKind() throws Exception {
        jdbc.update(
                "UPDATE task_statuses SET kind='INTERMEDIATE' WHERE space_id=? AND kind='INITIAL'",
                space);
        UUID first =
                jdbc.queryForObject(
                        "SELECT id FROM task_statuses WHERE space_id=? ORDER BY position LIMIT 1",
                        UUID.class,
                        space);
        UUID task = create();
        assertEquals(
                first,
                jdbc.queryForObject("SELECT status_id FROM tasks WHERE id=?", UUID.class, task));
    }

    @Test
    void fieldFailuresUseSharedCodes() throws Exception {
        String[] bodies = {
            "{\"title\":\" \"}", "{\"title\":1}", "{\"title\":\"Task\",\"unexpected\":true}", "{}"
        };
        String[] codes = {"BLANK", "INVALID_TYPE", "UNKNOWN_FIELD", "REQUIRED"};
        for (int i = 0; i < bodies.length; i++) {
            mvc.perform(
                            post(base())
                                    .session(session(actor))
                                    .with(csrf().asHeader())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(bodies[i]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].code").value(codes[i]));
        }
    }

    @Test
    void requestWideFailureDoesNotInventFieldErrors() throws Exception {
        UUID task = create();
        mvc.perform(
                        patch(base() + "/" + task)
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void unsupportedContentTypeUsesSharedErrorShape() throws Exception {
        mvc.perform(
                        post(base())
                                .session(session(actor))
                                .with(csrf().asHeader())
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("ignored"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        for (String type : new String[] {"application/*", "*/*"}) {
            mvc.perform(
                            post(base())
                                    .session(session(actor))
                                    .with(csrf().asHeader())
                                    .contentType(type)
                                    .content("{}"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        }
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM tasks WHERE space_id=?", Integer.class, space));
    }
}
