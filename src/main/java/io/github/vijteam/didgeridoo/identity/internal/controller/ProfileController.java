package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarUrls;
import io.github.vijteam.didgeridoo.identity.internal.dto.UserResponse;
import io.github.vijteam.didgeridoo.identity.internal.service.ProfileService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ProfileController {
    private final ProfileService profiles;
    private final AvatarUrls avatarUrls;

    public ProfileController(ProfileService profiles, AvatarUrls avatarUrls) {
        this.profiles = profiles;
        this.avatarUrls = avatarUrls;
    }

    @GetMapping("/users/me")
    public UserResponse current(@AuthenticationPrincipal UUID userId) {
        return UserResponse.from(profiles.current(userId), avatarUrls);
    }

    @PatchMapping(value = "/users/me/username", consumes = "application/json")
    public UserResponse changeUsername(
            @AuthenticationPrincipal UUID userId, @RequestBody JsonNode body) {
        IdentityRequest.validate(body, List.of("username", "password"));
        return UserResponse.from(
                profiles.changeUsername(
                        userId, body.get("username").asString(), body.get("password").asString()),
                avatarUrls);
    }

    @PatchMapping(value = "/profiles/me", consumes = "application/json")
    public UserResponse changeDisplayName(
            @AuthenticationPrincipal UUID userId, @RequestBody JsonNode body) {
        IdentityRequest.validate(body, List.of("displayName"));
        return UserResponse.from(
                profiles.changeDisplayName(userId, body.get("displayName").asString()), avatarUrls);
    }
}
