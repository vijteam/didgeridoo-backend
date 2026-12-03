package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.identity.api.UserDirectory;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;

@Component
final class SessionTaskActorResolver implements TaskActorResolver {
    private final UserDirectory users;

    SessionTaskActorResolver(UserDirectory users) {
        this.users = users;
    }

    @Override
    public UUID resolve(Principal principal) {
        if (principal instanceof Authentication authentication
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof UUID userId) {
            return users.findById(userId).map(user -> user.id()).orElse(null);
        }
        return null;
    }
}
