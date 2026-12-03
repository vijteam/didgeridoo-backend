package io.github.vijteam.didgeridoo.identity.internal.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.GenericContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, AccountEmailHttpTest.MailpitConfiguration.class})
class AccountEmailHttpTest {
    private static final String VERIFY = "/users/me/email/verification";
    private static final String RESEND = VERIFY + "/resend";
    private static final String REQUEST_RESET = "/auth/password-reset/request";
    private static final String CONFIRM_RESET = "/auth/password-reset/confirm";
    private static final String PASSWORD = "registration-password_05";
    private static final String NEW_PASSWORD = "recovered-password_05";
    private static final String BLOCKED_PASSWORD = "compromised-fixture_05";
    private static final Pattern CODE_IN_MAIL = Pattern.compile("Код Didgeridoo: ([0-9]{6})");

    @TempDir static Path passwordRanges;
    @LocalServerPort private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JsonMapper mapper;
    @Autowired private GenericContainer<?> mailpit;
    @MockitoSpyBean private JavaMailSender smtp;
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("DIDGERIDOO_PWNED_PASSWORDS_DIR", () -> passwordRanges.toString());
        properties.add(
                "ACCOUNT_TOKEN_HMAC_KEY", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
    }

    @BeforeAll
    static void preparePasswordRanges() throws Exception {
        writeRange(PASSWORD, false);
        writeRange(NEW_PASSWORD, false);
        writeRange(BLOCKED_PASSWORD, true);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM account_mail_ip_windows");
        http.close();
    }

    @Test
    void verifiesWithNewCodeOnlyAndPersistsFiveRejectedAttempts() throws Exception {
        var user = register(newAddress());
        assertThat(get("/users/me", user.session().cookie()).statusCode()).isEqualTo(200);
        String firstCode = mailCode(user.email(), 1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT token_hash FROM account_tokens WHERE user_id = ?",
                                String.class,
                                user.id()))
                .matches("[0-9a-f]{64}");
        assertThat(
                        jdbc.queryForObject(
                                """
                SELECT extract(epoch FROM expires_at - created_at)::integer
                FROM account_tokens WHERE user_id = ?
                """,
                                Integer.class,
                                user.id()))
                .isEqualTo(900);
        assertError(post(RESEND, null, user.session()), 429, "ACCOUNT_CODE_RATE_LIMITED");

