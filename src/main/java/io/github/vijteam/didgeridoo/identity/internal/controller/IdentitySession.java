package io.github.vijteam.didgeridoo.identity.internal.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
class IdentitySession {
    private final SessionAuthenticationStrategy sessionAuthentication;
    private final SecurityContextRepository contexts;

    IdentitySession(
            SessionAuthenticationStrategy sessionAuthentication,
            SecurityContextRepository contexts) {
        this.sessionAuthentication = sessionAuthentication;
        this.contexts = contexts;
    }

    void start(
            UUID userId, long version, HttpServletRequest request, HttpServletResponse response) {
        var authentication =
                UsernamePasswordAuthenticationToken.authenticated(userId, null, List.of());
        authentication.setDetails(version);
        sessionAuthentication.onAuthentication(authentication, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
