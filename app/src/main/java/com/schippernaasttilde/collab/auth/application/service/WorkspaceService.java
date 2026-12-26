package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.ManageWorkspaces;
import com.schippernaasttilde.collab.auth.application.port.out.AuditQueries;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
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

public class WorkspaceService implements ManageWorkspaces {

  private final WorkspaceRepository workspaces;
  private final MembershipRepository memberships;
  private final WorkspaceAccess access;
  private final WorkspaceQueries queries;
  private final AuditQueries auditQueries;
  private final WorkspaceEventRecorder recorder;
  private final IdGenerator ids;
  private final Clock clock;

  public WorkspaceService(
      WorkspaceRepository workspaces,
      MembershipRepository memberships,
      WorkspaceAccess access,
      WorkspaceQueries queries,
      AuditQueries auditQueries,
      WorkspaceEventRecorder recorder,
      IdGenerator ids,
      Clock clock) {
    this.workspaces = workspaces;
    this.memberships = memberships;
    this.access = access;
    this.queries = queries;
    this.auditQueries = auditQueries;
    this.recorder = recorder;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<AuthError, WorkspaceView> create(UUID actorId, String name, String slug) {
    var owner = new UserId(actorId);
    return Workspace.validateThenCreate(
            new WorkspaceId(ids.next()), name, slug, owner, clock.instant())
        .toEither()
        .<AuthError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
        .flatMap(workspace ->
            workspaces.isSlugTaken(workspace.slug())
                ? Either.left(new SlugTaken())
                : Either.right(store(workspace, owner)));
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
  public Either<AuthError, Void> rename(UUID actorId, UUID workspaceId, String name) {
    return access
        .manager(actorId, workspaceId)
        .flatMap(it ->
            it.workspace()
                .rename(name, new UserId(actorId), clock.instant())
                .flatMap(ok -> save(it.workspace())));
  }

  @Override
  @UseCaseTransaction
  public Either<AuthError, Void> delete(UUID actorId, UUID workspaceId) {
    return access
        .owner(actorId, workspaceId)
        .flatMap(it ->
            it.workspace()
                .delete(new UserId(actorId), clock.instant())
                .flatMap(ok -> save(it.workspace())));
  }

  @Override
  @UseCaseTransaction
  public Either<AuthError, Void> setLegalHold(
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
        });
  }

  @Override
  public List<WorkspaceView> listMine(UUID userId) {
    return queries.workspacesOf(userId);
  }

  @Override
  public Either<AuthError, List<AuditEntryView>> listAuditEntries(
      UUID actorId, UUID workspaceId, String action, UUID before, int limit) {
    return access
        .manager(actorId, workspaceId)
        .map(it -> auditQueries.entries(workspaceId, action, before, limit));
  }

  private Either<AuthError, Void> save(Workspace workspace) {
    workspaces.save(workspace);
    recorder.record(workspace.drainEvents());
    return Either.right(null);
  }
}
