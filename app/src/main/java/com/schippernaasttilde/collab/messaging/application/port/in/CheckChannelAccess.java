package com.schippernaasttilde.collab.messaging.application.port.in;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface CheckChannelAccess {

  boolean canRead(UUID userId, UUID channelId);

  boolean canPost(UUID userId, UUID channelId);

  Set<UUID> readableChannelIds(UUID userId, UUID workspaceId);

  List<UUID> memberIds(UUID channelId);
}
