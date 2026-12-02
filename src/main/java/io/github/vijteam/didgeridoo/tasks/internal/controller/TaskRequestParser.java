package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.model.TaskPriority;
import io.github.vijteam.didgeridoo.tasks.internal.service.CreateTask;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskPatch;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tasks-local JSON boundary. Does not configure shared Jackson or expose write endpoints. */
@Component
public class TaskRequestParser {
    private static final Set<String> CONTENT =
            Set.of("title", "description", "deadline", "priority", "assigneeCanEdit", "tagIds");
    private static final Set<String> CREATE =
            Set.of(
                    "title",
                    "description",
                    "deadline",
                    "priority",
                    "assigneeCanEdit",
                    "statusId",
                    "assigneeId",
                    "tagIds");
    private final JsonMapper mapper =
            JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    public CreateTask create(String body) {
        JsonNode root = object(body, CREATE);
        return new CreateTask(
                string(root, "title", false),
                string(root, "description", true),
                deadline(root),
                root.has("priority") ? priority(root) : null,
                root.has("statusId") ? uuid(root, "statusId", false) : null,
                uuid(root, "assigneeId", true),
                root.has("assigneeCanEdit") && permission(root),
                root.has("tagIds") ? uuidList(root, "tagIds") : List.of());
    }

    public TaskPatch patch(String body) {
        JsonNode root = object(body, CONTENT);
        return new TaskPatch(
                root.has("title") ? TaskPatch.Field.of(string(root, "title", false)) : null,
                root.has("description")
                        ? TaskPatch.Field.of(string(root, "description", true))
                        : null,
                root.has("deadline") ? TaskPatch.Field.of(deadline(root)) : null,
                root.has("priority") ? TaskPatch.Field.of(priority(root)) : null,
                root.has("assigneeCanEdit") ? TaskPatch.Field.of(permission(root)) : null,
                root.has("tagIds") ? uuidList(root, "tagIds") : null);
    }

    public UUID status(String body) {
        return uuid(object(body, Set.of("statusId")), "statusId", false);
    }

    UUID assignee(String body) {
        return uuid(object(body, Set.of("assigneeId")), "assigneeId", false);
    }

    String name(String body) {
        return string(object(body, Set.of("name")), "name", false);
    }

    List<UUID> order(String body) {
        return uuidList(object(body, Set.of("orderedIds")), "orderedIds");
    }

    private List<UUID> uuidList(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isArray()) {
            throw new FieldValidationException(
                    field, FieldErrorCode.INVALID_TYPE, "Expected an array of UUIDs");
        }
        List<UUID> ids = new ArrayList<>();
        for (JsonNode element : value) {
            if (!element.isTextual()) {
                throw invalid(field);
            }
            ids.add(parseUuid(element.asString(), field));
        }
        return List.copyOf(ids);
    }

    public void claim(String body) {
        object(body, Set.of());
    }

    private JsonNode object(String body, Set<String> allowed) {
        if (body == null || body.isBlank()) {
            throw new TaskMalformedJsonException();
        }
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (JacksonException failure) {
            throw new TaskMalformedJsonException();
        }
        if (root == null || root.isMissingNode()) {
            throw new TaskMalformedJsonException();
        }
        if (!root.isObject()) {
            throw new TaskValidationException("Request must be an object");
        }
        for (String name : root.propertyNames()) {
            if (!allowed.contains(name)) {
                throw new FieldValidationException(
                        name, FieldErrorCode.UNKNOWN_FIELD, "Unknown request field");
            }
        }
        return root;
    }

    private String string(JsonNode root, String field, boolean nullable) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull()) {
            if (nullable) {
                return null;
            }
            throw new FieldValidationException(field, FieldErrorCode.REQUIRED, "Field is required");
        }
        if (!value.isTextual()) {
            throw new FieldValidationException(
                    field, FieldErrorCode.INVALID_TYPE, "Expected a string");
        }
        return value.asString();
    }

    private boolean permission(JsonNode root) {
        JsonNode value = root.get("assigneeCanEdit");
        if (value == null || !value.isBoolean()) {
            throw new FieldValidationException(
                    "assigneeCanEdit",
                    value == null || value.isNull()
                            ? FieldErrorCode.REQUIRED
                            : FieldErrorCode.INVALID_TYPE,
                    "Expected a boolean");
        }
        return value.booleanValue();
    }

    private UUID uuid(JsonNode root, String field, boolean nullable) {
        String value = string(root, field, nullable);
        if (value == null) {
            return null;
        }
        return parseUuid(value, field);
    }

    static UUID parseUuid(String value, String field) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) {
                throw invalid(field);
            }
            return id;
        } catch (IllegalArgumentException failure) {
            throw invalid(field);
        }
    }

    private TaskPriority priority(JsonNode root) {
        String value = string(root, "priority", false);
        try {
            return TaskPriority.valueOf(value);
        } catch (IllegalArgumentException failure) {
            throw invalid("priority");
        }
    }

    private Instant deadline(JsonNode root) {
        String value = string(root, "deadline", true);
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException failure) {
            throw invalid("deadline");
        }
    }

    private static FieldValidationException invalid(String field) {
        return new FieldValidationException(
                field, FieldErrorCode.INVALID_FORMAT, "Invalid or unknown request field");
    }
}
