package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Not found for who is not an owner, and when it was deleted too long ago. */
@UseCase
public interface RestoreWorkspaceUseCase {

  Either<AuthFailure, Void> handle(RestoreWorkspace command);

  record RestoreWorkspace(UUID actorId, UUID workspaceId) {}
}
