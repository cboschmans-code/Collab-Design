package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.CanvasSettings;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;

public class DocumentViews {

  private final CanvasSettings settings;
  private final CanvasPolicy policy;

  public DocumentViews(CanvasSettings settings, CanvasPolicy policy) {
    this.settings = settings;
    this.policy = policy;
  }

  DocumentView of(DocumentGate.Access access) {
    var document = access.document();
    return new DocumentView(
        document.id().value(),
        document.workspaceId().value(),
        document.title().value(),
        document.owner().value(),
        access.level() == AccessLevel.EDIT,
        access.canShare(),
        access.canManage(),
        isCollaborationOn(document.workspaceId()),
        document.snapshotVersion(),
        document.stateBytes(),
        document.lastEditedAt());
  }

  boolean isCollaborationOn(WorkspaceId workspaceId) {
    return settings
        .collaborationEnabled(workspaceId.value())
        .orElse(policy.collaborationByDefault());
  }
}
