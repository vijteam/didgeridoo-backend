package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.api.AccountSessionVersions;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
class AccountSessionVersionService implements AccountSessionVersions {
    private final UserRepository users;

    AccountSessionVersionService(UserRepository users) {
        this.users = users;
    }

    @Override
    public boolean isCurrent(UUID userId, long version) {
        return users.findSessionVersionById(userId)
                .filter(current -> current == version)
                .isPresent();
    }
}
