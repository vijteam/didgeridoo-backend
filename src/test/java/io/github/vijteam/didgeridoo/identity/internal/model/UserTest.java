package io.github.vijteam.didgeridoo.identity.internal.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

// TODO 2: добавить тесты на расширенный формат email
class UserTest {

    private User createUser(String username, String displayName, String email) {
        return new User(username, displayName, email, "stored-hash");
    }

    @Test
    void shouldCreateUserWithValidFields() {
        User user = createUser("Alex_123", "Alex", "Alex@Example.com");

        assertEquals("Alex_123", user.getUsername());
        assertEquals("Alex", user.getDisplayName());
        assertEquals("Alex@Example.com", user.getEmail());
        assertEquals("stored-hash", user.getPasswordHash());

        assertNull(user.getId());
        assertFalse(user.hasAvatar());
        assertNull(user.getCreatedAt());
        assertNull(user.getUpdatedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Abc", "Alex_123", "a.b-c_d9", "A12345678901234567890123456789"})
    void shouldAcceptValidUsername(String username) {
        User user = createUser(username, "Alex", "alex@example.com");

        assertEquals(username, user.getUsername());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1alex",
                "alex.",
                "alex_",
                "alex-",
                "alex..bob",
                "alex__bob",
                "alex--bob",
                "alex.-bob",
                "alex bob",
                " alex",
                "alex ",
                "алекс"
            })
    void shouldRejectInvalidUsername(String username) {
        assertFieldError(
                "username",
                FieldErrorCode.INVALID_FORMAT,
                () -> createUser(username, "Alex", "alex@example.com"));
    }

    @Test
    void shouldRequireUsername() {
        assertFieldError(
                "username",
                FieldErrorCode.REQUIRED,
                () -> createUser(null, "Alex", "alex@example.com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a", "ab"})
    void shouldRejectShortUsername(String username) {
        assertFieldError(
                "username",
                FieldErrorCode.TOO_SHORT,
                () -> createUser(username, "Alex", "alex@example.com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "ROOT", "Support", "SYSTEM", "Didgeridoo"})
    void shouldRejectReservedUsername(String username) {
        assertFieldError(
                "username",
                FieldErrorCode.RESERVED,
                () -> createUser(username, "Alex", "alex@example.com"));
    }

    @Test
    void shouldRejectUsernameLongerThan30Characters() {
        assertFieldError(
                "username",
                FieldErrorCode.TOO_LONG,
                () -> createUser("a".repeat(31), "Alex", "alex@example.com"));
    }

    @Test
    void shouldChangeUsername() {
        User user = createUser("Alex_123", "Alex", "alex@example.com");

        user.changeUsername("New.Name-2");

        assertEquals("New.Name-2", user.getUsername());
    }

    @Test
    void shouldKeepUsernameAfterInvalidChange() {
        User user = createUser("Alex_123", "Alex", "alex@example.com");

        assertFieldError("username", FieldErrorCode.RESERVED, () -> user.changeUsername("admin"));

        assertEquals("Alex_123", user.getUsername());
    }

    @Test
    void shouldTrimAndNormalizeDisplayNameToNfc() {
        User user = createUser("alex", "\u00A0 Cafe\u0301 \u00A0", "alex@example.com");

        assertEquals("Café", user.getDisplayName());
    }

    @Test
    void shouldAcceptMultilingualDisplayName() {
        String displayName = "Иван أحمد (Alex) 👩‍💻";

        User user = createUser("alex", displayName, "alex@example.com");

        assertEquals(displayName, user.getDisplayName());
    }

    @Test
    void shouldAcceptDisplayNameOf100CodePoints() {
        String displayName = "😀".repeat(100);

        User user = createUser("alex", displayName, "alex@example.com");

        assertEquals(displayName, user.getDisplayName());
    }

    @Test
    void shouldCheckDisplayNameLengthAfterNfcNormalization() {
        String displayName = "e\u0301".repeat(100);

        User user = createUser("alex", displayName, "alex@example.com");

        assertEquals("é".repeat(100), user.getDisplayName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\u00A0"})
    void shouldRejectEmptyDisplayName(String displayName) {
        assertFieldError(
                "displayName",
                FieldErrorCode.BLANK,
                () -> createUser("alex", displayName, "alex@example.com"));
    }

    @Test
    void shouldRequireDisplayName() {
        assertFieldError(
                "displayName",
                FieldErrorCode.REQUIRED,
                () -> createUser("alex", null, "alex@example.com"));
    }

    @Test
    void shouldRejectDisplayNameLongerThan100CodePoints() {
        assertFieldError(
                "displayName",
                FieldErrorCode.TOO_LONG,
                () -> createUser("alex", "😀".repeat(101), "alex@example.com"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0x0000, 0x0009, 0x000A, 0x000D, 0x007F, 0x0085})
    void shouldRejectControlCharactersInDisplayName(int codePoint) {
        String displayName = "Alex" + new String(Character.toChars(codePoint));

        assertFieldError(
                "displayName",
                FieldErrorCode.INVALID_FORMAT,
                () -> createUser("alex", displayName, "alex@example.com"));
    }

    @ParameterizedTest
    @ValueSource(
            ints = {
                0x061C, 0x200E, 0x200F, 0x202A, 0x202B, 0x202C, 0x202D, 0x202E, 0x2066, 0x2067,
                0x2068, 0x2069
            })
    void shouldRejectAllBidiControlCharactersInDisplayName(int codePoint) {
        String displayName = "Alex" + new String(Character.toChars(codePoint));

        assertFieldError(
                "displayName",
                FieldErrorCode.INVALID_FORMAT,
                () -> createUser("alex", displayName, "alex@example.com"));
    }

    @Test
    void shouldChangeAndNormalizeDisplayName() {
        User user = createUser("alex", "Alex", "alex@example.com");

        user.changeDisplayName("  Cafe\u0301  ");

        assertEquals("Café", user.getDisplayName());
    }

    @Test
    void shouldKeepDisplayNameAfterInvalidChange() {
        User user = createUser("alex", "Alex", "alex@example.com");

        assertFieldError("displayName", FieldErrorCode.BLANK, () -> user.changeDisplayName("   "));

        assertEquals("Alex", user.getDisplayName());
    }

    @Test
    void shouldTrimEmailButPreserveItsCase() {
        User user = createUser("alex", "Alex", " \u00A0Alex+tag@Example.COM\u00A0 ");

        assertEquals("Alex+tag@Example.COM", user.getEmail());
    }

    @Test
    void shouldAcceptEmailOf254Characters() {
        String email =
                "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(61);

        assertEquals(254, email.length());
        assertEquals(email, createUser("alex", "Alex", email).getEmail());
    }

    @Test
    void shouldRejectEmailLongerThan254Characters() {
        String email =
                "a".repeat(64) + "@" + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(62);

        assertEquals(255, email.length());
        assertFieldError("email", FieldErrorCode.TOO_LONG, () -> createUser("alex", "Alex", email));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "  \u00A0 "})
    void shouldRejectEmptyEmail(String email) {
        assertFieldError("email", FieldErrorCode.BLANK, () -> createUser("alex", "Alex", email));
    }

    @Test
    void shouldRequireEmail() {
        assertFieldError("email", FieldErrorCode.REQUIRED, () -> createUser("alex", "Alex", null));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "alexexample.com",
                "alex@",
                "@example.com",
                "alex..bob@example.com",
                "alex bob@example.com",
                "alex@-example.com",
                "alex@example..com",
                "алекс@example.com"
            })
    void shouldRejectInvalidEmailFormat(String email) {
        assertFieldError(
                "email", FieldErrorCode.INVALID_FORMAT, () -> createUser("alex", "Alex", email));
    }

    private static void assertFieldError(
            String field, FieldErrorCode code, Executable invalidOperation) {
        var error = assertThrows(FieldValidationException.class, invalidOperation);
        assertEquals(ApiErrorCode.VALIDATION_FAILED, error.getCode());
        assertEquals(1, error.getViolations().size());
        var violation = error.getViolations().getFirst();
        assertEquals(field, violation.field());
        assertEquals(code, violation.code());
    }

    @Test
    void shouldAcceptPasswordHashOf255Characters() {
        String passwordHash = "h".repeat(255);

        User user = new User("alex", "Alex", "alex@example.com", passwordHash);

        assertEquals(passwordHash, user.getPasswordHash());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void shouldRejectBlankPasswordHash(String passwordHash) {
        assertThrows(
                IllegalArgumentException.class,
                () -> new User("alex", "Alex", "alex@example.com", passwordHash));
    }

    @Test
    void shouldRejectPasswordHashLongerThan255Characters() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new User("alex", "Alex", "alex@example.com", "h".repeat(256)));
    }
}
