package com.schippernaasttilde.collab.messaging;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/**
 * @param name null for a DM
 */
@Externalized("collab.messages.v1::#{#this.channelId()}")
public record ChannelChanged(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID channelId,
    String name,
    ChannelVisibility visibility,
    boolean archived,
    UUID actorId)
    implements IntegrationEvent {}
