package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.AccessCache;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import io.vavr.control.Either;
import java.util.List;

/** What creating and duplicating a document share. */
public class NewDocuments {

  private final Workspaces workspaces;
  private final DocumentViews views;
  private final DocumentAnnouncer announcer;
  private final AccessCache cache;

  public NewDocuments(
      Workspaces workspaces, DocumentViews views, DocumentAnnouncer announcer, AccessCache cache) {
    this.workspaces = workspaces;
    this.views = views;
    this.announcer = announcer;
    this.cache = cache;
  }

  Either<CanvasError, WorkspaceRole> requireCreator(UserId user, WorkspaceId workspace) {
    return workspaces
        .requireRole(user, workspace)
        .filterOrElse(it -> it != WorkspaceRole.GUEST, it -> new NotPermitted());
  }

  DocumentView announce(CanvasDocument document, WorkspaceRole role) {
    var owner = document.owner();
    announcer.changed(document, List.of(owner));
    cache.evict(owner.value(), document.workspaceId().value());
    return views.of(new DocumentGate.Access(document, owner, role, AccessLevel.EDIT));
  }
}
