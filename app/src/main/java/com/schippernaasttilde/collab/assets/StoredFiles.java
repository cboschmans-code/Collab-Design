package com.schippernaasttilde.collab.assets;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** For code that reads files itself. Only finds files that were scanned, and are still there. */
public interface StoredFiles {

  /** Those that belong to this channel or document. */
  List<StoredFile> findOwnedBy(OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds);

  /** Those that this person may download. */
  List<StoredFile> findReadableBy(UUID userId, Collection<UUID> assetIds);
}
