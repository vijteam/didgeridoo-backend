package io.github.vijteam.didgeridoo.identity.internal.validation;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

public final class PasswordValidator {

    private static final String FIELD = "password";
    private static final int MIN_LENGTH = 8;
    private static final int MAX_LENGTH = 128;

    private PasswordValidator() {}

    public static void validate(String password) {
        if (password == null) {
            throw new FieldValidationException(
                    FIELD, FieldErrorCode.REQUIRED, "Необходимо указать пароль");
        }

        int length = password.codePointCount(0, password.length());

        if (length < MIN_LENGTH) {
            throw new FieldValidationException(
                    FIELD,
                    FieldErrorCode.TOO_SHORT,
                    "Пароль должен содержать не менее " + MIN_LENGTH + " символов");
        }

        if (length > MAX_LENGTH) {
            throw new FieldValidationException(
                    FIELD,
                    FieldErrorCode.TOO_LONG,
                    "Пароль должен содержать не более " + MAX_LENGTH + " символов");
        }
    }
}
