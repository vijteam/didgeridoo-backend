package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

final class IdentityRequest {

    private IdentityRequest() {}

    static void validate(JsonNode body, List<String> fields) {
        if (!body.isObject()) {
            throw new FieldValidationException(
                    "body", FieldErrorCode.INVALID_TYPE, "Expected a JSON object");
        }
        List<FieldValidationException.Violation> violations = new ArrayList<>();
        for (String field : fields) {
            JsonNode value = body.get(field);
            if (value == null || value.isNull()) {
                violations.add(
                        new FieldValidationException.Violation(
                                field, FieldErrorCode.REQUIRED, "Field is required"));
            } else if (!value.isTextual()) {
                violations.add(
                        new FieldValidationException.Violation(
                                field, FieldErrorCode.INVALID_TYPE, "Expected a string"));
            }
        }
        if (!violations.isEmpty()) {
            throw new FieldValidationException(violations);
        }
    }

}
