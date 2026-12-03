package io.github.vijteam.didgeridoo.identity.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarUrls;
import io.github.vijteam.didgeridoo.identity.internal.model.User;

import java.util.UUID;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record UserResponse(
        UUID id, String username, String displayName, String email, String avatarUrl) {
    public static UserResponse from(User user, AvatarUrls urls) {
        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getEmail(),
                urls.forUser(user.getId(), user.getAvatarStorageKey()));
    }
}
