package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Plain answers, because no access already is one. */
@UseCase
public interface ResolveAccess {

  /** Never from a cache. */
  DocumentAccessLevel accessOf(UUID userId, UUID documentId);

  /** Never from a cache. Has an answer for every user. */
  Map<UUID, DocumentAccessLevel> accessOf(Collection<UUID> userIds, UUID documentId);

  /** Up to 60 seconds old. */
  Set<UUID> readableDocumentIds(UUID userId, UUID workspaceId);
}
