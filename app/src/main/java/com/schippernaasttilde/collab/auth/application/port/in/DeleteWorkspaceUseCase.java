package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** For an owner. It can be restored for some time. */
@UseCase
public interface DeleteWorkspaceUseCase {

  Either<AuthFailure, Void> handle(DeleteWorkspace command);

  record DeleteWorkspace(UUID actorId, UUID workspaceId) {}
}
