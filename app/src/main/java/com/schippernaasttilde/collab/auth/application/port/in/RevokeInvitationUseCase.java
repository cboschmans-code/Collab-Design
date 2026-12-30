package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface RevokeInvitationUseCase {

  Either<AuthFailure, Void> handle(RevokeInvitation command);

  record RevokeInvitation(UUID actorId, UUID workspaceId, UUID invitationId) {}
}
