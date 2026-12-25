package com.schippernaasttilde.collab.assets;

import java.util.UUID;

/** Implemented by messaging (CHANNEL) and canvas (DOCUMENT), so assets never depends on them. */
public interface AssetAccessPolicy {

  OwnerType ownerType();

  boolean canRead(UUID userId, UUID ownerId);

  boolean canUpload(UUID userId, UUID ownerId);
}
