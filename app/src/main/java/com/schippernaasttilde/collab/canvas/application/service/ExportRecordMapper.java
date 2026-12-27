package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.ExportRecord;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class ExportRecordMapper {

  private ExportRecordMapper() {}

  static ExportRecord toRecord(CanvasExport export) {
    return new ExportRecord(
        export.id().value(),
        export.workspaceId().value(),
        export.documentId().value(),
        export.snapshotVersion(),
        ExportView.Format.valueOf(export.format().name()),
        export.page() == null ? null : export.page().value(),
        export.requestedBy().value(),
        export.createdAt(),
        ExportView.Status.valueOf(export.status().name()),
        export.objectKey(),
        export.error());
  }

  static CanvasExport toDomain(ExportRecord stored) {
    return new CanvasExport(
        new ExportId(stored.id()),
        new WorkspaceId(stored.workspaceId()),
        new DocumentId(stored.documentId()),
        stored.snapshotVersion(),
        ExportFormat.valueOf(stored.format().name()),
        stored.pageId() == null ? null : new PageId(stored.pageId()),
        new UserId(stored.requestedBy()),
        stored.createdAt(),
        ExportStatus.valueOf(stored.status().name()),
        stored.objectKey(),
        stored.error());
  }
}
