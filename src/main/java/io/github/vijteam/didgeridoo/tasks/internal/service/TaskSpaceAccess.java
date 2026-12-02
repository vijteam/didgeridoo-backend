package io.github.vijteam.didgeridoo.tasks.internal.service;

import java.util.List;
import java.util.UUID;

/** Consumer-owned port; an adapter to the spaces API must supply current membership. */
public interface TaskSpaceAccess {
    /** Returns null for a non-member or an unavailable space. */
    Role roleOf(UUID spaceId, UUID userId);

    /** Serializes task writes with membership changes in the current transaction. */
    void lockSpaceForMember(UUID spaceId, UUID actorId);

    List<UUID> spacesForUser(UUID userId);

    enum Role {
        OWNER,
        MEMBER,
        GUEST
    }
}
