package com.schippernaasttilde.collab.assets.application.port.out;

import com.schippernaasttilde.collab.assets.OwnerType;
import java.util.UUID;

/** Asks the module that owns the channel or document. */
public interface OwnerAccess {

  boolean canRead(UUID userId, OwnerType ownerType, UUID ownerId);

  boolean canUpload(UUID userId, OwnerType ownerType, UUID ownerId);
}
