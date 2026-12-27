package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CanvasSettings {

  /** Empty for a workspace that still has the default. */
  Optional<Boolean> collaborationEnabled(UUID workspaceId);

  void setCollaboration(UUID workspaceId, boolean enabled, UUID by, Instant now);
}
