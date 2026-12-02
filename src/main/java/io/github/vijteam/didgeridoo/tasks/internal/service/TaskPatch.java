package io.github.vijteam.didgeridoo.tasks.internal.service;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.model.Task;
import io.github.vijteam.didgeridoo.tasks.internal.model.TaskPriority;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Internal command, not a JSON DTO: null field means omitted; Field.of(null) means clear. */
public record TaskPatch(
        Field<String> title,
        Field<String> description,
        Field<Instant> deadline,
        Field<TaskPriority> priority,
        Field<Boolean> assigneeCanEdit,
        List<UUID> tagIds) {
    public TaskPatch(
            Field<String> title,
            Field<String> description,
            Field<Instant> deadline,
            Field<TaskPriority> priority,
            Field<Boolean> assigneeCanEdit) {
        this(title, description, deadline, priority, assigneeCanEdit, null);
    }

    public TaskPatch {
        if (title == null
                && description == null
                && deadline == null
                && priority == null
                && assigneeCanEdit == null
                && tagIds == null) {
            throw new TaskValidationException("At least one field is required");
        }
        requireNonNullValue(title, "title");
        requireNonNullValue(priority, "priority");
        requireNonNullValue(assigneeCanEdit, "assigneeCanEdit");
        if (tagIds != null) {
            tagIds = List.copyOf(tagIds);
        }
    }

    private static void requireNonNullValue(Field<?> field, String name) {
        if (field != null && field.value() == null) {
            throw new FieldValidationException(
                    name, FieldErrorCode.REQUIRED, "Field cannot be null");
        }
    }

    EditTask applyTo(Task task) {
        return new EditTask(
                title == null ? task.getTitle() : title.value(),
                description == null ? task.getDescription() : description.value(),
                deadline == null ? task.getDeadline() : deadline.value(),
                priority == null ? task.getPriority() : priority.value(),
                assigneeCanEdit == null ? null : assigneeCanEdit.value());
    }

    public record Field<T>(T value) {
        public static <T> Field<T> of(T value) {
            return new Field<>(value);
        }
    }
}
