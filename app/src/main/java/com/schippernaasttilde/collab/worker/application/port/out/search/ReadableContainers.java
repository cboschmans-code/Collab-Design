package com.schippernaasttilde.collab.worker.application.port.out.search;

import java.util.Set;
import java.util.UUID;

public interface ReadableContainers {

  /** The channels and documents that someone can read. */
  Set<UUID> of(UUID userId, UUID workspaceId);
}
