package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

public record LoginRequest(String identifier, String password) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static LoginRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "identifier", "password");
        return new LoginRequest(fields.get("identifier"), fields.get("password"));
    }
}
