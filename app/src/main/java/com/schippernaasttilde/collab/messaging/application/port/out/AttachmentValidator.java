package com.schippernaasttilde.collab.messaging.application.port.out;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AttachmentValidator {

  /** Those that {@code userId} cannot attach to a message in this channel. */
  Set<UUID> refused(UUID workspaceId, UUID userId, UUID channelId, List<UUID> assets);
}
