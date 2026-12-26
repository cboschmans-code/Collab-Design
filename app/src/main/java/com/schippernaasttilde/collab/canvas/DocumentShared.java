package com.schippernaasttilde.collab.canvas;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/**
 * @param newUserIds who can open it from now on, in person or through a channel
 */
@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record DocumentShared(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID documentId,
    String title,
    UUID sharedBy,
    List<UUID> newUserIds,
    Role role)
    implements IntegrationEvent {

  public enum Role {
    EDITOR,
    VIEWER
  }
}
