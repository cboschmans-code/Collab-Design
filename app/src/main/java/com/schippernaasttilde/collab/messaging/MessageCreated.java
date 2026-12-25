package com.schippernaasttilde.collab.messaging;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

/**
 * @param threadRootId null for a message that is not a reply
 */
@Externalized("collab.messages.v1::#{#this.channelId()}")
public record MessageCreated(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID messageId,
    UUID channelId,
    UUID threadRootId,
    UUID authorId,
    String text,
    List<UUID> mentionedUserIds,
    List<UUID> notifyUserIds,
    List<UUID> assetIds)
    implements IntegrationEvent {}
