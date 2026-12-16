package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.util.List;

public record RegisterRequest(
        String username,
        String displayName,
        String email,
        String password,
        List<FieldValidationException.Violation> violations) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static RegisterRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "username", "displayName", "email", "password");
        return new RegisterRequest(
                fields.get("username"),
                fields.get("displayName"),
                fields.get("email"),
                fields.get("password"),
                fields.violations());
    }

    public void validate() {
        RequestFields.validate(violations);
    }
}
