package com.schippernaasttilde.collab.messaging.application.port.out;

import java.util.Collection;
import java.util.List;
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

  List<UUID> workspacesOf(UUID userId);

  /** False for a deleted workspace. */
  boolean exists(UUID workspaceId);

  /** Also of a deleted workspace. */
  List<UUID> everyoneIn(UUID workspaceId);

  boolean areMembers(Collection<UUID> userIds, UUID workspaceId);
}
