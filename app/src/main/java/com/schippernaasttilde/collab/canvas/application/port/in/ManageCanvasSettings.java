package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface ManageCanvasSettings {

  Either<CanvasFailure, Boolean> isCollaborationEnabled(UUID userId, UUID workspaceId);

  Either<CanvasFailure, Void> setCollaboration(UUID userId, UUID workspaceId, boolean enabled);
}
