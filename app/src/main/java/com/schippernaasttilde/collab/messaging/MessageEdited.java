package com.schippernaasttilde.collab.messaging;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.messages.v1::#{#this.channelId()}")
public record MessageEdited(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID messageId,
    UUID channelId,
    String text,
    List<UUID> mentionedUserIds,
    UUID actorId)
    implements IntegrationEvent {}
