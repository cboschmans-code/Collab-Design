package com.schippernaasttilde.collab.messaging;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.messages.v1::#{#this.channelId()}")
public record MessageDeleted(UUID workspaceId, UUID messageId, UUID channelId) {}
