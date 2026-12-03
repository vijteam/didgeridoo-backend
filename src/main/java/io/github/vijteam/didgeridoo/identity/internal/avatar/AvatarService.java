package io.github.vijteam.didgeridoo.identity.internal.avatar;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.identity.internal.model.User;
import io.github.vijteam.didgeridoo.identity.internal.repository.UserRepository;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.util.UUID;

@Service
public class AvatarService {
    private static final Logger LOG = LoggerFactory.getLogger(AvatarService.class);
    private final UserRepository users;
    private final AvatarStorage storage;

    AvatarService(UserRepository users, AvatarStorage storage) {
        this.users = users;
        this.storage = storage;
    }

    @Transactional
    public User replace(UUID owner, byte[] png) {
        User user = lockOwner(owner);
        UUID previous = storedKey(user);
        UUID next = UUID.randomUUID();
        try {
            storage.store(next, png);
        } catch (IOException failure) {
            throw unavailable("Не удалось сохранить аватар. Повторите попытку позже", failure);
        }
        cleanAfterCompletion(previous, next);
        user.changeAvatarStorageKey(next);
        return user;
    }

    @Transactional
    public void delete(UUID owner) {
        User user = lockOwner(owner);
        UUID previous = storedKey(user);
        if (previous == null) {
            return;
        }
        try {
            storage.checkWritable();
        } catch (IOException failure) {
            throw unavailable("Не удалось удалить аватар. Повторите попытку позже", failure);
        }
        cleanAfterCompletion(previous, null);
        user.changeAvatarStorageKey(null);
    }

    @Transactional(readOnly = true)
    public byte[] read(UUID owner, UUID key) {
        if (users.findAvatarStorageKeyById(owner).filter(key.toString()::equals).isEmpty()) {
            throw notFound();
        }
        try {
            return storage.read(key).orElseThrow(AvatarService::notFound);
        } catch (IOException failure) {
            throw unavailable("Не удалось прочитать аватар. Повторите попытку позже", failure);
        }
    }

    private void cleanAfterCompletion(UUID previous, UUID next) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            removeFile(previous);
                        } else if (status == STATUS_ROLLED_BACK) {
                            removeFile(next);
                        }
                    }
                });
    }

    private void removeFile(UUID key) {
        if (key == null) {
            return;
        }
        try {
            storage.delete(key);
        } catch (IOException failure) {
            LOG.warn("Could not remove unreferenced avatar {}", key, failure);
        }
    }

    private User lockOwner(UUID owner) {
        if (owner == null) {
            throw unauthenticated();
        }
        return users.findByIdForUpdate(owner).orElseThrow(AvatarService::unauthenticated);
    }

    private static UUID storedKey(User user) {
        String key = user.getAvatarStorageKey();
        return key == null ? null : UUID.fromString(key);
    }

    private static IdentityException unauthenticated() {
        return new IdentityException(ApiErrorCode.UNAUTHENTICATED, "Требуется аутентификация");
    }

    private static IdentityException notFound() {
        return new IdentityException(ApiErrorCode.NOT_FOUND, "Аватар не найден");
    }

    private static IdentityException unavailable(String message, IOException failure) {
        var unavailable = new IdentityException(ApiErrorCode.MEDIA_STORAGE_UNAVAILABLE, message);
        unavailable.initCause(failure);
        return unavailable;
    }
}
