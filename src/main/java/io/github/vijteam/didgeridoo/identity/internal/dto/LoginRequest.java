package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.util.List;

public record LoginRequest(
        String identifier,
        String password,
        List<FieldValidationException.Violation> violations) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static LoginRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "identifier", "password");
        return new LoginRequest(
                fields.get("identifier"),
                fields.get("password"),
                fields.violations());
    }

    public void validate() {
        RequestFields.validate(violations);
    }
}
