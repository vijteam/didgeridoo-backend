package io.github.vijteam.didgeridoo.identity.internal.validation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

class OfflineCompromisedPasswordsTest {
    private static final String PASSWORD = "  Пример-987  ";
    @TempDir Path ranges;

    @Test
    void rejectsExactMatchInLocalRange() throws IOException, NoSuchAlgorithmException {
        String digest = digest();
        Files.writeString(range(digest), digest.substring(5) + ":12\r\n");
        var checker = new OfflineCompromisedPasswords(ranges.toString());

        var error = assertThrows(FieldValidationException.class, () -> checker.check(PASSWORD));
        assertEquals(FieldErrorCode.COMPROMISED_PASSWORD, error.getViolations().getFirst().code());
    }

    @Test
    void acceptsNonMatchingHashInTheSameRange() throws IOException, NoSuchAlgorithmException {
        Files.writeString(range(digest()), "0".repeat(35) + ":1\n");
        var checker = new OfflineCompromisedPasswords(ranges.toString());

        assertDoesNotThrow(() -> checker.check(PASSWORD));
    }

    @Test
    void refusesToAllowPasswordWhenRangeIsMissingOrInvalid()
            throws IOException, NoSuchAlgorithmException {
        var checker = new OfflineCompromisedPasswords(ranges.toString());
        assertUnavailable(checker);

        Files.writeString(range(digest()), "");
        assertUnavailable(checker);

        Files.writeString(range(digest()), "invalid\n");
        assertUnavailable(checker);
        assertUnavailable(new OfflineCompromisedPasswords(""));
    }

    private static void assertUnavailable(OfflineCompromisedPasswords checker) {
        var error = assertThrows(IdentityException.class, () -> checker.check(PASSWORD));
        assertEquals(ApiErrorCode.SERVICE_UNAVAILABLE, error.getCode());
    }

    private Path range(String digest) {
        return ranges.resolve(digest.substring(0, 5) + ".txt");
    }

    private static String digest() throws NoSuchAlgorithmException {
        return HexFormat.of()
                .withUpperCase()
                .formatHex(
                        MessageDigest.getInstance("SHA-1")
                                .digest(PASSWORD.getBytes(StandardCharsets.UTF_8)));
    }
}
