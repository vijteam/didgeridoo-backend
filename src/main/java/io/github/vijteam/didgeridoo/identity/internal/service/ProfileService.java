package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserConstraints;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ProfileService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public ProfileService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public User current(UUID userId) {
        requireId(userId);
        return users.findById(userId).orElseThrow(ProfileService::unauthenticated);
    }

    @Transactional
    public User changeUsername(UUID userId, String username, String password) {
        if (password == null || password.isEmpty()) {
            throw new FieldValidationException(
                    "password", FieldErrorCode.REQUIRED, "Необходимо указать пароль");
        }
        User user = lockCurrent(userId);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new IdentityException(
                    ApiErrorCode.INVALID_CURRENT_PASSWORD, "Текущий пароль указан неверно");
        }
        user.changeUsername(username);
        try {
            users.flush();
        } catch (DataIntegrityViolationException failure) {
            if (UserConstraints.isUniqueViolation(failure, UserConstraints.UNIQUE_USERNAME)) {
                throw new IdentityException(
                        ApiErrorCode.USERNAME_UNAVAILABLE, "Имя пользователя недоступно");
            }
            throw failure;
        }
        return user;
    }

    @Transactional
    public User changeDisplayName(UUID userId, String displayName) {
        User user = lockCurrent(userId);
        user.changeDisplayName(displayName);
        return user;
    }

    private User lockCurrent(UUID userId) {
        requireId(userId);
        return users.findByIdForUpdate(userId).orElseThrow(ProfileService::unauthenticated);
    }

    private static void requireId(UUID userId) {
        if (userId == null) {
            throw unauthenticated();
        }
    }

    private static IdentityException unauthenticated() {
        return new IdentityException(ApiErrorCode.UNAUTHENTICATED, "Требуется аутентификация");
    }
}
