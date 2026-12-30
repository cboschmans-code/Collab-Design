package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface ChangeMemberRoleUseCase {

  Either<AuthFailure, Void> handle(ChangeMemberRole command);

  record ChangeMemberRole(UUID actorId, UUID workspaceId, UUID userId, WorkspaceRole role) {}
}
