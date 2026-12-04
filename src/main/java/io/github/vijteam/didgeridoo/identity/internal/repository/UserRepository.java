package io.github.vijteam.didgeridoo.identity.internal.repository;

import io.github.vijteam.didgeridoo.identity.internal.model.User;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("select user.avatarStorageKey from User user where user.id = :id")
    Optional<String> findAvatarStorageKeyById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);

    @Query("select user.sessionVersion from User user where user.id = :id")
    Optional<Long> findSessionVersionById(@Param("id") UUID id);

    @Query(value = "SELECT id FROM users WHERE email = CAST(:email AS citext)", nativeQuery = true)
    Optional<UUID> findIdByEmail(@Param("email") String email);

    @Query(
            value = "SELECT * FROM users WHERE username = CAST(:username AS citext)",
            nativeQuery = true)
    Optional<User> findByUsername(@Param("username") String username);

    @Query(value = "SELECT * FROM users WHERE email = CAST(:email AS citext)", nativeQuery = true)
    Optional<User> findByEmail(@Param("email") String email);

    @Query(
            value =
                    "SELECT EXISTS (SELECT 1 FROM users WHERE username = CAST(:username AS citext))",
            nativeQuery = true)
    boolean existsByUsername(@Param("username") String username);

    @Query(
            value = "SELECT EXISTS (SELECT 1 FROM users WHERE email = CAST(:email AS citext))",
            nativeQuery = true)
    boolean existsByEmail(@Param("email") String email);
}
