package io.github.vijteam.didgeridoo.tasks.internal.service;

import io.github.vijteam.didgeridoo.tasks.internal.error.TaskAccessException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskDependencyException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskNotFoundException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.model.StatusKind;
import io.github.vijteam.didgeridoo.tasks.internal.model.TaskStatus;
import io.github.vijteam.didgeridoo.tasks.internal.repository.TaskRepository;
import io.github.vijteam.didgeridoo.tasks.internal.repository.TaskStatusRepository;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class TaskReadingService {
    private final TaskRepository tasks;
    private final TaskStatusRepository statuses;
    private final TaskSnapshots snapshots;
    private final ObjectProvider<TaskSpaceAccess> access;

    public TaskReadingService(
            TaskRepository tasks,
            ObjectProvider<TaskSpaceAccess> access,
            TaskStatusRepository statuses,
            TaskSnapshots snapshots) {
        this.tasks = tasks;
        this.access = access;
        this.statuses = statuses;
        this.snapshots = snapshots;
    }

    /** actorId must come from the authenticated caller. */
    public TaskView get(UUID spaceId, UUID actorId, UUID taskId) {
        if (taskId == null) {
            throw new TaskValidationException("taskId is required");
        }
        requireMembership(spaceId, actorId);
        return tasks.findByIdAndSpaceId(taskId, spaceId)
                .map(snapshots::view)
                .orElseThrow(() -> new TaskNotFoundException("Task not found"));
    }

    public Page<TaskView> list(UUID spaceId, UUID actorId, int page, int size) {
        validatePage(page, size);
        requireMembership(spaceId, actorId);
        var result =
                tasks.findAllBySpaceId(
                        spaceId, PageRequest.of(page, size, Sort.by("createdAt", "id")));
        return snapshots.views(result);
    }

    public Page<TaskView> search(
            UUID spaceId, UUID actorId, TaskSearch filter, int page, int size) {
        validatePage(page, size);
        requireMembership(spaceId, actorId);
        return searchSpaces(List.of(spaceId), filter, PageRequest.of(page, size));
    }

    public Page<TaskView> searchAll(UUID actorId, TaskSearch filter, int page, int size) {
        validatePage(page, size);
        if (actorId == null) {
            throw new TaskValidationException("actorId is required");
        }
        var spaceIds = membership().spacesForUser(actorId);
        return searchSpaces(spaceIds, filter, PageRequest.of(page, size));
    }

    public Board board(UUID spaceId, UUID actorId, TaskSearch filter, int page, int size) {
        var result = search(spaceId, actorId, filter, page, size);
        var taskIdsByStatus =
                result.stream()
                        .collect(
                                Collectors.groupingBy(
                                        TaskView::statusId,
                                        Collectors.mapping(TaskView::id, Collectors.toList())));
        var columns =
                statuses.findAllBySpaceIdOrderByPositionAsc(spaceId).stream()
                        .map(
                                status ->
                                        new Column(
                                                status.getId().toString(),
                                                status.getName(),
                                                taskIdsByStatus.getOrDefault(
                                                        status.getId(), List.of())))
                        .toList();
        return new Board(result, columns);
    }

    public Board boardAll(UUID actorId, TaskSearch filter, int page, int size) {
        var result = searchAll(actorId, filter, page, size);
        var statusIds = result.stream().map(TaskView::statusId).collect(Collectors.toSet());
        var completedStatusIds =
                statuses.findAllById(statusIds).stream()
                        .filter(status -> status.getKind() == StatusKind.FINAL)
                        .map(TaskStatus::getId)
                        .collect(Collectors.toSet());
        Map<Boolean, List<UUID>> taskIds =
                result.stream()
                        .collect(
                                Collectors.partitioningBy(
                                        task -> completedStatusIds.contains(task.statusId()),
                                        Collectors.mapping(TaskView::id, Collectors.toList())));
        return new Board(
                result,
                List.of(
                        new Column("OPEN", "Не выполнено", taskIds.get(false)),
                        new Column("DONE", "Выполнено", taskIds.get(true))));
    }

    public record Board(Page<TaskView> tasks, List<Column> columns) {}

    public record Column(String key, String name, List<UUID> taskIds) {}

    private Page<TaskView> searchSpaces(List<UUID> spaceIds, TaskSearch filter, PageRequest page) {
        if (filter == null) {
            throw new TaskValidationException("Search filters are required");
        }
        if (spaceIds.isEmpty()) {
            return Page.empty(page);
        }
        var order = filter.order() == null ? TaskSearch.Order.CREATED : filter.order();
        var tagIds = filter.tagIds().stream().distinct().toList();
        var result =
                tasks.search(
                        spaceIds,
                        searchPattern(filter.text()),
                        filter.assigneeId(),
                        filter.statusId(),
                        tagIds.isEmpty() ? List.of(new UUID(0, 0)) : tagIds,
                        tagIds.size(),
                        filter.scheduledOnly(),
                        filter.from() != null,
                        filter.from(),
                        filter.until() != null,
                        filter.until(),
                        order.name(),
                        page);
        return snapshots.views(result);
    }

    private String searchPattern(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new TaskValidationException(
                    "page must be non-negative and size must be between 1 and 100");
        }
    }

    private void requireMembership(UUID spaceId, UUID actorId) {
        if (spaceId == null || actorId == null) {
            throw new TaskValidationException("spaceId and actorId are required");
        }
        if (membership().roleOf(spaceId, actorId) == null) {
            throw new TaskAccessException(
                    TaskAccessException.Reason.NOT_MEMBER, "Task reading is not allowed");
        }
    }

    private TaskSpaceAccess membership() {
        TaskSpaceAccess membership = access.getIfAvailable();
        if (membership == null) {
            throw new TaskDependencyException(
                    TaskDependencyException.Reason.SPACES_UNAVAILABLE,
                    "Spaces access adapter is not configured");
        }
        return membership;
    }
}
