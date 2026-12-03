package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.dto.RegisterRequest;
import io.github.vijteam.didgeridoo.identity.internal.dto.UserResponse;
import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.service.RegistrationService;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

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

    public RegistrationController(RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping(value = "/register", consumes = "application/json")
    public ResponseEntity<UserResponse> register(@RequestBody JsonNode body) {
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
        var response =
                new UserResponse(
                        user.getId(),
                        user.getUsername(),
                        user.getDisplayName(),
                        user.getEmail(),
                        null);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
