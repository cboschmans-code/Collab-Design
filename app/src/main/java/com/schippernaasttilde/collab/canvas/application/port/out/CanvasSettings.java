package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.time.Instant;
import java.util.Optional;

public interface CanvasSettings {

  /** Empty for a workspace that still has the default. */
  Optional<Boolean> collaborationEnabled(WorkspaceId workspaceId);

  void setCollaboration(WorkspaceId workspaceId, boolean enabled, UserId by, Instant now);
}
