package com.schippernaasttilde.collab.worker.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface WorkspaceMembers {

  boolean isMember(UUID userId, UUID workspaceId);

  /** Empty for a deleted workspace. */
  Optional<String> slugOf(UUID workspaceId);
}
