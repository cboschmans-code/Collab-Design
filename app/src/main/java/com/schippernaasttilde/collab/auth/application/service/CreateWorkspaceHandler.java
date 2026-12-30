package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.CreateWorkspaceUseCase;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.SlugTaken;
import com.schippernaasttilde.collab.auth.domain.factory.WorkspaceFactory;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class CreateWorkspaceHandler implements CreateWorkspaceUseCase {

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final WorkspaceChanges changes;
  private final WorkspaceEventRecorder recorder;
  private final WorkspaceFactory factory;
  private final Clock clock;

  public CreateWorkspaceHandler(
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      WorkspaceChanges changes,
      WorkspaceEventRecorder recorder,
      WorkspaceFactory factory,
      Clock clock) {
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.changes = changes;
    this.recorder = recorder;
    this.factory = factory;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, WorkspaceView> handle(CreateWorkspace command) {
    var owner = new UserId(command.actorId());
    return factory
        .create(command.name(), command.slug(), owner)
        .toEither()
        .<AuthError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
        .flatMap(workspace ->
            workspaces.isSlugTaken(workspace.slug())
                ? Either.left(new SlugTaken())
                : Either.right(store(workspace, owner)))
        .mapLeft(AuthFailures::of);
  }

  private WorkspaceView store(Workspace workspace, UserId owner) {
    changes.save(workspace);
    var membership =
        Membership.join(
            new MembershipId(workspace.id(), owner), Role.OWNER, null, owner, clock.instant());
    memberships.save(membership);
    recorder.record(membership.drainEvents());
    var state = workspace.state();
    return new WorkspaceView(
        state.id(), state.name(), state.slug(), WorkspaceRole.OWNER, state.legalHold());
  }
}
