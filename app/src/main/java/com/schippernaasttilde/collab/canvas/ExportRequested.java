package com.schippernaasttilde.collab.canvas;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/**
 * @param pageId null for the first one
 */
@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record ExportRequested(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID exportId,
    UUID documentId,
    long snapshotVersion,
    Format format,
    String pageId,
    double scale,
    UUID requestedBy)
    implements IntegrationEvent {

  public enum Format {
    PNG,
    PDF
  }
}
