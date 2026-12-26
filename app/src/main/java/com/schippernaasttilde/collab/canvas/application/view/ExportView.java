package com.schippernaasttilde.collab.canvas.application.view;

import java.time.Instant;
import java.util.UUID;

/**
 * @param download null until it is completed
 */
public record ExportView(
    UUID id,
    UUID documentId,
    long snapshotVersion,
    Format format,
    Status status,
    SignedLink download,
    Instant createdAt) {

  public enum Format {
    PNG,
    PDF
  }

  public enum Status {
    REQUESTED,
    COMPLETED,
    FAILED
  }
}
