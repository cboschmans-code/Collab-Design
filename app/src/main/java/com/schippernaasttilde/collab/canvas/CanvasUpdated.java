package com.schippernaasttilde.collab.canvas;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/** The title or the content changed, or the document is new. */
@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record CanvasUpdated(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID documentId,
    String title,
    long snapshotVersion,
    String plainText,
    List<UUID> editorIds)
    implements IntegrationEvent {}
