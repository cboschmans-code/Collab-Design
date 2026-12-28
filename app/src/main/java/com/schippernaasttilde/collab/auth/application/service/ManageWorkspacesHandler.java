package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.ManageWorkspaces;
import com.schippernaasttilde.collab.auth.application.port.out.AuditQueries;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.SlugTaken;
import com.schippernaasttilde.collab.auth.domain.model.Membership;
import com.schippernaasttilde.collab.auth.domain.model.MembershipId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.repository.MembershipRepository;
import com.schippernaasttilde.collab.auth.domain.repository.WorkspaceRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public class ManageWorkspacesHandler implements ManageWorkspaces {

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final WorkspaceAccess access;
  private final WorkspaceQueries queries;
  private final AuditQueries auditQueries;
  private final WorkspaceEventRecorder recorder;
  private final RestorePolicy restoring;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageWorkspacesHandler(
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      WorkspaceAccess access,
      WorkspaceQueries queries,
      AuditQueries auditQueries,
      WorkspaceEventRecorder recorder,
      RestorePolicy restoring,
      IdGenerator ids,
      Clock clock) {
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.access = access;
    this.queries = queries;
    this.auditQueries = auditQueries;
    this.recorder = recorder;
    this.restoring = restoring;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, WorkspaceView> create(UUID actorId, String name, String slug) {
    var owner = new UserId(actorId);
    return Workspace.validateThenCreate(
            new WorkspaceId(ids.next()), name, slug, owner, clock.instant())
        .toEither()
        .<AuthError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
        .flatMap(workspace ->
            workspaces.isSlugTaken(workspace.slug())
                ? Either.left(new SlugTaken())
                : Either.right(store(workspace, owner)))
        .mapLeft(AuthFailures::of);
  }

  private WorkspaceView store(Workspace workspace, UserId owner) {
    save(workspace);
    var membership =
        Membership.join(
            new MembershipId(workspace.id(), owner), Role.OWNER, null, owner, clock.instant());
    memberships.save(membership);
    recorder.record(membership.drainEvents());
    var state = workspace.state();
    return new WorkspaceView(
        state.id(), state.name(), state.slug(), WorkspaceRole.OWNER, state.legalHold());
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> rename(UUID actorId, UUID workspaceId, String name) {
    return access
        .manager(actorId, workspaceId)
        .flatMap(it ->
            it.workspace()
                .rename(name, new UserId(actorId), clock.instant())
                .flatMap(ok -> save(it.workspace())))
        .mapLeft(AuthFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> delete(UUID actorId, UUID workspaceId) {
    return access
        .owner(actorId, workspaceId)
        .flatMap(it ->
            it.workspace()
                .delete(new UserId(actorId), clock.instant())
                .flatMap(ok -> save(it.workspace())))
        .mapLeft(AuthFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> restore(UUID actorId, UUID workspaceId) {
    var id = new WorkspaceId(workspaceId);
    var actor = new UserId(actorId);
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
          return save(it);
        })
        .orElseGet(() -> Either.left(new NotFound()))
        .mapLeft(AuthFailures::of);
  }

  @Override
  public List<DeletedWorkspace> listDeleted(UUID userId) {
    return queries.deletedWorkspacesOf(userId, restoring.deletedAfter(clock.instant())).stream()
        .map(it -> new DeletedWorkspace(it, restoring.restorableUntil(it.deletedAt())))
        .toList();
  }

  @Override
  @UseCaseTransaction
  public Either<AuthFailure, Void> setLegalHold(
      UUID actorId, UUID workspaceId, boolean enabled, String reason) {
    var actor = new UserId(actorId);
    return access
        .owner(actorId, workspaceId)
        .flatMap(it -> {
          if (enabled) {
            return it.workspace()
                .placeLegalHold(reason, actor, clock.instant())
                .flatMap(ok -> save(it.workspace()));
          }
          it.workspace().liftLegalHold(actor, clock.instant());
          return save(it.workspace());
        })
        .mapLeft(AuthFailures::of);
  }

  @Override
  public List<WorkspaceView> listMine(UUID userId) {
    return queries.workspacesOf(userId);
  }

  @Override
  public Either<AuthFailure, List<AuditEntryView>> listAuditEntries(
      UUID actorId, UUID workspaceId, String action, UUID before, int limit) {
    return access
        .manager(actorId, workspaceId)
        .map(it -> auditQueries.entries(workspaceId, action, before, limit))
        .mapLeft(AuthFailures::of);
  }

  private Either<AuthError, Void> save(Workspace workspace) {
    workspaces.save(workspace);
    recorder.record(workspace.drainEvents());
    return Either.right(null);
  }
}
