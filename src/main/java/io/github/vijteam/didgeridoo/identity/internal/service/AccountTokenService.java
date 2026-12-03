package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
class AccountTokenService {
    enum Purpose {
        EMAIL_VERIFICATION("VERIFY_EMAIL"),
        PASSWORD_RESET("RESET_PASSWORD"),
        PASSWORD_CHANGE("CHANGE_PASSWORD"),
        EMAIL_CHANGE("CHANGE_EMAIL");

        private final String kind;

        Purpose(String kind) {
            this.kind = kind;
        }
    }

    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private static final Duration RESEND_DELAY = Duration.ofSeconds(60);
    private static final int HOURLY_ACCOUNT_LIMIT = 5;
    private static final int MAX_ATTEMPTS = 5;
    private static final int HOURLY_IP_LIMIT = 20;
    private static final String HMAC = "HmacSHA256";
    private final SecureRandom random = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final SecretKeySpec key;

    AccountTokenService(
            JdbcTemplate jdbc, @Value("${ACCOUNT_TOKEN_HMAC_KEY:}") String configuredKey) {
        this.jdbc = jdbc;
        if (configuredKey.isBlank()) {
            this.key = null;
        } else {
            byte[] bytes = Base64.getDecoder().decode(configuredKey);
            if (bytes.length < 32) {
                throw new IllegalArgumentException(
                        "ACCOUNT_TOKEN_HMAC_KEY must encode at least 32 bytes");
            }
            this.key = new SecretKeySpec(bytes, HMAC);
        }
    }

    boolean configured() {
        return key != null;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    boolean reserveIp(String remoteAddress, Instant now) {
        var window = now.truncatedTo(ChronoUnit.HOURS);
        jdbc.update(
                "DELETE FROM account_mail_ip_windows WHERE window_start < ?",
                timestamp(window.minus(Duration.ofDays(1))));
        return jdbc.update(
                        """
                        INSERT INTO account_mail_ip_windows (window_start, ip_hash, requests)
                        VALUES (?, ?, 1)
                        ON CONFLICT (window_start, ip_hash) DO UPDATE
                        SET requests = account_mail_ip_windows.requests + 1
                        WHERE account_mail_ip_windows.requests < ?
                        """,
                        timestamp(window),
                        sign("ip:" + remoteAddress),
                        HOURLY_IP_LIMIT)
                == 1;
    }

    // Callers lock the owning user before issuing or consuming a code.
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<String> issue(UUID userId, Purpose purpose, String proposedEmail, Instant now) {
        var previous = latest(userId, purpose);
        if (previous.isPresent() && now.isBefore(previous.get().createdAt().plus(RESEND_DELAY))) {
            return Optional.empty();
        }
        Integer count =
                jdbc.queryForObject(
                        """
                SELECT count(*) FROM account_tokens
                WHERE user_id = ? AND kind = CAST(? AS account_token_kind) AND created_at > ?
                """,
                        Integer.class,
                        userId,
                        purpose.kind,
                        timestamp(now.minus(Duration.ofHours(1))));
        if (count >= HOURLY_ACCOUNT_LIMIT) {
            return Optional.empty();
        }
        UUID id = UUID.randomUUID();
        String code;
        do {
            code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        } while (previous.isPresent() && matches(previous.get(), userId, purpose, code));
        jdbc.update(
                """
                UPDATE account_tokens SET expires_at = ?
                WHERE user_id = ? AND kind = CAST(? AS account_token_kind)
                    AND consumed_at IS NULL AND expires_at > ?
                """,
                timestamp(now),
                userId,
                purpose.kind,
                timestamp(now));
        jdbc.update(
                """
                INSERT INTO account_tokens
                    (id, user_id, kind, token_hash, proposed_email, expires_at, created_at)
                VALUES (?, ?, CAST(? AS account_token_kind), ?, CAST(? AS citext), ?, ?)
                """,
                id,
                userId,
                purpose.kind,
                digest(id, userId, purpose, code),
                proposedEmail,
                timestamp(now.plus(LIFETIME)),
                timestamp(now));
        return Optional.of(code);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    boolean consume(UUID userId, Purpose purpose, String proposedEmail, String code, Instant now) {
        return claim(userId, purpose, proposedEmail, code, now).isPresent();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    Optional<String> consumeEmailChange(UUID userId, String email, String code, Instant now) {
        return claim(userId, Purpose.EMAIL_CHANGE, email, code, now).map(Token::proposedEmail);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void invalidateAll(UUID userId, Instant now) {
        jdbc.update(
                """
                UPDATE account_tokens SET expires_at = ?
                WHERE user_id = ? AND consumed_at IS NULL AND expires_at > ?
                """,
                timestamp(now),
                userId,
                timestamp(now));
    }

    private Optional<Token> claim(
            UUID userId, Purpose purpose, String proposedEmail, String code, Instant now) {
        var latest = latest(userId, purpose);
        if (latest.isEmpty()) {
            return Optional.empty();
        }
        Token token = latest.get();
        if (token.consumed()
                || token.attempts() >= MAX_ATTEMPTS
                || !now.isBefore(token.expiresAt())) {
            return Optional.empty();
        }
        boolean sameAddress =
                token.proposedEmail() == null
                        ? proposedEmail == null
                        : token.proposedEmail().equalsIgnoreCase(proposedEmail);
        if (!sameAddress || !matches(token, userId, purpose, code)) {
            jdbc.update(
                    "UPDATE account_tokens SET attempts = attempts + 1 WHERE id = ?", token.id());
            return Optional.empty();
        }
        jdbc.update(
                "UPDATE account_tokens SET consumed_at = ? WHERE id = ?",
                timestamp(now),
                token.id());
        return Optional.of(token);
    }

    private Optional<Token> latest(UUID userId, Purpose purpose) {
        return jdbc
                .query(
                        """
                        SELECT id, token_hash, proposed_email, created_at, expires_at, consumed_at, attempts
                        FROM account_tokens WHERE user_id = ? AND kind = CAST(? AS account_token_kind)
                        ORDER BY created_at DESC, id DESC LIMIT 1
                        """,
                        (rs, row) ->
                                new Token(
                                        rs.getObject("id", UUID.class),
                                        rs.getString("token_hash"),
                                        rs.getString("proposed_email"),
                                        rs.getObject("created_at", OffsetDateTime.class)
                                                .toInstant(),
                                        rs.getObject("expires_at", OffsetDateTime.class)
                                                .toInstant(),
                                        rs.getObject("consumed_at") != null,
                                        rs.getInt("attempts")),
                        userId,
                        purpose.kind)
                .stream()
                .findFirst();
    }

    private boolean matches(Token token, UUID userId, Purpose purpose, String code) {
        return MessageDigest.isEqual(
                token.hash().getBytes(StandardCharsets.US_ASCII),
                digest(token.id(), userId, purpose, code).getBytes(StandardCharsets.US_ASCII));
    }

    private String digest(UUID id, UUID userId, Purpose purpose, String code) {
        return sign("code:" + id + ":" + userId + ":" + purpose.kind + ":" + code);
    }

    private String sign(String value) {
        if (!configured()) {
            throw new IdentityException(
                    ApiErrorCode.SERVICE_UNAVAILABLE, "Проверка кода временно недоступна");
        }
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot initialize account token HMAC", failure);
        }
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private record Token(
            UUID id,
            String hash,
            String proposedEmail,
            Instant createdAt,
            Instant expiresAt,
            boolean consumed,
            int attempts) {}
}
