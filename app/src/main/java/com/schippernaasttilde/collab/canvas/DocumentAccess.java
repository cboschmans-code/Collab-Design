package com.schippernaasttilde.collab.canvas;

import java.util.Set;
import java.util.UUID;

public interface DocumentAccess {

  DocumentAccessLevel accessOf(UUID userId, UUID documentId);

  /** Cached for 60 seconds. */
  Set<UUID> readableDocumentIds(UUID userId, UUID workspaceId);
}
