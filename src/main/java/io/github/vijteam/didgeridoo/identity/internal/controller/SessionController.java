package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarUrls;
import io.github.vijteam.didgeridoo.identity.internal.dto.UserResponse;
import io.github.vijteam.didgeridoo.identity.internal.service.LoginService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class SessionController {
    private final LoginService login;
    private final IdentitySession sessions;
    private final AvatarUrls avatarUrls;

    public SessionController(LoginService login, IdentitySession sessions, AvatarUrls avatarUrls) {
        this.login = login;
        this.sessions = sessions;
        this.avatarUrls = avatarUrls;
    }

    @GetMapping("/csrf")
    public ResponseEntity<CsrfResponse> csrf(HttpServletRequest request) {
        var token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new CsrfResponse(token.getToken()));
    }

    @PostMapping(value = "/login", consumes = "application/json")
    public UserResponse login(
            @RequestBody JsonNode body, HttpServletRequest request, HttpServletResponse response) {
        IdentityRequest.validate(body, List.of("identifier", "password"));
        var user = login.login(body.get("identifier").asString(), body.get("password").asString());
        sessions.start(user.getId(), user.getSessionVersion(), request, response);
        return UserResponse.from(user, avatarUrls);
    }

    public record CsrfResponse(String token) {}
}
