package io.github.vijteam.didgeridoo.identity.internal.validation;

import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class UserFieldValidator {

    private static final Pattern USERNAME_PATTERN =
            Pattern.compile("^[A-Za-z][A-Za-z0-9]*(?:[._-][A-Za-z0-9]+)*$");

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile(
                    "^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+"
                            + "(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
                            + "@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?"
                            + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*$");

    private static final Set<String> RESERVED_USERNAMES =
            Set.of("admin", "root", "support", "system", "didgeridoo");

    private UserFieldValidator() {}

    public static String username(String value) {
        if (value == null) {
            throw new FieldValidationException(
                    "username", FieldErrorCode.REQUIRED, "Необходимо указать имя пользователя");
        }

        if (value.length() < 3) {
            throw new FieldValidationException(
                    "username",
                    FieldErrorCode.TOO_SHORT,
                    "Имя пользователя должно содержать не менее 3 символов");
        }

        if (value.length() > 30) {
            throw new FieldValidationException(
                    "username",
                    FieldErrorCode.TOO_LONG,
                    "Имя пользователя должно содержать не более 30 символов");
        }

        if (!USERNAME_PATTERN.matcher(value).matches()) {
            throw new FieldValidationException(
                    "username",
                    FieldErrorCode.INVALID_FORMAT,
                    "Некорректная структура имени пользователя");
        }

        if (RESERVED_USERNAMES.contains(value.toLowerCase(Locale.ROOT))) {
            throw new FieldValidationException(
                    "username", FieldErrorCode.RESERVED, "Это имя пользователя зарезервировано");
        }

        return value;
    }

    public static String displayName(String value) {
        if (value == null) {
            throw new FieldValidationException(
                    "displayName", FieldErrorCode.REQUIRED, "Необходимо указать отображаемое имя");
        }

        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);

            if (Character.isISOControl(cp)) {
                throw new FieldValidationException(
                        "displayName",
                        FieldErrorCode.INVALID_FORMAT,
                        "Отображаемое имя содержит запрещённые управляющие символы");
            }

            if (isBidiControl(cp)) {
                throw new FieldValidationException(
                        "displayName",
                        FieldErrorCode.INVALID_FORMAT,
                        "Отображаемое имя содержит запрещённые управляющие символы направления текста");
            }

            i += Character.charCount(cp);
        }

        String normalized = Normalizer.normalize(stripOuterSpaces(value), Normalizer.Form.NFC);

        int length = normalized.codePointCount(0, normalized.length());

        if (length == 0) {
            throw new FieldValidationException(
                    "displayName",
                    FieldErrorCode.BLANK,
                    "Отображаемое имя не должно быть пустым "
                            + "или состоять только из пробельных символов");
        }

        if (length > 100) {
            throw new FieldValidationException(
                    "displayName",
                    FieldErrorCode.TOO_LONG,
                    "Отображаемое имя должно содержать не более 100 символов");
        }

        return normalized;
    }

    public static String email(String value) {
        if (value == null) {
            throw new FieldValidationException(
                    "email", FieldErrorCode.REQUIRED, "Необходимо указать адрес электронной почты");
        }

        String normalized = stripOuterSpaces(value);

        if (normalized.isEmpty()) {
            throw new FieldValidationException(
                    "email", FieldErrorCode.BLANK, "Адрес электронной почты не должен быть пустым");
        }

        if (normalized.length() > 254) {
            throw new FieldValidationException(
                    "email",
                    FieldErrorCode.TOO_LONG,
                    "Адрес электронной почты должен содержать не более 254 символов");
        }

        if (!EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new FieldValidationException(
                    "email", FieldErrorCode.INVALID_FORMAT, "Некорректный адрес электронной почты");
        }

        return normalized;
    }

    public static String passwordHash(String value) {
        if (value == null || value.isBlank() || value.length() > 255) {
            throw new IllegalArgumentException("Invalid password hash");
        }

        return value;
    }

    private static String stripOuterSpaces(String value) {
        int start = 0;
        int end = value.length();

        while (start < end) {
            int cp = value.codePointAt(start);

            if (!Character.isSpaceChar(cp)) {
                break;
            }

            start += Character.charCount(cp);
        }

        while (start < end) {
            int cp = value.codePointBefore(end);

            if (!Character.isSpaceChar(cp)) {
                break;
            }

            end -= Character.charCount(cp);
        }

        return value.substring(start, end);
    }

    // Проверяет, является ли символ управляющим символом двунаправленного текста
    private static boolean isBidiControl(int cp) {
        return cp == 0x061C
                || cp == 0x200E
                || cp == 0x200F
                || (cp >= 0x202A && cp <= 0x202E)
                || (cp >= 0x2066 && cp <= 0x2069);
    }
}
