package io.github.vijteam.didgeridoo.identity.internal.validation;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

@Component
public final class OfflineCompromisedPasswords {
    private static final int PREFIX_LENGTH = 5;
    private static final Pattern RANGE_ENTRY = Pattern.compile("[0-9A-F]{35}:[1-9][0-9]*");

    private final String directory;

    public OfflineCompromisedPasswords(
            @Value("${DIDGERIDOO_PWNED_PASSWORDS_DIR:}") String directory) {
        this.directory = directory;
    }

    public void check(String password) {
        if (directory.isBlank()) {
            throw unavailable();
        }
        String hash = sha1(password);
        String suffix = hash.substring(PREFIX_LENGTH);
        boolean hasEntries = false;
        try (var reader =
                Files.newBufferedReader(
                        Path.of(directory).resolve(hash.substring(0, PREFIX_LENGTH) + ".txt"),
                        StandardCharsets.US_ASCII)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!RANGE_ENTRY.matcher(line).matches()) {
                    throw unavailable();
                }
                hasEntries = true;
                if (line.startsWith(suffix)) {
                    throw new FieldValidationException(
                            "password",
                            FieldErrorCode.COMPROMISED_PASSWORD,
                            "Пароль найден в известных утечках");
                }
            }
        } catch (IOException | InvalidPathException failure) {
            throw unavailable();
        }
        if (!hasEntries) {
            throw unavailable();
        }
    }

    private static String sha1(String password) {
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-1")
                            .digest(password.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-1 digest is unavailable", impossible);
        }
    }

    private static IdentityException unavailable() {
        return new IdentityException(
                ApiErrorCode.SERVICE_UNAVAILABLE, "Проверка пароля временно недоступна");
    }
}
