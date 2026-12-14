package io.github.vijteam.didgeridoo.identity.internal.avatar;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.AvatarRepository;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AvatarService {
    private final UserRepository users;
    private final AvatarRepository avatars;

    AvatarService(UserRepository users, AvatarRepository avatars) {
        this.users = users;
        this.avatars = avatars;
    }

    @Transactional
    public User replace(UUID owner, byte[] png) {
        User user = lockOwner(owner);
        UUID key = UUID.randomUUID();
        avatars.store(owner, png);
        user.changeAvatarStorageKey(key);
        return user;
    }

    @Transactional
    public void delete(UUID owner) {
        User user = lockOwner(owner);
        avatars.delete(owner);
        user.changeAvatarStorageKey(null);
    }

    @Transactional(readOnly = true)
    public byte[] read(UUID owner, UUID key) {
        return avatars.find(owner, key)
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
