package com.schippernaasttilde.collab.canvas;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record ExportRequested(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID exportId,
    UUID documentId,
    long snapshotVersion,
    String format,
    UUID requestedBy)
    implements IntegrationEvent {}
