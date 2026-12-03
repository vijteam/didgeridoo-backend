package io.github.vijteam.didgeridoo.infrastructure.internal.security;

import io.github.vijteam.didgeridoo.identity.api.AccountSessionVersions;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.web.ApiError;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;

@Configuration(proxyBeanMethods = false)
class ApiSessionSecurity {
    private static final String AUTH_PATH = "/api/v1/auth";
    private static final String CSRF_HEADER = "X-CSRF-TOKEN";

    @Bean
    SecurityContextRepository apiSecurityContexts() {
        return new DelegatingSecurityContextRepository(
                new RequestAttributeSecurityContextRepository(),
                new HttpSessionSecurityContextRepository());
    }

    @Bean
    CsrfTokenRepository apiCsrfTokens() {
        var repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName(CSRF_HEADER);
        return repository;
    }

    @Bean
    CsrfTokenRequestHandler apiCsrfRequestHandler() {
        return new CsrfTokenRequestHandler() {
            private final XorCsrfTokenRequestAttributeHandler delegate =
                    new XorCsrfTokenRequestAttributeHandler();

            @Override
            public void handle(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    Supplier<CsrfToken> deferredToken) {
                delegate.handle(request, response, deferredToken);
            }

            @Override
            public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
                if (request.getHeader(token.getHeaderName()) == null) {
                    return null;
                }
                return delegate.resolveCsrfTokenValue(request, token);
            }
        };
    }

    @Bean
    SessionAuthenticationStrategy apiSessionAuthentication(
            CsrfTokenRepository tokens, CsrfTokenRequestHandler requestHandler) {
        var csrf = new CsrfAuthenticationStrategy(tokens);
        csrf.setRequestHandler(requestHandler);
        return new CompositeSessionAuthenticationStrategy(
                List.of(new ChangeSessionIdAuthenticationStrategy(), csrf));
    }

    @Bean
    SecurityFilterChain apiSecurity(
            HttpSecurity http,
            SecurityContextRepository contexts,
            CsrfTokenRepository tokens,
            CsrfTokenRequestHandler requestHandler,
            AccountSessionVersions versions,
            ObjectMapper mapper)
            throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher logout = paths.matcher(HttpMethod.POST, AUTH_PATH + "/logout");
        RequestMatcher publicPosts =
                new OrRequestMatcher(
                        paths.matcher(HttpMethod.POST, AUTH_PATH + "/login"),
                        paths.matcher(HttpMethod.POST, AUTH_PATH + "/register"),
                        paths.matcher(HttpMethod.POST, AUTH_PATH + "/password-reset/request"),
                        paths.matcher(HttpMethod.POST, AUTH_PATH + "/password-reset/confirm"),
                        logout);
        var trust = new AuthenticationTrustResolverImpl();

        http.securityMatcher(paths.matcher("/api/v1/**"))
                .securityContext(security -> security.securityContextRepository(contexts))
                .addFilterBefore(new RevokedAccountSessionFilter(versions), CsrfFilter.class)
                .authorizeHttpRequests(
                        requests ->
                                requests.requestMatchers(
                                                paths.matcher(HttpMethod.GET, AUTH_PATH + "/csrf"),
                                                paths.matcher(
                                                        HttpMethod.GET,
                                                        "/api/v1/avatars/{owner}/{key}.png"),
                                                paths.matcher(
                                                        HttpMethod.HEAD,
                                                        "/api/v1/avatars/{owner}/{key}.png"),
                                                publicPosts)
                                        .permitAll()
                                        .anyRequest()
                                        .authenticated())
                .csrf(
                        csrf ->
                                csrf.csrfTokenRepository(tokens)
                                        .csrfTokenRequestHandler(requestHandler))
                .requestCache(cache -> cache.disable())
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(
                                                (request, response, failure) ->
                                                        unauthenticated(mapper, response))
                                        .accessDeniedHandler(
                                                (request, response, failure) -> {
                                                    boolean authenticated =
                                                            trust.isAuthenticated(
                                                                    SecurityContextHolder
                                                                            .getContext()
                                                                            .getAuthentication());
                                                    if (failure instanceof CsrfException
                                                            && (authenticated
                                                                    || publicPosts.matches(
                                                                            request))) {
                                                        writeError(
                                                                mapper,
                                                                response,
                                                                403,
                                                                ApiErrorCode.INVALID_CSRF_TOKEN,
                                                                "CSRF-токен отсутствует или недействителен");
                                                    } else if (!authenticated) {
                                                        unauthenticated(mapper, response);
                                                    } else {
                                                        writeError(
                                                                mapper,
                                                                response,
                                                                403,
                                                                ApiErrorCode.FORBIDDEN,
                                                                "Доступ запрещён");
                                                    }
                                                }))
                .logout(
                        config ->
                                config.logoutRequestMatcher(logout)
                                        .logoutSuccessHandler(
                                                (request, response, authentication) ->
                                                        logoutComplete(response)));
        return http.build();
    }

    private static void logoutComplete(HttpServletResponse response) {
        ResponseCookie expired =
                ResponseCookie.from("JSESSIONID", "")
                        .path("/")
                        .httpOnly(true)
                        .secure(true)
                        .sameSite("Lax")
                        .maxAge(0)
                        .build();
        response.addHeader(HttpHeaders.SET_COOKIE, expired.toString());
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private static void unauthenticated(ObjectMapper mapper, HttpServletResponse response)
            throws IOException {
        writeError(
                mapper,
                response,
                HttpServletResponse.SC_UNAUTHORIZED,
                ApiErrorCode.UNAUTHENTICATED,
                "Требуется аутентификация");
    }

    private static void writeError(
            ObjectMapper mapper,
            HttpServletResponse response,
            int status,
            ApiErrorCode code,
            String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        mapper.writeValue(response.getOutputStream(), new ApiError(code, message));
    }
}
