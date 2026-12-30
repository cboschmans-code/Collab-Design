package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure;
import com.schippernaasttilde.collab.auth.application.port.in.QueryWorkspaces;
import com.schippernaasttilde.collab.auth.application.port.out.AuditQueries;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceQueries;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public class QueryWorkspacesHandler implements QueryWorkspaces {

  private final WorkspaceAccess access;
  private final WorkspaceQueries queries;
  private final AuditQueries auditQueries;
  private final RestorePolicy restoring;
  private final Clock clock;

  public QueryWorkspacesHandler(
      WorkspaceAccess access,
      WorkspaceQueries queries,
      AuditQueries auditQueries,
      RestorePolicy restoring,
      Clock clock) {
    this.access = access;
    this.queries = queries;
    this.auditQueries = auditQueries;
    this.restoring = restoring;
    this.clock = clock;
  }

  @Override
  public List<WorkspaceView> listMine(UUID userId) {
    return queries.workspacesOf(userId);
  }

  @Override
  public List<DeletedWorkspace> listDeleted(UUID userId) {
    return queries.deletedWorkspacesOf(userId, restoring.deletedAfter(clock.instant())).stream()
        .map(it -> new DeletedWorkspace(it, restoring.restorableUntil(it.deletedAt())))
        .toList();
  }

  @Override
  public Either<AuthFailure, List<AuditEntryView>> listAuditEntries(
      UUID actorId, UUID workspaceId, String action, UUID before, int limit) {
    return access
        .manager(actorId, workspaceId)
        .map(it -> auditQueries.entries(workspaceId, action, before, limit))
        .mapLeft(AuthFailures::of);
  }
}
