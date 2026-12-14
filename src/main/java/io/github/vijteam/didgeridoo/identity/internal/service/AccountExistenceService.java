package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.api.AccountExistence;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
class AccountExistenceService implements AccountExistence {
    private final UserRepository users;

    AccountExistenceService(UserRepository users) {
        this.users = users;
    }

    @Override
    public boolean exists(UUID userId) {
        return users.existsById(userId);
    }
}
