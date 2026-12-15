package io.github.vijteam.didgeridoo.identity.internal.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class AvatarRepository {
    private final JdbcTemplate jdbc;

    public AvatarRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void store(UUID owner, byte[] png) {
        jdbc.update(
                """
                INSERT INTO user_avatars (user_id, png) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET png = EXCLUDED.png
                """,
                owner,
                png);
    }

    public void delete(UUID owner) {
        jdbc.update("DELETE FROM user_avatars WHERE user_id = ?", owner);
    }

    public Optional<byte[]> find(UUID owner) {
        return jdbc
                .query(
                        "SELECT png FROM user_avatars WHERE user_id = ?",
                        (rs, row) -> rs.getBytes("png"),
                        owner)
                .stream()
                .findFirst();
    }
}
