package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarUrls;
import io.github.vijteam.didgeridoo.identity.internal.dto.RegisterRequest;
import io.github.vijteam.didgeridoo.identity.internal.dto.UserResponse;
import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.service.AccountEmail;
import io.github.vijteam.didgeridoo.identity.internal.service.RegistrationService;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class RegistrationController {
    private final RegistrationService registrationService;
    private final IdentitySession sessions;
    private final AccountEmail email;
    private final AvatarUrls avatarUrls;

    public RegistrationController(
            RegistrationService registrationService,
            IdentitySession sessions,
            AccountEmail email,
            AvatarUrls avatarUrls) {
        this.registrationService = registrationService;
        this.sessions = sessions;
        this.email = email;
        this.avatarUrls = avatarUrls;
    }

    @PostMapping(value = "/register", consumes = "application/json")
    public ResponseEntity<UserResponse> register(
            @RequestBody JsonNode body, HttpServletRequest request, HttpServletResponse response) {
        IdentityRequest.validate(body, List.of("username", "displayName", "email", "password"));
        var fields =
                new RegisterRequest(
                        body.get("username").asString(),
                        body.get("displayName").asString(),
                        body.get("email").asString(),
                        body.get("password").asString());
        User user;
        try {
            user =
                    registrationService.register(
                            fields.username(),
                            fields.displayName(),
                            fields.email(),
                            fields.password());
        } catch (DataIntegrityViolationException failure) {
            throw new IdentityException(
                    ApiErrorCode.INTERNAL_ERROR, "Не удалось зарегистрировать пользователя");
        }
        email.afterRegistration(user.getId(), request.getRemoteAddr());
        sessions.start(user.getId(), user.getSessionVersion(), request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(user, avatarUrls));
    }
}
