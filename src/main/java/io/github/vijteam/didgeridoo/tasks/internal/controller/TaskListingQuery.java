package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskSearch;

import org.springframework.util.MultiValueMap;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

record TaskListingQuery(View view, TaskSearch filter) {
    private static final Set<String> ALLOWED =
            Set.of(
                    "page",
                    "size",
                    "view",
                    "q",
                    "sort",
                    "assigneeId",
                    "statusId",
                    "tagId",
                    "tagIds",
                    "deadlineFrom",
                    "deadlineUntil",
                    "deadlinePeriod",
                    "zoneId");

    static TaskListingQuery parse(MultiValueMap<String, String> query, Instant now) {
        TaskQueryParameters.validate(query, ALLOWED);
        var view = value(query, "view", View.class, View.BACKLOG);
        var defaultOrder =
                switch (view) {
                    case BACKLOG -> TaskSearch.Order.CREATED;
                    case KANBAN -> TaskSearch.Order.STATUS;
                    case CALENDAR -> TaskSearch.Order.DEADLINE;
                };
        var order = value(query, "sort", TaskSearch.Order.class, defaultOrder);
        var bounds = deadlineBounds(query, now);
        var filter =
                new TaskSearch(
                        query.getFirst("q"),
                        uuid(query, "assigneeId"),
                        uuid(query, "statusId"),
                        bounds.from(),
                        bounds.until(),
                        order,
                        tags(query),
                        view == View.CALENDAR);
        return new TaskListingQuery(view, filter);
    }

    private static Bounds deadlineBounds(MultiValueMap<String, String> query, Instant now) {
        var period = value(query, "deadlinePeriod", Period.class, null);
        String zone = query.getFirst("zoneId");
        if (period == null) {
            if (zone != null) {
                throw new TaskValidationException("zoneId requires deadlinePeriod");
            }
            return new Bounds(instant(query, "deadlineFrom"), instant(query, "deadlineUntil"));
        }
        if (query.containsKey("deadlineFrom")
                || query.containsKey("deadlineUntil")
                || zone == null) {
            throw new TaskValidationException(
                    "Use deadlinePeriod with zoneId or explicit deadline bounds");
        }
        ZoneId zoneId;
        try {
            zoneId = ZoneId.of(zone);
        } catch (DateTimeException failure) {
            throw invalid("zoneId");
        }
        var date = now.atZone(zoneId).toLocalDate();
        if (period == Period.WEEK) {
            date = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        }
        var end = date.plusDays(period == Period.WEEK ? 7 : 1);
        return new Bounds(
                date.atStartOfDay(zoneId).toInstant(), end.atStartOfDay(zoneId).toInstant());
    }

    private static List<UUID> tags(MultiValueMap<String, String> query) {
        var tagId = uuid(query, "tagId");
        var tagIds = query.getFirst("tagIds");
        if (tagIds == null) {
            return tagId == null ? List.of() : List.of(tagId);
        }
        if (tagId != null) {
            throw new TaskValidationException("Use one of tagId and tagIds");
        }
        return Arrays.stream(tagIds.split(",", -1))
                .map(id -> TaskRequestParser.parseUuid(id, "tagIds"))
                .toList();
    }

    private static UUID uuid(MultiValueMap<String, String> query, String field) {
        String raw = query.getFirst(field);
        return raw == null ? null : TaskRequestParser.parseUuid(raw, field);
    }

    private static Instant instant(MultiValueMap<String, String> query, String field) {
        String raw = query.getFirst(field);
        try {
            return raw == null ? null : OffsetDateTime.parse(raw).toInstant();
        } catch (DateTimeException failure) {
            throw invalid(field);
        }
    }

    private static <E extends Enum<E>> E value(
            MultiValueMap<String, String> query, String field, Class<E> type, E defaultValue) {
        String raw = query.getFirst(field);
        try {
            return raw == null ? defaultValue : Enum.valueOf(type, raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw invalid(field);
        }
    }

    private static FieldValidationException invalid(String field) {
        return new FieldValidationException(
                field, FieldErrorCode.INVALID_FORMAT, "Invalid query parameter");
    }

    enum View {
        BACKLOG,
        KANBAN,
        CALENDAR
    }

    private enum Period {
        TODAY,
        WEEK
    }

    private record Bounds(Instant from, Instant until) {}
}
