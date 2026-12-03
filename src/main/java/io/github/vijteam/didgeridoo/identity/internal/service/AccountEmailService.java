package io.github.vijteam.didgeridoo.identity.internal.service;

import static io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose.EMAIL_CHANGE;
import static io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose.EMAIL_VERIFICATION;
import static io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose.PASSWORD_CHANGE;
import static io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose.PASSWORD_RESET;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserConstraints;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.identity.internal.service.AccountTokenService.Purpose;
import io.github.vijteam.didgeridoo.identity.internal.validation.OfflineCompromisedPasswords;
import io.github.vijteam.didgeridoo.identity.internal.validation.PasswordValidator;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.springframework.dao.DataIntegrityViolationException;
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
    CodeRequest issueVerification(UUID userId, String remoteAddress) {
        requireConfigured();
        if (!tokens.reserveIp(remoteAddress, Instant.now())) {
            return new CodeRequest(null, true);
        }
        User user = lockCurrent(userId);
        if (user.getEmailVerifiedAt() != null) {
            return new CodeRequest(null, false);
        }
        return issue(user, EMAIL_VERIFICATION, user.getEmail(), null);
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
                .map(code -> new Delivery(user.getEmail(), code, PASSWORD_RESET))
                .orElse(null);
    }

    @Transactional
    CodeRequest issueCredentialChange(
            UUID userId,
            long version,
            String currentPassword,
            String proposedEmail,
            String remoteAddress) {
        requireConfigured();
        if (!tokens.reserveIp(remoteAddress, Instant.now())) {
            return new CodeRequest(null, true);
        }
        User user = lockCredentialOwner(userId, version, currentPassword);
        if (proposedEmail == null) {
            requireVerifiedEmail(user);
            return issue(user, PASSWORD_CHANGE, user.getEmail(), null);
        }
        if (users.existsByEmail(proposedEmail)) {
            throw emailUnavailable();
        }
        return issue(user, EMAIL_CHANGE, proposedEmail, proposedEmail);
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
        replacePassword(user, password);
        return true;
    }

    @Transactional
    boolean changePassword(
            UUID userId, long version, String currentPassword, String password, String code) {
        requireConfigured();
        User user = lockCredentialOwner(userId, version, currentPassword);
        requireVerifiedEmail(user);
        PasswordValidator.validate(password);
        if (!tokens.consume(userId, PASSWORD_CHANGE, null, code, Instant.now())) {
            return false;
        }
        replacePassword(user, password);
        return true;
    }

    @Transactional
    boolean changeEmail(
            UUID userId, long version, String currentPassword, String email, String code) {
        requireConfigured();
        User user = lockCredentialOwner(userId, version, currentPassword);
        Instant now = Instant.now();
        var approved = tokens.consumeEmailChange(userId, email, code, now);
        if (approved.isEmpty()) {
            return false;
        }
        user.changeVerifiedEmail(approved.get(), now);
        try {
            users.flush();
        } catch (DataIntegrityViolationException failure) {
            if (UserConstraints.isUniqueViolation(failure, UserConstraints.UNIQUE_EMAIL)) {
                throw emailUnavailable();
            }
            throw failure;
        }
        tokens.invalidateAll(userId, now);
        return true;
    }

    private CodeRequest issue(User user, Purpose purpose, String recipient, String proposedEmail) {
        return tokens.issue(user.getId(), purpose, proposedEmail, Instant.now())
                .map(code -> new CodeRequest(new Delivery(recipient, code, purpose), false))
                .orElseGet(() -> new CodeRequest(null, true));
    }

    private void replacePassword(User user, String password) {
        compromisedPasswords.check(password);
        user.replacePassword(passwords.encode(password));
        tokens.invalidateAll(user.getId(), Instant.now());
    }

    private User lockCredentialOwner(UUID userId, long version, String currentPassword) {
        User user = lockCurrent(userId);
        // A request can pass the security filter while a credential change is still committing.
        if (user.getSessionVersion() != version) {
            throw unauthenticated();
        }
        if (!passwords.matches(currentPassword, user.getPasswordHash())) {
            throw new IdentityException(
                    ApiErrorCode.INVALID_CURRENT_PASSWORD, "Текущий пароль указан неверно");
        }
        return user;
    }

    private static void requireVerifiedEmail(User user) {
        if (user.getEmailVerifiedAt() == null) {
            throw new IdentityException(
                    ApiErrorCode.EMAIL_NOT_VERIFIED, "Подтвердите текущий email");
        }
    }

    private static IdentityException emailUnavailable() {
        return new IdentityException(
                ApiErrorCode.EMAIL_UNAVAILABLE, "Адрес электронной почты недоступен");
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

    record Delivery(String email, String code, Purpose purpose) {}

    record CodeRequest(Delivery delivery, boolean limited) {}
}
