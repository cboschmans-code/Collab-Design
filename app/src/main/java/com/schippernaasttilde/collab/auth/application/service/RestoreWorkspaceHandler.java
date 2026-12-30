package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RestoreWorkspaceUseCase;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class RestoreWorkspaceHandler implements RestoreWorkspaceUseCase {

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final WorkspaceChanges changes;
  private final RestorePolicy restoring;
  private final Clock clock;

  public RestoreWorkspaceHandler(
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      WorkspaceChanges changes,
      RestorePolicy restoring,
      Clock clock) {
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.changes = changes;
    this.restoring = restoring;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(RestoreWorkspace command) {
    var id = new WorkspaceId(command.workspaceId());
    var actor = new UserId(command.actorId());
    var now = clock.instant();
    return workspaces
        .findById(id)
        .filter(it -> it.isDeleted() && restoring.mayRestore(it.state().deletedAt(), now))
        .filter(it ->
            memberships
                .findById(new MembershipId(id, actor))
                .filter(member -> member.role() == Role.OWNER)
                .isPresent())
        .map(it -> {
          it.restore(actor, now);
          return changes.save(it);
        })
        .orElseGet(() -> Either.left(new NotFound()))
        .mapLeft(AuthFailures::of);
  }
}
