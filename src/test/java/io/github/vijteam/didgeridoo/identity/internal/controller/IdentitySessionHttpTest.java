package io.github.vijteam.didgeridoo.identity.internal.controller;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class IdentitySessionHttpTest {
    private static final String PASSWORD = " fixture:Correct-74+river-Map ";
    private static final String SPACES = "/spaces";
    private static final String ME = "/users/me";
    private static final String USERNAME = "/users/me/username";
    private static final String PROFILE = "/profiles/me";
    private static final String SESSION_COOKIE = "JSESSIONID=";

    @TempDir static Path passwordRanges;

    @LocalServerPort private int port;
    @Autowired private ServletContext servletContext;
    @Autowired private UserRepository users;
    @Autowired private JsonMapper mapper;

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @DynamicPropertySource
    static void configurePasswordRanges(DynamicPropertyRegistry properties) {
        properties.add("DIDGERIDOO_PWNED_PASSWORDS_DIR", () -> passwordRanges.toString());
    }

    @BeforeAll
    static void writePasswordRange() throws Exception {
        byte[] hash =
                MessageDigest.getInstance("SHA-1")
                        .digest(PASSWORD.getBytes(StandardCharsets.UTF_8));
        String prefix = HexFormat.of().withUpperCase().formatHex(hash).substring(0, 5);
        Files.writeString(passwordRanges.resolve(prefix + ".txt"), "0".repeat(35) + ":1\n");
    }

    @AfterEach
    void closeClient() {
        http.close();
    }

    @Test
    void registerRotatesSessionAndCsrfAndLogoutInvalidatesOnlyCurrentSession() throws Exception {
        var account = newAccount();
        assertThat(servletContext.getSessionTimeout()).isEqualTo(24 * 60);
        assertError(get(SPACES, null), 401, "UNAUTHENTICATED");
        assertError(
                send("POST", "/auth/register", registration(account), null, null),
                403,
                "INVALID_CSRF_TOKEN");

        var anonymous = grant(null);
        var registration = register(account, anonymous);
        var user = json(registration, 201);
        assertThat(user.get("avatarUrl").isNull()).isTrue();
        assertThat(user.get("username").asString()).isEqualTo(account.username());
        String currentCookie = cookie(registration);
        assertThat(currentCookie).isNotEqualTo(anonymous.cookie());
        assertCookieFlags(registration);
        assertError(get(SPACES, anonymous.cookie()), 401, "UNAUTHENTICATED");
        json(get(SPACES, currentCookie), 200);

        var secondSession = login(account.username(), PASSWORD, grant(null));
        json(secondSession, 200);
        assertError(
                send("POST", "/auth/logout", null, currentCookie, anonymous.token()),
                403,
                "INVALID_CSRF_TOKEN");
        var current = grant(currentCookie);
        var logout = send("POST", "/auth/logout", null, current.cookie(), current.token());
        assertThat(logout.statusCode()).isEqualTo(204);
        assertThat(logout.body()).isEmpty();
        assertCookieFlags(logout);
        assertThat(cookieHeader(logout).toLowerCase(Locale.ROOT)).contains("max-age=0");
        assertError(get(SPACES, currentCookie), 401, "UNAUTHENTICATED");
        json(get(SPACES, cookie(secondSession)), 200);
    }

    @Test
    void loginAcceptsUsernameOrEmailAndPreservesPasswordWhitespace() throws Exception {
        var account = newAccount();
        var registered = register(account, grant(null));
        String userId = json(registered, 201).get("id").asString();
        var anonymous = grant(null);
        assertError(
                send(
                        "POST",
                        "/auth/login",
                        Map.of("identifier", account.username(), "password", PASSWORD),
                        anonymous.cookie(),
                        null),
                403,
                "INVALID_CSRF_TOKEN");

        var badPassword = login(account.username(), PASSWORD.strip(), anonymous);
        var missingUser = login("missing-" + account.username(), PASSWORD, anonymous);
        assertError(badPassword, 401, "INVALID_CREDENTIALS");
        assertThat(json(badPassword, 401)).isEqualTo(json(missingUser, 401));
        assertError(get(SPACES, anonymous.cookie()), 401, "UNAUTHENTICATED");

        var byUsername = login(account.username().toUpperCase(Locale.ROOT), PASSWORD, anonymous);
        String newCookie = cookie(byUsername);
        assertThat(json(byUsername, 200).get("id").asString()).isEqualTo(userId);
        assertThat(newCookie).isNotEqualTo(anonymous.cookie());
        assertCookieFlags(byUsername);
        assertError(get(SPACES, anonymous.cookie()), 401, "UNAUTHENTICATED");
        assertError(
                send("POST", "/auth/logout", null, newCookie, anonymous.token()),
                403,
                "INVALID_CSRF_TOKEN");

        var byEmail = login(account.email().toUpperCase(Locale.ROOT), PASSWORD, grant(null));
        assertThat(json(byEmail, 200).get("id").asString()).isEqualTo(userId);
        json(get(SPACES, cookie(byEmail)), 200);
    }

    @Test
    void rejectsMissingForeignAndQueryOnlyCsrfAndAcceptsAnonymousLogout() throws Exception {
        var current = grant(null);
        var other = grant(null);
        assertError(
                send("POST", "/auth/logout", null, current.cookie(), null),
                403,
                "INVALID_CSRF_TOKEN");
        assertError(
                send("POST", "/auth/logout", null, current.cookie(), other.token()),
                403,
                "INVALID_CSRF_TOKEN");
        String encodedToken = URLEncoder.encode(current.token(), StandardCharsets.UTF_8);
        assertError(
                send("POST", "/auth/logout?_csrf=" + encodedToken, null, current.cookie(), null),
                403,
                "INVALID_CSRF_TOKEN");
        assertError(
                send(
                        "POST",
                        "/auth/login",
                        Map.of("identifier", "", "password", 123),
                        current.cookie(),
                        current.token()),
                400,
                "VALIDATION_FAILED");
        var logout = send("POST", "/auth/logout", null, current.cookie(), current.token());
        assertThat(logout.statusCode()).isEqualTo(204);
        assertCookieFlags(logout);
        assertError(
                send("POST", "/auth/logout", null, current.cookie(), current.token()),
                403,
                "INVALID_CSRF_TOKEN");
    }

    @Test
    void profileUpdatesKeepUuidAndSpaceAccessAfterUsernameIsReused() throws Exception {
        var account = newAccount();
        var registration = register(account, grant(null));
        var original = json(registration, 201);
        String id = original.get("id").asString();
        var session = grant(cookie(registration));
        assertThat(json(get(ME, session.cookie()), 200)).isEqualTo(original);
        var space =
                send(
                        "POST",
                        SPACES,
                        Map.of("name", account.username()),
                        session.cookie(),
                        session.token(),
                        "Idempotency-Key",
                        UUID.randomUUID().toString());
        String spacePath = SPACES + "/" + json(space, 201).get("id").asString();

        String uppercase = account.username().toUpperCase(Locale.ROOT);
        assertThat(json(rename(uppercase, PASSWORD, session), 200).get("username").asString())
                .isEqualTo(uppercase);
        String renamed = "renamed-" + account.username();
        var changed = rename(renamed, PASSWORD, session);
        assertThat(changed.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(json(changed, 200).get("id").asString()).isEqualTo(id);
        var updated = patch(PROFILE, Map.of("displayName", "\u00a0Cafe\u0301 😀\u2003"), session);
        assertThat(updated.headers().allValues("Set-Cookie")).isEmpty();
        var profile = json(updated, 200);
        assertThat(profile.get("displayName").asString()).isEqualTo("Café 😀");
        assertThat(profile.get("username").asString()).isEqualTo(renamed);
        assertThat(profile.get("email").asString()).isEqualTo(account.email());
        var replacement =
                register(new Account(account.username(), newAccount().email()), grant(null));
        assertThat(json(replacement, 201).get("id").asString()).isNotEqualTo(id);
        assertThat(json(get(ME, session.cookie()), 200)).isEqualTo(profile);
        json(get(spacePath, session.cookie()), 200);
        json(get(spacePath + "/tasks", session.cookie()), 200);
        assertError(get(spacePath, cookie(replacement)), 404, "NOT_FOUND");
    }

    @Test
    void profileRequiresSessionAndCsrfAndRejectsInvalidDisplayName() throws Exception {
        assertError(get(ME, null), 401, "UNAUTHENTICATED");
        var anonymous = grant(null);
        var displayName = Map.of("displayName", "Updated");
        assertError(patch(PROFILE, displayName, anonymous), 401, "UNAUTHENTICATED");
        assertError(rename("unavailable", PASSWORD, anonymous), 401, "UNAUTHENTICATED");

        var registration = register(newAccount(), grant(null));
        var session = grant(cookie(registration));
        var withoutCsrf = new Grant(session.cookie(), null);
        assertError(patch(PROFILE, displayName, withoutCsrf), 403, "INVALID_CSRF_TOKEN");
        assertError(rename("unavailable", PASSWORD, withoutCsrf), 403, "INVALID_CSRF_TOKEN");
        assertFieldError(
                patch(PROFILE, Map.of("displayName", "\u00a0"), session), "displayName", "BLANK");
        assertFieldError(
                patch(PROFILE, Map.of("displayName", "Name\u202e"), session),
                "displayName",
                "INVALID_FORMAT");
        assertThat(json(get(ME, session.cookie()), 200)).isEqualTo(json(registration, 201));
    }

    @Test
    void renameRequiresCurrentPasswordAndRejectsReservedOrExistingUsername() throws Exception {
        var registration = register(newAccount(), grant(null));
        var taken = newAccount();
        json(register(taken, grant(null)), 201);
        var session = grant(cookie(registration));
        String candidate = newAccount().username();
        assertFieldError(
                patch(USERNAME, Map.of("username", candidate), session), "password", "REQUIRED");
        assertFieldError(rename(candidate, "", session), "password", "REQUIRED");
        assertError(rename(candidate, PASSWORD.strip(), session), 403, "INVALID_CURRENT_PASSWORD");
        assertFieldError(rename("AdMiN", PASSWORD, session), "username", "RESERVED");
        assertError(
                rename(taken.username().toUpperCase(Locale.ROOT), PASSWORD, session),
                409,
                "USERNAME_UNAVAILABLE");
        assertThat(json(get(ME, session.cookie()), 200)).isEqualTo(json(registration, 201));
    }

    @Test
    void concurrentRenamesHaveOneWinnerAndLeaveOtherAccountUnchanged() throws Exception {
        var first = newAccount();
        var second = newAccount();
        var firstRegistration = register(first, grant(null));
        var secondRegistration = register(second, grant(null));
        var firstSession = grant(cookie(firstRegistration));
        var secondSession = grant(cookie(secondRegistration));
        String candidate = newAccount().username();
        String uppercase = candidate.toUpperCase(Locale.ROOT);
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstRename =
                    executor.submit(
                            () -> {
                                barrier.await(10, TimeUnit.SECONDS);
                                return rename(candidate, PASSWORD, firstSession);
                            });
            var secondRename =
                    executor.submit(
                            () -> {
                                barrier.await(10, TimeUnit.SECONDS);
                                return rename(uppercase, PASSWORD, secondSession);
                            });
            var firstResponse = firstRename.get(25, TimeUnit.SECONDS);
            var secondResponse = secondRename.get(25, TimeUnit.SECONDS);
            assertThat(new int[] {firstResponse.statusCode(), secondResponse.statusCode()})
                    .containsExactlyInAnyOrder(200, 409);
            boolean firstWon = firstResponse.statusCode() == 200;
            assertError(firstWon ? secondResponse : firstResponse, 409, "USERNAME_UNAVAILABLE");
            var loser = firstWon ? secondSession : firstSession;
            assertThat(json(get(ME, loser.cookie()), 200))
                    .isEqualTo(json(firstWon ? secondRegistration : firstRegistration, 201));
            var winner = firstWon ? firstSession : secondSession;
            var winnerProfile = json(get(ME, winner.cookie()), 200);
            assertThat(winnerProfile.get("username").asString())
                    .isEqualTo(firstWon ? candidate : uppercase);
            assertThat(winnerProfile.get("id"))
                    .isEqualTo(
                            json(firstWon ? firstRegistration : secondRegistration, 201).get("id"));
        }
    }

    @Test
    void loginSupportsLegacyBcryptWithoutTruncatingPassword() throws Exception {
        var account = newAccount();
        String legacyPassword = "B".repeat(69) + "z9!";
        var user =
                users.saveAndFlush(
                        new User(
                                account.username(),
                                "Legacy",
                                account.email(),
                                new BCryptPasswordEncoder().encode(legacyPassword)));
        var anonymous = grant(null);
        assertError(
                login(account.username(), legacyPassword + "extra", anonymous),
                401,
                "INVALID_CREDENTIALS");
        assertThat(
                        json(login(account.username(), legacyPassword, anonymous), 200)
                                .get("id")
                                .asString())
                .isEqualTo(user.getId().toString());
    }

    private HttpResponse<String> register(Account account, Grant grant) throws Exception {
        return send("POST", "/auth/register", registration(account), grant.cookie(), grant.token());
    }

    private HttpResponse<String> rename(String username, String password, Grant session)
            throws Exception {
        return patch(USERNAME, Map.of("username", username, "password", password), session);
    }

    private HttpResponse<String> patch(String path, Map<String, String> fields, Grant session)
            throws Exception {
        return send("PATCH", path, fields, session.cookie(), session.token());
    }

    private void assertFieldError(HttpResponse<String> response, String field, String code) {
        assertError(response, 400, "VALIDATION_FAILED");
        var errors = json(response, 400).get("fieldErrors");
        assertThat(errors.size()).isEqualTo(1);
        assertThat(errors.get(0).get("field").asString()).isEqualTo(field);
        assertThat(errors.get(0).get("code").asString()).isEqualTo(code);
    }

    private static Map<String, String> registration(Account account) {
        return Map.of(
                "username",
                account.username(),
                "displayName",
                "Test User",
                "email",
                account.email(),
                "password",
                PASSWORD);
    }

    private HttpResponse<String> login(String identifier, String password, Grant grant)
            throws Exception {
        return send(
                "POST",
                "/auth/login",
                Map.of("identifier", identifier, "password", password),
                grant.cookie(),
                grant.token());
    }

    private Grant grant(String cookie) throws Exception {
        var response = get("/auth/csrf", cookie);
        String token = json(response, 200).get("token").asString();
        assertThat(token).isNotBlank();
        assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
        if (cookie == null) {
            assertCookieFlags(response);
        }
        return new Grant(cookie == null ? cookie(response) : cookie, token);
    }

    private HttpResponse<String> get(String path, String cookie) throws Exception {
        return send("GET", path, null, cookie, null);
    }

    private HttpResponse<String> send(
            String method,
            String path,
            Map<String, ?> body,
            String cookie,
            String csrf,
            String... headers)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                        .timeout(Duration.ofSeconds(15))
                        .header("Accept", "application/json");
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        if (csrf != null) {
            request.header("X-CSRF-TOKEN", csrf);
        }
        if (headers.length > 0) {
            request.headers(headers);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(
                            method,
                            HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        var error = json(response, status);
        assertThat(error.get("code").asString()).isEqualTo(code);
        assertThat(error.has("fieldErrors")).isEqualTo(status == 400);
    }

    private JsonNode json(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/json");
        return mapper.readTree(response.body());
    }

    private static String cookie(HttpResponse<String> response) {
        return cookieHeader(response).split(";", 2)[0];
    }

    private static String cookieHeader(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(value -> value.startsWith(SESSION_COOKIE))
                .findFirst()
                .orElseThrow();
    }

    private static void assertCookieFlags(HttpResponse<String> response) {
        assertThat(cookieHeader(response).toLowerCase(Locale.ROOT).split(";\\s*"))
                .contains("path=/", "secure", "httponly", "samesite=lax");
    }

    private static Account newAccount() {
        String username = "identity-" + UUID.randomUUID().toString().substring(0, 8);
        return new Account(username, username + "@example.com");
    }

    private record Grant(String cookie, String token) {}

    private record Account(String username, String email) {}
}
