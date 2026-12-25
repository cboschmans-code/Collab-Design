package com.schippernaasttilde.collab.messaging;

import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.messages.v1::#{#this.channelId()}")
public record MessageEdited(
    UUID workspaceId, UUID messageId, UUID channelId, String text, List<UUID> mentionedUserIds) {}
