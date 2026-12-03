package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class LoginService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String fakePasswordHash;

    public LoginService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.fakePasswordHash = passwordEncoder.encode("fake-password");
    }

    public User login(String identifier, String password) {
        List<FieldValidationException.Violation> violations = new ArrayList<>();
        if (identifier == null || identifier.isEmpty()) {
            violations.add(
                    new FieldValidationException.Violation(
                            "identifier",
                            FieldErrorCode.REQUIRED,
                            "Необходимо указать имя пользователя или адрес электронной почты"));
        }
        if (password == null || password.isEmpty()) {
            violations.add(
                    new FieldValidationException.Violation(
                            "password", FieldErrorCode.REQUIRED, "Необходимо указать пароль"));
        }
        if (!violations.isEmpty()) {
            throw new FieldValidationException(violations);
        }

        User user = findUser(identifier).orElse(null);
        String hash = user == null ? fakePasswordHash : user.getPasswordHash();
        boolean matched = passwordEncoder.matches(password, hash);
        if (user == null || !matched) {
            throw new IdentityException(
                    ApiErrorCode.INVALID_CREDENTIALS, "Неверные учётные данные");
        }
        return user;
    }

    private Optional<User> findUser(String identifier) {
        if (identifier.length() > 254 || identifier.indexOf(0) >= 0) {
            return Optional.empty();
        }
        return identifier.contains("@")
                ? userRepository.findByEmail(identifier)
                : userRepository.findByUsername(identifier);
    }
}
