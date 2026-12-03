package io.github.vijteam.didgeridoo.identity.internal.avatar;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

public interface AvatarStorage {
    void store(UUID key, byte[] png) throws IOException;

    Optional<byte[]> read(UUID key) throws IOException;

    void checkWritable() throws IOException;

    void delete(UUID key) throws IOException;
}
