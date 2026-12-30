package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.RenameWorkspaceUseCase;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class RenameWorkspaceHandler implements RenameWorkspaceUseCase {

  private final WorkspaceAccess access;
  private final WorkspaceChanges changes;
  private final Clock clock;

  public RenameWorkspaceHandler(WorkspaceAccess access, WorkspaceChanges changes, Clock clock) {
    this.access = access;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(RenameWorkspace command) {
    return access
        .manager(command.actorId(), command.workspaceId())
        .flatMap(it ->
            it.workspace()
                .rename(command.name(), new UserId(command.actorId()), clock.instant())
                .flatMap(ok -> changes.save(it.workspace())))
        .mapLeft(AuthFailures::of);
  }
}
