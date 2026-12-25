package com.schippernaasttilde.collab.messaging;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.messages.v1::#{#this.channelId()}")
public record MessageDeleted(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID messageId,
    UUID channelId,
    UUID actorId)
    implements IntegrationEvent {}
