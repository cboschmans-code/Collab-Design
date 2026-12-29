package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.SetCollaborationUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.application.port.out.CanvasSettings;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Map;

public class SetCollaborationHandler implements SetCollaborationUseCase {

  private final Workspaces workspaces;
  private final CanvasSettings settings;
  private final DocumentViews views;
  private final SyncNotifier sync;
  private final AuditTrail audit;
  private final Clock clock;

  public SetCollaborationHandler(
      Workspaces workspaces,
      CanvasSettings settings,
      DocumentViews views,
      SyncNotifier sync,
      AuditTrail audit,
      Clock clock) {
    this.workspaces = workspaces;
    this.settings = settings;
    this.views = views;
    this.sync = sync;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(SetCollaboration command) {
    var userId = command.userId();
    var workspaceId = command.workspaceId();
    var enabled = command.enabled();
    var workspace = new WorkspaceId(workspaceId);
    return workspaces
        .requireRole(new UserId(userId), workspace)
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
}
