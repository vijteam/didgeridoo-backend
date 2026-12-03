package io.github.vijteam.didgeridoo.identity.api;

import java.util.UUID;

/** Checks whether a server-side authentication still belongs to the current credential version. */
public interface AccountSessionVersions {
    boolean isCurrent(UUID userId, long version);
}
