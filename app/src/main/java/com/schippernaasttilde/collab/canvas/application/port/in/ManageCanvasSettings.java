package com.schippernaasttilde.collab.canvas.application.port.in;

import io.vavr.control.Either;
import java.util.UUID;

public interface ManageCanvasSettings {

  Either<CanvasFailure, Boolean> isCollaborationEnabled(UUID userId, UUID workspaceId);

  Either<CanvasFailure, Void> setCollaboration(UUID userId, UUID workspaceId, boolean enabled);
}
