package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RevokeInvitationUseCase;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.InvitationRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class RevokeInvitationHandler implements RevokeInvitationUseCase {

  private final InvitationRepository invitations;
  private final WorkspaceAccess access;
  private final InvitationChanges changes;
  private final Clock clock;

  public RevokeInvitationHandler(
      InvitationRepository invitations,
      WorkspaceAccess access,
      InvitationChanges changes,
      Clock clock) {
    this.invitations = invitations;
    this.access = access;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(RevokeInvitation command) {
    return access
        .manager(command.actorId(), command.workspaceId())
        .flatMap(it ->
            invitations
                .findById(new InvitationId(command.invitationId()))
                .filter(found -> found.workspaceId().equals(it.workspace().id()))
                .<Either<AuthError, Invitation>>map(Either::right)
                .orElseGet(() -> Either.left(new NotFound())))
        .<Void>flatMap(invitation ->
            invitation
                .revoke(new UserId(command.actorId()), clock.instant())
                .flatMap(ok -> {
                  changes.save(invitation);
                  return Either.right(null);
                }))
        .mapLeft(AuthFailures::of);
  }
}
