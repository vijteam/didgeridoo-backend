package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import io.github.vijteam.didgeridoo.TestcontainersConfiguration;
import io.github.vijteam.didgeridoo.tasks.api.StatusInitializer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
abstract class TaskHttpFixture {
    @Autowired private WebApplicationContext context;
    @Autowired private StatusInitializer initializer;
    @Autowired JdbcTemplate jdbc;
    MockMvc mvc;
    private final List<UUID> spaces = new ArrayList<>();
    private final List<UUID> users = new ArrayList<>();

    @BeforeEach
    void configureHttp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void removeFixtures() {
        for (UUID space : spaces) {
            jdbc.update("DELETE FROM tasks WHERE space_id=?", space);
            jdbc.update("DELETE FROM task_statuses WHERE space_id=?", space);
            jdbc.update("DELETE FROM spaces WHERE id=?", space);
        }
        for (UUID user : users) {
            jdbc.update("DELETE FROM users WHERE id=?", user);
        }
    }

    UUID createSpace() {
        UUID space = UUID.randomUUID();
        spaces.add(space);
        jdbc.update("INSERT INTO spaces(id,name) VALUES (?,?)", space, "Tasks " + space);
        initializer.initialize(space);
        return space;
    }

    UUID createUser() {
        UUID user = UUID.randomUUID();
        users.add(user);
        jdbc.update(
                "INSERT INTO users(id,username,display_name,email,password_hash) VALUES (?,?,'Test',?,'hash')",
                user,
                username(user),
                user + "@test.example");
        return user;
    }

    void role(UUID space, UUID user, String role) {
        jdbc.update(
                """
                INSERT INTO space_memberships (space_id,user_id,role) VALUES (?,?,?::space_role)
                ON CONFLICT (space_id,user_id) DO UPDATE SET role=excluded.role
                """,
                space,
                user,
                role);
    }

    MockHttpSession session(UUID user) {
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(username(user), null, List.of()));
        var session = new MockHttpSession();
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }

    private String username(UUID user) {
        return user.toString().substring(0, 20);
    }

    UUID statusId(UUID space, String kind) {
        return jdbc.queryForObject(
                "SELECT id FROM task_statuses WHERE space_id=? AND kind=?",
                UUID.class,
                space,
                kind);
    }

    String spacePath(UUID space) {
        return "/api/v1/spaces/" + space;
    }
}
