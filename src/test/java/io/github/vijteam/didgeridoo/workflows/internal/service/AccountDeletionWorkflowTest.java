package io.github.vijteam.didgeridoo.workflows.internal.service;

import static org.junit.jupiter.api.Assertions.*;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.identity.api.AccountDeletionWorkflow;
import io.github.vijteam.didgeridoo.identity.api.AccountDeletionWorkflow.AccountRecord;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.ApplicationException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskAccessException;
import io.github.vijteam.didgeridoo.tasks.internal.model.TaskPriority;
import io.github.vijteam.didgeridoo.tasks.internal.service.CreateTask;
import io.github.vijteam.didgeridoo.tasks.internal.service.EditTask;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskAssignmentService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskCreationService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskEditingService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskHistoryService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskReadingService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AccountDeletionWorkflowTest {
    @Autowired private AccountDeletionWorkflow workflow;
    @Autowired private SpaceCreationWorkflow spaces;
    @Autowired private TaskCreationService tasks;
    @Autowired private TaskAssignmentService assignments;
    @Autowired private TaskEditingService edits;
    @Autowired private TaskReadingService reading;
    @Autowired private TaskHistoryService history;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private PlatformTransactionManager transactionManager;
    private UUID account;

    @BeforeEach
    void setUp() {
        account = addUser();
    }

    @Test
    void transfersToFirstMemberThenGuestAndPreservesTasksAndHistory() {
        UUID lowerId = addUser(new UUID(account.getMostSignificantBits(), 1));
        UUID higherId = addUser(new UUID(account.getMostSignificantBits(), 2));
        UUID guest = addUser();
        UUID memberSpace = createSpace(account);
        addMembership(memberSpace, higherId, "MEMBER", "2025-01-02");
        addMembership(memberSpace, lowerId, "MEMBER", "2025-01-02");
        addMembership(memberSpace, guest, "GUEST", "2025-01-01");
        UUID memberTask = createAssignedTask(memberSpace, account);
        UUID guestSpace = createSpace(account);
        addMembership(guestSpace, lowerId, "GUEST", "2025-01-02");
        addMembership(guestSpace, guest, "GUEST", "2025-01-01");
        UUID guestTask = createAssignedTask(guestSpace, account);
        UUID soleSpace = createSpace(account);
        UUID soleTask = createAssignedTask(soleSpace, account);
        UUID retainedOwnerSpace = createSpace(higherId);
        addMembership(retainedOwnerSpace, account, "MEMBER", "2025-01-01");
        UUID retainedOwnerTask = createAssignedTask(retainedOwnerSpace, account);

        deleteAccount(account, accountRecord());

        assertFalse(userExists(account));
        assertNull(role(memberSpace, account));
        assertNull(role(guestSpace, account));
        assertNull(role(retainedOwnerSpace, account));
        assertEquals("OWNER", role(memberSpace, lowerId));
        assertEquals("MEMBER", role(memberSpace, higherId));
        assertEquals("GUEST", role(memberSpace, guest));
        assertEquals("OWNER", role(guestSpace, guest));
        assertEquals("GUEST", role(guestSpace, lowerId));
        assertEquals("OWNER", role(retainedOwnerSpace, higherId));
        assertPreserved(memberSpace, lowerId, memberTask);
        assertPreserved(guestSpace, guest, guestTask);
        assertPreserved(retainedOwnerSpace, higherId, retainedOwnerTask);
        assertEditPermissionsAfterCreatorDeletion(memberSpace, memberTask, lowerId, higherId);
        assertFalse(spaceExists(soleSpace));
        assertFalse(
                jdbc.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM tasks WHERE id=?)", Boolean.class, soleTask));
        assertFalse(
                jdbc.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM task_changes WHERE task_id=?)",
                        Boolean.class,
                        soleTask));
    }

    private void assertEditPermissionsAfterCreatorDeletion(
            UUID space, UUID task, UUID owner, UUID member) {
        assignments.assignDirect(space, owner, task, member);
        var memberEdit = new EditTask("Edited by assignee", null, null, TaskPriority.MEDIUM, null);
        assertThrows(TaskAccessException.class, () -> edits.edit(space, member, task, memberEdit));

        var ownerEdit = new EditTask("Edited by owner", null, null, TaskPriority.MEDIUM, true);
        assertEquals("Edited by owner", edits.edit(space, owner, task, ownerEdit).title());
        assertEquals("Edited by assignee", edits.edit(space, member, task, memberEdit).title());
    }

    @Test
    void rollsBackAllSpacesAndUserDeletionWhenTheIdentityTransactionFails() {
        UUID successor = addUser();
        UUID retained = createSpace(account);
        addMembership(retained, successor, "MEMBER", "2025-01-01");
        UUID task = createAssignedTask(retained, account);
        UUID removed = createSpace(account);
        UUID removedTask = createAssignedTask(removed, account);
        var accountRecord = accountRecord();

        assertThrows(
                IllegalTransactionStateException.class,
                () -> workflow.deleteAfterReauthentication(account, accountRecord));
        assertThrows(
                IllegalStateException.class,
                () ->
                        transactions.executeWithoutResult(
                                status -> {
                                    workflow.deleteAfterReauthentication(account, accountRecord);
                                    assertFalse(userExists(account));
                                    throw new IllegalStateException(
                                            "Injected failure after user row deletion");
                                }));

        assertTrue(userExists(account));
        assertTrue(spaceExists(removed));
        assertEquals("OWNER", role(removed, account));
        assertEquals("OWNER", role(retained, account));
        assertEquals("MEMBER", role(retained, successor));
        assertEquals(account, reading.get(retained, account, task).assigneeId());
        assertEquals(account, reading.get(removed, account, removedTask).assigneeId());
        assertEquals(1, history.list(retained, account, task, 0, 20).getTotalElements());
        assertEquals(
                account,
                history.list(retained, account, task, 0, 20).getContent().getFirst().actorId());
    }

    @Test
    void requiresWritableTransactionWithFreshMembershipSnapshots() {
        var repeatableRead = new TransactionTemplate(transactionManager);
        repeatableRead.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThrows(
                IllegalTransactionStateException.class,
                () ->
                        repeatableRead.executeWithoutResult(
                                status ->
                                        workflow.deleteAfterReauthentication(
                                                account, accountRecord())));

        var readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);
        assertThrows(
                IllegalTransactionStateException.class,
                () ->
                        readOnly.executeWithoutResult(
                                status ->
                                        workflow.deleteAfterReauthentication(
                                                account, accountRecord())));
        assertTrue(userExists(account));
    }

    @Test
    void concurrentNewOwnershipAbortsDeletionThenRetryProcessesBothSpaces() throws Exception {
        UUID successor = addUser();
        UUID observed = createSpace(account);
        addMembership(observed, successor, "MEMBER", "2025-01-01");
        UUID task = createAssignedTask(observed, account);
        var cleanupReachedAccount = new CountDownLatch(1);
        var creationCommitted = new CountDownLatch(1);
        var accountRecord = accountRecord();

        UUID createdWhileDeleting;
        try (var pool = Executors.newSingleThreadExecutor()) {
            var deletion =
                    pool.submit(
                            () ->
                                    assertThrows(
                                            ApplicationException.class,
                                            () ->
                                                    deleteAccount(
                                                            account,
                                                            new AccountRecord() {
                                                                @Override
                                                                public void lockForDeletion(
                                                                        UUID userId) {
                                                                    cleanupReachedAccount
                                                                            .countDown();
                                                                    await(creationCommitted);
                                                                    accountRecord.lockForDeletion(
                                                                            userId);
                                                                }

                                                                @Override
                                                                public void delete(UUID userId) {
                                                                    fail(
                                                                            "Account deletion must not run when a new membership exists");
                                                                }
                                                            })));
            try {
                await(cleanupReachedAccount);
                createdWhileDeleting = createSpace(account);
            } finally {
                creationCommitted.countDown();
            }
            assertEquals(
                    ApiErrorCode.MEMBERSHIP_CHANGE_CONFLICT,
                    deletion.get(15, TimeUnit.SECONDS).getCode());
        }

        assertTrue(userExists(account));
        assertEquals("OWNER", role(createdWhileDeleting, account));
        assertEquals("OWNER", role(observed, account));
        assertEquals("MEMBER", role(observed, successor));
        assertEquals(account, reading.get(observed, account, task).assigneeId());
        deleteAccount(account, accountRecord);
        assertFalse(userExists(account));
        assertFalse(spaceExists(createdWhileDeleting));
        assertEquals("OWNER", role(observed, successor));
        assertPreserved(observed, successor, task);
    }

    @Test
    void concurrentDeletionsAcrossSharedSpacesKeepOwnersInBoth() throws Exception {
        UUID coOwner = addUser();
        UUID guest = addUser();
        UUID firstSpace = createSpace(account);
        UUID secondSpace = createSpace(coOwner);
        addMembership(firstSpace, coOwner, "OWNER", "2025-01-01");
        addMembership(secondSpace, account, "OWNER", "2025-01-01");
        addMembership(firstSpace, guest, "GUEST", "2025-01-01");
        addMembership(secondSpace, guest, "GUEST", "2025-01-01");
        UUID firstTask = createAssignedTask(firstSpace, coOwner);
        UUID secondTask = createAssignedTask(secondSpace, account);
        var start = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> deleteConcurrently(account, start));
            var second = pool.submit(() -> deleteConcurrently(coOwner, start));
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        }
        assertFalse(userExists(account));
        assertFalse(userExists(coOwner));
        assertEquals("OWNER", role(firstSpace, guest));
        assertEquals("OWNER", role(secondSpace, guest));
        assertPreserved(firstSpace, guest, firstTask);
        assertPreserved(secondSpace, guest, secondTask);
    }

    private void assertPreserved(UUID space, UUID viewer, UUID task) {
        var saved = reading.get(space, viewer, task);
        assertNull(saved.creatorId());
        assertNull(saved.assigneeId());
        assertNull(saved.assignmentSource());
        var events = history.list(space, viewer, task, 0, 20).getContent();
        assertEquals(2, events.size());
        assertEquals("CREATED", events.getFirst().kind());
        assertEquals("UPDATED", events.getLast().kind());
        assertNull(events.getFirst().actorId());
        assertNull(events.getLast().actorId());
        assertNull(events.getLast().changedFields().get("assigneeId").get("new"));
    }

    private void deleteConcurrently(UUID userId, CountDownLatch start) {
        transactions.executeWithoutResult(
                status -> {
                    lockForReauthentication(userId);
                    start.countDown();
                    await(start);
                    workflow.deleteAfterReauthentication(userId, accountRecord());
                });
    }

    private void deleteAccount(UUID userId, AccountRecord accountRecord) {
        transactions.executeWithoutResult(
                status -> {
                    lockForReauthentication(userId);
                    workflow.deleteAfterReauthentication(userId, accountRecord);
                });
    }

    private void lockForReauthentication(UUID userId) {
        assertEquals(
                userId,
                jdbc.queryForObject(
                        "SELECT id FROM users WHERE id=? FOR NO KEY UPDATE", UUID.class, userId));
    }

    private AccountRecord accountRecord() {
        return new AccountRecord() {
            @Override
            public void lockForDeletion(UUID userId) {
                assertEquals(
                        userId,
                        jdbc.queryForObject(
                                "SELECT id FROM users WHERE id=? FOR UPDATE", UUID.class, userId));
            }

            @Override
            public void delete(UUID userId) {
                assertEquals(1, jdbc.update("DELETE FROM users WHERE id=?", userId));
            }
        };
    }

    private UUID addUser() {
        return addUser(UUID.randomUUID());
    }

    private UUID addUser(UUID userId) {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        jdbc.update(
                "INSERT INTO users(id,username,display_name,email,password_hash) VALUES (?,?,?,?,?)",
                userId,
                username,
                "Workflow fixture",
                username + "@example.com",
                "hash");
        return userId;
    }

    private UUID createSpace(UUID owner) {
        return spaces.create(owner, UUID.randomUUID(), "Account workflow fixture").id();
    }

    private UUID createAssignedTask(UUID space, UUID userId) {
        return tasks.create(
                space, userId, new CreateTask("Task", null, null, null, null, userId, false));
    }

    private void addMembership(UUID space, UUID userId, String role, String joinedAt) {
        jdbc.update(
                "INSERT INTO space_memberships(space_id,user_id,role,joined_at) VALUES (?,?,?::space_role,?::timestamptz)",
                space,
                userId,
                role,
                joinedAt + "T00:00:00Z");
    }

    private String role(UUID space, UUID userId) {
        return jdbc
                .queryForList(
                        "SELECT role::text FROM space_memberships WHERE space_id=? AND user_id=?",
                        String.class,
                        space,
                        userId)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private boolean userExists(UUID userId) {
        return jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM users WHERE id=?)", Boolean.class, userId);
    }

    private boolean spaceExists(UUID space) {
        return jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM spaces WHERE id=?)", Boolean.class, space);
    }

    private void await(CountDownLatch latch) {
        try {
            assertTrue(
                    latch.await(10, TimeUnit.SECONDS), "Timed out waiting for concurrent workflow");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError(ex);
        }
    }
}
