package com.schippernaasttilde.collab.messaging;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface ChannelAccess {

  boolean canRead(UUID userId, UUID channelId);

  boolean canPost(UUID userId, UUID channelId);

  /** Cached for 60 seconds. */
  Set<UUID> readableChannelIds(UUID userId, UUID workspaceId);

  /** In every workspace. Never from a cache. */
  Set<UUID> joinedChannelIds(UUID userId);

  List<UUID> memberIds(UUID channelId);
}
