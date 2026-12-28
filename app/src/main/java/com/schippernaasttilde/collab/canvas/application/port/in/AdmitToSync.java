package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.UUID;

/** For canvas sync, each time someone connects. */
@UseCase
public interface AdmitToSync {

  Admission admit(UUID userId, UUID documentId);

  /**
   * @param workspaceId null for an unknown document
   */
  record Admission(
      DocumentAccessLevel access,
      UUID workspaceId,
      boolean collaborationEnabled,
      boolean deleted) {}
}
