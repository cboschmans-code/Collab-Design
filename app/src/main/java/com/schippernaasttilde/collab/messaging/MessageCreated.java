package com.schippernaasttilde.collab.messaging;

import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.messages.v1::#{#this.channelId()}")
public record MessageCreated(
    UUID workspaceId,
    UUID messageId,
    UUID channelId,
    UUID threadRootId,
    UUID authorId,
    String text,
    List<UUID> mentionedUserIds,
    List<UUID> notifyUserIds,
    List<UUID> assetIds) {}
