package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.util.List;

public record ChangeUsernameRequest(
        String username,
        List<FieldValidationException.Violation> violations) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ChangeUsernameRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "username");
        return new ChangeUsernameRequest(fields.get("username"), fields.violations());
    }

    public void validate() {
        RequestFields.validate(violations);
    }
}
