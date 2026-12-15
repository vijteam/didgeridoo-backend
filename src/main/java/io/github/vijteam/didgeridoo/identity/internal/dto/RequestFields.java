package io.github.vijteam.didgeridoo.identity.internal.dto;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

final class RequestFields {
    private RequestFields() {}

    static Map<String, String> read(Object body, String... names) {
        if (!(body instanceof Map<?, ?> values)) {
            throw new FieldValidationException(
                    "body", FieldErrorCode.INVALID_TYPE, "Expected a JSON object");
        }

        var fields = new HashMap<String, String>();
        var violations = new ArrayList<FieldValidationException.Violation>();
        for (String name : names) {
            Object value = values.get(name);
            if (value == null) {
                violations.add(
                        new FieldValidationException.Violation(
                                name, FieldErrorCode.REQUIRED, "Field is required"));
            } else if (value instanceof String text) {
                fields.put(name, text);
            } else {
                violations.add(
                        new FieldValidationException.Violation(
                                name, FieldErrorCode.INVALID_TYPE, "Expected a string"));
            }
        }
        if (!violations.isEmpty()) {
            throw new FieldValidationException(violations);
        }
        return fields;
    }
}
