package io.github.vijteam.didgeridoo.identity.internal.dto;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

record RequestFields(
        Map<String, String> fields, List<FieldValidationException.Violation> violations) {

    static RequestFields read(Object body, String... names) {
        if (!(body instanceof Map<?, ?> values)) {
            return new RequestFields(
                    Map.of(),
                    List.of(
                            new FieldValidationException.Violation(
                                    "body",
                                    FieldErrorCode.INVALID_TYPE,
                                    "Expected a JSON object")));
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
        return new RequestFields(Map.copyOf(fields), List.copyOf(violations));
    }

    String get(String name) {
        return fields.get(name);
    }

    static void validate(List<FieldValidationException.Violation> violations) {
        if (!violations.isEmpty()) {
            throw new FieldValidationException(violations);
        }
    }
}
