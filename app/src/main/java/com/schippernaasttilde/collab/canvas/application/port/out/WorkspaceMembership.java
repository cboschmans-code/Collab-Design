package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceMembership {

  /** As the auth module knows it. */
  enum Role {
    OWNER,
    ADMIN,
    MEMBER,
    GUEST
  }

  Optional<Role> roleOf(UUID userId, UUID workspaceId);

  /** Leaves out who is not a member. */
  Map<UUID, Role> rolesOf(Collection<UUID> userIds, UUID workspaceId);

  /** By user id. */
  Map<UUID, String> namesOf(Collection<UUID> userIds);

  boolean isUnderLegalHold(UUID workspaceId);
}
