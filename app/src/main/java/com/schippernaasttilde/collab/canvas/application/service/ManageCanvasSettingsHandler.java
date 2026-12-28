package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageCanvasSettings;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.application.port.out.CanvasSettings;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.WorkspaceNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

public class ManageCanvasSettingsHandler implements ManageCanvasSettings {

  private final CanvasSettings settings;
  private final DocumentViews views;
  private final Workspaces workspaces;
  private final SyncNotifier sync;
  private final AuditTrail audit;
  private final Clock clock;

  public ManageCanvasSettingsHandler(
      CanvasSettings settings,
      DocumentViews views,
      Workspaces workspaces,
      SyncNotifier sync,
      AuditTrail audit,
      Clock clock) {
    this.settings = settings;
    this.views = views;
    this.workspaces = workspaces;
    this.sync = sync;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public Either<CanvasFailure, Boolean> isCollaborationEnabled(UUID userId, UUID workspaceId) {
    var workspace = new WorkspaceId(workspaceId);
    return role(userId, workspace)
        .map(it -> views.isCollaborationOn(workspace))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> setCollaboration(
      UUID userId, UUID workspaceId, boolean enabled) {
    var workspace = new WorkspaceId(workspaceId);
    return role(userId, workspace)
        .filterOrElse(WorkspaceRole::isAdmin, it -> new NotPermitted())
        .<Void>map(role -> {
          if (views.isCollaborationOn(workspace) != enabled) {
            settings.setCollaboration(workspaceId, enabled, userId, clock.instant());
            audit.record(
                workspaceId,
                userId,
                "CANVAS_COLLABORATION_CHANGED",
                Map.of("enabled", String.valueOf(enabled)));
            sync.collaborationChanged(workspaceId, enabled);
          }
          return null;
        })
        .mapLeft(CanvasFailures::of);
  }

  private Either<CanvasError, WorkspaceRole> role(UUID userId, WorkspaceId workspace) {
    return workspaces
        .roleOf(new UserId(userId), workspace)
        .<Either<CanvasError, WorkspaceRole>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()));
  }
}
