package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.SetLegalHoldUseCase;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class SetLegalHoldHandler implements SetLegalHoldUseCase {

  private final WorkspaceAccess access;
  private final WorkspaceChanges changes;
  private final Clock clock;

  public SetLegalHoldHandler(WorkspaceAccess access, WorkspaceChanges changes, Clock clock) {
    this.access = access;
    this.changes = changes;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> handle(SetLegalHold command) {
    var actor = new UserId(command.actorId());
    return access
        .owner(command.actorId(), command.workspaceId())
        .flatMap(it -> {
          if (command.enabled()) {
            return it.workspace()
                .placeLegalHold(command.reason(), actor, clock.instant())
                .flatMap(ok -> changes.save(it.workspace()));
          }
          it.workspace().liftLegalHold(actor, clock.instant());
          return changes.save(it.workspace());
        })
        .mapLeft(AuthFailures::of);
  }
}
