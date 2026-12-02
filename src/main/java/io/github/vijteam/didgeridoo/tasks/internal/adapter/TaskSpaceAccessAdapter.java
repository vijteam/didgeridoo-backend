package io.github.vijteam.didgeridoo.tasks.internal.adapter;

import io.github.vijteam.didgeridoo.spaces.api.SpaceAccess;
import io.github.vijteam.didgeridoo.spaces.api.SpaceMembershipLifecycle;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskSpaceAccess;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Tasks consumes only the public spaces API; membership remains owned by spaces. */
@Component
public class TaskSpaceAccessAdapter implements TaskSpaceAccess {
    private final SpaceAccess spaces;
    private final SpaceMembershipLifecycle membership;

    public TaskSpaceAccessAdapter(SpaceAccess spaces, SpaceMembershipLifecycle membership) {
        this.spaces = spaces;
        this.membership = membership;
    }

    @Override
    public void lockSpace(UUID spaceId) {
        membership.lockSpace(spaceId);
    }

    @Override
    public List<UUID> spacesForUser(UUID userId) {
        return membership.spacesForUser(userId);
    }

    @Override
    public Role roleOf(UUID spaceId, UUID userId) {
        return spaces.findRole(spaceId, userId)
                .map(
                        role ->
                                switch (role) {
                                    case OWNER -> Role.OWNER;
                                    case MEMBER -> Role.MEMBER;
                                    case GUEST -> Role.GUEST;
                                })
                .orElse(null);
    }
}
