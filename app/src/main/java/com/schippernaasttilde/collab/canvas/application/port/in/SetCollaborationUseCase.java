package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Turns editing together on or off for a workspace. */
@UseCase
public interface SetCollaborationUseCase {

  Either<CanvasFailure, Void> handle(SetCollaboration command);

  record SetCollaboration(UUID userId, UUID workspaceId, boolean enabled) {}
}
