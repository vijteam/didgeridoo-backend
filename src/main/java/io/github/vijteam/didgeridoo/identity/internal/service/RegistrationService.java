package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserConstraints;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.identity.internal.validation.OfflineCompromisedPasswords;
import io.github.vijteam.didgeridoo.identity.internal.validation.PasswordValidator;
import io.github.vijteam.didgeridoo.identity.internal.validation.UserFieldValidator;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class RegistrationService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OfflineCompromisedPasswords compromisedPasswords;

    public RegistrationService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            OfflineCompromisedPasswords compromisedPasswords) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.compromisedPasswords = compromisedPasswords;
    }

    @Transactional
    public User register(String username, String displayName, String email, String password) {
        List<FieldValidationException.Violation> violations = new ArrayList<>();
        validate(violations, () -> UserFieldValidator.username(username));
        validate(violations, () -> UserFieldValidator.displayName(displayName));
        validate(violations, () -> UserFieldValidator.email(email));
        validate(violations, () -> PasswordValidator.validate(password));
        if (!violations.isEmpty()) {
            throw new FieldValidationException(violations);
        }

        compromisedPasswords.check(password);
        User user = new User(username, displayName, email, passwordEncoder.encode(password));
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException failure) {
            if (UserConstraints.isUniqueViolation(failure, UserConstraints.UNIQUE_USERNAME)
                    || UserConstraints.isUniqueViolation(failure, UserConstraints.UNIQUE_EMAIL)) {
                throw new IdentityException(
                        ApiErrorCode.REGISTRATION_CONFLICT,
                        "Не удалось зарегистрироваться с указанными данными");
            }
            throw failure;
        }
    }

    private static void validate(
            List<FieldValidationException.Violation> violations, Runnable validation) {
        try {
            validation.run();
        } catch (FieldValidationException invalid) {
            violations.addAll(invalid.getViolations());
        }
    }
}
