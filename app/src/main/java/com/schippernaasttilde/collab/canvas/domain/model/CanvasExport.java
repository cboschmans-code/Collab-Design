package com.schippernaasttilde.collab.canvas.domain.model;

import java.time.Instant;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** A file that someone asked for, of one stored version. The worker makes it. */
@AggregateRoot
public final class CanvasExport {

  @Identity private final ExportId id;
  private final WorkspaceId workspaceId;
  private final DocumentId documentId;
  private final long snapshotVersion;
  private final ExportFormat format;
  private final PageId page;
  private final UserId requestedBy;
  private final Instant createdAt;
  private ExportStatus status;
  private String objectKey;
  private String error;

  /**
   * @param page null for the first one
   * @param objectKey null until there is a file
   * @param error for us, not for users
   */
  public CanvasExport(
      ExportId id,
      WorkspaceId workspaceId,
      DocumentId documentId,
      long snapshotVersion,
      ExportFormat format,
      PageId page,
      UserId requestedBy,
      Instant createdAt,
      ExportStatus status,
      String objectKey,
      String error) {
    this.id = id;
    this.workspaceId = workspaceId;
    this.documentId = documentId;
    this.snapshotVersion = snapshotVersion;
    this.format = format;
    this.page = page;
    this.requestedBy = requestedBy;
    this.createdAt = createdAt;
    this.status = status;
    this.objectKey = objectKey;
    this.error = error;
  }

  public static CanvasExport request(
      ExportId id,
      CanvasDocument document,
      ExportFormat format,
      PageId page,
      UserId by,
      Instant now) {
    return new CanvasExport(
        id,
        document.workspaceId(),
        document.id(),
        document.snapshotVersion(),
        format,
        page,
        by,
        now,
        ExportStatus.REQUESTED,
        null,
        null);
  }

  /** Only the first outcome counts. A file that comes too late is remembered, to delete it. */
  public void complete(String key) {
    if (objectKey == null) {
      objectKey = key;
    }
    if (status == ExportStatus.REQUESTED) {
      status = ExportStatus.COMPLETED;
    }
  }

  public void fail(String reason) {
    if (status == ExportStatus.REQUESTED) {
      status = ExportStatus.FAILED;
      error = reason;
    }
  }

  public ExportId id() {
    return id;
  }

  public WorkspaceId workspaceId() {
    return workspaceId;
  }

  public DocumentId documentId() {
    return documentId;
  }

  public long snapshotVersion() {
    return snapshotVersion;
  }

  public ExportFormat format() {
    return format;
  }

  public PageId page() {
    return page;
  }

  public UserId requestedBy() {
    return requestedBy;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public ExportStatus status() {
    return status;
  }

  public String objectKey() {
    return objectKey;
  }

  public String error() {
    return error;
  }
}
