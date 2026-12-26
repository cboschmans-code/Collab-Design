package com.schippernaasttilde.collab.canvas;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record DocumentDeleted(
    UUID eventId, Instant occurredAt, UUID workspaceId, UUID documentId, UUID actorId)
    implements IntegrationEvent {}
