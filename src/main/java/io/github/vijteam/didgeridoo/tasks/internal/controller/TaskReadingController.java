package io.github.vijteam.didgeridoo.tasks.internal.controller;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.github.vijteam.didgeridoo.spaces.api.SpaceActorResolver;
import io.github.vijteam.didgeridoo.tasks.internal.dto.TaskPageResponse;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskChangeView;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskHistoryService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskReadingService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskView;

import org.springframework.data.domain.Page;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
public class TaskReadingController {
    private static final String SPACE_TASKS = "/api/v1/spaces/{spaceId}/tasks";
    private final TaskReadingService reading;
    private final TaskHistoryService history;
    private final SpaceActorResolver actors;

    public TaskReadingController(
            TaskReadingService reading, TaskHistoryService history, SpaceActorResolver actors) {
        this.reading = reading;
        this.history = history;
        this.actors = actors;
    }

    @GetMapping(SPACE_TASKS + "/{taskId}")
    public TaskView get(
            @PathVariable UUID spaceId,
            @PathVariable UUID taskId,
            @RequestParam MultiValueMap<String, String> query,
            Principal principal) {
        UUID actor = actors.requireUser(principal);
        TaskQueryParameters.validate(query, Set.of());
        return reading.get(spaceId, actor, taskId);
    }

    @GetMapping(SPACE_TASKS)
    public TaskListResponse list(
            @PathVariable UUID spaceId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> query,
            Principal principal) {
        UUID actor = actors.requireUser(principal);
        validatePage(page, size);
        var listing = TaskListingQuery.parse(query, Instant.now());
        if (listing.view() == TaskListingQuery.View.KANBAN) {
            var board = reading.board(spaceId, actor, listing.filter(), page, size);
            return TaskListResponse.from(board.tasks(), board.columns());
        }
        if (Set.of("page", "size").containsAll(query.keySet())) {
            return TaskListResponse.from(reading.list(spaceId, actor, page, size), null);
        }
        return TaskListResponse.from(
                reading.search(spaceId, actor, listing.filter(), page, size), null);
    }

    @GetMapping("/api/v1/tasks")
    public TaskListResponse listAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> query,
            Principal principal) {
        UUID actor = actors.requireUser(principal);
        validatePage(page, size);
        var listing = TaskListingQuery.parse(query, Instant.now());
        if (listing.view() == TaskListingQuery.View.KANBAN) {
            var board = reading.boardAll(actor, listing.filter(), page, size);
            return TaskListResponse.from(board.tasks(), board.columns());
        }
        return TaskListResponse.from(reading.searchAll(actor, listing.filter(), page, size), null);
    }

    @GetMapping(SPACE_TASKS + "/{taskId}/changes")
    public TaskPageResponse<TaskChangeView> changes(
            @PathVariable UUID spaceId,
            @PathVariable UUID taskId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> query,
            Principal principal) {
        UUID actor = actors.requireUser(principal);
        TaskQueryParameters.validate(query, Set.of("page", "size"));
        validatePage(page, size);
        return response(history.list(spaceId, actor, taskId, page, size));
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new TaskValidationException("Invalid pagination");
        }
    }

    private static <T> TaskPageResponse<T> response(Page<T> page) {
        return new TaskPageResponse<>(
                page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }

    record TaskListResponse(
            List<TaskView> items,
            int page,
            int size,
            long totalElements,
            @JsonInclude(JsonInclude.Include.NON_NULL) List<TaskReadingService.Column> columns) {
        static TaskListResponse from(Page<TaskView> page, List<TaskReadingService.Column> columns) {
            return new TaskListResponse(
                    page.getContent(),
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    columns);
        }
    }
}
