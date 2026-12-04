package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class IdentityRequest {
    private static final Pattern SIX_DIGITS = Pattern.compile("[0-9]{6}");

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

    static String code(JsonNode body) {
        String code = body.get("code").asString();
        if (!SIX_DIGITS.matcher(code).matches()) {
            throw new FieldValidationException(
                    "code", FieldErrorCode.INVALID_FORMAT, "Код должен содержать шесть цифр");
        }
        return code;
    }
}
