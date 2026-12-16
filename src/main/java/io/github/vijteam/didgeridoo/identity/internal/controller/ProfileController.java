package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarUrls;
import io.github.vijteam.didgeridoo.identity.internal.dto.ChangeDisplayNameRequest;
import io.github.vijteam.didgeridoo.identity.internal.dto.ChangeUsernameRequest;
import io.github.vijteam.didgeridoo.identity.internal.dto.UserResponse;
import io.github.vijteam.didgeridoo.identity.internal.service.ProfileService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
            @AuthenticationPrincipal UUID userId, @RequestBody ChangeUsernameRequest request) {
        request.validate();
        return UserResponse.from(profiles.changeUsername(userId, request.username()), avatarUrls);
    }

    @PatchMapping(value = "/profiles/me", consumes = "application/json")
    public UserResponse changeDisplayName(
            @AuthenticationPrincipal UUID userId, @RequestBody ChangeDisplayNameRequest request) {
        request.validate();
        return UserResponse.from(
                profiles.changeDisplayName(userId, request.displayName()), avatarUrls);
    }
}
