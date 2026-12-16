package io.github.vijteam.didgeridoo.identity.internal.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RegistrationHttpIntegrationTest {
    private static final String PASSWORD = "  Registration HTTP example  ";

    @Autowired private WebApplicationContext context;
    @Autowired private UserRepository users;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JsonMapper mapper;
    private MockMvc mvc;

    @Test
    void registersWithoutPasswordCatalog() throws Exception {
        register("Simple.Password", "simple-password@example.com", "password123")
                .andExpect(status().isCreated());
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void createsUserAndReturnsPublicFields() throws Exception {
        var response =
                register("Created.User", " User@Example.com ", PASSWORD)
                        .andExpect(status().isCreated())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.username").value("Created.User"))
                        .andExpect(jsonPath("$.displayName").value("Café"))
                        .andExpect(jsonPath("$.email").value("User@Example.com"))
                        .andExpect(jsonPath("$.avatarUrl").hasJsonPath())
                        .andExpect(jsonPath("$.avatarUrl").isEmpty())
                        .andExpect(jsonPath("$.password").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.passwordHash").doesNotHaveJsonPath())
                        .andReturn();

        var user = users.findByUsername("Created.User").orElseThrow();
        assertThat(responseBody(response).get("id").asString()).isEqualTo(user.getId().toString());
        assertThat(passwordEncoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
    }

    @Test
    void reportsInvalidFieldValues() throws Exception {
        send("""
                {"username":"ab","displayName":" ","email":"broken","password":"short"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(4))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'username')].code").value("TOO_SHORT"))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'displayName')].code").value("BLANK"))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'email')].code")
                                .value("INVALID_FORMAT"))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'password')].code")
                                .value("TOO_SHORT"));
    }

    @Test
    void reportsMissingAndNonStringFields() throws Exception {
        send("""
                {"username":12,"displayName":"Display name","email":null}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'username')].code")
                                .value("INVALID_TYPE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'email')].code").value("REQUIRED"))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'password')].code").value("REQUIRED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "42", "true"})
    void rejectsNonObjectRequestBodies(String body) throws Exception {
        send(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_TYPE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{} {}", "{} {"})
    void rejectsMalformedJson(String body) throws Exception {
        send(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_JSON"))
                .andExpect(jsonPath("$.fieldErrors").doesNotHaveJsonPath());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void acceptsOnlyOneOfTwoConcurrentCaseInsensitiveDuplicates(boolean duplicateUsername)
            throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String firstUsername = "Race." + suffix;
        String firstEmail = "race-" + suffix + "@example.com";
        String secondUsername = duplicateUsername ? "race." + suffix : "Other." + suffix;
        String secondEmail =
                duplicateUsername
                        ? "other-" + suffix + "@example.com"
                        : "RACE-" + suffix + "@example.com";
        var barrier = new CyclicBarrier(2);
        try (var requests = Executors.newFixedThreadPool(2)) {
            long accountsBefore = users.count();
            var first =
                    requests.submit(
                            () -> {
                                barrier.await(10, TimeUnit.SECONDS);
                                return register(firstUsername, firstEmail, PASSWORD).andReturn();
                            });
            var second =
                    requests.submit(
                            () -> {
                                barrier.await(10, TimeUnit.SECONDS);
                                return register(secondUsername, secondEmail, PASSWORD).andReturn();
                            });

            var firstResponse = first.get(30, TimeUnit.SECONDS);
            var secondResponse = second.get(30, TimeUnit.SECONDS);
            assertThat(
                            new int[] {
                                firstResponse.getResponse().getStatus(),
                                secondResponse.getResponse().getStatus()
                            })
                    .containsExactlyInAnyOrder(201, 409);
            boolean firstWon = firstResponse.getResponse().getStatus() == 201;
            var conflict = responseBody(firstWon ? secondResponse : firstResponse);
            assertThat(conflict.get("code").asString()).isEqualTo("REGISTRATION_CONFLICT");
            assertThat(conflict.has("fieldErrors")).isFalse();
            assertThat(users.count()).isEqualTo(accountsBefore + 1);
            var winner =
                    users.findByUsername(firstWon ? firstUsername : secondUsername).orElseThrow();
            assertThat(winner.getUsername()).isEqualTo(firstWon ? firstUsername : secondUsername);
            assertThat(winner.getEmail()).isEqualTo(firstWon ? firstEmail : secondEmail);
        }
    }

    @Test
    void reportsUnrelatedDatabaseConstraintAsInternalError() throws Exception {
        jdbc.execute(
                """
                ALTER TABLE users ADD CONSTRAINT registration_test_reject_username
                CHECK (username <> 'Constraint.Test')
                """);
        try {
            register("Constraint.Test", "constraint-test@example.com", PASSWORD)
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.fieldErrors").doesNotHaveJsonPath())
                    .andExpect(
                            content()
                                    .string(
                                            not(
                                                    containsString(
                                                            "registration_test_reject_username"))));
            assertThat(users.existsByUsername("Constraint.Test")).isFalse();
        } finally {
            jdbc.execute("ALTER TABLE users DROP CONSTRAINT registration_test_reject_username");
        }
    }

    private ResultActions register(String username, String email, String password)
            throws Exception {
        return send(
                mapper.writeValueAsString(
                        Map.of(
                                "username", username,
                                "displayName", "  Cafe\u0301  ",
                                "email", email,
                                "password", password,
                                "additionalProperty", true)));
    }

    private ResultActions send(String body) throws Exception {
        return mvc.perform(
                post("/api/v1/auth/register")
                        .with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private JsonNode responseBody(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsByteArray());
    }
}
