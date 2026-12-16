package io.github.vijteam.didgeridoo.identity.api;

import java.util.UUID;

/** Checks whether an authenticated account still exists. */
public interface AccountExistence {
    boolean exists(UUID userId);
}
