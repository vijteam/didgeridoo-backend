package io.github.vijteam.didgeridoo.infrastructure.internal.security;

import io.github.vijteam.didgeridoo.identity.api.AccountSessionVersions;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

final class RevokedAccountSessionFilter extends OncePerRequestFilter {
    private final AccountSessionVersions versions;

    RevokedAccountSessionFilter(AccountSessionVersions versions) {
        this.versions = versions;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UUID userId) {
            // Sessions issued before the version column was introduced belong to version zero.
            long version = authentication.getDetails() instanceof Long value ? value : 0L;
            if (!versions.isCurrent(userId, version)) {
                var session = request.getSession(false);
                if (session != null) {
                    try {
                        session.invalidate();
                    } catch (IllegalStateException alreadyInvalidated) {
                        // A concurrent request may already have invalidated the same session.
                    }
                }
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
