package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.AdmitToSync;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import com.schippernaasttilde.collab.canvas.application.port.out.CanvasMetrics;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.util.UUID;

public class SyncAdmissionService implements AdmitToSync {

  private final DocumentRepository documents;
  private final ResolveAccess access;
  private final DocumentViews views;
  private final CanvasMetrics metrics;

  public SyncAdmissionService(
      DocumentRepository documents,
      ResolveAccess access,
      DocumentViews views,
      CanvasMetrics metrics) {
    this.documents = documents;
    this.access = access;
    this.views = views;
    this.metrics = metrics;
  }

  @Override
  @UseCaseTransaction(readOnly = true)
  public Admission admit(UUID userId, UUID documentId) {
    var level = access.accessOf(userId, documentId);
    metrics.accessChecked(level.name());
    return documents
        .findById(new DocumentId(documentId))
        .map(it ->
            new Admission(
                level,
                it.workspaceId().value(),
                views.isCollaborationOn(it.workspaceId()),
                it.isDeleted()))
        .orElseGet(() -> new Admission(level, null, false, false));
  }
}
