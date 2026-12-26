package com.schippernaasttilde.collab.worker.domain.model.notify;

import java.time.Instant;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * @param containerId the channel or document it is about
 * @param link a path of the web app
 */
@ValueObject
public record Notification(
    UUID id,
    UUID workspaceId,
    UUID userId,
    NotificationKind kind,
    UUID containerId,
    String title,
    String body,
    String link,
    UUID sourceEventId,
    Instant createdAt) {

  public Notification withId(UUID other) {
    return new Notification(
        other, workspaceId, userId, kind, containerId, title, body, link, sourceEventId, createdAt);
  }
}
