package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Also for leaving a workspace: then the actor is the user. */
@UseCase
public interface RemoveWorkspaceMemberUseCase {

  Either<AuthFailure, Void> handle(RemoveWorkspaceMember command);

  record RemoveWorkspaceMember(UUID actorId, UUID workspaceId, UUID userId) {}
}
