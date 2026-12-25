package com.schippernaasttilde.collab.messaging;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.messages.v1::#{#this.channelId()}")
public record ChannelChanged(
    UUID workspaceId,
    UUID channelId,
    String name,
    ChannelVisibility visibility,
    boolean archived) {}
