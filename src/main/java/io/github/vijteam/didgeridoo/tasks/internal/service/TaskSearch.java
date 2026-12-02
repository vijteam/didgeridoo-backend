package io.github.vijteam.didgeridoo.tasks.internal.service;

import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TaskSearch(
        String text,
        UUID assigneeId,
        UUID statusId,
        Instant from,
        Instant until,
        Order order,
        List<UUID> tagIds,
        boolean scheduledOnly) {
    public TaskSearch(
            String text, UUID assigneeId, UUID statusId, Instant from, Instant until, Order order) {
        this(text, assigneeId, statusId, from, until, order, List.of(), false);
    }

    public TaskSearch(
            String text,
            UUID assigneeId,
            UUID statusId,
            Instant from,
            Instant until,
            Order order,
            UUID tagId) {
        this(
                text,
                assigneeId,
                statusId,
                from,
                until,
                order,
                tagId == null ? List.of() : List.of(tagId),
                false);
    }

    public TaskSearch {
        if (from != null && until != null && !from.isBefore(until)) {
            throw new TaskValidationException("Deadline start must be before the end");
        }
        tagIds = List.copyOf(tagIds);
    }

    public enum Order {
        CREATED,
        DEADLINE,
        STATUS
    }
}
