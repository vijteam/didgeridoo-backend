package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.util.List;

public record ChangeDisplayNameRequest(
        String displayName,
        List<FieldValidationException.Violation> violations) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ChangeDisplayNameRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "displayName");
        return new ChangeDisplayNameRequest(fields.get("displayName"), fields.violations());
    }

    public void validate() {
        RequestFields.validate(violations);
    }
}
