package io.github.vijteam.didgeridoo.identity.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.ApplicationException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Locale;
import java.util.UUID;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RegistrationServiceTest {

    private static final String PASSWORD = "correct_paSSword_123!";

    @Autowired private RegistrationService registrationService;
    @Autowired private UserRepository userRepository;
    @PersistenceContext private EntityManager entityManager;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    @Transactional
    void shouldSuccessfullyRegisterUserWithCorrectProvidedData() {
        var user =
                registrationService.register(
                        "Correct.Username",
                        "Correct display name",
                        "correct.email@example.com",
                        PASSWORD);

        entityManager.flush();
        entityManager.clear();

        User savedUser = userRepository.findById(user.getId()).orElseThrow();
        assertTrue(passwordEncoder.matches(PASSWORD, savedUser.getPasswordHash()));
    }

    @Test
    void shouldRejectRegistrationOfUserWithExistingEmail() {
        String suffix = uniqueSuffix();
        String firstUsername = "first_" + suffix;
        String secondUsername = "second_" + suffix;
        String email = "duplicate-" + suffix + "@example.com";
        User original = registrationService.register(firstUsername, "Original", email, PASSWORD);

        try {
            var error =
                    assertThrows(
                            ApplicationException.class,
                            () ->
                                    registrationService.register(
                                            secondUsername,
                                            "Duplicate",
                                            email.toUpperCase(Locale.ROOT),
                                            PASSWORD));
            assertEquals(ApiErrorCode.REGISTRATION_CONFLICT, error.getCode());
            assertOriginalAccount(original);
            assertFalse(userRepository.existsByUsername(secondUsername));
        } finally {
            userRepository.findByUsername(secondUsername).ifPresent(userRepository::delete);
            userRepository.deleteById(original.getId());
        }
    }

    @Test
    void shouldRejectRegistrationOfUserWithExistingUsername() {
        String suffix = uniqueSuffix();
        String username = "duplicate-" + suffix;
        String secondEmail = "second-" + suffix + "@example.com";
        User original =
                registrationService.register(
                        username.toUpperCase(Locale.ROOT),
                        "Original",
                        "first-" + suffix + "@example.com",
                        PASSWORD);

        try {
            var error =
                    assertThrows(
                            ApplicationException.class,
                            () ->
                                    registrationService.register(
                                            username, "Duplicate", secondEmail, PASSWORD));
            assertEquals(ApiErrorCode.REGISTRATION_CONFLICT, error.getCode());
            assertOriginalAccount(original);
            assertFalse(userRepository.existsByEmail(secondEmail));
        } finally {
            userRepository.findByEmail(secondEmail).ifPresent(userRepository::delete);
            userRepository.deleteById(original.getId());
        }
    }

    private void assertOriginalAccount(User original) {
        var persisted = userRepository.findById(original.getId()).orElseThrow();
        assertEquals(original.getUsername(), persisted.getUsername());
        assertEquals(original.getDisplayName(), persisted.getDisplayName());
        assertEquals(original.getEmail(), persisted.getEmail());
        assertEquals(original.getPasswordHash(), persisted.getPasswordHash());
    }

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().substring(0, 12);
    }
}