        String wrong = firstCode.equals("000000") ? "000001" : "000000";
        for (int attempt = 1; attempt <= 5; attempt++) {
            assertError(
                    post(VERIFY, Map.of("code", wrong), user.session()),
                    400,
                    "INVALID_ACCOUNT_CODE");
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT attempts FROM account_tokens WHERE user_id = ?",
                                    Integer.class,
                                    user.id()))
                    .isEqualTo(attempt);
        }
        assertError(
                post(VERIFY, Map.of("code", firstCode), user.session()),
                400,
                "INVALID_ACCOUNT_CODE");
        bypassCooldown(user.id());
        assertThat(post(RESEND, null, user.session()).statusCode()).isEqualTo(202);
        String replacement = mailCode(user.email(), 2);
        assertThat(replacement).isNotEqualTo(firstCode);
        assertError(
                post(VERIFY, Map.of("code", firstCode), user.session()),
                400,
                "INVALID_ACCOUNT_CODE");
        assertThat(post(VERIFY, Map.of("code", replacement), user.session()).statusCode())
                .isEqualTo(204);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT email_verified_at IS NOT NULL FROM users WHERE id = ?",
                                Boolean.class,
                                user.id()))
                .isTrue();
        assertError(
                post(VERIFY, Map.of("code", replacement), user.session()),
                400,
                "INVALID_ACCOUNT_CODE");
    }

    @Test
    void resetIsGenericAndConsumesCodeWithPasswordAndAllSessionRevocations() throws Exception {
        var user = register(newAddress());
        String verification = mailCode(user.email(), 1);
        var unverifiedAccount = register(newAddress());
        mailCode(unverifiedAccount.email(), 1);
        var anonymous = grant(null);
        String unknown = newAddress();
        var unavailable = post(REQUEST_RESET, Map.of("email", unknown), anonymous);
        var unverified = post(REQUEST_RESET, Map.of("email", unverifiedAccount.email()), anonymous);
        assertThat(unavailable.statusCode()).isEqualTo(202);
        assertThat(unverified.statusCode()).isEqualTo(202);
        assertThat(unavailable.body()).isEmpty();
        assertThat(unverified.body()).isEqualTo(unavailable.body());
        assertError(
                post(CONFIRM_RESET, reset(unknown, "000000", NEW_PASSWORD), anonymous),
                400,
                "INVALID_ACCOUNT_CODE");
        assertError(
                post(CONFIRM_RESET, reset(user.email(), verification, NEW_PASSWORD), anonymous),
                400,
                "INVALID_ACCOUNT_CODE");
        assertThat(post(VERIFY, Map.of("code", verification), user.session()).statusCode())
                .isEqualTo(204);

        var loggedIn = post("/auth/login", credentials(user.email(), PASSWORD), grant(null));
        assertThat(loggedIn.statusCode()).isEqualTo(200);
        assertThat(post(REQUEST_RESET, Map.of("email", user.email()), anonymous).statusCode())
                .isEqualTo(202);
        String resetCode = mailCode(user.email(), 2);
        var blocked =
                post(CONFIRM_RESET, reset(user.email(), resetCode, BLOCKED_PASSWORD), anonymous);
        assertError(blocked, 400, "VALIDATION_FAILED");
        assertThat(mapper.readTree(blocked.body()).at("/fieldErrors/0/code").asString())
                .isEqualTo("COMPROMISED_PASSWORD");
        assertThat(get("/users/me", cookie(loggedIn)).statusCode()).isEqualTo(200);

        var confirm = post(CONFIRM_RESET, reset(user.email(), resetCode, NEW_PASSWORD), anonymous);
        assertThat(confirm.statusCode()).isEqualTo(204);
        assertThat(confirm.headers().allValues("Set-Cookie")).isEmpty();
        assertError(get("/users/me", user.session().cookie()), 401, "UNAUTHENTICATED");
        assertError(get("/users/me", cookie(loggedIn)), 401, "UNAUTHENTICATED");
        assertError(
                post(CONFIRM_RESET, reset(user.email(), resetCode, NEW_PASSWORD), anonymous),
                400,
                "INVALID_ACCOUNT_CODE");
        assertError(
                post("/auth/login", credentials(user.email(), PASSWORD), grant(null)),
                401,
                "INVALID_CREDENTIALS");
        assertThat(
                        post("/auth/login", credentials(user.email(), NEW_PASSWORD), grant(null))
                                .statusCode())
                .isEqualTo(200);
    }

    @Test
    void expiresCodesAndAppliesAccountAndIpLimits() throws Exception {
        var user = register(newAddress());
        String expired = mailCode(user.email(), 1);
        jdbc.update(
                "UPDATE account_tokens SET expires_at = now() - interval '1 second' WHERE user_id = ?",
                user.id());
        assertError(
                post(VERIFY, Map.of("code", expired), user.session()), 400, "INVALID_ACCOUNT_CODE");
        for (int sent = 2; sent <= 5; sent++) {
            bypassCooldown(user.id());
            assertThat(post(RESEND, null, user.session()).statusCode()).isEqualTo(202);
            mailCode(user.email(), sent);
        }
        bypassCooldown(user.id());
        assertError(post(RESEND, null, user.session()), 429, "ACCOUNT_CODE_RATE_LIMITED");
        var other = register(newAddress());
        mailCode(other.email(), 1);
        bypassCooldown(other.id());
        jdbc.update("UPDATE account_mail_ip_windows SET requests = 20");
        assertError(post(RESEND, null, other.session()), 429, "ACCOUNT_CODE_RATE_LIMITED");
        assertThat(post(REQUEST_RESET, Map.of("email", other.email()), grant(null)).statusCode())
                .isEqualTo(202);
    }

    @Test
    void smtpFailureDoesNotRollBackRegistration() throws Exception {
        String address = newAddress();
        doThrow(new MailSendException("SMTP unavailable"))
                .when(smtp)
                .send(argThat((SimpleMailMessage message) -> to(message, address)));
        var user = register(address);
        verify(smtp, timeout(8000))
                .send(argThat((SimpleMailMessage message) -> to(message, address)));
        assertThat(get("/users/me", user.session().cookie()).statusCode()).isEqualTo(200);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM account_tokens WHERE user_id = ?",
                                Integer.class,
                                user.id()))
                .isEqualTo(1);
    }

    private static boolean to(SimpleMailMessage message, String address) {
        return message != null && java.util.Arrays.asList(message.getTo()).contains(address);
    }

    private void bypassCooldown(UUID userId) {
        jdbc.update(
                "UPDATE account_tokens SET created_at = created_at - interval '61 seconds' WHERE user_id = ?",
                userId);
    }

    private String mailCode(String email, int expectedMessages) throws Exception {
        Instant deadline = Instant.now().plusSeconds(20);
        do {
            var messages = new ArrayList<JsonNode>();
            for (var message : mailpit("/api/v1/messages").get("messages")) {
                if (email.equals(message.at("/To/0/Address").asString())) {
                    messages.add(message);
                }
            }
            if (messages.size() >= expectedMessages) {
                String id = messages.getFirst().get("ID").asString();
                var code =
                        CODE_IN_MAIL.matcher(
                                mailpit("/api/v1/message/" + id).get("Text").asString());
                assertThat(code.find()).isTrue();
                return code.group(1);
            }
            Thread.sleep(100);
        } while (Instant.now().isBefore(deadline));
        long issued =
                jdbc.queryForObject(
                        "SELECT count(*) FROM account_tokens JOIN users ON users.id = account_tokens.user_id WHERE users.email = CAST(? AS citext)",
                        Long.class,
                        email);
        throw new AssertionError("Expected account email did not arrive; issued codes: " + issued);
    }

    private JsonNode mailpit(String path) throws Exception {
        var request =
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://"
                                                + mailpit.getHost()
                                                + ":"
                                                + mailpit.getMappedPort(8025)
                                                + path))
                        .timeout(Duration.ofSeconds(5))
                        .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private Account register(String email) throws Exception {
        var response =
                post(
                        "/auth/register",
                        Map.of(
                                "username",
                                email.substring(0, email.indexOf('@')),
                                "email",
                                email,
                                "displayName",
                                "Mail test",
                                "password",
                                PASSWORD),
                        grant(null));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return new Account(
                UUID.fromString(mapper.readTree(response.body()).get("id").asString()),
                email,
                grant(cookie(response)));
    }

    private Session grant(String cookie) throws Exception {
        var response = get("/auth/csrf", cookie);
        assertThat(response.statusCode()).isEqualTo(200);
        return new Session(
                cookie == null ? cookie(response) : cookie,
                mapper.readTree(response.body()).get("token").asString());
    }

    private HttpResponse<String> get(String path, String cookie) throws Exception {
        var request = request(path);
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, Map<String, String> body, Session session)
            throws Exception {
        var request =
                request(path)
                        .header("Cookie", session.cookie())
                        .header("X-CSRF-TOKEN", session.csrf());
        if (body == null) {
            request.POST(HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .timeout(Duration.ofSeconds(15));
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(mapper.readTree(response.body()).get("code").asString()).isEqualTo(code);
    }

    private static String cookie(HttpResponse<String> response) {
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    }

    private static Map<String, String> credentials(String email, String password) {
        return Map.of("identifier", email, "password", password);
    }

    private static Map<String, String> reset(String email, String code, String password) {
        return Map.of("email", email, "code", code, "password", password);
    }

    private static String newAddress() {
        return "mail-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private static void writeRange(String password, boolean blocked) throws Exception {
        byte[] hash =
                MessageDigest.getInstance("SHA-1")
                        .digest(password.getBytes(StandardCharsets.UTF_8));
        String digest = HexFormat.of().withUpperCase().formatHex(hash);
        Files.writeString(
                passwordRanges.resolve(digest.substring(0, 5) + ".txt"),
                (blocked ? digest.substring(5) : "0".repeat(35)) + ":1\n");
    }

    private record Account(UUID id, String email, Session session) {}

    private record Session(String cookie, String csrf) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class MailpitConfiguration {
        @Bean
        GenericContainer<?> mailpit() {
            return new GenericContainer<>("axllent/mailpit:v1.34.1").withExposedPorts(1025, 8025);
        }

        @Bean
        DynamicPropertyRegistrar smtpProperties(GenericContainer<?> mailpit) {
            return properties -> {
                properties.add("spring.mail.host", mailpit::getHost);
                properties.add("spring.mail.port", () -> mailpit.getMappedPort(1025));
            };
        }
    }
}
