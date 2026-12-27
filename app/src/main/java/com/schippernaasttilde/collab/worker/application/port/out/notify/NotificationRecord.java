package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.time.Instant;
import java.util.UUID;

/**
 * A notification as stored.
 *
 * @param kind MENTION, DM, THREAD_REPLY or DOC_SHARED
 * @param containerId the channel or document it is about, which is not stored
 * @param link a path of the web app
 */
public record NotificationRecord(
    UUID id,
    UUID workspaceId,
    UUID userId,
    String kind,
    UUID containerId,
    String title,
    String body,
    String link,
    UUID sourceEventId,
    Instant createdAt) {

  public NotificationRecord withId(UUID other) {
    return new NotificationRecord(
        other, workspaceId, userId, kind, containerId, title, body, link, sourceEventId, createdAt);
  }
}
