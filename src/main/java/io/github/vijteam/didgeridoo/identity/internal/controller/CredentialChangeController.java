package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.service.AccountEmail;
import io.github.vijteam.didgeridoo.identity.internal.validation.UserFieldValidator;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users/me")
public class CredentialChangeController {
    private final AccountEmail accountEmail;

    public CredentialChangeController(AccountEmail accountEmail) {
        this.accountEmail = accountEmail;
    }

    @PostMapping(value = "/password/change/request", consumes = "application/json")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestPasswordChange(
            Authentication auth, @RequestBody JsonNode body, HttpServletRequest request) {
        IdentityRequest.validate(body, List.of("currentPassword"));
        accountEmail.requestCredentialChange(
                userId(auth), version(auth), currentPassword(body), null, request.getRemoteAddr());
    }

    @PostMapping(value = "/password/change/confirm", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(Authentication auth, @RequestBody JsonNode body) {
        IdentityRequest.validate(body, List.of("currentPassword", "password", "code"));
        accountEmail.changePassword(
                userId(auth),
                version(auth),
                currentPassword(body),
                body.get("password").asString(),
                IdentityRequest.code(body));
    }

    @PostMapping(value = "/email/change/request", consumes = "application/json")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestEmailChange(
            Authentication auth, @RequestBody JsonNode body, HttpServletRequest request) {
        IdentityRequest.validate(body, List.of("currentPassword", "email"));
        accountEmail.requestCredentialChange(
                userId(auth),
                version(auth),
                currentPassword(body),
                proposedEmail(body),
                request.getRemoteAddr());
    }

    @PostMapping(value = "/email/change/confirm", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeEmail(Authentication auth, @RequestBody JsonNode body) {
        IdentityRequest.validate(body, List.of("currentPassword", "email", "code"));
        accountEmail.changeEmail(
                userId(auth),
                version(auth),
                currentPassword(body),
                proposedEmail(body),
                IdentityRequest.code(body));
    }

    private static UUID userId(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof UUID id) {
            return id;
        }
        throw new IdentityException(ApiErrorCode.UNAUTHENTICATED, "Требуется аутентификация");
    }

    private static long version(Authentication auth) {
        return auth.getDetails() instanceof Long version ? version : 0L;
    }

    private static String currentPassword(JsonNode body) {
        String password = body.get("currentPassword").asString();
        if (password.isEmpty()) {
            throw new FieldValidationException(
                    "currentPassword",
                    FieldErrorCode.REQUIRED,
                    "Необходимо указать текущий пароль");
        }
        return password;
    }

    private static String proposedEmail(JsonNode body) {
        return UserFieldValidator.email(body.get("email").asString());
    }
}
