package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.util.UUID;

public interface ManageCanvasSettings {

  Either<CanvasError, Boolean> isCollaborationEnabled(UUID userId, UUID workspaceId);

  Either<CanvasError, Void> setCollaboration(UUID userId, UUID workspaceId, boolean enabled);
}
