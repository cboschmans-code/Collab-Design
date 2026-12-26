package com.schippernaasttilde.collab.messaging.application.port.out;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Keeps answers for 60 seconds. Empty while Redis is down. */
public interface PermissionCache {

  Optional<Set<UUID>> readableChannels(UUID userId, UUID workspaceId);

  void storeReadableChannels(UUID userId, UUID workspaceId, Set<UUID> channelIds);

  /** Inside a transaction, only after it commits. */
  void evict(UUID userId, UUID workspaceId);
}
