package io.github.vijteam.didgeridoo.tasks.internal.service;

import io.github.vijteam.didgeridoo.tasks.internal.error.TaskAccessException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskDependencyException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskNotFoundException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.model.Task;
import io.github.vijteam.didgeridoo.tasks.internal.model.TaskChange;
import io.github.vijteam.didgeridoo.tasks.internal.repository.TaskChangeRepository;
import io.github.vijteam.didgeridoo.tasks.internal.repository.TaskRepository;
import io.github.vijteam.didgeridoo.tasks.internal.repository.TaskStatusRepository;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@Service
@Transactional
public class TaskEditingService {
    private final TaskRepository tasks;
    private final TaskStatusRepository statuses;
    private final TaskChangeRepository changes;
    private final ObjectProvider<TaskSpaceAccess> access;
    private final TaskSnapshots snapshots;
    private final TaskTagService tags;

    public TaskEditingService(
            TaskRepository tasks,
            TaskStatusRepository statuses,
            TaskChangeRepository changes,
            ObjectProvider<TaskSpaceAccess> access,
            TaskTagService tags,
            TaskSnapshots snapshots) {
        this.tasks = tasks;
        this.statuses = statuses;
        this.changes = changes;
        this.access = access;
        this.snapshots = snapshots;
        this.tags = tags;
    }

    /** actorId comes from the authenticated caller; this is not a PATCH contract. */
    public TaskView edit(UUID spaceId, UUID actorId, UUID taskId, EditTask command) {
        if (command == null) {
            throw new TaskValidationException("command is required");
        }
        return update(spaceId, actorId, taskId, task -> command, null, false);
    }

    /** Merges only supplied fields after locking the current task inside this transaction. */
    public TaskView patch(UUID spaceId, UUID actorId, UUID taskId, TaskPatch patch) {
        if (patch == null) {
            throw new TaskValidationException("patch is required");
        }
        return update(
                spaceId,
                actorId,
                taskId,
                patch::applyTo,
                patch.tagIds(),
                patch.assigneeCanEdit() != null);
    }

    private TaskView update(
            UUID spaceId,
            UUID actorId,
            UUID taskId,
            Function<Task, EditTask> merge,
            List<UUID> tagIds,
            boolean patchesPermission) {
        if (spaceId == null || actorId == null || taskId == null) {
            throw new TaskValidationException("spaceId, actorId and taskId are required");
        }
        TaskSpaceAccess membership = access.getIfAvailable();
        if (membership == null) {
            throw new TaskDependencyException(
                    TaskDependencyException.Reason.SPACES_UNAVAILABLE,
                    "Spaces access adapter is not configured");
        }
        membership.lockSpaceForMember(spaceId, actorId);
        statuses.lockInitialForRead(spaceId);
        TaskSpaceAccess.Role role = membership.roleOf(spaceId, actorId);
        if (role == null) {
            throw new TaskAccessException(
                    TaskAccessException.Reason.NOT_MEMBER, "Space membership is required");
        }
        if (role != TaskSpaceAccess.Role.MEMBER && role != TaskSpaceAccess.Role.OWNER) {
            throw new TaskAccessException("Task editing is not allowed");
        }
        Task task =
                tasks.findForUpdateByIdAndSpaceId(taskId, spaceId)
                        .orElseThrow(() -> new TaskNotFoundException("Task not found"));
        boolean manages = role == TaskSpaceAccess.Role.OWNER || actorId.equals(task.getCreatorId());
        if (!canEdit(task, actorId, role)) {
            throw new TaskAccessException("Task editing is not allowed");
        }
        EditTask command = merge.apply(task);
        boolean canEdit =
                command.assigneeCanEdit() == null
                        ? task.isAssigneeCanEdit()
                        : command.assigneeCanEdit();
        if (!manages && (patchesPermission || canEdit != task.isAssigneeCanEdit())) {
            throw new TaskAccessException(
                    "Only the creator or owner can change editing permission");
        }
        var before = TaskChange.snapshot(task);
        task.updateDetails(
                command.title(),
                command.description(),
                command.deadline(),
                command.priority(),
                canEdit);
        TaskChange change = TaskChange.updated(task, actorId, before);
        if (tagIds != null) {
            tags.replaceLocked(task, tagIds, change);
        }
        if (change.hasChanges()) {
            tasks.saveAndFlush(task);
            changes.saveAndFlush(change);
        }
        return snapshots.view(task);
    }

    static boolean canEdit(Task task, UUID actorId, TaskSpaceAccess.Role role) {
        return role == TaskSpaceAccess.Role.OWNER
                || (role == TaskSpaceAccess.Role.MEMBER
                        && (actorId.equals(task.getCreatorId())
                                || (actorId.equals(task.getAssigneeId())
                                        && task.isAssigneeCanEdit())));
    }
}
