package io.github.vijteam.didgeridoo.identity.internal.service;

import static io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose.EMAIL_VERIFICATION;
import static io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose.PASSWORD_RESET;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.identity.internal.validation.OfflineCompromisedPasswords;
import io.github.vijteam.didgeridoo.identity.internal.validation.PasswordValidator;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
class AccountEmailService {
    private final UserRepository users;
    private final AccountTokenService tokens;
    private final PasswordEncoder passwords;
    private final OfflineCompromisedPasswords compromisedPasswords;

    AccountEmailService(
            UserRepository users,
            AccountTokenService tokens,
            PasswordEncoder passwords,
            OfflineCompromisedPasswords compromisedPasswords) {
        this.users = users;
        this.tokens = tokens;
        this.passwords = passwords;
        this.compromisedPasswords = compromisedPasswords;
    }

    boolean configured() {
        return tokens.configured();
    }

    @Transactional
    VerificationRequest issueVerification(UUID userId, String remoteAddress) {
        requireConfigured();
        if (!tokens.reserveIp(remoteAddress, Instant.now())) {
            return new VerificationRequest(null, true);
        }
        User user = lockCurrent(userId);
        if (user.getEmailVerifiedAt() != null) {
            return new VerificationRequest(null, false);
        }
        return tokens.issue(userId, EMAIL_VERIFICATION, null, Instant.now())
                .map(
                        code ->
                                new VerificationRequest(
                                        new Delivery(user.getEmail(), code, false), false))
                .orElseGet(() -> new VerificationRequest(null, true));
    }

    @Transactional
    boolean reserveResetRequest(String remoteAddress) {
        return tokens.configured() && tokens.reserveIp(remoteAddress, Instant.now());
    }

    @Transactional
    Delivery issueReset(String email) {
        User user = lockVerifiedAddress(email);
        if (user == null) {
            return null;
        }
        return tokens.issue(user.getId(), PASSWORD_RESET, null, Instant.now())
                .map(code -> new Delivery(user.getEmail(), code, true))
                .orElse(null);
    }

    @Transactional
    boolean verifyEmail(UUID userId, String code) {
        requireConfigured();
        User user = lockCurrent(userId);
        Instant now = Instant.now();
        if (user.getEmailVerifiedAt() != null
                || !tokens.consume(userId, EMAIL_VERIFICATION, null, code, now)) {
            return false;
        }
        user.verifyEmail(now);
        return true;
    }

    @Transactional
    boolean resetPassword(String email, String code, String password) {
        PasswordValidator.validate(password);
        if (!tokens.configured()) {
            return false;
        }
        User user = lockVerifiedAddress(email);
        if (user == null
                || !tokens.consume(user.getId(), PASSWORD_RESET, null, code, Instant.now())) {
            return false;
        }
        compromisedPasswords.check(password);
        user.resetPassword(passwords.encode(password));
        return true;
    }

    private User lockVerifiedAddress(String email) {
        return users.findIdByEmail(email)
                .flatMap(users::findByIdForUpdate)
                .filter(
                        user ->
                                user.getEmailVerifiedAt() != null
                                        && user.getEmail().equalsIgnoreCase(email))
                .orElse(null);
    }

    private User lockCurrent(UUID userId) {
        if (userId == null) {
            throw unauthenticated();
        }
        return users.findByIdForUpdate(userId).orElseThrow(AccountEmailService::unauthenticated);
    }

    private void requireConfigured() {
        if (!tokens.configured()) {
            throw new IdentityException(
                    ApiErrorCode.SERVICE_UNAVAILABLE, "Подтверждение почты временно недоступно");
        }
    }

    private static IdentityException unauthenticated() {
        return new IdentityException(ApiErrorCode.UNAUTHENTICATED, "Требуется аутентификация");
    }

    record Delivery(String email, String code, boolean reset) {}

    record VerificationRequest(Delivery delivery, boolean limited) {}
}
