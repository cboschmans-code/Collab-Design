package com.schippernaasttilde.collab.messaging.application.port.in;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface CheckChannelAccess {

  boolean canRead(UUID userId, UUID channelId);

  boolean canPost(UUID userId, UUID channelId);

  Set<UUID> readableChannelIds(UUID userId, UUID workspaceId);

  List<UUID> memberIds(UUID channelId);

  /** The channels and DMs someone is in, in all their workspaces. */
  Set<UUID> joinedChannelIds(UUID userId);

  boolean isInWorkspace(UUID userId, UUID workspaceId);

  /** Drops cached answers, after a role or membership changed. */
  void forget(UUID userId, UUID workspaceId);
}
