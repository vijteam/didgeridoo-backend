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
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RegistrationServiceTest {

    private static final String PASSWORD = "correct_paSSword_123!";
    private static final String BLOCKED_PASSWORD = "offline-blocklist-fixture-123";

    @TempDir static Path passwordHashes;

    @Autowired private RegistrationService registrationService;
    @Autowired private UserRepository userRepository;
    @PersistenceContext private EntityManager entityManager;
    @Autowired private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void configurePasswordHashes(DynamicPropertyRegistry properties) {
        properties.add("DIDGERIDOO_PWNED_PASSWORDS_DIR", () -> passwordHashes.toString());
    }

    @BeforeAll
    static void writePasswordRanges() throws IOException, NoSuchAlgorithmException {
        writeRange(PASSWORD, false);
        writeRange(BLOCKED_PASSWORD, true);
    }

    private static void writeRange(String password, boolean blocked)
            throws IOException, NoSuchAlgorithmException {
        String digest =
                HexFormat.of()
                        .withUpperCase()
                        .formatHex(
                                MessageDigest.getInstance("SHA-1")
                                        .digest(password.getBytes(StandardCharsets.UTF_8)));
        String suffix = blocked ? digest.substring(5) : "0".repeat(35);
        Files.writeString(passwordHashes.resolve(digest.substring(0, 5) + ".txt"), suffix + ":1\n");
    }

    @Test
    void shouldRejectCompromisedPasswordWithoutCreatingUser() {
        String username = "Blocked.Password";
        var failure =
                assertThrows(
                        FieldValidationException.class,
                        () ->
                                registrationService.register(
                                        username,
                                        "Blocked password",
                                        "blocked@example.com",
                                        BLOCKED_PASSWORD));

        assertEquals(1, failure.getViolations().size());
        assertEquals("password", failure.getViolations().getFirst().field());
        assertEquals(
                FieldErrorCode.COMPROMISED_PASSWORD, failure.getViolations().getFirst().code());
        assertFalse(userRepository.existsByUsername(username));
    }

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
