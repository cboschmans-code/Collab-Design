package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryCanvasSettings;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import io.vavr.control.Either;
import java.util.UUID;

public class QueryCanvasSettingsHandler implements QueryCanvasSettings {

  private final Workspaces workspaces;
  private final DocumentViews views;

  public QueryCanvasSettingsHandler(Workspaces workspaces, DocumentViews views) {
    this.workspaces = workspaces;
    this.views = views;
  }

  @Override
  public Either<CanvasFailure, Boolean> isCollaborationEnabled(UUID userId, UUID workspaceId) {
    var workspace = new WorkspaceId(workspaceId);
    return workspaces
        .requireRole(new UserId(userId), workspace)
        .map(it -> views.isCollaborationOn(workspace))
        .mapLeft(CanvasFailures::of);
  }
}
