package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Which documents someone can open. Forgets by itself after 60 seconds. */
public interface AccessCache {

  Optional<Set<UUID>> readableDocuments(UUID userId, UUID workspaceId);

  void storeReadableDocuments(UUID userId, UUID workspaceId, Set<UUID> documentIds);

  /** After the transaction. */
  void evict(UUID userId, UUID workspaceId);
}
