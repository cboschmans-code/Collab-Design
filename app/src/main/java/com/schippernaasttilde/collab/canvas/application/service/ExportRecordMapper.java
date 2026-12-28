package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.ExportRecord;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class ExportRecordMapper {

  private ExportRecordMapper() {}

  static ExportRecord toRecord(CanvasExport export) {
    var state = export.state();
    return new ExportRecord(
        state.id(),
        state.workspaceId(),
        state.documentId(),
        state.snapshotVersion(),
        ExportView.Format.valueOf(state.format().name()),
        state.pageId(),
        state.requestedBy(),
        state.createdAt(),
        ExportView.Status.valueOf(state.status().name()),
        state.objectKey(),
        state.error());
  }

  static CanvasExport toDomain(ExportRecord stored) {
    return CanvasExport.restore(
        new CanvasExport.State(
            stored.id(),
            stored.workspaceId(),
            stored.documentId(),
            stored.snapshotVersion(),
            ExportFormat.valueOf(stored.format().name()),
            stored.pageId(),
            stored.requestedBy(),
            stored.createdAt(),
            ExportStatus.valueOf(stored.status().name()),
            stored.objectKey(),
            stored.error()));
  }
}
