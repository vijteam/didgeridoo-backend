package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;
import io.github.vijteam.didgeridoo.tasks.internal.error.TaskValidationException;

import org.springframework.util.MultiValueMap;

import java.util.Set;

final class TaskQueryParameters {
    private TaskQueryParameters() {}

    static void validate(MultiValueMap<String, String> query, Set<String> allowed) {
        query.forEach(
                (field, values) -> {
                    if (!allowed.contains(field)
                            || values.size() != 1
                            || values.getFirst().isBlank()) {
                        throw new FieldValidationException(
                                field,
                                FieldErrorCode.INVALID_FORMAT,
                                "Unknown, empty or repeated query parameter");
                    }
                });
    }

    static void requireConfirmation(MultiValueMap<String, String> query) {
        validate(query, Set.of("confirm"));
        if (!"true".equals(query.getFirst("confirm"))) {
            throw new TaskValidationException("Confirm deletion with confirm=true");
        }
    }

    static long affectedCount(MultiValueMap<String, String> query) {
        validate(query, Set.of("affectedCount"));
        try {
            return Long.parseLong(query.getFirst("affectedCount"));
        } catch (NumberFormatException failure) {
            throw new TaskValidationException("Confirm deletion with affectedCount");
        }
    }
}
