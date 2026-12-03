package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;

import java.io.IOException;

@Configuration
class TaskSessionSecurity {
    @Bean
    @Order(9)
    SecurityFilterChain taskSecurity(HttpSecurity http) throws Exception {
        var trust = new AuthenticationTrustResolverImpl();
        http.securityMatcher(
                        "/api/v1/tasks",
                        "/api/v1/spaces/{spaceId}/tasks",
                        "/api/v1/spaces/{spaceId}/tasks/**",
                        "/api/v1/spaces/{spaceId}/statuses",
                        "/api/v1/spaces/{spaceId}/statuses/**",
                        "/api/v1/spaces/{spaceId}/status-order",
                        "/api/v1/spaces/{spaceId}/tags",
                        "/api/v1/spaces/{spaceId}/tags/**")
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .csrf(csrf -> {})
                .requestCache(cache -> cache.disable())
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(
                                                (request, response, failure) ->
                                                        error(
                                                                response,
                                                                401,
                                                                ApiErrorCode.UNAUTHENTICATED))
                                        .accessDeniedHandler(
                                                (request, response, failure) -> {
                                                    var auth =
                                                            SecurityContextHolder.getContext()
                                                                    .getAuthentication();
                                                    if (trust.isAuthenticated(auth)) {
                                                        error(
                                                                response,
                                                                403,
                                                                ApiErrorCode.INVALID_CSRF_TOKEN);
                                                    } else {
                                                        error(
                                                                response,
                                                                401,
                                                                ApiErrorCode.UNAUTHENTICATED);
                                                    }
                                                }));
        return http.build();
    }

    private static void error(HttpServletResponse response, int status, ApiErrorCode code)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter()
                .write("{\"code\":\"" + code + "\",\"message\":\"Request is not authorized\"}");
    }
}
