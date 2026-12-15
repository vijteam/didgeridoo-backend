package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

public record ChangeUsernameRequest(String username) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ChangeUsernameRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "username");
        return new ChangeUsernameRequest(fields.get("username"));
    }
}
