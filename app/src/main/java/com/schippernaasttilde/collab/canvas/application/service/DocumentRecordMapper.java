package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.GrantRecord;
import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.GrantRole;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import com.schippernaasttilde.collab.canvas.domain.model.ProjectionStatus;
import java.util.LinkedHashSet;
import java.util.stream.Collectors;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class DocumentRecordMapper {

  private DocumentRecordMapper() {}

  static DocumentRecord toRecord(CanvasDocument document) {
    var state = document.state();
    return new DocumentRecord(
        state.id(),
        state.workspaceId(),
        state.title(),
        state.ownerId(),
        state.grants().stream()
            .map(DocumentRecordMapper::toRecord)
            .collect(Collectors.toCollection(LinkedHashSet::new)),
        state.currentSnapshotVersion(),
        state.stateBytes(),
        state.projectionStatus().name(),
        state.lastEditedAt(),
        state.thumbnailKey(),
        state.deletedAt(),
        state.createdAt(),
        state.updatedAt(),
        state.version());
  }

  private static GrantRecord toRecord(CanvasDocument.GrantState grant) {
    return new GrantRecord(
        GrantView.SubjectType.valueOf(grant.subjectType().name()),
        grant.subjectId(),
        GrantView.Role.valueOf(grant.role().name()),
        grant.grantedBy(),
        grant.grantedAt());
  }

  static CanvasDocument toDomain(DocumentRecord stored) {
    return CanvasDocument.restore(
        new CanvasDocument.State(
            stored.id(),
            stored.workspaceId(),
            stored.title(),
            stored.ownerId(),
            stored.grants().stream()
                .map(DocumentRecordMapper::toDomain)
                .collect(Collectors.toCollection(LinkedHashSet::new)),
            stored.currentSnapshotVersion(),
            stored.stateBytes(),
            ProjectionStatus.valueOf(stored.projectionStatus()),
            stored.lastEditedAt(),
            stored.thumbnailKey(),
            stored.deletedAt(),
            stored.createdAt(),
            stored.updatedAt(),
            stored.version()));
  }

  private static CanvasDocument.GrantState toDomain(GrantRecord grant) {
    return new CanvasDocument.GrantState(
        GrantSubject.Type.valueOf(grant.subjectType().name()),
        grant.subjectId(),
        GrantRole.valueOf(grant.role().name()),
        grant.grantedBy(),
        grant.grantedAt());
  }
}
