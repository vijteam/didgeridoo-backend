package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.service.AccountEmail;
import io.github.vijteam.didgeridoo.identity.internal.validation.UserFieldValidator;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1")
public class AccountEmailController {
    private static final Pattern SIX_DIGITS = Pattern.compile("[0-9]{6}");
    private final AccountEmail email;

    public AccountEmailController(AccountEmail email) {
        this.email = email;
    }

    @PostMapping("/users/me/email/verification/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resend(@AuthenticationPrincipal UUID userId, HttpServletRequest request) {
        email.resendVerification(userId, request.getRemoteAddr());
    }

    @PostMapping(value = "/users/me/email/verification", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@AuthenticationPrincipal UUID userId, @RequestBody JsonNode body) {
        IdentityRequest.validate(body, List.of("code"));
        email.verifyEmail(userId, code(body));
    }

    @PostMapping(value = "/auth/password-reset/request", consumes = "application/json")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestReset(@RequestBody JsonNode body, HttpServletRequest request) {
        IdentityRequest.validate(body, List.of("email"));
        email.requestReset(address(body), request.getRemoteAddr());
    }

    @PostMapping(value = "/auth/password-reset/confirm", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmReset(@RequestBody JsonNode body) {
        IdentityRequest.validate(body, List.of("email", "code", "password"));
        email.resetPassword(address(body), code(body), body.get("password").asString());
    }

    private static String address(JsonNode body) {
        return UserFieldValidator.email(body.get("email").asString());
    }

    private static String code(JsonNode body) {
        String code = body.get("code").asString();
        if (!SIX_DIGITS.matcher(code).matches()) {
            throw new FieldValidationException(
                    "code", FieldErrorCode.INVALID_FORMAT, "Код должен содержать шесть цифр");
        }
        return code;
    }
}
