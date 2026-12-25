package com.schippernaasttilde.collab.shared.events;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.util.UUID;

/** The header that every record on Kafka starts with. */
public final class EventHeaders {

  private EventHeaders() {}

  public static com.schippernaasttilde.collab.events.EventHeader of(
      IntegrationEvent event, UUID workspaceId, UUID actorId) {
    return new com.schippernaasttilde.collab.events.EventHeader(
        event.eventId(),
        event.occurredAt(),
        workspaceId,
        actorId == null ? null : actorId.toString());
  }
}
