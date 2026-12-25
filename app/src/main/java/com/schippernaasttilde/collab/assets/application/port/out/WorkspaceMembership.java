package com.schippernaasttilde.collab.assets.application.port.out;

import java.util.UUID;

public interface WorkspaceMembership {

  boolean isMember(UUID userId, UUID workspaceId);

  /** An owner or admin of the workspace. */
  boolean isAdmin(UUID userId, UUID workspaceId);
}
