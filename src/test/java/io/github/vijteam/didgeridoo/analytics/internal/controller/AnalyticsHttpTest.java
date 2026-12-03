package io.github.vijteam.didgeridoo.analytics.internal.controller;

import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.tasks.api.TaskQueries;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AnalyticsHttpTest {
    @Autowired private WebApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    @MockitoSpyBean private TaskQueries tasks;

    private final UUID space = UUID.randomUUID();
    private final UUID open = UUID.randomUUID();
    private final UUID done = UUID.randomUUID();
    private final UUID otherSpace = UUID.randomUUID();
    private final List<UUID> users = new ArrayList<>();
    private MockMvc mvc;
    private UUID owner;
    private UUID member;
    private UUID guest;
    private UUID outsider;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.update("INSERT INTO spaces(id,name) VALUES (?,'Analytics')", space);
        jdbc.update(
                """
                INSERT INTO task_statuses(id,space_id,name,kind,position)
                VALUES (?,?,'Done','FINAL',10), (?,?,'Open','INITIAL',0)
                """,
                done,
                space,
                open,
                space);
        owner = user();
        member = user();
        guest = user();
        outsider = user();
        membership(owner, "OWNER");
        membership(member, "MEMBER");
        membership(guest, "GUEST");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM tasks WHERE space_id IN (?, ?)", space, otherSpace);
        jdbc.update("DELETE FROM task_statuses WHERE space_id IN (?, ?)", space, otherSpace);
        jdbc.update("DELETE FROM spaces WHERE id IN (?, ?)", space, otherSpace);
        for (UUID user : users) {
            jdbc.update("DELETE FROM users WHERE id = ?", user);
        }
    }

    @Test
    void spaceAnalyticsIncludesAssignedAndUnassignedTasksForEveryRole() throws Exception {
        task(open, member);
        task(open, null);
        for (UUID actor : List.of(owner, member, guest)) {
            request(actor, spacePath())
                    .andExpect(status().isOk())
                    .andExpect(content().json(snapshot(2, 0), JsonCompareMode.STRICT));
        }
        request(outsider, spacePath())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void memberAnalyticsCountsOnlyCurrentAssignmentsForSelfAndOwner() throws Exception {
        task(open, member);
        task(done, owner);
        task(open, null);
        UUID otherStatus = UUID.randomUUID();
        jdbc.update("INSERT INTO spaces(id,name) VALUES (?,'Other')", otherSpace);
        jdbc.update(
                "INSERT INTO space_memberships(space_id,user_id,role) VALUES (?,?,'OWNER'), (?,?,'MEMBER')",
                otherSpace,
                outsider,
                otherSpace,
                member);
        jdbc.update(
                "INSERT INTO task_statuses(id,space_id,name,kind,position) VALUES (?,?,'Open','INITIAL',0)",
                otherStatus,
                otherSpace);
        jdbc.update(
                """
                INSERT INTO tasks(space_id,creator_user_id,assignee_user_id,status_id,title,assignment_source)
                VALUES (?,?,?,?,'Task in another space','DIRECT')
                """,
                otherSpace,
                outsider,
                member,
                otherStatus);

        request(owner, spacePath())
                .andExpect(status().isOk())
                .andExpect(content().json(snapshot(2, 1), JsonCompareMode.STRICT));
        request(member, memberPath(member))
                .andExpect(status().isOk())
                .andExpect(content().json(snapshot(1, 0), JsonCompareMode.STRICT));
        request(owner, memberPath(member))
                .andExpect(status().isOk())
                .andExpect(content().json(snapshot(1, 0), JsonCompareMode.STRICT));
        request(owner, memberPath(owner))
                .andExpect(status().isOk())
                .andExpect(content().json(snapshot(0, 1), JsonCompareMode.STRICT));
        UUID otherOwner = user();
        membership(otherOwner, "OWNER");
        request(owner, memberPath(otherOwner))
                .andExpect(status().isOk())
                .andExpect(content().json(snapshot(0, 0), JsonCompareMode.STRICT));
        String otherPath = "/api/v1/spaces/" + otherSpace;
        request(owner, otherPath + "/analytics").andExpect(status().isNotFound());
        request(owner, otherPath + "/memberships/" + member + "/analytics")
                .andExpect(status().isNotFound());
    }

    @Test
    void memberAnalyticsHidesUnavailableTargetsAndDeniesUnauthorizedMembers() throws Exception {
        for (UUID target : List.of(guest, outsider, UUID.randomUUID())) {
            request(owner, memberPath(target))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            request(guest, memberPath(target))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }

        request(member, memberPath(owner))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        request(outsider, memberPath(member))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void analyticsRequiresASessionAndRejectsInvalidIdentifiersAndExtraParameters()
            throws Exception {
        for (String path : List.of(spacePath(), memberPath(member))) {
            mvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mvc.perform(get(path).session(session(owner)).queryParam("period", "day"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        request(owner, "/api/v1/spaces/1-1-1-1-1/analytics")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        request(owner, "/api/v1/spaces/" + space + "/memberships/invalid/analytics")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "day,       2025-01-06T00:00:00Z, 2025-01-07T00:00:00Z, 1, 2, 1, 1",
        "week,      2025-01-06T00:00:00Z, 2025-01-13T00:00:00Z, 3, 3, 3, 2",
        "custom,    2025-01-06T07:30:00Z, 2025-01-13T00:00:00Z, 2, 1, 2, 1",
        "empty,     2025-01-14T00:00:00Z, 2025-01-15T00:00:00Z, 0, 0, 0, 0",
        "all time,                      ,                     , 5, 3, 3, 2"
    })
    void periodFiltersTotalsAndOverdueButKeepsCurrentStatusCounts(
            String period,
            String from,
            String to,
            int spaceTotal,
            int spaceOverdue,
            int memberTotal,
            int memberOverdue)
            throws Exception {
        String monday = "2025-01-06T00:00:00Z";
        String tuesday = "2025-01-07T00:00:00Z";
        String nextMonday = "2025-01-13T00:00:00Z";
        datedTask(open, member, monday, monday);
        datedTask(open, member, tuesday, tuesday);
        datedTask(done, member, "2025-01-12T23:59:59Z", tuesday);
        datedTask(open, owner, "2025-01-05T23:59:59Z", monday);
        datedTask(open, null, nextMonday, null);

        mvc.perform(analyticsRequest(guest, spacePath(), from, to))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        snapshot(spaceTotal, spaceOverdue, 4, 1),
                                        JsonCompareMode.STRICT));
        String expectedMember = snapshot(memberTotal, memberOverdue, 2, 1);
        for (UUID actor : List.of(member, owner)) {
            mvc.perform(analyticsRequest(actor, memberPath(member), from, to))
                    .andExpect(status().isOk())
                    .andExpect(content().json(expectedMember, JsonCompareMode.STRICT));
        }
    }

    @Test
    void bothEndpointsRejectInvalidPeriodBounds() throws Exception {
        String from = "2025-01-06T00:00:00Z";
        String to = "2025-01-07T00:00:00Z";
        for (String path : List.of(spacePath(), memberPath(member))) {
            mvc.perform(analyticsRequest(owner, path, to, from))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("to"));
            mvc.perform(analyticsRequest(owner, path, from, from))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("to"));
            mvc.perform(analyticsRequest(owner, path, from, null))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("to"));
            mvc.perform(analyticsRequest(owner, path, "2025-01-06T03:00:00+03:00", to))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("from"));
            mvc.perform(analyticsRequest(owner, path, from, to).queryParam("from", from))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("from"));
        }
    }

    private MockHttpServletRequestBuilder analyticsRequest(
            UUID actor, String path, String from, String to) {
        var request = get(path).session(session(actor));
        if (from != null) {
            request.queryParam("from", from);
        }
        if (to != null) {
            request.queryParam("to", to);
        }
        return request;
    }

    private void datedTask(UUID status, UUID assignee, String created, String deadline) {
        jdbc.update(
                """
                INSERT INTO tasks(space_id, creator_user_id, assignee_user_id, status_id, title,
                                  assignment_source, created_at, deadline_at)
                VALUES (?, ?, ?, ?, 'Analytics dated task', ?, CAST(? AS timestamptz), CAST(? AS timestamptz))
                """,
                space,
                owner,
                assignee,
                status,
                assignee == null ? null : "DIRECT",
                created,
                deadline);
    }

    @Test
    void roleCheckAndCountsShareASnapshotAcrossAConcurrentCommit() throws Exception {
        task(open, member);
        doAnswer(
                        invocation -> {
                            TransactionTemplate writer =
                                    new TransactionTemplate(transactionManager);
                            writer.setPropagationBehavior(
                                    TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                            writer.executeWithoutResult(
                                    transaction -> {
                                        jdbc.update("DELETE FROM tasks WHERE space_id = ?", space);
                                        jdbc.update(
                                                "DELETE FROM space_memberships WHERE space_id = ? AND user_id = ?",
                                                space,
                                                member);
                                    });
                            return invocation.callRealMethod();
                        })
                .when(tasks)
                .countByStatusForAssignee(space, member);

        request(owner, memberPath(member))
                .andExpect(status().isOk())
                .andExpect(content().json(snapshot(1, 0), JsonCompareMode.STRICT));
        request(owner, memberPath(member)).andExpect(status().isNotFound());
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO users(id,username,display_name,email,password_hash)
                VALUES (?,?,'Analytics tester',?,'hash')
                """,
                id,
                username(id),
                id + "@example.com");
        users.add(id);
        return id;
    }

    private void membership(UUID user, String role) {
        jdbc.update(
                "INSERT INTO space_memberships(space_id,user_id,role) VALUES (?,?,?::space_role)",
                space,
                user,
                role);
    }

    private void task(UUID taskStatus, UUID assignee) {
        jdbc.update(
                """
                INSERT INTO tasks(space_id,creator_user_id,assignee_user_id,status_id,title,assignment_source)
                VALUES (?,?,?,?,'Analytics task',?)
                """,
                space,
                owner,
                assignee,
                taskStatus,
                assignee == null ? null : "DIRECT");
    }

    private ResultActions request(UUID actor, String path) throws Exception {
        return mvc.perform(get(path).session(session(actor)));
    }

    private static MockHttpSession session(UUID actor) {
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        username(actor), null, List.of()));
        var session = new MockHttpSession();
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }

    private static String username(UUID user) {
        return "a" + user.toString().substring(0, 18);
    }

    private String spacePath() {
        return "/api/v1/spaces/" + space + "/analytics";
    }

    private String memberPath(UUID user) {
        return "/api/v1/spaces/" + space + "/memberships/" + user + "/analytics";
    }

    private String snapshot(int openCount, int doneCount) {
        return snapshot(openCount + doneCount, 0, openCount, doneCount);
    }

    private String snapshot(int total, int overdue, int openCount, int doneCount) {
        return """
                {"total":%d,"overdue":%d,"statuses":[
                  {"statusId":"%s","name":"Open","position":0,"count":%d},
                  {"statusId":"%s","name":"Done","position":10,"count":%d}
                ]}
                """
                .formatted(total, overdue, open, openCount, done, doneCount);
    }
}
