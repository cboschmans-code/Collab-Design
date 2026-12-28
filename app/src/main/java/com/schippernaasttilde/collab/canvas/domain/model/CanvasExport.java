package com.schippernaasttilde.collab.canvas.domain.model;

import java.time.Instant;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** A file that someone asked for, of one stored version. The worker makes it. */
@AggregateRoot
public final class CanvasExport {

  /**
   * Plain values, for storing an export and reading it back.
   *
   * @param pageId null for the first one
   * @param objectKey null until there is a file
   * @param error for us, not for users
   */
  public record State(
      UUID id,
      UUID workspaceId,
      UUID documentId,
      long snapshotVersion,
      ExportFormat format,
      String pageId,
      UUID requestedBy,
      Instant createdAt,
      ExportStatus status,
      String objectKey,
      String error) {}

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

  private CanvasExport(State state) {
    id = new ExportId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    documentId = new DocumentId(state.documentId());
    snapshotVersion = state.snapshotVersion();
    format = state.format();
    page = state.pageId() == null ? null : new PageId(state.pageId());
    requestedBy = new UserId(state.requestedBy());
    createdAt = state.createdAt();
    status = state.status();
    objectKey = state.objectKey();
    error = state.error();
  }

  /**
   * @param page null for the first one
   */
  public static CanvasExport request(
      ExportId id,
      CanvasDocument document,
      ExportFormat format,
      PageId page,
      UserId by,
      Instant now) {
    return new CanvasExport(
        new State(
            id.value(),
            document.workspaceId().value(),
            document.id().value(),
            document.snapshotVersion(),
            format,
            page == null ? null : page.value(),
            by.value(),
            now,
            ExportStatus.REQUESTED,
            null,
            null));
  }

  /** Reads back what {@link #state()} returned. */
  public static CanvasExport restore(State state) {
    return new CanvasExport(state);
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        documentId.value(),
        snapshotVersion,
        format,
        page == null ? null : page.value(),
        requestedBy.value(),
        createdAt,
        status,
        objectKey,
        error);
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
