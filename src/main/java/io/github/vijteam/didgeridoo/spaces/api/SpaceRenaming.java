package io.github.vijteam.didgeridoo.spaces.api;

import java.util.UUID;

/** Renames a space on behalf of its current owner. */
public interface SpaceRenaming {
    SpaceSummary rename(UUID actorId, UUID spaceId, SpaceName name);
}
