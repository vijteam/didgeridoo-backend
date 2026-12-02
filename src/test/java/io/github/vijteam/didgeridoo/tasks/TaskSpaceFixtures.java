package io.github.vijteam.didgeridoo.tasks;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

public final class TaskSpaceFixtures {
    private TaskSpaceFixtures() {}

    public static void create(JdbcTemplate jdbc, UUID space, UUID... members) {
        jdbc.update("INSERT INTO spaces(id,name) VALUES (?, 'Task tests')", space);
        for (UUID member : members) {
            addMember(jdbc, space, member);
        }
    }

    public static void addMember(JdbcTemplate jdbc, UUID space, UUID user) {
        jdbc.update(
                "INSERT INTO space_memberships(space_id,user_id,role) VALUES (?,?,'MEMBER')",
                space,
                user);
    }
}
