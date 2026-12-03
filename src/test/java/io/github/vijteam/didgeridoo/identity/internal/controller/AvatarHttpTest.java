package io.github.vijteam.didgeridoo.identity.internal.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.identity.api.UserDirectory;
import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarService;
import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarStorage;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.imageio.ImageIO;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class AvatarHttpTest {
    private static final String AVATAR = "/api/v1/profiles/me/avatar";
    private static final String ME = "/api/v1/users/me";
    private static final String PUBLIC_BASE = "https://avatars.didgeridoo.test";
    private static final String PASSWORD = "avatar-http-fixture";
    private static final String BOUNDARY = "avatar-test-boundary";

    @TempDir static Path temp;
    @Autowired private UserRepository users;
    @Autowired private UserDirectory directory;
    @Autowired private PasswordEncoder passwords;
    @Autowired private JsonMapper mapper;
    @Autowired private AvatarService avatars;
    @Autowired private PlatformTransactionManager transactions;
    @MockitoSpyBean private AvatarStorage storage;
    @LocalServerPort private int port;
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        properties.add("AVATAR_STORAGE_DIRECTORY", () -> storageRoot().toString());
        properties.add("AVATAR_PUBLIC_BASE_URL", () -> PUBLIC_BASE);
    }

    @AfterEach
    void closeClient() {
        http.close();
    }

    @Test
    void uploadsPngAndReplacesWithJpegThenDeletesIdempotently() throws Exception {
        var owner = account();
        URI first = url(upload(owner.session(), image("png", 400, 240)), 200);
        assertThat(first.toString())
                .startsWith(PUBLIC_BASE + "/api/v1/avatars/" + owner.id() + "/");
        assertThat(Files.isRegularFile(diskPath(first))).isTrue();
        assertThat(directory.findById(owner.id()).orElseThrow().avatarUrl())
                .isEqualTo(first.toString());
        assertThat(directory.findByUsername(owner.username()).orElseThrow().avatarUrl())
                .isEqualTo(first.toString());
        assertThat(directory.findByIds(Set.of(owner.id())).get(owner.id()).avatarUrl())
                .isEqualTo(first.toString());
        assertThat(url(get(ME, owner.session()), 200)).isEqualTo(first);
        assertPng(get(first.getPath(), null));

        // The multipart filename and MIME type are deliberately inconsistent with the JPEG.
        URI second = url(upload(owner.session(), image("jpeg", 240, 300)), 200);
        assertThat(second).isNotEqualTo(first);
        assertPng(get(second.getPath(), null));
        assertThat(Files.exists(diskPath(first))).isFalse();
        assertError(get(first.getPath(), null), 404, "NOT_FOUND");
        var differentOwner = account();
        assertThat(send("DELETE", AVATAR, differentOwner.session(), null, null).statusCode())
                .isEqualTo(204);
        assertThat(url(get(ME, owner.session()), 200)).isEqualTo(second);

        assertThat(send("DELETE", AVATAR, owner.session(), null, null).statusCode()).isEqualTo(204);
        assertThat(send("DELETE", AVATAR, owner.session(), null, null).statusCode()).isEqualTo(204);
        assertThat(json(get(ME, owner.session()), 200).get("avatarUrl").isNull()).isTrue();
        assertThat(directory.findById(owner.id()).orElseThrow().avatarUrl()).isNull();
        assertThat(Files.exists(diskPath(second))).isFalse();
        assertError(get(second.getPath(), null), 404, "NOT_FOUND");
    }

    @Test
    void enforcesAuthenticationCsrfAndUploadValidation() throws Exception {
        byte[] picture = image("png", 200, 200);
        assertError(upload(grant(null), picture), 401, "UNAUTHENTICATED");
        var owner = account();
        var missingCsrf = new Session(owner.session().cookie(), null);
        assertError(upload(missingCsrf, picture), 403, "INVALID_CSRF_TOKEN");
        assertError(send("DELETE", AVATAR, missingCsrf, null, null), 403, "INVALID_CSRF_TOKEN");
        assertField(uploadParts(owner.session()), "REQUIRED");
        assertField(uploadParts(owner.session(), picture, picture), "INVALID_IMAGE");
        assertField(upload(owner.session(), new byte[] {1, 2, 3}), "INVALID_IMAGE");
        assertField(upload(owner.session(), image("png", 199, 240)), "INVALID_DIMENSIONS");
        assertError(upload(owner.session(), image("gif", 200, 200)), 415, "UNSUPPORTED_MEDIA_TYPE");
        assertError(
                upload(owner.session(), new byte[5 * 1024 * 1024 + 1]), 413, "PAYLOAD_TOO_LARGE");
        assertThat(json(get(ME, owner.session()), 200).get("avatarUrl").isNull()).isTrue();
    }

    @Test
    void storageFailureBeforeCommitPreservesProfileAndExistingAvatar() throws Exception {
        var owner = account();
        var original = url(upload(owner.session(), image("png", 210, 210)), 200);
        Path backup = temp.resolve("backup-" + owner.id());
        Files.move(storageRoot(), backup);
        Files.createFile(storageRoot());
        try {
            assertError(
                    upload(owner.session(), image("png", 240, 240)),
                    503,
                    "MEDIA_STORAGE_UNAVAILABLE");
            assertError(
                    send("DELETE", AVATAR, owner.session(), null, null),
                    503,
                    "MEDIA_STORAGE_UNAVAILABLE");
            assertError(get(original.getPath(), null), 503, "MEDIA_STORAGE_UNAVAILABLE");
            assertThat(url(get(ME, owner.session()), 200)).isEqualTo(original);
        } finally {
            Files.delete(storageRoot());
            Files.move(backup, storageRoot());
        }
        assertPng(get(original.getPath(), null));
    }

    @Test
    void rollbackRemovesOnlyTheNewFileAndPreservesOriginalAvatar() throws Exception {
        var owner = account();
        var original = url(upload(owner.session(), image("png", 220, 220)), 200);
        byte[] processed = image("png", 200, 200);
        String rolledBackKey =
                new TransactionTemplate(transactions)
                        .execute(
                                transaction -> {
                                    String key =
                                            avatars.replace(owner.id(), processed)
                                                    .getAvatarStorageKey();
                                    assertThat(Files.exists(storageRoot().resolve(key + ".png")))
                                            .isTrue();
                                    assertThat(Files.exists(diskPath(original))).isTrue();
                                    transaction.setRollbackOnly();
                                    return key;
                                });
        assertThat(Files.exists(storageRoot().resolve(rolledBackKey + ".png"))).isFalse();
        assertThat(url(get(ME, owner.session()), 200)).isEqualTo(original);
        assertPng(get(original.getPath(), null));
    }

    @Test
    void cleanupFailureCannotExposeRetiredFiles() throws Exception {
        var owner = account();
        var original = url(upload(owner.session(), image("png", 220, 220)), 200);
        UUID retired =
                UUID.fromString(diskPath(original).getFileName().toString().replace(".png", ""));
        doThrow(new IOException("test storage cleanup failure")).when(storage).delete(retired);
        var replacement = url(upload(owner.session(), image("png", 240, 240)), 200);
        assertThat(Files.exists(diskPath(original))).isTrue();
        assertError(get(original.getPath(), null), 404, "NOT_FOUND");
        assertError(
                get(
                        replacement
                                .getPath()
                                .replace(owner.id().toString(), UUID.randomUUID().toString()),
                        null),
                404,
                "NOT_FOUND");
        assertError(
                get("/api/v1/avatars/" + owner.id() + "/not-a-key.png", null), 404, "NOT_FOUND");
        assertThat(url(get(ME, owner.session()), 200)).isEqualTo(replacement);
        assertPng(get(replacement.getPath(), null));
    }

    private Account account() throws Exception {
        String username = "ava-" + UUID.randomUUID().toString().substring(0, 10);
        var saved =
                users.saveAndFlush(
                        new User(
                                username,
                                "Avatar Test",
                                username + "@example.com",
                                passwords.encode(PASSWORD)));
        var login =
                send(
                        "POST",
                        "/api/v1/auth/login",
                        grant(null),
                        "application/json",
                        mapper.writeValueAsBytes(
                                Map.of("identifier", username, "password", PASSWORD)));
        assertThat(login.statusCode()).isEqualTo(200);
        return new Account(saved.getId(), username, grant(cookie(login)));
    }

    private Session grant(String cookie) throws Exception {
        var response = get("/api/v1/auth/csrf", cookie == null ? null : new Session(cookie, null));
        String token = json(response, 200).get("token").asString();
        return new Session(cookie == null ? cookie(response) : cookie, token);
    }

    private HttpResponse<byte[]> upload(Session session, byte[] bytes) throws Exception {
        return uploadParts(session, bytes);
    }

    private HttpResponse<byte[]> uploadParts(Session session, byte[]... uploads) throws Exception {
        var body = new ByteArrayOutputStream();
        for (byte[] upload : uploads) {
            body.write(
                    ("--"
                                    + BOUNDARY
                                    + "\r\n"
                                    + "Content-Disposition: form-data; name=\"avatar\"; filename=\"untrusted.gif\"\r\n"
                                    + "Content-Type: image/gif\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
            body.write(upload);
            body.write("\r\n".getBytes(StandardCharsets.US_ASCII));
        }
        body.write(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return send(
                "PUT",
                AVATAR,
                session,
                "multipart/form-data; boundary=" + BOUNDARY,
                body.toByteArray());
    }

    private HttpResponse<byte[]> get(String path, Session session) throws Exception {
        return send("GET", path, session, null, null);
    }

    private HttpResponse<byte[]> send(
            String method, String path, Session session, String mime, byte[] body)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .timeout(Duration.ofSeconds(15));
        if (session != null) {
            request.header("Cookie", session.cookie());
            if (session.csrf() != null) {
                request.header("X-CSRF-TOKEN", session.csrf());
            }
        }
        if (mime != null) {
            request.header("Content-Type", mime);
        }
        request.method(
                method,
                body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String cookie(HttpResponse<byte[]> response) {
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    }

    private JsonNode json(HttpResponse<byte[]> response, int status) {
        assertThat(response.statusCode())
                .as(new String(response.body(), StandardCharsets.UTF_8))
                .isEqualTo(status);
        return mapper.readTree(response.body());
    }

    private URI url(HttpResponse<byte[]> response, int status) {
        return URI.create(json(response, status).get("avatarUrl").asString());
    }

    private void assertError(HttpResponse<byte[]> response, int status, String code) {
        assertThat(json(response, status).get("code").asString()).isEqualTo(code);
    }

    private void assertField(HttpResponse<byte[]> response, String code) {
        assertError(response, 400, "VALIDATION_FAILED");
        assertThat(mapper.readTree(response.body()).at("/fieldErrors/0/code").asString())
                .isEqualTo(code);
    }

    private static void assertPng(HttpResponse<byte[]> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("image/png");
        var image = ImageIO.read(new ByteArrayInputStream(response.body()));
        assertThat(image.getWidth()).isEqualTo(200);
        assertThat(image.getHeight()).isEqualTo(200);
    }

    private static Path storageRoot() {
        return temp.resolve("avatars");
    }

    private static Path diskPath(URI url) {
        return storageRoot().resolve(Path.of(url.getPath()).getFileName().toString());
    }

    private static byte[] image(String format, int width, int height) throws Exception {
        var output = new ByteArrayOutputStream();
        assertThat(
                        ImageIO.write(
                                new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB),
                                format,
                                output))
                .isTrue();
        return output.toByteArray();
    }

    private record Account(UUID id, String username, Session session) {}

    private record Session(String cookie, String csrf) {}
}
