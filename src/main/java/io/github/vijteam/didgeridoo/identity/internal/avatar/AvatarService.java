package io.github.vijteam.didgeridoo.identity.internal.avatar;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AvatarService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;

    AvatarService(UserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    @Transactional
    public User replace(UUID owner, byte[] png) {
        User user = lockOwner(owner);
        UUID key = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO user_avatars (user_id, png) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET png = EXCLUDED.png
                """,
                owner,
                png);
        user.changeAvatarStorageKey(key);
        return user;
    }

    @Transactional
    public void delete(UUID owner) {
        User user = lockOwner(owner);
        jdbc.update("DELETE FROM user_avatars WHERE user_id = ?", owner);
        user.changeAvatarStorageKey(null);
    }

    @Transactional(readOnly = true)
    public byte[] read(UUID owner, UUID key) {
        return jdbc.query(
                        """
                        SELECT a.png FROM user_avatars a
                        JOIN users u ON u.id = a.user_id
                        WHERE a.user_id = ? AND u.avatar_storage_key = ?
                        """,
                        (rs, row) -> rs.getBytes("png"),
                        owner,
                        key.toString())
                .stream()
                .findFirst()
                .orElseThrow(
                        () -> new IdentityException(ApiErrorCode.NOT_FOUND, "Аватар не найден"));
    }

    private User lockOwner(UUID owner) {
        if (owner == null) {
            throw unauthenticated();
        }
        return users.findByIdForUpdate(owner).orElseThrow(AvatarService::unauthenticated);
    }

    private static IdentityException unauthenticated() {
        return new IdentityException(ApiErrorCode.UNAUTHENTICATED, "Требуется аутентификация");
    }
}
