package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

public record ChangeDisplayNameRequest(String displayName) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ChangeDisplayNameRequest fromJson(Object body) {
        var fields = RequestFields.read(body, "displayName");
        return new ChangeDisplayNameRequest(fields.get("displayName"));
    }
}
